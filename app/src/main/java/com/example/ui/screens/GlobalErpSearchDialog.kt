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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ErpDestination
import com.example.data.LocaleAndStepHelpers
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusBadge
import com.example.ui.components.rememberDebouncedValue
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.viewmodel.ErpViewModel

private enum class TraceCategory(val label: String) {
    ALL("All"),
    SERIAL("Valve Serials"),
    HEAT("Heat Nos"),
    DC("Vendor DCs"),
    MTC("MTC / IBR")
}

private data class GlobalSearchHit(
    val id: String,
    val moduleLabel: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val status: String,
    val destination: ErpDestination,
    val subSection: String? = null,
    val category: TraceCategory = TraceCategory.ALL,
    val score: Int = 20
)

@Composable
fun GlobalErpSearchDialog(
    viewModel: ErpViewModel,
    onNavigate: (ErpDestination, String?) -> Unit,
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
    val salesDocs by viewModel.salesDocs.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val downtime by viewModel.machineDowntime.collectAsStateWithLifecycle()
    val valveSerials by viewModel.valveSerials.collectAsStateWithLifecycle()
    val ibrMtcs by viewModel.ibrMtcs.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(TraceCategory.ALL) }
    val debouncedQuery by rememberDebouncedValue(query, 250L)

    val hits = remember(
        debouncedQuery, activeFilter, items, parties, prcs, purchaseDocs, storeTxns, challans,
        qcRecords, salesDocs, dispatches, downtime, valveSerials, ibrMtcs, session
    ) {
        val q = debouncedQuery.trim()
        if (q.length < 2 && activeFilter == TraceCategory.ALL) return@remember emptyList()
        val results = mutableListOf<GlobalSearchHit>()

        if (activeFilter == TraceCategory.ALL || activeFilter == TraceCategory.SERIAL) {
            valveSerials.mapNotNull { s ->
                val sc = if (q.length < 2) 10 else LocaleAndStepHelpers.scoreTraceabilityMatch(
                    q,
                    listOf(s.serialNo, s.mtcNo, s.bodyHeatNo, s.bonnetHeatNo, s.trimHeatNo, s.soNo, s.prcNo, s.customerName)
                )
                if (sc > 0) s to sc else null
            }.sortedByDescending { it.second }.take(8).forEach { (s, sc) ->
                results += GlobalSearchHit(
                    id = "serial_${s.id}",
                    moduleLabel = "Valve Serial",
                    code = s.serialNo,
                    title = "${s.productName.ifBlank { s.valveType }} (${s.sizeRating.ifBlank { "-" }})",
                    subtitle = "Heat: ${s.bodyHeatNo.ifBlank { "-" }} | SO: ${s.soNo.ifBlank { "-" }} | MTC: ${s.mtcNo.ifBlank { "-" }}",
                    status = s.finalResult.ifBlank { s.hydroResult },
                    destination = ErpDestination.QUALITY_NDT,
                    category = TraceCategory.SERIAL,
                    score = sc + 15
                )
            }
        }

        if (activeFilter == TraceCategory.ALL || activeFilter == TraceCategory.HEAT) {
            val heatCounts = linkedMapOf<String, MutableList<String>>()
            fun addHeat(raw: String, source: String) {
                val h = raw.trim()
                if (h.isNotEmpty()) {
                    heatCounts.getOrPut(h.uppercase()) { mutableListOf() }.add(source)
                }
            }
            valveSerials.forEach { s ->
                addHeat(s.bodyHeatNo, "Serial")
                addHeat(s.bonnetHeatNo, "Serial")
            }
            prcs.forEach { addHeat(it.heatNo, "PRC") }
            qcRecords.forEach { addHeat(it.heatNo, "QC") }
            storeTxns.forEach { addHeat(it.heatBatchNo, "Store") }
            ibrMtcs.forEach { addHeat(it.heatNo, "MTC") }

            heatCounts.entries.mapNotNull { (heat, tags) ->
                val sc = if (q.length < 2) 10 else LocaleAndStepHelpers.scoreTraceabilityMatch(q, listOf(heat))
                if (sc > 0) Triple(heat, tags, sc) else null
            }.sortedByDescending { it.third }.take(8).forEach { (heat, tags, sc) ->
                val summary = tags.groupingBy { it }.eachCount().entries.joinToString(" | ") { "${it.value} ${it.key}" }
                results += GlobalSearchHit(
                    id = "heat_$heat",
                    moduleLabel = "Heat No",
                    code = heat,
                    title = "Heat / Cast Trace: $heat",
                    subtitle = summary,
                    status = if (tags.contains("MTC")) "MTC LINKED" else "TRACE",
                    destination = ErpDestination.QUALITY_NDT,
                    category = TraceCategory.HEAT,
                    score = sc + 12
                )
            }
        }

        if (activeFilter == TraceCategory.ALL || activeFilter == TraceCategory.DC) {
            challans.mapNotNull { vc ->
                val sc = if (q.length < 2) 10 else LocaleAndStepHelpers.scoreTraceabilityMatch(
                    q,
                    listOf(vc.challanNo, vc.vendorName, vc.prcNo, vc.processName)
                )
                if (sc > 0) vc to sc else null
            }.sortedByDescending { it.second }.take(8).forEach { (vc, sc) ->
                results += GlobalSearchHit(
                    id = "dc_${vc.id}",
                    moduleLabel = "Vendor DC",
                    code = vc.challanNo,
                    title = "${vc.vendorName} (${vc.processName})",
                    subtitle = "PRC: ${vc.prcNo.ifBlank { "-" }} | Pending: ${vc.pendingQty} / ${vc.challanQty}",
                    status = vc.status,
                    destination = ErpDestination.OUTSOURCE,
                    category = TraceCategory.DC,
                    score = sc + 10
                )
            }
        }

        if (activeFilter == TraceCategory.ALL || activeFilter == TraceCategory.MTC) {
            ibrMtcs.mapNotNull { m ->
                val sc = if (q.length < 2) 10 else LocaleAndStepHelpers.scoreTraceabilityMatch(
                    q,
                    listOf(m.no, m.heatNo, m.material, m.invoiceNo, m.custodyLocation)
                )
                if (sc > 0) m to sc else null
            }.sortedByDescending { it.second }.take(8).forEach { (m, sc) ->
                results += GlobalSearchHit(
                    id = "mtc_${m.id}",
                    moduleLabel = "MTC / IBR",
                    code = m.no,
                    title = "Heat ${m.heatNo.ifBlank { "-" }} — ${m.material.ifBlank { "EN 10204 3.1" }}",
                    subtitle = "Used: ${m.used}/${m.qty} | ${m.custodyLocation.ifBlank { "Vault" }}",
                    status = if (m.qty > 0 && m.used >= m.qty) "EXHAUSTED" else "AVAILABLE",
                    destination = ErpDestination.QUALITY_NDT,
                    category = TraceCategory.MTC,
                    score = sc + 11
                )
            }
        }

        if (activeFilter == TraceCategory.ALL && q.length >= 2) {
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

        salesDocs.filter {
            it.docNo.contains(q, true) || it.customerName.contains(q, true) ||
                it.refNo.contains(q, true) || it.sourceDocNo.contains(q, true) ||
                it.itemsJson.contains(q, true)
        }.take(8).forEach { s ->
            val modLbl = when (s.docType.uppercase()) {
                "ENQUIRY" -> "Sales Enquiry"
                "QUOTATION" -> "Sales Quotation"
                else -> "Sales Order"
            }
            val lines = com.example.data.GvplSalesCatalog.parseSalesLines(s.itemsJson)
            results += GlobalSearchHit(
                id = "sales_${s.id}",
                moduleLabel = modLbl,
                code = s.docNo,
                title = s.customerName,
                subtitle = "${lines.firstOrNull()?.itemName.orEmpty().ifBlank { "${lines.size} items" }} | Net ${com.example.ui.components.ErpFormatters.inrCompact(s.netAmount)}",
                status = s.status,
                destination = ErpDestination.SALES
            )
        }

        dispatches.filter {
            it.dispatchNo.contains(q, true) || it.customerName.contains(q, true) ||
                it.invoiceNo.contains(q, true) || it.productName.contains(q, true) ||
                it.poNo.contains(q, true) || it.soNo.contains(q, true)
        }.take(6).forEach { d ->
            val recType = com.example.data.GvplSalesCatalog.effectiveDispatchType(d)
            results += GlobalSearchHit(
                id = "dsp_${d.id}",
                moduleLabel = when (recType) {
                    "PACKING" -> "Sales Packing"
                    "DELIVERY_CHALLAN" -> "Delivery Challan"
                    else -> "Dispatch"
                },
                code = d.dispatchNo,
                title = d.customerName.ifBlank { d.productName },
                subtitle = "SO/PO: ${d.soNo.ifBlank { d.poNo.ifBlank { "-" } }} | Qty: ${d.totalQty}",
                status = d.status,
                destination = ErpDestination.PACKING_DISPATCH
            )
        }

        downtime.filter {
            it.logNo.contains(q, true) || it.machineName.contains(q, true) ||
                it.rootCause.contains(q, true) || it.activityName.contains(q, true) ||
                it.idleReason.contains(q, true) || it.prcNo.contains(q, true)
        }.take(6).forEach { dt ->
            val isPm = com.example.data.GvplMaintenanceCatalog.effectiveRecordType(dt) == "PM_PLAN"
            results += GlobalSearchHit(
                id = "dt_${dt.id}",
                moduleLabel = if (isPm) "PM Plan" else "Maintenance",
                code = dt.logNo,
                title = if (isPm) "${dt.machineName} — ${dt.activityName}" else dt.machineName,
                subtitle = if (isPm) "${dt.frequency} | Due ${dt.dueDate}" else "${dt.idleReason.ifBlank { dt.category }} | ${dt.downtimeMinutes} min",
                status = if (isPm) com.example.data.GvplMaintenanceCatalog.effectiveWorkflowStage(dt) else dt.status,
                destination = ErpDestination.MAINTENANCE
            )
        }

        salesDocs.filter {
            it.docType.equals("ENQUIRY", true) && (
                q.equals("npd", true) || it.docNo.contains(q, true) ||
                    it.customerName.contains(q, true) || it.feasibleStatus.contains(q, true) ||
                    it.remark.contains(q, true) || it.itemsJson.contains(q, true)
                )
        }.take(4).forEach { eq ->
            results += GlobalSearchHit(
                id = "npd_${eq.id}",
                moduleLabel = "NPD Feasibility",
                code = eq.docNo,
                title = eq.customerName,
                subtitle = "Feasibility: ${eq.feasibleStatus.ifBlank { "PENDING" }} | ${eq.remark.ifBlank { "Engineering review" }}",
                status = eq.feasibleStatus.ifBlank { "PENDING" },
                destination = ErpDestination.NPD
            )
        }

        com.example.data.GvplUserCatalog.REPORT_PERMISSION_MODULES.forEach { mod ->
            mod.reports.filter { rpt ->
                com.example.data.GvplUserCatalog.hasPermission(session.member, session.isAdmin, rpt.key, 'R') &&
                    (rpt.label.contains(q, true) || mod.label.contains(q, true) || q.contains("report", true))
            }.take(4).forEach { rpt ->
                results += GlobalSearchHit(
                    id = "rpt_${rpt.key}",
                    moduleLabel = "${mod.label} Report",
                    code = "RPT",
                    title = rpt.label,
                    subtitle = "Open in Report Hub (${mod.label} Analytics)",
                    status = "REPORT",
                    destination = ErpDestination.REPORTS,
                    subSection = rpt.key
                )
            }
            }
        }

        results.sortedByDescending { it.score }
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TraceCategory.values().forEach { cat ->
                            FilterChip(
                                selected = activeFilter == cat,
                                onClick = { activeFilter = cat },
                                label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("global_search_chip_${cat.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = t.accentPrimary.copy(alpha = 0.14f),
                                    selectedLabelColor = t.accentPrimary
                                )
                            )
                        }
                    }
                    HorizontalDivider(color = t.border)
                    if (debouncedQuery.trim().length < 2 && activeFilter == TraceCategory.ALL) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Start typing or pick a Traceability chip",
                                style = MaterialTheme.typography.titleSmall,
                                color = t.textPrimary
                            )
                            Text(
                                text = "Scans ${valveSerials.size} serials, ${ibrMtcs.size} MTCs, ${challans.size} vendor DCs, ${salesDocs.size} sales docs, ${prcs.size} PRCs & ${items.size} items.",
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
                                            onNavigate(hit.destination, hit.subSection)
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
