package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import com.example.data.EnterpriseEngines
import com.example.data.ErpValidation
import com.example.data.FinanceVoucherRecord
import com.example.data.PartyRecord
import com.example.services.ShareAndLabelService
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class AccountsTab(val label: String) {
    SALES_INVOICES("Sales Invoices"),
    E_INVOICE("e-Invoice IRN"),
    EXPORT_INVOICES("Export (USD/EUR)"),
    PURCHASE_BILLS("Purchase Bills (3-Way)"),
    RECEIPTS_PAYMENTS("Receipts & Notes"),
    PDC_BANK("PDC & Bank Recon"),
    TDS_TCS("TDS & TCS"),
    JOB_COSTING("Order Job Costing"),
    FACTORY_EXPENSES("Factory Expenses"),
    AGEING_LEDGER("Party Ageing 30/60/90d"),
    TALLY_GST_EXPORTS("Miracle, Tally & GST")
}

@Composable
fun AccountsBillingScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    val vouchers by viewModel.financeVouchers.collectAsStateWithLifecycle()
    val allVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val factoryExpenses by viewModel.factoryExpenses.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val fy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(AccountsTab.SALES_INVOICES) }
    var search by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf<String?>(null) }
    var settleTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }

    val salesInvoices = remember(vouchers, search) {
        vouchers.filter {
            it.voucherType == "SALES_INVOICE" &&
                (search.isBlank() || it.voucherNo.contains(search, true) || it.partyName.contains(search, true) || it.refDocNo.contains(search, true))
        }
    }
    val purchaseBills = remember(vouchers, search) {
        vouchers.filter {
            it.voucherType == "PURCHASE_BILL" &&
                (search.isBlank() || it.voucherNo.contains(search, true) || it.partyName.contains(search, true) || it.soOrPoNo.contains(search, true))
        }
    }
    val otherVouchers = remember(vouchers, search) {
        vouchers.filter {
            it.voucherType in listOf("RECEIPT", "PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE") &&
                (search.isBlank() || it.voucherNo.contains(search, true) || it.partyName.contains(search, true))
        }
    }
    val ageingRows = remember(vouchers, parties, search) {
        EnterpriseEngines.computePartyAgeingLedger(vouchers, parties).filter {
            search.isBlank() || it.partyName.contains(search, true) || it.partyGstin.contains(search, true)
        }
    }

    val unbilledChallans = remember(dispatches, allVouchers) {
        val billedRefs = allVouchers.filter { it.voucherType == "SALES_INVOICE" && it.status != "CANCELLED" }
            .map { it.refDocNo.trim().uppercase() }.toSet()
        dispatches.filter {
            it.recordType != "PACKING" &&
                it.dispatchNo.isNotBlank() &&
                it.dispatchNo.trim().uppercase() !in billedRefs
        }.take(6)
    }

    val totalReceivable = remember(salesInvoices) { salesInvoices.filter { it.status != "CANCELLED" }.sumOf { it.balanceAmount } }
    val totalPayable = remember(purchaseBills) { purchaseBills.filter { it.status != "CANCELLED" }.sumOf { it.balanceAmount } }
    val outGst = remember(salesInvoices) { salesInvoices.filter { it.status != "CANCELLED" }.sumOf { it.cgstAmount + it.sgstAmount + it.igstAmount } }
    val inItc = remember(purchaseBills) { purchaseBills.filter { it.status != "CANCELLED" }.sumOf { it.cgstAmount + it.sgstAmount + it.igstAmount } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("accounts_billing_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Accounts, GST, Exports & Miracle Sync",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "GST Sales & USD/EUR Exports, 3-Way Purchase Bills, Factory Expenses, Ageing & Miracle/Tally Sync",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textMeta
                )
            }
            Button(
                onClick = {
                    showCreateDialog = when (activeTab) {
                        AccountsTab.PURCHASE_BILLS -> "PURCHASE_BILL"
                        AccountsTab.RECEIPTS_PAYMENTS -> "RECEIPT"
                        else -> "SALES_INVOICE"
                    }
                },
                modifier = Modifier.testTag("new_voucher_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Voucher", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New Voucher")
            }
        }

        Spacer(Modifier.height(10.dp))

        // KPI Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountKpiChip("Receivable Due", "INR ${fmtCur(totalReceivable)}", extras.warningBg)
            AccountKpiChip("Payable Due", "INR ${fmtCur(totalPayable)}", extras.dangerBg)
            AccountKpiChip("Output GST", "INR ${fmtCur(outGst)}", MaterialTheme.colorScheme.secondaryContainer)
            AccountKpiChip("Input ITC", "INR ${fmtCur(inItc)}", extras.successBg)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountsTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("accounts_tab_${tab.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (activeTab != AccountsTab.TALLY_GST_EXPORTS) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search voucher no, party, GSTIN, DC/PO...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("accounts_search_input")
            )
            Spacer(Modifier.height(8.dp))
        }

        when (activeTab) {
            AccountsTab.SALES_INVOICES -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (unbilledChallans.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        "1-Click Invoice from Unbilled Delivery Challans (${unbilledChallans.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        unbilledChallans.forEach { dc ->
                                            OutlinedButton(
                                                onClick = { viewModel.createSalesInvoiceFromChallan(dc) },
                                                modifier = Modifier.testTag("invoice_from_dc_${dc.id}")
                                            ) {
                                                Text("${dc.dispatchNo} - ${dc.customerName.take(18)}")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (salesInvoices.isEmpty()) {
                        item {
                            Text(
                                "No Sales Tax Invoices recorded for FY $fy yet. Tap New Voucher or generate 1-click from a Delivery Challan above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extras.textMeta,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    }

                    items(salesInvoices, key = { it.id }) { inv ->
                        val party = parties.firstOrNull { it.companyName.equals(inv.partyName, true) }
                        VoucherCard(
                            voucher = inv,
                            subtitle = "DC: ${inv.refDocNo.ifBlank { "-" }} | SO: ${inv.soOrPoNo.ifBlank { "-" }} | E-Way: ${inv.ewayBillNo.ifBlank { "Pending" }}",
                            matchBadge = null,
                            canDelete = session.isAdmin,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, inv, party) },
                            onSettle = { settleTarget = inv },
                            onWhatsApp = {
                                val msg = "GVPL Tax Invoice ${inv.voucherNo} (${inv.voucherDate})\nParty: ${inv.partyName}\nTotal: INR ${fmtCur(inv.netAmount)}\nBalance Due: INR ${fmtCur(inv.balanceAmount)}\nDue Date: ${inv.dueDate}\nRef: ${inv.refDocNo}"
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", msg)
                            },
                            onEmail = {
                                val body = "Dear ${inv.partyName},\n\nPlease find details of GST Tax Invoice ${inv.voucherNo} dated ${inv.voucherDate}.\nNet Amount: INR ${fmtCur(inv.netAmount)}\nBalance Due: INR ${fmtCur(inv.balanceAmount)}\nDue Date: ${inv.dueDate}\nE-Way Bill: ${inv.ewayBillNo.ifBlank { "N/A" }}\n\nRegards,\n${company.companyName}"
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "GST Tax Invoice ${inv.voucherNo} - ${company.companyName}", body)
                            },
                            onDelete = { viewModel.deleteFinanceVoucher(inv) }
                        )
                    }
                }
            }

            AccountsTab.PURCHASE_BILLS -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (purchaseBills.isEmpty()) {
                        item {
                            Text(
                                "No Supplier Purchase Bills recorded for FY $fy yet. Tap New Voucher to match a Supplier Bill against PO + GRN.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extras.textMeta,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    }
                    items(purchaseBills, key = { it.id }) { bill ->
                        val linkedPo = purchaseDocs.firstOrNull { it.docNo.equals(bill.soOrPoNo, true) }
                        val linkedGrn = storeTxns.firstOrNull { it.txnType == "GRN" && it.docNo.equals(bill.refDocNo, true) }
                        val variance = if (linkedPo != null) abs(bill.netAmount - linkedPo.netAmount) else -1.0
                        val matchLabel = when {
                            linkedPo != null && linkedGrn != null && variance <= 10.0 -> "3-WAY MATCHED (PO+GRN OK)"
                            linkedPo != null && linkedGrn != null -> "VARIANCE: INR ${fmtCur(variance)} vs PO"
                            linkedPo != null || linkedGrn != null -> "PARTIAL MATCH (${if (linkedPo != null) "PO OK" else "GRN OK"})"
                            else -> "DIRECT BILL (NO PO/GRN LINK)"
                        }
                        val party = parties.firstOrNull { it.companyName.equals(bill.partyName, true) }
                        VoucherCard(
                            voucher = bill,
                            subtitle = "GRN: ${bill.refDocNo.ifBlank { "-" }} | PO: ${bill.soOrPoNo.ifBlank { "-" }}",
                            matchBadge = matchLabel,
                            canDelete = session.isAdmin,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, bill, party) },
                            onSettle = { settleTarget = bill },
                            onWhatsApp = {
                                val msg = "GVPL Purchase Bill ${bill.voucherNo} (${bill.voucherDate})\nSupplier: ${bill.partyName}\nPO: ${bill.soOrPoNo} | GRN: ${bill.refDocNo}\nBill Amount: INR ${fmtCur(bill.netAmount)}\nStatus: ${bill.status}"
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", msg)
                            },
                            onEmail = {
                                val body = "Supplier Bill ${bill.voucherNo} for PO ${bill.soOrPoNo} / GRN ${bill.refDocNo} recorded for INR ${fmtCur(bill.netAmount)} ($matchLabel)."
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "Purchase Bill ${bill.voucherNo} - GVPL", body)
                            },
                            onDelete = { viewModel.deleteFinanceVoucher(bill) }
                        )
                    }
                }
            }

            AccountsTab.RECEIPTS_PAYMENTS -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("RECEIPT" to "+ Receipt", "PAYMENT" to "+ Payment", "CREDIT_NOTE" to "+ Credit Note", "DEBIT_NOTE" to "+ Debit Note").forEach { (type, lbl) ->
                                OutlinedButton(onClick = { showCreateDialog = type }) { Text(lbl) }
                            }
                        }
                    }
                    items(otherVouchers, key = { it.id }) { v ->
                        val party = parties.firstOrNull { it.companyName.equals(v.partyName, true) }
                        VoucherCard(
                            voucher = v,
                            subtitle = "Mode: ${v.paymentMode.ifBlank { "-" }} | Ref: ${v.paymentRef.ifBlank { v.refDocNo.ifBlank { "-" } }}",
                            matchBadge = v.voucherType.replace("_", " "),
                            canDelete = session.isAdmin,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, v, party) },
                            onSettle = null,
                            onWhatsApp = {
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", "GVPL ${v.voucherType.replace("_", " ")} ${v.voucherNo} (${v.voucherDate}) — INR ${fmtCur(v.netAmount)} Ref: ${v.paymentRef}")
                            },
                            onEmail = {
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "GVPL ${v.voucherNo}", "Voucher ${v.voucherNo} dated ${v.voucherDate} for INR ${fmtCur(v.netAmount)} (${v.paymentMode}).")
                            },
                            onDelete = { viewModel.deleteFinanceVoucher(v) }
                        )
                    }
                }
            }

            AccountsTab.AGEING_LEDGER -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (ageingRows.isEmpty()) {
                        item {
                            Text("No party ledger balances found for FY $fy.", color = extras.textMeta, modifier = Modifier.padding(16.dp))
                        }
                    }
                    items(ageingRows, key = { "${it.partyType}_${it.partyName}" }) { row ->
                        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(row.partyName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${row.partyType} | GSTIN: ${row.partyGstin.ifBlank { "URP" }} | Open: ${row.openVoucherCount}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
                                    }
                                    Text(
                                        "INR ${fmtCur(row.netBalance)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (row.netBalance > 0.5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("0-30d: ${fmtCur(row.bucket0To30)}", style = MaterialTheme.typography.labelSmall)
                                    Text("31-60d: ${fmtCur(row.bucket31To60)}", style = MaterialTheme.typography.labelSmall)
                                    Text("61-90d: ${fmtCur(row.bucket61To90)}", style = MaterialTheme.typography.labelSmall)
                                    Text("90+d: ${fmtCur(row.bucket90Plus)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (row.bucket90Plus > 0) MaterialTheme.colorScheme.error else extras.textMeta)
                                }
                                if (row.netBalance > 0.5) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            val msg = "Payment Reminder — ${company.companyName}\nDear ${row.partyName},\nOutstanding Balance: INR ${fmtCur(row.netBalance)} (${row.openVoucherCount} open invoices, max overdue ${row.overdueDaysMax} days).\nKindly arrange remittance at earliest. Thank you."
                                            ShareAndLabelService.shareViaWhatsApp(context, row.phone, msg)
                                        }) {
                                            Icon(Icons.Default.Share, contentDescription = "WhatsApp Reminder", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("WhatsApp Reminder")
                                        }
                                        OutlinedButton(onClick = {
                                            val body = "Dear ${row.partyName},\n\nGentle reminder regarding your outstanding balance of INR ${fmtCur(row.netBalance)} across ${row.openVoucherCount} open invoice(s).\n0-30d: INR ${fmtCur(row.bucket0To30)}\n31-60d: INR ${fmtCur(row.bucket31To60)}\n61-90d: INR ${fmtCur(row.bucket61To90)}\n90+d: INR ${fmtCur(row.bucket90Plus)}\n\nRegards,\nAccounts Team, ${company.companyName}"
                                            ShareAndLabelService.shareViaEmail(context, row.email, "Payment Reminder: Outstanding INR ${fmtCur(row.netBalance)}", body)
                                        }) {
                                            Icon(Icons.Default.Email, contentDescription = "Email Reminder", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Email Reminder")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AccountsTab.EXPORT_INVOICES -> {
                ExportInvoicesTabSection(
                    viewModel = viewModel,
                    search = search,
                    vouchers = vouchers,
                    allVouchers = allVouchers,
                    parties = parties,
                    company = company,
                    fy = fy,
                    canDelete = session.isAdmin,
                    onSettle = { settleTarget = it }
                )
            }

            AccountsTab.E_INVOICE -> {
                EInvoiceTabSection(
                    viewModel = viewModel,
                    vouchers = vouchers,
                    parties = parties,
                    company = company,
                    fy = fy,
                    search = search
                )
            }

            AccountsTab.PDC_BANK -> {
                PdcBankReconTabSection(
                    viewModel = viewModel,
                    search = search,
                    canDelete = session.isAdmin
                )
            }

            AccountsTab.TDS_TCS -> {
                TdsTcsTabSection(
                    viewModel = viewModel,
                    search = search,
                    fy = fy,
                    canDelete = session.isAdmin
                )
            }

            AccountsTab.JOB_COSTING -> {
                OrderJobCostingTabSection(
                    viewModel = viewModel,
                    search = search
                )
            }

            AccountsTab.FACTORY_EXPENSES -> {
                FactoryExpensesTabSection(
                    viewModel = viewModel,
                    search = search,
                    fy = fy,
                    canDelete = session.isAdmin
                )
            }

            AccountsTab.TALLY_GST_EXPORTS -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiracleSyncHubSection(
                        viewModel = viewModel,
                        company = company,
                        vouchers = vouchers,
                        allVouchers = allVouchers,
                        expenses = factoryExpenses,
                        parties = parties,
                        items = items,
                        fy = fy
                    )
                    ExportFormatCard(
                        title = "Tally Prime XML Import (Vouchers)",
                        subtitle = "Exports all ${vouchers.size} Sales, Purchase, Receipt, Payment, CN & DN vouchers in standard Tally Prime XML envelope.",
                        buttonLabel = "Export Tally Prime XML",
                        testTag = "export_tally_xml_btn",
                        onClick = {
                            val xml = EnterpriseEngines.generateTallyPrimeXml(company, vouchers)
                            ShareAndLabelService.shareTextFile(context, "GVPL_Tally_Vouchers_FY$fy.xml", "application/xml", xml, "GVPL Tally Prime XML FY $fy")
                        }
                    )
                    ExportFormatCard(
                        title = "GSTR-1 Outward Supplies & HSN Summary (CSV)",
                        subtitle = "B2B GST Sales Register (${salesInvoices.size} invoices) + consolidated HSN-wise taxable & CGST/SGST/IGST breakdown.",
                        buttonLabel = "Export GSTR-1 CSV",
                        testTag = "export_gstr1_csv_btn",
                        onClick = {
                            val csv = EnterpriseEngines.generateGstr1Csv(vouchers)
                            ShareAndLabelService.shareTextFile(context, "GVPL_GSTR1_FY$fy.csv", "text/csv", csv, "GVPL GSTR-1 CSV FY $fy")
                        }
                    )
                    ExportFormatCard(
                        title = "GSTR-3B Monthly Tax & ITC Reconciliation (CSV)",
                        subtitle = "Output GST: INR ${fmtCur(outGst)} | Eligible Input ITC: INR ${fmtCur(inItc)} | Net Payable: INR ${fmtCur(outGst - inItc)}",
                        buttonLabel = "Export GSTR-3B CSV",
                        testTag = "export_gstr3b_csv_btn",
                        onClick = {
                            val csv = EnterpriseEngines.generateGstr3bCsv(vouchers)
                            ShareAndLabelService.shareTextFile(context, "GVPL_GSTR3B_FY$fy.csv", "text/csv", csv, "GVPL GSTR-3B CSV FY $fy")
                        }
                    )
                    ExportFormatCard(
                        title = "NIC E-Way Bill Bulk JSON (v1.0.0421)",
                        subtitle = "Upload directly to ewaybillgst.gov.in for all active Sales Invoices with Vehicle, Transport & HSN codes.",
                        buttonLabel = "Export E-Way Bill JSON",
                        testTag = "export_eway_json_btn",
                        onClick = {
                            val json = EnterpriseEngines.generateNicEwayBillJson(company, vouchers, parties)
                            ShareAndLabelService.shareTextFile(context, "GVPL_EWayBill_FY$fy.json", "application/json", json, "GVPL NIC E-Way Bill JSON FY $fy")
                        }
                    )
                }
            }
        }
    }

    showCreateDialog?.let { initType ->
        CreateVoucherDialog(
            initialType = initType,
            fy = fy,
            existingVouchers = allVouchers,
            companyGstin = company.gstin,
            parties = parties,
            onDismiss = { showCreateDialog = null },
            onSave = { rec ->
                viewModel.saveFinanceVoucher(rec)
                showCreateDialog = null
            }
        )
    }

    settleTarget?.let { target ->
        SettleVoucherDialog(
            voucher = target,
            onDismiss = { settleTarget = null },
            onConfirm = { amt, mode, ref ->
                viewModel.recordVoucherSettlement(target, amt, mode, ref)
                settleTarget = null
            }
        )
    }
}

@Composable
private fun AccountKpiChip(label: String, value: String, bg: androidx.compose.ui.graphics.Color) {
    Surface(color = bg, shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ExportFormatCard(title: String, subtitle: String, buttonLabel: String, testTag: String, onClick: () -> Unit) {
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalGvplTheme.current.textMeta)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onClick, modifier = Modifier.testTag(testTag)) {
                Icon(Icons.Default.Download, contentDescription = buttonLabel, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun VoucherCard(
    voucher: FinanceVoucherRecord,
    subtitle: String,
    matchBadge: String?,
    canDelete: Boolean,
    onPrint: () -> Unit,
    onSettle: (() -> Unit)?,
    onWhatsApp: () -> Unit,
    onEmail: () -> Unit,
    onDelete: () -> Unit
) {
    val extras = LocalGvplTheme.current
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(voucher.voucherNo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Surface(
                    color = when (voucher.status) {
                        "PAID" -> extras.successBg
                        "PARTIAL" -> extras.warningBg
                        else -> extras.dangerBg
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(voucher.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(voucher.partyName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Date: ${voucher.voucherDate} | Due: ${voucher.dueDate.ifBlank { "-" }} | GSTIN: ${voucher.partyGstin.ifBlank { "URP" }}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
            if (!matchBadge.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp)) {
                    Text(matchBadge, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Net: INR ${fmtCur(voucher.netAmount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text("Bal: INR ${fmtCur(voucher.balanceAmount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (voucher.balanceAmount > 0.5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onSettle != null && voucher.balanceAmount > 0.5) {
                    OutlinedButton(onClick = onSettle) {
                        Icon(Icons.Default.Payments, contentDescription = "Record Payment", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pay")
                    }
                }
                IconButton(onClick = onPrint) { Icon(Icons.Default.Print, contentDescription = "Print Tax Invoice PDF") }
                IconButton(onClick = onWhatsApp) { Icon(Icons.Default.Share, contentDescription = "Share via WhatsApp") }
                IconButton(onClick = onEmail) { Icon(Icons.Default.Email, contentDescription = "Share via Email") }
                if (canDelete) {
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete Voucher", tint = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
private fun CreateVoucherDialog(
    initialType: String,
    fy: String,
    existingVouchers: List<FinanceVoucherRecord>,
    companyGstin: String,
    parties: List<PartyRecord>,
    onDismiss: () -> Unit,
    onSave: (FinanceVoucherRecord) -> Unit
) {
    val today = remember { SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date()) }
    val initParty = parties.firstOrNull()
    val initDefaults = remember(initParty) { ErpValidation.resolvePartyTaxDefaults(initParty) }
    var voucherType by remember { mutableStateOf(initialType) }
    var partyName by remember { mutableStateOf(initParty?.companyName ?: "") }
    var partyGstin by remember { mutableStateOf(initParty?.gstin ?: "") }
    var refDocNo by remember { mutableStateOf("") }
    var soOrPoNo by remember { mutableStateOf("") }
    var itemDesc by remember { mutableStateOf("Industrial Valve Supply") }
    var hsnCode by remember { mutableStateOf("84818030") }
    var qtyStr by remember { mutableStateOf("10") }
    var rateStr by remember { mutableStateOf("1250") }
    var gstPctStr by remember { mutableStateOf("18") }
    var tdsPctStr by remember {
        mutableStateOf(if (initDefaults.tdsApplicable && initDefaults.tdsPercent > 0.0) initDefaults.tdsPercent.toString() else "0")
    }
    var tcsPctStr by remember {
        mutableStateOf(if (initDefaults.tcsApplicable && initDefaults.tcsPercent > 0.0) initDefaults.tcsPercent.toString() else "0")
    }
    var ewayNo by remember { mutableStateOf("") }
    var vehicleNo by remember { mutableStateOf("") }
    var paymentMode by remember { mutableStateOf("NEFT / RTGS") }
    var paymentRef by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }

    val matchedParty = remember(parties, partyName) {
        parties.firstOrNull { it.companyName.equals(partyName.trim(), true) }
    }
    val partyDefaults = remember(matchedParty) {
        ErpValidation.resolvePartyTaxDefaults(matchedParty)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create ${voucherType.replace("_", " ")}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("SALES_INVOICE", "PURCHASE_BILL", "RECEIPT", "PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE").forEach { t ->
                        FilterChip(selected = voucherType == t, onClick = { voucherType = t }, label = { Text(t.replace("_", " ")) })
                    }
                }
                OutlinedTextField(value = partyName, onValueChange = {
                    partyName = it
                    parties.firstOrNull { p -> p.companyName.equals(it.trim(), true) }?.let { found ->
                        partyGstin = found.gstin
                        val d = ErpValidation.resolvePartyTaxDefaults(found)
                        tdsPctStr = if (d.tdsApplicable && d.tdsPercent > 0.0) d.tdsPercent.toString() else "0"
                        tcsPctStr = if (d.tcsApplicable && d.tcsPercent > 0.0) d.tcsPercent.toString() else "0"
                    }
                }, label = { Text("Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = partyGstin, onValueChange = { partyGstin = it.uppercase() }, label = { Text("Party GSTIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Group: ${partyDefaults.ledgerGroup} | Party TDS: ${if (partyDefaults.tdsApplicable) "${partyDefaults.tdsPercent}%" else "Off"} | TCS: ${if (partyDefaults.tcsApplicable) "${partyDefaults.tcsPercent}%" else "Off"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalGvplTheme.current.textMeta
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = refDocNo, onValueChange = { refDocNo = it }, label = { Text("DC / GRN No") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = soOrPoNo, onValueChange = { soOrPoNo = it }, label = { Text("SO / PO No") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                if (voucherType in listOf("SALES_INVOICE", "PURCHASE_BILL", "CREDIT_NOTE", "DEBIT_NOTE")) {
                    OutlinedTextField(value = itemDesc, onValueChange = { itemDesc = it }, label = { Text("Item Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = hsnCode, onValueChange = { hsnCode = it }, label = { Text("HSN") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Rate") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = gstPctStr, onValueChange = { gstPctStr = it }, label = { Text("GST %") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = tdsPctStr, onValueChange = { tdsPctStr = it }, label = { Text("TDS %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = tcsPctStr, onValueChange = { tcsPctStr = it }, label = { Text("TCS %") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = ewayNo, onValueChange = { ewayNo = it }, label = { Text("E-Way Bill No") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = vehicleNo, onValueChange = { vehicleNo = it.uppercase() }, label = { Text("Vehicle No") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                } else {
                    OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Amount (INR) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = paymentMode, onValueChange = { paymentMode = it }, label = { Text("Mode (NEFT/UPI)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = paymentRef, onValueChange = { paymentRef = it }, label = { Text("UTR / Cheque Ref") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Remarks") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = partyName.isNotBlank(),
                onClick = {
                    val vNo = EnterpriseEngines.nextVoucherNo(existingVouchers, voucherType, fy)
                    val isDirectPay = voucherType in listOf("RECEIPT", "PAYMENT")
                    val qty = if (isDirectPay) 1.0 else qtyStr.toDoubleOrNull()?.coerceAtLeast(0.01) ?: 1.0
                    val rate = rateStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val gstPct = if (isDirectPay) 0.0 else gstPctStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 18.0
                    val tdsPct = if (isDirectPay) 0.0 else (tdsPctStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                    val tcsPct = if (isDirectPay) 0.0 else (tcsPctStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                    val line = EnterpriseEngines.VoucherLineItem(itemDesc, hsnCode, "NOS", qty, rate, gstPct)
                    val sub = line.taxableValue
                    val tax = line.taxAmount
                    val tdsAmt = kotlin.math.round(sub * tdsPct) / 100.0
                    val tcsAmt = kotlin.math.round((sub + tax) * tcsPct) / 100.0
                    val compState = companyGstin.ifBlank { "24" }.take(2)
                    val isInter = !isDirectPay && partyGstin.length >= 2 && partyGstin.take(2) != compState
                    val net = kotlin.math.round((sub + tax + tcsAmt - tdsAmt).coerceAtLeast(0.0) * 100.0) / 100.0
                    onSave(
                        FinanceVoucherRecord(
                            voucherType = voucherType,
                            voucherNo = vNo,
                            voucherDate = today,
                            dueDate = EnterpriseEngines.addDaysToDate(today, 30),
                            partyName = partyName.trim(),
                            partyGstin = partyGstin.trim(),
                            partyType = matchedParty?.partyType ?: if (voucherType in listOf("PURCHASE_BILL", "PAYMENT", "DEBIT_NOTE")) "SUPPLIER" else "CUSTOMER",
                            gstType = if (isDirectPay) "EXEMPT" else if (isInter) "IGST" else "CGST_SGST",
                            refDocNo = refDocNo.trim(),
                            soOrPoNo = soOrPoNo.trim(),
                            ewayBillNo = ewayNo.trim(),
                            vehicleNo = vehicleNo.trim(),
                            itemsJson = if (isDirectPay) "[]" else EnterpriseEngines.serializeVoucherLines(listOf(line)),
                            subTotal = sub,
                            cgstAmount = if (isInter || isDirectPay) 0.0 else tax / 2.0,
                            sgstAmount = if (isInter || isDirectPay) 0.0 else tax / 2.0,
                            igstAmount = if (isInter && !isDirectPay) tax else 0.0,
                            tcsAmount = tcsAmt,
                            tdsAmount = tdsAmt,
                            netAmount = net,
                            paidAmount = if (isDirectPay) net else 0.0,
                            balanceAmount = if (isDirectPay) 0.0 else net,
                            paymentMode = paymentMode,
                            paymentRef = paymentRef,
                            status = if (isDirectPay) "PAID" else "UNPAID",
                            remark = remark.trim()
                        )
                    )
                }
            ) { Text("Save Voucher") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SettleVoucherDialog(
    voucher: FinanceVoucherRecord,
    onDismiss: () -> Unit,
    onConfirm: (Double, String, String) -> Unit
) {
    var amtStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", voucher.balanceAmount)) }
    var mode by remember { mutableStateOf("NEFT / RTGS") }
    var ref by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment — ${voucher.voucherNo}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Party: ${voucher.partyName} | Balance Due: INR ${fmtCur(voucher.balanceAmount)}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = amtStr, onValueChange = { amtStr = it }, label = { Text("Amount Received / Paid (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = mode, onValueChange = { mode = it }, label = { Text("Payment Mode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("UTR / Cheque Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amtStr.toDoubleOrNull() ?: 0.0
                if (amt > 0.0) onConfirm(amt, mode, ref)
            }) { Text("Post Settlement") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun fmtCur(v: Double): String = String.format(Locale.US, "%,.2f", v)
