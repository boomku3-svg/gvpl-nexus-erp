package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.example.data.BankingComplianceRecord
import com.example.data.CompanyInfo
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplSalesCatalog
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.services.ShareAndLabelService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpRowAction
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun EInvoiceTabSection(
    viewModel: ErpViewModel,
    vouchers: List<FinanceVoucherRecord>,
    parties: List<PartyRecord>,
    company: CompanyInfo,
    fy: String,
    search: String,
    caps: AccountsGstCapabilities
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    var editingVoucher by remember { mutableStateOf<FinanceVoucherRecord?>(null) }

    val eligible = remember(vouchers, search) {
        vouchers.filter {
            it.voucherType in listOf("SALES_INVOICE", "EXPORT_INVOICE", "CREDIT_NOTE", "DEBIT_NOTE") &&
                it.status != "CANCELLED" &&
                (search.isBlank() || it.voucherNo.contains(search, true) || it.partyName.contains(search, true) || it.irnNo.contains(search, true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("accounts_einvoice_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("NIC India e-Invoice v1.1 Bulk JSON & IRN Register", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Export NIC v1.1 JSON for einvoice1.gst.gov.in upload, then enter the generated 64-char hex IRN, Ack No & Ack Date so they auto-print on Tax Invoice PDFs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    Button(
                        enabled = eligible.isNotEmpty(),
                        onClick = {
                            val json = Phase4Engines.buildNicEInvoiceJson(company, eligible, parties)
                            ShareAndLabelService.shareTextFile(context, "GVPL_NIC_eInvoice_FY$fy.json", "application/json", json, "GVPL NIC e-Invoice v1.1 JSON")
                        },
                        modifier = Modifier.testTag("export_nic_einvoice_json_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Export NIC JSON", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Bulk NIC e-Invoice JSON (${eligible.size})")
                    }
                }
            }
        }
        if (eligible.isEmpty()) {
            item {
                Text(
                    "No eligible Sales Invoices, Exports, or Credit/Debit Notes found for FY $fy.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }
        items(eligible, key = { it.id }) { inv ->
            val hasIrn = AccountsGstValidation.hasIrn(inv)
            val canEditIrn = if (hasIrn) caps.isAdmin else (caps.canModify || caps.isAdmin)
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${inv.voucherNo} - ${inv.partyName}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Date: ${inv.voucherDate} | Net: ${inv.currency.ifBlank { "INR" }} ${Phase4Engines.fmtInr(inv.netAmount)}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        }
                        Surface(
                            color = if (hasIrn) MaterialTheme.colorScheme.primaryContainer else extras.warningBg,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (hasIrn) {
                                    Icon(Icons.Default.Lock, contentDescription = "Locked", modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(3.dp))
                                }
                                Text(
                                    if (hasIrn) "IRN LOCKED" else "PENDING IRN",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    if (hasIrn) {
                        Text("IRN: ${inv.irnNo}", style = MaterialTheme.typography.labelSmall)
                        Text("Ack No: ${inv.ackNo} | Ack Date: ${inv.ackDate}", style = MaterialTheme.typography.labelSmall, color = extras.textMeta)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canEditIrn) {
                            OutlinedButton(onClick = { editingVoucher = inv }, modifier = Modifier.testTag("edit_irn_${inv.id}")) {
                                Icon(Icons.Default.QrCode2, contentDescription = "IRN", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (hasIrn) "Admin Replace IRN" else "Enter IRN / Ack")
                            }
                        }
                        OutlinedButton(onClick = {
                            val party = parties.firstOrNull { it.companyName.equals(inv.partyName, true) }
                            ShareAndLabelService.printGstTaxInvoicePdf(context, company, inv, party)
                        }) {
                            Text("Print Invoice PDF")
                        }
                    }
                }
            }
        }
    }

    editingVoucher?.let { target ->
        val alreadyHasIrn = AccountsGstValidation.hasIrn(target)
        var irn by remember(target.id) { mutableStateOf(target.irnNo) }
        var ackNo by remember(target.id) { mutableStateOf(target.ackNo) }
        var ackDate by remember(target.id) {
            mutableStateOf(target.ackDate.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: GvplSalesCatalog.todayIso())
        }
        var qrText by remember(target.id) { mutableStateOf(target.signedQrText) }
        var overrideReason by remember(target.id) { mutableStateOf("") }
        var errorList by remember(target.id) { mutableStateOf<List<String>>(emptyList()) }

        AlertDialog(
            onDismissRequest = { editingVoucher = null },
            title = { Text("NIC e-Invoice IRN — ${target.voucherNo}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (errorList.isNotEmpty()) {
                        Surface(color = extras.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                errorList.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                    OutlinedTextField(value = irn, onValueChange = { irn = it.trim() }, label = { Text("IRN (64-char Hex SHA-256) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Length: ${irn.length} / 64 hex chars", style = MaterialTheme.typography.labelSmall, color = extras.textMeta)
                    OutlinedTextField(value = ackNo, onValueChange = { ackNo = it }, label = { Text("Acknowledgement No *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ackDate, onValueChange = { ackDate = it }, label = { Text("Ack Date (YYYY-MM-DD) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = qrText, onValueChange = { qrText = it }, label = { Text("Signed QR String (Optional)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    if (alreadyHasIrn) {
                        OutlinedTextField(value = overrideReason, onValueChange = { overrideReason = it }, label = { Text("Admin Override Reason *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val check = AccountsGstValidation.validateEInvoiceIrn(
                        voucher = target,
                        irnNo = irn,
                        ackNo = ackNo,
                        ackDate = ackDate,
                        isAdmin = caps.isAdmin,
                        overrideReason = overrideReason
                    )
                    if (!check.isValid) {
                        errorList = check.hardErrors
                    } else {
                        errorList = emptyList()
                        viewModel.updateVoucherEInvoice(target, irn, ackNo, ackDate, qrText, overrideReason.trim())
                        editingVoucher = null
                    }
                }) { Text("Save IRN") }
            },
            dismissButton = { TextButton(onClick = { editingVoucher = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PdcBankReconTabSection(
    viewModel: ErpViewModel,
    search: String,
    caps: AccountsGstCapabilities
) {
    val extras = LocalGvplTheme.current
    val banking by viewModel.bankingComplianceRecords.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val vouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editingRec by remember { mutableStateOf<BankingComplianceRecord?>(null) }
    var clearPrompt by remember { mutableStateOf<Pair<BankingComplianceRecord, FinanceVoucherRecord>?>(null) }

    val pdcList = remember(banking, search) {
        banking.filter {
            it.recordType in listOf("PDC_CHEQUE", "BANK_RECON") &&
                (search.isBlank() || it.partyName.contains(search, true) || it.chequeNo.contains(search, true) || it.bankName.contains(search, true) || it.docNo.contains(search, true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("accounts_pdc_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Post-Dated Cheques (PDC) & Bank Recon (${pdcList.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                if (caps.canWrite || caps.isAdmin) {
                    Button(onClick = { showAdd = true }, modifier = Modifier.testTag("add_pdc_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add PDC", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add PDC / Bank")
                    }
                }
            }
        }
        if (pdcList.isEmpty()) {
            item {
                Text(
                    "No PDC cheques or Bank Reconciliation entries recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }
        items(pdcList, key = { it.id }) { rec ->
            val bg = when (rec.status) {
                "CLEARED", "RECONCILED" -> extras.successBg
                "BOUNCED" -> extras.dangerBg
                else -> extras.warningBg
            }
            val isBounced = rec.status.equals("BOUNCED", true)
            val canEditRec = if (isBounced) caps.isAdmin else (caps.canModify || caps.isAdmin)
            val canDeleteRec = if (isBounced) caps.isAdmin else (caps.canDelete || caps.isAdmin)
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${rec.docNo} | ${rec.partyName}", fontWeight = FontWeight.Bold)
                            Text("Chq/UTR #${rec.chequeNo} (${rec.bankName}) | Date: ${rec.chequeDate.ifBlank { rec.entryDate }} | ${rec.direction}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                            Text("Amount: INR ${Phase4Engines.fmtInr(rec.amount)} | Ref: ${rec.voucherRefNo.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                            Text(rec.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    AdaptiveRowActions(
                        actions = buildList {
                            if (!isBounced && rec.status != "CLEARED" && rec.status != "RECONCILED" && (caps.canModify || caps.isAdmin)) {
                                add(
                                    ErpRowAction(
                                        id = "clear_pdc_${rec.id}",
                                        label = "Mark Cleared",
                                        shortLabel = "Mark Cleared",
                                        icon = Icons.Default.CheckCircle,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.SUCCESS,
                                        testTag = "clear_pdc_${rec.id}",
                                        onClick = {
                                            val linked = vouchers.firstOrNull {
                                                rec.voucherRefNo.isNotBlank() &&
                                                    it.voucherNo.equals(rec.voucherRefNo.trim(), true) &&
                                                    !AccountsGstValidation.isVoucherCancelled(it) &&
                                                    it.balanceAmount > 0.01
                                            }
                                            if (linked != null) {
                                                clearPrompt = rec to linked
                                            } else {
                                                viewModel.saveBankingComplianceRecord(rec.copy(status = "CLEARED", clearedDate = GvplSalesCatalog.todayIso()))
                                            }
                                        }
                                    )
                                )
                                add(
                                    ErpRowAction(
                                        id = "bounce_pdc_${rec.id}",
                                        label = "Mark Bounced",
                                        shortLabel = "Mark Bounced",
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.WARNING,
                                        testTag = "bounce_pdc_${rec.id}",
                                        onClick = {
                                            viewModel.saveBankingComplianceRecord(rec.copy(status = "BOUNCED"))
                                        }
                                    )
                                )
                            }
                            if (canEditRec) {
                                add(
                                    ErpRowAction(
                                        id = "edit_pdc_${rec.id}",
                                        label = if (isBounced) "Admin Reopen" else "Edit Entry",
                                        shortLabel = if (isBounced) "Reopen" else "Edit",
                                        icon = if (isBounced) Icons.Default.Restore else Icons.Default.Edit,
                                        group = if (isBounced) RowActionGroup.REVERSE else RowActionGroup.SAFE,
                                        tone = RowActionTone.PRIMARY,
                                        iconOnlyInline = true,
                                        testTag = "edit_pdc_${rec.id}",
                                        onClick = { editingRec = rec }
                                    )
                                )
                            }
                            if (canDeleteRec) {
                                add(
                                    ErpRowAction(
                                        id = "delete_pdc_${rec.id}",
                                        label = "Delete PDC",
                                        shortLabel = "Delete",
                                        icon = Icons.Default.Delete,
                                        group = RowActionGroup.DELETE,
                                        tone = RowActionTone.DANGER,
                                        iconOnlyInline = true,
                                        testTag = "delete_pdc_${rec.id}",
                                        onClick = { viewModel.deleteBankingComplianceRecord(rec) }
                                    )
                                )
                            }
                        },
                        menuTag = "pdc_actions_${rec.id}"
                    )
                }
            }
        }
    }

    if (showAdd || editingRec != null) {
        val existing = editingRec
        val wasBounced = existing?.status?.equals("BOUNCED", true) == true
        val today = remember { GvplSalesCatalog.todayIso() }
        var recType by remember(existing?.id) { mutableStateOf(existing?.recordType ?: "PDC_CHEQUE") }
        var direction by remember(existing?.id) { mutableStateOf(existing?.direction ?: "INWARD") }
        var partyName by remember(existing?.id) { mutableStateOf(existing?.partyName ?: parties.firstOrNull()?.companyName.orEmpty()) }
        var bankName by remember(existing?.id) { mutableStateOf(existing?.bankName ?: "HDFC Bank") }
        var chequeNo by remember(existing?.id) { mutableStateOf(existing?.chequeNo ?: "") }
        var entryDate by remember(existing?.id) {
            mutableStateOf(existing?.entryDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today)
        }
        var chequeDate by remember(existing?.id) {
            mutableStateOf(existing?.chequeDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today)
        }
        var voucherRef by remember(existing?.id) { mutableStateOf(existing?.voucherRefNo ?: "") }
        var amountStr by remember(existing?.id) { mutableStateOf(existing?.amount?.takeIf { it > 0 }?.toString() ?: "") }
        var status by remember(existing?.id) { mutableStateOf(if (wasBounced) "PENDING" else existing?.status ?: if (recType == "BANK_RECON") "RECONCILED" else "PENDING") }
        var remark by remember(existing?.id) { mutableStateOf(existing?.remark ?: "") }
        var overrideReason by remember(existing?.id) { mutableStateOf("") }
        var errorList by remember(existing?.id) { mutableStateOf<List<String>>(emptyList()) }

        AlertDialog(
            onDismissRequest = {
                showAdd = false
                editingRec = null
            },
            title = { Text(if (existing != null) "Edit ${existing.docNo}" else "New PDC / Bank Reconciliation Entry") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (errorList.isNotEmpty()) {
                        Surface(color = extras.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                errorList.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                    ErpDropdownField("Entry Type", recType, listOf("PDC_CHEQUE", "BANK_RECON"), onSelect = { recType = it })
                    ErpDropdownField("Direction", direction, listOf("INWARD", "OUTWARD"), onSelect = { direction = it })
                    OutlinedTextField(value = partyName, onValueChange = { partyName = it }, label = { Text("Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bankName, onValueChange = { bankName = it }, label = { Text("Bank Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = chequeNo, onValueChange = { chequeNo = it }, label = { Text("Cheque / UTR No *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = entryDate, onValueChange = { entryDate = it }, label = { Text("Entry Date (YYYY-MM-DD)*") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = chequeDate, onValueChange = { chequeDate = it }, label = { Text("Chq Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount (INR) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = voucherRef, onValueChange = { voucherRef = it }, label = { Text("Invoice / Bill Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (existing != null) {
                        ErpDropdownField("Status", status, listOf("PENDING", "DEPOSITED", "CLEARED", "BOUNCED", "RECONCILED"), onSelect = { status = it })
                    }
                    OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Remark") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (wasBounced) {
                        OutlinedTextField(value = overrideReason, onValueChange = { overrideReason = it }, label = { Text("Admin Reopen Reason *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val candidate = BankingComplianceRecord(
                            id = existing?.id ?: "",
                            docNo = existing?.docNo ?: "",
                            recordType = recType,
                            direction = direction,
                            entryDate = entryDate.trim(),
                            partyName = partyName.trim(),
                            bankName = bankName.trim(),
                            chequeNo = chequeNo.trim(),
                            chequeDate = chequeDate.trim(),
                            voucherRefNo = voucherRef.trim(),
                            amount = amountStr.toDoubleOrNull() ?: 0.0,
                            clearedDate = if (status == "CLEARED") existing?.clearedDate?.ifBlank { GvplSalesCatalog.todayIso() } ?: GvplSalesCatalog.todayIso() else existing?.clearedDate ?: "",
                            status = if (existing != null) status else if (recType == "BANK_RECON") "RECONCILED" else "PENDING",
                            remark = remark.trim()
                        )
                        val check = AccountsGstValidation.validatePdcBankEntry(
                            record = candidate,
                            existingRecords = banking,
                            isEdit = existing != null,
                            previousRecord = existing,
                            isAdmin = caps.isAdmin,
                            overrideReason = overrideReason
                        )
                        if (!check.isValid) {
                            errorList = check.hardErrors
                        } else {
                            errorList = emptyList()
                            viewModel.saveBankingComplianceRecord(candidate, overrideReason.trim())
                            showAdd = false
                            editingRec = null
                        }
                    }
                ) { Text(if (existing != null) "Update Entry" else "Save Entry") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAdd = false
                    editingRec = null
                }) { Text("Cancel") }
            }
        )
    }

    clearPrompt?.let { (rec, linked) ->
        AlertDialog(
            onDismissRequest = { clearPrompt = null },
            title = { Text("Cheque Cleared — Post Settlement?") },
            text = {
                Text(
                    "Mark ${rec.docNo} as CLEARED and also post settlement of INR ${Phase4Engines.fmtInr(rec.amount)} against linked voucher ${linked.voucherNo} (pending INR ${Phase4Engines.fmtInr(linked.balanceAmount)})?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveBankingComplianceRecord(rec.copy(status = "CLEARED", clearedDate = GvplSalesCatalog.todayIso()))
                    viewModel.recordVoucherSettlement(linked, rec.amount, "CHEQUE (${rec.bankName})", rec.chequeNo)
                    clearPrompt = null
                }) { Text("Clear & Settle") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.saveBankingComplianceRecord(rec.copy(status = "CLEARED", clearedDate = GvplSalesCatalog.todayIso()))
                        clearPrompt = null
                    }) { Text("Clear Only") }
                    TextButton(onClick = { clearPrompt = null }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
fun TdsTcsTabSection(
    viewModel: ErpViewModel,
    search: String,
    fy: String,
    caps: AccountsGstCapabilities
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    val banking by viewModel.bankingComplianceRecords.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editingRec by remember { mutableStateOf<BankingComplianceRecord?>(null) }
    var depositTarget by remember { mutableStateOf<BankingComplianceRecord?>(null) }

    val tdsList = remember(banking, search) {
        banking.filter {
            it.recordType == "TDS_ENTRY" &&
                (search.isBlank() || it.partyName.contains(search, true) || it.tdsSection.contains(search, true) || it.partyPan.contains(search, true) || it.docNo.contains(search, true))
        }
    }
    val totalTds = remember(tdsList) { tdsList.sumOf { it.amount } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("accounts_tds_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TDS (194C / 194J / 194Q) & TCS Register — Total INR ${Phase4Engines.fmtInr(totalTds)}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (caps.canWrite || caps.isAdmin) {
                            Button(onClick = { showAdd = true }, modifier = Modifier.testTag("add_tds_btn")) {
                                Icon(Icons.Default.Add, contentDescription = "Add TDS", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New TDS/TCS")
                            }
                        }
                        OutlinedButton(onClick = {
                            val csv = Phase4Engines.buildMiracleTdsJournalCsv(tdsList)
                            ShareAndLabelService.shareTextFile(context, "GVPL_Miracle_TDS_Journal_FY$fy.csv", "text/csv", csv, "GVPL Miracle TDS Journal")
                        }) {
                            Icon(Icons.Default.Download, contentDescription = "Export TDS", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Miracle TDS CSV")
                        }
                    }
                }
            }
        }
        if (tdsList.isEmpty()) {
            item {
                Text(
                    "No TDS/TCS compliance entries logged for FY $fy yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }
        items(tdsList, key = { it.id }) { rec ->
            val isFiled = rec.status.equals("FILED", true)
            val canEditRec = if (isFiled) caps.isAdmin else (caps.canModify || caps.isAdmin)
            val canDeleteRec = if (isFiled) caps.isAdmin else (caps.canDelete || caps.isAdmin)
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${rec.docNo} | Sec ${rec.tdsSection} — ${rec.partyName}", fontWeight = FontWeight.Bold)
                            Text("PAN: ${rec.partyPan.ifBlank { "-" }} | Base: INR ${Phase4Engines.fmtInr(rec.taxableBase)} @ ${rec.ratePercent}%", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                            Text("TDS/TCS: INR ${Phase4Engines.fmtInr(rec.amount)} | Challan: ${rec.challanNo.ifBlank { "Pending" }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            color = if (isFiled) extras.successBg else if (rec.status == "DEPOSITED") MaterialTheme.colorScheme.secondaryContainer else extras.warningBg,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(rec.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    AdaptiveRowActions(
                        actions = buildList {
                            if (!isFiled && (caps.canModify || caps.isAdmin)) {
                                add(
                                    ErpRowAction(
                                        id = "deposit_tds_${rec.id}",
                                        label = "Deposit / Challan",
                                        shortLabel = "Deposit / Challan",
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.PRIMARY,
                                        testTag = "deposit_tds_${rec.id}",
                                        onClick = { depositTarget = rec }
                                    )
                                )
                            }
                            if (canEditRec) {
                                add(
                                    ErpRowAction(
                                        id = "edit_tds_${rec.id}",
                                        label = "Edit TDS Entry",
                                        shortLabel = "Edit",
                                        icon = Icons.Default.Edit,
                                        group = RowActionGroup.SAFE,
                                        tone = RowActionTone.PRIMARY,
                                        iconOnlyInline = true,
                                        testTag = "edit_tds_${rec.id}",
                                        onClick = { editingRec = rec }
                                    )
                                )
                            }
                            if (canDeleteRec) {
                                add(
                                    ErpRowAction(
                                        id = "delete_tds_${rec.id}",
                                        label = "Delete TDS",
                                        shortLabel = "Delete",
                                        icon = Icons.Default.Delete,
                                        group = RowActionGroup.DELETE,
                                        tone = RowActionTone.DANGER,
                                        iconOnlyInline = true,
                                        testTag = "delete_tds_${rec.id}",
                                        onClick = { viewModel.deleteBankingComplianceRecord(rec) }
                                    )
                                )
                            }
                        },
                        menuTag = "tds_actions_${rec.id}"
                    )
                }
            }
        }
    }

    if (showAdd || editingRec != null) {
        val existing = editingRec
        val wasFiled = existing?.status?.equals("FILED", true) == true
        val today = remember { GvplSalesCatalog.todayIso() }
        var section by remember(existing?.id) { mutableStateOf(existing?.tdsSection?.ifBlank { "194C" } ?: "194C") }
        var direction by remember(existing?.id) { mutableStateOf(existing?.direction?.ifBlank { "TDS_DEDUCTED" } ?: "TDS_DEDUCTED") }
        var entryDate by remember(existing?.id) {
            mutableStateOf(existing?.entryDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today)
        }
        var partyName by remember(existing?.id) { mutableStateOf(existing?.partyName ?: parties.firstOrNull()?.companyName.orEmpty()) }
        var pan by remember(existing?.id) { mutableStateOf(existing?.partyPan ?: parties.firstOrNull()?.pan.orEmpty()) }
        var baseStr by remember(existing?.id) { mutableStateOf(existing?.taxableBase?.takeIf { it > 0 }?.toString() ?: "") }
        var rateStr by remember(existing?.id) { mutableStateOf(existing?.ratePercent?.takeIf { it > 0 }?.toString() ?: "2.0") }
        var billRef by remember(existing?.id) { mutableStateOf(existing?.voucherRefNo ?: "") }
        var challanNo by remember(existing?.id) { mutableStateOf(existing?.challanNo ?: "") }
        var overrideReason by remember(existing?.id) { mutableStateOf("") }
        var errorList by remember(existing?.id) { mutableStateOf<List<String>>(emptyList()) }

        AlertDialog(
            onDismissRequest = {
                showAdd = false
                editingRec = null
            },
            title = { Text(if (existing != null) "Edit ${existing.docNo}" else "New TDS / TCS Compliance Entry") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (errorList.isNotEmpty()) {
                        Surface(color = extras.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                errorList.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                    ErpDropdownField("Section", section, listOf("194C", "194J", "194Q", "194I", "194A", "194H", "206C", "206C(1H)"), onSelect = {
                        section = it
                        rateStr = when (it) {
                            "194C" -> "2.0"
                            "194J" -> "10.0"
                            "194I" -> "10.0"
                            "194A" -> "10.0"
                            "194H" -> "5.0"
                            "194Q", "206C", "206C(1H)" -> "0.1"
                            else -> rateStr
                        }
                    })
                    ErpDropdownField("Type", direction, listOf("TDS_DEDUCTED", "TCS_COLLECTED"), onSelect = { direction = it })
                    OutlinedTextField(value = entryDate, onValueChange = { entryDate = it }, label = { Text("Date (YYYY-MM-DD) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = partyName,
                        onValueChange = {
                            partyName = it
                            parties.firstOrNull { p -> p.companyName.equals(it.trim(), true) }?.let { found ->
                                if (found.pan.isNotBlank()) pan = found.pan.uppercase()
                            }
                        },
                        label = { Text("Party Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = pan, onValueChange = { pan = it.uppercase().take(10) }, label = { Text("Party PAN * (AAAAA9999A)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = baseStr, onValueChange = { baseStr = it }, label = { Text("Taxable Base (INR) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("TDS / TCS Rate % *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = billRef, onValueChange = { billRef = it }, label = { Text("Bill / Invoice Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = challanNo, onValueChange = { challanNo = it }, label = { Text("Challan No (BSR/CIN)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (wasFiled) {
                        OutlinedTextField(value = overrideReason, onValueChange = { overrideReason = it }, label = { Text("Admin Override Reason *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val base = baseStr.toDoubleOrNull() ?: 0.0
                        val rt = rateStr.toDoubleOrNull() ?: 0.0
                        val candidate = BankingComplianceRecord(
                            id = existing?.id ?: "",
                            docNo = existing?.docNo ?: "",
                            recordType = "TDS_ENTRY",
                            entryDate = entryDate.trim(),
                            direction = direction,
                            tdsSection = section,
                            partyName = partyName.trim(),
                            partyPan = pan.trim().uppercase(),
                            voucherRefNo = billRef.trim(),
                            taxableBase = base,
                            ratePercent = rt,
                            amount = AccountsGstValidation.round2((base * rt) / 100.0),
                            challanNo = challanNo.trim(),
                            status = if (challanNo.trim().isNotBlank()) "FILED" else "PENDING"
                        )
                        val partyGstin = parties.firstOrNull { it.companyName.equals(candidate.partyName, true) }?.gstin.orEmpty()
                        val check = AccountsGstValidation.validateTdsTcsEntry(
                            record = candidate,
                            existingRecords = banking,
                            partyGstin = partyGstin,
                            isEdit = existing != null,
                            previousRecord = existing,
                            isAdmin = caps.isAdmin,
                            overrideReason = overrideReason
                        )
                        if (!check.isValid) {
                            errorList = check.hardErrors
                        } else {
                            errorList = emptyList()
                            viewModel.saveBankingComplianceRecord(candidate, overrideReason.trim())
                            showAdd = false
                            editingRec = null
                        }
                    }
                ) { Text(if (existing != null) "Update TDS Entry" else "Save TDS Entry") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAdd = false
                    editingRec = null
                }) { Text("Cancel") }
            }
        )
    }

    depositTarget?.let { target ->
        var challan by remember(target.id) { mutableStateOf(target.challanNo) }
        var err by remember(target.id) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { depositTarget = null },
            title = { Text("Update Challan — ${target.docNo}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Party: ${target.partyName} | Sec ${target.tdsSection} | INR ${Phase4Engines.fmtInr(target.amount)}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = challan,
                        onValueChange = {
                            challan = it
                            err = null
                        },
                        label = { Text("BSR / CIN Challan No *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (err != null) Text(err!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (challan.trim().isEmpty()) {
                        err = "Challan number is required."
                    } else {
                        viewModel.saveBankingComplianceRecord(
                            target.copy(challanNo = challan.trim(), clearedDate = GvplSalesCatalog.todayIso(), status = "FILED")
                        )
                        depositTarget = null
                    }
                }) { Text("Mark Filed") }
            },
            dismissButton = { TextButton(onClick = { depositTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun OrderJobCostingTabSection(
    viewModel: ErpViewModel,
    search: String
) {
    val extras = LocalGvplTheme.current
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val challans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val vouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()
    val vendorRates by viewModel.vendorRates.collectAsStateWithLifecycle()

    val rows = remember(prcs, salesDocs, storeTxns, challans, items, vouchers, vendorRates, search) {
        Phase4Engines.computeOrderJobCosting(prcs, salesDocs, storeTxns, challans, items, vouchers, vendorRates).filter {
            search.isBlank() || it.prcNo.contains(search, true) || it.customerName.contains(search, true) || it.productName.contains(search, true)
        }
    }
    val totalRev = remember(rows) { rows.sumOf { it.quotedValue } }
    val totalCost = remember(rows) { rows.sumOf { it.totalActualCost } }
    val totalProfit = totalRev - totalCost
    val avgMargin = if (totalRev > 0.0) (totalProfit / totalRev) * 100.0 else 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("accounts_job_costing_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = if (totalProfit >= 0.0) extras.successBg else extras.dangerBg), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Order / PRC Actual Job Costing & Net Profit %", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Revenue (Ex-GST): INR ${Phase4Engines.fmtInr(totalRev)} | Actual Cost: INR ${Phase4Engines.fmtInr(totalCost)} | Net Profit: INR ${Phase4Engines.fmtInr(totalProfit)} (${String.format(Locale.US, "%.1f", avgMargin)}%)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (rows.isEmpty()) {
            item {
                Text(
                    "No active Production Route Cards (PRCs) found for Job Costing analysis.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }
        items(rows, key = { it.prcNo }) { r ->
            val profitable = r.netProfit >= 0.0
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.prcNo} (${r.refNo}) — ${r.customerName}", fontWeight = FontWeight.Bold)
                            Text("${r.productName} | Qty: ${r.qty.toInt()}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        }
                        Surface(color = if (profitable) extras.successBg else extras.dangerBg, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                "${String.format(Locale.US, "%.1f", r.marginPct)}%",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        "Revenue: INR ${Phase4Engines.fmtInr(r.quotedValue)} | RM: ${Phase4Engines.fmtInr(r.rmCost)} | Job-Work: ${Phase4Engines.fmtInr(r.jobWorkCost)} | Rej Loss: ${Phase4Engines.fmtInr(r.rejectionLoss)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMeta
                    )
                    Text(
                        "Total Actual Cost: INR ${Phase4Engines.fmtInr(r.totalActualCost)} | Net Profit: INR ${Phase4Engines.fmtInr(r.netProfit)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
