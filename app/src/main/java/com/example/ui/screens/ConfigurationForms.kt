package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMasterRecord
import com.example.data.ConfigurationValidation
import com.example.data.GvplConfigCatalog
import com.example.data.ValveLifecycleEngine
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpTextField
import com.example.ui.components.MetricPill
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import java.text.DecimalFormat

internal fun formatCleanNum(value: Double): String {
    return if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        DecimalFormat("0.##").format(value)
    }
}

/**
 * Routes each Configuration sub-module to its exact field-accurate Add/Edit dialog
 * matching the reference screenshots from gvpl.nbterp.com.
 */
@Composable
fun ConfigMasterSmartFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    when (initial.masterType) {
        "TERMS" -> TermsFormDialog(initial, allMasters, onDismiss, onSave)
        "TRANSPORT" -> TransportFormDialog(initial, allMasters, onDismiss, onSave)
        "HSN" -> HsnMasterFormDialog(initial, allMasters, onDismiss, onSave)
        "TAX" -> TaxMasterFormDialog(initial, allMasters, onDismiss, onSave)
        "TAX_CLASS" -> TaxClassFormDialog(initial, allMasters, onDismiss, onSave)
        "EXPENSE" -> ExpenseMasterFormDialog(initial, allMasters, onDismiss, onSave)
        "GROUP" -> GroupMasterFormDialog(initial, allMasters, onDismiss, onSave)
        "TEST_TYPE" -> TestTypeFormDialog(initial, allMasters, onDismiss, onSave)
        else -> PlantMasterFormDialog(initial, allMasters, onDismiss, onSave)
    }
}

@Composable
private fun TermsFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val isEdit = initial.id.isNotBlank()
    var title by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.category.ifBlank { GvplConfigCatalog.TERMS_TYPES.first() }) }
    var isDefault by remember { mutableStateOf(initial.flagA) }
    var conditions by remember { mutableStateOf(initial.details) }

    val candidate = remember(initial, title, type, isDefault, conditions) {
        initial.copy(
            masterType = "TERMS",
            code = initial.code.ifBlank { "TRM-${title.trim().take(6).uppercase().replace(Regex("[^A-Z0-9]"), "").ifBlank { "NEW" }}" },
            name = title.trim(),
            category = type,
            flagA = isDefault,
            details = conditions.trim(),
            status = "ACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Terms" else "Add Terms",
        confirmLabel = "Save Terms",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = title,
            onValueChange = { title = it },
            label = "Title *",
            placeholder = "e.g., Standard Purchase Terms",
            modifier = Modifier.testTag("terms_title_input")
        )
        ErpDropdownField(
            label = "Type *",
            selectedValue = type,
            options = GvplConfigCatalog.TERMS_TYPES,
            onSelect = { type = it }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(t.headerSurface)
                .clickable { isDefault = !isDefault }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isDefault,
                onCheckedChange = { isDefault = it },
                colors = CheckboxDefaults.colors(checkedColor = t.accentPrimary)
            )
            Column {
                Text("Is Default?", style = MaterialTheme.typography.labelLarge, color = t.textPrimary)
                Text("Automatically attach to new $type documents", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val nextNum = conditions.lines().count { it.trim().isNotEmpty() } + 1
                    conditions = if (conditions.isBlank()) "$nextNum. " else "$conditions\n$nextNum. "
                },
                border = BorderStroke(1.dp, t.border),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("+ Numbered Line", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
            }
            OutlinedButton(
                onClick = {
                    conditions = if (conditions.isBlank()) "- " else "$conditions\n- "
                },
                border = BorderStroke(1.dp, t.border),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("+ Bullet", style = MaterialTheme.typography.labelSmall, color = t.accentPrimary)
            }
        }
        ErpTextField(
            value = conditions,
            onValueChange = { conditions = it },
            label = "Conditions *",
            singleLine = false,
            minLines = 5,
            placeholder = "Enter terms & conditions clause by clause...",
            modifier = Modifier.testTag("terms_conditions_input")
        )
    }
}

@Composable
private fun TransportFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    var transportName by remember { mutableStateOf(initial.name) }
    var transportId by remember { mutableStateOf(ConfigurationValidation.canonicalTransportId(initial)) }
    var address by remember { mutableStateOf(initial.details) }

    val candidate = remember(initial, transportName, transportId, address) {
        initial.copy(
            masterType = "TRANSPORT",
            name = transportName.trim(),
            code = transportId.trim().uppercase(),
            refCode = transportId.trim().uppercase(),
            details = address.trim(),
            status = "ACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Transport" else "Add Transport",
        confirmLabel = "Save Transport",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = transportName,
            onValueChange = { transportName = it },
            label = "Transport Name *",
            placeholder = "e.g., CHAUDHARY PARCEL",
            modifier = Modifier.testTag("transport_name_input")
        )
        ErpTextField(
            value = transportId,
            onValueChange = { transportId = it.uppercase().take(20) },
            label = "Transport ID (GSTIN) *",
            placeholder = "15-digit Transporter GSTIN (e.g., 24AJUPC6391H2ZV)",
            modifier = Modifier.testTag("transport_id_input")
        )
        ErpTextField(
            value = address,
            onValueChange = { address = it },
            label = "Address",
            singleLine = false,
            minLines = 3,
            placeholder = "Transporter hub / office address",
            modifier = Modifier.testTag("transport_address_input")
        )
    }
}

@Composable
private fun HsnMasterFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    var hsnCode by remember { mutableStateOf(initial.code.ifBlank { initial.name }) }
    val (canonicalIgst, _, _) = remember(initial) { ConfigurationValidation.canonicalHsnRates(initial) }
    val initialIgst = if (canonicalIgst > 0.0 || isEdit) canonicalIgst else 18.0
    var gstText by remember { mutableStateOf(formatCleanNum(initialIgst)) }
    var description by remember { mutableStateOf(initial.details.ifBlank { if (initial.name != initial.code) initial.name else "" }) }

    val gstPct = gstText.toDoubleOrNull() ?: 0.0
    val cgst = gstPct / 2.0
    val sgst = gstPct / 2.0
    val igst = gstPct

    val candidate = remember(initial, hsnCode, igst, cgst, sgst, description) {
        initial.copy(
            masterType = "HSN",
            code = hsnCode.trim(),
            name = hsnCode.trim(),
            numericA = igst,
            numericB = cgst,
            numericC = sgst,
            refCode = "${formatCleanNum(igst)}% GST",
            details = description.trim(),
            status = "ACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update HSN" else "Add HSN",
        confirmLabel = "Save HSN",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = hsnCode,
            onValueChange = { hsnCode = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
            label = "HSN Code *",
            placeholder = "e.g., 84818030",
            modifier = Modifier.testTag("hsn_code_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Preset GST %",
                selectedValue = if (GvplConfigCatalog.GST_PERCENT_OPTIONS.any { kotlin.math.abs(it - gstPct) < 0.001 }) {
                    "${formatCleanNum(gstPct)}%"
                } else {
                    "Custom"
                },
                options = GvplConfigCatalog.GST_PERCENT_OPTIONS.map { "${formatCleanNum(it)}%" } + "Custom",
                onSelect = { selected ->
                    if (selected != "Custom") {
                        gstText = selected.replace("%", "")
                    }
                },
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = gstText,
                onValueChange = { gstText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                label = "IGST % *",
                placeholder = "18",
                modifier = Modifier.weight(0.8f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricPill("CGST (%)", "${formatCleanNum(cgst)}%", modifier = Modifier.weight(1f))
            MetricPill("SGST (%)", "${formatCleanNum(sgst)}%", modifier = Modifier.weight(1f))
            MetricPill("IGST (%)", "${formatCleanNum(igst)}%", modifier = Modifier.weight(1f))
        }
        ErpTextField(
            value = description,
            onValueChange = { description = it },
            label = "Description",
            singleLine = false,
            minLines = 3,
            placeholder = "e.g., Industrial Forged & Cast Valves",
            modifier = Modifier.testTag("hsn_desc_input")
        )
    }
}

@Composable
private fun TaxMasterFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    var taxName by remember { mutableStateOf(initial.name) }
    var taxType by remember { mutableStateOf(initial.entryType.ifBlank { initial.category }.ifBlank { "Purchase" }) }
    var calcType by remember { mutableStateOf(initial.calcType.ifBlank { initial.subtitle }.ifBlank { "Basic Amount" }) }
    var ledgerName by remember { mutableStateOf(initial.ledgerName.ifBlank { initial.refCode }) }
    var addDeduct by remember { mutableStateOf(initial.amountEffect.ifBlank { if (initial.flagB || !isEdit) "Add" else "Deduct" }) }
    var activeLabel by remember { mutableStateOf(if (initial.status == "INACTIVE") "Inactive" else "Active") }

    val candidate = remember(initial, taxName, taxType, calcType, ledgerName, addDeduct, activeLabel) {
        initial.copy(
            masterType = "TAX",
            code = initial.code.ifBlank { "${taxName.trim().uppercase().take(8)}-${taxType.first()}" },
            name = taxName.trim(),
            category = taxType,
            entryType = taxType,
            calcType = calcType,
            subtitle = calcType,
            ledgerName = ledgerName.trim(),
            refCode = ledgerName.trim(),
            amountEffect = addDeduct,
            flagB = addDeduct == "Add",
            status = if (activeLabel == "Active") "ACTIVE" else "INACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Tax" else "Add Tax",
        confirmLabel = "Save Tax",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = taxName,
            onValueChange = { taxName = it },
            label = "Tax Name *",
            placeholder = "e.g., CGST, SGST, IGST, TCS, TDS",
            modifier = Modifier.testTag("tax_name_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Tax Type *",
                selectedValue = taxType,
                options = GvplConfigCatalog.ENTRY_TYPES,
                onSelect = { taxType = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Calcu. Type *",
                selectedValue = calcType,
                options = GvplConfigCatalog.TAX_CALC_TYPES,
                onSelect = { calcType = it },
                modifier = Modifier.weight(1f)
            )
        }
        ErpTextField(
            value = ledgerName,
            onValueChange = { ledgerName = it },
            label = "Ledger Name *",
            placeholder = "e.g., CGST (I/P) or CGST (O/P)",
            modifier = Modifier.testTag("tax_ledger_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Add / Deduct *",
                selectedValue = addDeduct,
                options = GvplConfigCatalog.ADD_DEDUCT_OPTIONS,
                onSelect = { addDeduct = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Is Active *",
                selectedValue = activeLabel,
                options = listOf("Active", "Inactive"),
                onSelect = { activeLabel = it },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaxClassFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val isEdit = initial.id.isNotBlank()
    var classType by remember { mutableStateOf(initial.entryType.ifBlank { initial.category }.ifBlank { "Purchase" }) }
    var classCode by remember { mutableStateOf(initial.code.ifBlank { GvplConfigCatalog.TAX_CLASS_CODES.first() }) }
    var className by remember { mutableStateOf(initial.name) }
    var ledgerName by remember { mutableStateOf(initial.ledgerName.ifBlank { initial.refCode }) }
    var isDefault by remember { mutableStateOf(if (initial.flagA) "Yes" else "No") }
    var activeLabel by remember { mutableStateOf(if (initial.status == "INACTIVE") "Inactive" else "Active") }

    val selectedTaxes = remember {
        mutableStateListOf<String>().apply {
            addAll(initial.taxNames.split(",").map { it.trim() }.filter { it.isNotBlank() })
        }
    }
    val selectedExpenses = remember {
        mutableStateListOf<String>().apply {
            addAll(initial.expenseNames.split(",").map { it.trim() }.filter { it.isNotBlank() })
        }
    }

    val availableTaxes = remember(allMasters, classType) {
        allMasters.filter {
            it.masterType == "TAX" &&
                (it.entryType.ifBlank { it.category }.equals(classType, ignoreCase = true) ||
                    it.entryType.isBlank())
        }.map { it.name }.distinct().ifEmpty { listOf("CGST", "SGST", "IGST", "TCS", "TDS") }
    }
    val availableExpenses = remember(allMasters, classType) {
        allMasters.filter {
            it.masterType == "EXPENSE" &&
                (it.entryType.ifBlank { it.category }.equals(classType, ignoreCase = true) ||
                    it.entryType.isBlank())
        }.map { it.name }.distinct().ifEmpty { listOf("ROUNDED OFF", "Freight", "Packing & Forwarding") }
    }

    val candidate = remember(
        initial, classCode, className, classType, ledgerName, selectedTaxes.toList(), selectedExpenses.toList(), isDefault, activeLabel
    ) {
        initial.copy(
            masterType = "TAX_CLASS",
            code = classCode.trim().uppercase(),
            name = className.trim(),
            category = classType,
            entryType = classType,
            ledgerName = ledgerName.trim(),
            refCode = ledgerName.trim(),
            taxNames = selectedTaxes.joinToString(", "),
            expenseNames = selectedExpenses.joinToString(", "),
            flagA = isDefault == "Yes",
            status = if (activeLabel == "Active") "ACTIVE" else "INACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Tax Class" else "Add Tax Class",
        confirmLabel = "Save Tax Class",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Type *",
                selectedValue = classType,
                options = GvplConfigCatalog.ENTRY_TYPES,
                onSelect = { classType = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Class Code *",
                selectedValue = classCode,
                options = (GvplConfigCatalog.TAX_CLASS_CODES + classCode).distinct(),
                onSelect = { classCode = it },
                modifier = Modifier.weight(1.2f)
            )
        }
        ErpTextField(
            value = className,
            onValueChange = { className = it },
            label = "Class Name *",
            placeholder = "e.g., GST Local Purchase",
            modifier = Modifier.testTag("tax_class_name_input")
        )
        ErpTextField(
            value = ledgerName,
            onValueChange = { ledgerName = it },
            label = "Ledger Name *",
            placeholder = "e.g., Purchase Account GST",
            modifier = Modifier.testTag("tax_class_ledger_input")
        )

        // Live multi-select Tax chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Tax Name (Select applicable taxes for $classType)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableTaxes.forEach { tax ->
                    val chosen = tax in selectedTaxes
                    MultiSelectToggleChip(
                        label = tax,
                        selected = chosen,
                        onClick = {
                            if (chosen) selectedTaxes.remove(tax) else selectedTaxes.add(tax)
                        }
                    )
                }
            }
        }

        // Live multi-select Expense chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Expense Name (Select applicable charges)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = t.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableExpenses.forEach { exp ->
                    val chosen = exp in selectedExpenses
                    MultiSelectToggleChip(
                        label = exp,
                        selected = chosen,
                        onClick = {
                            if (chosen) selectedExpenses.remove(exp) else selectedExpenses.add(exp)
                        }
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Is Default *",
                selectedValue = isDefault,
                options = listOf("No", "Yes"),
                onSelect = { isDefault = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Is Active *",
                selectedValue = activeLabel,
                options = listOf("Active", "Inactive"),
                onSelect = { activeLabel = it },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ExpenseMasterFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    var expName by remember { mutableStateOf(initial.name) }
    var entryType by remember { mutableStateOf(initial.entryType.ifBlank { initial.category }.ifBlank { "Sales" }) }
    var ledgerName by remember { mutableStateOf(initial.ledgerName.ifBlank { initial.refCode }) }
    var calcType by remember { mutableStateOf(initial.calcType.ifBlank { initial.subtitle }.ifBlank { "Fixed" }) }
    var defPer by remember { mutableStateOf(if (initial.numericB > 0.0) formatCleanNum(initial.numericB) else "0") }
    var calcOn by remember { mutableStateOf(initial.calcOn.ifBlank { "Basic Amount" }) }
    var amountEffect by remember { mutableStateOf(initial.amountEffect.ifBlank { if (initial.flagB || !isEdit) "Add" else "Deduct" }) }
    var position by remember { mutableStateOf(initial.position.ifBlank { "Before Tax" }) }
    var sequence by remember { mutableStateOf(if (initial.numericA > 0.0) formatCleanNum(initial.numericA) else "1") }
    var activeLabel by remember { mutableStateOf(if (initial.status == "INACTIVE") "Inactive" else "Active") }

    val candidate = remember(
        initial, expName, entryType, ledgerName, calcType, defPer, calcOn, amountEffect, position, sequence, activeLabel
    ) {
        initial.copy(
            masterType = "EXPENSE",
            code = initial.code.ifBlank { "EXP-${expName.trim().uppercase().take(4)}-${entryType.first()}" },
            name = expName.trim(),
            category = entryType,
            entryType = entryType,
            ledgerName = ledgerName.trim(),
            refCode = ledgerName.trim(),
            calcType = calcType,
            subtitle = calcType,
            calcOn = calcOn,
            amountEffect = amountEffect,
            position = position,
            numericA = sequence.toDoubleOrNull() ?: 1.0,
            numericB = defPer.toDoubleOrNull() ?: 0.0,
            flagB = amountEffect == "Add",
            status = if (activeLabel == "Active") "ACTIVE" else "INACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Expense Master" else "Add Expense Master",
        confirmLabel = "Save Expense",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = expName,
            onValueChange = { expName = it },
            label = "Expense Name *",
            placeholder = "e.g., Freight, Packing & Forwarding, ROUNDED OFF",
            modifier = Modifier.testTag("expense_name_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Entry Type *",
                selectedValue = entryType,
                options = GvplConfigCatalog.ENTRY_TYPES,
                onSelect = { entryType = it },
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = sequence,
                onValueChange = { sequence = it.filter { c -> c.isDigit() } },
                label = "Sequence",
                placeholder = "1",
                modifier = Modifier.weight(0.7f)
            )
        }
        ErpTextField(
            value = ledgerName,
            onValueChange = { ledgerName = it },
            label = "Ledger Name *",
            placeholder = "e.g., FREIGHT CHARGES",
            modifier = Modifier.testTag("expense_ledger_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Calcu. Type *",
                selectedValue = calcType,
                options = GvplConfigCatalog.EXPENSE_CALC_TYPES,
                onSelect = { calcType = it },
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = defPer,
                onValueChange = { defPer = it.filter { c -> c.isDigit() || c == '.' } },
                label = "Def. Per (%)",
                placeholder = "0",
                modifier = Modifier.weight(0.8f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Calcu. ON *",
                selectedValue = calcOn,
                options = GvplConfigCatalog.EXPENSE_CALC_ON_OPTIONS,
                onSelect = { calcOn = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Position *",
                selectedValue = position,
                options = GvplConfigCatalog.EXPENSE_POSITIONS,
                onSelect = { position = it },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Amount Effect *",
                selectedValue = amountEffect,
                options = GvplConfigCatalog.ADD_DEDUCT_OPTIONS,
                onSelect = { amountEffect = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Is Active *",
                selectedValue = activeLabel,
                options = listOf("Active", "Inactive"),
                onSelect = { activeLabel = it },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun GroupMasterFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    val existingGroups = remember(allMasters) {
        allMasters.filter { it.masterType == "GROUP" && it.id != initial.id }
    }
    var groupCode by remember { mutableStateOf(initial.code) }
    var groupName by remember { mutableStateOf(initial.name) }
    var parentGroup by remember { mutableStateOf(initial.parentGroup.ifBlank { "Primary (Top Level)" }) }
    var nature by remember { mutableStateOf(initial.nature.ifBlank { initial.category }.ifBlank { "Liabilities" }) }
    var effectIn by remember { mutableStateOf(initial.effectIn.ifBlank { initial.refCode }.ifBlank { "Balance Sheet" }) }
    var seq by remember { mutableStateOf(if (initial.numericA > 0.0) formatCleanNum(initial.numericA) else "1") }

    val parentOptions = remember(existingGroups) {
        listOf("Primary (Top Level)") + existingGroups.map { it.name }.distinct().sorted()
    }

    val cleanParent = if (parentGroup == "Primary (Top Level)") "" else parentGroup
    val candidate = remember(initial, groupCode, groupName, cleanParent, nature, effectIn, seq) {
        initial.copy(
            masterType = "GROUP",
            code = groupCode.trim().uppercase(),
            name = groupName.trim(),
            parentGroup = cleanParent,
            nature = nature,
            effectIn = effectIn,
            category = nature,
            refCode = effectIn,
            numericA = seq.toDoubleOrNull() ?: 1.0,
            status = "ACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Group" else "Add Group",
        confirmLabel = "Save Group",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = groupCode,
                onValueChange = { groupCode = it.uppercase().take(12) },
                label = "Group Code",
                placeholder = "e.g., SC",
                modifier = Modifier.weight(0.8f)
            )
            ErpTextField(
                value = seq,
                onValueChange = { seq = it.filter { c -> c.isDigit() } },
                label = "Seq.",
                placeholder = "1",
                modifier = Modifier.weight(0.6f)
            )
        }
        ErpTextField(
            value = groupName,
            onValueChange = { groupName = it },
            label = "Group Name *",
            placeholder = "e.g., Sundry Creditors",
            modifier = Modifier.testTag("group_name_input")
        )
        ErpDropdownField(
            label = "Parent Group *",
            selectedValue = parentGroup,
            options = parentOptions,
            onSelect = { picked ->
                parentGroup = picked
                val matched = existingGroups.firstOrNull { it.name == picked }
                if (matched != null) {
                    val inheritedNature = matched.nature.ifBlank { matched.category }
                    val inheritedEffect = matched.effectIn.ifBlank { matched.refCode }
                    if (inheritedNature.isNotBlank()) nature = inheritedNature
                    if (inheritedEffect.isNotBlank()) effectIn = inheritedEffect
                }
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Nature *",
                selectedValue = nature,
                options = GvplConfigCatalog.GROUP_NATURES,
                onSelect = { nature = it },
                modifier = Modifier.weight(1f)
            )
            ErpDropdownField(
                label = "Effect IN *",
                selectedValue = effectIn,
                options = GvplConfigCatalog.GROUP_EFFECT_INS,
                onSelect = { effectIn = it },
                modifier = Modifier.weight(1.2f)
            )
        }
    }
}

@Composable
private fun TestTypeFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val t = LocalGvplTheme.current
    val isEdit = initial.id.isNotBlank()
    var testName by remember { mutableStateOf(initial.name) }
    var testRemark by remember { mutableStateOf(initial.details) }
    var slab1 by remember { mutableStateOf(formatCleanNum(initial.numericA)) }
    var slab2 by remember { mutableStateOf(formatCleanNum(initial.numericB)) }
    var slab3 by remember { mutableStateOf(formatCleanNum(initial.numericC)) }

    val candidate = remember(initial, testName, testRemark, slab1, slab2, slab3) {
        initial.copy(
            masterType = "TEST_TYPE",
            code = initial.code.ifBlank { "TT-${testName.trim().take(4).uppercase().replace(Regex("[^A-Z0-9]"), "").ifBlank { "NEW" }}" },
            name = testName.trim(),
            numericA = slab1.toDoubleOrNull() ?: 0.0,
            numericB = slab2.toDoubleOrNull() ?: 0.0,
            numericC = slab3.toDoubleOrNull() ?: 0.0,
            details = testRemark.trim(),
            status = "ACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update Test Type" else "Add Test Type",
        confirmLabel = "Save Test Type",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        ErpTextField(
            value = testName,
            onValueChange = { testName = it },
            label = "Test Name *",
            placeholder = "e.g., Hydrostatic Shell & Seat Test (API 598)",
            modifier = Modifier.testTag("test_type_name_input")
        )
        ErpTextField(
            value = testRemark,
            onValueChange = { testRemark = it },
            label = "Test Remark",
            singleLine = false,
            minLines = 2,
            placeholder = "Testing standard, acceptance criteria, or notes"
        )
        HorizontalDivider(color = t.border)
        Text(
            text = "Sample Detail (Tonnage Sampling Matrix)",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = t.accentPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = slab1,
                onValueChange = { slab1 = it.filter { c -> c.isDigit() || c == '.' } },
                label = "0 to 10 tonne (Pcs)",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = slab2,
                onValueChange = { slab2 = it.filter { c -> c.isDigit() || c == '.' } },
                label = "10-25 tonne (Pcs)",
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = slab3,
                onValueChange = { slab3 = it.filter { c -> c.isDigit() || c == '.' } },
                label = "25 and above (Pcs)",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PlantMasterFormDialog(
    initial: ConfigMasterRecord,
    allMasters: List<ConfigMasterRecord>,
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    val isEdit = initial.id.isNotBlank()
    val label = GvplConfigCatalog.PLANT_MASTER_SECTIONS.firstOrNull { it.first == initial.masterType }?.second ?: initial.masterType
    var code by remember { mutableStateOf(initial.code) }
    var name by remember { mutableStateOf(initial.name) }
    var subtitle by remember { mutableStateOf(initial.subtitle) }
    var colorCode by remember { mutableStateOf(initial.colorCode) }
    var refCode by remember { mutableStateOf(initial.refCode) }
    var details by remember { mutableStateOf(initial.details) }
    var category by remember { mutableStateOf(initial.category) }
    var stepOrder by remember { mutableStateOf(if (initial.numericA > 0.0) formatCleanNum(initial.numericA) else "") }
    var activeLabel by remember { mutableStateOf(if (initial.status == "INACTIVE") "Inactive" else "Active") }
    val isProcessStage = initial.masterType == "PROCESS_STAGE"
    val scopeOptions = remember {
        listOf("") + ValveLifecycleEngine.VALVE_FAMILIES + ValveLifecycleEngine.CATALOG.map { it.name }
    }

    val candidate = remember(initial, code, name, subtitle, colorCode, refCode, details, category, stepOrder, activeLabel) {
        initial.copy(
            code = code.trim().uppercase(),
            name = name.trim(),
            subtitle = subtitle.trim(),
            category = if (isProcessStage) category.trim() else initial.category,
            numericA = if (isProcessStage) stepOrder.toDoubleOrNull() ?: 0.0 else initial.numericA,
            colorCode = colorCode.trim().uppercase(),
            refCode = refCode.trim(),
            details = details.trim(),
            status = if (activeLabel == "Active") "ACTIVE" else "INACTIVE"
        )
    }
    val validation = remember(candidate, allMasters) {
        ConfigurationValidation.validateAndNormalizeConfigMaster(candidate, allMasters)
    }

    ErpFormDialog(
        title = if (isEdit) "Update $label" else "Add $label",
        confirmLabel = "Save $label",
        onDismiss = onDismiss,
        confirmEnabled = validation.isValid,
        onConfirm = { onSave(validation.normalized) }
    ) {
        ConfigValidationBanner(validation.hardErrors, validation.softWarnings)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(code, { code = it.uppercase() }, "Code", Modifier.weight(0.8f))
            ErpDropdownField(
                label = "Status",
                selectedValue = activeLabel,
                options = listOf("Active", "Inactive"),
                onSelect = { activeLabel = it },
                modifier = Modifier.weight(0.9f)
            )
        }
        ErpTextField(name, { name = it }, "Name *")
        ErpTextField(subtitle, { subtitle = it }, "Specification / Timing")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(colorCode, { colorCode = it }, "Colour Code", Modifier.weight(1f))
            ErpTextField(refCode, { refCode = it }, "Reference / Link", Modifier.weight(1f))
        }
        if (isProcessStage) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Valve Family / Scope",
                    selectedValue = category,
                    options = scopeOptions,
                    onSelect = { category = it },
                    modifier = Modifier.weight(1.3f)
                )
                ErpTextField(
                    value = stepOrder,
                    onValueChange = { stepOrder = it.filter { c -> c.isDigit() || c == '.' } },
                    label = "Step Order",
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
        ErpTextField(details, { details = it }, "Details / Remarks", singleLine = false, minLines = 2)
    }
}

@Composable
internal fun ConfigValidationBanner(
    hardErrors: List<String>,
    softWarnings: List<String>
) {
    val t = LocalGvplTheme.current
    if (hardErrors.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            color = t.dangerBg,
            border = BorderStroke(1.dp, t.dangerBorder)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                hardErrors.forEach { err ->
                    Text(
                        text = "• $err",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = t.dangerInk
                    )
                }
            }
        }
    }
    if (softWarnings.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            color = t.warningBg,
            border = BorderStroke(1.dp, t.warningBorder)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Optional reminders (won't block saving):",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = t.warningInk
                )
                Text(
                    text = softWarnings.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.warningInk
                )
            }
        }
    }
}

@Composable
private fun MultiSelectToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val t = LocalGvplTheme.current
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) t.accentContainer else t.cardSurface,
        border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = GvplIcons.Check,
                    contentDescription = null,
                    tint = t.accentPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) t.accentPrimary else t.textPrimary
            )
        }
    }
}
