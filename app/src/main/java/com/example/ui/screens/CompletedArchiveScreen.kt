package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.ErpDestination
import com.example.data.OrderTracking360Engine
import com.example.data.SalesOrder360Dossier
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.SalesOrder360DossierContent
import com.example.ui.components.StatusBadge
import com.example.ui.components.WeightedOrderProgressBar
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private fun escapeHtml(raw: String): String =
    raw.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

private fun printSalesOrder360Dossier(context: Context, dossier: SalesOrder360Dossier, companyName: String) {
    val o = dossier.order
    val p = dossier.profitability
    val lineRows = dossier.lines.joinToString("") { ln ->
        """<tr>
            <td>${escapeHtml(ln.soLineKey)}</td>
            <td>${escapeHtml(ln.line.itemName)}</td>
            <td style="text-align:right">${ErpFormatters.qty(ln.orderQty)} ${escapeHtml(ln.line.uom.ifBlank { "PCS" })}</td>
            <td>${escapeHtml(ln.serials.joinToString(", ").ifBlank { "-" })}</td>
            <td style="text-align:right">${ln.breakdown.weightedPct}%</td>
        </tr>"""
    }
    val html = """<!DOCTYPE html>
<html><head><meta charset="utf-8"/>
<title>360 Dossier - ${escapeHtml(o.docNo)}</title>
<style>
  body { font-family: Arial, sans-serif; color: #0f172a; margin: 20px; font-size: 12px; }
  h1 { font-size: 17px; margin: 0 0 4px 0; }
  .meta { color: #475569; margin-bottom: 12px; }
  table { width: 100%; border-collapse: collapse; margin: 10px 0 14px 0; }
  th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; }
  th { background: #f1f5f9; font-size: 11px; }
  table { break-inside: avoid; page-break-inside: avoid; }
  @page { size: A4; margin: 12mm; }
</style></head><body>
  <h1>${escapeHtml(companyName.ifBlank { "GHANSHYAM VALVES PVT. LTD." })} — 360 Completed Order Dossier</h1>
  <div class="meta">SO #: <b>${escapeHtml(o.docNo)}</b> &bull; Customer: <b>${escapeHtml(o.customerName)}</b> &bull; Date: ${escapeHtml(o.docDate)} &bull; Progress: <b>${dossier.breakdown.weightedPct}%</b></div>
  <table>
    <thead><tr><th>SO Value</th><th>Invoiced</th><th>Est. Cost</th><th>Gross Margin</th></tr></thead>
    <tbody><tr>
      <td>${escapeHtml(ErpFormatters.inr(p.soValue))}</td>
      <td>${escapeHtml(ErpFormatters.inr(p.invoicedValue))}</td>
      <td>${escapeHtml(ErpFormatters.inr(p.totalEstimatedCost))}</td>
      <td>${escapeHtml(ErpFormatters.inr(p.grossMargin))} (${p.marginPct}%)</td>
    </tr></tbody>
  </table>
  <table>
    <thead><tr><th>Line</th><th>Item</th><th>Qty</th><th>Serials</th><th>Progress</th></tr></thead>
    <tbody>${if (lineRows.isBlank()) "<tr><td colspan='5'>No lines</td></tr>" else lineRows}</tbody>
  </table>
  <table>
    <thead><tr><th>Stage</th><th>Count</th><th>References</th></tr></thead>
    <tbody>
      <tr><td>RM Issues</td><td>${dossier.linkedRmIssues.size}</td><td>${escapeHtml(dossier.linkedRmIssues.joinToString(", ") { it.docNo }.ifBlank { "-" })}</td></tr>
      <tr><td>PRCs</td><td>${dossier.linkedPrcs.size}</td><td>${escapeHtml(dossier.linkedPrcs.joinToString(", ") { it.prcNo }.ifBlank { "-" })}</td></tr>
      <tr><td>Outsource / V2V</td><td>${dossier.linkedChallans.size}</td><td>${escapeHtml(dossier.linkedChallans.joinToString(", ") { "${it.challanNo} (${it.vendorName})" }.ifBlank { "-" })}</td></tr>
      <tr><td>QC / Hydro</td><td>${dossier.linkedQcs.size}</td><td>${escapeHtml(dossier.linkedQcs.joinToString(", ") { "${it.reportNo} (${it.result})" }.ifBlank { "-" })}</td></tr>
      <tr><td>Dispatches</td><td>${dossier.linkedDispatches.size}</td><td>${escapeHtml(dossier.linkedDispatches.joinToString(", ") { it.dispatchNo }.ifBlank { "-" })}</td></tr>
      <tr><td>Invoices</td><td>${dossier.linkedInvoices.size}</td><td>${escapeHtml(dossier.linkedInvoices.joinToString(", ") { it.voucherNo }.ifBlank { "-" })}</td></tr>
      <tr><td>Heat Nos</td><td>${dossier.heatNumbers.size}</td><td>${escapeHtml(dossier.heatNumbers.joinToString(", ").ifBlank { "-" })}</td></tr>
    </tbody>
  </table>
</body></html>"""
    PrintAndExportService.printHtmlDocument(context, "Dossier_${o.docNo}", html)
}

@Composable
fun CompletedArchiveScreen(viewModel: ErpViewModel) {
    BackHandler { viewModel.navigateTo(ErpDestination.DASHBOARD) }
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val allPrcs by viewModel.allPrcs.collectAsStateWithLifecycle()
    val allOutsourceChallans by viewModel.allOutsourceChallans.collectAsStateWithLifecycle()
    val allQcRecords by viewModel.allQcRecords.collectAsStateWithLifecycle()
    val allValveSerials by viewModel.allValveSerials.collectAsStateWithLifecycle()
    val allDispatches by viewModel.allDispatches.collectAsStateWithLifecycle()
    val allFinanceVouchers by viewModel.allFinanceVouchers.collectAsStateWithLifecycle()
    val todayIso = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }

    var onlyCompleted by remember { mutableStateOf(true) }
    var soQuery by remember { mutableStateOf("") }
    var customerQuery by remember { mutableStateOf("") }
    var serialQuery by remember { mutableStateOf("") }
    var heatQuery by remember { mutableStateOf("") }
    var itemQuery by remember { mutableStateOf("") }
    var vendorQuery by remember { mutableStateOf("") }
    var dateFrom by remember { mutableStateOf("") }
    var dateTo by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(true) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var visibleCount by remember { mutableStateOf(25) }

    val allDossiers = remember(
        allSalesDocs, allStoreTxns, allPrcs, allOutsourceChallans,
        allQcRecords, allValveSerials, allDispatches, allFinanceVouchers, todayIso
    ) {
        allSalesDocs
            .filter { it.docType == "SALES_ORDER" }
            .map { order ->
                OrderTracking360Engine.buildSalesOrder360Dossier(
                    order = order,
                    storeTxns = allStoreTxns,
                    prcs = allPrcs,
                    outsourceChallans = allOutsourceChallans,
                    qcRecords = allQcRecords,
                    valveSerials = allValveSerials,
                    dispatches = allDispatches,
                    financeVouchers = allFinanceVouchers,
                    todayIso = todayIso
                )
            }
            .sortedByDescending { it.order.docDate }
    }

    val filtered = remember(
        allDossiers, onlyCompleted, soQuery, customerQuery, serialQuery,
        heatQuery, itemQuery, vendorQuery, dateFrom, dateTo
    ) {
        val qSo = soQuery.trim()
        val qCust = customerQuery.trim()
        val qSerial = serialQuery.trim()
        val qHeat = heatQuery.trim()
        val qItem = itemQuery.trim()
        val qVendor = vendorQuery.trim()
        allDossiers.filter { d ->
            if (onlyCompleted && !d.isFullyCompleted) return@filter false
            if (qSo.isNotEmpty() && !d.order.docNo.contains(qSo, ignoreCase = true)) return@filter false
            if (qCust.isNotEmpty() && !d.order.customerName.contains(qCust, ignoreCase = true)) return@filter false
            if (qSerial.isNotEmpty()) {
                val hit = d.linkedSerials.any { it.serialNo.contains(qSerial, ignoreCase = true) } ||
                    d.lines.any { ln -> ln.serials.any { it.contains(qSerial, ignoreCase = true) } }
                if (!hit) return@filter false
            }
            if (qHeat.isNotEmpty() && d.heatNumbers.none { it.contains(qHeat, ignoreCase = true) }) return@filter false
            if (qItem.isNotEmpty() && d.lines.none { it.line.itemName.contains(qItem, ignoreCase = true) }) return@filter false
            if (qVendor.isNotEmpty() && d.vendorNames.none { it.contains(qVendor, ignoreCase = true) }) return@filter false
            val dt = d.order.docDate.take(10)
            if (dateFrom.isNotBlank() && dt.isNotBlank() && dt < dateFrom.trim()) return@filter false
            if (dateTo.isNotBlank() && dt.isNotBlank() && dt > dateTo.trim()) return@filter false
            true
        }
    }

    val totalDelivered = remember(filtered) { filtered.sumOf { it.totalDispatchedQty } }
    val totalValue = remember(filtered) { filtered.sumOf { if (it.profitability.invoicedValue > 0.0) it.profitability.invoicedValue else it.profitability.soValue } }
    val totalSoValue = remember(filtered) { filtered.sumOf { it.profitability.soValue } }
    val totalMargin = remember(filtered) { filtered.sumOf { it.profitability.grossMargin } }
    val avgMarginPct = if (totalSoValue > 0.0) kotlin.math.round((totalMargin / totalSoValue) * 1000.0) / 10.0 else 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("completed_archive_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GvplCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "360 Completed Orders Archive",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = t.textPrimary
                            )
                            Text(
                                "Full traceability: SO -> RM -> PRC -> V2V -> QC/Hydro -> Dispatch -> Invoice",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        StatusBadge("${filtered.size} ORDERS", BadgeTone.INFO)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetricPill("Orders", "${filtered.size}", modifier = Modifier.weight(1f))
                        MetricPill("Delivered", ErpFormatters.qty(totalDelivered), modifier = Modifier.weight(1f))
                        MetricPill("Avg Margin", "$avgMarginPct%", modifier = Modifier.weight(1f))
                    }
                    Text(
                        "Total Value: ${ErpFormatters.inr(totalValue)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = t.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = onlyCompleted,
                                onCheckedChange = { onlyCompleted = it },
                                modifier = Modifier.testTag("archive_completed_only_checkbox")
                            )
                            Text("Completed Only", style = MaterialTheme.typography.labelMedium, color = t.textPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { showFilters = !showFilters },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("archive_toggle_filters_btn")
                            ) {
                                Text(if (showFilters) "Hide Filters" else "Show Filters")
                            }
                            OutlinedButton(
                                onClick = {
                                    soQuery = ""; customerQuery = ""; serialQuery = ""
                                    heatQuery = ""; itemQuery = ""; vendorQuery = ""
                                    dateFrom = ""; dateTo = ""
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("archive_reset_filters_btn")
                            ) {
                                Text("Reset")
                            }
                        }
                    }
                }
            }
        }

        if (showFilters) {
            item {
                GvplCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Traceability Filters", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpTextField(soQuery, { soQuery = it }, "SO #", modifier = Modifier.weight(1f).testTag("archive_filter_so"))
                            ErpTextField(customerQuery, { customerQuery = it }, "Customer", modifier = Modifier.weight(1f).testTag("archive_filter_customer"))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpTextField(serialQuery, { serialQuery = it }, "Valve Sr. No.", modifier = Modifier.weight(1f).testTag("archive_filter_serial"))
                            ErpTextField(heatQuery, { heatQuery = it }, "Heat No.", modifier = Modifier.weight(1f).testTag("archive_filter_heat"))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpTextField(itemQuery, { itemQuery = it }, "Item Name", modifier = Modifier.weight(1f).testTag("archive_filter_item"))
                            ErpTextField(vendorQuery, { vendorQuery = it }, "Vendor", modifier = Modifier.weight(1f).testTag("archive_filter_vendor"))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ErpTextField(dateFrom, { dateFrom = it }, "From (YYYY-MM-DD)", modifier = Modifier.weight(1f))
                            ErpTextField(dateTo, { dateTo = it }, "To (YYYY-MM-DD)", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No archived orders found",
                    subtitle = if (onlyCompleted) "Uncheck Completed Only to inspect open and in-progress 360 order dossiers."
                    else "Adjust your search filters to view orders."
                )
            }
        } else {
            val paged = filtered.take(visibleCount)
            items(paged, key = { it.order.id }) { dossier ->
                val isOpen = expandedId == dossier.order.id
                val o = dossier.order
                val p = dossier.profitability
                GvplCard(modifier = Modifier.testTag("archive_order_card_${o.docNo}")) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(o.docNo, style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold), color = t.accentPrimary)
                            StatusBadge(
                                if (dossier.isFullyCompleted) "COMPLETED" else o.status,
                                if (dossier.isFullyCompleted) BadgeTone.SUCCESS else BadgeTone.WARNING
                            )
                        }
                        Text(o.customerName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                        KeyValueLine("Date / Qty", "${o.docDate} • Order ${ErpFormatters.qty(dossier.totalOrderQty)} / Disp ${ErpFormatters.qty(dossier.totalDispatchedQty)}")
                        KeyValueLine("SO Value / Margin", "${ErpFormatters.inr(p.soValue)} • ${p.marginPct}% (${ErpFormatters.inr(p.grossMargin)})")
                        WeightedOrderProgressBar(
                            pct = dossier.breakdown.weightedPct,
                            bottleneckLabel = dossier.bottleneckLabel,
                            bottleneckTone = dossier.bottleneckTone
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { printSalesOrder360Dossier(context, dossier, "GHANSHYAM VALVES PVT. LTD.") },
                                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("archive_print_${o.docNo}")
                            ) {
                                Icon(GvplIcons.PrintDoc, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Print A4")
                            }
                            OutlinedButton(
                                onClick = { expandedId = if (isOpen) null else o.id },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("archive_expand_${o.docNo}")
                            ) {
                                Text(if (isOpen) "Hide 360" else "Expand 360")
                            }
                        }
                        if (isOpen) {
                            Spacer(Modifier.height(4.dp))
                            HorizontalDivider(color = t.border)
                            Spacer(Modifier.height(6.dp))
                            SalesOrder360DossierContent(dossier)
                        }
                    }
                }
            }
            if (filtered.size > visibleCount) {
                item(key = "archive_load_more") {
                    OutlinedButton(
                        onClick = { visibleCount += 25 },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("archive_load_more_btn")
                    ) {
                        Text("Load More (${visibleCount} / ${filtered.size})")
                    }
                }
            }
        }
    }
}
