package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.QrCode2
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
import com.example.data.BankingComplianceRecord
import com.example.data.CompanyInfo
import com.example.data.FinanceVoucherRecord
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.services.ShareAndLabelService
import com.example.ui.components.ErpDropdownField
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
    search: String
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
                        "Export NIC v1.1 JSON for einvoice1.gst.gov.in upload, then enter the generated 64-char IRN, Ack No & Signed QR so they auto-print on Tax Invoice PDFs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    Button(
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
        items(eligible, key = { it.id }) { inv ->
            val hasIrn = inv.irnNo.isNotBlank()
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${inv.voucherNo} - ${inv.partyName}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Date: ${inv.voucherDate} | Net: INR ${Phase4Engines.fmtInr(inv.netAmount)}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        }
                        Surface(
                            color = if (hasIrn) extras.successBg else extras.warningBg,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                if (hasIrn) "IRN GENERATED" else "PENDING IRN",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (hasIrn) {
                        Text("IRN: ${inv.irnNo}", style = MaterialTheme.typography.labelSmall)
                        Text("Ack No: ${inv.ackNo} | Ack Date: ${inv.ackDate}", style = MaterialTheme.typography.labelSmall, color = extras.textMeta)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editingVoucher = inv }, modifier = Modifier.testTag("edit_irn_${inv.id}")) {
                            Icon(Icons.Default.QrCode2, contentDescription = "IRN", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (hasIrn) "Edit IRN / QR" else "Enter IRN / Ack")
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
        var irn by remember(target.id) { mutableStateOf(target.irnNo) }
        var ackNo by remember(target.id) { mutableStateOf(target.ackNo) }
        var ackDate by remember(target.id) { mutableStateOf(target.ackDate.ifBlank { Phase4Engines.todayStr() }) }
        var qrText by remember(target.id) { mutableStateOf(target.signedQrText) }

        AlertDialog(
            onDismissRequest = { editingVoucher = null },
            title = { Text("NIC e-Invoice IRN — ${target.voucherNo}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = irn, onValueChange = { irn = it }, label = { Text("IRN (64-char Hash)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ackNo, onValueChange = { ackNo = it }, label = { Text("Acknowledgement No") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ackDate, onValueChange = { ackDate = it }, label = { Text("Ack Date & Time") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = qrText, onValueChange = { qrText = it }, label = { Text("Signed QR String (Optional)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateVoucherEInvoice(target, irn, ackNo, ackDate, qrText)
                    editingVoucher = null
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
    canDelete: Boolean
) {
    val extras = LocalGvplTheme.current
    val banking by viewModel.bankingComplianceRecords.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    val pdcList = remember(banking, search) {
        banking.filter {
            it.recordType in listOf("PDC_CHEQUE", "BANK_RECON") &&
                (search.isBlank() || it.partyName.contains(search, true) || it.chequeNo.contains(search, true) || it.bankName.contains(search, true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("accounts_pdc_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Post-Dated Cheques (PDC) & Bank Reconciliation (${pdcList.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Button(onClick = { showAdd = true }, modifier = Modifier.testTag("add_pdc_btn")) {
                    Icon(Icons.Default.Add, contentDescription = "Add PDC", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add PDC / Bank")
                }
            }
        }
        items(pdcList, key = { it.id }) { rec ->
            val bg = when (rec.status) {
                "CLEARED", "RECONCILED" -> extras.successBg
                "BOUNCED" -> extras.dangerBg
                else -> extras.warningBg
            }
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${rec.docNo} | ${rec.partyName}", fontWeight = FontWeight.Bold)
                            Text("Chq #${rec.chequeNo} (${rec.bankName}) | Date: ${rec.chequeDate} | ${rec.direction}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                            Text("Amount: INR ${Phase4Engines.fmtInr(rec.amount)} | Ref: ${rec.voucherRefNo.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                            Text(rec.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (rec.status != "CLEARED" && rec.status != "RECONCILED") {
                            OutlinedButton(onClick = {
                                viewModel.saveBankingComplianceRecord(rec.copy(status = "CLEARED", clearedDate = Phase4Engines.todayStr()))
                            }) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Clear", modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Mark Cleared")
                            }
                            OutlinedButton(onClick = {
                                viewModel.saveBankingComplianceRecord(rec.copy(status = "BOUNCED"))
                            }) { Text("Mark Bounced") }
                        }
                        if (canDelete) {
                            IconButton(onClick = { viewModel.deleteBankingComplianceRecord(rec) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete PDC")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var recType by remember { mutableStateOf("PDC_CHEQUE") }
        var direction by remember { mutableStateOf("INWARD") }
        var partyName by remember { mutableStateOf(parties.firstOrNull()?.companyName.orEmpty()) }
        var bankName by remember { mutableStateOf("HDFC Bank") }
        var chequeNo by remember { mutableStateOf("") }
        var chequeDate by remember { mutableStateOf(Phase4Engines.todayStr()) }
        var voucherRef by remember { mutableStateOf("") }
        var amountStr by remember { mutableStateOf("") }
        var remark by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New PDC / Bank Reconciliation Entry") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Entry Type", recType, listOf("PDC_CHEQUE", "BANK_RECON"), onSelect = { recType = it })
                    ErpDropdownField("Direction", direction, listOf("INWARD", "OUTWARD"), onSelect = { direction = it })
                    OutlinedTextField(value = partyName, onValueChange = { partyName = it }, label = { Text("Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bankName, onValueChange = { bankName = it }, label = { Text("Bank Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = chequeNo, onValueChange = { chequeNo = it }, label = { Text("Cheque / UTR No") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = chequeDate, onValueChange = { chequeDate = it }, label = { Text("Cheque / Value Date (dd-MM-yyyy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount (INR) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = voucherRef, onValueChange = { voucherRef = it }, label = { Text("Invoice / Bill Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Remark") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = partyName.isNotBlank() && (amountStr.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        viewModel.saveBankingComplianceRecord(
                            BankingComplianceRecord(
                                recordType = recType,
                                direction = direction,
                                partyName = partyName.trim(),
                                bankName = bankName.trim(),
                                chequeNo = chequeNo.trim(),
                                chequeDate = chequeDate.trim(),
                                voucherRefNo = voucherRef.trim(),
                                amount = amountStr.toDoubleOrNull() ?: 0.0,
                                status = if (recType == "BANK_RECON") "RECONCILED" else "PENDING",
                                remark = remark.trim()
                            )
                        )
                        showAdd = false
                    }
                ) { Text("Save Entry") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun TdsTcsTabSection(
    viewModel: ErpViewModel,
    search: String,
    fy: String,
    canDelete: Boolean
) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    val banking by viewModel.bankingComplianceRecords.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    val tdsList = remember(banking, search) {
        banking.filter {
            it.recordType == "TDS_ENTRY" &&
                (search.isBlank() || it.partyName.contains(search, true) || it.tdsSection.contains(search, true) || it.partyPan.contains(search, true))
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
                        Button(onClick = { showAdd = true }, modifier = Modifier.testTag("add_tds_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "Add TDS", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New TDS/TCS")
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
        items(tdsList, key = { it.id }) { rec ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${rec.docNo} | Sec ${rec.tdsSection} — ${rec.partyName}", fontWeight = FontWeight.Bold)
                        Text("PAN: ${rec.partyPan.ifBlank { "-" }} | Base: INR ${Phase4Engines.fmtInr(rec.taxableBase)} @ ${rec.ratePercent}%", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                        Text("TDS/TCS: INR ${Phase4Engines.fmtInr(rec.amount)} | Challan: ${rec.challanNo.ifBlank { "Pending" }} (${rec.status})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (canDelete) {
                        IconButton(onClick = { viewModel.deleteBankingComplianceRecord(rec) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete TDS")
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var section by remember { mutableStateOf("194C") }
        var direction by remember { mutableStateOf("TDS_DEDUCTED") }
        var partyName by remember { mutableStateOf(parties.firstOrNull()?.companyName.orEmpty()) }
        var pan by remember { mutableStateOf(parties.firstOrNull()?.pan.orEmpty()) }
        var baseStr by remember { mutableStateOf("") }
        var rateStr by remember { mutableStateOf("2.0") }
        var billRef by remember { mutableStateOf("") }
        var challanNo by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New TDS / TCS Compliance Entry") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpDropdownField("Section", section, listOf("194C", "194J", "194Q", "206C"), onSelect = {
                        section = it
                        rateStr = when (it) {
                            "194C" -> "2.0"
                            "194J" -> "10.0"
                            "194Q" -> "0.1"
                            else -> "0.1"
                        }
                    })
                    ErpDropdownField("Type", direction, listOf("TDS_DEDUCTED", "TCS_COLLECTED"), onSelect = { direction = it })
                    OutlinedTextField(value = partyName, onValueChange = { partyName = it }, label = { Text("Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pan, onValueChange = { pan = it.uppercase() }, label = { Text("Party PAN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = baseStr, onValueChange = { baseStr = it }, label = { Text("Taxable Base (INR) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("TDS / TCS Rate %") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = billRef, onValueChange = { billRef = it }, label = { Text("Bill / Invoice Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = challanNo, onValueChange = { challanNo = it }, label = { Text("Challan No (BSR/CIN)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = partyName.isNotBlank() && (baseStr.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        val base = baseStr.toDoubleOrNull() ?: 0.0
                        val rt = rateStr.toDoubleOrNull() ?: 2.0
                        viewModel.saveBankingComplianceRecord(
                            BankingComplianceRecord(
                                recordType = "TDS_ENTRY",
                                direction = direction,
                                tdsSection = section,
                                partyName = partyName.trim(),
                                partyPan = pan.trim(),
                                voucherRefNo = billRef.trim(),
                                taxableBase = base,
                                ratePercent = rt,
                                amount = (base * rt) / 100.0,
                                challanNo = challanNo.trim(),
                                status = if (challanNo.isNotBlank()) "FILED" else "PENDING"
                            )
                        )
                        showAdd = false
                    }
                ) { Text("Save TDS Entry") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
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
                        "Revenue: INR ${Phase4Engines.fmtInr(totalRev)} | Actual Cost: INR ${Phase4Engines.fmtInr(totalCost)} | Net Profit: INR ${Phase4Engines.fmtInr(totalProfit)} (${String.format(Locale.US, "%.1f", avgMargin)}%)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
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
