package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.ConfigurationValidation
import com.example.data.GvplConfigCatalog
import com.example.data.Phase3Engines
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpRowAction
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.LocalShowSampleAndDefaultLoaders
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel
import java.text.DecimalFormat

/**
 * Complete Line-by-Line Configuration Module matching all 10 screens of gvpl.nbterp.com:
 * 1. Company Info | 2. Terms | 3. Transport | 4. HSN Master | 5. Tax Master |
 * 6. Tax Class | 7. Expense Master | 8. Group Master | 9. Test Type | 10. Currency Master
 * Plus a secondary "Plant Masters" toggle preserving all 10 legacy shop-floor/HR masters.
 */
@Composable
fun ConfigurationModuleScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val masters by viewModel.configMasters.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()

    var sectionGroup by remember { mutableStateOf("CONFIG") }
    var activePrimaryKey by remember { mutableStateOf("COMPANY_INFO") }
    var activePlantKey by remember { mutableStateOf("ITEM_CATEGORY") }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        val plantKeys = GvplConfigCatalog.PLANT_MASTER_SECTIONS.map { it.first }
        val primaryKeys = GvplConfigCatalog.PRIMARY_CONFIG_SECTIONS.map { it.first }
        when {
            sub in plantKeys -> {
                sectionGroup = "PLANT"
                activePlantKey = sub
            }
            sub in primaryKeys -> {
                sectionGroup = "CONFIG"
                activePrimaryKey = sub
            }
        }
    }

    val activeKey = if (sectionGroup == "CONFIG") activePrimaryKey else activePlantKey
    val canWriteConfig = remember(session) { viewModel.canCurrentUserWrite("Configuration") }
    val canModifyConfig = remember(session) { viewModel.canCurrentUserModify("Configuration") }
    val canDeleteConfig = remember(session) { viewModel.canCurrentUserDelete("Configuration") }

    var searchQuery by remember { mutableStateOf("") }
    val columnFilters = remember { mutableStateMapOf<String, String>() }
    var pageSize by remember { mutableIntStateOf(25) }
    var currentPage by remember { mutableIntStateOf(1) }
    var editingMaster by remember { mutableStateOf<ConfigMasterRecord?>(null) }
    var showAddMaster by remember { mutableStateOf(false) }

    LaunchedEffect(activeKey) {
        searchQuery = ""
        columnFilters.clear()
        currentPage = 1
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
    ) {
        val defaultTableMode = t.isPcModeForced || maxWidth >= 720.dp
        var manualTableOverride by remember { mutableStateOf<Boolean?>(null) }
        val useTableView = manualTableOverride ?: defaultTableMode

        val columns = remember(activeKey) { columnsForMasterType(activeKey) }
        val rawRecords = remember(masters, activeKey) {
            masters.filter { it.masterType == activeKey }
                .sortedWith(
                    compareBy<ConfigMasterRecord> {
                        if (activeKey == "EXPENSE" || activeKey == "GROUP") it.numericA else 0.0
                    }.thenBy { it.code.lowercase() }.thenBy { it.name.lowercase() }
                )
        }

        val filteredRecords = remember(rawRecords, searchQuery, columnFilters.toMap(), columns) {
            rawRecords.filter { rec ->
                val globalMatch = searchQuery.isBlank() ||
                    columns.any { col -> col.extractor(rec).contains(searchQuery, ignoreCase = true) } ||
                    rec.details.contains(searchQuery, ignoreCase = true)
                val colMatch = columns.all { col ->
                    val f = columnFilters[col.key].orEmpty()
                    f.isBlank() || col.extractor(rec).contains(f, ignoreCase = true)
                }
                globalMatch && colMatch
            }
        }

        LaunchedEffect(searchQuery, columnFilters.toMap(), pageSize) {
            currentPage = 1
        }

        val effectivePageSize = if (pageSize >= 9999) filteredRecords.size.coerceAtLeast(1) else pageSize
        val startIdx = ((currentPage - 1) * effectivePageSize).coerceAtLeast(0)
        val pageRecords = filteredRecords.drop(startIdx).take(effectivePageSize)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                FilterChipStrip(
                    options = listOf(
                        "CONFIG" to "Configuration (11)",
                        "PLANT" to "Plant Masters (10)"
                    ),
                    selectedKey = sectionGroup,
                    onSelect = { sectionGroup = it },
                    testTagPrefix = "config_group"
                )
            }

            item {
                val tabOptions = if (sectionGroup == "CONFIG") {
                    GvplConfigCatalog.PRIMARY_CONFIG_SECTIONS
                } else {
                    GvplConfigCatalog.PLANT_MASTER_SECTIONS
                }
                FilterChipStrip(
                    options = tabOptions,
                    selectedKey = activeKey,
                    onSelect = { key ->
                        if (sectionGroup == "CONFIG") activePrimaryKey = key else activePlantKey = key
                    },
                    testTagPrefix = "config_sub"
                )
            }

            when (activeKey) {
                "COMPANY_INFO" -> {
                    item {
                        CompanyInfoFullEditorCard(
                            company = company,
                            isAdmin = session.isAdmin,
                            isSeeding = isSeeding,
                            isWide = maxWidth >= 680.dp,
                            onSave = { viewModel.saveCompanyInfo(it) },
                            onSeedConfigDefaults = { viewModel.seedConfigurationDefaults() },
                            onSeedFullSample = { viewModel.seedSampleData() },
                            onClearSample = {
                                viewModel.requestConfirm(
                                    title = "Clear Sample Data?",
                                    message = "Are you sure you want to remove operational sample records from the cloud workspace?",
                                    confirmLabel = "Yes, Clear Data",
                                    cancelLabel = "No, Cancel",
                                    tone = com.example.viewmodel.ConfirmTone.DANGER,
                                    onConfirm = { viewModel.clearSampleData() }
                                )
                            }
                        )
                    }
                }

                "CURRENCY" -> {
                    item {
                        val cloudCurrencies = remember(masters) {
                            masters.filter { it.masterType == "CURRENCY" }
                        }
                        CurrencyMasterWorkspace(
                            cloudCurrencies = cloudCurrencies,
                            useTableView = useTableView,
                            onToggleView = { manualTableOverride = it },
                            isSaving = isSeeding,
                            canEdit = session.isAdmin || canWriteConfig || canModifyConfig,
                            onSaveBatch = { batch -> viewModel.saveCurrencyRatesBatch(batch) },
                            onExportExcel = { rows ->
                                val fmt = DecimalFormat("0.00")
                                val res = PrintAndExportService.exportCsvAndShare(
                                    context = context,
                                    fileNamePrefix = "GVPL_Currency_Master",
                                    headers = listOf("#", "Currency Name", "Code", "Symbol", "Rate in INR"),
                                    rows = rows.mapIndexed { idx, (rec, rate) ->
                                        listOf("${idx + 1}", rec.name, rec.code, rec.symbol.ifBlank { rec.subtitle }, fmt.format(rate))
                                    }
                                )
                                viewModel.showMessage(res.getOrElse { "Excel export failed: ${it.localizedMessage}" })
                            },
                            onRefresh = { viewModel.showMessage("Currency Master synced (${cloudCurrencies.size} cloud rates loaded).") }
                        )
                    }
                }

                "VALVE_SERIAL" -> {
                    item {
                        ValveSerialConfigSection(viewModel = viewModel)
                    }
                }

                else -> {
                    val moduleMeta = moduleTitleAndAddLabel(activeKey)
                    item {
                        ConfigMasterToolbar(
                            title = moduleMeta.first,
                            totalEntries = filteredRecords.size,
                            pageSize = pageSize,
                            onPageSizeChange = { pageSize = it },
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            useTableView = useTableView,
                            onToggleView = { manualTableOverride = it },
                            addButtonLabel = if (canWriteConfig) moduleMeta.second else null,
                            onAddClick = if (canWriteConfig) ({ showAddMaster = true }) else null,
                            onExportExcel = {
                                val headers = listOf("#") + columns.map { it.title }
                                val rows = filteredRecords.mapIndexed { idx, rec ->
                                    listOf("${idx + 1}") + columns.map { col -> col.extractor(rec) }
                                }
                                val res = PrintAndExportService.exportCsvAndShare(
                                    context = context,
                                    fileNamePrefix = "GVPL_${activeKey}_Master",
                                    headers = headers,
                                    rows = rows
                                )
                                viewModel.showMessage(res.getOrElse { "Excel export failed: ${it.localizedMessage}" })
                            },
                            onRefresh = {
                                columnFilters.clear()
                                searchQuery = ""
                                viewModel.showMessage("Refreshed ${moduleMeta.first} (${rawRecords.size} records synced).")
                            }
                        )
                    }

                    if (rawRecords.isEmpty()) {
                        item {
                            val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
                            EmptyStateCard(
                                title = "No entries in ${moduleMeta.first}",
                                subtitle = if (!canWriteConfig) {
                                    "No entries available yet (Read-Only access)."
                                } else if (showSampleLoaders && session.isAdmin && sectionGroup == "CONFIG") {
                                    "Add a new record or load the authentic GVPL Configuration defaults (HSN, Tax, Tax Class, Expense, Groups & 109 Currencies)."
                                } else {
                                    "Tap ${moduleMeta.second} to create your first cloud-synced record."
                                },
                                actionLabel = when {
                                    showSampleLoaders && session.isAdmin && sectionGroup == "CONFIG" -> "Load GVPL Config Defaults"
                                    canWriteConfig -> moduleMeta.second
                                    else -> null
                                },
                                onAction = if (canWriteConfig) {
                                    {
                                        if (showSampleLoaders && session.isAdmin && sectionGroup == "CONFIG") {
                                            viewModel.seedConfigurationDefaults()
                                        } else {
                                            showAddMaster = true
                                        }
                                    }
                                } else null
                            )
                        }
                    } else if (useTableView) {
                        item {
                            ConfigSpreadsheetTable(
                                columns = columns,
                                records = pageRecords,
                                startIndex = startIdx,
                                columnFilters = columnFilters,
                                onColumnFilterChange = { k, v -> columnFilters[k] = v },
                                canEdit = canModifyConfig,
                                canDelete = canDeleteConfig,
                                onEdit = { editingMaster = it },
                                onDelete = { viewModel.deleteRecord("config_masters", it.id, it.name.ifBlank { it.code }) }
                            )
                        }
                        item {
                            ConfigPaginationBar(
                                totalCount = filteredRecords.size,
                                pageSize = effectivePageSize,
                                currentPage = currentPage,
                                onPageChange = { currentPage = it }
                            )
                        }
                    } else {
                        itemsIndexed(pageRecords, key = { _, it -> it.id }) { idx, rec ->
                            ConfigMasterMobileCard(
                                rowNo = startIdx + idx + 1,
                                record = rec,
                                columns = columns,
                                canEdit = canModifyConfig,
                                canDelete = canDeleteConfig,
                                onEdit = { editingMaster = rec },
                                onDelete = { viewModel.deleteRecord("config_masters", rec.id, rec.name.ifBlank { rec.code }) }
                            )
                        }
                        item {
                            ConfigPaginationBar(
                                totalCount = filteredRecords.size,
                                pageSize = effectivePageSize,
                                currentPage = currentPage,
                                onPageChange = { currentPage = it }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddMaster || editingMaster != null) {
        val base = editingMaster ?: ConfigMasterRecord(masterType = activeKey)
        ConfigMasterSmartFormDialog(
            initial = base,
            allMasters = masters,
            onDismiss = {
                showAddMaster = false
                editingMaster = null
            },
            onSave = { updated ->
                viewModel.saveConfigMaster(updated)
                showAddMaster = false
                editingMaster = null
            }
        )
    }
}

@Composable
private fun ConfigMasterMobileCard(
    rowNo: Int,
    record: ConfigMasterRecord,
    columns: List<ConfigColumnDef>,
    canEdit: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val t = LocalGvplTheme.current
    val primaryCol = columns.firstOrNull()
    val secondaryCol = columns.getOrNull(1)
    val restCols = columns.drop(2)

    GvplCard(contentPadding = PaddingValues(13.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("#$rowNo", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                    if (record.masterType in listOf("TAX", "TAX_CLASS", "EXPENSE") || record.status == "INACTIVE") {
                        StatusBadge(label = record.status)
                    }
                    if (record.flagA && record.masterType in listOf("TERMS", "TAX_CLASS")) {
                        StatusBadge(label = "DEFAULT", tone = BadgeTone.INFO)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = primaryCol?.extractor(record).orEmpty().ifBlank { record.name },
                    style = if (primaryCol?.isMono == true) {
                        MonoCodeStyle.copy(fontWeight = FontWeight.Bold)
                    } else {
                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    },
                    color = if (primaryCol?.isMono == true) t.accentPrimary else t.textPrimary
                )
                if (secondaryCol != null) {
                    val subVal = secondaryCol.extractor(record)
                    if (subVal.isNotBlank() && subVal != "-") {
                        Text(
                            text = "${secondaryCol.title}: $subVal",
                            style = if (secondaryCol.isMono) MonoCodeStyle else MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                }
            }
            AdaptiveRowActions(
                actions = buildList {
                    if (canEdit) {
                        add(
                            ErpRowAction(
                                id = "card_edit_${record.id}",
                                label = "Edit ${record.name.ifBlank { record.code }}",
                                shortLabel = "Edit",
                                icon = GvplIcons.EditPen,
                                group = RowActionGroup.SAFE,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "card_edit_${record.id}",
                                onClick = onEdit
                            )
                        )
                    }
                    if (canDelete) {
                        add(
                            ErpRowAction(
                                id = "card_delete_${record.id}",
                                label = "Delete ${record.name.ifBlank { record.code }}",
                                shortLabel = "Delete",
                                icon = GvplIcons.TrashDelete,
                                group = RowActionGroup.DELETE,
                                tone = RowActionTone.DANGER,
                                iconOnlyInline = true,
                                testTag = "card_delete_${record.id}",
                                onClick = onDelete
                            )
                        )
                    }
                },
                menuTag = "cfg_card_actions_${record.id}"
            )
        }
        if (restCols.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = t.border.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            restCols.forEach { col ->
                val v = col.extractor(record)
                if (v.isNotBlank() && v != "-") {
                    KeyValueLine(label = col.title, value = v, isMono = col.isMono)
                }
            }
        }
    }
}

@Composable
private fun CompanyInfoFullEditorCard(
    company: CompanyInfo,
    isAdmin: Boolean,
    isSeeding: Boolean,
    isWide: Boolean,
    onSave: (CompanyInfo) -> Unit,
    onSeedConfigDefaults: () -> Unit,
    onSeedFullSample: () -> Unit,
    onClearSample: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    var form by remember { mutableStateOf(company) }
    var isDirty by remember { mutableStateOf(false) }
    var lastLoadedId by remember { mutableStateOf(company.id) }
    var uploadHint by remember { mutableStateOf("") }
    LaunchedEffect(company.id) {
        if (!isDirty || lastLoadedId != company.id) {
            form = company
            lastLoadedId = company.id
            isDirty = false
        }
    }

    val updateForm: (CompanyInfo) -> Unit = { next ->
        form = next
        isDirty = true
    }

    val sigPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val dataUrl = Phase3Engines.compressImageUriToBase64DataUrl(context, uri, 460, 72)
            if (dataUrl != null) {
                updateForm(form.copy(signatureImageDataUrl = dataUrl))
                uploadHint = "Authorized signature image attached (tap Save Company Info to sync)."
            } else {
                uploadHint = "Could not compress signature image under 120 KB."
            }
        }
    }
    val stampPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val dataUrl = Phase3Engines.compressImageUriToBase64DataUrl(context, uri, 420, 72)
            if (dataUrl != null) {
                updateForm(form.copy(stampImageDataUrl = dataUrl))
                uploadHint = "Custom company stamp image attached (tap Save Company Info to sync)."
            } else {
                uploadHint = "Could not compress stamp image under 120 KB."
            }
        }
    }

    val validation = remember(form) { ConfigurationValidation.validateCompanyInfo(form) }

    GvplCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Company Info",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = t.textPrimary
        )
        Text(
            text = "Master company profile synced across PRCs, Purchase Orders, Outsource Challans, QC Certificates & Dispatches.",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        Spacer(Modifier.height(10.dp))

        if (!isAdmin) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Text(
                    text = "Read-only: Only Admins can modify Company Information.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        if (isAdmin && (validation.hardErrors.isNotEmpty() || validation.softWarnings.isNotEmpty())) {
            ConfigValidationBanner(
                hardErrors = validation.hardErrors,
                softWarnings = validation.softWarnings
            )
            Spacer(Modifier.height(10.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionSubHeader("Company Identity & Contact")
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ErpTextField(form.companyName, { updateForm(form.copy(companyName = it)) }, "Company Name *", Modifier.weight(1.4f), enabled = isAdmin)
                    ErpTextField(form.email, { updateForm(form.copy(email = it)) }, "Company Email *", Modifier.weight(1f), enabled = isAdmin)
                    ErpTextField(form.slogan, { updateForm(form.copy(slogan = it)) }, "Company Slogan", Modifier.weight(0.7f), enabled = isAdmin)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ErpTextField(form.contactPerson, { updateForm(form.copy(contactPerson = it)) }, "Company Contact Person *", Modifier.weight(1f), enabled = isAdmin)
                    ErpTextField(form.phone, { updateForm(form.copy(phone = it)) }, "Company Phone", Modifier.weight(1f), enabled = isAdmin)
                    ErpTextField(form.financialYear, { updateForm(form.copy(financialYear = it)) }, "Financial Year", Modifier.weight(0.8f), placeholder = "2026-27", enabled = isAdmin)
                }
            } else {
                ErpTextField(form.companyName, { updateForm(form.copy(companyName = it)) }, "Company Name *", enabled = isAdmin)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(form.email, { updateForm(form.copy(email = it)) }, "Company Email *", Modifier.weight(1.4f), enabled = isAdmin)
                    ErpTextField(form.slogan, { updateForm(form.copy(slogan = it)) }, "Company Slogan", Modifier.weight(0.8f), enabled = isAdmin)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(form.contactPerson, { updateForm(form.copy(contactPerson = it)) }, "Company Contact Person *", Modifier.weight(1.1f), enabled = isAdmin)
                    ErpTextField(form.phone, { updateForm(form.copy(phone = it)) }, "Company Phone", Modifier.weight(0.9f), enabled = isAdmin)
                }
                ErpTextField(form.financialYear, { updateForm(form.copy(financialYear = it)) }, "Financial Year", placeholder = "2026-27", enabled = isAdmin)
            }

            HorizontalDivider(color = t.border)
            SectionSubHeader("Company Location")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField("Company Country *", form.country.ifBlank { "India" }, GvplConfigCatalog.COUNTRIES, { updateForm(form.copy(country = it)) }, Modifier.weight(1f), enabled = isAdmin)
                ErpDropdownField("Company State *", form.state.ifBlank { "Gujarat" }, GvplConfigCatalog.INDIAN_STATES, { updateForm(form.copy(state = it)) }, Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.city, { updateForm(form.copy(city = it)) }, "Company City *", Modifier.weight(1.3f), enabled = isAdmin)
                ErpTextField(form.pincode, { updateForm(form.copy(pincode = it)) }, "Company Pincode *", Modifier.weight(0.7f), enabled = isAdmin)
            }
            ErpTextField(form.address, { updateForm(form.copy(address = it)) }, "Company Address *", singleLine = false, minLines = 2, enabled = isAdmin)

            HorizontalDivider(color = t.border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionSubHeader("Delivery Location")
                if (isAdmin) {
                    TextButton(
                        onClick = {
                            updateForm(
                                form.copy(
                                    deliveryCountry = form.country,
                                    deliveryState = form.state,
                                    deliveryCity = form.city,
                                    deliveryPincode = form.pincode,
                                    deliveryAddress = form.address
                                )
                            )
                        }
                    ) {
                        Text("Same as Company Address", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField("Delivery Country", form.deliveryCountry.ifBlank { "India" }, GvplConfigCatalog.COUNTRIES, { updateForm(form.copy(deliveryCountry = it)) }, Modifier.weight(1f), enabled = isAdmin)
                ErpDropdownField("Delivery State", form.deliveryState.ifBlank { "Gujarat" }, GvplConfigCatalog.INDIAN_STATES, { updateForm(form.copy(deliveryState = it)) }, Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.deliveryCity, { updateForm(form.copy(deliveryCity = it)) }, "Delivery City", Modifier.weight(1.3f), enabled = isAdmin)
                ErpTextField(form.deliveryPincode, { updateForm(form.copy(deliveryPincode = it)) }, "Delivery Pincode", Modifier.weight(0.7f), enabled = isAdmin)
            }
            ErpTextField(form.deliveryAddress, { updateForm(form.copy(deliveryAddress = it)) }, "Delivery Address", singleLine = false, minLines = 2, enabled = isAdmin)

            HorizontalDivider(color = t.border)
            SectionSubHeader("Statutory & Tax Registrations")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.udyamRegNo, { updateForm(form.copy(udyamRegNo = it.uppercase())) }, "Udyam Reg No.", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.cinNo, { updateForm(form.copy(cinNo = it.uppercase())) }, "CIN No.", Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.msmeRegNo, { updateForm(form.copy(msmeRegNo = it.uppercase())) }, "MSME Reg. No.", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.iecNo, { updateForm(form.copy(iecNo = it.uppercase())) }, "IEC No.", Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.gstin, { updateForm(form.copy(gstin = it.uppercase())) }, "Company GST No. (15-char)", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.panNo, { updateForm(form.copy(panNo = it.uppercase())) }, "Company Pan No. (10-char)", Modifier.weight(1f), enabled = isAdmin)
            }

            HorizontalDivider(color = t.border)
            SectionSubHeader("Company Bank Details")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.bankName, { updateForm(form.copy(bankName = it)) }, "Company Bank Name", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.bankBranch, { updateForm(form.copy(bankBranch = it)) }, "Company Bank Branch", Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.accountName, { updateForm(form.copy(accountName = it)) }, "Company Account Name", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.accountNo, { updateForm(form.copy(accountNo = it)) }, "Company Account No.", Modifier.weight(1f), enabled = isAdmin)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(form.ifscCode, { updateForm(form.copy(ifscCode = it.uppercase())) }, "Company IFSC Code (11-char)", Modifier.weight(1f), enabled = isAdmin)
                ErpTextField(form.swiftCode, { updateForm(form.copy(swiftCode = it.uppercase())) }, "Swift Code", Modifier.weight(1f), enabled = isAdmin)
            }

            HorizontalDivider(color = t.border)
            SectionSubHeader("Authorized Digital Signature, GVPL Round Seal & Export LUT")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    form.authorizedSignatoryName,
                    { updateForm(form.copy(authorizedSignatoryName = it)) },
                    "Authorized Signatory Name",
                    Modifier.weight(1f),
                    enabled = isAdmin
                )
                ErpTextField(
                    form.authorizedSignatoryTitle,
                    { updateForm(form.copy(authorizedSignatoryTitle = it)) },
                    "Signatory Designation",
                    Modifier.weight(1f),
                    enabled = isAdmin
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    form.exportLutNo,
                    { updateForm(form.copy(exportLutNo = it.uppercase())) },
                    "Export LUT ARN No.",
                    Modifier.weight(1f),
                    enabled = isAdmin
                )
                ErpTextField(
                    form.defaultPortOfLoading,
                    { updateForm(form.copy(defaultPortOfLoading = it)) },
                    "Default Port of Loading",
                    Modifier.weight(1f),
                    enabled = isAdmin
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Built-in Official GVPL Digital Round Seal", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                    Text("Automatically stamps Invoices, POs, 3.1 MTCs & Export PDFs when no custom stamp is uploaded", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
                Switch(
                    checked = form.useBuiltInDigitalSeal,
                    enabled = isAdmin,
                    onCheckedChange = { updateForm(form.copy(useBuiltInDigitalSeal = it)) }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { sigPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = isAdmin,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("upload_signature_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(if (form.signatureImageDataUrl.isNotBlank()) "Replace Signature" else "Upload Signature")
                }
                OutlinedButton(
                    onClick = { stampPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = isAdmin,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("upload_stamp_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(if (form.stampImageDataUrl.isNotBlank()) "Replace Stamp" else "Upload Stamp")
                }
            }
            if (form.signatureImageDataUrl.isNotBlank() || form.stampImageDataUrl.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (form.signatureImageDataUrl.isNotBlank()) {
                        StatusBadge("SIGNATURE UPLOADED", tone = BadgeTone.SUCCESS)
                        if (isAdmin) {
                            TextButton(onClick = { updateForm(form.copy(signatureImageDataUrl = "")) }) { Text("Clear Sig") }
                        }
                    }
                    if (form.stampImageDataUrl.isNotBlank()) {
                        StatusBadge("STAMP UPLOADED", tone = BadgeTone.INFO)
                        if (isAdmin) {
                            TextButton(onClick = { updateForm(form.copy(stampImageDataUrl = "")) }) { Text("Clear Stamp") }
                        }
                    }
                }
            }
            if (uploadHint.isNotBlank()) {
                Text(uploadHint, style = MaterialTheme.typography.bodySmall, color = t.accentPrimary)
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isAdmin && isDirty) {
                    OutlinedButton(
                        onClick = {
                            form = company
                            isDirty = false
                            uploadHint = ""
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text("Discard", color = t.textSecondary)
                    }
                }
                Button(
                    onClick = {
                        onSave(form)
                        isDirty = false
                    },
                    enabled = validation.isValid && isAdmin,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("save_company_info_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.successInk)
                ) {
                    Icon(GvplIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isAdmin) "Save Company Info" else "Admin Permission Required to Save", color = Color.White)
                }
            }

            val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
            if (isAdmin && showSampleLoaders) {
                HorizontalDivider(color = t.border)
                SectionSubHeader("GVPL Workspace Dataset Controls (Admin)")
                Button(
                    onClick = onSeedConfigDefaults,
                    enabled = !isSeeding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("config_load_gvpl_defaults_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Text("Load Authentic GVPL Config Defaults (19 HSN, 19 Tax, 16 Tax Class, 31 Groups, 109 Currencies)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSeedFullSample,
                        enabled = !isSeeding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .testTag("config_seed_sample_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.accentPrimary)
                    ) {
                        Text("Load Full Sample", color = t.accentPrimary)
                    }
                    OutlinedButton(
                        onClick = onClearSample,
                        enabled = !isSeeding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .testTag("config_clear_sample_btn"),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, t.dangerInk)
                    ) {
                        Text("Clear Sample Data", color = t.dangerInk)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionSubHeader(title: String) {
    val t = LocalGvplTheme.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = t.accentPrimary
    )
}

private fun moduleTitleAndAddLabel(masterType: String): Pair<String, String> = when (masterType) {
    "TERMS" -> "Terms" to "Add Terms"
    "TRANSPORT" -> "Transport" to "Add Transport"
    "HSN" -> "HSN Master" to "Add HSN"
    "TAX" -> "Tax Master" to "Add Tax"
    "TAX_CLASS" -> "Tax Class" to "Add Tax Class"
    "EXPENSE" -> "Expense Master" to "Add Expense Master"
    "GROUP" -> "Group Master" to "Add Group"
    "TEST_TYPE" -> "Test Type" to "Add Test Type"
    else -> {
        val label = GvplConfigCatalog.PLANT_MASTER_SECTIONS.firstOrNull { it.first == masterType }?.second ?: masterType
        label to "Add $label"
    }
}

private fun columnsForMasterType(masterType: String): List<ConfigColumnDef> = when (masterType) {
    "TERMS" -> listOf(
        ConfigColumnDef("title", "Title", 200.dp) { it.name },
        ConfigColumnDef("type", "Type", 150.dp) { it.category.ifBlank { "-" } },
        ConfigColumnDef("conditions", "Conditions", 320.dp) { it.details.replace("\n", " | ") },
        ConfigColumnDef("default", "Default", 85.dp) { if (it.flagA) "Yes" else "No" }
    )

    "TRANSPORT" -> listOf(
        ConfigColumnDef("name", "Transport Name", 220.dp) { it.name },
        ConfigColumnDef("code", "Transport ID", 180.dp, isMono = true) { ConfigurationValidation.canonicalTransportId(it) },
        ConfigColumnDef("address", "Address", 280.dp) { it.details }
    )

    "HSN" -> listOf(
        ConfigColumnDef("hsn", "HSN", 130.dp, isMono = true) { it.code.ifBlank { it.name } },
        ConfigColumnDef("cgst", "CGST", 80.dp, isMono = true) {
            formatCleanNum(ConfigurationValidation.canonicalHsnRates(it).second)
        },
        ConfigColumnDef("sgst", "SGST", 80.dp, isMono = true) {
            formatCleanNum(ConfigurationValidation.canonicalHsnRates(it).third)
        },
        ConfigColumnDef("igst", "IGST", 80.dp, isMono = true) {
            formatCleanNum(ConfigurationValidation.canonicalHsnRates(it).first)
        },
        ConfigColumnDef("desc", "Description", 280.dp) { it.details.ifBlank { if (it.name != it.code) it.name else "-" } }
    )

    "TAX" -> listOf(
        ConfigColumnDef("taxName", "Tax Name", 140.dp) { it.name },
        ConfigColumnDef("taxType", "Tax Type", 110.dp) { it.entryType.ifBlank { it.category }.ifBlank { "Purchase" } },
        ConfigColumnDef("calcType", "Calcu. Type", 130.dp) { it.calcType.ifBlank { it.subtitle }.ifBlank { "Basic Amount" } },
        ConfigColumnDef("ledger", "Ledger Name", 240.dp) { it.ledgerName.ifBlank { it.refCode } },
        ConfigColumnDef("status", "Is Active", 100.dp) { if (it.status == "INACTIVE") "Inactive" else "Active" },
        ConfigColumnDef("effect", "Add/Deduct", 100.dp) { it.amountEffect.ifBlank { if (it.flagB) "Add" else "Deduct" } }
    )

    "TAX_CLASS" -> listOf(
        ConfigColumnDef("className", "Class Name", 200.dp) { it.name },
        ConfigColumnDef("type", "Type", 105.dp) { it.entryType.ifBlank { it.category }.ifBlank { "Purchase" } },
        ConfigColumnDef("ledger", "Ledger Name", 240.dp) { it.ledgerName.ifBlank { it.refCode } },
        ConfigColumnDef("status", "Is Active", 95.dp) { if (it.status == "INACTIVE") "Inactive" else "Active" },
        ConfigColumnDef("taxes", "Tax Name", 170.dp) { it.taxNames.ifBlank { "-" } },
        ConfigColumnDef("expenses", "Expense Name", 190.dp) { it.expenseNames.ifBlank { "-" } },
        ConfigColumnDef("default", "Default", 80.dp) { if (it.flagA) "YES" else "NO" }
    )

    "EXPENSE" -> listOf(
        ConfigColumnDef("expName", "Exp. Name", 170.dp) { it.name },
        ConfigColumnDef("entry", "Entry Name", 105.dp) { it.entryType.ifBlank { it.category }.ifBlank { "Sales" } },
        ConfigColumnDef("seq", "Sequence", 85.dp, isMono = true) { formatCleanNum(it.numericA) },
        ConfigColumnDef("calcType", "Calcu. Type", 110.dp) { it.calcType.ifBlank { it.subtitle }.ifBlank { "Fixed" } },
        ConfigColumnDef("ledger", "Ledger Name", 240.dp) { it.ledgerName.ifBlank { it.refCode } },
        ConfigColumnDef("status", "Is Active", 95.dp) { if (it.status == "INACTIVE") "Inactive" else "Active" },
        ConfigColumnDef("effect", "Add/Deduct", 100.dp) { it.amountEffect.ifBlank { if (it.flagB) "Add" else "Deduct" } }
    )

    "GROUP" -> listOf(
        ConfigColumnDef("code", "Group Code", 100.dp, isMono = true) { it.code },
        ConfigColumnDef("name", "Group Name", 220.dp) { it.name },
        ConfigColumnDef("parent", "Parent Group Name", 190.dp) { it.parentGroup.ifBlank { "-" } },
        ConfigColumnDef("nature", "Nature", 115.dp) { it.nature.ifBlank { it.category } },
        ConfigColumnDef("effectIn", "Effect IN", 175.dp) { it.effectIn.ifBlank { it.refCode } }
    )

    "TEST_TYPE" -> listOf(
        ConfigColumnDef("name", "Test Name", 240.dp) { it.name },
        ConfigColumnDef("slab1", "0-10t (Pcs)", 100.dp, isMono = true) { formatCleanNum(it.numericA) },
        ConfigColumnDef("slab2", "10-25t (Pcs)", 105.dp, isMono = true) { formatCleanNum(it.numericB) },
        ConfigColumnDef("slab3", "25+t (Pcs)", 100.dp, isMono = true) { formatCleanNum(it.numericC) },
        ConfigColumnDef("remark", "Test Remark", 260.dp) { it.details }
    )

    else -> listOf(
        ConfigColumnDef("code", "Code", 100.dp, isMono = true) { it.code },
        ConfigColumnDef("name", "Name", 200.dp) { it.name },
        ConfigColumnDef("subtitle", "Specification", 180.dp) { it.subtitle },
        ConfigColumnDef("color", "Colour / Ref", 150.dp) {
            listOf(it.colorCode, it.refCode).filter { s -> s.isNotBlank() }.joinToString(" | ")
        },
        ConfigColumnDef("status", "Status", 95.dp) { if (it.status == "INACTIVE") "Inactive" else "Active" },
        ConfigColumnDef("details", "Details", 240.dp) { it.details }
    )
}
