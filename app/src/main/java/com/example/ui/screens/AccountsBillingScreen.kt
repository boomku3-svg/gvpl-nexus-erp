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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restore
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Verified
import com.example.data.AccountsGstCapabilities
import com.example.data.AccountsGstValidation
import com.example.data.AppSettingsState
import com.example.data.ApprovalStateValues
import com.example.data.EnterpriseEngines
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpValidation
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplSalesCatalog
import com.example.data.PartyRecord
import com.example.data.SalesDocRecord
import com.example.data.ValveSerialRecord
import com.example.data.WarehouseBucket
import com.example.services.EnterprisePrintDossiers
import com.example.services.ShareAndLabelService
import com.example.ui.components.AdaptiveRowActions
import com.example.ui.components.ErpRowAction
import com.example.ui.components.RowActionGroup
import com.example.ui.components.RowActionTone
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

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
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val allValveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val fy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(AccountsTab.SALES_INVOICES) }
    var search by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf<String?>(null) }
    var editTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }
    var settleTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }
    var cancelTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }
    var reopenTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }
    var deleteOverrideTarget by remember { mutableStateOf<FinanceVoucherRecord?>(null) }

    val caps = remember(session) {
        AccountsGstCapabilities(
            canWrite = viewModel.canCurrentUserWrite("Account Master"),
            canModify = viewModel.canCurrentUserModify("Account Master"),
            canDelete = viewModel.canCurrentUserDelete("Account Master"),
            isAdmin = session.isAdmin
        )
    }

    val salesInvoices = remember(vouchers, search) {
        vouchers.filter {
            it.voucherType == "SALES_INVOICE" &&
                (search.isBlank() || it.voucherNo.contains(search, true) || it.partyName.contains(search, true) || it.refDocNo.contains(search, true))
        }
    }
    val exportInvoicesForKpi = remember(vouchers) {
        vouchers.filter { (it.voucherType == "EXPORT_INVOICE" || it.isExport) && it.status != "CANCELLED" }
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
        val billedRefs = allVouchers.filter {
            it.voucherType in setOf("SALES_INVOICE", "EXPORT_INVOICE") && it.status != "CANCELLED"
        }.map { it.refDocNo.trim().uppercase() }.toSet()
        dispatches.filter {
            it.recordType != "PACKING" &&
                !it.status.equals("CANCELLED", true) &&
                it.dispatchNo.isNotBlank() &&
                it.dispatchNo.trim().uppercase() !in billedRefs
        }.take(6)
    }

    val totalReceivable = remember(salesInvoices, exportInvoicesForKpi) {
        salesInvoices.filter { it.status != "CANCELLED" }.sumOf { it.balanceAmount } +
            exportInvoicesForKpi.sumOf {
                val fx = if (it.exchangeRate > 0.0) it.exchangeRate else 1.0
                it.balanceAmount * fx
            }
    }
    val totalPayable = remember(purchaseBills) { purchaseBills.filter { it.status != "CANCELLED" }.sumOf { it.balanceAmount } }
    val outGst = remember(vouchers) {
        vouchers.filter { it.status != "CANCELLED" && it.voucherType in setOf("SALES_INVOICE", "EXPORT_INVOICE", "DEBIT_NOTE") }
            .sumOf {
                val fx = if ((it.isExport || it.voucherType == "EXPORT_INVOICE") && it.exchangeRate > 0.0) it.exchangeRate else 1.0
                (it.cgstAmount + it.sgstAmount + it.igstAmount) * fx
            } -
            vouchers.filter { it.status != "CANCELLED" && it.voucherType == "CREDIT_NOTE" }
                .sumOf { it.cgstAmount + it.sgstAmount + it.igstAmount }
    }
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
            if (caps.canWrite || caps.isAdmin) {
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
                    if (unbilledChallans.isNotEmpty() && (caps.canWrite || caps.isAdmin)) {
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
                        val invGov = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(inv)
                        val pickedObjs = if (invGov.pickedSerials.isNotEmpty()) {
                            allValveSerials.filter { it.serialNo in invGov.pickedSerials }
                        } else emptyList()
                        val serialBadge = if (invGov.pickedSerials.isNotEmpty()) "${invGov.pickedSerials.size} Serial(s) | ${invGov.approvalState}" else invGov.approvalState
                        VoucherCard(
                            voucher = inv,
                            subtitle = "DC: ${inv.refDocNo.ifBlank { "-" }} | SO: ${inv.soOrPoNo.ifBlank { "-" }} | E-Way: ${inv.ewayBillNo.ifBlank { "Pending" }}",
                            matchBadge = serialBadge,
                            matchPositive = invGov.approvalState != ApprovalStateValues.PENDING_APPROVAL && invGov.approvalState != ApprovalStateValues.REJECTED,
                            caps = caps,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, inv, party) },
                            onPrintGatePass = if (pickedObjs.isNotEmpty()) {
                                { EnterprisePrintDossiers.printTaxInvoiceWithPickedSerials(context, inv, pickedObjs, company) }
                            } else null,
                            onEdit = { editTarget = inv },
                            onSettle = { settleTarget = inv },
                            onCancel = { cancelTarget = inv },
                            onReopen = { reopenTarget = inv },
                            onWhatsApp = {
                                val msg = "GVPL Tax Invoice ${inv.voucherNo} (${inv.voucherDate})\nParty: ${inv.partyName}\nTotal: INR ${fmtCur(inv.netAmount)}\nBalance Due: INR ${fmtCur(inv.balanceAmount)}\nDue Date: ${inv.dueDate}\nRef: ${inv.refDocNo}"
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", msg)
                            },
                            onEmail = {
                                val body = "Dear ${inv.partyName},\n\nPlease find details of GST Tax Invoice ${inv.voucherNo} dated ${inv.voucherDate}.\nNet Amount: INR ${fmtCur(inv.netAmount)}\nBalance Due: INR ${fmtCur(inv.balanceAmount)}\nDue Date: ${inv.dueDate}\nE-Way Bill: ${inv.ewayBillNo.ifBlank { "N/A" }}\n\nRegards,\n${company.companyName}"
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "GST Tax Invoice ${inv.voucherNo} - ${company.companyName}", body)
                            },
                            onReverse = if ((caps.canModify || caps.isAdmin) && inv.status != "UNPAID") ({ viewModel.reverseWorkflowRecord("finance_vouchers", inv.id, inv.voucherNo) }) else null,
                            onDelete = {
                                if (AccountsGstValidation.isVoucherLocked(inv)) deleteOverrideTarget = inv
                                else viewModel.deleteFinanceVoucher(inv)
                            }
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
                        val matchRes = AccountsGstValidation.evaluateThreeWayMatch(bill, purchaseDocs, storeTxns, allVouchers)
                        val matchLabel = when (matchRes.status) {
                            "MATCHED" -> "3-WAY MATCHED (PO+GRN OK)"
                            "MISMATCH" -> "MISMATCH: ${matchRes.issues.firstOrNull()?.take(48) ?: "Check PO/GRN"}"
                            "NO_PO" -> "NO ACTIVE PO LINK"
                            "NO_GRN" -> "NO GRN POSTED"
                            "DUPLICATE_BILL" -> "DUPLICATE VENDOR REF"
                            else -> null
                        }
                        val party = parties.firstOrNull { it.companyName.equals(bill.partyName, true) }
                        VoucherCard(
                            voucher = bill,
                            subtitle = "Bill Ref: ${bill.refDocNo.ifBlank { "-" }} | PO: ${bill.soOrPoNo.ifBlank { "-" }}",
                            matchBadge = matchLabel,
                            matchPositive = matchRes.isMatched,
                            caps = caps,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, bill, party) },
                            onEdit = { editTarget = bill },
                            onSettle = { settleTarget = bill },
                            onCancel = { cancelTarget = bill },
                            onReopen = { reopenTarget = bill },
                            onWhatsApp = {
                                val msg = "GVPL Purchase Bill ${bill.voucherNo} (${bill.voucherDate})\nSupplier: ${bill.partyName}\nPO: ${bill.soOrPoNo} | Ref: ${bill.refDocNo}\nBill Amount: INR ${fmtCur(bill.netAmount)}\nStatus: ${bill.status}"
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", msg)
                            },
                            onEmail = {
                                val body = "Supplier Bill ${bill.voucherNo} for PO ${bill.soOrPoNo} / Ref ${bill.refDocNo} recorded for INR ${fmtCur(bill.netAmount)} ($matchLabel)."
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "Purchase Bill ${bill.voucherNo} - GVPL", body)
                            },
                            onReverse = if ((caps.canModify || caps.isAdmin) && bill.status != "UNPAID") ({ viewModel.reverseWorkflowRecord("finance_vouchers", bill.id, bill.voucherNo) }) else null,
                            onDelete = {
                                if (AccountsGstValidation.isVoucherLocked(bill)) deleteOverrideTarget = bill
                                else viewModel.deleteFinanceVoucher(bill)
                            }
                        )
                    }
                }
            }

            AccountsTab.RECEIPTS_PAYMENTS -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (caps.canWrite || caps.isAdmin) {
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
                    }
                    if (otherVouchers.isEmpty()) {
                        item {
                            Text(
                                "No Receipts, Payments, Credit Notes, or Debit Notes found for FY $fy.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extras.textMeta,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    }
                    items(otherVouchers, key = { it.id }) { v ->
                        val party = parties.firstOrNull { it.companyName.equals(v.partyName, true) }
                        VoucherCard(
                            voucher = v,
                            subtitle = "Mode: ${v.paymentMode.ifBlank { "-" }} | Ref: ${v.paymentRef.ifBlank { v.refDocNo.ifBlank { "-" } }}",
                            matchBadge = v.voucherType.replace("_", " "),
                            caps = caps,
                            onPrint = { ShareAndLabelService.printGstTaxInvoicePdf(context, company, v, party) },
                            onEdit = { editTarget = v },
                            onSettle = if (v.voucherType in setOf("CREDIT_NOTE", "DEBIT_NOTE") && v.balanceAmount > 0.5) ({ settleTarget = v }) else null,
                            onCancel = { cancelTarget = v },
                            onReopen = { reopenTarget = v },
                            onWhatsApp = {
                                ShareAndLabelService.shareViaWhatsApp(context, party?.whatsapp?.ifBlank { party.mobile } ?: "", "GVPL ${v.voucherType.replace("_", " ")} ${v.voucherNo} (${v.voucherDate}) — INR ${fmtCur(v.netAmount)} Ref: ${v.paymentRef}")
                            },
                            onEmail = {
                                ShareAndLabelService.shareViaEmail(context, party?.email ?: "", "GVPL ${v.voucherNo}", "Voucher ${v.voucherNo} dated ${v.voucherDate} for INR ${fmtCur(v.netAmount)} (${v.paymentMode}).")
                            },
                            onReverse = if ((caps.canModify || caps.isAdmin) && v.status != "UNPAID") ({ viewModel.reverseWorkflowRecord("finance_vouchers", v.id, v.voucherNo) }) else null,
                            onDelete = {
                                if (AccountsGstValidation.isVoucherLocked(v)) deleteOverrideTarget = v
                                else viewModel.deleteFinanceVoucher(v)
                            }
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
                    caps = caps,
                    onSettle = { settleTarget = it },
                    onCancel = { cancelTarget = it },
                    onReopen = { reopenTarget = it }
                )
            }

            AccountsTab.E_INVOICE -> {
                EInvoiceTabSection(
                    viewModel = viewModel,
                    vouchers = vouchers,
                    parties = parties,
                    company = company,
                    fy = fy,
                    search = search,
                    caps = caps
                )
            }

            AccountsTab.PDC_BANK -> {
                PdcBankReconTabSection(
                    viewModel = viewModel,
                    search = search,
                    caps = caps
                )
            }

            AccountsTab.TDS_TCS -> {
                TdsTcsTabSection(
                    viewModel = viewModel,
                    search = search,
                    fy = fy,
                    caps = caps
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
                    caps = caps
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
                        subtitle = "B2B, B2CS/B2CL, Exports (EXPWP/EXPWOP), CN/DN + consolidated HSN-wise taxable & GST breakdown.",
                        buttonLabel = "Export GSTR-1 CSV",
                        testTag = "export_gstr1_csv_btn",
                        onClick = {
                            val csv = EnterpriseEngines.generateGstr1Csv(vouchers, company.gstin)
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

    if (showCreateDialog != null || editTarget != null) {
        val editing = editTarget
        val actorName = session.member?.displayName?.ifBlank { "Accounts" } ?: "Accounts"
        CreateVoucherDialog(
            initialType = editing?.voucherType ?: showCreateDialog ?: "SALES_INVOICE",
            existingVoucher = editing,
            fy = fy,
            existingVouchers = allVouchers,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns,
            salesDocs = allSalesDocs,
            valveSerials = allValveSerials,
            appSettings = appSettings,
            actorName = actorName,
            companyGstin = company.gstin,
            parties = parties,
            isAdmin = caps.isAdmin,
            onDismiss = {
                showCreateDialog = null
                editTarget = null
            },
            onSave = { rec, overrideReason, pickedSerials ->
                viewModel.saveFinanceVoucher(rec, overrideReason)
                if (rec.voucherType == "SALES_INVOICE" && pickedSerials.isNotEmpty()) {
                    viewModel.syncDispatchedSerialsForInvoice(
                        invoiceNo = rec.voucherNo,
                        dcNo = rec.refDocNo,
                        soNo = rec.soOrPoNo,
                        pickedSerialNos = pickedSerials
                    )
                }
                showCreateDialog = null
                editTarget = null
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

    cancelTarget?.let { target ->
        VoucherReasonDialog(
            title = "Cancel ${target.voucherNo}",
            message = "Enter a mandatory cancellation reason.${if (AccountsGstValidation.isVoucherLocked(target)) " (Admin override for ${AccountsGstValidation.voucherLockReason(target)})" else ""}",
            confirmLabel = "Cancel Voucher",
            isDestructive = true,
            onDismiss = { cancelTarget = null },
            onConfirm = { reason ->
                viewModel.cancelFinanceVoucher(target, reason)
                cancelTarget = null
            }
        )
    }

    reopenTarget?.let { target ->
        VoucherReasonDialog(
            title = "Reopen ${target.voucherNo}",
            message = "Admin override: enter reason to restore this cancelled voucher to its active balance status.",
            confirmLabel = "Reopen Voucher",
            isDestructive = false,
            onDismiss = { reopenTarget = null },
            onConfirm = { reason ->
                viewModel.reopenFinanceVoucher(target, reason)
                reopenTarget = null
            }
        )
    }

    deleteOverrideTarget?.let { target ->
        VoucherReasonDialog(
            title = "Delete Locked ${target.voucherNo}",
            message = "Admin override required (${AccountsGstValidation.voucherLockReason(target)}). Enter audit reason to delete.",
            confirmLabel = "Delete Voucher",
            isDestructive = true,
            onDismiss = { deleteOverrideTarget = null },
            onConfirm = { reason ->
                viewModel.deleteFinanceVoucher(target, reason)
                deleteOverrideTarget = null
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
    caps: AccountsGstCapabilities,
    matchPositive: Boolean = true,
    onPrint: () -> Unit,
    onPrintGatePass: (() -> Unit)? = null,
    onEdit: () -> Unit,
    onSettle: (() -> Unit)?,
    onCancel: () -> Unit,
    onReopen: () -> Unit,
    onWhatsApp: () -> Unit,
    onEmail: () -> Unit,
    onReverse: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val extras = LocalGvplTheme.current
    val isCancelled = AccountsGstValidation.isVoucherCancelled(voucher)
    val hasIrn = AccountsGstValidation.hasIrn(voucher)
    val canEdit = AccountsGstValidation.canEditVoucher(voucher, caps)
    val canDelete = AccountsGstValidation.canDeleteVoucher(voucher, caps)
    val canCancel = AccountsGstValidation.canCancelVoucher(voucher, caps)
    val canReopen = AccountsGstValidation.canReopenVoucher(voucher, caps)
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(voucher.voucherNo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hasIrn) {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                            Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = "IRN Locked", modifier = Modifier.size(11.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("IRN LOCKED", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Surface(
                        color = when (voucher.status) {
                            "PAID" -> extras.successBg
                            "PARTIAL" -> extras.warningBg
                            "CANCELLED" -> MaterialTheme.colorScheme.surfaceVariant
                            else -> extras.dangerBg
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(voucher.status, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(voucher.partyName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Date: ${voucher.voucherDate} | Due: ${voucher.dueDate.ifBlank { "-" }} | GSTIN: ${voucher.partyGstin.ifBlank { "URP" }}", style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = extras.textMeta)
            if (!matchBadge.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = if (matchPositive) MaterialTheme.colorScheme.secondaryContainer else extras.dangerBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(matchBadge, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Net: INR ${fmtCur(voucher.netAmount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Bal: INR ${fmtCur(if (isCancelled) 0.0 else voucher.balanceAmount)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (!isCancelled && voucher.balanceAmount > 0.5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            AdaptiveRowActions(
                menuTag = "voucher_actions_${voucher.id}",
                actions = buildList {
                    if (onSettle != null && !isCancelled && voucher.balanceAmount > 0.5 && (caps.canModify || caps.isAdmin)) {
                        add(
                            ErpRowAction(
                                id = "pay_${voucher.id}",
                                label = "Record Payment",
                                shortLabel = "Pay",
                                icon = Icons.Default.Payments,
                                tone = RowActionTone.SUCCESS,
                                testTag = "settle_voucher_${voucher.id}",
                                onClick = onSettle
                            )
                        )
                    }
                    if (canEdit) {
                        add(
                            ErpRowAction(
                                id = "edit_${voucher.id}",
                                label = "Edit Voucher",
                                icon = Icons.Default.Edit,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "edit_voucher_${voucher.id}",
                                onClick = onEdit
                            )
                        )
                    }
                    if (canCancel) {
                        add(
                            ErpRowAction(
                                id = "cancel_${voucher.id}",
                                label = "Cancel Voucher",
                                icon = Icons.Default.Block,
                                tone = RowActionTone.WARNING,
                                iconOnlyInline = true,
                                testTag = "cancel_voucher_${voucher.id}",
                                onClick = onCancel
                            )
                        )
                    }
                    if (canReopen) {
                        add(
                            ErpRowAction(
                                id = "reopen_${voucher.id}",
                                label = "Reopen Voucher",
                                icon = Icons.Default.Restore,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "reopen_voucher_${voucher.id}",
                                onClick = onReopen
                            )
                        )
                    }
                    add(
                        ErpRowAction(
                            id = "print_${voucher.id}",
                            label = "Print Tax Invoice PDF",
                            icon = Icons.Default.Print,
                            iconOnlyInline = true,
                            onClick = onPrint
                        )
                    )
                    if (onPrintGatePass != null) {
                        add(
                            ErpRowAction(
                                id = "gate_pass_${voucher.id}",
                                label = "Print Gate Pass with Picked Serials",
                                icon = Icons.Default.Verified,
                                tone = RowActionTone.PRIMARY,
                                iconOnlyInline = true,
                                testTag = "gate_pass_print_${voucher.id}",
                                onClick = onPrintGatePass
                            )
                        )
                    }
                    add(
                        ErpRowAction(
                            id = "wa_${voucher.id}",
                            label = "Share via WhatsApp",
                            icon = Icons.Default.Share,
                            tone = RowActionTone.SUCCESS,
                            iconOnlyInline = true,
                            onClick = onWhatsApp
                        )
                    )
                    add(
                        ErpRowAction(
                            id = "email_${voucher.id}",
                            label = "Share via Email",
                            icon = Icons.Default.Email,
                            iconOnlyInline = true,
                            onClick = onEmail
                        )
                    )
                    if (onReverse != null) {
                        add(
                            ErpRowAction(
                                id = "reverse_${voucher.id}",
                                label = "Reverse Stage",
                                icon = GvplIcons.RotateBack,
                                group = RowActionGroup.REVERSE,
                                iconOnlyInline = true,
                                testTag = "reverse_voucher_${voucher.id}",
                                onClick = onReverse
                            )
                        )
                    }
                    if (canDelete) {
                        add(
                            ErpRowAction(
                                id = "delete_${voucher.id}",
                                label = "Delete Voucher",
                                icon = Icons.Default.Delete,
                                group = RowActionGroup.DELETE,
                                iconOnlyInline = true,
                                testTag = "delete_voucher_${voucher.id}",
                                onClick = onDelete
                            )
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun VoucherReasonDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = reason,
                    onValueChange = {
                        reason = it
                        err = null
                    },
                    label = { Text("Reason *") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("voucher_reason_input")
                )
                if (err != null) {
                    Text(err!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (reason.trim().isEmpty()) err = "Please enter a reason."
                    else onConfirm(reason.trim())
                }
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateVoucherDialog(
    initialType: String,
    existingVoucher: FinanceVoucherRecord?,
    fy: String,
    existingVouchers: List<FinanceVoucherRecord>,
    purchaseDocs: List<com.example.data.PurchaseDocRecord>,
    storeTxns: List<com.example.data.StoreTxnRecord>,
    salesDocs: List<SalesDocRecord>,
    valveSerials: List<ValveSerialRecord>,
    appSettings: AppSettingsState,
    actorName: String,
    companyGstin: String,
    parties: List<PartyRecord>,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onSave: (FinanceVoucherRecord, String, List<String>) -> Unit
) {
    val isEdit = existingVoucher != null
    val today = remember { GvplSalesCatalog.todayIso() }
    val existingLines = remember(existingVoucher) {
        existingVoucher?.let { EnterpriseEngines.parseVoucherLines(it.itemsJson) } ?: emptyList()
    }
    val existingInvGov = remember(existingVoucher) {
        existingVoucher?.let { EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(it) }
    }
    val initParty = remember(existingVoucher, parties) {
        existingVoucher?.let { v -> parties.firstOrNull { it.companyName.equals(v.partyName, true) } } ?: parties.firstOrNull()
    }
    val initDefaults = remember(initParty) { ErpValidation.resolvePartyTaxDefaults(initParty) }
    var voucherType by remember { mutableStateOf(existingVoucher?.voucherType ?: initialType) }
    var voucherDate by remember {
        mutableStateOf(
            existingVoucher?.voucherDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) } ?: today
        )
    }
    var dueDate by remember {
        mutableStateOf(
            existingVoucher?.dueDate?.takeIf { it.isNotBlank() }?.let { AccountsGstValidation.normalizeIsoDate(it) }
                ?: AccountsGstValidation.normalizeIsoDate(EnterpriseEngines.addDaysToDate(today, 30))
        )
    }
    var partyName by remember { mutableStateOf(existingVoucher?.partyName ?: initParty?.companyName ?: "") }
    var partyGstin by remember { mutableStateOf(existingVoucher?.partyGstin ?: initParty?.gstin ?: "") }
    var refDocNo by remember { mutableStateOf(existingVoucher?.refDocNo ?: "") }
    var soOrPoNo by remember { mutableStateOf(existingVoucher?.soOrPoNo ?: "") }
    var invoicePrefix by remember {
        mutableStateOf(
            existingInvGov?.invoicePrefix?.ifBlank { appSettings.defaultInvoicePrefix }
                ?: appSettings.defaultInvoicePrefix.ifBlank { "GVPL/INV/" }
        )
    }
    var pickedSerials by remember {
        mutableStateOf(existingInvGov?.pickedSerials?.toSet() ?: emptySet())
    }
    var itemDesc by remember { mutableStateOf(existingLines.firstOrNull()?.itemName ?: "Industrial Valve Supply") }
    var hsnCode by remember { mutableStateOf(existingLines.firstOrNull()?.hsnCode ?: "84818030") }
    var qtyStr by remember { mutableStateOf(existingLines.firstOrNull()?.qty?.toString() ?: "10") }
    var rateStr by remember {
        mutableStateOf(
            existingLines.firstOrNull()?.rate?.toString()
                ?: existingVoucher?.netAmount?.takeIf { it > 0 }?.toString()
                ?: ""
        )
    }
    var gstPctStr by remember { mutableStateOf(existingLines.firstOrNull()?.gstPercent?.toString() ?: "18") }
    var tdsPctStr by remember {
        mutableStateOf(if (initDefaults.tdsApplicable && initDefaults.tdsPercent > 0.0) initDefaults.tdsPercent.toString() else "0")
    }
    var tcsPctStr by remember {
        mutableStateOf(if (initDefaults.tcsApplicable && initDefaults.tcsPercent > 0.0) initDefaults.tcsPercent.toString() else "0")
    }
    var ewayNo by remember { mutableStateOf(existingVoucher?.ewayBillNo ?: "") }
    var vehicleNo by remember { mutableStateOf(existingVoucher?.vehicleNo ?: "") }
    var paymentMode by remember { mutableStateOf(existingVoucher?.paymentMode?.ifBlank { "NEFT / RTGS" } ?: "NEFT / RTGS") }
    var paymentRef by remember { mutableStateOf(existingVoucher?.paymentRef ?: "") }
    var remark by remember { mutableStateOf(existingVoucher?.remark ?: "") }
    var overrideReason by remember { mutableStateOf("") }
    var errorList by remember { mutableStateOf<List<String>>(emptyList()) }

    val openSalesOrders = remember(salesDocs) {
        salesDocs.filter { it.docType == "SALES_ORDER" && it.status != "CANCELLED" && it.status != "REGRETTED" }
            .sortedByDescending { it.docDate }
    }
    val fgSerialCandidates = remember(valveSerials, soOrPoNo, pickedSerials) {
        valveSerials.filter { s ->
            val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
            val alreadyPicked = s.serialNo in pickedSerials
            val matchesSo = soOrPoNo.isBlank() || s.soNo.equals(soOrPoNo.trim(), true) || sf7.salesOrderRef.equals(soOrPoNo.trim(), true)
            alreadyPicked || (matchesSo && sf7.warehouse == WarehouseBucket.FG && s.finalResult == "PASS")
        }
    }

    val matchedParty = remember(parties, partyName) {
        parties.firstOrNull { it.companyName.equals(partyName.trim(), true) }
    }
    val partyDefaults = remember(matchedParty) {
        ErpValidation.resolvePartyTaxDefaults(matchedParty)
    }
    val isLockedExisting = existingVoucher != null && AccountsGstValidation.isVoucherLocked(existingVoucher)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${if (isEdit) "Edit" else "Create"} ${voucherType.replace("_", " ")}") },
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
                if (!isEdit) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("SALES_INVOICE", "PURCHASE_BILL", "RECEIPT", "PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE").forEach { t ->
                            FilterChip(selected = voucherType == t, onClick = { voucherType = t }, label = { Text(t.replace("_", " ")) })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = voucherDate, onValueChange = { voucherDate = it }, label = { Text("Date (YYYY-MM-DD)*") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dueDate, onValueChange = { dueDate = it }, label = { Text("Due (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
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
                    OutlinedTextField(
                        value = refDocNo,
                        onValueChange = { refDocNo = it },
                        label = { Text(if (voucherType in listOf("CREDIT_NOTE", "DEBIT_NOTE")) "Ref Inv/Bill *" else "DC / Bill Ref") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = soOrPoNo,
                        onValueChange = { soOrPoNo = it },
                        label = { Text(if (voucherType == "PURCHASE_BILL") "PO No *" else "SO / PO No") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (voucherType == "SALES_INVOICE") {
                    Text("Invoice Series Prefix", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("GVPL/INV/", "EXP/", "GST/", "IBR/").forEach { p ->
                            FilterChip(
                                selected = invoicePrefix == p,
                                onClick = { invoicePrefix = p },
                                label = { Text(p) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = invoicePrefix,
                        onValueChange = { invoicePrefix = it.uppercase() },
                        label = { Text("Custom Invoice Prefix") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("voucher_inv_prefix")
                    )
                    if (openSalesOrders.isNotEmpty()) {
                        Text("Prefill from Sales Order", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            openSalesOrders.take(10).forEach { so ->
                                FilterChip(
                                    selected = soOrPoNo.equals(so.docNo, true),
                                    onClick = {
                                        soOrPoNo = so.docNo
                                        partyName = so.customerName
                                        parties.firstOrNull { it.companyName.equals(so.customerName, true) }?.let { found ->
                                            partyGstin = found.gstin
                                        }
                                        val firstLine = GvplSalesCatalog.parseSalesLines(so.itemsJson).firstOrNull()
                                        if (firstLine != null) {
                                            itemDesc = firstLine.itemName
                                            hsnCode = firstLine.hsnCode.ifBlank { hsnCode }
                                            qtyStr = firstLine.qty.toString()
                                            rateStr = firstLine.price.toString()
                                            gstPctStr = firstLine.gstPercent.toString()
                                        }
                                    },
                                    label = { Text("${so.docNo} (${so.customerName.take(12)})") }
                                )
                            }
                        }
                    }
                }
                if (voucherType in listOf("SALES_INVOICE", "PURCHASE_BILL", "CREDIT_NOTE", "DEBIT_NOTE")) {
                    OutlinedTextField(value = itemDesc, onValueChange = { itemDesc = it }, label = { Text("Item Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = hsnCode, onValueChange = { hsnCode = it }, label = { Text("HSN") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Rate *") }, singleLine = true, modifier = Modifier.weight(1f))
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
                if (voucherType == "SALES_INVOICE") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Pick Partial FG Serials (${pickedSerials.size} selected)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (fgSerialCandidates.isEmpty()) {
                                Text(
                                    "No FG PASS serials found for ${soOrPoNo.ifBlank { "this order" }}. You can still save by quantity.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LocalGvplTheme.current.textMeta
                                )
                            } else {
                                fgSerialCandidates.take(24).forEach { s ->
                                    val checked = s.serialNo in pickedSerials
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                val next = if (isChecked) pickedSerials + s.serialNo else pickedSerials - s.serialNo
                                                pickedSerials = next
                                                if (next.isNotEmpty()) qtyStr = next.size.toString()
                                            }
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text("${s.serialNo} | ${s.productName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text("Heat: ${s.bodyHeatNo.ifBlank { "-" }} | MTC: ${s.mtcNo.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = LocalGvplTheme.current.textMeta)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(value = remark, onValueChange = { remark = it }, label = { Text("Remarks") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (isAdmin && (isLockedExisting || voucherType == "PURCHASE_BILL")) {
                    OutlinedTextField(
                        value = overrideReason,
                        onValueChange = { overrideReason = it },
                        label = { Text(if (isLockedExisting) "Admin Override Reason *" else "Admin 3-Way Override (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rawNo = existingVoucher?.voucherNo?.ifBlank { AccountsGstValidation.nextVoucherDocNo(voucherType, fy, existingVouchers) }
                        ?: AccountsGstValidation.nextVoucherDocNo(voucherType, fy, existingVouchers)
                    val vNo = if (!isEdit && voucherType == "SALES_INVOICE" && invoicePrefix.isNotBlank()) {
                        val seqPart = rawNo.substringAfterLast('/')
                        "${invoicePrefix.trimEnd('/')}/$fy/$seqPart"
                    } else rawNo
                    val isDirectPay = voucherType in listOf("RECEIPT", "PAYMENT")
                    val effectivePicked = if (voucherType == "SALES_INVOICE") pickedSerials.toList().sorted() else emptyList()
                    val qty = if (isDirectPay) 1.0 else if (effectivePicked.isNotEmpty()) effectivePicked.size.toDouble() else (qtyStr.toDoubleOrNull() ?: 0.0)
                    val rate = rateStr.toDoubleOrNull() ?: 0.0
                    val gstPct = if (isDirectPay) 0.0 else (gstPctStr.toDoubleOrNull() ?: -1.0)
                    val tdsPct = if (isDirectPay) 0.0 else (tdsPctStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                    val tcsPct = if (isDirectPay) 0.0 else (tcsPctStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                    val compState = companyGstin.ifBlank { "24" }.take(2)
                    val isInter = !isDirectPay && partyGstin.trim().length >= 2 && partyGstin.trim().take(2) != compState
                    val gstType = if (isDirectPay) "EXEMPT" else if (isInter) "IGST" else "CGST_SGST"
                    val sub = AccountsGstValidation.round2(qty * rate)
                    val totals = AccountsGstValidation.computeVoucherTotals(
                        subTotal = sub,
                        gstType = gstType,
                        gstPercent = if (gstPct >= 0.0) gstPct else 0.0,
                        tcsPercent = tcsPct,
                        tdsAmount = AccountsGstValidation.round2(sub * tdsPct / 100.0),
                        applyRoundOff = true
                    )
                    val line = EnterpriseEngines.VoucherLineItem(itemDesc.trim(), hsnCode.trim(), "NOS", qty, rate, if (gstPct >= 0.0) gstPct else 0.0)
                    val paidAmt = if (isDirectPay) totals.netAmount else (existingVoucher?.paidAmount ?: 0.0)
                    val appr = EnterpriseUpgradeEngine.resolveTransactionApproval(
                        strictMakerCheckerEnabled = appSettings.strictMakerCheckerEnabled,
                        operatorMode = appSettings.activeOperatorMode,
                        actorName = actorName,
                        nowStamp = today
                    )
                    val mergedPackingJson = if (voucherType == "SALES_INVOICE") {
                        val baseMeta = existingInvGov ?: com.example.data.InvoiceGovernanceMeta()
                        EnterpriseUpgradeEngine.mergeInvoiceGovernanceMeta(
                            existingVoucher?.packingCratesJson.orEmpty(),
                            baseMeta.copy(
                                pickedSerials = effectivePicked,
                                invoicePrefix = invoicePrefix.trim().ifBlank { "GVPL/INV/" },
                                salesOrderRef = soOrPoNo.trim(),
                                approvalState = if (isEdit && existingInvGov?.approvalState == ApprovalStateValues.APPROVED) ApprovalStateValues.APPROVED else appr.approvalState,
                                approvedBy = appr.approvedBy,
                                approvedAt = appr.approvedAt
                            )
                        )
                    } else existingVoucher?.packingCratesJson.orEmpty()
                    val candidate = FinanceVoucherRecord(
                        id = existingVoucher?.id ?: "",
                        voucherType = voucherType,
                        voucherNo = vNo,
                        voucherDate = voucherDate.trim(),
                        dueDate = dueDate.trim(),
                        partyName = partyName.trim(),
                        partyGstin = partyGstin.trim().uppercase(),
                        partyType = matchedParty?.partyType ?: existingVoucher?.partyType ?: if (voucherType in listOf("PURCHASE_BILL", "PAYMENT", "DEBIT_NOTE")) "SUPPLIER" else "CUSTOMER",
                        gstType = gstType,
                        refDocNo = refDocNo.trim(),
                        soOrPoNo = soOrPoNo.trim(),
                        ewayBillNo = ewayNo.trim(),
                        vehicleNo = vehicleNo.trim(),
                        itemsJson = if (isDirectPay) "[]" else EnterpriseEngines.serializeVoucherLines(listOf(line)),
                        packingCratesJson = mergedPackingJson,
                        subTotal = totals.subTotal,
                        cgstAmount = totals.cgstAmount,
                        sgstAmount = totals.sgstAmount,
                        igstAmount = totals.igstAmount,
                        tcsAmount = totals.tcsAmount,
                        tdsAmount = totals.tdsAmount,
                        roundOffAmount = totals.roundOffAmount,
                        netAmount = totals.netAmount,
                        paidAmount = paidAmt,
                        balanceAmount = if (isDirectPay) 0.0 else AccountsGstValidation.round2((totals.netAmount - paidAmt).coerceAtLeast(0.0)),
                        paymentMode = paymentMode,
                        paymentRef = paymentRef,
                        irnNo = existingVoucher?.irnNo ?: "",
                        ackNo = existingVoucher?.ackNo ?: "",
                        ackDate = existingVoucher?.ackDate ?: "",
                        signedQrText = existingVoucher?.signedQrText ?: "",
                        status = if (isDirectPay) "PAID" else existingVoucher?.status ?: "UNPAID",
                        remark = remark.trim()
                    )
                    val check = AccountsGstValidation.validateVoucher(
                        voucher = candidate,
                        existingVouchers = existingVouchers,
                        purchaseDocs = purchaseDocs,
                        storeTxns = storeTxns,
                        isEdit = isEdit,
                        previousVoucher = existingVoucher,
                        gstPercent = if (isDirectPay) null else gstPct,
                        isAdmin = isAdmin,
                        overrideReason = overrideReason
                    )
                    if (!check.isValid) {
                        errorList = check.hardErrors
                    } else {
                        errorList = emptyList()
                        onSave(candidate, overrideReason.trim(), effectivePicked)
                    }
                },
                modifier = Modifier.testTag("save_voucher_confirm_btn")
            ) { Text(if (isEdit) "Update Voucher" else "Save Voucher") }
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
    val curBalance = remember(voucher) { AccountsGstValidation.round2((voucher.netAmount - voucher.paidAmount).coerceAtLeast(0.0)) }
    var amtStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", curBalance)) }
    var mode by remember { mutableStateOf("NEFT / RTGS") }
    var ref by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment — ${voucher.voucherNo}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Party: ${voucher.partyName} | Balance Due: ${voucher.currency.ifBlank { "INR" }} ${fmtCur(curBalance)}", style = MaterialTheme.typography.bodySmall)
                if (errorMsg != null) {
                    Surface(color = LocalGvplTheme.current.dangerBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(errorMsg!!, modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(
                    value = amtStr,
                    onValueChange = {
                        amtStr = it
                        errorMsg = null
                    },
                    label = { Text("Amount Received / Paid (${voucher.currency.ifBlank { "INR" }})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settle_amount_input")
                )
                OutlinedTextField(value = mode, onValueChange = { mode = it }, label = { Text("Payment Mode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("UTR / Cheque Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amtStr.toDoubleOrNull() ?: 0.0
                    val check = AccountsGstValidation.validateSettlement(voucher, amt, mode, ref)
                    if (!check.isValid) {
                        errorMsg = check.hardErrors.first()
                    } else {
                        errorMsg = null
                        onConfirm(amt, mode, ref)
                    }
                },
                modifier = Modifier.testTag("settle_confirm_btn")
            ) { Text("Post Settlement") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun fmtCur(v: Double): String = String.format(Locale.US, "%,.2f", v)
