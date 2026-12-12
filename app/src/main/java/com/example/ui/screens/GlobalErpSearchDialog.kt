package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ErpDestination
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private data class GlobalSearchHit(
    val id: String,
    val moduleLabel: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val status: String,
    val destination: ErpDestination
)

@Composable
fun GlobalErpSearchDialog(
    viewModel: ErpViewModel,
    onNavigate: (ErpDestination) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val prcs by viewModel.prcs.collectAsStateWithLifecycle()
    val purchaseDocs by viewModel.purchaseDocs.collectAsStateWithLifecycle()
    val storeTxns by viewModel.storeTxns.collectAsStateWithLifecycle()
    val challans by viewModel.outsourceChallans.collectAsStateWithLifecycle()
    val qcRecords by viewModel.qcRecords.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }

    val hits = remember(
        query, items, parties, prcs, purchaseDocs, storeTxns, challans, qcRecords, dispatches, downtime
    ) {
        val q = query.trim()
        if (q.length < 2) return@remember emptyList()
        val results = mutableListOf<GlobalSearchHit>()

        prcs.filter {
            it.prcNo.contains(q, true) || it.productName.contains(q, true) ||
                it.customerName.contains(q, true) || it.batchNo.contains(q, true) || it.heatNo.contains(q, true)
        }.take(8).forEach { p ->
            results += GlobalSearchHit(
                id = "prc_${p.id}",
                moduleLabel = "PRC Production",
                code = p.prcNo,
                title = p.productName,
                subtitle = "${p.customerName} | Stage: ${p.currentStage}",
                status = p.status,
                destination = ErpDestination.PRODUCTION
            )
        }

        items.filter {
            it.itemCode.contains(q, true) || it.itemName.contains(q, true) ||
                it.materialGrade.contains(q, true) || it.hsnCode.contains(q, true)
        }.take(8).forEach { i ->
            results += GlobalSearchHit(
                id = "item_${i.id}",
                moduleLabel = "Item / BOM",
                code = i.itemCode,
                title = i.itemName,
                subtitle = "Grade: ${i.materialGrade} | Stock: ${i.stockQty} ${i.uom}",
                status = if (i.stockQty < i.minStockQty) "SHORTAGE" else "IN_STOCK",
                destination = ErpDestination.ITEM_MASTER
            )
        }

        parties.filter {
            it.companyName.contains(q, true) || it.partyCode.contains(q, true) ||
                it.gstin.contains(q, true) || it.city.contains(q, true)
        }.take(6).forEach { p ->
            results += GlobalSearchHit(
                id = "party_${p.id}",
                moduleLabel = p.partyType,
                code = p.partyCode,
                title = p.companyName,
                subtitle = "${p.city} | GSTIN: ${p.gstin.ifBlank { "-" }}",
                status = if (p.active) "ACTIVE" else "INACTIVE",
                destination = ErpDestination.ACCOUNT_MASTER
            )
        }

        purchaseDocs.filter {
            it.docNo.contains(q, true) || it.partyName.contains(q, true) || it.itemName.contains(q, true)
        }.take(6).forEach { po ->
            results += GlobalSearchHit(
                id = "po_${po.id}",
                moduleLabel = "Purchase ${po.docType}",
                code = po.docNo,
                title = po.itemName,
                subtitle = "Vendor: ${po.partyName} | Qty: ${po.orderQty}",
                status = po.status,
                destination = ErpDestination.PURCHASE
            )
        }

        storeTxns.filter {
            it.docNo.contains(q, true) || it.itemName.contains(q, true) || it.heatBatchNo.contains(q, true)
        }.take(6).forEach { st ->
            results += GlobalSearchHit(
                id = "st_${st.id}",
                moduleLabel = "Store ${st.txnType}",
                code = st.docNo,
                title = st.itemName,
                subtitle = "Heat/Batch: ${st.heatBatchNo.ifBlank { "-" }} | ${st.location}",
                status = st.status,
                destination = ErpDestination.STORE
            )
        }

        challans.filter {
            it.challanNo.contains(q, true) || it.vendorName.contains(q, true) || it.prcNo.contains(q, true)
        }.take(5).forEach { vc ->
            results += GlobalSearchHit(
                id = "vc_${vc.id}",
                moduleLabel = "Outsource VC",
                code = vc.challanNo,
                title = "${vc.vendorName} (${vc.processName})",
                subtitle = "PRC: ${vc.prcNo} | Pending: ${vc.pendingQty}",
                status = vc.status,
                destination = ErpDestination.OUTSOURCE
            )
        }

        qcRecords.filter {
            it.reportNo.contains(q, true) || it.prcNo.contains(q, true) ||
                it.heatNo.contains(q, true) || it.productName.contains(q, true)
        }.take(5).forEach { qc ->
            results += GlobalSearchHit(
                id = "qc_${qc.id}",
                moduleLabel = "QC / NDT",
                code = qc.reportNo,
                title = "${qc.testMethod} — ${qc.productName}",
                subtitle = "PRC: ${qc.prcNo} | Shell: ${qc.shellPressureBar} bar",
                status = qc.result,
                destination = ErpDestination.QUALITY_NDT
            )
        }

        dispatches.filter {
            it.dispatchNo.contains(q, true) || it.customerName.contains(q, true) || it.invoiceNo.contains(q, true)
        }.take(5).forEach { d ->
            results += GlobalSearchHit(
                id = "dsp_${d.id}",
                moduleLabel = "Dispatch",
                code = d.dispatchNo,
                title = d.customerName,
                subtitle = "Inv: ${d.invoiceNo.ifBlank { "-" }} | Boxes: ${d.boxCount}",
                status = d.status,
                destination = ErpDestination.PACKING_DISPATCH
            )
        }

        downtime.filter {
            it.logNo.contains(q, true) || it.machineName.contains(q, true) || it.rootCause.contains(q, true)
        }.take(4).forEach { dt ->
            results += GlobalSearchHit(
                id = "dt_${dt.id}",
                moduleLabel = "Downtime",
                code = dt.logNo,
                title = dt.machineName,
                subtitle = "${dt.category} | ${dt.downtimeMinutes} min",
                status = dt.status,
                destination = ErpDestination.OPERATIONS_LOG
            )
        }

        results
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
                shape = RoundedCornerShape(10.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(t.headerSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Universal ERP Search",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = t.textPrimary
                            )
                            Text(
                                text = "Search PRCs, Heat Nos, Items, Vendors, QC Reports & Dispatches",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textSecondary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("global_search_close_btn")
                        ) {
                            Icon(GvplIcons.CloseX, contentDescription = "Close search", tint = t.textPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider(color = t.border)
                    Box(modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("global_search_input"),
                            placeholder = {
                                Text("Type PRC no, heat no, alloy grade, customer...", color = t.textMeta)
                            },
                            leadingIcon = {
                                Icon(GvplIcons.Search, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(18.dp))
                            },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(GvplIcons.CloseX, contentDescription = "Clear", tint = t.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(6.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = t.accentPrimary,
                                unfocusedBorderColor = t.border,
                                focusedTextColor = t.textPrimary,
                                unfocusedTextColor = t.textPrimary
                            )
                        )
                    }
                    HorizontalDivider(color = t.border)
                    if (query.trim().length < 2) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Start typing at least 2 characters",
                                style = MaterialTheme.typography.titleSmall,
                                color = t.textPrimary
                            )
                            Text(
                                text = "Instantly scans ${prcs.size} PRCs, ${items.size} items, ${parties.size} parties, ${qcRecords.size} QC reports & ${dispatches.size} dispatches.",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                    } else if (hits.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No matching ERP records found", style = MaterialTheme.typography.titleSmall, color = t.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text("Try another PRC number, heat batch, item code, or vendor name.", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                        ) {
                            items(hits, key = { it.id }) { hit ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onDismiss()
                                            onNavigate(hit.destination)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            StatusBadge(label = hit.moduleLabel, tone = BadgeTone.INFO)
                                            Text(
                                                text = hit.code,
                                                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                                color = t.accentPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        StatusBadge(label = hit.status)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = hit.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hit.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = t.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider(color = t.border.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }
        }
    }
}
