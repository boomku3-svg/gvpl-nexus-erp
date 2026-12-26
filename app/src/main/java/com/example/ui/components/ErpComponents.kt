package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CollectionWindowMeta
import com.example.data.DensityMode
import com.example.data.HyperScaleEngine
import com.example.data.HyperScaleLimits
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.TabularNumberStyle
import java.text.DecimalFormat

object ErpFormatters {
    private val currencyFmt = DecimalFormat("#,##0.00")
    private val currencyWholeFmt = DecimalFormat("#,##0")
    private val intFmt = DecimalFormat("#,##0")
    private val qtyFmt = DecimalFormat("#,##0.##")

    @Volatile var activeCurrency: String = "INR"
    @Volatile var showDecimals: Boolean = true
    @Volatile var showCompact: Boolean = true
    @Volatile var maskFinancial: Boolean = false
    @Volatile var datePattern: String = "dd-MM-yyyy"
    @Volatile var csvDelimiter: String = ","

    fun inr(value: Double): String {
        if (maskFinancial) return "$activeCurrency ****"
        val fmt = if (showDecimals) currencyFmt else currencyWholeFmt
        return "$activeCurrency ${fmt.format(value)}"
    }

    fun inrCompact(value: Double): String {
        if (maskFinancial) return "$activeCurrency ****"
        if (!showCompact) return inr(value)
        return when {
            value >= 10_000_000.0 -> "$activeCurrency ${DecimalFormat("0.00").format(value / 10_000_000.0)} Cr"
            value >= 100_000.0 -> "$activeCurrency ${DecimalFormat("0.00").format(value / 100_000.0)} L"
            else -> inr(value)
        }
    }

    fun qty(value: Double): String = qtyFmt.format(value)
    fun pct(value: Double): String = "${DecimalFormat("0.0").format(value)}%"
    fun count(value: Int): String = intFmt.format(value)
}

@Composable
fun adaptiveCardPadding(defaultDp: Dp = 14.dp): PaddingValues {
    val density = LocalGvplTheme.current.densityMode
    val v = when (density) {
        DensityMode.COMPACT -> (defaultDp - 4.dp).coerceAtLeast(8.dp)
        DensityMode.COMFORTABLE -> defaultDp
        DensityMode.SPACIOUS -> defaultDp + 4.dp
    }
    return PaddingValues(v)
}

@Composable
fun GvplCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = adaptiveCardPadding(14.dp),
    borderColor: Color = Color.Unspecified,
    backgroundColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = LocalGvplTheme.current
    val resolvedBg = if (backgroundColor == Color.Unspecified) t.cardSurface else backgroundColor
    val resolvedBorder = if (borderColor == Color.Unspecified) t.border else borderColor
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = resolvedBg,
        border = BorderStroke(1.dp, resolvedBorder),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

enum class BadgeTone {
    SUCCESS, WARNING, DANGER, INFO, NEUTRAL
}

fun statusToneFor(status: String): BadgeTone = when (status.uppercase()) {
    "COMPLETED", "PASS", "ACTIVE", "APPROVED", "DISPATCHED", "READY", "OK", "IN_STOCK", "PRESENT", "RESOLVED" -> BadgeTone.SUCCESS
    "IN_PROGRESS", "OPEN", "ISSUED", "PACKING", "FORGED", "CAST", "REGULAR", "PO", "GRN", "OVERTIME", "IN_REPAIR" -> BadgeTone.INFO
    "PENDING", "PLANNING", "ON_HOLD", "HOLD", "PARTIAL", "PENDING_RETURN", "RFQ", "INDENT", "LATE", "HALF_DAY" -> BadgeTone.WARNING
    "FAIL", "REJECTED", "DELAYED", "SHORTAGE", "SHORT_CLOSED", "SHORT_CLOSE", "INACTIVE", "MANUAL_REJECTION", "ABSENT", "CRITICAL" -> BadgeTone.DANGER
    else -> BadgeTone.NEUTRAL
}

@Composable
fun StatusBadge(
    label: String,
    tone: BadgeTone = statusToneFor(label),
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    val (bg, fg, border) = when (tone) {
        BadgeTone.SUCCESS -> Triple(t.successBg, t.successInk, t.successBorder)
        BadgeTone.WARNING -> Triple(t.warningBg, t.warningInk, t.warningBorder)
        BadgeTone.DANGER -> Triple(t.dangerBg, t.dangerInk, t.dangerBorder)
        BadgeTone.INFO -> Triple(t.accentContainer, t.accentPrimary, t.accentBorder)
        BadgeTone.NEUTRAL -> Triple(t.neutralBg, t.neutralInk, t.border)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = label.replace("_", " "),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KpiTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val resolvedAccent = if (accentColor == Color.Unspecified || accentColor == GvplRoyalBlue) t.accentPrimary else accentColor
    val cardModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    GvplCard(
        modifier = cardModifier,
        contentPadding = adaptiveCardPadding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = t.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(resolvedAccent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = resolvedAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.merge(TabularNumberStyle).copy(
                fontWeight = FontWeight.Bold
            ),
            color = t.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = t.textMeta,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionToolbar(
    title: String,
    subtitle: String,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    addButtonLabel: String? = null,
    onAddClick: (() -> Unit)? = null,
    onExportCsv: (() -> Unit)? = null,
    extraActionLabel: String? = null,
    extraActionIcon: ImageVector? = null,
    onExtraAction: (() -> Unit)? = null,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    val hasActions = onExportCsv != null ||
        (extraActionLabel != null && onExtraAction != null) ||
        (addButtonLabel != null && onAddClick != null)

    val actionButtons: @Composable () -> Unit = {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (addButtonLabel != null && onAddClick != null) {
                Button(
                    onClick = onAddClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_add_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = GvplIcons.Plus,
                        contentDescription = addButtonLabel,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = addButtonLabel,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (extraActionLabel != null && onExtraAction != null) {
                OutlinedButton(
                    onClick = onExtraAction,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_extra_action_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (extraActionIcon != null) {
                        Icon(
                            imageVector = extraActionIcon,
                            contentDescription = extraActionLabel,
                            tint = t.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = extraActionLabel,
                        color = t.accentPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (onExportCsv != null) {
                OutlinedButton(
                    onClick = onExportCsv,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_export_csv_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = GvplIcons.ExportCsv,
                        contentDescription = "Export CSV",
                        tint = t.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "CSV",
                        color = t.textPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    GvplCard(contentPadding = adaptiveCardPadding(14.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useInlineRow = maxWidth >= 600.dp
            if (useInlineRow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasActions) {
                        actionButtons()
                    }
                }
            } else {
                // Stacked phone layout prevents vertical single-character wrapping
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = t.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasActions) {
                        actionButtons()
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        var draftSearch by remember { mutableStateOf(searchQuery) }
        val latestOnSearchChange by androidx.compose.runtime.rememberUpdatedState(onSearchChange)
        LaunchedEffect(searchQuery) {
            if (searchQuery != draftSearch) {
                draftSearch = searchQuery
            }
        }
        LaunchedEffect(draftSearch) {
            if (draftSearch != searchQuery) {
                if (draftSearch.isNotEmpty()) {
                    kotlinx.coroutines.delay(250L)
                }
                latestOnSearchChange(draftSearch)
            }
        }
        OutlinedTextField(
            value = draftSearch,
            onValueChange = { draftSearch = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_search_input"),
            placeholder = {
                Text(
                    text = "Search records, codes, parties, batches...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = GvplIcons.Search,
                    contentDescription = "Search",
                    tint = t.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (draftSearch.isNotEmpty()) {
                    IconButton(onClick = {
                        draftSearch = ""
                        latestOnSearchChange("")
                    }) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Clear search",
                            tint = t.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = t.accentPrimary,
                unfocusedBorderColor = t.border,
                focusedContainerColor = t.cardSurface,
                unfocusedContainerColor = t.cardSurface,
                focusedTextColor = t.textPrimary,
                unfocusedTextColor = t.textPrimary
            )
        )
    }
}

@Composable
fun FilterChipStrip(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (key, label) ->
            val selected = key == selectedKey
            Surface(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable { onSelect(key) }
                    .testTag("${testTagPrefix}_tab_${key.lowercase()}"),
                shape = RoundedCornerShape(6.dp),
                color = if (selected) t.accentPrimary else t.cardSurface,
                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else t.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun MetricPill(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    val resolvedValueColor = if (valueColor == Color.Unspecified) t.textPrimary else valueColor
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(t.headerSurface)
            .border(1.dp, t.border, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = t.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.merge(TabularNumberStyle),
            color = resolvedValueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KeyValueLine(
    label: String,
    value: String,
    isMono: Boolean = false
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary,
            modifier = Modifier
                .weight(0.42f)
                .padding(end = 8.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value.ifBlank { "-" },
            style = if (isMono) MonoCodeStyle else MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
            color = t.textPrimary,
            modifier = Modifier.weight(0.58f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    GvplCard(contentPadding = PaddingValues(24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = GvplIcons.ItemMaster,
                contentDescription = null,
                tint = t.textMeta,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = t.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ErpFormDialog(
    title: String,
    confirmLabel: String = "Save to Cloud",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = LocalGvplTheme.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                shape = RoundedCornerShape(10.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.headerSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("dialog_close_btn")
                        ) {
                            Icon(
                                imageVector = GvplIcons.CloseX,
                                contentDescription = "Close dialog",
                                tint = t.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = t.border)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )
                    HorizontalDivider(color = t.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.cardSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dialog_cancel_btn")
                        ) {
                            Text("Cancel", color = t.textSecondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dialog_confirm_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Text(confirmLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErpTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true
) {
    val t = LocalGvplTheme.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, style = MaterialTheme.typography.bodySmall, color = t.textMeta) }
        } else null,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = t.accentPrimary,
            unfocusedBorderColor = t.border,
            focusedTextColor = t.textPrimary,
            unfocusedTextColor = t.textPrimary,
            focusedLabelColor = t.accentPrimary,
            unfocusedLabelColor = t.textSecondary
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErpDropdownField(
    label: String,
    selectedValue: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val t = LocalGvplTheme.current
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = enabled && expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedValue,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = enabled && expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = enabled),
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = t.accentPrimary,
                unfocusedBorderColor = t.border,
                disabledBorderColor = t.border.copy(alpha = 0.6f),
                focusedTextColor = t.textPrimary,
                unfocusedTextColor = t.textPrimary,
                disabledTextColor = t.textSecondary,
                focusedLabelColor = t.accentPrimary,
                unfocusedLabelColor = t.textSecondary,
                disabledLabelColor = t.textMeta
            )
        )
        ExposedDropdownMenu(
            expanded = enabled && expanded,
            onDismissRequest = { expanded = false },
            containerColor = t.cardSurface
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, style = MaterialTheme.typography.bodyMedium, color = t.textPrimary) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun PcResponsiveTable(
    headers: List<Pair<String, Dp>>,
    rows: List<List<String>>,
    modifier: Modifier = Modifier,
    pageSize: Int = 60,
    onRowClick: ((Int) -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val safePageSize = pageSize.coerceAtLeast(20)
    val totalPages = ((rows.size + safePageSize - 1) / safePageSize).coerceAtLeast(1)
    var currentPage by remember(rows.size) { mutableIntStateOf(1) }
    LaunchedEffect(totalPages) {
        if (currentPage > totalPages) currentPage = totalPages
    }
    val startIdx = ((currentPage - 1) * safePageSize).coerceAtLeast(0)
    val visibleRows = remember(rows, startIdx, safePageSize) {
        rows.drop(startIdx).take(safePageSize)
    }

    GvplCard(modifier = modifier, contentPadding = PaddingValues(0.dp)) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .background(t.headerSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                headers.forEach { (title, width) ->
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(width)
                    )
                }
            }
            HorizontalDivider(color = t.border)
            visibleRows.forEachIndexed { localIdx, cells ->
                val globalIdx = startIdx + localIdx
                Row(
                    modifier = Modifier
                        .background(if (globalIdx % 2 == 1) t.rowStripe else t.cardSurface)
                        .let { if (onRowClick != null) it.clickable { onRowClick(globalIdx) } else it }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    headers.forEachIndexed { colIdx, (_, width) ->
                        val cellText = cells.getOrNull(colIdx).orEmpty().ifBlank { "-" }
                        Text(
                            text = cellText,
                            style = if (colIdx == 0) MonoCodeStyle else MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = if (colIdx == 0) t.accentPrimary else t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(width)
                        )
                    }
                }
                if (localIdx < visibleRows.lastIndex) {
                    HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                }
            }
        }
        if (rows.size > safePageSize) {
            HorizontalDivider(color = t.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(t.headerSurface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Rows ${startIdx + 1}-${minOf(startIdx + visibleRows.size, rows.size)} of ${rows.size}",
                    style = MaterialTheme.typography.labelMedium.merge(TabularNumberStyle),
                    color = t.textSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { if (currentPage > 1) currentPage-- },
                        enabled = currentPage > 1,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("pc_table_prev"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Prev", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { if (currentPage < totalPages) currentPage++ },
                        enabled = currentPage < totalPages,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("pc_table_next"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Next", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun SalesTrendLineChart(
    monthlyData: List<Pair<String, Double>>,
    modifier: Modifier = Modifier,
    invoiceMonthlyData: List<Pair<String, Double>> = emptyList()
) {
    val t = LocalGvplTheme.current
    val hasInvoiceSeries = invoiceMonthlyData.isNotEmpty()
    val allValues = monthlyData.map { it.second } + invoiceMonthlyData.map { it.second }
    val hasAnyNonZero = allValues.any { it > 0.0 }
    val maxVal = (allValues.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    Column(modifier = modifier.fillMaxWidth()) {
        if (hasInvoiceSeries) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(t.accentPrimary, shape = RoundedCornerShape(5.dp))
                    )
                    Text(
                        text = "Sales Orders (${ErpFormatters.inrCompact(monthlyData.sumOf { it.second })})",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(t.successInk, shape = RoundedCornerShape(5.dp))
                    )
                    Text(
                        text = "Invoices (${ErpFormatters.inrCompact(invoiceMonthlyData.sumOf { it.second })})",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary
                    )
                }
            }
        }
        if (!hasAnyNonZero) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "No dated Sales Orders or Invoices recorded in this Financial Year yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textMeta
                    )
                }
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                val w = size.width
                val h = size.height
                if (monthlyData.size < 2) return@Canvas

                for (i in 0..3) {
                    val y = h * (i / 3f)
                    drawLine(
                        color = t.border,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val stepX = w / (monthlyData.size - 1)
                fun toPoints(series: List<Pair<String, Double>>): List<Offset> =
                    series.mapIndexed { idx, (_, value) ->
                        val ratio = (value / maxVal).toFloat().coerceIn(0f, 1f)
                        Offset(idx * stepX, h - (ratio * (h - 14f)) - 4f)
                    }

                val orderPoints = toPoints(monthlyData)
                val fillPath = Path().apply {
                    moveTo(orderPoints.first().x, h)
                    orderPoints.forEach { lineTo(it.x, it.y) }
                    lineTo(orderPoints.last().x, h)
                    close()
                }
                drawPath(path = fillPath, color = t.accentPrimary.copy(alpha = 0.10f))

                val linePath = Path().apply {
                    moveTo(orderPoints.first().x, orderPoints.first().y)
                    orderPoints.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    path = linePath,
                    color = t.accentPrimary,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                if (invoiceMonthlyData.size == monthlyData.size) {
                    val invPoints = toPoints(invoiceMonthlyData)
                    val invPath = Path().apply {
                        moveTo(invPoints.first().x, invPoints.first().y)
                        invPoints.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = invPath,
                        color = t.successInk,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    invPoints.forEachIndexed { idx, pt ->
                        if (invoiceMonthlyData[idx].second > 0.0) {
                            drawCircle(color = t.cardSurface, radius = 4.dp.toPx(), center = pt)
                            drawCircle(color = t.successInk, radius = 2.75.dp.toPx(), center = pt)
                        }
                    }
                }

                orderPoints.forEachIndexed { idx, pt ->
                    if (monthlyData[idx].second > 0.0) {
                        drawCircle(color = t.cardSurface, radius = 4.dp.toPx(), center = pt)
                        drawCircle(color = t.accentPrimary, radius = 3.dp.toPx(), center = pt)
                    } else {
                        drawCircle(color = t.border, radius = 1.75.dp.toPx(), center = pt)
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            monthlyData.forEach { (month, _) ->
                Text(
                    text = month,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = t.textMeta
                )
            }
        }
    }
}

@Composable
fun CloudWindowFooterBar(
    collectionName: String,
    meta: CollectionWindowMeta?,
    onLoadMore: () -> Unit,
    onSearchCloud: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (meta == null) return
    val t = LocalGvplTheme.current
    var showSearchRow by remember(collectionName) { mutableStateOf(meta.cloudSearchQuery.isNotBlank()) }
    var draftQuery by remember(collectionName) { mutableStateOf(meta.cloudSearchQuery) }

    GvplCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cloud_window_footer_$collectionName"),
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = HyperScaleEngine.buildWindowBannerText(meta),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                    Text(
                        text = if (meta.memoryCapped) {
                            "Bounded live window + LRU RAM ceiling (${HyperScaleLimits.MAX_IN_MEMORY_ROWS_PER_COLLECTION} max cached)"
                        } else {
                            "Bounded cloud window active for zero-lag scrolling"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }
                if (meta.memoryCapped) {
                    StatusBadge(label = "LRU CAP", tone = BadgeTone.INFO)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (meta.hasMore) {
                    OutlinedButton(
                        onClick = onLoadMore,
                        enabled = !meta.isLoadingMore && !meta.memoryCapped,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cloud_load_more_$collectionName"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.accentPrimary)
                    ) {
                        if (meta.isLoadingMore) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = t.accentPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Loading...", style = MaterialTheme.typography.labelMedium, color = t.accentPrimary)
                        } else {
                            Text(
                                text = if (meta.memoryCapped) "RAM Cap Reached" else "Load Older (+${HyperScaleLimits.PAGE_SIZE})",
                                style = MaterialTheme.typography.labelMedium,
                                color = t.accentPrimary
                            )
                        }
                    }
                }

                if (onSearchCloud != null) {
                    OutlinedButton(
                        onClick = { showSearchRow = !showSearchRow },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cloud_search_toggle_$collectionName"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.Search,
                            contentDescription = "Search cloud archive",
                            tint = t.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (showSearchRow) "Hide Cloud Search" else "Search Archive",
                            style = MaterialTheme.typography.labelMedium,
                            color = t.textPrimary
                        )
                    }
                }
            }

            if (showSearchRow && onSearchCloud != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draftQuery,
                        onValueChange = { draftQuery = it },
                        label = { Text("Cloud prefix search (exact doc/name)") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cloud_search_input_$collectionName"),
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = t.accentPrimary,
                            unfocusedBorderColor = t.border
                        )
                    )
                    Button(
                        onClick = { onSearchCloud(draftQuery.trim()) },
                        enabled = !meta.isSearchingCloud,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cloud_search_submit_$collectionName"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                    ) {
                        if (meta.isSearchingCloud) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Text("Go", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (meta.cloudSearchQuery.isNotBlank() || draftQuery.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                draftQuery = ""
                                onSearchCloud("")
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cloud_search_clear_$collectionName"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErpScreenSkeletonLoader(
    statusLabel: String = "Connecting to GVPL Nexus Cloud Workspace...",
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {}
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(2) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(74.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, t.border)
                ) {}
            }
        }
        repeat(4) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(8.dp),
                color = t.rowStripe,
                border = BorderStroke(1.dp, t.border.copy(alpha = 0.6f))
            ) {}
        }
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

