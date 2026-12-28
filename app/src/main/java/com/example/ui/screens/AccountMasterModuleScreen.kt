package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ErpConstants
import com.example.data.GvplAccountCatalog
import com.example.data.PartyRecord
import com.example.services.PrintAndExportService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.BadgeTone
import com.example.ui.components.CloudWindowFooterBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpRowAction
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
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.ErpViewModel

private data class PartyColumnDef(
    val key: String,
    val title: String,
    val width: Dp,
    val isMono: Boolean = false,
    val extractor: (PartyRecord) -> String
)

/**
 * Complete Line-by-Line Account Master Module matching all 7 screenshots of gvpl.nbterp.com:
 * 1. Customer (with Customer | New Lead sub-tabs, + Add Customer / + Add Lead, and Lead -> Customer conversion)
 * 2. Supplier (+ Add Supplier, exact columns without Currency)
 * 3. Vendor (+ Add Vendor, exact columns with Party Address + 5th Vendor Processes action)
 */
@Composable
fun AccountMasterModuleScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val showSampleLoaders = LocalShowSampleAndDefaultLoaders.current
    val context = LocalContext.current

    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val configMasters by viewModel.configMasters.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()
    val pendingSubSection by viewModel.pendingSubSection.collectAsStateWithLifecycle()
    val windowMetaMap by viewModel.collectionWindowMeta.collectAsStateWithLifecycle()

    // Primary module tab: CUSTOMER | SUPPLIER | VENDOR
    var primarySection by remember { mutableStateOf("CUSTOMER") }
    // Secondary sub-tab inside Customer: CUSTOMER | LEAD
    var customerSubTab by remember { mutableStateOf("CUSTOMER") }

    LaunchedEffect(pendingSubSection) {
        val sub = pendingSubSection ?: return@LaunchedEffect
        viewModel.consumePendingSubSection()
        when (sub.uppercase()) {
            "CUSTOMER" -> {
                primarySection = "CUSTOMER"
                customerSubTab = "CUSTOMER"
            }
            "LEAD" -> {
                primarySection = "CUSTOMER"
                customerSubTab = "LEAD"
            }
            "SUPPLIER" -> primarySection = "SUPPLIER"
            "VENDOR" -> primarySection = "VENDOR"
        }
    }

    val effectivePartyType = if (primarySection == "CUSTOMER") customerSubTab else primarySection

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ACTIVE") }
    val columnFilters = remember { mutableStateMapOf<String, String>() }
    var pageSize by remember { mutableIntStateOf(25) }
    var currentPage by remember { mutableIntStateOf(1) }
    var expandedActionRowId by remember { mutableStateOf<String?>(null) }

    var showAddParty by remember { mutableStateOf(false) }
    var editingParty by remember { mutableStateOf<PartyRecord?>(null) }
    var contactsParty by remember { mutableStateOf<PartyRecord?>(null) }
    var gstParty by remember { mutableStateOf<PartyRecord?>(null) }
    var vendorProcessParty by remember { mutableStateOf<PartyRecord?>(null) }
    var settingsParty by remember { mutableStateOf<PartyRecord?>(null) }
    var confirmConvertLead by remember { mutableStateOf<PartyRecord?>(null) }

    LaunchedEffect(effectivePartyType) {
        searchQuery = ""
        columnFilters.clear()
        currentPage = 1
        expandedActionRowId = null
    }

    val customerCount = remember(parties) { parties.count { it.partyType == "CUSTOMER" } }
    val leadCount = remember(parties) { parties.count { it.partyType == "LEAD" } }
    val supplierCount = remember(parties) { parties.count { it.partyType == "SUPPLIER" } }
    val vendorCount = remember(parties) { parties.count { it.partyType == "VENDOR" } }

    // Count how many authentic GVPL accounts from the 26-party catalog are missing
    val missingDefaultAccounts = remember(parties) {
        val existingKeys = parties.map { "${it.partyType.uppercase()}|${it.companyName.trim().uppercase()}" }.toSet()
        GvplAccountCatalog.authenticGvplParties().count { (_, rec) ->
            "${rec.partyType.uppercase()}|${rec.companyName.trim().uppercase()}" !in existingKeys
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
    ) {
        val defaultTableMode = t.isPcModeForced || maxWidth >= 720.dp
        var manualTableOverride by remember { mutableStateOf<Boolean?>(null) }
        val useTableView = manualTableOverride ?: defaultTableMode

        val columns = remember(effectivePartyType) { columnsForPartyType(effectivePartyType) }
        val canWriteAccount = remember(session) { viewModel.canCurrentUserWrite("Account Master") }
        val canModifyAccount = remember(session) { viewModel.canCurrentUserModify("Account Master") }
        val canDeleteAccount = remember(session) { viewModel.canCurrentUserDelete("Account Master") }

        val rawRecords = remember(parties, effectivePartyType) {
            parties.filter { it.partyType == effectivePartyType }
                .sortedBy { it.companyName.lowercase() }
        }
        val activeCount = remember(rawRecords) { rawRecords.count { it.active } }
        val inactiveCount = remember(rawRecords) { rawRecords.count { !it.active } }

        val statusFilteredRecords = remember(rawRecords, statusFilter) {
            when (statusFilter) {
                "ACTIVE" -> rawRecords.filter { it.active }
                "INACTIVE" -> rawRecords.filter { !it.active }
                else -> rawRecords
            }
        }

        val filteredRecords = remember(statusFilteredRecords, searchQuery, columnFilters.toMap(), columns) {
            statusFilteredRecords.filter { rec ->
                val globalMatch = searchQuery.isBlank() ||
                    columns.any { col -> col.extractor(rec).contains(searchQuery, ignoreCase = true) } ||
                    rec.gstin.contains(searchQuery, ignoreCase = true) ||
                    rec.salesExecutive.contains(searchQuery, ignoreCase = true) ||
                    rec.city.contains(searchQuery, ignoreCase = true) ||
                    rec.address.contains(searchQuery, ignoreCase = true)
                val colMatch = columns.all { col ->
                    val f = columnFilters[col.key].orEmpty()
                    f.isBlank() || col.extractor(rec).contains(f, ignoreCase = true)
                }
                globalMatch && colMatch
            }
        }

        LaunchedEffect(searchQuery, statusFilter, columnFilters.toMap(), pageSize) {
            currentPage = 1
        }

        val effectivePageSize = if (pageSize >= 9999) filteredRecords.size.coerceAtLeast(1) else pageSize
        val startIdx = ((currentPage - 1) * effectivePageSize).coerceAtLeast(0)
        val pageRecords = filteredRecords.drop(startIdx).take(effectivePageSize)

        val (toolbarTitle, addLabel) = when (effectivePartyType) {
            "LEAD" -> "Customer — New Lead" to "Add Lead"
            "SUPPLIER" -> "Supplier" to "Add Supplier"
            "VENDOR" -> "Vendor" to "Add Vendor"
            else -> "Customer" to "Add Customer"
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Primary Account Master Navigation Strip: Customer | Supplier | Vendor
            item {
                FilterChipStrip(
                    options = listOf(
                        "CUSTOMER" to "Customer (${customerCount + leadCount})",
                        "SUPPLIER" to "Supplier ($supplierCount)",
                        "VENDOR" to "Vendor ($vendorCount)"
                    ),
                    selectedKey = primarySection,
                    onSelect = { primarySection = it },
                    testTagPrefix = "acct_section"
                )
            }

            // 2. Customer Sub-Tabs (Customer | New Lead) matching Customer.png
            if (primarySection == "CUSTOMER") {
                item {
                    CustomerLeadSubTabBar(
                        activeSubTab = customerSubTab,
                        customerCount = customerCount,
                        leadCount = leadCount,
                        onSelect = { customerSubTab = it }
                    )
                }
            }

            // 2b. Active / Inactive / All Status Filter Strip
            if (rawRecords.isNotEmpty()) {
                item {
                    FilterChipStrip(
                        options = listOf(
                            "ALL" to "All (${rawRecords.size})",
                            "ACTIVE" to "Active ($activeCount)",
                            "INACTIVE" to "Inactive ($inactiveCount)"
                        ),
                        selectedKey = statusFilter,
                        onSelect = { statusFilter = it },
                        testTagPrefix = "acct_status"
                    )
                }
            }

            // 3. Admin Non-Destructive GVPL Account Catalog Banner (when missing authentic accounts)
            if (showSampleLoaders && session.isAdmin && missingDefaultAccounts > 0 && effectivePartyType != "LEAD") {
                item {
                    GvplCard(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        borderColor = t.accentPrimary.copy(alpha = 0.4f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Authentic GVPL Account Catalog",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "$missingDefaultAccounts of 26 GVPL accounts (6 Customers, 14 Suppliers, 6 Vendors) not yet loaded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textSecondary
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.seedAccountDefaults() },
                                enabled = !isSeeding,
                                modifier = Modifier.heightIn(min = 40.dp).testTag("load_gvpl_accounts_btn"),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, t.accentPrimary),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isSeeding) "Loading..." else "Load Missing",
                                    color = t.accentPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 4. Unified ERP Toolbar (Show N rows | Excel | Refresh | Table/Cards | Search | + Add)
            item {
                ConfigMasterToolbar(
                    title = toolbarTitle,
                    totalEntries = filteredRecords.size,
                    pageSize = pageSize,
                    onPageSizeChange = { pageSize = it },
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    useTableView = useTableView,
                    onToggleView = { manualTableOverride = it },
                    addButtonLabel = if (canWriteAccount) addLabel else null,
                    onAddClick = if (canWriteAccount) ({ showAddParty = true }) else null,
                    onExportExcel = {
                        val exportHeaders = listOf("#", "Status") + columns.map { it.title } +
                            listOf("Sales Executive", "WhatsApp", "Email", "GSTIN", "PAN", "Registration", "Credit Days", "Ledger Group", "TDS %", "TCS %", "City", "State", "Pincode", "Address")
                        val exportRows = filteredRecords.mapIndexed { idx, rec ->
                            listOf("${idx + 1}", if (rec.active) "Active" else "Inactive") +
                                columns.map { it.extractor(rec) } +
                                listOf(
                                    rec.salesExecutive,
                                    rec.whatsapp,
                                    rec.email,
                                    rec.gstin,
                                    rec.pan,
                                    GvplAccountCatalog.normalizeRegistrationType(rec.registrationType),
                                    "${rec.creditDays}",
                                    rec.ledgerGroup,
                                    if (rec.tdsApplicable) "${rec.tdsPercent}" else "0",
                                    if (rec.tcsApplicable) "${rec.tcsPercent}" else "0",
                                    rec.city,
                                    rec.state,
                                    rec.pincode,
                                    rec.address
                                )
                        }
                        val res = PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_${effectivePartyType}_Master",
                            headers = exportHeaders,
                            rows = exportRows
                        )
                        viewModel.showMessage(res.getOrElse { "Excel export failed: ${it.localizedMessage}" })
                    },
                    onRefresh = {
                        searchQuery = ""
                        columnFilters.clear()
                        expandedActionRowId = null
                        viewModel.showMessage("Refreshed $toolbarTitle (${rawRecords.size} synced).")
                    }
                )
            }

            // 5. Data Content (Empty State | ERP Spreadsheet Grid | Polished Mobile Cards)
            if (rawRecords.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = when (effectivePartyType) {
                            "LEAD" -> "No new customer leads yet"
                            "SUPPLIER" -> "No suppliers in ledger"
                            "VENDOR" -> "No jobwork vendors in ledger"
                            else -> "No customers in ledger"
                        },
                        subtitle = when {
                            effectivePartyType == "LEAD" -> "Track prospective valve buyers here and convert them into active Customers in one tap."
                            showSampleLoaders && session.isAdmin -> "Add a new account or load all 26 authentic GVPL Customers, Suppliers & Vendors."
                            else -> "Tap $addLabel to add your first cloud-synced account."
                        },
                        actionLabel = when {
                            showSampleLoaders && session.isAdmin && effectivePartyType != "LEAD" -> "Load 26 GVPL Accounts"
                            canWriteAccount -> addLabel
                            else -> null
                        },
                        onAction = if (canWriteAccount) {
                            {
                                if (showSampleLoaders && session.isAdmin && effectivePartyType != "LEAD") {
                                    viewModel.seedAccountDefaults()
                                } else {
                                    showAddParty = true
                                }
                            }
                        } else null
                    )
                }
            } else if (useTableView) {
                item {
                    AccountSpreadsheetTable(
                        partyType = effectivePartyType,
                        columns = columns,
                        records = pageRecords,
                        startIndex = startIdx,
                        columnFilters = columnFilters,
                        onColumnFilterChange = { k, v -> columnFilters[k] = v },
                        expandedRowId = expandedActionRowId,
                        onToggleExpandRow = { id ->
                            expandedActionRowId = if (expandedActionRowId == id) null else id
                        },
                        canEdit = canModifyAccount,
                        canDelete = canDeleteAccount,
                        onContacts = { contactsParty = it },
                        onGstDetails = { gstParty = it },
                        onPartySettings = { settingsParty = it },
                        onVendorProcesses = { vendorProcessParty = it },
                        onConvertLead = { confirmConvertLead = it },
                        onToggleActive = { viewModel.togglePartyActive(it) },
                        onEdit = { editingParty = it },
                        onDelete = { viewModel.deleteRecord("parties", it.id, it.companyName) }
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
                itemsIndexed(pageRecords, key = { _, it -> it.id }) { idx, party ->
                    AccountMobileCard(
                        rowNo = startIdx + idx + 1,
                        party = party,
                        canEdit = canModifyAccount,
                        canDelete = canDeleteAccount,
                        onCall = { launchPhoneDialer(context, party.mobile.ifBlank { party.whatsapp }) },
                        onWhatsApp = { launchWhatsApp(context, party.whatsapp.ifBlank { party.mobile }) },
                        onContacts = { contactsParty = party },
                        onGstDetails = { gstParty = party },
                        onPartySettings = { settingsParty = party },
                        onVendorProcesses = { vendorProcessParty = party },
                        onConvertLead = { confirmConvertLead = party },
                        onToggleActive = { viewModel.togglePartyActive(party) },
                        onEdit = { editingParty = party },
                        onDelete = { viewModel.deleteRecord("parties", party.id, party.companyName) }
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
            item(key = "cloud_footer_parties") {
                CloudWindowFooterBar(
                    collectionName = "parties",
                    meta = windowMetaMap["parties"],
                    onLoadMore = { viewModel.loadMoreCollection("parties") },
                    onSearchCloud = { viewModel.searchCloudHistory("parties", it) }
                )
            }
        }
    }

    // --- Interactive Modals ---
    if (showAddParty || editingParty != null) {
        val base = editingParty ?: PartyRecord(
            partyType = effectivePartyType,
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "",
            pincode = "",
            creditDays = 0
        )
        PartySmartFormDialog(
            initial = base,
            employees = employees,
            members = members,
            configMasters = configMasters,
            existingParties = parties,
            onNavigateToCreator = { label, dest, sub ->
                showAddParty = false
                editingParty = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = effectivePartyType)
            },
            onDismiss = {
                showAddParty = false
                editingParty = null
            },
            onSave = { updated ->
                viewModel.saveParty(updated, enforceRequiredGstin = true)
                showAddParty = false
                editingParty = null
            }
        )
    }

    val canModifyDialog = remember(session) { viewModel.canCurrentUserModify("Account Master") }

    contactsParty?.let { target ->
        PartyContactsDialog(
            party = target,
            readOnly = !canModifyDialog,
            onDismiss = { contactsParty = null },
            onSave = { updated ->
                viewModel.saveParty(updated)
                contactsParty = null
            }
        )
    }

    gstParty?.let { target ->
        PartyGstDetailsDialog(
            party = target,
            readOnly = !canModifyDialog,
            onDismiss = { gstParty = null },
            onSave = { updated ->
                viewModel.saveParty(updated)
                gstParty = null
            }
        )
    }

    vendorProcessParty?.let { target ->
        val liveStageOptions = remember(configMasters) {
            val fromConfig = configMasters
                .filter { it.masterType == "PROCESS_STAGE" && it.name.isNotBlank() }
                .map { it.name.trim() }
            (fromConfig + ErpConstants.PROCESS_STAGES).distinct()
        }
        VendorProcessesDialog(
            vendor = target,
            stageOptions = liveStageOptions,
            readOnly = !canModifyDialog,
            onNavigateToCreator = { label, dest, sub ->
                vendorProcessParty = null
                viewModel.navigateToMasterCreator(label, dest, sub, fromSubSection = effectivePartyType)
            },
            onDismiss = { vendorProcessParty = null },
            onSave = { updated ->
                viewModel.saveParty(updated)
                vendorProcessParty = null
            }
        )
    }

    settingsParty?.let { target ->
        PartySettingsDialog(
            party = target,
            configMasters = configMasters,
            readOnly = !canModifyDialog,
            onDismiss = { settingsParty = null },
            onSave = { updated ->
                viewModel.saveParty(updated)
                settingsParty = null
            }
        )
    }

    confirmConvertLead?.let { target ->
        ConvertLeadConfirmDialog(
            lead = target,
            onDismiss = { confirmConvertLead = null },
            onConfirm = {
                viewModel.convertLeadToCustomer(target)
                confirmConvertLead = null
                customerSubTab = "CUSTOMER"
            }
        )
    }
}

@Composable
private fun CustomerLeadSubTabBar(
    activeSubTab: String,
    customerCount: Int,
    leadCount: Int,
    onSelect: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val tabs = listOf(
            "CUSTOMER" to "Customer ($customerCount)",
            "LEAD" to "New Lead ($leadCount)"
        )
        tabs.forEachIndexed { idx, (key, label) ->
            val selected = activeSubTab == key
            val shape = if (idx == 0) {
                RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
            } else {
                RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
            }
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clickable { onSelect(key) }
                    .testTag("customer_subtab_${key.lowercase()}"),
                shape = shape,
                color = if (selected) t.accentPrimary else t.cardSurface,
                border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) Color.White else t.accentPrimary
                    )
                }
            }
        }
    }
}

/**
 * Exact ERP Data Grid matching Customer.png, Supplier.png, and Vendor.png:
 * - Expandable Gear Action column with colored circular action buttons
 * - # index column
 * - Per-module exact columns + inline per-column search inputs
 */
@Composable
private fun AccountSpreadsheetTable(
    partyType: String,
    columns: List<PartyColumnDef>,
    records: List<PartyRecord>,
    startIndex: Int,
    columnFilters: Map<String, String>,
    onColumnFilterChange: (String, String) -> Unit,
    expandedRowId: String?,
    onToggleExpandRow: (String) -> Unit,
    canEdit: Boolean,
    canDelete: Boolean,
    onContacts: (PartyRecord) -> Unit,
    onGstDetails: (PartyRecord) -> Unit,
    onPartySettings: (PartyRecord) -> Unit,
    onVendorProcesses: (PartyRecord) -> Unit,
    onConvertLead: (PartyRecord) -> Unit,
    onToggleActive: (PartyRecord) -> Unit,
    onEdit: (PartyRecord) -> Unit,
    onDelete: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val hasExpanded = expandedRowId != null && records.any { it.id == expandedRowId }
    val actionWidth = if (hasExpanded) {
        if (partyType == "VENDOR" || partyType == "LEAD") 300.dp else 264.dp
    } else {
        64.dp
    }
    val indexWidth = 42.dp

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
                    Text(
                        text = "No matching accounts for current search filter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
            } else {
                records.forEachIndexed { idx, rec ->
                    val isExpanded = expandedRowId == rec.id
                    Row(
                        modifier = Modifier
                            .background(if (idx % 2 == 1) t.rowStripe else t.cardSurface)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Action Gear + Expandable Colored Action Circles matching screenshots
                        Row(
                            modifier = Modifier.width(actionWidth),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CircularRowActionIcon(
                                icon = if (isExpanded) GvplIcons.CloseX else GvplIcons.SettingsGear,
                                contentDescription = if (isExpanded) "Close actions" else "Open row actions",
                                bgColor = t.textPrimary,
                                iconTint = t.cardSurface,
                                onClick = { onToggleExpandRow(rec.id) },
                                modifier = Modifier.testTag("party_gear_${rec.id}")
                            )
                            if (isExpanded) {
                                // Info: Contact Details
                                CircularRowActionIcon(
                                    icon = GvplIcons.UserMaster,
                                    contentDescription = "Contact details",
                                    bgColor = t.accentPrimary,
                                    iconTint = Color.White,
                                    onClick = { onContacts(rec) },
                                    modifier = Modifier.testTag("party_contacts_${rec.id}")
                                )
                                // Dark Slate: GST Details
                                CircularRowActionIcon(
                                    icon = GvplIcons.ShieldLock,
                                    contentDescription = "GST details",
                                    bgColor = t.textPrimary,
                                    iconTint = t.cardSurface,
                                    onClick = { onGstDetails(rec) },
                                    modifier = Modifier.testTag("party_gst_${rec.id}")
                                )
                                // Primary / Indigo: Party Settings (Group / TDS / TCS)
                                CircularRowActionIcon(
                                    icon = Icons.Default.Tune,
                                    contentDescription = "Party settings",
                                    bgColor = t.accentPrimary,
                                    iconTint = Color.White,
                                    onClick = { onPartySettings(rec) },
                                    modifier = Modifier.testTag("party_settings_${rec.id}")
                                )
                                // Active / Inactive Toggle
                                if (canEdit) {
                                    CircularRowActionIcon(
                                        icon = if (rec.active) Icons.Default.Block else Icons.Default.CheckCircle,
                                        contentDescription = if (rec.active) "Mark inactive" else "Reactivate account",
                                        bgColor = if (rec.active) t.textSecondary else t.successInk,
                                        iconTint = Color.White,
                                        onClick = { onToggleActive(rec) },
                                        modifier = Modifier.testTag("party_toggle_active_${rec.id}")
                                    )
                                }
                                // Amber: Edit
                                if (canEdit) {
                                    CircularRowActionIcon(
                                        icon = GvplIcons.EditPen,
                                        contentDescription = "Edit account",
                                        bgColor = t.warningInk,
                                        iconTint = Color.White,
                                        onClick = { onEdit(rec) },
                                        modifier = Modifier.testTag("party_edit_${rec.id}")
                                    )
                                }
                                // Red: Delete
                                if (canDelete) {
                                    CircularRowActionIcon(
                                        icon = GvplIcons.TrashDelete,
                                        contentDescription = "Delete account",
                                        bgColor = t.dangerInk,
                                        iconTint = Color.White,
                                        onClick = { onDelete(rec) },
                                        modifier = Modifier.testTag("party_delete_${rec.id}")
                                    )
                                }
                                // Green 5th Button: Vendor Processes (Vendor) OR Convert to Customer (Lead)
                                if (partyType == "VENDOR") {
                                    CircularRowActionIcon(
                                        icon = GvplIcons.ValveProcess,
                                        contentDescription = "Vendor processes",
                                        bgColor = t.successInk,
                                        iconTint = Color.White,
                                        onClick = { onVendorProcesses(rec) },
                                        modifier = Modifier.testTag("party_processes_${rec.id}")
                                    )
                                } else if (partyType == "LEAD" && canEdit) {
                                    CircularRowActionIcon(
                                        icon = GvplIcons.Check,
                                        contentDescription = "Convert lead to customer",
                                        bgColor = t.successInk,
                                        iconTint = Color.White,
                                        onClick = { onConvertLead(rec) },
                                        modifier = Modifier.testTag("party_convert_${rec.id}")
                                    )
                                }
                            }
                        }

                        Text(
                            text = "${startIndex + idx + 1}",
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = t.textSecondary,
                            modifier = Modifier.width(indexWidth).padding(horizontal = 4.dp)
                        )

                        columns.forEach { col ->
                            val rawVal = col.extractor(rec)
                            val displayText = if (col.key == "companyName" && !rec.active) "${rawVal.ifBlank { "-" }} [INACTIVE]" else rawVal.ifBlank { "-" }
                            Text(
                                text = displayText,
                                style = if (col.isMono) MonoCodeStyle else MaterialTheme.typography.bodySmall,
                                color = when {
                                    !rec.active -> t.textMeta
                                    col.isMono && rawVal.isNotBlank() -> t.accentPrimary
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
private fun CircularRowActionIcon(
    icon: ImageVector,
    contentDescription: String,
    bgColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 30.dp
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(visualSize)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun AccountMobileCard(
    rowNo: Int,
    party: PartyRecord,
    canEdit: Boolean,
    canDelete: Boolean,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onContacts: () -> Unit,
    onGstDetails: () -> Unit,
    onPartySettings: () -> Unit,
    onVendorProcesses: () -> Unit,
    onConvertLead: () -> Unit,
    onToggleActive: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val t = LocalGvplTheme.current
    val extraContactsCount = remember(party.extraContacts) { GvplAccountCatalog.parseExtraContacts(party.extraContacts).size }
    val extraGstCount = remember(party.gstDetails) { GvplAccountCatalog.parseGstBranches(party.gstDetails).size }
    val processItems = remember(party.vendorProcesses) { GvplAccountCatalog.parseVendorProcesses(party.vendorProcesses) }

    GvplCard(contentPadding = PaddingValues(13.dp)) {
        // Header Row: Badges + Edit / Delete
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Text("#$rowNo", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                    if (party.partyCode.isNotBlank()) {
                        Text(party.partyCode, style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                    }
                    if (!party.active) {
                        StatusBadge(label = "INACTIVE", tone = BadgeTone.DANGER)
                    }
                    if (party.partyType == "CUSTOMER" || party.partyType == "LEAD") {
                        StatusBadge(label = party.currency.ifBlank { "INR" }, tone = BadgeTone.INFO)
                    }
                    if (party.partyType == "LEAD") {
                        StatusBadge(label = "NEW LEAD", tone = BadgeTone.WARNING)
                    }
                    if (party.creditDays > 0) {
                        StatusBadge(label = "${party.creditDays}d", tone = BadgeTone.NEUTRAL)
                    }
                    if (party.tdsApplicable) {
                        StatusBadge(label = "TDS", tone = BadgeTone.WARNING)
                    }
                    if (party.tcsApplicable) {
                        StatusBadge(label = "TCS", tone = BadgeTone.INFO)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = party.companyName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (party.active) t.textPrimary else t.textSecondary
                )
                val subtitleLine = listOf(
                    party.contactPerson.takeIf { it.isNotBlank() },
                    party.designation.takeIf { it.isNotBlank() },
                    listOf(party.city, party.state).filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString(" • ")
                if (subtitleLine.isNotBlank()) {
                    Text(subtitleLine, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            }
            AdaptiveRowActions(
                actions = buildList {
                    if (canEdit) {
                        add(
                            ErpRowAction(
                                id = "card_edit_party_${party.id}",
                                label = "Edit ${party.companyName}",
                                shortLabel = "Edit",
                                icon = GvplIcons.EditPen,
                                group = RowActionGroup.SAFE,
                                tone = RowActionTone.WARNING,
                                iconOnlyInline = true,
                                testTag = "card_edit_party_${party.id}",
                                onClick = onEdit
                            )
                        )
                    }
                    if (canDelete) {
                        add(
                            ErpRowAction(
                                id = "card_delete_party_${party.id}",
                                label = "Delete ${party.companyName}",
                                shortLabel = "Delete",
                                icon = GvplIcons.TrashDelete,
                                group = RowActionGroup.DELETE,
                                tone = RowActionTone.DANGER,
                                iconOnlyInline = true,
                                testTag = "card_delete_party_${party.id}",
                                onClick = onDelete
                            )
                        )
                    }
                },
                menuTag = "party_card_actions_${party.id}"
            )
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = t.border.copy(alpha = 0.65f))
        Spacer(Modifier.height(6.dp))

        if (party.mobile.isNotBlank() || party.email.isNotBlank()) {
            KeyValueLine(
                label = "Contact No.",
                value = listOf(party.mobile, party.email).filter { it.isNotBlank() }.joinToString(" | "),
                isMono = party.email.isBlank()
            )
        }
        if (party.salesExecutive.isNotBlank()) {
            KeyValueLine(label = "Sales Exec", value = party.salesExecutive)
        }
        if (party.gstin.isNotBlank() || party.pan.isNotBlank()) {
            KeyValueLine(
                label = "GSTIN / PAN",
                value = listOf(party.gstin, party.pan).filter { it.isNotBlank() }.joinToString(" / "),
                isMono = true
            )
        }
        if (party.address.isNotBlank()) {
            KeyValueLine(label = "Address", value = party.address)
        }
        if (party.partyType == "VENDOR" && processItems.isNotEmpty()) {
            KeyValueLine(
                label = "Processes",
                value = processItems.joinToString(", ") {
                    if (it.ratePerUnit.isNotBlank()) "${it.processName} (INR ${it.ratePerUnit})" else it.processName
                }
            )
        }

        Spacer(Modifier.height(8.dp))

        // Mobile Quick Action Strip matching ERP Row Action Popups + Call / WhatsApp + Active toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (party.partyType == "LEAD" && canEdit) {
                MobileQuickChip(
                    label = "Convert to Customer",
                    accent = t.successInk,
                    filled = true,
                    onClick = onConvertLead,
                    modifier = Modifier.testTag("card_convert_lead_${party.id}")
                )
            }
            if (party.mobile.isNotBlank() || party.whatsapp.isNotBlank()) {
                MobileQuickChip(label = "Call", accent = t.accentPrimary, onClick = onCall)
                MobileQuickChip(label = "WhatsApp", accent = t.successInk, onClick = onWhatsApp)
            }
            MobileQuickChip(
                label = if (extraContactsCount > 0) "Contacts (+$extraContactsCount)" else "Contacts",
                accent = t.accentPrimary,
                onClick = onContacts,
                modifier = Modifier.testTag("card_contacts_${party.id}")
            )
            MobileQuickChip(
                label = if (extraGstCount > 0) "GST (+$extraGstCount)" else "GST Details",
                accent = t.textPrimary,
                onClick = onGstDetails,
                modifier = Modifier.testTag("card_gst_${party.id}")
            )
            MobileQuickChip(
                label = if (party.tdsApplicable || party.tcsApplicable) "Party Settings (Tax)" else "Party Settings",
                accent = t.accentPrimary,
                onClick = onPartySettings,
                modifier = Modifier.testTag("card_party_settings_${party.id}")
            )
            if (party.partyType == "VENDOR") {
                MobileQuickChip(
                    label = if (processItems.isNotEmpty()) "Processes (${processItems.size})" else "Processes",
                    accent = t.successInk,
                    onClick = onVendorProcesses,
                    modifier = Modifier.testTag("card_processes_${party.id}")
                )
            }
            if (canEdit) {
                MobileQuickChip(
                    label = if (party.active) "Set Inactive" else "Reactivate",
                    accent = if (party.active) t.textSecondary else t.successInk,
                    onClick = onToggleActive,
                    modifier = Modifier.testTag("card_toggle_active_${party.id}")
                )
            }
        }
    }
}

@Composable
private fun MobileQuickChip(
    label: String,
    accent: Color,
    filled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 36.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (filled) accent else t.cardSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = if (filled) 1f else 0.55f))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (filled) Color.White else accent,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun columnsForPartyType(partyType: String): List<PartyColumnDef> = when (partyType) {
    // Customer.png: Action | # | Company Name | Contact Person | Contact No. | Party Code | Currency
    "CUSTOMER", "LEAD" -> listOf(
        PartyColumnDef("companyName", "Company Name", 260.dp) { it.companyName },
        PartyColumnDef("contactPerson", "Contact Person", 170.dp) { it.contactPerson },
        PartyColumnDef("contactNo", "Contact No.", 140.dp, isMono = true) { it.mobile.ifBlank { it.whatsapp } },
        PartyColumnDef("partyCode", "Party Code", 110.dp, isMono = true) { it.partyCode },
        PartyColumnDef("currency", "Currency", 90.dp, isMono = true) { it.currency.ifBlank { "INR" } }
    )

    // Supplier.png: Action | # | Company Name | Contact Person | Contact No. | Party Code
    "SUPPLIER" -> listOf(
        PartyColumnDef("companyName", "Company Name", 270.dp) { it.companyName },
        PartyColumnDef("contactPerson", "Contact Person", 190.dp) { it.contactPerson },
        PartyColumnDef("contactNo", "Contact No.", 150.dp, isMono = true) { it.mobile.ifBlank { it.whatsapp } },
        PartyColumnDef("partyCode", "Party Code", 120.dp, isMono = true) { it.partyCode }
    )

    // Vendor.png: Action | # | Company Name | Contact Person | Contact No. | Party Address | Party Code
    "VENDOR" -> listOf(
        PartyColumnDef("companyName", "Company Name", 240.dp) { it.companyName },
        PartyColumnDef("contactPerson", "Contact Person", 150.dp) { it.contactPerson },
        PartyColumnDef("contactNo", "Contact No.", 145.dp, isMono = true) { it.mobile.ifBlank { it.whatsapp } },
        PartyColumnDef("partyAddress", "Party Address", 340.dp) { it.address },
        PartyColumnDef("partyCode", "Party Code", 110.dp, isMono = true) { it.partyCode }
    )

    else -> listOf(
        PartyColumnDef("companyName", "Company Name", 250.dp) { it.companyName },
        PartyColumnDef("contactPerson", "Contact Person", 170.dp) { it.contactPerson },
        PartyColumnDef("contactNo", "Contact No.", 140.dp, isMono = true) { it.mobile },
        PartyColumnDef("partyCode", "Party Code", 110.dp, isMono = true) { it.partyCode }
    )
}
