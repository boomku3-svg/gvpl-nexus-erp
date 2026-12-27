package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.input.KeyboardType
import com.example.data.CompanyInfo
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.FinanceVoucherRecord
import com.example.data.ItemRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.StoreTxnRecord
import com.example.data.ValveSerialRecord
import com.example.data.WarehouseBucket
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.WarmAmber
import java.util.Locale

@Composable
fun EnterpriseWarehouseLedgerSection(
    items: List<ItemRecord>,
    storeTxns: List<StoreTxnRecord>,
    prcs: List<PrcRecord>,
    outsourceChallans: List<OutsourceChallanRecord>,
    valveSerials: List<ValveSerialRecord>,
    financeVouchers: List<FinanceVoucherRecord>,
    company: CompanyInfo,
    searchQuery: String,
    canWriteStore: Boolean = false,
    defaultActorName: String = "GVPL Store",
    onInterUnitTransfer: (
        itemName: String,
        heatBatchNo: String,
        salesOrderRef: String,
        sourceBucket: WarehouseBucket,
        destBucket: WarehouseBucket,
        qty: Double,
        destUnitLabel: String,
        ackBy: String,
        remark: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> }
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    var activeBucket by remember { mutableStateOf<WarehouseBucket?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }

    val summary = remember(items, storeTxns, prcs, outsourceChallans, valveSerials, financeVouchers) {
        EnterpriseUpgradeEngine.computeSevenWarehouseLedger(
            items = items,
            storeTxns = storeTxns,
            prcOrders = prcs,
            outsourceChallans = outsourceChallans,
            valveSerials = valveSerials,
            financeVouchers = financeVouchers
        )
    }

    val filteredRows = remember(summary, activeBucket, searchQuery) {
        summary.rows.filter { row ->
            val matchBucket = activeBucket == null || row.warehouse == activeBucket
            val matchQuery = searchQuery.isBlank() ||
                row.itemName.contains(searchQuery, true) ||
                row.heatBatchNo.contains(searchQuery, true) ||
                row.salesOrderRef.contains(searchQuery, true) ||
                row.serialSummary.contains(searchQuery, true)
            matchBucket && matchQuery
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val allSelected = activeBucket == null
            Surface(
                onClick = { activeBucket = null },
                shape = RoundedCornerShape(10.dp),
                color = if (allSelected) t.accentContainer else t.cardSurface,
                border = BorderStroke(1.dp, if (allSelected) GvplRoyalBlue else t.border),
                modifier = Modifier.heightIn(min = 56.dp).testTag("wh_bucket_ALL")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text("ALL 7 BUCKETS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = GvplRoyalBlue)
                    Text("${summary.rows.size} lots", style = MonoCodeStyle, color = t.textPrimary)
                }
            }
            WarehouseBucket.SEVEN_BUCKETS.forEach { b ->
                val qtyTotal = summary.byWarehouse[b] ?: 0.0
                val selected = activeBucket == b
                val accent = when (b) {
                    WarehouseBucket.RAW -> ForestGreen
                    WarehouseBucket.QUARANTINE -> WarmAmber
                    WarehouseBucket.REJECTION -> MutedCrimson
                    else -> GvplRoyalBlue
                }
                Surface(
                    onClick = { activeBucket = if (selected) null else b },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) t.accentContainer else t.cardSurface,
                    border = BorderStroke(1.dp, if (selected) accent else t.border),
                    modifier = Modifier.heightIn(min = 56.dp).testTag("wh_bucket_${b.id}")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(b.shortLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
                        Text(ErpFormatters.qty(qtyTotal), style = MonoCodeStyle, color = t.textPrimary)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val title = activeBucket?.label ?: "All 7 Enterprise Warehouses"
                    val htmlRows = filteredRows.joinToString("") { r ->
                        "<tr><td>${r.itemName}</td><td>${r.warehouse.shortLabel}</td><td>${r.heatBatchNo}</td><td>${r.salesOrderRef.ifBlank { "-" }}</td><td style='text-align:right'>${ErpFormatters.qty(r.qty)} ${r.uom}</td><td style='text-align:right'>INR ${String.format(Locale.US, "%.2f", r.totalValue)}</td></tr>"
                    }.ifBlank { "<tr><td colspan='6' style='text-align:center'>No matching warehouse stock rows.</td></tr>" }
                    val html = """
                        <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
                        body{font-family:Arial,sans-serif;font-size:11px;color:#111}
                        h2{margin:0 0 6px} table{width:100%;border-collapse:collapse;margin-top:8px}
                        th,td{border:1px solid #475569;padding:5px;text-align:left} th{background:#f1f5f9}
                        </style></head><body>
                        <h2>${company.companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." }} — $title</h2>
                        <table><thead><tr><th>Item</th><th>Warehouse</th><th>Heat/Lot</th><th>SO Ref</th><th>Qty</th><th>Stock Value</th></tr></thead>
                        <tbody>$htmlRows</tbody></table></body></html>
                    """.trimIndent()
                    PrintAndExportService.printHtmlDocument(context, "GVPL_7WH_${activeBucket?.id ?: "ALL"}", html)
                },
                colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wh_print_statement_btn")
            ) {
                Icon(GvplIcons.PrintDoc, contentDescription = "Print Warehouse Statement", modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Print (${filteredRows.size})")
            }
            if (canWriteStore) {
                Button(
                    onClick = { showTransferDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wh_inter_unit_transfer_btn")
                ) {
                    Icon(GvplIcons.PackingDispatch, contentDescription = "Inter-Unit Transfer", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Inter-Unit Transfer")
                }
            }
        }

        if (filteredRows.isEmpty()) {
            EmptyStateCard(
                "No Stock in Selected Warehouse Bucket",
                "Post GRNs, QC Releases, MIV Issues, Subcontract SCOs, or SF7 Serials to see live 7-warehouse balances."
            )
        } else {
            filteredRows.forEach { row ->
                GvplCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                            Text(row.itemType.replace('_', ' '), style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                        }
                        StatusBadge(
                            row.warehouse.shortLabel,
                            when (row.warehouse) {
                                WarehouseBucket.RAW, WarehouseBucket.FG -> BadgeTone.SUCCESS
                                WarehouseBucket.QUARANTINE -> BadgeTone.WARNING
                                WarehouseBucket.REJECTION -> BadgeTone.DANGER
                                else -> BadgeTone.INFO
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("Qty / UOM", "${ErpFormatters.qty(row.qty)} ${row.uom} (Val: INR ${String.format(Locale.US, "%.2f", row.totalValue)})", isMono = true)
                    KeyValueLine("Heat / Lot", row.heatBatchNo, isMono = true)
                    if (row.salesOrderRef.isNotBlank()) {
                        KeyValueLine("SO Ref", row.salesOrderRef, isMono = true)
                    }
                    if (row.serialSummary.isNotBlank()) {
                        KeyValueLine("Serials", row.serialSummary, isMono = true)
                    }
                    if (row.transferNote.isNotBlank()) {
                        KeyValueLine("Transfer / Unit", row.transferNote, isMono = true)
                    }
                }
            }
        }
    }

    if (showTransferDialog) {
        BackHandler { showTransferDialog = false }
        var selectedItem by remember { mutableStateOf(filteredRows.firstOrNull()?.itemName ?: items.firstOrNull()?.itemName.orEmpty()) }
        var heatBatchNo by remember { mutableStateOf(filteredRows.firstOrNull()?.heatBatchNo ?: "GENERAL") }
        var salesOrderRef by remember { mutableStateOf(filteredRows.firstOrNull()?.salesOrderRef.orEmpty()) }
        var sourceBucket by remember { mutableStateOf(activeBucket ?: WarehouseBucket.RAW) }
        var destBucket by remember { mutableStateOf(WarehouseBucket.WIP) }
        var destUnitLabel by remember { mutableStateOf("Unit-2 (Veraval)") }
        var qtyText by remember { mutableStateOf("") }
        var ackBy by remember { mutableStateOf(defaultActorName) }
        var remark by remember { mutableStateOf("") }

        val itemOptions = remember(summary.rows, items) {
            val rowOpts = summary.rows.map {
                SearchableOption(
                    value = "${it.itemName}||${it.heatBatchNo}||${it.warehouse.id}||${it.salesOrderRef}",
                    label = it.itemName,
                    sublabel = "${it.warehouse.shortLabel} | Lot: ${it.heatBatchNo} | Bal: ${ErpFormatters.qty(it.qty)} ${it.uom}",
                    badge = it.warehouse.shortLabel
                )
            }
            val itemFallback = items.map {
                SearchableOption(
                    value = "${it.itemName}||GENERAL||RAW||",
                    label = it.itemName,
                    sublabel = "Master Stock: ${ErpFormatters.qty(it.stockQty)} ${it.uom}",
                    badge = it.itemType.take(4)
                )
            }
            (rowOpts + itemFallback).distinctBy { it.label + "|" + it.badge }
        }
        val parsedQty = qtyText.toDoubleOrNull() ?: 0.0

        ErpFormDialog(
            title = "Inter-Unit / Warehouse Stock Transfer",
            confirmLabel = "Post Transfer",
            confirmEnabled = selectedItem.isNotBlank() && parsedQty > 0.0,
            onDismiss = { showTransferDialog = false },
            onConfirm = {
                onInterUnitTransfer(
                    selectedItem.trim(),
                    heatBatchNo.trim(),
                    salesOrderRef.trim(),
                    sourceBucket,
                    destBucket,
                    parsedQty,
                    destUnitLabel.trim(),
                    ackBy.trim(),
                    remark.trim()
                )
                showTransferDialog = false
            }
        ) {
            ErpSearchableDropdownField(
                label = "Item & Lot *",
                selectedValue = selectedItem,
                options = itemOptions,
                onSelect = { chosen ->
                    val parts = chosen.split("||")
                    if (parts.size >= 4) {
                        selectedItem = parts[0]
                        heatBatchNo = parts[1].ifBlank { "GENERAL" }
                        sourceBucket = WarehouseBucket.fromId(parts[2])
                        salesOrderRef = parts[3]
                    } else {
                        selectedItem = chosen
                    }
                },
                allowCustom = true,
                testTag = "iut_item_picker"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Source Bucket",
                    selectedValue = sourceBucket.id,
                    options = WarehouseBucket.SEVEN_BUCKETS.map { it.id },
                    onSelect = { sourceBucket = WarehouseBucket.fromId(it) },
                    modifier = Modifier.weight(1f).testTag("iut_src_bucket")
                )
                ErpDropdownField(
                    label = "Dest Bucket",
                    selectedValue = destBucket.id,
                    options = WarehouseBucket.SEVEN_BUCKETS.map { it.id },
                    onSelect = { destBucket = WarehouseBucket.fromId(it) },
                    modifier = Modifier.weight(1f).testTag("iut_dest_bucket")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = "Transfer Qty *",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("iut_qty_input")
                )
                ErpTextField(
                    value = heatBatchNo,
                    onValueChange = { heatBatchNo = it },
                    label = "Heat / Lot No.",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = destUnitLabel,
                    onValueChange = { destUnitLabel = it },
                    label = "Destination Plant / Unit",
                    placeholder = "e.g. Unit-2 (Veraval)",
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = ackBy,
                    onValueChange = { ackBy = it },
                    label = "Acknowledged By",
                    modifier = Modifier.weight(1f)
                )
            }
            ErpTextField(
                value = salesOrderRef,
                onValueChange = { salesOrderRef = it },
                label = "Sales Order Ref (Optional)",
                modifier = Modifier.fillMaxWidth()
            )
            ErpTextField(
                value = remark,
                onValueChange = { remark = it },
                label = "Challan / Transfer Remark",
                singleLine = false,
                minLines = 2
            )
        }
    }
}
