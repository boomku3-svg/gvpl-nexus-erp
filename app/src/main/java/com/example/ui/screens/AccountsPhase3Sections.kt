package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AccountsGstCapabilities
import com.example.data.AccountsGstValidation
import com.example.data.CompanyInfo
import com.example.data.EnterpriseEngines
import com.example.data.FactoryExpenseRecord
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.Phase3Engines
import com.example.services.ShareAndLabelService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.ErpRowAction
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

private val EXPENSE_CATEGORIES = listOf(
    "ELECTRICITY",
    "DIESEL",
    "FREIGHT",
    "TOOLING",
    "MAINTENANCE",
    "CONSUMABLES",
    "PETTY_CASH",
    "JOBWORK"
)

private val INCOTERMS_LIST = listOf("FOB", "CIF", "CFR", "EXW", "DDP", "FCA")

@Composable
fun ExportInvoicesTabSection(
    viewModel: ErpViewModel,
    search: String,
    vouchers: List<FinanceVoucherRecord>,
    allVouchers: List<FinanceVoucherRecord>,
    parties: List<PartyRecord>,
    company: CompanyInfo,
    fy: String,
    caps: AccountsGstCapabilities,
    onSettle: (FinanceVoucherRecord) -> Unit,
    onCancel: (FinanceVoucherRecord) -> Unit,
    onReopen: (FinanceVoucherRecord) -> Unit
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    var showCreateExport by remember { mutableStateOf(false) }
    var editingExport by remember { mutableStateOf<FinanceVoucherRecord?>(null) }

    val exportInvoices = remember(vouchers, search) {
        vouchers.filter {
            (it.voucherType == "EXPORT_INVOICE" || it.isExport) &&
                (search.isBlank() ||
                    it.voucherNo.contains(search, true) ||
                    it.partyName.contains(search, true) ||
                    it.shippingBillNo.contains(search, true) ||
                    it.portOfDischarge.contains(search, true))
        }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 84.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("International Valve Exports (USD / EUR)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "LUT: ${company.exportLutNo.ifBlank { "Set LUT No in Company Info" }} | Port: ${company.defaultPortOfLoading.ifBlank { "Mundra Sea Port, Gujarat" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMeta
                        )
                    }
                    if (caps.canWrite || caps.isAdmin) {
                        Button(
                            onClick = { showCreateExport = true },
                            modifier = Modifier.testTag("new_export_invoice_btn")
                        ) {
                            Icon(Icons.Default.Public, contentDescription = "New Export Invoice", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Export")
                        }
                    }
                }
            }
        }

        if (exportInvoices.isEmpty()) {
            item {
                Text(
                    "No Export Commercial Invoices recorded for FY $fy yet. Tap New Export to issue a USD/EUR Commercial Invoice & Crate Packing List.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }

        items(exportInvoices, key = { it.id }) { inv ->
            val party = parties.firstOrNull { it.companyName.equals(inv.partyName, true) }
            val curr = inv.currency.ifBlank { "USD" }
            val fx = inv.exchangeRate.takeIf { it > 0.0 } ?: 84.0
            val crates = Phase3Engines.parseExportCrates(inv.packingCratesJson)
            val isCancelled = AccountsGstValidation.isVoucherCancelled(inv)
            val hasIrn = AccountsGstValidation.hasIrn(inv)
            val canEdit = AccountsGstValidation.canEditVoucher(inv, caps)
            val canDelete = AccountsGstValidation.canDeleteVoucher(inv, caps)
            val canCancel = AccountsGstValidation.canCancelVoucher(inv, caps)
            val canReopen = AccountsGstValidation.canReopenVoucher(inv, caps)
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(inv.voucherNo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (hasIrn) {
                                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                                    Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Lock, contentDescription = "IRN Locked", modifier = Modifier.size(11.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("IRN", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Surface(
                                color = when (inv.status) {
                                    "PAID" -> extras.successBg
                                    "PARTIAL" -> extras.warningBg
                                    "CANCELLED" -> MaterialTheme.colorScheme.surfaceVariant
                                    else -> extras.dangerBg
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(inv.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(inv.partyName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Date: ${inv.voucherDate} | ${inv.incoterms.ifBlank { "FOB" }} | ${inv.portOfLoading.ifBlank { "Mundra" }} -> ${inv.portOfDischarge.ifBlank { "Overseas" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    Text(
                        "${inv.lutOrIgstType.ifBlank { "LUT" }} | SB: ${inv.shippingBillNo.ifBlank { "Pending" }} | Crates: ${crates.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("$curr ${fmtPhase3(inv.netAmount)} (FX ${fmtPhase3(fx)})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text("INR ${fmtPhase3(inv.netAmount * fx)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    AdaptiveRowActions(
                        actions = buildList {
                            add(
                                ErpRowAction(
                                    id = "print_export_ci_${inv.id}",
                                    label = "Commercial Invoice PDF",
                                    shortLabel = "Commercial Inv",
                                    icon = Icons.Default.Print,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.DEFAULT,
                                    testTag = "print_export_ci_${inv.id}",
                                    onClick = { ShareAndLabelService.printExportCommercialInvoicePdf(context, company, inv, party) }
                                )
                            )
                            add(
                                ErpRowAction(
                                    id = "print_export_pl_${inv.id}",
                                    label = "Export Packing List PDF",
                                    shortLabel = "Packing List",
                                    icon = Icons.Default.Inventory2,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.DEFAULT,
                                    testTag = "print_export_pl_${inv.id}",
                                    onClick = { ShareAndLabelService.printExportPackingListPdf(context, company, inv, party) }
                                )
                            )
                            if (!isCancelled && inv.balanceAmount > 0.5 && (caps.canModify || caps.isAdmin)) {
                                add(
                                    ErpRowAction(
                                        id = "settle_export_${inv.id}",
                                        label = "Record Receipt",
                                        shortLabel = "Receipt",
                                        icon = Icons.Default.Payments,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.SUCCESS,
                                        testTag = "settle_export_${inv.id}",
                                        onClick = { onSettle(inv) }
                                    )
                                )
                            }
                            if (!isCancelled && !inv.status.equals("UNPAID", true) && (caps.canModify || caps.isAdmin)) {
                                add(
                                    ErpRowAction(
                                        id = "reverse_export_${inv.id}",
                                        label = "Reverse Stage (Reopen Unpaid)",
                                        shortLabel = "Reverse Stage",
                                        icon = Icons.Default.Restore,
                                        group = RowActionGroup.REVERSE,
                                        tone = RowActionTone.WARNING,
                                        testTag = "reverse_export_${inv.id}",
                                        onClick = { viewModel.reverseWorkflowRecord("finance_vouchers", inv.id, inv.voucherNo) }
                                    )
                                )
                            }
                            if (canEdit) {
                                add(
                                    ErpRowAction(
                                        id = "edit_export_${inv.id}",
                                        label = "Edit Export Invoice",
                                        shortLabel = "Edit",
                                        icon = Icons.Default.Edit,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.PRIMARY,
                                        iconOnlyInline = true,
                                        testTag = "edit_export_${inv.id}",
                                        onClick = { editingExport = inv }
                                    )
                                )
                            }
                            if (canCancel) {
                                add(
                                    ErpRowAction(
                                        id = "cancel_export_${inv.id}",
                                        label = "Cancel Export Invoice",
                                        shortLabel = "Cancel",
                                        icon = Icons.Default.Block,
                                        group = RowActionGroup.REVERSE,
                                        tone = RowActionTone.DANGER,
                                        iconOnlyInline = true,
                                        testTag = "cancel_export_${inv.id}",
                                        onClick = { onCancel(inv) }
                                    )
                                )
                            }
                            if (canReopen) {
                                add(
                                    ErpRowAction(
                                        id = "reopen_export_${inv.id}",
                                        label = "Reopen Export Invoice",
                                        shortLabel = "Reopen",
                                        icon = Icons.Default.Restore,
                                        group = RowActionGroup.REVERSE,
                                        tone = RowActionTone.PRIMARY,
                                        iconOnlyInline = true,
                                        testTag = "reopen_export_${inv.id}",
                                        onClick = { onReopen(inv) }
                                    )
                                )
                            }
                            add(
                                ErpRowAction(
                                    id = "wa_export_${inv.id}",
                                    label = "Share WhatsApp",
                                    shortLabel = "WhatsApp",
                                    icon = Icons.Default.Share,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.DEFAULT,
                                    iconOnlyInline = true,
                                    testTag = "wa_export_${inv.id}",
                                    onClick = {
                                        val msg = "GVPL Export Commercial Invoice ${inv.voucherNo} (${inv.voucherDate})\nBuyer: ${inv.partyName}\nTotal: $curr ${fmtPhase3(inv.netAmount)} (${inv.incoterms})\nPort: ${inv.portOfLoading} -> ${inv.portOfDischarge}"
                                        ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", msg)
                                    }
                                )
                            )
                            add(
                                ErpRowAction(
                                    id = "email_export_${inv.id}",
                                    label = "Share Email",
                                    shortLabel = "Email",
                                    icon = Icons.Default.Email,
                                    group = RowActionGroup.SAFE,
                                    tone = RowActionTone.DEFAULT,
                                    iconOnlyInline = true,
                                    testTag = "email_export_${inv.id}",
                                    onClick = {
                                        val body = "Dear ${inv.partyName},\n\nExport Commercial Invoice ${inv.voucherNo} dated ${inv.voucherDate}.\nAmount: $curr ${fmtPhase3(inv.netAmount)} (${inv.incoterms})\nPort of Loading: ${inv.portOfLoading}\nPort of Discharge: ${inv.portOfDischarge}\n\nRegards,\n${company.companyName}"
                                        ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "Export Commercial Invoice ${inv.voucherNo} - ${company.companyName}", body)
                                    }
                                )
                            )
                            if (canDelete) {
                                add(
                                    ErpRowAction(
                                        id = "delete_export_${inv.id}",
                                        label = "Delete Export Invoice",
                                        shortLabel = "Delete",
                                        icon = Icons.Default.Delete,
                                        group = RowActionGroup.DELETE,
                                        tone = RowActionTone.DANGER,
                                        iconOnlyInline = true,
                                        testTag = "delete_export_${inv.id}",
                                        onClick = { viewModel.deleteFinanceVoucher(inv) }
                                    )
                                )
                            }
                        },
                        menuTag = "export_actions_${inv.id}"
                    )
                }
            }
        }
    }

    if (showCreateExport || editingExport != null) {
        CreateExportInvoiceDialog(
            fy = fy,
            existingVoucher = editingExport,
            existingVouchers = allVouchers,
            company = company,
            parties = parties,
            isAdmin = caps.isAdmin,
            onDismiss = {
                showCreateExport = false
                editingExport = null
            },
            onSave = { rec, overrideReason ->
                viewModel.saveFinanceVoucher(rec, overrideReason)
                showCreateExport = false
                editingExport = null
            }
        )
    }
}

@Composable
private fun CreateExportInvoiceDialog(
    fy: String,
    existingVoucher: FinanceVoucherRecord?,
    existingVouchers: List<FinanceVoucherRecord>,
    company: CompanyInfo,
    parties: List<PartyRecord>,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onSave: (FinanceVoucherRecord, String) -> Unit
) {
    val isEdit = existingVoucher != null
    val today = remember { GvplSalesCatalog.todayIso() }
    val initLines = remember(existingVoucher) {
        existingVoucher?.let { EnterpriseEngines.parseVoucherLines(it.itemsJson) } ?: emptyList()
    }
    val initCrates = remember(existingVoucher) {
        existingVoucher?.let { Phase3Engines.parseExportCrates(it.packingCratesJson) } ?: emptyList()
    }
    var partyName by remember { mutableStateOf(existingVoucher?.partyName ?: parties.firstOrNull { it.currency != "INR" }?.companyName ?: parties.firstOrNull()?.companyName ?: "") }
    var currency by remember { mutableStateOf(existingVoucher?.currency?.ifBlank { "USD" } ?: "USD") }
    var exchangeRate by remember { mutableStateOf(existingVoucher?.exchangeRate?.takeIf { it > 0.0 }?.toString() ?: "84.00") }
    var incoterms by remember { mutableStateOf(existingVoucher?.incoterms?.ifBlank { "FOB" } ?: "FOB") }
    var lutType by remember {
        mutableStateOf(
            when {
                existingVoucher?.lutOrIgstType?.equals("IGST", true) == true -> "IGST"
                existingVoucher?.lutOrIgstType?.contains("WITH_IGST", true) == true -> "IGST"
                else -> "LUT"
            }
        )
    }
    var portOfLoading by remember { mutableStateOf(existingVoucher?.portOfLoading?.ifBlank { company.defaultPortOfLoading.ifBlank { "Mundra Sea Port, Gujarat" } } ?: company.defaultPortOfLoading.ifBlank { "Mundra Sea Port, Gujarat" }) }
    var portOfDischarge by remember { mutableStateOf(existingVoucher?.portOfDischarge ?: "") }
    var shippingBillNo by remember { mutableStateOf(existingVoucher?.shippingBillNo ?: "") }
    var soNo by remember { mutableStateOf(existingVoucher?.soOrPoNo ?: "") }
    var itemDesc by remember { mutableStateOf(initLines.firstOrNull()?.itemName ?: "Forged Steel Gate Valve 2\" 800# A105") }
    var hsnCode by remember { mutableStateOf(initLines.firstOrNull()?.hsnCode ?: "84818030") }
    var qtyStr by remember { mutableStateOf(initLines.firstOrNull()?.qty?.toString() ?: "10") }
    var rateStr by remember { mutableStateOf(initLines.firstOrNull()?.rate?.toString() ?: "") }
    var freightStr by remember { mutableStateOf(existingVoucher?.freightAmount?.toString() ?: "0") }
    var crateNo by remember { mutableStateOf(initCrates.firstOrNull()?.crateNo ?: "CRATE-01") }
    var crateDims by remember { mutableStateOf(initCrates.firstOrNull()?.dimensionsCm ?: "120 x 100 x 90 cm") }
    var crateNetWt by remember { mutableStateOf(initCrates.firstOrNull()?.netWeightKg?.toString() ?: "0") }
    var crateGrossWt by remember { mutableStateOf(initCrates.firstOrNull()?.grossWeightKg?.toString() ?: "0") }
    var crateCbm by remember { mutableStateOf(initCrates.firstOrNull()?.cbm?.toString() ?: "0") }
    var remark by remember { mutableStateOf(existingVoucher?.remark ?: "Export under LUT ${company.exportLutNo}") }
    var overrideReason by remember { mutableStateOf("") }
    var errorList by remember { mutableStateOf<List<String>>(emptyList()) }
    val isLockedExisting = existingVoucher != null && AccountsGstValidation.isVoucherLocked(existingVoucher)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${if (isEdit) "Edit" else "Create"} Export Commercial Invoice") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (errorList.isNotEmpty()) {
                    Surface(color = LocalGvplTheme.current.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            errorList.forEach { msg ->
                                Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                OutlinedTextField(value = partyName, onValueChange = { partyName = it }, label = { Text("Overseas Buyer / Consignee *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("USD" to "84.00", "EUR" to "91.50", "GBP" to "106.00", "AED" to "22.90").forEach { (c, defFx) ->
                        FilterChip(
                            selected = currency == c,
                            onClick = {
                                currency = c
                                exchangeRate = defFx
                            },
                            label = { Text(c) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = exchangeRate, onValueChange = { exchangeRate = it }, label = { Text("FX Rate (INR/$currency) *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = soNo, onValueChange = { soNo = it }, label = { Text("Buyer PO / SO Ref") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    INCOTERMS_LIST.forEach { term ->
                        FilterChip(selected = incoterms == term, onClick = { incoterms = term }, label = { Text(term) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = lutType == "LUT", onClick = { lutType = "LUT" }, label = { Text("LUT (0% GST)") })
                    FilterChip(selected = lutType == "IGST", onClick = { lutType = "IGST" }, label = { Text("Export With IGST (18%)") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = portOfLoading, onValueChange = { portOfLoading = it }, label = { Text("Port of Loading *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = portOfDischarge, onValueChange = { portOfDischarge = it }, label = { Text("Port of Discharge *") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = shippingBillNo, onValueChange = { shippingBillNo = it }, label = { Text("Shipping Bill / B/L No") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = itemDesc, onValueChange = { itemDesc = it }, label = { Text("Valve Description *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hsnCode, onValueChange = { hsnCode = it }, label = { Text("HS Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = { Text("Qty *") }, singleLine = true, modifier = Modifier.weight(0.8f))
                    OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Rate ($currency) *") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = freightStr, onValueChange = { freightStr = it }, label = { Text("Sea/Air Freight ($currency)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                HorizontalDivider()
                Text("Seaworthy Wooden Crate Packing Entry", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = crateNo, onValueChange = { crateNo = it }, label = { Text("Crate No") }, singleLine = true, modifier = Modifier.weight(0.9f))
                    OutlinedTextField(value = crateDims, onValueChange = { crateDims = it }, label = { Text("Dimensions (cm)") }, singleLine = true, modifier = Modifier.weight(1.3f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = crateNetWt, onValueChange = { crateNetWt = it }, label = { Text("Net Kg") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = crateGrossWt, onValueChange = { crateGrossWt = it }, label = { Text("Gross Kg") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = crateCbm, onValueChange = { crateCbm = it }, label = { Text("CBM") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Export Declaration / Remarks") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (isAdmin && isLockedExisting) {
                    OutlinedTextField(
                        value = overrideReason,
                        onValueChange = { overrideReason = it },
                        label = { Text("Admin Override Reason *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val vNo = existingVoucher?.voucherNo?.ifBlank { AccountsGstValidation.nextVoucherDocNo("EXPORT_INVOICE", fy, existingVouchers) }
                        ?: AccountsGstValidation.nextVoucherDocNo("EXPORT_INVOICE", fy, existingVouchers)
                    val qty = qtyStr.toDoubleOrNull() ?: 0.0
                    val rate = rateStr.toDoubleOrNull() ?: 0.0
                    val freight = freightStr.toDoubleOrNull() ?: 0.0
                    val fx = exchangeRate.toDoubleOrNull() ?: 0.0
                    val igstPct = if (lutType == "IGST") 18.0 else 0.0
                    val line = EnterpriseEngines.VoucherLineItem(itemDesc.trim(), hsnCode.trim(), "NOS", qty, rate, igstPct)
                    val sub = AccountsGstValidation.round2(line.taxableValue)
                    val totals = AccountsGstValidation.computeVoucherTotals(
                        subTotal = sub,
                        freightAmount = freight,
                        gstType = if (lutType == "IGST") "IGST" else "EXEMPT",
                        gstPercent = igstPct,
                        applyRoundOff = false
                    )
                    val crate = Phase3Engines.ExportCrateLine(
                        crateNo = crateNo.ifBlank { "CRATE-01" },
                        dimensionsCm = crateDims.ifBlank { "120 x 100 x 90 cm" },
                        valveSummary = itemDesc.trim(),
                        qty = qty,
                        netWeightKg = crateNetWt.toDoubleOrNull() ?: 0.0,
                        grossWeightKg = crateGrossWt.toDoubleOrNull() ?: 0.0,
                        cbm = crateCbm.toDoubleOrNull() ?: 0.0
                    )
                    val paidAmt = existingVoucher?.paidAmount ?: 0.0
                    val vDate = existingVoucher?.voucherDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today
                    val dueDate = existingVoucher?.dueDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) }
                        ?: AccountsGstValidation.normalizeIsoDate(EnterpriseEngines.addDaysToDate(today, 45))
                    val candidate = FinanceVoucherRecord(
                        id = existingVoucher?.id ?: "",
                        voucherType = "EXPORT_INVOICE",
                        voucherNo = vNo,
                        voucherDate = vDate,
                        dueDate = dueDate,
                        partyName = partyName.trim(),
                        partyGstin = "OVERSEAS",
                        partyType = "CUSTOMER",
                        gstType = if (lutType == "IGST") "IGST" else "EXEMPT",
                        soOrPoNo = soNo.trim(),
                        itemsJson = EnterpriseEngines.serializeVoucherLines(listOf(line)),
                        subTotal = totals.subTotal,
                        freightAmount = totals.freightAmount,
                        igstAmount = totals.igstAmount,
                        netAmount = totals.netAmount,
                        paidAmount = paidAmt,
                        balanceAmount = AccountsGstValidation.round2((totals.netAmount - paidAmt).coerceAtLeast(0.0)),
                        isExport = true,
                        currency = currency,
                        exchangeRate = fx,
                        incoterms = incoterms,
                        portOfLoading = portOfLoading.trim(),
                        portOfDischarge = portOfDischarge.trim(),
                        shippingBillNo = shippingBillNo.trim(),
                        lutOrIgstType = lutType,
                        packingCratesJson = Phase3Engines.serializeExportCrates(listOf(crate)),
                        irnNo = existingVoucher?.irnNo ?: "",
                        ackNo = existingVoucher?.ackNo ?: "",
                        ackDate = existingVoucher?.ackDate ?: "",
                        signedQrText = existingVoucher?.signedQrText ?: "",
                        status = existingVoucher?.status ?: "UNPAID",
                        remark = remark.trim()
                    )
                    val check = AccountsGstValidation.validateExportInvoice(
                        voucher = candidate,
                        existingVouchers = existingVouchers,
                        isEdit = isEdit,
                        previousVoucher = existingVoucher,
                        isAdmin = isAdmin,
                        overrideReason = overrideReason
                    )
                    if (!check.isValid) {
                        errorList = check.hardErrors
                    } else {
                        errorList = emptyList()
                        onSave(candidate, overrideReason.trim())
                    }
                }
            ) { Text(if (isEdit) "Update Export" else "Save Export Invoice") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun FactoryExpensesTabSection(
    viewModel: ErpViewModel,
    search: String,
    fy: String,
    caps: AccountsGstCapabilities
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    val expenses by viewModel.factoryExpenses.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<FactoryExpenseRecord?>(null) }

    val filtered = remember(expenses, search) {
        expenses.filter {
            search.isBlank() ||
                it.expenseNo.contains(search, true) ||
                it.category.contains(search, true) ||
                it.vendorName.contains(search, true) ||
                it.ledgerName.contains(search, true)
        }
    }
    val totalSpend = remember(filtered) { filtered.sumOf { it.totalAmount } }
    val itcPool = remember(filtered) { filtered.filter { it.itcEligible }.sumOf { it.gstAmount } }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 84.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Factory Expenses & Petty Cash", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Total: INR ${fmtPhase3(totalSpend)} | Eligible ITC: INR ${fmtPhase3(itcPool)}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        }
                        if (caps.canWrite || caps.isAdmin) {
                            Button(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_factory_expense_btn")) {
                                Icon(Icons.Default.Add, contentDescription = "Add Expense", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Expense")
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val csv = Phase3Engines.buildMiracleExpensesCsv(filtered)
                            ShareAndLabelService.shareTextFile(context, "GVPL_Miracle_Expenses_FY$fy.csv", "text/csv", csv, "GVPL Miracle Expenses CSV")
                        },
                        modifier = Modifier.testTag("export_miracle_expenses_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Miracle Expenses CSV", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Miracle Expenses CSV")
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    "No daily factory expenses or petty cash vouchers logged for FY $fy yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }

        items(filtered, key = { it.id }) { exp ->
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${exp.expenseNo} — ${exp.category}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            color = if (exp.itcEligible) extras.successBg else extras.warningBg,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                if (exp.itcEligible) "ITC YES" else "NO ITC",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("${exp.vendorName.ifBlank { "Cash / General Payee" }} | Ledger: ${exp.ledgerName}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Date: ${exp.expenseDate} | Mode: ${exp.paymentMode} | Ref: ${exp.refNo.ifBlank { "-" }} | GSTIN: ${exp.gstin.ifBlank { "URP" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Taxable: INR ${fmtPhase3(exp.taxableAmount)} + GST (${exp.gstPercent.toInt()}%): INR ${fmtPhase3(exp.gstAmount)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("INR ${fmtPhase3(exp.totalAmount)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                            AdaptiveRowActions(
                                actions = buildList {
                                    if (caps.canModify || caps.isAdmin) {
                                        add(
                                            ErpRowAction(
                                                id = "edit_expense_${exp.id}",
                                                label = "Edit Expense",
                                                shortLabel = "Edit",
                                                icon = Icons.Default.Edit,
                                                group = RowActionGroup.SAFE,
                                                tone = RowActionTone.PRIMARY,
                                                iconOnlyInline = true,
                                                testTag = "edit_expense_${exp.id}",
                                                onClick = { editingExpense = exp }
                                            )
                                        )
                                    }
                                    if (caps.canDelete || caps.isAdmin) {
                                        add(
                                            ErpRowAction(
                                                id = "delete_expense_${exp.id}",
                                                label = "Delete Expense",
                                                shortLabel = "Delete",
                                                icon = Icons.Default.Delete,
                                                group = RowActionGroup.DELETE,
                                                tone = RowActionTone.DANGER,
                                                iconOnlyInline = true,
                                                testTag = "delete_expense_${exp.id}",
                                                onClick = { viewModel.deleteFactoryExpense(exp) }
                                            )
                                        )
                                    }
                                },
                                menuTag = "expense_actions_${exp.id}"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingExpense != null) {
        AddFactoryExpenseDialog(
            existing = editingExpense,
            existingExpenses = expenses,
            onDismiss = {
                showAddDialog = false
                editingExpense = null
            },
            onSave = { rec ->
                viewModel.saveFactoryExpense(rec)
                showAddDialog = false
                editingExpense = null
            }
        )
    }
}

@Composable
private fun AddFactoryExpenseDialog(
    existing: FactoryExpenseRecord?,
    existingExpenses: List<FactoryExpenseRecord>,
    onDismiss: () -> Unit,
    onSave: (FactoryExpenseRecord) -> Unit
) {
    val isEdit = existing != null
    val today = remember { GvplSalesCatalog.todayIso() }
    var category by remember { mutableStateOf(existing?.category ?: "ELECTRICITY") }
    var expenseDate by remember {
        mutableStateOf(existing?.expenseDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today)
    }
    var ledgerName by remember { mutableStateOf(existing?.ledgerName ?: "Electricity Power Expense A/c") }
    var vendorName by remember { mutableStateOf(existing?.vendorName ?: "") }
    var gstin by remember { mutableStateOf(existing?.gstin ?: "") }
    var taxableStr by remember { mutableStateOf(existing?.taxableAmount?.takeIf { it > 0 }?.toString() ?: "") }
    var gstPctStr by remember { mutableStateOf(existing?.gstPercent?.toString() ?: "18") }
    var paymentMode by remember { mutableStateOf(existing?.paymentMode ?: "UPI / Bank") }
    var refNo by remember { mutableStateOf(existing?.refNo ?: "") }
    var itcEligible by remember { mutableStateOf(existing?.itcEligible ?: true) }
    var remark by remember { mutableStateOf(existing?.remark ?: "") }
    var errorList by remember { mutableStateOf<List<String>>(emptyList()) }

    val taxable = taxableStr.toDoubleOrNull() ?: 0.0
    val gstPct = gstPctStr.toDoubleOrNull() ?: -1.0
    val gstAmt = if (gstPct >= 0.0) AccountsGstValidation.round2(taxable * gstPct / 100.0) else 0.0
    val total = AccountsGstValidation.round2(taxable + gstAmt)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${if (isEdit) "Edit" else "Log"} Factory Expense / Petty Cash") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (errorList.isNotEmpty()) {
                    Surface(color = LocalGvplTheme.current.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            errorList.forEach { msg ->
                                Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EXPENSE_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                ledgerName = "${cat.replace("_", " ")} Expense A/c"
                            },
                            label = { Text(cat.replace("_", " ")) }
                        )
                    }
                }
                OutlinedTextField(value = expenseDate, onValueChange = { expenseDate = it }, label = { Text("Date (YYYY-MM-DD) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ledgerName, onValueChange = { ledgerName = it }, label = { Text("Miracle Expense Ledger *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = vendorName, onValueChange = { vendorName = it }, label = { Text("Vendor / Payee Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase().take(15) }, label = { Text(if (itcEligible) "Supplier GSTIN *" else "Supplier GSTIN (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = taxableStr, onValueChange = { taxableStr = it }, label = { Text("Taxable INR *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = gstPctStr, onValueChange = { gstPctStr = it }, label = { Text("GST %") }, singleLine = true, modifier = Modifier.weight(0.7f))
                }
                Text("Auto Total: INR ${fmtPhase3(total)} (GST: INR ${fmtPhase3(gstAmt)})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = itcEligible, onCheckedChange = { itcEligible = it })
                    Text("Eligible for GST Input Tax Credit (GSTR-2B)", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = paymentMode, onValueChange = { paymentMode = it }, label = { Text("Mode (Cash/UPI/NEFT)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = refNo, onValueChange = { refNo = it }, label = { Text("Bill / UTR Ref") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Narration / Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val candidate = FactoryExpenseRecord(
                        id = existing?.id ?: "",
                        expenseNo = existing?.expenseNo ?: "",
                        expenseDate = expenseDate.trim(),
                        category = category,
                        ledgerName = ledgerName.trim(),
                        vendorName = vendorName.trim(),
                        gstin = gstin.trim().uppercase(),
                        taxableAmount = taxable,
                        gstPercent = gstPct,
                        gstAmount = gstAmt,
                        totalAmount = total,
                        paymentMode = paymentMode.trim(),
                        refNo = refNo.trim(),
                        itcEligible = itcEligible,
                        status = existing?.status ?: "PAID",
                        remark = remark.trim()
                    )
                    val check = AccountsGstValidation.validateFactoryExpense(candidate, existingExpenses)
                    if (!check.isValid) {
                        errorList = check.hardErrors
                    } else {
                        errorList = emptyList()
                        onSave(candidate)
                    }
                }
            ) { Text(if (isEdit) "Update Expense" else "Save Expense") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun MiracleSyncHubSection(
    viewModel: ErpViewModel,
    company: CompanyInfo,
    vouchers: List<FinanceVoucherRecord>,
    allVouchers: List<FinanceVoucherRecord>,
    expenses: List<FactoryExpenseRecord>,
    parties: List<PartyRecord>,
    items: List<ItemRecord>,
    fy: String
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    var showImporter by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Miracle Accounting Software (RK Software) Sync Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Excel/CSV Import & Export templates tailored for Miracle Sales, Purchase, Job-Work, Receipts, Expenses, Masters & GSTR-2B ITC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                }
                if (viewModel.canCurrentUserWrite("Account Master") || viewModel.canCurrentUserWrite("Item Master")) {
                    Button(
                        onClick = { showImporter = true },
                        modifier = Modifier.testTag("open_miracle_importer_btn")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = "Import Miracle CSV", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import CSV")
                    }
                }
            }

            HorizontalDivider()

            val exportButtons = listOf(
                Triple("Miracle Sales Book CSV", "Domestic + Export Sales (${vouchers.count { it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE" }})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Sales_FY$fy.csv", "text/csv", Phase3Engines.buildMiracleSalesCsv(vouchers, company), "Miracle Sales CSV")
                },
                Triple("Miracle Purchase & Job-Work CSV", "Supplier & Vendor Bills (${vouchers.count { it.voucherType == "PURCHASE_BILL" }})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Purchase_FY$fy.csv", "text/csv", Phase3Engines.buildMiraclePurchaseCsv(vouchers, company), "Miracle Purchase CSV")
                },
                Triple("Miracle Receipts & Payments CSV", "Bank / Cash / CN / DN (${vouchers.count { it.voucherType in setOf("RECEIPT", "PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE") }})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Receipts_Payments_FY$fy.csv", "text/csv", Phase3Engines.buildMiracleReceiptPaymentCsv(vouchers), "Miracle Receipts/Payments CSV")
                },
                Triple("Miracle Factory Expenses CSV", "Petty Cash & Overheads (${expenses.size})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Factory_Expenses_FY$fy.csv", "text/csv", Phase3Engines.buildMiracleExpensesCsv(expenses), "Miracle Expenses CSV")
                },
                Triple("Miracle Account / Party Master CSV", "Debtors & Creditors (${parties.size})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Party_Master.csv", "text/csv", Phase3Engines.buildMiraclePartyMasterCsv(parties), "Miracle Party Master CSV")
                },
                Triple("Miracle Item / Stock Master CSV", "Items, HSN & Opening Stock (${items.size})") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_Item_Master.csv", "text/csv", Phase3Engines.buildMiracleItemMasterCsv(items), "Miracle Item Master CSV")
                },
                Triple("Miracle GSTR-2B ITC Reconciliation CSV", "Purchase + Expense Eligible ITC") {
                    ShareAndLabelService.shareTextFile(context, "Miracle_GSTR2B_ITC_FY$fy.csv", "text/csv", Phase3Engines.buildMiracleGstr2bItcCsv(vouchers, expenses, company.gstin), "Miracle GSTR-2B ITC CSV")
                }
            )

            exportButtons.forEachIndexed { idx, (title, sub, action) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        }
                        OutlinedButton(
                            onClick = action,
                            modifier = Modifier.testTag("miracle_export_$idx")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = title, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("CSV")
                        }
                    }
                }
            }
        }
    }

    if (showImporter) {
        MiracleCsvImportDialog(
            parties = parties,
            items = items,
            vouchers = allVouchers,
            onDismiss = { showImporter = false },
            onImportParties = {
                viewModel.importMiracleParties(it)
                showImporter = false
            },
            onImportItems = {
                viewModel.importMiracleItems(it)
                showImporter = false
            },
            onImportVouchers = {
                viewModel.importMiracleVouchers(it)
                showImporter = false
            }
        )
    }
}

@Composable
private fun MiracleCsvImportDialog(
    parties: List<PartyRecord>,
    items: List<ItemRecord>,
    vouchers: List<FinanceVoucherRecord>,
    onDismiss: () -> Unit,
    onImportParties: (List<PartyRecord>) -> Unit,
    onImportItems: (List<ItemRecord>) -> Unit,
    onImportVouchers: (List<FinanceVoucherRecord>) -> Unit
) {
    val context = LocalContext.current
    var target by remember { mutableStateOf("PARTIES") }
    var rawCsv by remember { mutableStateOf("") }
    var fileLabel by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                rawCsv = text
                fileLabel = uri.lastPathSegment ?: "Loaded CSV file"
            } catch (_: Exception) {
                fileLabel = "Could not read selected file"
            }
        }
    }

    val partyPreview = remember(target, rawCsv, parties) {
        if (target == "PARTIES" && rawCsv.isNotBlank()) Phase3Engines.parseMiraclePartiesCsv(rawCsv, parties) else null
    }
    val itemPreview = remember(target, rawCsv, items) {
        if (target == "ITEMS" && rawCsv.isNotBlank()) Phase3Engines.parseMiracleItemsCsv(rawCsv, items) else null
    }
    val voucherPreview = remember(target, rawCsv, vouchers) {
        if (target in setOf("SALES_INVOICE", "PURCHASE_BILL", "RECEIPT") && rawCsv.isNotBlank()) {
            Phase3Engines.parseMiracleVouchersCsv(rawCsv, vouchers, target)
        } else null
    }

    var isImporting by remember { mutableStateOf(false) }
    val validVouchers = remember(voucherPreview, vouchers) {
        voucherPreview?.records?.filter { AccountsGstValidation.validateMiracleImportVoucherRow(it, vouchers).isValid }.orEmpty()
    }
    val invalidVoucherCount = (voucherPreview?.records?.size ?: 0) - validVouchers.size

    val readyCount = when (target) {
        "PARTIES" -> partyPreview?.records?.size ?: 0
        "ITEMS" -> itemPreview?.records?.size ?: 0
        else -> validVouchers.size
    }
    val skippedCount = when (target) {
        "PARTIES" -> partyPreview?.skippedDuplicates ?: 0
        "ITEMS" -> itemPreview?.skippedDuplicates ?: 0
        else -> (voucherPreview?.skippedDuplicates ?: 0) + invalidVoucherCount
    }
    val warnings = when (target) {
        "PARTIES" -> partyPreview?.warnings.orEmpty()
        "ITEMS" -> itemPreview?.warnings.orEmpty()
        else -> buildList {
            addAll(voucherPreview?.warnings.orEmpty())
            if (invalidVoucherCount > 0) add("$invalidVoucherCount voucher row(s) blocked due to invalid amount/date/GSTIN or duplicate voucher no.")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Miracle CSV Importer") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select what you exported from Miracle Accounting Software:", style = MaterialTheme.typography.bodySmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "PARTIES" to "Parties",
                        "ITEMS" to "Items",
                        "SALES_INVOICE" to "Sales Bills",
                        "PURCHASE_BILL" to "Purchase Bills",
                        "RECEIPT" to "Receipts"
                    ).forEach { (k, lbl) ->
                        FilterChip(selected = target == k, onClick = { target = k }, label = { Text(lbl) })
                    }
                }
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = "Pick CSV File", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (fileLabel.isBlank()) "Pick Miracle .CSV File from Device" else "Loaded: $fileLabel")
                }
                OutlinedTextField(
                    value = rawCsv,
                    onValueChange = { rawCsv = it },
                    label = { Text("Or Paste Miracle CSV Rows Here") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                if (rawCsv.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Preview: $readyCount new records ready | $skippedCount invalid/duplicates skipped", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            warnings.forEach { w ->
                                Text(w, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = readyCount > 0 && !isImporting,
                onClick = {
                    isImporting = true
                    when (target) {
                        "PARTIES" -> partyPreview?.records?.let(onImportParties)
                        "ITEMS" -> itemPreview?.records?.let(onImportItems)
                        else -> if (validVouchers.isNotEmpty()) onImportVouchers(validVouchers)
                    }
                }
            ) { Text(if (isImporting) "Importing..." else "Import $readyCount Records") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun fmtPhase3(v: Double): String = String.format(Locale.US, "%,.2f", v)
