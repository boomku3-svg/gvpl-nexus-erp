package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ConfigMasterRecord
import com.example.data.GvplConfigCatalog
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.ErpRowAction
import com.example.ui.components.GvplCard
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.TabularNumberStyle
import java.text.DecimalFormat
import kotlin.math.abs

data class ConfigColumnDef(
    val key: String,
    val title: String,
    val width: Dp,
    val isMono: Boolean = false,
    val extractor: (ConfigMasterRecord) -> String
)

/**
 * Unified Configuration Toolbar matching gvpl.nbterp.com:
 * Show N rows | Excel | Refresh | Table/Cards switcher | Global Search | + Add / Save action.
 */
@Composable
fun ConfigMasterToolbar(
    title: String,
    totalEntries: Int,
    pageSize: Int,
    onPageSizeChange: (Int) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    useTableView: Boolean,
    onToggleView: (Boolean) -> Unit,
    addButtonLabel: String? = null,
    onAddClick: (() -> Unit)? = null,
    onExportExcel: () -> Unit,
    onRefresh: () -> Unit,
    extraTrailingAction: (@Composable () -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    var showRowsMenu by remember { mutableStateOf(false) }

    GvplCard(contentPadding = PaddingValues(12.dp)) {
        // Header Row: Title + Primary Action (+ Add ... or Save Currency)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$totalEntries ${if (totalEntries == 1) "entry" else "entries"} synced",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
            if (extraTrailingAction != null) {
                extraTrailingAction()
            } else if (addButtonLabel != null && onAddClick != null) {
                Button(
                    onClick = onAddClick,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("config_add_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(GvplIcons.Plus, contentDescription = addButtonLabel, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(addButtonLabel, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Controls Strip: Show N rows | Excel | Refresh | Table/Cards toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                OutlinedButton(
                    onClick = { showRowsMenu = true },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("config_rows_dropdown"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.border),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    val label = if (pageSize >= 9999) "Show All rows" else "Show $pageSize rows"
                    Text(label, color = t.textPrimary, style = MaterialTheme.typography.labelMedium)
                }
                DropdownMenu(
                    expanded = showRowsMenu,
                    onDismissRequest = { showRowsMenu = false },
                    containerColor = t.cardSurface
                ) {
                    GvplConfigCatalog.PAGE_SIZE_OPTIONS.forEach { size ->
                        val text = if (size >= 9999) "Show All rows" else "Show $size rows"
                        DropdownMenuItem(
                            text = { Text(text, color = t.textPrimary) },
                            onClick = {
                                onPageSizeChange(size)
                                showRowsMenu = false
                            }
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onExportExcel,
                modifier = Modifier.heightIn(min = 40.dp).testTag("config_excel_btn"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.border),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(GvplIcons.ExportCsv, contentDescription = "Excel export", tint = t.textPrimary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Excel", color = t.textPrimary, style = MaterialTheme.typography.labelMedium)
            }

            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.heightIn(min = 40.dp).testTag("config_refresh_btn"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.border),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(GvplIcons.RefreshSync, contentDescription = "Refresh", tint = t.textPrimary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Refresh", color = t.textPrimary, style = MaterialTheme.typography.labelMedium)
            }

            OutlinedButton(
                onClick = { onToggleView(!useTableView) },
                modifier = Modifier.heightIn(min = 40.dp).testTag("config_view_toggle_btn"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.accentPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = if (useTableView) GvplIcons.MobilePhone else GvplIcons.DesktopPc,
                    contentDescription = "Switch View",
                    tint = t.accentPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (useTableView) "Cards View" else "Table Grid",
                    color = t.accentPrimary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Global Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("config_global_search"),
            placeholder = {
                Text("Search.....", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
            },
            leadingIcon = {
                Icon(GvplIcons.Search, contentDescription = "Search", tint = t.textSecondary, modifier = Modifier.size(17.dp))
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(GvplIcons.CloseX, contentDescription = "Clear search", tint = t.textSecondary, modifier = Modifier.size(16.dp))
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

/**
 * Bordered ERP Data Grid with Action gear/edit/delete column, # index, header row,
 * inline per-column filter search inputs beneath every column header, and zebra rows.
 */
@Composable
fun ConfigSpreadsheetTable(
    columns: List<ConfigColumnDef>,
    records: List<ConfigMasterRecord>,
    startIndex: Int,
    columnFilters: Map<String, String>,
    onColumnFilterChange: (String, String) -> Unit,
    canEdit: Boolean,
    canDelete: Boolean,
    onEdit: (ConfigMasterRecord) -> Unit,
    onDelete: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val actionWidth = if (canDelete && canEdit) 104.dp else 56.dp
    val indexWidth = 44.dp

    GvplCard(contentPadding = PaddingValues(0.dp)) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            // 1. Header Row
            Row(
                modifier = Modifier
                    .background(t.headerSurface)
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Action",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary,
                    modifier = Modifier.width(actionWidth).padding(horizontal = 4.dp)
                )
                Text(
                    text = "#",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary,
                    modifier = Modifier.width(indexWidth).padding(horizontal = 4.dp)
                )
                columns.forEach { col ->
                    Text(
                        text = col.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(col.width).padding(horizontal = 6.dp)
                    )
                }
            }
            HorizontalDivider(color = t.border)

            // 2. Inline Per-Column Search Filter Row
            Row(
                modifier = Modifier
                    .background(t.cardSurface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(actionWidth))
                Spacer(Modifier.width(indexWidth))
                columns.forEach { col ->
                    InlineColumnFilterBox(
                        value = columnFilters[col.key].orEmpty(),
                        placeholder = "Search ${col.title}",
                        onValueChange = { onColumnFilterChange(col.key, it) },
                        modifier = Modifier
                            .width(col.width)
                            .padding(horizontal = 4.dp)
                    )
                }
            }
            HorizontalDivider(color = t.border)

            // 3. Data Rows
            if (records.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No matching records found for current filter.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            } else {
                records.forEachIndexed { idx, rec ->
                    Row(
                        modifier = Modifier
                            .background(if (idx % 2 == 1) t.rowStripe else t.cardSurface)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(actionWidth),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            AdaptiveRowActions(
                                actions = buildList {
                                    if (canEdit) {
                                        add(
                                            ErpRowAction(
                                                id = "grid_edit_${rec.id}",
                                                label = "Edit ${rec.name}",
                                                shortLabel = "Edit",
                                                icon = GvplIcons.EditPen,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "grid_edit_${rec.id}",
                                                onClick = { onEdit(rec) }
                                            )
                                        )
                                    }
                                    if (canDelete) {
                                        add(
                                            ErpRowAction(
                                                id = "grid_delete_${rec.id}",
                                                label = "Delete ${rec.name}",
                                                shortLabel = "Delete",
                                                icon = GvplIcons.TrashDelete,
                                                group = RowActionGroup.DELETE,
                                                tone = RowActionTone.DANGER,
                                                iconOnlyInline = true,
                                                testTag = "grid_delete_${rec.id}",
                                                onClick = { onDelete(rec) }
                                            )
                                        )
                                    }
                                },
                                menuTag = "grid_actions_${rec.id}"
                            )
                        }

                        Text(
                            text = "${startIndex + idx + 1}",
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = t.textSecondary,
                            modifier = Modifier.width(indexWidth).padding(horizontal = 4.dp)
                        )

                        columns.forEach { col ->
                            val cellText = col.extractor(rec).ifBlank { "-" }
                            Text(
                                text = cellText,
                                style = if (col.isMono) MonoCodeStyle else MaterialTheme.typography.bodySmall,
                                color = when {
                                    col.key == "status" && cellText.equals("Active", true) -> t.successInk
                                    col.key == "status" && cellText.equals("Inactive", true) -> t.dangerInk
                                    col.isMono -> t.accentPrimary
                                    else -> t.textPrimary
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(col.width).padding(horizontal = 6.dp)
                            )
                        }
                    }
                    if (idx < records.lastIndex) {
                        HorizontalDivider(color = t.border.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun InlineColumnFilterBox(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(t.pageBackground)
            .border(1.dp, t.border, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = t.textMeta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = t.textPrimary, fontSize = 12.sp),
            cursorBrush = SolidColor(t.accentPrimary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun ConfigPaginationBar(
    totalCount: Int,
    pageSize: Int,
    currentPage: Int,
    onPageChange: (Int) -> Unit
) {
    val t = LocalGvplTheme.current
    val safePageSize = pageSize.coerceAtLeast(1)
    val totalPages = ((totalCount + safePageSize - 1) / safePageSize).coerceAtLeast(1)
    val clampedPage = currentPage.coerceIn(1, totalPages)
    val from = if (totalCount == 0) 0 else ((clampedPage - 1) * safePageSize) + 1
    val to = (clampedPage * safePageSize).coerceAtMost(totalCount)

    GvplCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Showing $from to $to of $totalCount entries",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PagePill(
                    label = "Prev",
                    active = false,
                    enabled = clampedPage > 1,
                    onClick = { onPageChange(clampedPage - 1) }
                )
                val windowStart = (clampedPage - 1).coerceAtLeast(1)
                val windowEnd = (windowStart + 2).coerceAtMost(totalPages)
                for (p in windowStart..windowEnd) {
                    PagePill(
                        label = "$p",
                        active = p == clampedPage,
                        enabled = true,
                        onClick = { onPageChange(p) }
                    )
                }
                PagePill(
                    label = "Next",
                    active = false,
                    enabled = clampedPage < totalPages,
                    onClick = { onPageChange(clampedPage + 1) }
                )
            }
        }
    }
}

@Composable
private fun PagePill(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(4.dp),
        color = if (active) t.accentPrimary else t.cardSurface,
        border = BorderStroke(1.dp, if (active) t.accentPrimary else t.border)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                ),
                color = when {
                    active -> Color.White
                    !enabled -> t.textMeta
                    else -> t.textPrimary
                }
            )
        }
    }
}

/**
 * Dedicated Currency Master Workspace matching Currency Master.png:
 * - Full 109 world currencies merged with cloud Firestore rates
 * - Inline numeric Rate in INR input per row
 * - Single green "Save Currency" batch commit button with dirty-count indicator
 */
@Composable
fun CurrencyMasterWorkspace(
    cloudCurrencies: List<ConfigMasterRecord>,
    useTableView: Boolean,
    onToggleView: (Boolean) -> Unit,
    isSaving: Boolean,
    canEdit: Boolean = true,
    onSaveBatch: (List<Triple<String, ConfigMasterRecord, Double>>) -> Unit,
    onExportExcel: (List<Pair<ConfigMasterRecord, Double>>) -> Unit,
    onRefresh: () -> Unit
) {
    val t = LocalGvplTheme.current
    val rateFmt = remember { DecimalFormat("0.00") }

    // Merge all 109 world currencies with cloud overrides + any custom cloud currencies
    val mergedCurrencies = remember(cloudCurrencies) {
        val cloudByCode = cloudCurrencies.associateBy { it.code.trim().uppercase() }
        val base = GvplConfigCatalog.WORLD_CURRENCIES.map { def ->
            val cloud = cloudByCode[def.code.uppercase()]
            cloud ?: ConfigMasterRecord(
                id = "cfg_cur_${def.code.lowercase()}",
                masterType = "CURRENCY",
                code = def.code,
                name = def.name,
                symbol = def.symbol,
                subtitle = def.symbol,
                numericA = def.defaultRateInInr,
                status = "ACTIVE"
            )
        }
        val knownCodes = GvplConfigCatalog.WORLD_CURRENCIES.map { it.code.uppercase() }.toSet()
        val extras = cloudCurrencies.filter { it.code.trim().uppercase() !in knownCodes }
        base + extras
    }

    val draftRates = remember { mutableStateMapOf<String, String>() }
    var searchQuery by remember { mutableStateOf("") }
    var colNameFilter by remember { mutableStateOf("") }
    var colCodeFilter by remember { mutableStateOf("") }
    var colSymbolFilter by remember { mutableStateOf("") }
    var colRateFilter by remember { mutableStateOf("") }
    var pageSize by remember { mutableIntStateOf(25) }
    var currentPage by remember { mutableIntStateOf(1) }

    // Clear stale draft entries once cloud sync catches up
    LaunchedEffect(cloudCurrencies) {
        val byCode = mergedCurrencies.associateBy { it.code.uppercase() }
        val toRemove = draftRates.entries.filter { (code, draftStr) ->
            val cloudVal = byCode[code]?.numericA ?: 0.0
            val parsed = draftStr.toDoubleOrNull()
            parsed != null && abs(parsed - cloudVal) < 0.0001
        }.map { it.key }
        toRemove.forEach { draftRates.remove(it) }
    }

    val dirtyUpdates = remember(draftRates.toMap(), mergedCurrencies) {
        mergedCurrencies.mapNotNull { rec ->
            val codeKey = rec.code.uppercase()
            val draftStr = draftRates[codeKey] ?: return@mapNotNull null
            val parsed = draftStr.toDoubleOrNull() ?: return@mapNotNull null
            if (abs(parsed - rec.numericA) >= 0.0001) {
                Triple(rec.id.ifBlank { "cfg_cur_${rec.code.lowercase()}" }, rec, parsed)
            } else null
        }
    }

    val filtered = remember(
        mergedCurrencies, searchQuery, colNameFilter, colCodeFilter, colSymbolFilter, colRateFilter, draftRates.toMap()
    ) {
        mergedCurrencies.filter { rec ->
            val sym = rec.symbol.ifBlank { rec.subtitle }
            val rateStr = draftRates[rec.code.uppercase()] ?: rateFmt.format(rec.numericA)
            val globalOk = searchQuery.isBlank() ||
                rec.name.contains(searchQuery, true) ||
                rec.code.contains(searchQuery, true) ||
                sym.contains(searchQuery, true) ||
                rateStr.contains(searchQuery, true)
            val nameOk = colNameFilter.isBlank() || rec.name.contains(colNameFilter, true)
            val codeOk = colCodeFilter.isBlank() || rec.code.contains(colCodeFilter, true)
            val symOk = colSymbolFilter.isBlank() || sym.contains(colSymbolFilter, true)
            val rateOk = colRateFilter.isBlank() || rateStr.contains(colRateFilter, true)
            globalOk && nameOk && codeOk && symOk && rateOk
        }
    }

    LaunchedEffect(searchQuery, colNameFilter, colCodeFilter, colSymbolFilter, colRateFilter, pageSize) {
        currentPage = 1
    }

    val effPageSize = if (pageSize >= 9999) filtered.size.coerceAtLeast(1) else pageSize
    val startIdx = ((currentPage - 1) * effPageSize).coerceAtLeast(0)
    val pageRows = filtered.drop(startIdx).take(effPageSize)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ConfigMasterToolbar(
            title = "Currency Master",
            totalEntries = filtered.size,
            pageSize = pageSize,
            onPageSizeChange = { pageSize = it },
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it },
            useTableView = useTableView,
            onToggleView = onToggleView,
            onExportExcel = {
                onExportExcel(
                    filtered.map { rec ->
                        val effectiveRate = draftRates[rec.code.uppercase()]?.toDoubleOrNull() ?: rec.numericA
                        rec to effectiveRate
                    }
                )
            },
            onRefresh = {
                draftRates.clear()
                searchQuery = ""
                colNameFilter = ""
                colCodeFilter = ""
                colSymbolFilter = ""
                colRateFilter = ""
                onRefresh()
            },
            extraTrailingAction = if (canEdit) {
                {
                    Button(
                        onClick = { onSaveBatch(dirtyUpdates) },
                        enabled = !isSaving && dirtyUpdates.isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("save_currency_batch_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(GvplIcons.Check, contentDescription = "Save Currency", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        val label = if (dirtyUpdates.isEmpty()) "Save Currency" else "Save Currency (${dirtyUpdates.size})"
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            } else null
        )

        if (!canEdit) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Text(
                    text = "Read-only: Configuration Write/Modify permission required to edit Currency rates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (useTableView) {
            GvplCard(contentPadding = PaddingValues(0.dp)) {
                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    // Header
                    Row(
                        modifier = Modifier
                            .background(t.headerSurface)
                            .padding(horizontal = 8.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, modifier = Modifier.width(44.dp).padding(horizontal = 4.dp))
                        Text("Currency Name", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, modifier = Modifier.width(230.dp).padding(horizontal = 6.dp))
                        Text("Code", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp))
                        Text("Symbol", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp))
                        Text("Rate in INR", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textPrimary, modifier = Modifier.width(150.dp).padding(horizontal = 6.dp))
                    }
                    HorizontalDivider(color = t.border)

                    // Inline Per-Column Filter Row
                    Row(
                        modifier = Modifier
                            .background(t.cardSurface)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.width(44.dp))
                        InlineColumnFilterBox(colNameFilter, "Search Currency Name", { colNameFilter = it }, Modifier.width(230.dp).padding(horizontal = 4.dp))
                        InlineColumnFilterBox(colCodeFilter, "Search Code", { colCodeFilter = it }, Modifier.width(90.dp).padding(horizontal = 4.dp))
                        InlineColumnFilterBox(colSymbolFilter, "Search Symbol", { colSymbolFilter = it }, Modifier.width(90.dp).padding(horizontal = 4.dp))
                        InlineColumnFilterBox(colRateFilter, "Search Rate in INR", { colRateFilter = it }, Modifier.width(150.dp).padding(horizontal = 4.dp))
                    }
                    HorizontalDivider(color = t.border)

                    pageRows.forEachIndexed { idx, rec ->
                        val codeKey = rec.code.uppercase()
                        val sym = rec.symbol.ifBlank { rec.subtitle }
                        val currentText = draftRates[codeKey] ?: rateFmt.format(rec.numericA)
                        val isDirty = draftRates[codeKey]?.toDoubleOrNull()?.let { abs(it - rec.numericA) >= 0.0001 } == true

                        Row(
                            modifier = Modifier
                                .background(
                                    when {
                                        isDirty -> t.warningBg.copy(alpha = 0.55f)
                                        idx % 2 == 1 -> t.rowStripe
                                        else -> t.cardSurface
                                    }
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${startIdx + idx + 1}", style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle), color = t.textSecondary, modifier = Modifier.width(44.dp).padding(horizontal = 4.dp))
                            Text(rec.name, style = MaterialTheme.typography.bodySmall, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(230.dp).padding(horizontal = 6.dp))
                            Text(rec.code, style = MonoCodeStyle, color = t.accentPrimary, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp))
                            Text(sym.ifBlank { "-" }, style = MaterialTheme.typography.bodySmall, color = t.textPrimary, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp))
                            CurrencyRateInputBox(
                                value = currentText,
                                isDirty = isDirty,
                                enabled = canEdit,
                                onValueChange = { next ->
                                    val clean = next.filter { ch -> ch.isDigit() || ch == '.' }
                                    draftRates[codeKey] = clean
                                },
                                modifier = Modifier
                                    .width(142.dp)
                                    .padding(horizontal = 4.dp)
                                    .testTag("currency_rate_${rec.code.lowercase()}")
                            )
                        }
                        if (idx < pageRows.lastIndex) {
                            HorizontalDivider(color = t.border.copy(alpha = 0.65f))
                        }
                    }
                }
            }
        } else {
            // Mobile-friendly Currency Cards with inline Rate in INR editor
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pageRows.forEachIndexed { idx, rec ->
                    val codeKey = rec.code.uppercase()
                    val sym = rec.symbol.ifBlank { rec.subtitle }
                    val currentText = draftRates[codeKey] ?: rateFmt.format(rec.numericA)
                    val isDirty = draftRates[codeKey]?.toDoubleOrNull()?.let { abs(it - rec.numericA) >= 0.0001 } == true

                    GvplCard(
                        contentPadding = PaddingValues(12.dp),
                        borderColor = if (isDirty) t.warningBorder else Color.Unspecified,
                        backgroundColor = if (isDirty) t.warningBg.copy(alpha = 0.35f) else Color.Unspecified
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("#${startIdx + idx + 1}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                    Text(rec.code, style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                                    if (sym.isNotBlank()) {
                                        Text("($sym)", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(rec.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = t.textPrimary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Rate in INR", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                Spacer(Modifier.height(3.dp))
                                CurrencyRateInputBox(
                                    value = currentText,
                                    isDirty = isDirty,
                                    enabled = canEdit,
                                    onValueChange = { next ->
                                        draftRates[codeKey] = next.filter { ch -> ch.isDigit() || ch == '.' }
                                    },
                                    modifier = Modifier
                                        .width(116.dp)
                                        .testTag("currency_card_rate_${rec.code.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        }

        ConfigPaginationBar(
            totalCount = filtered.size,
            pageSize = effPageSize,
            currentPage = currentPage,
            onPageChange = { currentPage = it }
        )
    }
}

@Composable
private fun CurrencyRateInputBox(
    value: String,
    isDirty: Boolean,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (enabled) t.cardSurface else t.headerSurface)
            .border(
                width = if (isDirty) 1.5.dp else 1.dp,
                color = if (isDirty) t.warningInk else t.border,
                shape = RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MonoCodeStyle.copy(
                color = if (enabled) t.textPrimary else t.textSecondary,
                fontWeight = if (isDirty) FontWeight.Bold else FontWeight.Normal
            ),
            cursorBrush = SolidColor(t.accentPrimary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
