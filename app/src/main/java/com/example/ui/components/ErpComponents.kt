package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenBg
import com.example.ui.theme.ForestGreenBorder
import com.example.ui.theme.GvplBlueBorder
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedCrimsonBg
import com.example.ui.theme.MutedCrimsonBorder
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.NeutralBadgeBg
import com.example.ui.theme.NeutralBadgeInk
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.SubtleMetaInk
import com.example.ui.theme.TableHeaderSurface
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberBg
import com.example.ui.theme.WarmAmberBorder
import java.text.DecimalFormat

object ErpFormatters {
    private val currencyFmt = DecimalFormat("#,##0.00")
    private val intFmt = DecimalFormat("#,##0")
    private val qtyFmt = DecimalFormat("#,##0.##")

    fun inr(value: Double): String = "INR ${currencyFmt.format(value)}"
    fun inrCompact(value: Double): String = when {
        value >= 10_000_000.0 -> "INR ${DecimalFormat("0.00").format(value / 10_000_000.0)} Cr"
        value >= 100_000.0 -> "INR ${DecimalFormat("0.00").format(value / 100_000.0)} L"
        else -> "INR ${currencyFmt.format(value)}"
    }
    fun qty(value: Double): String = qtyFmt.format(value)
    fun pct(value: Double): String = "${DecimalFormat("0.0").format(value)}%"
    fun count(value: Int): String = intFmt.format(value)
}

@Composable
fun GvplCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    borderColor: Color = StructuralBorder,
    backgroundColor: Color = CrispCardSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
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
    "COMPLETED", "PASS", "ACTIVE", "APPROVED", "DISPATCHED", "READY", "OK", "IN_STOCK" -> BadgeTone.SUCCESS
    "IN_PROGRESS", "OPEN", "ISSUED", "PACKING", "FORGED", "CAST", "REGULAR", "PO", "GRN" -> BadgeTone.INFO
    "PENDING", "PLANNING", "ON_HOLD", "HOLD", "PARTIAL", "PENDING_RETURN", "RFQ", "INDENT" -> BadgeTone.WARNING
    "FAIL", "REJECTED", "DELAYED", "SHORTAGE", "SHORT_CLOSED", "SHORT_CLOSE", "INACTIVE", "MANUAL_REJECTION" -> BadgeTone.DANGER
    else -> BadgeTone.NEUTRAL
}

@Composable
fun StatusBadge(
    label: String,
    tone: BadgeTone = statusToneFor(label),
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val (bg, fg, border) = when (tone) {
        BadgeTone.SUCCESS -> Triple(ForestGreenBg, ForestGreen, ForestGreenBorder)
        BadgeTone.WARNING -> Triple(WarmAmberBg, WarmAmber, WarmAmberBorder)
        BadgeTone.DANGER -> Triple(MutedCrimsonBg, MutedCrimson, MutedCrimsonBorder)
        BadgeTone.INFO -> Triple(GvplBlueContainer, GvplRoyalBlue, GvplBlueBorder)
        BadgeTone.NEUTRAL -> Triple(NeutralBadgeBg, NeutralBadgeInk, StructuralBorder)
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
    accentColor: Color = GvplRoyalBlue,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    GvplCard(
        modifier = cardModifier,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MutedSlateInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(accentColor.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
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
            color = DeepCharcoalInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = SubtleMetaInk,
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
    GvplCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = DeepCharcoalInk
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlateInk
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onExportCsv != null) {
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_export_csv_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, StructuralBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.ExportCsv,
                            contentDescription = "Export CSV",
                            tint = DeepCharcoalInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("CSV", color = DeepCharcoalInk, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (extraActionLabel != null && onExtraAction != null) {
                    OutlinedButton(
                        onClick = onExtraAction,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_extra_action_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, GvplRoyalBlue),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (extraActionIcon != null) {
                            Icon(
                                imageVector = extraActionIcon,
                                contentDescription = extraActionLabel,
                                tint = GvplRoyalBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(extraActionLabel, color = GvplRoyalBlue, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (addButtonLabel != null && onAddClick != null) {
                    Button(
                        onClick = onAddClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_add_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.Plus,
                            contentDescription = addButtonLabel,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(addButtonLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_search_input"),
            placeholder = {
                Text("Search records, codes, parties, batches...", style = MaterialTheme.typography.bodyMedium)
            },
            leadingIcon = {
                Icon(
                    imageVector = GvplIcons.Search,
                    contentDescription = "Search",
                    tint = MutedSlateInk,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Clear search",
                            tint = MutedSlateInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GvplRoyalBlue,
                unfocusedBorderColor = StructuralBorder,
                focusedContainerColor = CrispCardSurface,
                unfocusedContainerColor = CrispCardSurface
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
                color = if (selected) GvplRoyalBlue else CrispCardSurface,
                border = BorderStroke(1.dp, if (selected) GvplRoyalBlue else StructuralBorder)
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
                        color = if (selected) Color.White else DeepCharcoalInk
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
    valueColor: Color = DeepCharcoalInk,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(TableHeaderSurface)
            .border(1.dp, StructuralBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MutedSlateInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.merge(TabularNumberStyle),
            color = valueColor,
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
            color = MutedSlateInk,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value.ifBlank { "-" },
            style = if (isMono) MonoCodeStyle else MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
            color = DeepCharcoalInk,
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
    GvplCard(contentPadding = PaddingValues(24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = GvplIcons.ItemMaster,
                contentDescription = null,
                tint = SubtleMetaInk,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = DeepCharcoalInk
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlateInk
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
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
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 640.dp),
            shape = RoundedCornerShape(10.dp),
            color = CrispCardSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TableHeaderSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = DeepCharcoalInk,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("dialog_close_btn")
                    ) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Close dialog",
                            tint = DeepCharcoalInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(color = StructuralBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
                HorizontalDivider(color = StructuralBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        Text("Cancel", color = MutedSlateInk)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("dialog_confirm_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                    ) {
                        Text(confirmLabel)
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
    placeholder: String = ""
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, style = MaterialTheme.typography.bodySmall) }
        } else null,
        singleLine = singleLine,
        minLines = minLines,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GvplRoyalBlue,
            unfocusedBorderColor = StructuralBorder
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
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedValue,
            onValueChange = {},
            readOnly = true,
            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true),
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GvplRoyalBlue,
                unfocusedBorderColor = StructuralBorder
            )
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = CrispCardSurface
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, style = MaterialTheme.typography.bodyMedium) },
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
fun SalesTrendLineChart(
    monthlyData: List<Pair<String, Double>>,
    modifier: Modifier = Modifier
) {
    val maxVal = (monthlyData.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            val w = size.width
            val h = size.height
            if (monthlyData.size < 2) return@Canvas

            // 4 horizontal gridlines
            for (i in 0..3) {
                val y = h * (i / 3f)
                drawLine(
                    color = StructuralBorder,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val stepX = w / (monthlyData.size - 1)
            val points = monthlyData.mapIndexed { idx, (_, value) ->
                val ratio = (value / maxVal).toFloat().coerceIn(0f, 1f)
                Offset(idx * stepX, h - (ratio * (h - 12f)) - 6f)
            }

            val fillPath = Path().apply {
                moveTo(points.first().x, h)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, h)
                close()
            }
            drawPath(path = fillPath, color = GvplRoyalBlue.copy(alpha = 0.09f))

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path = linePath,
                color = GvplRoyalBlue,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            points.forEach { pt ->
                drawCircle(color = CrispCardSurface, radius = 4.dp.toPx(), center = pt)
                drawCircle(color = GvplRoyalBlue, radius = 3.dp.toPx(), center = pt)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            monthlyData.forEach { (month, _) ->
                Text(
                    text = month,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = SubtleMetaInk
                )
            }
        }
    }
}
