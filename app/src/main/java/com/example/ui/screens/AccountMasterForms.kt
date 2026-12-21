package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountValidation
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.GstinVerifyResult
import com.example.data.GvplAccountCatalog
import com.example.data.GvplConfigCatalog
import com.example.data.PartyContactItem
import com.example.data.PartyGstBranchItem
import com.example.data.PartyRecord
import com.example.data.VendorProcessRateItem
import com.example.data.WorkspaceMember
import com.example.services.GstLookupService
import com.example.services.GstOnlineLookupResult
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.KeyValueLine
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

/**
 * Tailored Add / Update Party dialog matching all 3 reference ERP forms:
 * - Update Customer / Add Lead (includes Designation & Distance (Km))
 * - Update Supplier (omits Designation & Distance (Km))
 * - Update Vendor (omits Designation & Distance (Km))
 */
@Composable
fun PartySmartFormDialog(
    initial: PartyRecord,
    employees: List<EmployeeRecord>,
    members: List<WorkspaceMember>,
    configMasters: List<ConfigMasterRecord>,
    existingParties: List<PartyRecord> = emptyList(),
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEdit = initial.id.isNotBlank()
    val isCustomerOrLead = initial.partyType == "CUSTOMER" || initial.partyType == "LEAD"

    val dialogTitle = when (initial.partyType) {
        "LEAD" -> if (isEdit) "Update Lead" else "Add New Lead"
        "SUPPLIER" -> if (isEdit) "Update Supplier" else "Add Supplier"
        "VENDOR" -> if (isEdit) "Update Vendor" else "Add Vendor"
        else -> if (isEdit) "Update Customer" else "Add Customer"
    }

    var companyName by remember { mutableStateOf(initial.companyName) }
    var partyCode by remember { mutableStateOf(initial.partyCode) }
    var salesExecutive by remember { mutableStateOf(initial.salesExecutive) }
    var contactPerson by remember { mutableStateOf(initial.contactPerson) }
    var designation by remember { mutableStateOf(initial.designation) }
    var mobile by remember { mutableStateOf(initial.mobile) }
    var whatsapp by remember { mutableStateOf(initial.whatsapp) }
    var email by remember { mutableStateOf(initial.email) }
    var creditDays by remember { mutableStateOf(if (initial.creditDays > 0) initial.creditDays.toString() else "") }
    var registrationType by remember { mutableStateOf(GvplAccountCatalog.normalizeRegistrationType(initial.registrationType)) }
    var gstin by remember { mutableStateOf(initial.gstin) }
    var pan by remember { mutableStateOf(initial.pan) }
    var distanceKm by remember { mutableStateOf(if (initial.distanceKm > 0.0) formatCleanNum(initial.distanceKm) else "") }
    var country by remember { mutableStateOf(initial.country.ifBlank { "India" }) }
    var state by remember { mutableStateOf(initial.state.ifBlank { "Gujarat" }) }
    var city by remember { mutableStateOf(initial.city) }
    var pincode by remember { mutableStateOf(initial.pincode) }
    var address by remember { mutableStateOf(initial.address) }
    var active by remember { mutableStateOf(initial.active) }
    var attemptedSave by remember { mutableStateOf(false) }
    var gstLookupResult by remember { mutableStateOf<GstOnlineLookupResult?>(null) }
    var gstFetching by remember { mutableStateOf(false) }
    var lastAutoFetchedGstin by remember { mutableStateOf(initial.gstin.trim().uppercase()) }
    var showGstApiKeyRow by remember { mutableStateOf(false) }
    var gstApiKeyDraft by remember { mutableStateOf(GstLookupService.getSavedApiKey(context)) }

    fun triggerOnlineGstLookup(targetGstin: String) {
        val clean = targetGstin.trim().uppercase().replace(" ", "")
        if (clean.length != 15) {
            val local = GvplAccountCatalog.verifyIndianGstin(clean)
            gstLookupResult = GstOnlineLookupResult(valid = false, normalizedGstin = clean, message = local.message)
            return
        }
        gstFetching = true
        lastAutoFetchedGstin = clean
        scope.launch {
            val res = GstLookupService.lookupGstin(context, clean)
            gstLookupResult = res
            gstFetching = false
            if (res.valid) {
                gstin = res.normalizedGstin
                if (res.pan.isNotBlank()) pan = res.pan
                if (res.state.isNotBlank()) {
                    val matchedState = GvplConfigCatalog.INDIAN_STATES.firstOrNull {
                        it.equals(res.state, ignoreCase = true)
                    } ?: res.state
                    state = matchedState
                    country = "India"
                }
                if (res.onlineMatched) {
                    val bestName = res.tradeName.ifBlank { res.legalName }
                    if (bestName.isNotBlank()) companyName = bestName
                    if (res.city.isNotBlank()) city = res.city
                    if (res.pincode.isNotBlank()) pincode = res.pincode
                    if (res.address.isNotBlank()) address = res.address
                }
            }
        }
    }

    LaunchedEffect(gstin) {
        val clean = gstin.trim().uppercase()
        if (clean.length == 15 && clean != lastAutoFetchedGstin && !gstFetching) {
            triggerOnlineGstLookup(clean)
        }
    }

    // Dynamic Sales Executive list from Employee Master + Active Workspace Members
    val salesExecOptions = remember(employees, members, initial.salesExecutive) {
        val names = buildList {
            add("None")
            employees.filter { it.active }.map { it.name.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
            members.filter { it.active && it.role != "pending" }.map { it.displayName.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
            if (initial.salesExecutive.isNotBlank()) add(initial.salesExecutive.trim())
        }.distinct()
        names.map { SearchableOption(it, it, if (it == "None") "Unassigned" else "Staff / Member") }
    }

    // Dynamic Currency list formatted "INR [ - India Rupee ]" synced with Currency Master
    val currencyOptions = remember(configMasters) {
        val cloudByCode = configMasters
            .filter { it.masterType == "CURRENCY" && it.code.isNotBlank() }
            .associateBy { it.code.uppercase() }
        val priorityCodes = listOf("INR", "USD", "EUR", "GBP", "AED", "SAR", "QAR", "OMR", "SGD", "AUD", "CAD", "JPY")
        val allDefs = GvplConfigCatalog.WORLD_CURRENCIES.sortedBy { def ->
            val idx = priorityCodes.indexOf(def.code.uppercase())
            if (idx >= 0) idx else 100
        }
        allDefs.map { def ->
            val cloud = cloudByCode[def.code.uppercase()]
            val sym = cloud?.symbol?.ifBlank { def.symbol } ?: def.symbol
            val name = cloud?.name?.ifBlank { def.name } ?: def.name
            GvplAccountCatalog.formatCurrencyOption(def.code, sym, name)
        }
    }

    val initialCurrencyDisplay = remember(initial.currency, currencyOptions) {
        val code = initial.currency.trim().uppercase().ifBlank { "INR" }
        currencyOptions.firstOrNull { GvplAccountCatalog.extractCurrencyCode(it) == code }
            ?: GvplAccountCatalog.formatCurrencyOption(code, "", code)
    }
    var selectedCurrencyDisplay by remember { mutableStateOf(initialCurrencyDisplay) }

    val gstRequired = GvplAccountCatalog.isGstinRequired(registrationType)
    val validation = remember(
        initial, companyName, partyCode, salesExecutive, contactPerson, designation,
        mobile, whatsapp, email, creditDays, registrationType, gstin, pan, distanceKm,
        selectedCurrencyDisplay, country, state, city, pincode, address, active, existingParties
    ) {
        val draft = initial.copy(
            companyName = companyName,
            partyCode = partyCode,
            salesExecutive = if (salesExecutive == "None") "" else salesExecutive,
            contactPerson = contactPerson,
            designation = if (isCustomerOrLead) designation else "",
            mobile = mobile,
            whatsapp = whatsapp,
            email = email,
            registrationType = registrationType,
            gstin = gstin,
            pan = pan,
            currency = GvplAccountCatalog.extractCurrencyCode(selectedCurrencyDisplay),
            country = country,
            state = state,
            city = city,
            pincode = pincode,
            address = address,
            active = active
        )
        AccountValidation.validateAndNormalizeParty(
            raw = draft,
            existingParties = existingParties,
            creditDaysText = creditDays,
            distanceKmText = distanceKm
        )
    }

    ErpFormDialog(
        title = dialogTitle,
        confirmLabel = "Save",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            attemptedSave = true
            if (validation.isValid) {
                onSave(validation.normalized)
            }
        }
    ) {
        if (attemptedSave && validation.hardErrors.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("party_form_error_banner"),
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Fix ${validation.hardErrors.size} issue(s) before saving:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = t.dangerInk
                    )
                    validation.hardErrors.take(4).forEach { err ->
                        Text("• $err", style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                    }
                }
            }
        } else if (validation.softWarnings.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("party_form_warning_banner"),
                shape = RoundedCornerShape(6.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Recommended fields / checks (${validation.softWarnings.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = t.warningInk
                    )
                    Text(
                        text = validation.softWarnings.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = t.warningInk
                    )
                }
            }
        }

        // Row 1: Company Name * | Party Code
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = companyName,
                onValueChange = { companyName = it },
                label = "Company Name *",
                placeholder = "Company Name",
                modifier = Modifier.weight(1.5f).testTag("party_company_name_input")
            )
            ErpTextField(
                value = partyCode,
                onValueChange = { partyCode = it.uppercase() },
                label = "Party Code",
                placeholder = "Code",
                modifier = Modifier.weight(0.75f).testTag("party_code_input")
            )
        }

        // Row 2: Sales Executive | Contact Person
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Sales Executive",
                selectedValue = salesExecutive.ifBlank { "None" },
                options = salesExecOptions,
                onSelect = { salesExecutive = if (it == "None") "" else it },
                addNewLabel = "+ Add Employee in User Master",
                onAddNew = { onNavigateToCreator("Account Form", ErpDestination.USER_MASTER, "USER_MASTER") },
                modifier = Modifier.weight(1f),
                testTag = "party_sales_exec_picker"
            )
            ErpTextField(
                value = contactPerson,
                onValueChange = { contactPerson = it },
                label = "Contact Person",
                placeholder = "Contact Person",
                modifier = Modifier.weight(1f).testTag("party_contact_input")
            )
        }

        // Row 2b: Designation (Customer/Lead only) | Mobile No. | Whatsapp No.
        if (isCustomerOrLead) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = "Designation",
                    placeholder = "Designation",
                    modifier = Modifier.weight(1f).testTag("party_designation_input")
                )
                ErpTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = "Mobile No.",
                    placeholder = "Mobile No.",
                    keyboardType = KeyboardType.Phone,
                    modifier = Modifier.weight(1f).testTag("party_mobile_input")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it },
                    label = "Whatsapp No.",
                    placeholder = "Whatsapp No.",
                    keyboardType = KeyboardType.Phone,
                    modifier = Modifier.weight(1f).testTag("party_whatsapp_input")
                )
                ErpTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = "Party Email",
                    placeholder = "Party Email",
                    keyboardType = KeyboardType.Email,
                    modifier = Modifier.weight(1.2f).testTag("party_email_input")
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = "Mobile No.",
                    placeholder = "Mobile No.",
                    keyboardType = KeyboardType.Phone,
                    modifier = Modifier.weight(1f).testTag("party_mobile_input")
                )
                ErpTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it },
                    label = "Whatsapp No.",
                    placeholder = "Whatsapp No.",
                    keyboardType = KeyboardType.Phone,
                    modifier = Modifier.weight(1f).testTag("party_whatsapp_input")
                )
            }
            ErpTextField(
                value = email,
                onValueChange = { email = it },
                label = "Party Email",
                placeholder = "Party Email",
                keyboardType = KeyboardType.Email,
                modifier = Modifier.testTag("party_email_input")
            )
        }

        // Row 3: Credit Days | Registration Type
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = creditDays,
                onValueChange = { creditDays = it.filter { ch -> ch.isDigit() } },
                label = "Credit Days",
                placeholder = "e.g. 30",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(0.75f).testTag("party_credit_days_input")
            )
            ErpDropdownField(
                label = "Registration Type",
                selectedValue = registrationType,
                options = GvplAccountCatalog.REGISTRATION_TYPES,
                onSelect = { registrationType = it },
                modifier = Modifier.weight(1.25f)
            )
        }

        // Row 4: Party GSTIN * + Auto Online Fetch GST Details button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            ErpTextField(
                value = gstin,
                onValueChange = { next ->
                    val cleaned = next.uppercase().replace(" ", "").take(15)
                    gstin = cleaned
                    if (cleaned.length < 15) {
                        gstLookupResult = null
                    }
                },
                label = if (gstRequired) "Party GSTIN * (Auto-Fetch on 15 chars)" else "Party GSTIN (Auto-Fetch)",
                placeholder = "24AAKCG2599R1ZP",
                modifier = Modifier.weight(1f).testTag("party_gstin_input")
            )
            OutlinedButton(
                onClick = { triggerOnlineGstLookup(gstin) },
                enabled = !gstFetching,
                modifier = Modifier
                    .height(50.dp)
                    .testTag("party_gstin_verify_btn"),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.accentPrimary),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                if (gstFetching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = t.accentPrimary)
                } else {
                    Text("Fetch GST", color = t.accentPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto-fills Legal Name, Address, City, Pin Code, State & PAN",
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
            TextButton(
                onClick = { showGstApiKeyRow = !showGstApiKeyRow },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
            ) {
                Text(
                    if (showGstApiKeyRow) "Hide API Key" else "GST API Key",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.accentPrimary
                )
            }
        }

        if (showGstApiKeyRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                ErpTextField(
                    value = gstApiKeyDraft,
                    onValueChange = { gstApiKeyDraft = it },
                    label = "Optional GSTINCheck API Key",
                    placeholder = "Paste key for guaranteed live address fill",
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        GstLookupService.saveApiKey(context, gstApiKeyDraft)
                        showGstApiKeyRow = false
                        if (gstin.length == 15) triggerOnlineGstLookup(gstin)
                    },
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("Save", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        gstLookupResult?.let { vr ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = if (vr.valid) t.successBg else t.dangerBg,
                border = BorderStroke(1.dp, if (vr.valid) t.successBorder else t.dangerBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = vr.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vr.valid) t.successInk else t.dangerInk
                    )
                    if (vr.valid && (vr.entityType.isNotBlank() || vr.taxRegime.isNotBlank())) {
                        Text(
                            text = listOfNotNull(
                                vr.entityType.takeIf { it.isNotBlank() },
                                vr.taxRegime.takeIf { it.isNotBlank() },
                                vr.gstStatus.takeIf { it.isNotBlank() }?.let { "GST: $it" }
                            ).joinToString(" | "),
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                }
            }
        }

        // Row 4b: Party PAN | Distance (Km) (Customer/Lead only) + Currency
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = pan,
                onValueChange = { pan = it.uppercase().take(10) },
                label = "Party PAN",
                placeholder = "PARTY PAN",
                modifier = Modifier.weight(1f).testTag("party_pan_input")
            )
            if (isCustomerOrLead) {
                ErpTextField(
                    value = distanceKm,
                    onValueChange = { distanceKm = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = "Distance (Km)",
                    placeholder = "Distance (Km)",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(0.9f).testTag("party_distance_input")
                )
            }
        }

        val currencySearchOptions = remember(currencyOptions) {
            currencyOptions.map { SearchableOption(it, it) }
        }
        val countrySearchOptions = remember {
            GvplConfigCatalog.COUNTRIES.map { SearchableOption(it, it) }
        }
        val stateSearchOptions = remember {
            GvplConfigCatalog.INDIAN_STATES.map { SearchableOption(it, it) }
        }

        ErpSearchableDropdownField(
            label = "Currency",
            selectedValue = selectedCurrencyDisplay,
            options = currencySearchOptions,
            onSelect = { selectedCurrencyDisplay = it },
            addNewLabel = "+ Add / Edit Currency in Config",
            onAddNew = { onNavigateToCreator("Account Form", ErpDestination.CONFIGURATION, "CURRENCY") },
            testTag = "party_currency_picker"
        )

        HorizontalDivider(color = t.border)

        // Row 5: Country * | State *
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpSearchableDropdownField(
                label = "Country *",
                selectedValue = country,
                options = countrySearchOptions,
                onSelect = { country = it },
                allowCustom = true,
                modifier = Modifier.weight(1f),
                testTag = "party_country_picker"
            )
            ErpSearchableDropdownField(
                label = "State *",
                selectedValue = state,
                options = stateSearchOptions,
                onSelect = { state = it },
                allowCustom = true,
                modifier = Modifier.weight(1f),
                testTag = "party_state_picker"
            )
        }

        // Row 5b: City * | Pincode *
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = city,
                onValueChange = { city = it },
                label = "City *",
                placeholder = "City",
                modifier = Modifier.weight(1.2f).testTag("party_city_input")
            )
            ErpTextField(
                value = pincode,
                onValueChange = { pincode = it.filter { ch -> ch.isDigit() }.take(10) },
                label = "Pincode *",
                placeholder = "Pincode",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(0.8f).testTag("party_pincode_input")
            )
        }

        // Row 6: Address + Active status switch
        ErpTextField(
            value = address,
            onValueChange = { address = it },
            label = "Address",
            placeholder = "Address",
            singleLine = false,
            minLines = 3,
            modifier = Modifier.testTag("party_address_input")
        )
        HorizontalDivider(color = t.border)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (active) "Active Account" else "Inactive Account",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) t.successInk else t.warningInk
                )
                Text(
                    text = if (active) "Visible in Purchase, Sales & Dispatch pickers." else "Archived — hidden from new entries while preserving history.",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textSecondary
                )
            }
            Switch(
                checked = active,
                onCheckedChange = { active = it },
                modifier = Modifier.testTag("party_active_switch")
            )
        }
    }
}

/**
 * Contact Details Modal (triggered by cyan Contact Details action button on Customer/Supplier/Vendor rows).
 * Displays primary contact with direct Call / WhatsApp / Email launch + lets users manage extra contacts.
 */
@Composable
fun PartyContactsDialog(
    party: PartyRecord,
    readOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val contacts = remember(party.id, party.extraContacts) {
        mutableStateListOf<PartyContactItem>().apply {
            addAll(GvplAccountCatalog.parseExtraContacts(party.extraContacts))
        }
    }
    var newName by remember { mutableStateOf("") }
    var newDesig by remember { mutableStateOf("") }
    var newMobile by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Contact Details — ${party.companyName}",
        confirmLabel = if (readOnly) "Close" else "Save Contacts",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            if (readOnly) onDismiss()
            else onSave(party.copy(extraContacts = GvplAccountCatalog.serializeExtraContacts(contacts)))
        }
    ) {
        // Primary contact summary + quick mobile Call / WhatsApp / Email actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(t.headerSurface)
                .border(1.dp, t.border, RoundedCornerShape(6.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Primary Contact", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                StatusBadge(label = party.partyType, tone = BadgeTone.INFO)
            }
            KeyValueLine("Contact Person", party.contactPerson.ifBlank { "-" })
            if (party.designation.isNotBlank()) KeyValueLine("Designation", party.designation)
            KeyValueLine("Mobile", party.mobile.ifBlank { "-" }, isMono = true)
            KeyValueLine("WhatsApp", party.whatsapp.ifBlank { party.mobile.ifBlank { "-" } }, isMono = true)
            KeyValueLine("Email", party.email.ifBlank { "-" })

            val dialNumber = party.mobile.ifBlank { party.whatsapp }
            val waNumber = party.whatsapp.ifBlank { party.mobile }
            if (dialNumber.isNotBlank() || party.email.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dialNumber.isNotBlank()) {
                        OutlinedButton(
                            onClick = { launchPhoneDialer(context, dialNumber) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.accentPrimary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Call", color = t.accentPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (waNumber.isNotBlank()) {
                        OutlinedButton(
                            onClick = { launchWhatsApp(context, waNumber) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.successInk),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("WhatsApp", color = t.successInk, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (party.email.isNotBlank()) {
                        OutlinedButton(
                            onClick = { launchEmail(context, party.email) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.border),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Email", color = t.textPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = t.border)
        Text("Additional Contacts (${contacts.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.textPrimary)

        if (contacts.isEmpty()) {
            Text("No additional contact persons added yet.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
        } else {
            contacts.forEachIndexed { idx, c ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(t.cardSurface)
                        .border(1.dp, t.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = listOf(c.name, c.designation).filter { it.isNotBlank() }.joinToString(" — "),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = t.textPrimary
                        )
                        val info = listOf(c.mobile, c.email).filter { it.isNotBlank() }.joinToString(" | ")
                        if (info.isNotBlank()) {
                            Text(info, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                        }
                    }
                    if (!readOnly) {
                        IconButton(onClick = { contacts.removeAt(idx) }) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove contact", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (!readOnly) {
            HorizontalDivider(color = t.border)
            Text("Add Contact Person", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.accentPrimary)
            contactError?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp),
                    color = t.dangerBg,
                    border = BorderStroke(1.dp, t.dangerBorder)
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = t.dangerInk, modifier = Modifier.padding(8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(newName, { newName = it; contactError = null }, "Name *", modifier = Modifier.weight(1f))
                ErpTextField(newDesig, { newDesig = it }, "Role / Desig.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(newMobile, { newMobile = it; contactError = null }, "Mobile No.", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
                ErpTextField(newEmail, { newEmail = it; contactError = null }, "Email", keyboardType = KeyboardType.Email, modifier = Modifier.weight(1f))
            }
            OutlinedButton(
                onClick = {
                    val candidate = PartyContactItem(newName.trim(), newDesig.trim(), newMobile.trim(), newEmail.trim())
                    val check = AccountValidation.validateContactToAdd(candidate, contacts)
                    if (!check.isValid) {
                        contactError = check.hardErrors.first()
                        return@OutlinedButton
                    }
                    contactError = null
                    contacts.add(candidate)
                    newName = ""
                    newDesig = ""
                    newMobile = ""
                    newEmail = ""
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.accentPrimary)
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add to Contact List", color = t.accentPrimary)
            }
        }
    }
}

/**
 * GST & Branch Delivery Details Modal (triggered by dark-gear GST Details action button on every row).
 */
@Composable
fun PartyGstDetailsDialog(
    party: PartyRecord,
    readOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val branches = remember(party.id, party.gstDetails) {
        mutableStateListOf<PartyGstBranchItem>().apply {
            addAll(GvplAccountCatalog.parseGstBranches(party.gstDetails))
        }
    }
    var branchGstin by remember { mutableStateOf("") }
    var branchState by remember { mutableStateOf(party.state.ifBlank { "Gujarat" }) }
    var branchCity by remember { mutableStateOf("") }
    var branchPincode by remember { mutableStateOf("") }
    var branchAddress by remember { mutableStateOf("") }
    var verifyMsg by remember { mutableStateOf<String?>(null) }
    var branchError by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "GST & Delivery Details — ${party.companyName}",
        confirmLabel = if (readOnly) "Close" else "Save GST Details",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            if (readOnly) onDismiss()
            else onSave(party.copy(gstDetails = GvplAccountCatalog.serializeGstBranches(branches)))
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(t.headerSurface)
                .border(1.dp, t.border, RoundedCornerShape(6.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Primary Tax Registration", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.accentPrimary)
            KeyValueLine("Registration Type", GvplAccountCatalog.normalizeRegistrationType(party.registrationType))
            KeyValueLine("Primary GSTIN", party.gstin.ifBlank { "-" }, isMono = true)
            KeyValueLine("PAN", party.pan.ifBlank { "-" }, isMono = true)
            KeyValueLine("Billing Location", listOf(party.city, party.state, party.pincode).filter { it.isNotBlank() }.joinToString(", ").ifBlank { "-" })
        }

        HorizontalDivider(color = t.border)
        Text("Additional Branch GSTINs / Delivery Addresses (${branches.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.textPrimary)

        if (branches.isEmpty()) {
            Text("No additional branch GSTINs or delivery locations recorded.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
        } else {
            branches.forEachIndexed { idx, br ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(t.cardSurface)
                        .border(1.dp, t.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(br.gstin.ifBlank { "Delivery Branch #${idx + 1}" }, style = MonoCodeStyle, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                        Text(
                            text = listOf(br.city, br.state, br.pincode).filter { it.isNotBlank() }.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                        if (br.deliveryAddress.isNotBlank()) {
                            Text(br.deliveryAddress, style = MaterialTheme.typography.bodySmall, color = t.textPrimary)
                        }
                    }
                    if (!readOnly) {
                        IconButton(onClick = { branches.removeAt(idx) }) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove branch", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (!readOnly) {
            HorizontalDivider(color = t.border)
            Text("Add Branch GSTIN / Delivery Location", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.accentPrimary)
            branchError?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp),
                    color = t.dangerBg,
                    border = BorderStroke(1.dp, t.dangerBorder)
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = t.dangerInk, modifier = Modifier.padding(8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                ErpTextField(
                    value = branchGstin,
                    onValueChange = { branchGstin = it.uppercase().replace(" ", "").take(15); verifyMsg = null; branchError = null },
                    label = "Branch GSTIN",
                    placeholder = "15-char GSTIN",
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val res = GvplAccountCatalog.verifyIndianGstin(branchGstin)
                        verifyMsg = res.message
                        if (res.valid && res.stateName in GvplConfigCatalog.INDIAN_STATES) {
                            branchState = res.stateName
                        }
                    },
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, t.accentPrimary)
                ) {
                    Text("Verify", color = t.accentPrimary)
                }
            }
            verifyMsg?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpSearchableDropdownField(
                    label = "State",
                    selectedValue = branchState,
                    options = GvplConfigCatalog.INDIAN_STATES.map { SearchableOption(it, it) },
                    onSelect = { branchState = it },
                    modifier = Modifier.weight(1f),
                    testTag = "branch_state_picker"
                )
                ErpTextField(branchCity, { branchCity = it }, "City", modifier = Modifier.weight(1f))
            }
            ErpTextField(branchPincode, { branchPincode = it.filter { ch -> ch.isDigit() }.take(10); branchError = null }, "Pincode", keyboardType = KeyboardType.Number)
            ErpTextField(branchAddress, { branchAddress = it; branchError = null }, "Delivery Address", singleLine = false, minLines = 2)
            OutlinedButton(
                onClick = {
                    val candidate = PartyGstBranchItem(branchGstin.trim().uppercase(), branchState, branchCity.trim(), branchPincode.trim(), branchAddress.trim())
                    val check = AccountValidation.validateGstBranchToAdd(candidate, branches, party.gstin)
                    if (!check.isValid) {
                        branchError = check.hardErrors.first()
                        return@OutlinedButton
                    }
                    branchError = null
                    verifyMsg = check.softWarnings.firstOrNull()
                    branches.add(candidate)
                    branchGstin = ""
                    branchCity = ""
                    branchPincode = ""
                    branchAddress = ""
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.accentPrimary)
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Branch GSTIN", color = t.accentPrimary)
            }
        }
    }
}

/**
 * Vendor Jobwork Processes & Rate Card Modal (triggered by the 5th emerald green action icon on Vendor rows).
 */
@Composable
fun VendorProcessesDialog(
    vendor: PartyRecord,
    stageOptions: List<String> = ErpConstants.PROCESS_STAGES,
    readOnly: Boolean = false,
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val processes = remember(vendor.id) {
        mutableStateListOf<VendorProcessRateItem>().apply {
            addAll(GvplAccountCatalog.parseVendorProcesses(vendor.vendorProcesses))
        }
    }
    var selectedProcess by remember { mutableStateOf(stageOptions.firstOrNull() ?: ErpConstants.PROCESS_STAGES.first()) }
    var rateStr by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("NOS") }
    var remark by remember { mutableStateOf("") }
    var processError by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = "Vendor Processes — ${vendor.companyName}",
        confirmLabel = if (readOnly) "Close" else "Save Processes",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            if (readOnly) onDismiss()
            else onSave(vendor.copy(vendorProcesses = GvplAccountCatalog.serializeVendorProcesses(processes)))
        }
    ) {
        Text(
            text = "Assign outsourced manufacturing operations & agreed jobwork rates for Outsource Challans (VC).",
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )

        if (processes.isEmpty()) {
            Text("No jobwork processes assigned to this vendor yet.", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
        } else {
            processes.forEachIndexed { idx, pr ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(t.cardSurface)
                        .border(1.dp, t.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pr.processName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                        val rateText = if (pr.ratePerUnit.isNotBlank()) "INR ${pr.ratePerUnit} / ${pr.unit}" else "Standard rate (${pr.unit})"
                        val sub = listOf(rateText, pr.remark).filter { it.isNotBlank() }.joinToString(" | ")
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    }
                    if (!readOnly) {
                        IconButton(onClick = { processes.removeAt(idx) }) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove process", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (!readOnly) {
            HorizontalDivider(color = t.border)
            Text("Assign Jobwork Process", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.accentPrimary)
            processError?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(6.dp),
                    color = t.dangerBg,
                    border = BorderStroke(1.dp, t.dangerBorder)
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = t.dangerInk, modifier = Modifier.padding(8.dp))
                }
            }
            ErpSearchableDropdownField(
                label = "Process Stage",
                selectedValue = selectedProcess,
                options = remember(stageOptions) { stageOptions.distinct().map { SearchableOption(it, it) } },
                onSelect = { selectedProcess = it; processError = null },
                allowCustom = true,
                addNewLabel = "+ Add Process Stage in Production",
                onAddNew = { onNavigateToCreator("Vendor Processes", ErpDestination.PRODUCTION, "PROCESS") },
                testTag = "vendor_process_picker"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = rateStr,
                    onValueChange = { rateStr = it.filter { ch -> ch.isDigit() || ch == '.' }; processError = null },
                    label = "Jobwork Rate (INR)",
                    placeholder = "e.g. 42.00",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1.2f)
                )
                ErpDropdownField("Unit", unit, listOf("NOS", "KG", "SET", "LOT", "HR"), { unit = it }, Modifier.weight(0.8f))
            }
            ErpTextField(remark, { remark = it }, "Specification / Remark", placeholder = "e.g. Hot die forging, lead time 3 days")
            OutlinedButton(
                onClick = {
                    val candidate = VendorProcessRateItem(selectedProcess.trim(), rateStr.trim(), unit, remark.trim())
                    val check = AccountValidation.validateVendorProcessToAdd(candidate, processes)
                    if (!check.isValid) {
                        processError = check.hardErrors.first()
                        return@OutlinedButton
                    }
                    processError = null
                    processes.add(candidate)
                    rateStr = ""
                    remark = ""
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, t.successInk)
            ) {
                Icon(GvplIcons.Plus, contentDescription = null, tint = t.successInk, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Assign Process", color = t.successInk)
            }
        }
    }
}

@Composable
fun PartySettingsDialog(
    party: PartyRecord,
    configMasters: List<ConfigMasterRecord>,
    readOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (PartyRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val initialDefaults = remember(party.id, party.partyType, party.ledgerGroup, party.tdsApplicable, party.tdsPercent, party.tcsApplicable, party.tcsPercent) {
        ErpValidation.resolvePartyTaxDefaults(party)
    }
    var ledgerGroup by remember(party.id) { mutableStateOf(initialDefaults.ledgerGroup) }
    var tdsApplicable by remember(party.id) { mutableStateOf(initialDefaults.tdsApplicable) }
    var tdsPercentText by remember(party.id) {
        mutableStateOf(if (initialDefaults.tdsPercent > 0.0) formatCleanNum(initialDefaults.tdsPercent) else "")
    }
    var tcsApplicable by remember(party.id) { mutableStateOf(initialDefaults.tcsApplicable) }
    var tcsPercentText by remember(party.id) {
        mutableStateOf(if (initialDefaults.tcsPercent > 0.0) formatCleanNum(initialDefaults.tcsPercent) else "")
    }
    var errorText by remember(party.id) { mutableStateOf<String?>(null) }

    val groupOptions = remember(configMasters, party.partyType) {
        val defaults = listOf(
            ErpValidation.defaultLedgerGroupForPartyType(party.partyType),
            "Sundry Debtors",
            "Sundry Creditors",
            "Branch / Divisions",
            "Current Assets",
            "Current Liabilities",
            "Direct Expenses",
            "Indirect Expenses"
        )
        val fromConfig = configMasters
            .filter { it.masterType.equals("LEDGER_GROUP", true) || it.masterType.equals("GROUP", true) }
            .mapNotNull { it.name.trim().takeIf(String::isNotBlank) }
        (defaults + fromConfig).distinct().map { SearchableOption(it, it, "Ledger Account Group") }
    }

    ErpFormDialog(
        title = "Party Settings — ${party.companyName}",
        confirmLabel = if (readOnly) "Close" else "Save Settings",
        onDismiss = onDismiss,
        confirmEnabled = readOnly || ledgerGroup.isNotBlank(),
        onConfirm = {
            if (readOnly) {
                onDismiss()
                return@ErpFormDialog
            }
            val (check, tdsVal, tcsVal) = AccountValidation.validatePartySettings(
                ledgerGroup = ledgerGroup,
                tdsApplicable = tdsApplicable,
                tdsPercentText = tdsPercentText,
                tcsApplicable = tcsApplicable,
                tcsPercentText = tcsPercentText
            )
            if (!check.isValid) {
                errorText = check.hardErrors.first()
                return@ErpFormDialog
            }
            onSave(
                party.copy(
                    ledgerGroup = ledgerGroup.trim().ifBlank { ErpValidation.defaultLedgerGroupForPartyType(party.partyType) },
                    tdsApplicable = tdsApplicable,
                    tdsPercent = if (tdsApplicable) tdsVal else 0.0,
                    tcsApplicable = tcsApplicable,
                    tcsPercent = if (tcsApplicable) tcsVal else 0.0
                )
            )
        }
    ) {
        if (!errorText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.dangerInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.headerSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Accounting & Tax Defaults (${party.partyType})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                Text(
                    if (readOnly) "Read-only view — Account Master modify permission required to change settings."
                    else "Auto-applied when creating Purchase Orders, Bills, and Finance Vouchers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
            }
        }
        if (readOnly) {
            KeyValueLine("Unit Ledger Group", ledgerGroup)
            KeyValueLine("TDS Applicable", if (tdsApplicable) "YES (${formatCleanNum(tdsPercentText.toDoubleOrNull() ?: 0.0)}%)" else "NO")
            KeyValueLine("TCS Applicable", if (tcsApplicable) "YES (${formatCleanNum(tcsPercentText.toDoubleOrNull() ?: 0.0)}%)" else "NO")
        } else {
            ErpSearchableDropdownField(
                label = "Unit Ledger Group *",
                selectedValue = ledgerGroup,
                options = groupOptions,
                onSelect = { ledgerGroup = it },
                allowCustom = true,
                testTag = "party_settings_group_picker"
            )
            HorizontalDivider(color = t.border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("TDS Applicable", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                    Text("Deduct Tax at Source by default on bills/POs", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                }
                Switch(
                    checked = tdsApplicable,
                    onCheckedChange = {
                        tdsApplicable = it
                        errorText = null
                        if (it && tdsPercentText.isBlank()) tdsPercentText = "1"
                    },
                    modifier = Modifier.testTag("party_settings_tds_switch")
                )
            }
            if (tdsApplicable) {
                ErpTextField(
                    value = tdsPercentText,
                    onValueChange = { tdsPercentText = it.filter { ch -> ch.isDigit() || ch == '.' }; errorText = null },
                    label = "Default TDS %",
                    placeholder = "e.g. 1.0 or 2.0",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("party_settings_tds_pct_input")
                )
            }
            HorizontalDivider(color = t.border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("TCS Applicable", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                    Text("Collect Tax at Source by default on invoices/POs", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                }
                Switch(
                    checked = tcsApplicable,
                    onCheckedChange = {
                        tcsApplicable = it
                        errorText = null
                        if (it && tcsPercentText.isBlank()) tcsPercentText = "0.1"
                    },
                    modifier = Modifier.testTag("party_settings_tcs_switch")
                )
            }
            if (tcsApplicable) {
                ErpTextField(
                    value = tcsPercentText,
                    onValueChange = { tcsPercentText = it.filter { ch -> ch.isDigit() || ch == '.' }; errorText = null },
                    label = "Default TCS %",
                    placeholder = "e.g. 0.1 or 1.0",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("party_settings_tcs_pct_input")
                )
            }
        }
    }
}

@Composable
fun ConvertLeadConfirmDialog(
    lead: PartyRecord,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val t = LocalGvplTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = t.cardSurface,
        title = {
            Text("Convert Lead to Customer?", color = t.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                text = "Convert \"${lead.companyName}\" into an active Customer under Sundry Debtors? You can still edit tax or contact details afterwards.",
                color = t.textSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.testTag("confirm_convert_lead_btn")
            ) {
                Text("Convert to Customer", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = t.textSecondary)
            }
        }
    )
}

@Composable
fun DeletePartyConfirmDialog(
    party: PartyRecord,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val t = LocalGvplTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = t.cardSurface,
        title = {
            Text("Delete Account?", color = t.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                text = "Permanently delete ${party.companyName} (${party.partyType}) from Account Master?",
                color = t.textSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = t.dangerInk),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Delete", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = t.textSecondary)
            }
        }
    )
}

internal fun launchPhoneDialer(context: Context, phone: String) {
    val digits = phone.trim()
    if (digits.isBlank()) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")))
    }
}

internal fun launchWhatsApp(context: Context, phone: String) {
    val digits = phone.filter { it.isDigit() }
    if (digits.isBlank()) return
    val normalized = if (digits.length == 10) "91$digits" else digits
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$normalized")))
    }
}

internal fun launchEmail(context: Context, email: String) {
    val clean = email.trim()
    if (clean.isBlank()) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$clean")))
    }
}
