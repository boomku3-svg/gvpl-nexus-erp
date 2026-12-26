package com.example.data

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ReportFilterState(
    val search: String = "",
    val itemName: String = "",
    val partyName: String = "",
    val machineName: String = "",
    val operatorName: String = "",
    val processName: String = "",
    val reasonName: String = "",
    val dateFrom: String = "", // yyyy-MM-dd or dd-MM-yyyy
    val dateTo: String = "",
    val statusFilter: String = "",
    val scopeByFy: Boolean = true,
    val bomMode: String = "ACTUAL_BOM", // ACTUAL_BOM | OLD_COST
    val ratingScope: String = "PURCHASE" // PURCHASE | JOBWORK
)

data class ReportColumn(
    val key: String,
    val label: String,
    val alignRight: Boolean = false
)

data class ReportSummaryMetric(
    val label: String,
    val value: String,
    val sub: String = ""
)

data class ParetoBarItem(
    val reason: String,
    val qty: Double,
    val pct: Double,
    val cumPct: Double,
    val vital: Boolean
)

data class ReportTableRow(
    val id: String,
    val cells: Map<String, String>,
    val statusCellKey: String? = null
)

data class GeneratedReportResult(
    val reportKey: String,
    val title: String,
    val subtitle: String,
    val columns: List<ReportColumn>,
    val rows: List<ReportTableRow>,
    val summaryMetrics: List<ReportSummaryMetric>,
    val paretoBars: List<ParetoBarItem> = emptyList(),
    val bomHeaderSummary: String = ""
)

data class ReportFilterCapabilities(
    val item: Boolean,
    val party: Boolean,
    val partyLabel: String,
    val machine: Boolean,
    val operator: Boolean,
    val process: Boolean,
    val reason: Boolean,
    val dateRange: Boolean,
    val status: Boolean,
    val scopeByFy: Boolean,
    val bomMode: Boolean,
    val ratingScope: Boolean
)

data class ReportDataset(
    val companyInfo: CompanyInfo?,
    val items: List<ItemRecord>,
    val parties: List<PartyRecord>,
    val purchaseDocs: List<PurchaseDocRecord>,
    val storeTxns: List<StoreTxnRecord>,
    val prcs: List<PrcRecord>,
    val processLogs: List<ProcessLogRecord>,
    val outsourceChallans: List<OutsourceChallanRecord>,
    val qcRecords: List<QcRecord>,
    val dispatches: List<DispatchRecord>,
    val salesDocs: List<SalesDocRecord>,
    val machineDowntimes: List<MachineDowntimeRecord>,
    val configMasters: List<ConfigMasterRecord>,
    val financeVouchers: List<FinanceVoucherRecord> = emptyList(),
    val selectedFy: String,
    val bomDefinitions: List<BomDefinitionRecord> = emptyList()
)

object GvplReportEngine {

    private val num2Fmt = DecimalFormat("#,##0.00")
    private val num0Fmt = DecimalFormat("#,##0")

    fun safeDiv(num: Double, den: Double, fallback: Double = 0.0): Double {
        if (!num.isFinite() || !den.isFinite() || den <= 0.0) return fallback
        val out = num / den
        return if (out.isFinite()) out else fallback
    }

    fun fmt2(v: Double): String = num2Fmt.format(if (v.isFinite()) v else 0.0)
    fun fmt0(v: Double): String = num0Fmt.format(if (v.isFinite()) v else 0.0)

    fun parseDateToEpoch(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().substringBefore(" ")
        val patterns = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy")
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val dt = sdf.parse(cleaned)
                if (dt != null) return dt.time
            } catch (_: Exception) {
            }
        }
        return FinancialYearHelper.parseFlexibleDate(raw)?.time
    }

    private fun inDateRange(rawDate: String?, fromRaw: String, toRaw: String): Boolean {
        if (fromRaw.isBlank() && toRaw.isBlank()) return true
        val epoch = parseDateToEpoch(rawDate) ?: return false
        val f = parseDateToEpoch(fromRaw)
        if (f != null && epoch < f) return false
        val t = parseDateToEpoch(toRaw)
        if (t != null && epoch > t + 86_399_999L) return false
        return true
    }

    private fun isNotCancelled(status: String?): Boolean =
        !status.orEmpty().trim().equals("CANCELLED", ignoreCase = true)

    private fun inFyScope(
        ds: ReportDataset,
        filters: ReportFilterState,
        docNo: String?,
        dateStr: String?
    ): Boolean {
        if (!filters.scopeByFy || ds.selectedFy.isBlank()) return true
        return FinancialYearHelper.belongsToFy(ds.selectedFy, docNo, dateStr)
    }

    private fun matchesStatusFilter(candidate: String?, statusFilter: String): Boolean {
        val sf = statusFilter.trim().uppercase(Locale.ROOT)
        if (sf.isEmpty()) return true
        return candidate.orEmpty().trim().uppercase(Locale.ROOT) == sf
    }

    private fun matchesFilter(candidate: String?, filterVal: String): Boolean {
        if (filterVal.isBlank()) return true
        return candidate.orEmpty().trim().equals(filterVal.trim(), ignoreCase = true)
    }

    private fun matchesSearch(parts: List<String>, q: String): Boolean {
        val clean = q.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return true
        val hay = parts.joinToString(" ").lowercase(Locale.ROOT)
        return clean.split(Regex("\\s+")).all { it in hay }
    }

    private fun todayStartEpoch(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun latestPurchaseRateMap(
        items: List<ItemRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>
    ): Map<String, Double> {
        val out = mutableMapOf<String, Double>()
        items.forEach { it ->
            val k = it.itemName.trim().lowercase(Locale.ROOT)
            if (k.isNotEmpty() && it.price > 0.0) out[k] = it.price
        }
        purchaseDocs
            .filter { it.docType == "PO" && isNotCancelled(it.status) }
            .sortedBy { parseDateToEpoch(it.docDate) ?: 0L }
            .forEach { po ->
                val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
                if (lines.isNotEmpty()) {
                    lines.forEach { ln ->
                        val k = ln.itemName.trim().lowercase(Locale.ROOT)
                        if (k.isNotEmpty() && ln.rate > 0.0) out[k] = ln.rate
                    }
                } else if (po.itemName.isNotBlank() && po.rate > 0.0) {
                    out[po.itemName.trim().lowercase(Locale.ROOT)] = po.rate
                }
            }
        storeTxns
            .filter { it.txnType == "GRN" && isNotCancelled(it.status) }
            .sortedBy { parseDateToEpoch(it.txnDate) ?: 0L }
            .forEach { grn ->
                StoreCatalog.parseStoreLineItems(grn).forEach { ln ->
                    val k = ln.itemName.trim().lowercase(Locale.ROOT)
                    val rate = if (ln.price > 0.0) ln.price else grn.price
                    if (k.isNotEmpty() && rate > 0.0) out[k] = rate
                }
            }
        return out
    }

    fun filterCapabilities(reportKey: String): ReportFilterCapabilities = ReportFilterCapabilities(
        item = reportKey in setOf(
            "rpt:purchase:enquiry_register",
            "rpt:purchase:purchase_order_monitoring",
            "rpt:purchase:purchase_inward",
            "rpt:purchase:supplier_wise_item",
            "rpt:purchase:incoming_rejection_short",
            "rpt:store:stock_register",
            "rpt:store:issue_register",
            "rpt:store:inventory_monitoring",
            "rpt:store:bill_of_material",
            "rpt:production:prc_register",
            "rpt:production:outsource_register",
            "rpt:production:stage_wise_production",
            "rpt:production:production_analysis",
            "rpt:production:production_log_sheet",
            "rpt:quality:rejection_monitoring",
            "rpt:quality:cost_of_poor_quality",
            "rpt:sales:order_monitoring",
            "rpt:sales:quotation_pipeline",
            "rpt:sales:dispatch_pod_register",
            "rpt:npd:feasibility_pipeline"
        ),
        party = reportKey in setOf(
            "rpt:purchase:enquiry_register",
            "rpt:purchase:purchase_order_monitoring",
            "rpt:purchase:purchase_inward",
            "rpt:purchase:supplier_wise_item",
            "rpt:purchase:incoming_rejection_short",
            "rpt:production:outsource_register",
            "rpt:quality:supplier_rating_summary",
            "rpt:quality:supplier_rating",
            "rpt:quality:vendor_rating",
            "rpt:sales:order_monitoring",
            "rpt:sales:quotation_pipeline",
            "rpt:sales:dispatch_pod_register",
            "rpt:accounts:gst_aging_register",
            "rpt:npd:feasibility_pipeline"
        ),
        partyLabel = when (reportKey) {
            "rpt:sales:order_monitoring",
            "rpt:sales:quotation_pipeline",
            "rpt:sales:dispatch_pod_register",
            "rpt:npd:feasibility_pipeline" -> "Customer"
            "rpt:accounts:gst_aging_register" -> "Party / Account"
            "rpt:production:outsource_register", "rpt:quality:vendor_rating" -> "Jobwork Vendor"
            else -> "Supplier / Party"
        },
        machine = reportKey in setOf(
            "rpt:production:production_log_sheet",
            "rpt:production:down_time_report",
            "rpt:production:oee_register",
            "rpt:maintenance:machine_report",
            "rpt:maintenance:maintenance_log_book",
            "rpt:maintenance:breakdown_maintenance_register"
        ),
        operator = reportKey in setOf(
            "rpt:production:production_log_sheet",
            "rpt:production:oee_register"
        ),
        process = reportKey in setOf(
            "rpt:production:outsource_register",
            "rpt:production:stage_wise_production",
            "rpt:production:production_log_sheet"
        ),
        reason = reportKey in setOf(
            "rpt:production:down_time_report",
            "rpt:quality:rejection_monitoring",
            "rpt:quality:pareto_analysis_report",
            "rpt:maintenance:breakdown_maintenance_register"
        ),
        dateRange = reportKey !in setOf("rpt:store:inventory_monitoring", "rpt:store:bill_of_material"),
        status = reportKey in setOf(
            "rpt:purchase:enquiry_register",
            "rpt:purchase:purchase_order_monitoring",
            "rpt:production:prc_register",
            "rpt:production:outsource_register",
            "rpt:maintenance:maintenance_log_book",
            "rpt:maintenance:breakdown_maintenance_register",
            "rpt:sales:order_monitoring",
            "rpt:sales:quotation_pipeline",
            "rpt:sales:dispatch_pod_register",
            "rpt:accounts:gst_aging_register",
            "rpt:npd:feasibility_pipeline"
        ),
        scopeByFy = reportKey != "rpt:store:bill_of_material",
        bomMode = reportKey == "rpt:store:bill_of_material",
        ratingScope = reportKey == "rpt:quality:supplier_rating_summary"
    )

    fun generate(reportKey: String, ds: ReportDataset, filters: ReportFilterState): GeneratedReportResult {
        val items = ds.items
        val purchaseDocs = ds.purchaseDocs.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.docNo, it.docDate) }
        val storeTxns = ds.storeTxns.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.docNo, it.txnDate) }
        val prcs = ds.prcs.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.prcNo, it.prcDate) }
        val processLogs = ds.processLogs.filter { inFyScope(ds, filters, it.prcNo, it.logDate) }
        val outsourceChallans = ds.outsourceChallans.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.challanNo, it.challanDate) }
        val qcRecords = ds.qcRecords.filter { inFyScope(ds, filters, it.reportNo, it.inspectionDate) }
        val dispatches = ds.dispatches.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.dispatchNo, it.dispatchDate) }
        val salesDocs = ds.salesDocs.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.docNo, it.docDate) }
        val machineDowntimes = ds.machineDowntimes.filter {
            inFyScope(ds, filters, it.logNo, it.logDate.ifBlank { it.lastMaintenanceDate.ifBlank { it.scheduleDate } })
        }
        val financeVouchers = ds.financeVouchers.filter { isNotCancelled(it.status) && inFyScope(ds, filters, it.voucherNo, it.voucherDate) }
        val configMasters = ds.configMasters

        return when (reportKey) {
            // ==================== 1. PURCHASE (5) ====================
            "rpt:purchase:enquiry_register" -> {
                val rfqs = purchaseDocs.filter { it.docType == "RFQ" }
                val rows = mutableListOf<ReportTableRow>()
                val seenDocs = linkedSetOf<String>()
                val quotedDocs = linkedSetOf<String>()
                rfqs.forEach { d ->
                    if (!inDateRange(d.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(d.partyName, filters.partyName)) return@forEach
                    if (!matchesStatusFilter(d.status, filters.statusFilter)) return@forEach
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(d).ifEmpty {
                        listOf(PurchaseLineItem(itemName = d.itemName, uom = d.uom.ifBlank { "NOS" }, qty = d.orderQty, rate = d.rate))
                    }
                    lines.forEachIndexed { idx, ln ->
                        if (!matchesFilter(ln.itemName, filters.itemName)) return@forEachIndexed
                        if (!matchesSearch(listOf(d.docNo, d.partyName, ln.itemName, d.quotNo, d.feasible, d.status), filters.search)) return@forEachIndexed
                        val docKey = d.id.ifBlank { d.docNo }
                        seenDocs.add(docKey)
                        if (d.status in listOf("QUOTATION_RECEIVED", "QUOTED", "APPROVED", "COMPLETED")) {
                            quotedDocs.add(docKey)
                        }
                        rows.add(
                            ReportTableRow(
                                id = "${d.id}_$idx",
                                statusCellKey = "status",
                                cells = mapOf(
                                    "docNo" to d.docNo,
                                    "docDate" to d.docDate,
                                    "partyName" to d.partyName.ifBlank { "-" },
                                    "itemName" to ln.itemName.ifBlank { "-" },
                                    "uom" to ln.uom.ifBlank { "NOS" },
                                    "qty" to fmt2(ln.qty),
                                    "quotedRate" to fmt2(ln.rate),
                                    "quotNo" to d.quotNo.ifBlank { "-" },
                                    "feasible" to d.feasible.ifBlank { "PENDING" },
                                    "leadTime" to "${d.leadTimeDays} d",
                                    "status" to d.status
                                )
                            )
                        )
                    }
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Purchase Enquiry (RFQ) Register",
                    subtitle = "${rows.size} RFQ line(s) across ${seenDocs.size} active RFQs",
                    columns = listOf(
                        ReportColumn("docNo", "RFQ No"),
                        ReportColumn("docDate", "Date"),
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("qty", "Enq Qty", true),
                        ReportColumn("quotedRate", "Rate", true),
                        ReportColumn("quotNo", "Quot Ref"),
                        ReportColumn("feasible", "Feasible"),
                        ReportColumn("leadTime", "Lead Time"),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Active RFQs", seenDocs.size.toString()),
                        ReportSummaryMetric("Line Entries", rows.size.toString()),
                        ReportSummaryMetric("Quoted", quotedDocs.size.toString()),
                        ReportSummaryMetric("Response %", "${fmt2(safeDiv(quotedDocs.size * 100.0, seenDocs.size.toDouble()))}%")
                    )
                )
            }

            "rpt:purchase:purchase_order_monitoring" -> {
                val pos = purchaseDocs.filter { it.docType == "PO" }
                val rows = mutableListOf<ReportTableRow>()
                var totOrd = 0.0
                var totRec = 0.0
                var totPend = 0.0
                var totVal = 0.0
                pos.forEach { po ->
                    if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(po.partyName, filters.partyName)) return@forEach
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po).ifEmpty {
                        listOf(PurchaseLineItem(itemName = po.itemName, uom = po.uom.ifBlank { "NOS" }, qty = po.orderQty, receiveQty = po.receiveQty, rate = po.rate, deliveryDate = po.deliveryDate))
                    }
                    lines.forEachIndexed { idx, ln ->
                        if (!matchesFilter(ln.itemName, filters.itemName)) return@forEachIndexed
                        val pend = if (ln.shortClosed) 0.0 else (ln.qty - ln.receiveQty).coerceAtLeast(0.0)
                        val lineStatus = when {
                            ln.shortClosed -> "SHORT_CLOSED"
                            pend <= 0.0 -> "COMPLETED"
                            else -> po.status
                        }
                        if (!matchesStatusFilter(lineStatus, filters.statusFilter)) return@forEachIndexed
                        if (!matchesSearch(listOf(po.docNo, po.partyName, ln.itemName, po.indentRefNo, lineStatus), filters.search)) return@forEachIndexed
                        totOrd += ln.qty
                        totRec += ln.receiveQty
                        totPend += pend
                        val amt = ln.qty * ln.rate
                        totVal += amt
                        rows.add(
                            ReportTableRow(
                                id = "${po.id}_$idx",
                                statusCellKey = "status",
                                cells = mapOf(
                                    "docNo" to po.docNo,
                                    "docDate" to po.docDate,
                                    "deliveryDate" to ln.deliveryDate.ifBlank { po.deliveryDate.ifBlank { "-" } },
                                    "partyName" to po.partyName.ifBlank { "-" },
                                    "itemName" to ln.itemName.ifBlank { "-" },
                                    "uom" to ln.uom.ifBlank { "NOS" },
                                    "orderQty" to fmt2(ln.qty),
                                    "receiveQty" to fmt2(ln.receiveQty),
                                    "pendingQty" to fmt2(pend),
                                    "rate" to fmt2(ln.rate),
                                    "amount" to fmt2(amt),
                                    "status" to lineStatus
                                )
                            )
                        )
                    }
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Purchase Order Monitoring",
                    subtitle = "Live PO vs GRN received & open balance qty",
                    columns = listOf(
                        ReportColumn("docNo", "PO No"),
                        ReportColumn("docDate", "PO Date"),
                        ReportColumn("deliveryDate", "Due Date"),
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("orderQty", "Order", true),
                        ReportColumn("receiveQty", "Recv", true),
                        ReportColumn("pendingQty", "Pending", true),
                        ReportColumn("rate", "Rate", true),
                        ReportColumn("amount", "Value", true),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("PO Lines", rows.size.toString()),
                        ReportSummaryMetric("Ordered Qty", fmt2(totOrd)),
                        ReportSummaryMetric("Pending Qty", fmt2(totPend), "Recv: ${fmt2(totRec)}"),
                        ReportSummaryMetric("Fulfillment", "${fmt2(safeDiv(totRec * 100.0, totOrd))}%", "INR ${fmt0(totVal)}")
                    )
                )
            }

            "rpt:purchase:purchase_inward" -> {
                val grns = storeTxns.filter { it.txnType == "GRN" }
                val rows = mutableListOf<ReportTableRow>()
                var totQty = 0.0
                var totVal = 0.0
                grns.forEach { g ->
                    if (!inDateRange(g.txnDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(g.partyName, filters.partyName)) return@forEach
                    val lines = StoreCatalog.parseStoreLineItems(g)
                    lines.forEachIndexed { idx, ln ->
                        if (!matchesFilter(ln.itemName, filters.itemName)) return@forEachIndexed
                        val batch = ln.heatBatchNo.ifBlank { g.heatBatchNo.ifBlank { "-" } }
                        val poRef = ln.poNo.ifBlank { g.poNo.ifBlank { "-" } }
                        if (!matchesSearch(listOf(g.docNo, g.partyName, poRef, g.challanInvNo, ln.itemName, batch), filters.search)) return@forEachIndexed
                        val rate = if (ln.price > 0.0) ln.price else g.price
                        val amt = ln.qty * rate
                        totQty += ln.qty
                        totVal += amt
                        val loc = listOf(ln.location.ifBlank { g.location }, ln.rack.ifBlank { g.rack })
                            .filter { it.isNotBlank() }
                            .joinToString(" / ")
                            .ifBlank { "-" }
                        rows.add(
                            ReportTableRow(
                                id = "${g.id}_$idx",
                                statusCellKey = "status",
                                cells = mapOf(
                                    "docNo" to g.docNo,
                                    "txnDate" to g.txnDate,
                                    "partyName" to g.partyName.ifBlank { "-" },
                                    "poNo" to poRef,
                                    "challanInvNo" to g.challanInvNo.ifBlank { "-" },
                                    "itemName" to ln.itemName,
                                    "heatBatchNo" to batch,
                                    "qty" to fmt2(ln.qty),
                                    "rate" to fmt2(rate),
                                    "amount" to fmt2(amt),
                                    "location" to loc,
                                    "status" to g.status
                                )
                            )
                        )
                    }
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Purchase Inward (GRN) Register",
                    subtitle = "Line-by-line material inward receipts with bill, heat/batch & valuation",
                    columns = listOf(
                        ReportColumn("docNo", "GRN No"),
                        ReportColumn("txnDate", "Date"),
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("poNo", "PO No"),
                        ReportColumn("challanInvNo", "Challan/Inv"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("heatBatchNo", "Heat/Batch"),
                        ReportColumn("qty", "Qty", true),
                        ReportColumn("rate", "Rate", true),
                        ReportColumn("amount", "Amount", true),
                        ReportColumn("location", "Bin"),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("GRN Lines", rows.size.toString()),
                        ReportSummaryMetric("Total Qty", fmt2(totQty)),
                        ReportSummaryMetric("Purchase Value", "INR ${fmt0(totVal)}"),
                        ReportSummaryMetric("Avg Line Value", "INR ${fmt0(safeDiv(totVal, rows.size.toDouble()))}")
                    )
                )
            }

            "rpt:purchase:supplier_wise_item" -> {
                data class SupItemAcc(val party: String, val item: String, val uom: String, var lastRate: Double, var minRate: Double, var maxRate: Double, var qty: Double, var valSum: Double, var count: Int, var lastDate: String, var lastEpoch: Long)
                val map = linkedMapOf<String, SupItemAcc>()
                purchaseDocs.filter { it.docType == "PO" }.forEach { po ->
                    if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(po.partyName, filters.partyName)) return@forEach
                    val epoch = parseDateToEpoch(po.docDate) ?: 0L
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po).ifEmpty {
                        listOf(PurchaseLineItem(itemName = po.itemName, uom = po.uom.ifBlank { "NOS" }, qty = po.orderQty, rate = po.rate, discountPercent = po.discount))
                    }
                    lines.forEach { ln ->
                        if (ln.itemName.isBlank()) return@forEach
                        if (!matchesFilter(ln.itemName, filters.itemName)) return@forEach
                        val disc = ln.discountPercent.coerceIn(0.0, 100.0)
                        val effRate = ln.rate * (1.0 - disc / 100.0)
                        val k = "${po.partyName.trim().lowercase(Locale.ROOT)}||${ln.itemName.trim().lowercase(Locale.ROOT)}"
                        val cur = map[k]
                        if (cur == null) {
                            map[k] = SupItemAcc(po.partyName.ifBlank { "-" }, ln.itemName, ln.uom.ifBlank { "NOS" }, effRate, effRate, effRate, ln.qty, ln.qty * effRate, 1, po.docDate, epoch)
                        } else {
                            cur.qty += ln.qty
                            cur.valSum += ln.qty * effRate
                            cur.count += 1
                            if (effRate > 0.0 && (cur.minRate == 0.0 || effRate < cur.minRate)) cur.minRate = effRate
                            if (effRate > cur.maxRate) cur.maxRate = effRate
                            if (epoch >= cur.lastEpoch && effRate > 0.0) {
                                cur.lastRate = effRate
                                cur.lastDate = po.docDate
                                cur.lastEpoch = epoch
                            }
                        }
                    }
                }
                val rows = map.entries.mapNotNull { (k, v) ->
                    if (!matchesSearch(listOf(v.party, v.item, v.uom), filters.search)) null
                    else ReportTableRow(
                        id = k,
                        cells = mapOf(
                            "partyName" to v.party,
                            "itemName" to v.item,
                            "uom" to v.uom,
                            "poCount" to v.count.toString(),
                            "totalQty" to fmt2(v.qty),
                            "lastRate" to fmt2(v.lastRate),
                            "avgRate" to fmt2(safeDiv(v.valSum, v.qty)),
                            "minRate" to fmt2(v.minRate),
                            "maxRate" to fmt2(v.maxRate),
                            "totalSpend" to fmt2(v.valSum),
                            "lastPoDate" to v.lastDate
                        )
                    )
                }
                val totalSpend = map.values.sumOf { it.valSum }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Supplier Wise Item & Item Wise Supplier",
                    subtitle = "Net discounted PO rate benchmark, PO frequency and spend matrix",
                    columns = listOf(
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("poCount", "POs", true),
                        ReportColumn("totalQty", "Total Qty", true),
                        ReportColumn("lastRate", "Last Rate", true),
                        ReportColumn("avgRate", "Avg Rate", true),
                        ReportColumn("minRate", "Min Rate", true),
                        ReportColumn("maxRate", "Max Rate", true),
                        ReportColumn("totalSpend", "Spend", true),
                        ReportColumn("lastPoDate", "Last PO")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Pairs", rows.size.toString()),
                        ReportSummaryMetric("Suppliers", rows.map { it.cells["partyName"] }.toSet().size.toString()),
                        ReportSummaryMetric("Items", rows.map { it.cells["itemName"] }.toSet().size.toString()),
                        ReportSummaryMetric("Total Spend", "INR ${fmt0(totalSpend)}")
                    )
                )
            }

            "rpt:purchase:incoming_rejection_short" -> {
                val rows = mutableListOf<ReportTableRow>()
                val handledGrnNos = mutableSetOf<String>()
                var sumRej = 0.0
                var sumShort = 0.0
                qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "INWARD_QC" }.forEach { q ->
                    if (q.refDocNo.isNotBlank()) handledGrnNos.add(q.refDocNo.trim().uppercase(Locale.ROOT))
                    val d = GvplQualityCatalog.parseDetails(q.detailsJson)
                    if (q.rejectedQty <= 0.0 && d.shortQty <= 0.0 && q.result == "PASS") return@forEach
                    if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(q.partyName, filters.partyName)) return@forEach
                    if (!matchesFilter(q.productName, filters.itemName)) return@forEach
                    if (!matchesSearch(listOf(q.reportNo, q.partyName, q.productName, q.refDocNo, d.poNo, q.remarks), filters.search)) return@forEach
                    sumRej += q.rejectedQty
                    sumShort += d.shortQty
                    rows.add(
                        ReportTableRow(
                            id = q.id,
                            statusCellKey = "result",
                            cells = mapOf(
                                "reportNo" to q.reportNo,
                                "date" to q.inspectionDate,
                                "partyName" to q.partyName.ifBlank { "-" },
                                "poNo" to d.poNo.ifBlank { "-" },
                                "grnNo" to q.refDocNo.ifBlank { "-" },
                                "itemName" to q.productName,
                                "billQty" to fmt2(q.inspectedQty),
                                "acceptedQty" to fmt2(q.acceptedQty),
                                "rejectedQty" to fmt2(q.rejectedQty),
                                "shortQty" to fmt2(d.shortQty),
                                "result" to q.result,
                                "remark" to q.remarks.ifBlank { d.rejectReason.ifBlank { "-" } }
                            )
                        )
                    )
                }
                storeTxns.filter { it.txnType == "GRN" && it.rejectedQty > 0.0 }.forEach { t ->
                    if (t.docNo.isNotBlank() && t.docNo.trim().uppercase(Locale.ROOT) in handledGrnNos) return@forEach
                    if (!inDateRange(t.txnDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(t.partyName, filters.partyName)) return@forEach
                    val lines = StoreCatalog.parseStoreLineItems(t)
                    val matchedLine = lines.firstOrNull { filters.itemName.isBlank() || matchesFilter(it.itemName, filters.itemName) }
                    if (filters.itemName.isNotBlank() && matchedLine == null) return@forEach
                    val displayItem = matchedLine?.itemName ?: lines.firstOrNull()?.itemName ?: t.itemName.ifBlank { "-" }
                    if (!matchesSearch(listOf(t.docNo, t.partyName, displayItem, t.poNo), filters.search)) return@forEach
                    sumRej += t.rejectedQty
                    rows.add(
                        ReportTableRow(
                            id = "grn_${t.id}",
                            statusCellKey = "result",
                            cells = mapOf(
                                "reportNo" to "GRN-${t.docNo}",
                                "date" to t.txnDate,
                                "partyName" to t.partyName.ifBlank { "-" },
                                "poNo" to t.poNo.ifBlank { "-" },
                                "grnNo" to t.docNo,
                                "itemName" to displayItem,
                                "billQty" to fmt2(t.qty),
                                "acceptedQty" to fmt2(if (t.acceptedQty > 0.0) t.acceptedQty else (t.qty - t.rejectedQty).coerceAtLeast(0.0)),
                                "rejectedQty" to fmt2(t.rejectedQty),
                                "shortQty" to "0.00",
                                "result" to "REJECTED",
                                "remark" to t.remark.ifBlank { "-" }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Incoming Rejection / Short Report",
                    subtitle = "Inward QC rejections & short discrepancies (deduplicated against GRNs)",
                    columns = listOf(
                        ReportColumn("reportNo", "IQC / Ref"),
                        ReportColumn("date", "Date"),
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("poNo", "PO No"),
                        ReportColumn("grnNo", "GRN No"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("billQty", "Inward", true),
                        ReportColumn("acceptedQty", "Ok", true),
                        ReportColumn("rejectedQty", "Rej", true),
                        ReportColumn("shortQty", "Short", true),
                        ReportColumn("result", "Result"),
                        ReportColumn("remark", "Remark")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Lots", rows.size.toString()),
                        ReportSummaryMetric("Rejected", fmt2(sumRej)),
                        ReportSummaryMetric("Short", fmt2(sumShort)),
                        ReportSummaryMetric("Total Shortfall", fmt2(sumRej + sumShort))
                    )
                )
            }

            // ==================== 2. STORE (4) ====================
            "rpt:store:stock_register" -> {
                val fyBounds = if (filters.scopeByFy && ds.selectedFy.isNotBlank()) FinancialYearHelper.getFyDateBounds(ds.selectedFy) else null
                val windowStart = when {
                    filters.dateFrom.isNotBlank() -> parseDateToEpoch(filters.dateFrom)
                    fyBounds != null -> parseDateToEpoch(fyBounds.startIso)
                    else -> null
                }
                val windowEnd = when {
                    filters.dateTo.isNotBlank() -> parseDateToEpoch(filters.dateTo)?.plus(86_399_999L)
                    fyBounds != null && filters.dateFrom.isBlank() -> parseDateToEpoch(fyBounds.endIso)?.plus(86_399_999L)
                    else -> null
                }
                val isWindowBounded = windowStart != null || windowEnd != null

                data class StockAcc(var opening: Double = 0.0, var inward: Double = 0.0, var issued: Double = 0.0)
                val statsByItem = linkedMapOf<String, StockAcc>()
                fun touchStat(key: String): StockAcc? {
                    if (key.isBlank()) return null
                    return statsByItem.getOrPut(key) { StockAcc() }
                }
                fun classifyWindow(epoch: Long?): String {
                    if (!isWindowBounded) return "IN"
                    if (epoch == null) return "BEFORE"
                    if (windowStart != null && epoch < windowStart) return "BEFORE"
                    if (windowEnd != null && epoch > windowEnd) return "AFTER"
                    return "IN"
                }

                ds.storeTxns.filter { isNotCancelled(it.status) }.forEach { t ->
                    val bucket = classifyWindow(parseDateToEpoch(t.txnDate))
                    if (bucket == "AFTER") return@forEach
                    val lines = StoreCatalog.parseStoreLineItems(t)
                    val totalLineQty = lines.sumOf { max(0.0, it.qty) }
                    val docReturn = max(0.0, t.returnQty)

                    lines.forEach { ln ->
                        val cur = touchStat(ln.itemName.trim().lowercase(Locale.ROOT)) ?: return@forEach
                        val rawQty = max(0.0, ln.qty)
                        val type = t.txnType.trim().uppercase(Locale.ROOT)
                        if (type == "OPENING_STOCK") {
                            cur.opening += rawQty
                            return@forEach
                        }
                        val signedDelta = when (type) {
                            "GRN" -> {
                                if (t.status.equals("PENDING", ignoreCase = true) && t.acceptedQty <= 0.0) {
                                    return@forEach
                                }
                                when {
                                    lines.size == 1 && t.acceptedQty > 0.0 -> t.acceptedQty
                                    lines.size == 1 && t.rejectedQty > 0.0 -> max(0.0, rawQty - t.rejectedQty)
                                    else -> rawQty
                                }
                            }
                            "INSPECTION", "FINAL_INSPECTION" ->
                                if (lines.size == 1 && t.acceptedQty > 0.0) t.acceptedQty else rawQty
                            "RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN" -> {
                                val propRet = when {
                                    lines.size <= 1 -> docReturn
                                    totalLineQty > 0.0 -> docReturn * (rawQty / totalLineQty)
                                    else -> 0.0
                                }
                                -max(0.0, rawQty - propRet)
                            }
                            "MANUAL_REJECTION", "REJECTION_SCRAP" -> -rawQty
                            "STOCK_VERIFICATION" -> {
                                val stUpper = t.status.trim().uppercase(Locale.ROOT)
                                if (stUpper !in listOf("APPROVED", "VERIFIED", "COMPLETED")) {
                                    return@forEach
                                }
                                val physical = if (t.acceptedQty > 0.0) t.acceptedQty else rawQty
                                physical - t.stockBefore
                            }
                            "STOCK_ADJUSTMENT" ->
                                if (lines.size == 1 && t.qty != 0.0) t.qty else ln.qty
                            else -> 0.0
                        }
                        if (bucket == "BEFORE") {
                            cur.opening += signedDelta
                        } else {
                            if (signedDelta >= 0.0) cur.inward += signedDelta else cur.issued += -signedDelta
                        }
                    }
                }

                ds.dispatches
                    .filter { isNotCancelled(it.status) && GvplSalesCatalog.effectiveDispatchType(it) == "DELIVERY_CHALLAN" }
                    .forEach { d ->
                        val bucket = classifyWindow(parseDateToEpoch(d.dispatchDate))
                        if (bucket == "AFTER") return@forEach
                        val lines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
                        if (lines.isNotEmpty()) {
                            lines.forEach { ln ->
                                val cur = touchStat(ln.itemName.trim().lowercase(Locale.ROOT)) ?: return@forEach
                                val q = max(0.0, ln.qty)
                                if (bucket == "BEFORE") cur.opening -= q else cur.issued += q
                            }
                        } else if (d.productName.isNotBlank()) {
                            val cur = touchStat(d.productName.trim().lowercase(Locale.ROOT)) ?: return@forEach
                            val q = max(0.0, d.totalQty)
                            if (bucket == "BEFORE") cur.opening -= q else cur.issued += q
                        }
                    }

                val rows = mutableListOf<ReportTableRow>()
                var totVal = 0.0
                var belowMin = 0
                val hasExplicitDateFilter = filters.dateFrom.isNotBlank() || filters.dateTo.isNotBlank()
                items.filter { it.itemType != "PRODUCT_GROUP" }.forEach { it ->
                    if (!matchesFilter(it.itemName, filters.itemName)) return@forEach
                    if (!matchesSearch(listOf(it.itemCode, it.itemName, it.category, it.materialGrade, it.itemType), filters.search)) return@forEach
                    val key = it.itemName.trim().lowercase(Locale.ROOT)
                    val st = statsByItem[key] ?: StockAcc()
                    val closing = if (hasExplicitDateFilter) max(0.0, st.opening + st.inward - st.issued) else it.stockQty
                    val value = closing * it.price
                    totVal += value
                    val isLow = it.minStockQty > 0.0 && closing < it.minStockQty
                    if (isLow) belowMin++
                    rows.add(
                        ReportTableRow(
                            id = it.id,
                            statusCellKey = "stockStatus",
                            cells = mapOf(
                                "itemCode" to it.itemCode,
                                "itemName" to it.itemName,
                                "itemType" to it.itemType.replace("_", " "),
                                "uom" to it.uom.ifBlank { "NOS" },
                                "opening" to fmt2(st.opening),
                                "inward" to fmt2(st.inward),
                                "issued" to fmt2(st.issued),
                                "closing" to fmt2(closing),
                                "minStock" to fmt2(it.minStockQty),
                                "rate" to fmt2(it.price),
                                "valuation" to fmt2(value),
                                "stockStatus" to when {
                                    closing <= 0.0 -> "SHORTAGE"
                                    isLow -> "WARNING"
                                    else -> "OK"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Store Stock Register",
                    subtitle = if (hasExplicitDateFilter) "Point-in-time opening + inward/outward movement register" else "Live closing inventory, prior-FY carryover & movements",
                    columns = listOf(
                        ReportColumn("itemCode", "Code"),
                        ReportColumn("itemName", "Item Name"),
                        ReportColumn("itemType", "Type"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("opening", "Opening", true),
                        ReportColumn("inward", "Inward", true),
                        ReportColumn("issued", "Outward", true),
                        ReportColumn("closing", "Closing", true),
                        ReportColumn("minStock", "Min", true),
                        ReportColumn("rate", "Rate", true),
                        ReportColumn("valuation", "Value", true),
                        ReportColumn("stockStatus", "Level")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Active SKUs", rows.size.toString()),
                        ReportSummaryMetric("Below Min", belowMin.toString()),
                        ReportSummaryMetric("Stock Value", "INR ${fmt0(totVal)}"),
                        ReportSummaryMetric("Avg SKU Value", "INR ${fmt0(safeDiv(totVal, rows.size.toDouble()))}")
                    )
                )
            }

            "rpt:store:issue_register" -> {
                val issues = storeTxns.filter { it.txnType in listOf("RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN") }
                val rows = mutableListOf<ReportTableRow>()
                var totQty = 0.0
                var totVal = 0.0
                val rmSlipIds = linkedSetOf<String>()
                issues.forEach { t ->
                    if (!inDateRange(t.txnDate, filters.dateFrom, filters.dateTo)) return@forEach
                    val lines = StoreCatalog.parseStoreLineItems(t)
                    val totalLineQty = lines.sumOf { max(0.0, it.qty) }
                    val docReturn = max(0.0, t.returnQty)
                    lines.forEachIndexed { idx, ln ->
                        if (!matchesFilter(ln.itemName, filters.itemName)) return@forEachIndexed
                        val batch = ln.heatBatchNo.ifBlank { t.heatBatchNo.ifBlank { "-" } }
                        if (!matchesSearch(listOf(t.docNo, ln.itemName, t.prcNo, t.issuedTo, t.partyName, ln.location.ifBlank { t.location }, batch), filters.search)) return@forEachIndexed
                        val rawQty = max(0.0, ln.qty)
                        val retQty = when {
                            lines.size <= 1 -> docReturn
                            totalLineQty > 0.0 -> docReturn * (rawQty / totalLineQty)
                            else -> 0.0
                        }
                        val netQty = max(0.0, rawQty - retQty)
                        val rate = if (ln.price > 0.0) ln.price else t.price
                        val valAmt = netQty * rate
                        totQty += netQty
                        totVal += valAmt
                        if (t.txnType == "RM_ISSUE") rmSlipIds.add(t.id.ifBlank { t.docNo })
                        rows.add(
                            ReportTableRow(
                                id = "${t.id}_$idx",
                                statusCellKey = "status",
                                cells = mapOf(
                                    "docNo" to t.docNo,
                                    "txnDate" to t.txnDate,
                                    "txnType" to t.txnType.replace("_", " "),
                                    "prcNo" to t.prcNo.ifBlank { "-" },
                                    "issuedTo" to t.issuedTo.ifBlank { t.partyName.ifBlank { "-" } },
                                    "itemName" to ln.itemName,
                                    "heatBatchNo" to batch,
                                    "qty" to fmt2(netQty),
                                    "rate" to fmt2(rate),
                                    "value" to fmt2(valAmt),
                                    "status" to t.status
                                )
                            )
                        )
                    }
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Store Issue Register",
                    subtitle = "Line-wise net raw material, tool & outward issues (net of returns)",
                    columns = listOf(
                        ReportColumn("docNo", "Issue No"),
                        ReportColumn("txnDate", "Date"),
                        ReportColumn("txnType", "Type"),
                        ReportColumn("prcNo", "PRC No"),
                        ReportColumn("issuedTo", "Issued To"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("heatBatchNo", "Heat/Batch"),
                        ReportColumn("qty", "Net Qty", true),
                        ReportColumn("rate", "Rate", true),
                        ReportColumn("value", "Value", true),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Issue Entries", rows.size.toString()),
                        ReportSummaryMetric("Net Issued Qty", fmt2(totQty)),
                        ReportSummaryMetric("Net Issued Value", "INR ${fmt0(totVal)}"),
                        ReportSummaryMetric("RM Slips", rmSlipIds.size.toString())
                    )
                )
            }

            "rpt:store:inventory_monitoring" -> {
                val mrpRows = ProductionCatalog.computeMrpRows(
                    items = items,
                    prcs = prcs,
                    purchaseDocs = purchaseDocs,
                    storeTxns = storeTxns,
                    salesDocs = salesDocs,
                    dispatches = dispatches,
                    bomDefinitions = ds.bomDefinitions
                )
                val rows = mutableListOf<ReportTableRow>()
                var shortCnt = 0
                var shortVal = 0.0
                mrpRows.forEach { m ->
                    if (!matchesFilter(m.itemName, filters.itemName)) return@forEach
                    if (!matchesSearch(listOf(m.itemCode, m.itemName, m.itemType, m.materialGrade), filters.search)) return@forEach
                    val isCrit = m.netShortage > 0.0
                    val isLow = !isCrit && m.availableStock < m.demand
                    if (isCrit) {
                        shortCnt++
                        shortVal += m.netShortage * m.price
                    }
                    rows.add(
                        ReportTableRow(
                            id = m.id,
                            statusCellKey = "level",
                            cells = mapOf(
                                "itemCode" to m.itemCode,
                                "itemName" to m.itemName,
                                "itemType" to m.itemType.replace("_", " "),
                                "uom" to m.uom,
                                "stock" to fmt2(m.availableStock),
                                "wip" to fmt2(m.wipStock),
                                "prGen" to fmt2(m.prGenerated),
                                "openPo" to fmt2(m.pendingPo),
                                "demand" to fmt2(m.demand),
                                "netShortage" to fmt2(m.netShortage),
                                "shortageVal" to fmt2(m.netShortage * m.price),
                                "level" to when {
                                    isCrit -> "CRITICAL"
                                    isLow -> "WARNING"
                                    else -> "OK"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Inventory Monitoring & Reorder",
                    subtitle = "BOM demand vs Stock + WIP + PR + Open PO shortage",
                    columns = listOf(
                        ReportColumn("itemCode", "Code"),
                        ReportColumn("itemName", "Item Name"),
                        ReportColumn("itemType", "Type"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("stock", "Stock", true),
                        ReportColumn("wip", "WIP", true),
                        ReportColumn("prGen", "Open PR", true),
                        ReportColumn("openPo", "Open PO", true),
                        ReportColumn("demand", "Demand", true),
                        ReportColumn("netShortage", "Net Short", true),
                        ReportColumn("shortageVal", "Short Val", true),
                        ReportColumn("level", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Monitored", rows.size.toString()),
                        ReportSummaryMetric("Shortages", shortCnt.toString()),
                        ReportSummaryMetric("Short Budget", "INR ${fmt0(shortVal)}"),
                        ReportSummaryMetric("Healthy %", "${fmt2(safeDiv((rows.size - shortCnt) * 100.0, rows.size.toDouble()))}%")
                    )
                )
            }

            "rpt:store:bill_of_material" -> {
                val fgList = items.filter { it.itemType in listOf("FINISH_GOODS", "SEMI_FINISH", "PRODUCT_GROUP") }
                val selectedFg = fgList.firstOrNull {
                    filters.itemName.isNotBlank() && it.itemName.trim().equals(filters.itemName.trim(), ignoreCase = true)
                } ?: fgList.firstOrNull { it.bomSummary.isNotBlank() || it.groupName.isNotBlank() } ?: fgList.firstOrNull()

                val latestRates = latestPurchaseRateMap(items, purchaseDocs, storeTxns)
                val bomByGroup = items
                    .filter { it.itemType == "PRODUCT_GROUP" && it.bomSummary.isNotBlank() }
                    .associate { it.itemName.trim().lowercase(Locale.ROOT) to BomSerializer.parse(it.bomSummary) }

                val rows = mutableListOf<ReportTableRow>()
                var totalCost = 0.0
                var totalWt = 0.0
                if (selectedFg != null) {
                    val grpLines = BomSerializer.parseGroups(selectedFg.groupName)
                        .flatMap { g -> bomByGroup[g.lowercase(Locale.ROOT)].orEmpty() }
                    val directLines = BomSerializer.parse(selectedFg.bomSummary)
                    val combined = grpLines + directLines
                    combined.forEachIndexed { idx, ln ->
                        val compKey = ln.itemName.trim().lowercase(Locale.ROOT)
                        val compItem = items.firstOrNull { it.itemName.trim().lowercase(Locale.ROOT) == compKey }
                        val oldRate = compItem?.price ?: 0.0
                        val actualRate = latestRates[compKey] ?: oldRate
                        val appliedRate = if (filters.bomMode == "ACTUAL_BOM") actualRate else oldRate
                        val qty = ln.qty.coerceAtLeast(1.0)
                        val lineWt = qty * (compItem?.weightKg ?: 0.0)
                        val lineCost = qty * appliedRate
                        totalCost += lineCost
                        totalWt += lineWt
                        if (!matchesSearch(listOf(compItem?.itemCode.orEmpty(), ln.itemName, compItem?.materialGrade.orEmpty()), filters.search)) return@forEachIndexed
                        rows.add(
                            ReportTableRow(
                                id = "${selectedFg.id}_bom_$idx",
                                statusCellKey = "availability",
                                cells = mapOf(
                                    "srNo" to "${idx + 1}",
                                    "itemCode" to (compItem?.itemCode ?: "-"),
                                    "itemName" to ln.itemName,
                                    "itemType" to (compItem?.itemType ?: "COMPONENT").replace("_", " "),
                                    "materialGrade" to (compItem?.materialGrade?.ifBlank { "-" } ?: "-"),
                                    "uom" to (compItem?.uom ?: "NOS"),
                                    "qtyPerUnit" to fmt2(qty),
                                    "lineWeightKg" to fmt2(lineWt),
                                    "oldPrice" to fmt2(oldRate),
                                    "actualRate" to fmt2(actualRate),
                                    "lineCost" to fmt2(lineCost),
                                    "stockQty" to fmt2(compItem?.stockQty ?: 0.0),
                                    "availability" to if ((compItem?.stockQty ?: 0.0) >= qty) "OK" else "SHORTAGE"
                                )
                            )
                        )
                    }
                }
                val modeLabel = if (filters.bomMode == "ACTUAL_BOM") "Actual BOM (Latest PO/GRN)" else "Old Cost (Item Master)"
                val resolvedWt = if (totalWt > 0.0) totalWt else (selectedFg?.weightKg ?: 0.0)
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Bill Of Material & Cost Rollup",
                    subtitle = if (selectedFg != null) "${selectedFg.itemName} — $modeLabel" else "Select a Finish Goods valve",
                    columns = listOf(
                        ReportColumn("srNo", "#", true),
                        ReportColumn("itemCode", "Code"),
                        ReportColumn("itemName", "Component Item"),
                        ReportColumn("itemType", "Type"),
                        ReportColumn("materialGrade", "Grade"),
                        ReportColumn("uom", "UOM"),
                        ReportColumn("qtyPerUnit", "BOM Qty", true),
                        ReportColumn("lineWeightKg", "Wt (Kg)", true),
                        ReportColumn("oldPrice", "Old Rate", true),
                        ReportColumn("actualRate", "Actual Rate", true),
                        ReportColumn("lineCost", "Line Cost", true),
                        ReportColumn("stockQty", "Stock", true),
                        ReportColumn("availability", "Stock")
                    ),
                    rows = rows,
                    bomHeaderSummary = if (selectedFg != null) "FG: ${selectedFg.itemName} | Groups: ${selectedFg.groupName.ifBlank { "-" }} | Weight: ${fmt2(resolvedWt)} Kg | Cost: INR ${fmt2(totalCost)}" else "",
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Components", rows.size.toString(), selectedFg?.itemCode.orEmpty()),
                        ReportSummaryMetric("BOM Weight", "${fmt2(resolvedWt)} Kg"),
                        ReportSummaryMetric(if (filters.bomMode == "ACTUAL_BOM") "Actual Cost" else "Old Cost", "INR ${fmt2(totalCost)}"),
                        ReportSummaryMetric("Std Price", "INR ${fmt2(selectedFg?.price ?: 0.0)}", "Margin: INR ${fmt2((selectedFg?.price ?: 0.0) - totalCost)}")
                    )
                )
            }

            // ==================== 3. PRODUCTION (7) ====================
            "rpt:production:prc_register" -> {
                val rows = mutableListOf<ReportTableRow>()
                var plan = 0.0
                var comp = 0.0
                var rej = 0.0
                prcs.forEach { p ->
                    if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(p.productName, filters.itemName)) return@forEach
                    if (!matchesStatusFilter(p.status, filters.statusFilter)) return@forEach
                    if (!matchesSearch(listOf(p.prcNo, p.productName, p.customerName, p.soNo, p.batchNo, p.heatNo, p.currentStage, p.status), filters.search)) return@forEach
                    plan += p.qty
                    comp += p.completedQty
                    rej += p.rejectedQty
                    val pend = (p.qty - p.completedQty - p.rejectedQty).coerceAtLeast(0.0)
                    rows.add(
                        ReportTableRow(
                            id = p.id,
                            statusCellKey = "status",
                            cells = mapOf(
                                "prcNo" to p.prcNo,
                                "prcDate" to p.prcDate,
                                "targetDate" to p.targetDate.ifBlank { "-" },
                                "route" to p.mfgRoute.ifBlank { "REGULAR" },
                                "customerName" to p.customerName.ifBlank { "SELF" },
                                "soNo" to p.soNo.ifBlank { "-" },
                                "productName" to p.productName,
                                "batchNo" to p.batchNo.ifBlank { "-" },
                                "currentStage" to p.currentStage.ifBlank { "-" },
                                "qty" to fmt2(p.qty),
                                "completedQty" to fmt2(p.completedQty),
                                "rejectedQty" to fmt2(p.rejectedQty),
                                "pendingQty" to fmt2(pend),
                                "status" to p.status
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "PRC Register",
                    subtitle = "All active batch PRCs across Forged, Cast, NPD & Rework routes",
                    columns = listOf(
                        ReportColumn("prcNo", "PRC No"),
                        ReportColumn("prcDate", "Date"),
                        ReportColumn("targetDate", "Target"),
                        ReportColumn("route", "Route"),
                        ReportColumn("customerName", "Customer"),
                        ReportColumn("soNo", "SO No"),
                        ReportColumn("productName", "Product"),
                        ReportColumn("batchNo", "Batch"),
                        ReportColumn("currentStage", "Stage"),
                        ReportColumn("qty", "Plan", true),
                        ReportColumn("completedQty", "OK", true),
                        ReportColumn("rejectedQty", "Rej", true),
                        ReportColumn("pendingQty", "Pend", true),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Total PRCs", rows.size.toString()),
                        ReportSummaryMetric("Planned", fmt2(plan)),
                        ReportSummaryMetric("Completed", fmt2(comp), "Yield: ${fmt2(safeDiv(comp * 100.0, plan))}%"),
                        ReportSummaryMetric("Rejected", fmt2(rej))
                    )
                )
            }

            "rpt:production:outsource_register" -> {
                val rows = mutableListOf<ReportTableRow>()
                var totCh = 0.0
                var totOk = 0.0
                var totRej = 0.0
                var totVal = 0.0
                outsourceChallans.forEach { c ->
                    if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(c.vendorName, filters.partyName)) return@forEach
                    if (!matchesFilter(c.productName, filters.itemName)) return@forEach
                    if (!matchesFilter(c.processName, filters.processName)) return@forEach
                    if (!matchesStatusFilter(c.status, filters.statusFilter)) return@forEach
                    if (!matchesSearch(listOf(c.challanNo, c.vendorName, c.prcNo, c.productName, c.processName, c.batchNo), filters.search)) return@forEach
                    totCh += c.challanQty
                    totOk += c.okQty
                    totRej += c.rejQty
                    val v = c.challanQty * c.rate
                    totVal += v
                    rows.add(
                        ReportTableRow(
                            id = c.id,
                            statusCellKey = "status",
                            cells = mapOf(
                                "challanNo" to c.challanNo,
                                "challanDate" to c.challanDate,
                                "vendorName" to c.vendorName,
                                "prcNo" to c.prcNo,
                                "productName" to c.productName,
                                "processName" to c.processName,
                                "challanQty" to fmt2(c.challanQty),
                                "okQty" to fmt2(c.okQty),
                                "rejQty" to fmt2(c.rejQty),
                                "wpReturnQty" to fmt2(c.wpReturnQty),
                                "pendingQty" to fmt2(c.pendingQty),
                                "rate" to fmt2(c.rate),
                                "processValue" to fmt2(v),
                                "status" to c.status
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Outsource Jobwork Register",
                    subtitle = "Vendor challan inward/outward, rejection & jobwork value",
                    columns = listOf(
                        ReportColumn("challanNo", "Challan"),
                        ReportColumn("challanDate", "Date"),
                        ReportColumn("vendorName", "Vendor"),
                        ReportColumn("prcNo", "PRC No"),
                        ReportColumn("productName", "Product"),
                        ReportColumn("processName", "Process"),
                        ReportColumn("challanQty", "Sent", true),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("wpReturnQty", "WP Ret", true),
                        ReportColumn("pendingQty", "Pend", true),
                        ReportColumn("rate", "Rate", true),
                        ReportColumn("processValue", "Value", true),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Challans", rows.size.toString()),
                        ReportSummaryMetric("Dispatched", fmt2(totCh)),
                        ReportSummaryMetric("OK / Rej", "${fmt2(totOk)} / ${fmt2(totRej)}"),
                        ReportSummaryMetric("Job Value", "INR ${fmt0(totVal)}")
                    )
                )
            }

            "rpt:production:stage_wise_production" -> {
                data class StageAcc(val stage: String, var ok: Double = 0.0, var rej: Double = 0.0, var pend: Double = 0.0, var count: Int = 0)
                val map = linkedMapOf<String, StageAcc>()
                prcs.forEach { p ->
                    if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(p.productName, filters.itemName)) return@forEach
                    if (!matchesFilter(p.currentStage, filters.processName)) return@forEach
                    val st = p.currentStage.ifBlank { "Unassigned" }
                    val cur = map.getOrPut(st) { StageAcc(st) }
                    cur.count++
                    cur.pend += (p.qty - p.completedQty - p.rejectedQty).coerceAtLeast(0.0)
                }
                processLogs.forEach { l ->
                    if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(l.productName, filters.itemName)) return@forEach
                    if (!matchesFilter(l.stageName, filters.processName)) return@forEach
                    val st = l.stageName.ifBlank { "Unassigned" }
                    val cur = map.getOrPut(st) { StageAcc(st) }
                    cur.ok += l.acceptedQty
                    cur.rej += l.rejectedQty
                }
                val rows = map.values.mapNotNull { s ->
                    if (!matchesSearch(listOf(s.stage), filters.search)) null
                    else {
                        val tot = s.ok + s.rej
                        ReportTableRow(
                            id = s.stage,
                            cells = mapOf(
                                "stage" to s.stage,
                                "activePrcs" to s.count.toString(),
                                "okQty" to fmt2(s.ok),
                                "rejQty" to fmt2(s.rej),
                                "pendingQty" to fmt2(s.pend),
                                "rejPct" to "${fmt2(safeDiv(s.rej * 100.0, tot))}%",
                                "yieldPct" to "${fmt2(safeDiv(s.ok * 100.0, tot))}%"
                            )
                        )
                    }
                }
                val okSum = map.values.sumOf { it.ok }
                val rejSum = map.values.sumOf { it.rej }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Stage Wise Production Summary",
                    subtitle = "Stage throughput, pending WIP (net of OK & Rej) & yield %",
                    columns = listOf(
                        ReportColumn("stage", "Process Stage"),
                        ReportColumn("activePrcs", "PRCs", true),
                        ReportColumn("okQty", "OK Qty", true),
                        ReportColumn("rejQty", "Rej Qty", true),
                        ReportColumn("pendingQty", "WIP Pend", true),
                        ReportColumn("rejPct", "Rej %", true),
                        ReportColumn("yieldPct", "Yield %", true)
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Stages", rows.size.toString()),
                        ReportSummaryMetric("Total OK", fmt2(okSum)),
                        ReportSummaryMetric("Total Rej", fmt2(rejSum)),
                        ReportSummaryMetric("Yield %", "${fmt2(safeDiv(okSum * 100.0, okSum + rejSum))}%")
                    )
                )
            }

            "rpt:production:production_analysis" -> {
                data class ProdAcc(val product: String, val route: String, var prcs: Int = 0, var plan: Double = 0.0, var comp: Double = 0.0, var rej: Double = 0.0, var orderVal: Double = 0.0)
                val map = linkedMapOf<String, ProdAcc>()
                prcs.forEach { p ->
                    if (!inDateRange(p.prcDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(p.productName, filters.itemName)) return@forEach
                    val k = p.productName.ifBlank { "Unknown" }
                    val cur = map.getOrPut(k) { ProdAcc(k, p.mfgRoute.ifBlank { "REGULAR" }) }
                    cur.prcs++
                    cur.plan += p.qty
                    cur.comp += p.completedQty
                    cur.rej += p.rejectedQty
                    cur.orderVal += p.orderValue
                }
                val rows = map.values.mapNotNull { v ->
                    if (!matchesSearch(listOf(v.product, v.route), filters.search)) null
                    else {
                        val wip = (v.plan - v.comp - v.rej).coerceAtLeast(0.0)
                        ReportTableRow(
                            id = v.product,
                            cells = mapOf(
                                "productName" to v.product,
                                "route" to v.route,
                                "prcCount" to v.prcs.toString(),
                                "planned" to fmt2(v.plan),
                                "completed" to fmt2(v.comp),
                                "rejected" to fmt2(v.rej),
                                "wip" to fmt2(wip),
                                "completionPct" to "${fmt2(safeDiv(v.comp * 100.0, v.plan))}%",
                                "orderVal" to fmt2(v.orderVal)
                            )
                        )
                    }
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Production Analysis by Product",
                    subtitle = "Planned vs completed vs WIP yield across valve SKUs",
                    columns = listOf(
                        ReportColumn("productName", "Product"),
                        ReportColumn("route", "Route"),
                        ReportColumn("prcCount", "PRCs", true),
                        ReportColumn("planned", "Plan", true),
                        ReportColumn("completed", "Done", true),
                        ReportColumn("rejected", "Rej", true),
                        ReportColumn("wip", "WIP", true),
                        ReportColumn("completionPct", "Done %", true),
                        ReportColumn("orderVal", "Value", true)
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("SKUs", rows.size.toString()),
                        ReportSummaryMetric("Planned", fmt2(map.values.sumOf { it.plan })),
                        ReportSummaryMetric("Completed", fmt2(map.values.sumOf { it.comp })),
                        ReportSummaryMetric("Value", "INR ${fmt0(map.values.sumOf { it.orderVal })}")
                    )
                )
            }

            "rpt:production:production_log_sheet" -> {
                val rows = mutableListOf<ReportTableRow>()
                var okSum = 0.0
                var rejSum = 0.0
                processLogs.forEach { l ->
                    if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(l.productName, filters.itemName)) return@forEach
                    if (!matchesFilter(l.machineName, filters.machineName)) return@forEach
                    if (!matchesFilter(l.operatorName, filters.operatorName)) return@forEach
                    if (!matchesFilter(l.stageName, filters.processName)) return@forEach
                    if (!matchesSearch(listOf(l.prcNo, l.productName, l.stageName, l.operatorName, l.machineName, l.reasonText, l.remark), filters.search)) return@forEach
                    okSum += l.acceptedQty
                    rejSum += l.rejectedQty
                    rows.add(
                        ReportTableRow(
                            id = l.id,
                            statusCellKey = "actionType",
                            cells = mapOf(
                                "logDate" to l.logDate,
                                "prcNo" to l.prcNo,
                                "productName" to l.productName,
                                "stageName" to l.stageName,
                                "shiftName" to l.shiftName.ifBlank { "Day" },
                                "machineName" to l.machineName.ifBlank { "-" },
                                "operatorName" to l.operatorName.ifBlank { "-" },
                                "okQty" to fmt2(l.acceptedQty),
                                "rejQty" to fmt2(l.rejectedQty),
                                "pendQty" to fmt2(l.pendingQty),
                                "actionType" to l.actionType,
                                "reason" to l.reasonText.ifBlank { l.remark.ifBlank { "-" } }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Production Log Sheet",
                    subtitle = "Operator, machine & shift daily production entries",
                    columns = listOf(
                        ReportColumn("logDate", "Date"),
                        ReportColumn("prcNo", "PRC No"),
                        ReportColumn("productName", "Product"),
                        ReportColumn("stageName", "Stage"),
                        ReportColumn("shiftName", "Shift"),
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("operatorName", "Operator"),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("pendQty", "Pend", true),
                        ReportColumn("actionType", "Action"),
                        ReportColumn("reason", "Reason")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Log Entries", rows.size.toString()),
                        ReportSummaryMetric("Total OK", fmt2(okSum)),
                        ReportSummaryMetric("Total Rej", fmt2(rejSum)),
                        ReportSummaryMetric("Yield %", "${fmt2(safeDiv(okSum * 100.0, okSum + rejSum))}%")
                    )
                )
            }

            "rpt:production:down_time_report" -> {
                val rows = mutableListOf<ReportTableRow>()
                var totalMin = 0
                machineDowntimes.filter { GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" }.forEach { r ->
                    if (!inDateRange(r.logDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(r.machineName, filters.machineName)) return@forEach
                    val reason = r.idleReason.ifBlank { r.rootCause.ifBlank { r.category } }
                    if (filters.reasonName.isNotBlank() && !reason.contains(filters.reasonName, ignoreCase = true)) return@forEach
                    if (!matchesSearch(listOf(r.logNo, r.machineName, r.department, r.category, reason, r.prcNo), filters.search)) return@forEach
                    totalMin += r.downtimeMinutes
                    rows.add(
                        ReportTableRow(
                            id = r.id,
                            statusCellKey = "status",
                            cells = mapOf(
                                "logNo" to r.logNo,
                                "logDate" to r.logDate,
                                "machineName" to r.machineName,
                                "department" to r.department.ifBlank { "Production" },
                                "category" to r.category,
                                "idleReason" to reason.ifBlank { "-" },
                                "startTime" to r.startTime.ifBlank { "-" },
                                "endTime" to r.endTime.ifBlank { "-" },
                                "downMins" to fmt0(r.downtimeMinutes.toDouble()),
                                "downHrs" to fmt2(r.downtimeMinutes / 60.0),
                                "prcNo" to r.prcNo.ifBlank { "-" },
                                "status" to r.status
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Machine Down Time Report",
                    subtitle = "Shop-floor breakdown & idle stoppage duration log",
                    columns = listOf(
                        ReportColumn("logNo", "Log No"),
                        ReportColumn("logDate", "Date"),
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("department", "Dept"),
                        ReportColumn("category", "Category"),
                        ReportColumn("idleReason", "Idle / Breakdown Reason"),
                        ReportColumn("startTime", "Start"),
                        ReportColumn("endTime", "End"),
                        ReportColumn("downMins", "Mins", true),
                        ReportColumn("downHrs", "Hours", true),
                        ReportColumn("prcNo", "PRC No"),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Events", rows.size.toString()),
                        ReportSummaryMetric("Downtime Mins", fmt0(totalMin.toDouble())),
                        ReportSummaryMetric("Downtime Hrs", "${fmt2(totalMin / 60.0)} hrs"),
                        ReportSummaryMetric("Avg Duration", "${fmt2(safeDiv(totalMin.toDouble(), rows.size.toDouble()))} min")
                    )
                )
            }

            "rpt:production:oee_register" -> {
                val machines = configMasters.filter { it.masterType == "MACHINE" }
                val shiftMinsByName = configMasters
                    .filter { it.masterType == "SHIFT" && !it.status.trim().equals("INACTIVE", true) && it.numericC > 0.0 }
                    .associate { it.name.trim().lowercase(Locale.ROOT) to it.numericC }
                val machineTargetByName = machines
                    .filter { it.numericB > 0.0 && it.name.isNotBlank() }
                    .associate { it.name.trim().lowercase(Locale.ROOT) to it.numericB }

                val names = linkedSetOf<String>()
                machines.forEach { if (it.name.isNotBlank()) names.add(it.name) }
                processLogs.forEach { if (it.machineName.isNotBlank()) names.add(it.machineName) }
                machineDowntimes.forEach { if (it.machineName.isNotBlank()) names.add(it.machineName) }

                val rows = mutableListOf<ReportTableRow>()
                var oeeAccum = 0.0
                names.forEach { mName ->
                    if (!matchesFilter(mName, filters.machineName)) return@forEach
                    val mLogs = processLogs.filter {
                        it.machineName.trim().equals(mName.trim(), ignoreCase = true) &&
                            inDateRange(it.logDate, filters.dateFrom, filters.dateTo) &&
                            matchesFilter(it.operatorName, filters.operatorName)
                    }
                    val mDowns = machineDowntimes.filter {
                        GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" &&
                            it.machineName.trim().equals(mName.trim(), ignoreCase = true) &&
                            inDateRange(it.logDate, filters.dateFrom, filters.dateTo)
                    }
                    if (mLogs.isEmpty() && mDowns.isEmpty() && filters.machineName.isBlank()) return@forEach
                    if (!matchesSearch(listOf(mName), filters.search)) return@forEach

                    val uniqueShifts = linkedMapOf<String, Double>()
                    mLogs.forEach { l ->
                        val shiftName = l.shiftName.ifBlank { "DAY" }
                        val shiftKey = "${l.logDate.trim()}|${shiftName.trim().uppercase(Locale.ROOT)}"
                        if (!uniqueShifts.containsKey(shiftKey)) {
                            uniqueShifts[shiftKey] = shiftMinsByName[shiftName.trim().lowercase(Locale.ROOT)] ?: 480.0
                        }
                    }
                    val shiftRuns = max(1, uniqueShifts.size.takeIf { it > 0 } ?: mDowns.size.coerceAtLeast(1))
                    val shiftMins = if (uniqueShifts.isNotEmpty()) uniqueShifts.values.sum() else shiftRuns * 480.0

                    val downMins = mDowns.sumOf { it.downtimeMinutes }.toDouble()
                    val runMins = (shiftMins - downMins).coerceAtLeast(0.0)
                    val avail = min(100.0, safeDiv(runMins * 100.0, shiftMins, 100.0))

                    val okQty = mLogs.sumOf { it.acceptedQty }
                    val rejQty = mLogs.sumOf { it.rejectedQty }
                    val totalProd = okQty + rejQty
                    val targetPerShift = machineTargetByName[mName.trim().lowercase(Locale.ROOT)] ?: 25.0
                    val targetOutput = max(1.0, shiftRuns * targetPerShift)
                    val perf = if (totalProd > 0.0) min(100.0, safeDiv(totalProd * 100.0, targetOutput, 0.0)) else 0.0
                    val qual = if (totalProd > 0.0) safeDiv(okQty * 100.0, totalProd, 100.0) else 100.0
                    val oee = (avail * perf * qual) / 10000.0
                    oeeAccum += oee

                    rows.add(
                        ReportTableRow(
                            id = mName,
                            statusCellKey = "grade",
                            cells = mapOf(
                                "machineName" to mName,
                                "logCount" to "${mLogs.size} ($shiftRuns sh)",
                                "downMins" to fmt0(downMins),
                                "okQty" to fmt2(okQty),
                                "rejQty" to fmt2(rejQty),
                                "availabilityPct" to "${fmt2(avail)}%",
                                "performancePct" to "${fmt2(perf)}%",
                                "qualityPct" to "${fmt2(qual)}%",
                                "oeePct" to "${fmt2(oee)}%",
                                "grade" to when {
                                    oee >= 80.0 -> "OK"
                                    oee >= 60.0 -> "WARNING"
                                    else -> "CRITICAL"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Overall Equipment Effectiveness (OEE)",
                    subtitle = "Availability x Performance x Quality using Shift Master durations & Machine targets",
                    columns = listOf(
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("logCount", "Logs (Shifts)", true),
                        ReportColumn("downMins", "Down Min", true),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("availabilityPct", "Avail %", true),
                        ReportColumn("performancePct", "Perf %", true),
                        ReportColumn("qualityPct", "Qual %", true),
                        ReportColumn("oeePct", "OEE %", true),
                        ReportColumn("grade", "Band")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Machines", rows.size.toString()),
                        ReportSummaryMetric("Plant Avg OEE", "${fmt2(safeDiv(oeeAccum, rows.size.toDouble()))}%"),
                        ReportSummaryMetric("World Class", rows.count { it.cells["grade"] == "OK" }.toString()),
                        ReportSummaryMetric("Needs Care", rows.count { it.cells["grade"] == "CRITICAL" }.toString())
                    )
                )
            }

            // ==================== 4. QUALITY (6) ====================
            "rpt:quality:supplier_rating" -> {
                val rows = mutableListOf<ReportTableRow>()
                var totIn = 0.0
                var totAcc = 0.0
                qcRecords.filter { GvplQualityCatalog.effectiveModule(it) in listOf("INWARD_QC", "VENDOR_INSPECTION", "TP_QC") }.forEach { q ->
                    if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(q.partyName, filters.partyName)) return@forEach
                    if (!matchesSearch(listOf(q.reportNo, q.partyName, q.productName, q.refDocNo, q.result), filters.search)) return@forEach
                    totIn += q.inspectedQty
                    totAcc += q.acceptedQty
                    val qPct = safeDiv(q.acceptedQty * 100.0, if (q.inspectedQty > 0.0) q.inspectedQty else q.acceptedQty + q.rejectedQty, 100.0)
                    rows.add(
                        ReportTableRow(
                            id = q.id,
                            statusCellKey = "result",
                            cells = mapOf(
                                "partyName" to q.partyName.ifBlank { "-" },
                                "reportNo" to q.reportNo,
                                "date" to q.inspectionDate,
                                "refDocNo" to q.refDocNo.ifBlank { "-" },
                                "itemName" to q.productName,
                                "inspectedQty" to fmt2(q.inspectedQty),
                                "acceptedQty" to fmt2(q.acceptedQty),
                                "rejectedQty" to fmt2(q.rejectedQty),
                                "qualityPct" to "${fmt2(qPct)}%",
                                "result" to q.result
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Supplier Rating Detailed Lots",
                    subtitle = "Lot-by-lot Inward QC inspection & acceptance %",
                    columns = listOf(
                        ReportColumn("partyName", "Supplier"),
                        ReportColumn("reportNo", "QC Report"),
                        ReportColumn("date", "Date"),
                        ReportColumn("refDocNo", "GRN/Challan"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("inspectedQty", "Insp", true),
                        ReportColumn("acceptedQty", "Accept", true),
                        ReportColumn("rejectedQty", "Rej", true),
                        ReportColumn("qualityPct", "Qual %", true),
                        ReportColumn("result", "Result")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("QC Lots", rows.size.toString()),
                        ReportSummaryMetric("Inspected", fmt2(totIn)),
                        ReportSummaryMetric("Accepted", fmt2(totAcc)),
                        ReportSummaryMetric("Quality %", "${fmt2(safeDiv(totAcc * 100.0, totIn))}%")
                    )
                )
            }

            "rpt:quality:supplier_rating_summary" -> {
                val isJobwork = filters.ratingScope == "JOBWORK"
                data class RatingAcc(val party: String, var lots: Int = 0, var onTime: Int = 0, var qty: Double = 0.0, var ok: Double = 0.0, var rej: Double = 0.0)
                val map = linkedMapOf<String, RatingAcc>()
                val todayMs = todayStartEpoch()

                if (isJobwork) {
                    val returnEpochByChallan = mutableMapOf<String, Long>()
                    qcRecords.forEach { q ->
                        val ref = q.refDocNo.trim().uppercase(Locale.ROOT)
                        val ep = parseDateToEpoch(q.inspectionDate)
                        if (ref.isNotEmpty() && ep != null) {
                            val prev = returnEpochByChallan[ref]
                            if (prev == null || ep > prev) returnEpochByChallan[ref] = ep
                        }
                    }
                    storeTxns.filter { it.txnType == "GRN" }.forEach { g ->
                        val ref = g.poNo.trim().uppercase(Locale.ROOT)
                        val ep = parseDateToEpoch(g.txnDate)
                        if (ref.isNotEmpty() && ep != null) {
                            val prev = returnEpochByChallan[ref]
                            if (prev == null || ep > prev) returnEpochByChallan[ref] = ep
                        }
                    }
                    outsourceChallans.forEach { c ->
                        if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return@forEach
                        if (!matchesFilter(c.vendorName, filters.partyName)) return@forEach
                        val p = c.vendorName.trim().ifBlank { "Unknown Vendor" }
                        val cur = map.getOrPut(p) { RatingAcc(p) }
                        cur.lots++
                        val dueEpoch = parseDateToEpoch(c.deliveryDate)
                        val recEpoch = returnEpochByChallan[c.challanNo.trim().uppercase(Locale.ROOT)]
                        val isClosed = c.status == "COMPLETED" || c.pendingQty <= 0.0
                        val isOnTime = when {
                            dueEpoch != null && recEpoch != null -> recEpoch <= dueEpoch + 86_399_999L
                            dueEpoch != null -> isClosed || todayMs <= dueEpoch
                            else -> isClosed
                        }
                        if (isOnTime) cur.onTime++
                        cur.qty += c.challanQty
                        cur.ok += c.okQty
                        cur.rej += c.rejQty
                    }
                } else {
                    val grnMaxEpochByPo = mutableMapOf<String, Long>()
                    storeTxns.filter { it.txnType == "GRN" }.forEach { g ->
                        val ep = parseDateToEpoch(g.txnDate) ?: return@forEach
                        val poKeys = linkedSetOf<String>()
                        if (g.poNo.isNotBlank()) poKeys.add(g.poNo.trim().uppercase(Locale.ROOT))
                        StoreCatalog.parseStoreLineItems(g).forEach { ln ->
                            if (ln.poNo.isNotBlank()) poKeys.add(ln.poNo.trim().uppercase(Locale.ROOT))
                        }
                        poKeys.forEach { k ->
                            val prev = grnMaxEpochByPo[k]
                            if (prev == null || ep > prev) grnMaxEpochByPo[k] = ep
                        }
                    }
                    purchaseDocs.filter { it.docType == "PO" }.forEach { po ->
                        if (!inDateRange(po.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                        if (!matchesFilter(po.partyName, filters.partyName)) return@forEach
                        val p = po.partyName.trim().ifBlank { "Unknown Supplier" }
                        val cur = map.getOrPut(p) { RatingAcc(p) }
                        cur.lots++
                        val dueEpoch = parseDateToEpoch(po.deliveryDate)
                        val grnEpoch = grnMaxEpochByPo[po.docNo.trim().uppercase(Locale.ROOT)]
                        val isClosed = po.status == "COMPLETED" || po.pendingQty <= 0.0
                        val isOnTime = when {
                            dueEpoch != null && grnEpoch != null -> grnEpoch <= dueEpoch + 86_399_999L
                            dueEpoch != null -> isClosed || todayMs <= dueEpoch
                            else -> isClosed
                        }
                        if (isOnTime) cur.onTime++
                    }
                    qcRecords.filter { GvplQualityCatalog.effectiveModule(it) == "INWARD_QC" }.forEach { q ->
                        if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return@forEach
                        if (!matchesFilter(q.partyName, filters.partyName)) return@forEach
                        val p = q.partyName.trim().ifBlank { "Unknown Supplier" }
                        val cur = map.getOrPut(p) { RatingAcc(p) }
                        if (cur.lots == 0) cur.lots = 1
                        cur.qty += q.inspectedQty
                        cur.ok += q.acceptedQty
                        cur.rej += q.rejectedQty
                    }
                }
                val rows = mutableListOf<ReportTableRow>()
                var scoreAccum = 0.0
                map.values.forEach { s ->
                    if (!matchesSearch(listOf(s.party), filters.search)) return@forEach
                    val delPct = safeDiv(s.onTime * 100.0, s.lots.toDouble(), 100.0)
                    val qDen = if (s.qty > 0.0) s.qty else (s.ok + s.rej)
                    val qPct = if (qDen > 0.0) safeDiv(s.ok * 100.0, qDen, 100.0) else 100.0
                    val overall = delPct * 0.4 + qPct * 0.6
                    scoreAccum += overall
                    val grade = when {
                        overall >= 90.0 -> "Grade A"
                        overall >= 75.0 -> "Grade B"
                        overall >= 60.0 -> "Grade C"
                        else -> "Grade D"
                    }
                    rows.add(
                        ReportTableRow(
                            id = s.party,
                            statusCellKey = "status",
                            cells = mapOf(
                                "partyName" to s.party,
                                "scope" to if (isJobwork) "Jobwork" else "Purchase",
                                "lots" to s.lots.toString(),
                                "totalQty" to fmt2(s.qty),
                                "okQty" to fmt2(s.ok),
                                "rejQty" to fmt2(s.rej),
                                "deliveryPct" to "${fmt2(delPct)}%",
                                "qualityPct" to "${fmt2(qPct)}%",
                                "overallPct" to "${fmt2(overall)}%",
                                "grade" to grade,
                                "status" to when {
                                    overall >= 85.0 -> "OK"
                                    overall >= 70.0 -> "WARNING"
                                    else -> "CRITICAL"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Supplier Rating Summary (${if (isJobwork) "Jobwork" else "Purchase"})",
                    subtitle = "Weighted scorecard: 40% On-Time Delivery vs PO/Challan Due Date + 60% Quality",
                    columns = listOf(
                        ReportColumn("partyName", if (isJobwork) "Vendor" else "Supplier"),
                        ReportColumn("scope", "Scope"),
                        ReportColumn("lots", "Lots", true),
                        ReportColumn("totalQty", "Recv Qty", true),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("deliveryPct", "Deliv 40%", true),
                        ReportColumn("qualityPct", "Qual 60%", true),
                        ReportColumn("overallPct", "Score", true),
                        ReportColumn("grade", "Grade"),
                        ReportColumn("status", "Band")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric(if (isJobwork) "Vendors" else "Suppliers", rows.size.toString()),
                        ReportSummaryMetric("Avg Score", "${fmt2(safeDiv(scoreAccum, rows.size.toDouble()))}%"),
                        ReportSummaryMetric("Grade A", rows.count { it.cells["grade"] == "Grade A" }.toString()),
                        ReportSummaryMetric("Needs CAPA", rows.count { it.cells["status"] == "CRITICAL" }.toString())
                    )
                )
            }

            "rpt:quality:vendor_rating" -> {
                data class VAcc(val vendor: String, var challans: Int = 0, var done: Int = 0, var qty: Double = 0.0, var ok: Double = 0.0, var rej: Double = 0.0, var wpRet: Double = 0.0)
                val map = linkedMapOf<String, VAcc>()
                outsourceChallans.forEach { c ->
                    if (!inDateRange(c.challanDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(c.vendorName, filters.partyName)) return@forEach
                    val v = c.vendorName.trim().ifBlank { "Unknown Vendor" }
                    val cur = map.getOrPut(v) { VAcc(v) }
                    cur.challans++
                    if (c.status == "COMPLETED" || c.pendingQty <= 0.0) cur.done++
                    cur.qty += c.challanQty
                    cur.ok += c.okQty
                    cur.rej += c.rejQty
                    cur.wpRet += c.wpReturnQty
                }
                val rows = mutableListOf<ReportTableRow>()
                var scoreSum = 0.0
                map.values.forEach { v ->
                    if (!matchesSearch(listOf(v.vendor), filters.search)) return@forEach
                    val delPct = safeDiv(v.done * 100.0, v.challans.toDouble(), 0.0)
                    val qDen = if (v.ok + v.rej > 0.0) (v.ok + v.rej) else v.qty
                    val qPct = safeDiv(v.ok * 100.0, qDen, 100.0)
                    val overall = delPct * 0.4 + qPct * 0.6
                    scoreSum += overall
                    rows.add(
                        ReportTableRow(
                            id = v.vendor,
                            statusCellKey = "status",
                            cells = mapOf(
                                "vendorName" to v.vendor,
                                "challans" to v.challans.toString(),
                                "challanQty" to fmt2(v.qty),
                                "okQty" to fmt2(v.ok),
                                "rejQty" to fmt2(v.rej),
                                "wpRetQty" to fmt2(v.wpRet),
                                "deliveryPct" to "${fmt2(delPct)}%",
                                "qualityPct" to "${fmt2(qPct)}%",
                                "overallPct" to "${fmt2(overall)}%",
                                "status" to when {
                                    overall >= 85.0 -> "OK"
                                    overall >= 70.0 -> "WARNING"
                                    else -> "CRITICAL"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Outsource Vendor Rating",
                    subtitle = "Safe-division jobwork vendor scorecard",
                    columns = listOf(
                        ReportColumn("vendorName", "Vendor"),
                        ReportColumn("challans", "Challans", true),
                        ReportColumn("challanQty", "Sent", true),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("wpRetQty", "WP Ret", true),
                        ReportColumn("deliveryPct", "Deliv %", true),
                        ReportColumn("qualityPct", "Qual %", true),
                        ReportColumn("overallPct", "Overall %", true),
                        ReportColumn("status", "Rating")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Vendors", rows.size.toString()),
                        ReportSummaryMetric("Avg Score", "${fmt2(safeDiv(scoreSum, rows.size.toDouble()))}%"),
                        ReportSummaryMetric("Jobwork OK", fmt2(map.values.sumOf { it.ok })),
                        ReportSummaryMetric("Vendor Rej", fmt2(map.values.sumOf { it.rej }))
                    )
                )
            }

            "rpt:quality:rejection_monitoring" -> {
                val rows = mutableListOf<ReportTableRow>()
                var totRej = 0.0
                var totOk = 0.0
                qcRecords.forEach { q ->
                    val mod = GvplQualityCatalog.effectiveModule(q)
                    if (mod in listOf("GAUGE_STOCK", "QC_CHALLAN")) return@forEach
                    if (q.rejectedQty <= 0.0 && q.result !in listOf("FAIL", "HOLD")) return@forEach
                    if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(q.productName, filters.itemName)) return@forEach
                    val d = GvplQualityCatalog.parseDetails(q.detailsJson)
                    val reason = d.rejectReason.ifBlank { q.remarks.ifBlank { q.testMethod.ifBlank { "-" } } }
                    if (filters.reasonName.isNotBlank() && !reason.contains(filters.reasonName, ignoreCase = true)) return@forEach
                    if (!matchesSearch(listOf(q.reportNo, q.prcNo, q.productName, q.partyName, reason, mod), filters.search)) return@forEach
                    totRej += q.rejectedQty
                    totOk += q.acceptedQty
                    val denom = if (q.inspectedQty > 0.0) q.inspectedQty else (q.acceptedQty + q.rejectedQty)
                    rows.add(
                        ReportTableRow(
                            id = "qc_${q.id}",
                            statusCellKey = "result",
                            cells = mapOf(
                                "source" to mod.replace("_", " "),
                                "docNo" to q.reportNo,
                                "date" to q.inspectionDate,
                                "prcNo" to q.prcNo.ifBlank { q.refDocNo.ifBlank { "-" } },
                                "itemName" to q.productName,
                                "okQty" to fmt2(q.acceptedQty),
                                "rejQty" to fmt2(q.rejectedQty),
                                "rejPct" to "${fmt2(safeDiv(q.rejectedQty * 100.0, denom))}%",
                                "decision" to q.decision.ifBlank { "-" },
                                "reason" to reason,
                                "result" to q.result
                            )
                        )
                    )
                }
                processLogs.filter { it.rejectedQty > 0.0 }.forEach { l ->
                    if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(l.productName, filters.itemName)) return@forEach
                    val reason = l.reasonText.ifBlank { l.remark.ifBlank { "Shop Floor Defect" } }
                    if (filters.reasonName.isNotBlank() && !reason.contains(filters.reasonName, ignoreCase = true)) return@forEach
                    if (!matchesSearch(listOf(l.prcNo, l.productName, l.stageName, reason, l.operatorName), filters.search)) return@forEach
                    totRej += l.rejectedQty
                    totOk += l.acceptedQty
                    rows.add(
                        ReportTableRow(
                            id = "plog_${l.id}",
                            statusCellKey = "result",
                            cells = mapOf(
                                "source" to "SHOP (${l.stageName})",
                                "docNo" to l.prcNo,
                                "date" to l.logDate,
                                "prcNo" to l.prcNo,
                                "itemName" to l.productName,
                                "okQty" to fmt2(l.acceptedQty),
                                "rejQty" to fmt2(l.rejectedQty),
                                "rejPct" to "${fmt2(safeDiv(l.rejectedQty * 100.0, l.acceptedQty + l.rejectedQty))}%",
                                "decision" to l.actionType,
                                "reason" to reason,
                                "result" to "FAIL"
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Rejection Monitoring Register",
                    subtitle = "Consolidated Inward QC, In-Process, Final & Shop Floor rejections",
                    columns = listOf(
                        ReportColumn("source", "Source"),
                        ReportColumn("docNo", "Report/PRC"),
                        ReportColumn("date", "Date"),
                        ReportColumn("prcNo", "Ref"),
                        ReportColumn("itemName", "Item"),
                        ReportColumn("okQty", "OK", true),
                        ReportColumn("rejQty", "Rej", true),
                        ReportColumn("rejPct", "Rej %", true),
                        ReportColumn("decision", "Decision"),
                        ReportColumn("reason", "Reason"),
                        ReportColumn("result", "Result")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Events", rows.size.toString()),
                        ReportSummaryMetric("Total Rej", fmt2(totRej)),
                        ReportSummaryMetric("Total OK", fmt2(totOk)),
                        ReportSummaryMetric("Defect Rate", "${fmt2(safeDiv(totRej * 100.0, totOk + totRej))}%")
                    )
                )
            }

            "rpt:quality:pareto_analysis_report" -> {
                val rMap = mutableMapOf<String, Double>()
                var okCnt = 0.0
                var reworkCnt = 0.0
                processLogs.forEach { l ->
                    if (!inDateRange(l.logDate, filters.dateFrom, filters.dateTo)) return@forEach
                    okCnt += l.acceptedQty
                    if (l.rejectedQty > 0.0) {
                        val rsn = l.reasonText.ifBlank { l.reasonCode.ifBlank { "Unspecified Defect" } }.trim()
                        if (filters.reasonName.isBlank() || rsn.contains(filters.reasonName, ignoreCase = true)) {
                            rMap[rsn] = (rMap[rsn] ?: 0.0) + l.rejectedQty
                        }
                    }
                }
                qcRecords.forEach { q ->
                    if (!inDateRange(q.inspectionDate, filters.dateFrom, filters.dateTo)) return@forEach
                    okCnt += q.acceptedQty
                    if (q.rejectedQty > 0.0) {
                        if (q.decision.contains("rework", ignoreCase = true)) reworkCnt += q.rejectedQty
                        val d = GvplQualityCatalog.parseDetails(q.detailsJson)
                        val rsn = d.rejectReason.ifBlank { q.remarks.ifBlank { q.testMethod.ifBlank { "QC Non-Conformance" } } }.trim()
                        if (filters.reasonName.isBlank() || rsn.contains(filters.reasonName, ignoreCase = true)) {
                            rMap[rsn] = (rMap[rsn] ?: 0.0) + q.rejectedQty
                        }
                    }
                }
                val sorted = rMap.entries.sortedByDescending { it.value }
                val totalDefects = sorted.sumOf { it.value }
                var cum = 0.0
                val bars = mutableListOf<ParetoBarItem>()
                val rows = mutableListOf<ReportTableRow>()
                sorted.forEachIndexed { idx, entry ->
                    if (!matchesSearch(listOf(entry.key), filters.search)) return@forEachIndexed
                    val pct = safeDiv(entry.value * 100.0, totalDefects)
                    cum += pct
                    val vital = cum <= 80.5 || idx == 0
                    bars.add(ParetoBarItem(entry.key, entry.value, pct, min(100.0, cum), vital))
                    rows.add(
                        ReportTableRow(
                            id = "pareto_$idx",
                            statusCellKey = "category",
                            cells = mapOf(
                                "rank" to "${idx + 1}",
                                "reason" to entry.key,
                                "defectQty" to fmt2(entry.value),
                                "sharePct" to "${fmt2(pct)}%",
                                "cumPct" to "${fmt2(min(100.0, cum))}%",
                                "category" to if (vital) "CRITICAL" else "OK"
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Pareto Analysis Report (80/20)",
                    subtitle = "Top root-cause defect drivers ranked by cumulative %",
                    columns = listOf(
                        ReportColumn("rank", "Rank", true),
                        ReportColumn("reason", "Defect Reason"),
                        ReportColumn("defectQty", "Qty", true),
                        ReportColumn("sharePct", "Share %", true),
                        ReportColumn("cumPct", "Cum %", true),
                        ReportColumn("category", "Vital 80%")
                    ),
                    rows = rows,
                    paretoBars = bars.take(12),
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Total Defects", fmt2(totalDefects)),
                        ReportSummaryMetric("Total OK", fmt2(okCnt)),
                        ReportSummaryMetric("Rework Qty", fmt2(reworkCnt)),
                        ReportSummaryMetric("Vital Reasons", bars.count { it.vital }.toString())
                    )
                )
            }

            "rpt:quality:cost_of_poor_quality" -> {
                val rateMap = latestPurchaseRateMap(items, ds.purchaseDocs, ds.storeTxns)
                data class CopqAcc(val part: String, var rejQty: Double = 0.0, var inhouseForg: Double = 0.0, var jwForg: Double = 0.0, var inhouseMach: Double = 0.0, var jwMach: Double = 0.0, var custRet: Double = 0.0)
                val map = linkedMapOf<String, CopqAcc>()
                var unpricedLots = 0
                fun unitCost(name: String): Double {
                    val r = rateMap[name.trim().lowercase(Locale.ROOT)] ?: 0.0
                    if (r <= 0.0) unpricedLots++
                    return r
                }

                processLogs.filter { it.rejectedQty > 0.0 && inDateRange(it.logDate, filters.dateFrom, filters.dateTo) }.forEach { l ->
                    if (!matchesFilter(l.productName, filters.itemName)) return@forEach
                    val acc = map.getOrPut(l.productName.ifBlank { "Unspecified" }) { CopqAcc(l.productName.ifBlank { "Unspecified" }) }
                    acc.rejQty += l.rejectedQty
                    val cost = l.rejectedQty * unitCost(l.productName)
                    if (l.stageName.contains("forg", true) || l.stageName.contains("heat", true)) acc.inhouseForg += cost else acc.inhouseMach += cost
                }
                outsourceChallans.filter { it.rejQty > 0.0 && inDateRange(it.challanDate, filters.dateFrom, filters.dateTo) }.forEach { c ->
                    if (!matchesFilter(c.productName, filters.itemName)) return@forEach
                    val acc = map.getOrPut(c.productName.ifBlank { "Unspecified" }) { CopqAcc(c.productName.ifBlank { "Unspecified" }) }
                    acc.rejQty += c.rejQty
                    val masterRate = rateMap[c.productName.trim().lowercase(Locale.ROOT)] ?: 0.0
                    val uc = max(masterRate, c.rate + c.materialPrice)
                    if (uc <= 0.0) unpricedLots++
                    val cost = c.rejQty * uc
                    if (c.processName.contains("forg", true) || c.processName.contains("cut", true)) acc.jwForg += cost else acc.jwMach += cost
                }
                qcRecords.filter { it.rejectedQty > 0.0 && inDateRange(it.inspectionDate, filters.dateFrom, filters.dateTo) }.forEach { q ->
                    if (!matchesFilter(q.productName, filters.itemName)) return@forEach
                    val acc = map.getOrPut(q.productName.ifBlank { "Unspecified" }) { CopqAcc(q.productName.ifBlank { "Unspecified" }) }
                    acc.rejQty += q.rejectedQty
                    val mod = GvplQualityCatalog.effectiveModule(q)
                    val d = GvplQualityCatalog.parseDetails(q.detailsJson)
                    val uc = if (d.price > 0.0) d.price else unitCost(q.productName)
                    val cost = q.rejectedQty * uc
                    when {
                        mod in listOf("PDI", "FINAL_INSPECTION", "HYDRO_NDT") || q.remarks.contains("customer return", ignoreCase = true) -> acc.custRet += cost
                        mod == "VENDOR_INSPECTION" || d.rejBelongsTo.contains("vendor", true) -> acc.jwMach += cost
                        else -> acc.inhouseMach += cost
                    }
                }
                val rows = mutableListOf<ReportTableRow>()
                var grand = 0.0
                var totIn = 0.0
                var totJw = 0.0
                var totCust = 0.0
                map.values.forEach { v ->
                    if (!matchesSearch(listOf(v.part), filters.search)) return@forEach
                    val tot = v.inhouseForg + v.jwForg + v.inhouseMach + v.jwMach + v.custRet
                    if (v.rejQty <= 0.0 && tot <= 0.0) return@forEach
                    grand += tot
                    totIn += v.inhouseForg + v.inhouseMach
                    totJw += v.jwForg + v.jwMach
                    totCust += v.custRet
                    rows.add(
                        ReportTableRow(
                            id = v.part,
                            cells = mapOf(
                                "partName" to v.part,
                                "rejQty" to fmt2(v.rejQty),
                                "inhouseForging" to fmt2(v.inhouseForg),
                                "jwForging" to fmt2(v.jwForg),
                                "inhouseMach" to fmt2(v.inhouseMach),
                                "jwMach" to fmt2(v.jwMach),
                                "custReturn" to fmt2(v.custRet),
                                "totalCost" to fmt2(tot)
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Cost Of Poor Quality (COPQ)",
                    subtitle = if (unpricedLots > 0) "Actual PO/GRN/Item Master rates ($unpricedLots unpriced lot(s) at INR 0)" else "Financial loss split across Forging, Machining, Jobwork & Customer",
                    columns = listOf(
                        ReportColumn("partName", "Part Name"),
                        ReportColumn("rejQty", "Rej Qty", true),
                        ReportColumn("inhouseForging", "Inh-Forging", true),
                        ReportColumn("jwForging", "JW-Forging", true),
                        ReportColumn("inhouseMach", "Inh-Mach", true),
                        ReportColumn("jwMach", "JW-Mach", true),
                        ReportColumn("custReturn", "Cust Ret", true),
                        ReportColumn("totalCost", "Total INR", true)
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Total COPQ", "INR ${fmt0(grand)}", if (unpricedLots > 0) "Unpriced: $unpricedLots" else ""),
                        ReportSummaryMetric("Inhouse Cost", "INR ${fmt0(totIn)}"),
                        ReportSummaryMetric("Jobwork Cost", "INR ${fmt0(totJw)}"),
                        ReportSummaryMetric("Customer Cost", "INR ${fmt0(totCust)}")
                    )
                )
            }

            // ==================== 5. MAINTENANCE (3) ====================
            "rpt:maintenance:machine_report" -> {
                val machines = configMasters.filter { it.masterType == "MACHINE" }
                val activities = configMasters.filter { it.masterType == "MAINTENANCE_ACTIVITY" || it.masterType == "PM_ACTIVITY" }
                val summaries = GvplMaintenanceCatalog.buildMachineReportSummaries(
                    machines = machines,
                    activities = activities,
                    allRecords = machineDowntimes,
                    dateFrom = filters.dateFrom,
                    dateTo = filters.dateTo
                )

                var periodDays = 30
                val fromEp = parseDateToEpoch(filters.dateFrom)
                val toEp = parseDateToEpoch(filters.dateTo)
                if (fromEp != null && toEp != null && toEp >= fromEp) {
                    periodDays = max(1, (((toEp - fromEp) / 86_400_000.0).roundToInt() + 1))
                } else if (filters.scopeByFy && ds.selectedFy.isNotBlank()) {
                    val b = FinancialYearHelper.getFyDateBounds(ds.selectedFy)
                    val fyStart = parseDateToEpoch(b.startIso)
                    val fyEnd = parseDateToEpoch(b.endIso)
                    val nowMs = System.currentTimeMillis()
                    if (fyStart != null && fyEnd != null) {
                        val refEnd = min(nowMs, fyEnd)
                        if (refEnd >= fyStart) {
                            periodDays = max(1, min(366, (((refEnd - fyStart) / 86_400_000.0).roundToInt() + 1)))
                        }
                    }
                }
                val periodMinutes = periodDays * 24.0 * 60.0

                val rows = mutableListOf<ReportTableRow>()
                var totalDownMins = 0
                var openBd = 0
                summaries.forEach { s ->
                    if (!matchesFilter(s.machineName, filters.machineName)) return@forEach
                    if (!matchesSearch(listOf(s.machineCode, s.machineName, s.processStage, s.nextDueDate), filters.search)) return@forEach
                    totalDownMins += s.totalDowntimeMinutes
                    openBd += s.openBreakdowns
                    val pmTotal = s.completedPmCount + s.duePmCount
                    val pmComp = if (pmTotal > 0) safeDiv(s.completedPmCount * 100.0, pmTotal.toDouble(), 100.0) else 100.0
                    val avail = (100.0 - safeDiv(s.totalDowntimeMinutes * 100.0, periodMinutes)).coerceIn(0.0, 100.0)
                    rows.add(
                        ReportTableRow(
                            id = s.machineCode + s.machineName,
                            statusCellKey = "status",
                            cells = mapOf(
                                "machineCode" to s.machineCode,
                                "machineName" to s.machineName,
                                "processStage" to s.processStage.ifBlank { "-" },
                                "pmRequired" to if (s.pmRequired) "YES" else "NO",
                                "openBreakdowns" to s.openBreakdowns.toString(),
                                "totalBreakdowns" to s.totalBreakdowns.toString(),
                                "downHrs" to fmt2(s.totalDowntimeMinutes / 60.0),
                                "completedPm" to s.completedPmCount.toString(),
                                "duePm" to s.duePmCount.toString(),
                                "pmCompliance" to "${fmt2(pmComp)}%",
                                "availability" to "${fmt2(avail)}%",
                                "nextDueDate" to s.nextDueDate,
                                "status" to when {
                                    s.openBreakdowns > 0 -> "CRITICAL"
                                    s.duePmCount > 0 -> "WARNING"
                                    else -> "OK"
                                }
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Machine Report",
                    subtitle = "Machine PM compliance, breakdowns & availability (${periodDays}d calendar window)",
                    columns = listOf(
                        ReportColumn("machineCode", "Code"),
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("processStage", "Process"),
                        ReportColumn("pmRequired", "PM Req"),
                        ReportColumn("openBreakdowns", "Open B/D", true),
                        ReportColumn("totalBreakdowns", "Total B/D", true),
                        ReportColumn("downHrs", "Down Hrs", true),
                        ReportColumn("completedPm", "PM Done", true),
                        ReportColumn("duePm", "PM Due", true),
                        ReportColumn("pmCompliance", "PM %", true),
                        ReportColumn("availability", "Avail %", true),
                        ReportColumn("nextDueDate", "Next Due"),
                        ReportColumn("status", "Health")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Machines", rows.size.toString()),
                        ReportSummaryMetric("Open B/D", openBd.toString()),
                        ReportSummaryMetric("Down Hrs", "${fmt2(totalDownMins / 60.0)} hrs"),
                        ReportSummaryMetric("Healthy", rows.count { it.cells["status"] == "OK" }.toString())
                    )
                )
            }

            "rpt:maintenance:maintenance_log_book" -> {
                val rows = mutableListOf<ReportTableRow>()
                var doneCnt = 0
                machineDowntimes.forEach { r ->
                    val recType = GvplMaintenanceCatalog.effectiveRecordType(r)
                    val dateStr = r.lastMaintenanceDate.ifBlank { r.scheduleDate.ifBlank { r.logDate } }
                    if (!inDateRange(dateStr, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(r.machineName, filters.machineName)) return@forEach
                    val stage = if (recType == "PM_PLAN") GvplMaintenanceCatalog.effectiveWorkflowStage(r) else r.status
                    if (!matchesStatusFilter(stage, filters.statusFilter)) return@forEach
                    if (!matchesSearch(listOf(r.logNo, r.machineName, r.activityName, r.assignedTo, r.vendorName, r.rootCause, r.actionTaken, stage), filters.search)) return@forEach
                    if (stage in listOf("COMPLETED", "RESOLVED")) doneCnt++
                    val spares = GvplMaintenanceCatalog.parseSpares(r.sparesJson)
                    rows.add(
                        ReportTableRow(
                            id = r.id,
                            statusCellKey = "stage",
                            cells = mapOf(
                                "logNo" to r.logNo,
                                "recType" to if (recType == "PM_PLAN") "Preventive PM" else "Breakdown",
                                "machineName" to r.machineName,
                                "activity" to r.activityName.ifBlank { r.idleReason.ifBlank { r.category } },
                                "frequency" to r.frequency.ifBlank { "-" },
                                "dueDate" to r.dueDate.ifBlank { "-" },
                                "completedDate" to dateStr.ifBlank { "-" },
                                "assignedTo" to r.assignedTo.ifBlank { r.reportedBy.ifBlank { r.vendorName.ifBlank { "-" } } },
                                "sparesCount" to if (spares.isNotEmpty()) spares.joinToString(", ") { "${it.itemName} (${it.qty})" } else "-",
                                "downMins" to fmt0(r.downtimeMinutes.toDouble()),
                                "stage" to stage
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Maintenance Log Book",
                    subtitle = "Preventive Maintenance & Breakdown service entries with spares",
                    columns = listOf(
                        ReportColumn("logNo", "Log No"),
                        ReportColumn("recType", "Type"),
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("activity", "Activity / Issue"),
                        ReportColumn("frequency", "Freq"),
                        ReportColumn("dueDate", "Due"),
                        ReportColumn("completedDate", "Done Date"),
                        ReportColumn("assignedTo", "Tech/Vendor"),
                        ReportColumn("sparesCount", "Spares"),
                        ReportColumn("downMins", "Mins", true),
                        ReportColumn("stage", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Entries", rows.size.toString()),
                        ReportSummaryMetric("Completed", doneCnt.toString()),
                        ReportSummaryMetric("PM Plans", rows.count { it.cells["recType"] == "Preventive PM" }.toString()),
                        ReportSummaryMetric("Breakdowns", rows.count { it.cells["recType"] == "Breakdown" }.toString())
                    )
                )
            }

            "rpt:maintenance:breakdown_maintenance_register" -> {
                fun eventEpoch(r: MachineDowntimeRecord): Long? {
                    val dt = GvplMaintenanceCatalog.parseMaintenanceDateTime(r.startTime)
                    if (dt != null && dt.hasDate) return dt.epochMs
                    return parseDateToEpoch(r.logDate)
                }
                val filteredBds = machineDowntimes
                    .filter { r ->
                        if (GvplMaintenanceCatalog.effectiveRecordType(r) != "BREAKDOWN") return@filter false
                        if (!inDateRange(r.logDate, filters.dateFrom, filters.dateTo)) return@filter false
                        if (!matchesFilter(r.machineName, filters.machineName)) return@filter false
                        if (!matchesStatusFilter(r.status, filters.statusFilter)) return@filter false
                        val reason = r.idleReason.ifBlank { r.rootCause.ifBlank { r.category } }
                        if (filters.reasonName.isNotBlank() && !reason.contains(filters.reasonName, ignoreCase = true)) return@filter false
                        if (!matchesSearch(listOf(r.logNo, r.machineName, reason, r.actionTaken, r.reportedBy, r.status), filters.search)) return@filter false
                        true
                    }
                    .sortedBy { eventEpoch(it) ?: 0L }

                val prevEpochByMachine = mutableMapOf<String, Long>()
                val rows = mutableListOf<ReportTableRow>()
                var totalTtrHrs = 0.0
                var tbfSum = 0.0
                var tbfCnt = 0
                filteredBds.forEach { r ->
                    val mKey = r.machineName.trim().lowercase(Locale.ROOT)
                    val curEp = eventEpoch(r)
                    val prevEp = prevEpochByMachine[mKey]
                    val tbfHrs = if (curEp != null && prevEp != null && curEp >= prevEp) (curEp - prevEp) / 3_600_000.0 else null
                    if (curEp != null) prevEpochByMachine[mKey] = curEp

                    val reason = r.idleReason.ifBlank { r.rootCause.ifBlank { r.category } }
                    val ttrHrs = r.downtimeMinutes / 60.0
                    totalTtrHrs += ttrHrs
                    if (tbfHrs != null) {
                        tbfSum += tbfHrs
                        tbfCnt++
                    }
                    rows.add(
                        ReportTableRow(
                            id = r.id,
                            statusCellKey = "status",
                            cells = mapOf(
                                "logNo" to r.logNo,
                                "startDateTime" to r.startTime.ifBlank { r.logDate },
                                "endDateTime" to r.endTime.ifBlank { "-" },
                                "machineName" to r.machineName,
                                "idleReason" to reason.ifBlank { "-" },
                                "solution" to r.actionTaken.ifBlank { r.rootCause.ifBlank { "-" } },
                                "downDay" to fmt2(ttrHrs / 24.0),
                                "downHrs" to fmt2(ttrHrs),
                                "ttrHrs" to fmt2(ttrHrs),
                                "tbfHrs" to (tbfHrs?.let { fmt2(it) } ?: "-"),
                                "status" to r.status
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Breakdown Maintenance Register",
                    subtitle = "MTTR (Time To Repair) & chronological MTBF (Time Between Failures)",
                    columns = listOf(
                        ReportColumn("logNo", "Log No"),
                        ReportColumn("startDateTime", "Start"),
                        ReportColumn("endDateTime", "End"),
                        ReportColumn("machineName", "Machine"),
                        ReportColumn("idleReason", "Reason"),
                        ReportColumn("solution", "Solution"),
                        ReportColumn("downDay", "Days", true),
                        ReportColumn("downHrs", "Hrs", true),
                        ReportColumn("ttrHrs", "TTR Hrs", true),
                        ReportColumn("tbfHrs", "TBF Hrs", true),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Events", rows.size.toString()),
                        ReportSummaryMetric("Total Down", "${fmt2(totalTtrHrs)} hrs"),
                        ReportSummaryMetric("MTTR", "${fmt2(safeDiv(totalTtrHrs, rows.size.toDouble()))} hrs"),
                        ReportSummaryMetric("MTBF", if (tbfCnt > 0) "${fmt2(safeDiv(tbfSum, tbfCnt.toDouble()))} hrs" else "First Failure")
                    )
                )
            }

            // ==================== 6. SALES & DISPATCH (3) ====================
            "rpt:sales:order_monitoring" -> {
                val orders = salesDocs.filter { it.docType == "SALES_ORDER" }
                val lines = GvplSalesCatalog.buildOrderMonitorLines(orders, items, prcs, dispatches)
                val rows = mutableListOf<ReportTableRow>()
                var totOrd = 0.0
                var totDisp = 0.0
                var totPend = 0.0
                var overdueCnt = 0
                lines.forEach { m ->
                    if (!inDateRange(m.order.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(m.order.customerName, filters.partyName)) return@forEach
                    if (!matchesFilter(m.line.itemName, filters.itemName)) return@forEach
                    val dueFlag = when {
                        m.pendingQty <= 0.0 -> "COMPLETED"
                        m.dueDays != null && m.dueDays < 0 -> "DELAYED"
                        else -> "IN_PROGRESS"
                    }
                    if (!matchesStatusFilter(dueFlag, filters.statusFilter)) return@forEach
                    if (!matchesSearch(listOf(m.order.docNo, m.order.customerName, m.order.refNo, m.line.itemName, dueFlag), filters.search)) return@forEach
                    totOrd += m.orderQty
                    totDisp += m.dispatchQty
                    totPend += m.pendingQty
                    if (m.dueDays != null && m.dueDays < 0 && m.pendingQty > 0.0) overdueCnt++
                    rows.add(
                        ReportTableRow(
                            id = "${m.order.id}_${m.lineIndex}",
                            statusCellKey = "dueFlag",
                            cells = mapOf(
                                "soNo" to m.order.docNo,
                                "soDate" to m.order.docDate,
                                "customerName" to m.order.customerName,
                                "custPoNo" to m.order.refNo.ifBlank { "-" },
                                "itemName" to m.line.itemName,
                                "stockQty" to fmt2(m.stockQty),
                                "orderQty" to fmt2(m.orderQty),
                                "wipQty" to fmt2(m.wipQty),
                                "dispQty" to fmt2(m.dispatchQty),
                                "pendQty" to fmt2(m.pendingQty),
                                "deliveryDate" to m.effectiveDeliveryDate.ifBlank { "-" },
                                "dueDays" to (m.dueDays?.let { "$it d" } ?: "-"),
                                "dueFlag" to dueFlag
                            )
                        )
                    )
                }
                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Sales Order Monitoring",
                    subtitle = "Customer SO backlog vs Ready Stock, WIP & Dispatch",
                    columns = listOf(
                        ReportColumn("soNo", "SO No"),
                        ReportColumn("soDate", "Date"),
                        ReportColumn("customerName", "Customer"),
                        ReportColumn("custPoNo", "Cust PO"),
                        ReportColumn("itemName", "Finish Goods"),
                        ReportColumn("stockQty", "Stock", true),
                        ReportColumn("orderQty", "Order", true),
                        ReportColumn("wipQty", "WIP", true),
                        ReportColumn("dispQty", "Disp", true),
                        ReportColumn("pendQty", "Pend", true),
                        ReportColumn("deliveryDate", "Delivery"),
                        ReportColumn("dueDays", "Due", true),
                        ReportColumn("dueFlag", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Order Lines", rows.size.toString()),
                        ReportSummaryMetric("Ordered", fmt2(totOrd)),
                        ReportSummaryMetric("Dispatched", fmt2(totDisp), "Pend: ${fmt2(totPend)}"),
                        ReportSummaryMetric("Overdue", overdueCnt.toString(), "${fmt2(safeDiv(totDisp * 100.0, totOrd))}% Shipped")
                    )
                )
            }

            "rpt:sales:quotation_pipeline" -> {
                val quotations = salesDocs.filter { it.docType == "QUOTATION" }
                val allSos = ds.salesDocs.filter { it.docType == "SALES_ORDER" && isNotCancelled(it.status) }
                val soById = mutableMapOf<String, SalesDocRecord>()
                val soByNo = mutableMapOf<String, SalesDocRecord>()
                allSos.forEach { so ->
                    if (so.sourceDocId.isNotBlank()) soById[so.sourceDocId.trim()] = so
                    if (so.sourceDocNo.isNotBlank()) soByNo[so.sourceDocNo.trim().uppercase(Locale.ROOT)] = so
                }
                val rows = mutableListOf<ReportTableRow>()
                var totalNet = 0.0
                var convertedCount = 0
                var approvedCount = 0

                quotations.forEach { q ->
                    if (!inDateRange(q.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(q.customerName, filters.partyName)) return@forEach
                    val lines = GvplSalesCatalog.parseSalesLines(q.itemsJson)
                    if (filters.itemName.isNotBlank() && lines.none { matchesFilter(it.itemName, filters.itemName) }) return@forEach
                    val linkedSo = (q.id.takeIf { it.isNotBlank() }?.let { soById[it.trim()] })
                        ?: (q.docNo.takeIf { it.isNotBlank() }?.let { soByNo[it.trim().uppercase(Locale.ROOT)] })
                    val effectiveStatus = if (linkedSo != null) "CONVERTED" else q.status
                    if (!matchesStatusFilter(effectiveStatus, filters.statusFilter)) return@forEach
                    val itemSummary = if (lines.isNotEmpty()) {
                        "${lines[0].itemName}${if (lines.size > 1) " +${lines.size - 1} more" else ""}"
                    } else "-"
                    if (!matchesSearch(listOf(q.docNo, q.customerName, q.refNo, itemSummary, linkedSo?.docNo.orEmpty(), effectiveStatus), filters.search)) return@forEach
                    val net = if (q.netAmount > 0.0) q.netAmount else q.subTotal
                    totalNet += net
                    if (linkedSo != null) convertedCount++
                    if (q.status in listOf("APPROVED", "COMPLETED", "WON") || linkedSo != null) approvedCount++

                    rows.add(
                        ReportTableRow(
                            id = q.id,
                            statusCellKey = "status",
                            cells = mapOf(
                                "docNo" to q.docNo,
                                "docDate" to q.docDate,
                                "revNo" to q.revNo.ifBlank { "00" },
                                "customerName" to q.customerName.ifBlank { "-" },
                                "enqRef" to q.sourceDocNo.ifBlank { "-" },
                                "itemSummary" to itemSummary,
                                "subTotal" to fmt2(q.subTotal),
                                "netAmount" to fmt2(net),
                                "linkedSoNo" to (linkedSo?.docNo ?: "-"),
                                "approvedBy" to q.approvedBy.ifBlank { "-" },
                                "status" to effectiveStatus
                            )
                        )
                    )
                }

                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Sales Quotation & Conversion Pipeline",
                    subtitle = "Commercial quotations tracked against approval status & converted Sales Orders",
                    columns = listOf(
                        ReportColumn("docNo", "Quotation No"),
                        ReportColumn("docDate", "Date"),
                        ReportColumn("revNo", "Rev"),
                        ReportColumn("customerName", "Customer"),
                        ReportColumn("enqRef", "Enquiry Ref"),
                        ReportColumn("itemSummary", "Valve Items"),
                        ReportColumn("subTotal", "Taxable", true),
                        ReportColumn("netAmount", "Net Value", true),
                        ReportColumn("linkedSoNo", "Linked SO"),
                        ReportColumn("approvedBy", "Approved By"),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Quotations", rows.size.toString()),
                        ReportSummaryMetric("Converted to SO", convertedCount.toString(), "Rate: ${fmt2(safeDiv(convertedCount * 100.0, rows.size.toDouble()))}%"),
                        ReportSummaryMetric("Approved / Won", approvedCount.toString()),
                        ReportSummaryMetric("Pipeline Value", "INR ${fmt0(totalNet)}")
                    )
                )
            }

            "rpt:sales:dispatch_pod_register" -> {
                val rows = mutableListOf<ReportTableRow>()
                var totalDispatchedQty = 0.0
                var deliveredPodCount = 0
                var challanCount = 0
                var packingCount = 0

                dispatches.forEach { d ->
                    if (!inDateRange(d.dispatchDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(d.customerName, filters.partyName)) return@forEach
                    val lines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
                    val prodDisplay = d.productName.trim().ifBlank {
                        if (lines.isNotEmpty()) "${lines[0].itemName}${if (lines.size > 1) " +${lines.size - 1}" else ""}" else "-"
                    }
                    if (filters.itemName.isNotBlank()) {
                        val hitDirect = matchesFilter(d.productName, filters.itemName)
                        val hitLine = lines.any { matchesFilter(it.itemName, filters.itemName) }
                        if (!hitDirect && !hitLine) return@forEach
                    }
                    val meta = PackingDispatchEngine.parseLogisticsMeta(d.boxDetailsText)
                    val docType = GvplSalesCatalog.effectiveDispatchType(d)
                    val podDisplay = if (docType == "PACKING") "N/A" else meta.podStatus.name
                    if (filters.statusFilter.isNotBlank()) {
                        val sf = filters.statusFilter.trim().uppercase(Locale.ROOT)
                        if (!d.status.trim().equals(sf, true) && podDisplay != sf) return@forEach
                    }
                    if (!matchesSearch(listOf(d.dispatchNo, d.soNo, d.invoiceNo, d.customerName, prodDisplay, d.lrNo, d.vehicleNo, meta.ewayBillNo, meta.receivedBy, podDisplay, d.status), filters.search)) return@forEach

                    if (docType == "DELIVERY_CHALLAN") {
                        challanCount++
                        totalDispatchedQty += d.totalQty
                        if (meta.podStatus == PodStatus.DELIVERED) deliveredPodCount++
                    } else {
                        packingCount++
                    }

                    rows.add(
                        ReportTableRow(
                            id = d.id,
                            statusCellKey = "podStatus",
                            cells = mapOf(
                                "dispatchNo" to d.dispatchNo,
                                "dispatchDate" to d.dispatchDate,
                                "docType" to if (docType == "PACKING") "Packing Slip" else "Delivery Challan",
                                "customerName" to d.customerName.ifBlank { "-" },
                                "soNo" to d.soNo.ifBlank { "-" },
                                "invoiceNo" to d.invoiceNo.ifBlank { "-" },
                                "productName" to prodDisplay,
                                "totalQty" to fmt2(d.totalQty),
                                "boxCount" to d.boxCount.toString(),
                                "lrNo" to d.lrNo.ifBlank { "-" },
                                "ewayBillNo" to meta.ewayBillNo.ifBlank { "-" },
                                "podStatus" to podDisplay,
                                "podDate" to meta.podDate.ifBlank { "-" },
                                "receivedBy" to meta.receivedBy.ifBlank { "-" },
                                "status" to d.status
                            )
                        )
                    )
                }

                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "Dispatch, Packing & POD Register",
                    subtitle = "Packing slips, Delivery Challans, LR / E-Way bills & Proof-of-Delivery confirmation",
                    columns = listOf(
                        ReportColumn("dispatchNo", "Doc No"),
                        ReportColumn("dispatchDate", "Date"),
                        ReportColumn("docType", "Type"),
                        ReportColumn("customerName", "Customer"),
                        ReportColumn("soNo", "SO No"),
                        ReportColumn("invoiceNo", "Invoice"),
                        ReportColumn("productName", "Product"),
                        ReportColumn("totalQty", "Qty", true),
                        ReportColumn("boxCount", "Boxes", true),
                        ReportColumn("lrNo", "LR / Docket"),
                        ReportColumn("ewayBillNo", "E-Way Bill"),
                        ReportColumn("podStatus", "POD Status"),
                        ReportColumn("podDate", "POD Date"),
                        ReportColumn("receivedBy", "Receiver"),
                        ReportColumn("status", "Doc Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("Documents", rows.size.toString(), "PK: $packingCount | DC: $challanCount"),
                        ReportSummaryMetric("Dispatched Qty", fmt2(totalDispatchedQty)),
                        ReportSummaryMetric("POD Delivered", "$deliveredPodCount / $challanCount"),
                        ReportSummaryMetric("POD %", "${fmt2(safeDiv(deliveredPodCount * 100.0, challanCount.toDouble(), 100.0))}%")
                    )
                )
            }

            // ==================== 7. ACCOUNTS & GST (1) ====================
            "rpt:accounts:gst_aging_register" -> {
                val targetTypes = setOf("SALES_INVOICE", "EXPORT_INVOICE", "PURCHASE_BILL", "CREDIT_NOTE", "DEBIT_NOTE")
                val todayMs = todayStartEpoch()
                val rows = mutableListOf<ReportTableRow>()
                var totalTaxable = 0.0
                var totalGst = 0.0
                var totalReceivableBal = 0.0
                var totalPayableBal = 0.0

                financeVouchers
                    .filter { it.voucherType.trim().uppercase(Locale.ROOT) in targetTypes }
                    .forEach { v ->
                        if (!inDateRange(v.voucherDate, filters.dateFrom, filters.dateTo)) return@forEach
                        if (!matchesFilter(v.partyName, filters.partyName)) return@forEach
                        if (!matchesStatusFilter(v.status, filters.statusFilter)) return@forEach
                        if (!matchesSearch(listOf(v.voucherNo, v.voucherType, v.partyName, v.partyGstin, v.soOrPoNo, v.refDocNo, v.status), filters.search)) return@forEach

                        val net = v.netAmount
                        val bal = if (v.balanceAmount > 0.0 || v.paidAmount > 0.0) max(0.0, v.balanceAmount) else max(0.0, net - v.paidAmount)
                        val refEp = parseDateToEpoch(v.dueDate.ifBlank { v.voucherDate })
                        val overdueDays = if (bal > 0.0 && refEp != null) max(0, floor((todayMs - refEp) / 86_400_000.0).toInt()) else 0
                        val bucket = when {
                            bal <= 0.01 -> "PAID"
                            overdueDays <= 0 -> "CURRENT"
                            overdueDays <= 30 -> "0-30 Days"
                            overdueDays <= 60 -> "31-60 Days"
                            overdueDays <= 90 -> "61-90 Days"
                            else -> "90+ Days"
                        }
                        val gstSum = v.cgstAmount + v.sgstAmount + v.igstAmount
                        totalTaxable += v.subTotal
                        totalGst += gstSum
                        when (v.voucherType.uppercase(Locale.ROOT)) {
                            "PURCHASE_BILL" -> totalPayableBal += bal
                            "CREDIT_NOTE" -> Unit
                            else -> totalReceivableBal += bal
                        }

                        rows.add(
                            ReportTableRow(
                                id = v.id,
                                statusCellKey = "status",
                                cells = mapOf(
                                    "voucherNo" to v.voucherNo,
                                    "voucherDate" to v.voucherDate,
                                    "dueDate" to v.dueDate.ifBlank { "-" },
                                    "voucherType" to v.voucherType.replace("_", " "),
                                    "partyName" to v.partyName.ifBlank { "-" },
                                    "partyGstin" to v.partyGstin.ifBlank { "-" },
                                    "subTotal" to fmt2(v.subTotal),
                                    "cgst" to fmt2(v.cgstAmount),
                                    "sgst" to fmt2(v.sgstAmount),
                                    "igst" to fmt2(v.igstAmount),
                                    "netAmount" to fmt2(net),
                                    "balance" to fmt2(bal),
                                    "agingBucket" to bucket,
                                    "status" to v.status
                                )
                            )
                        )
                    }

                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "GST Sales, Purchase & Aging Register",
                    subtitle = "Taxable turnover, CGST/SGST/IGST breakup & 30/60/90+ day AR/AP outstanding",
                    columns = listOf(
                        ReportColumn("voucherNo", "Voucher No"),
                        ReportColumn("voucherDate", "Date"),
                        ReportColumn("dueDate", "Due Date"),
                        ReportColumn("voucherType", "Type"),
                        ReportColumn("partyName", "Party / Account"),
                        ReportColumn("partyGstin", "GSTIN"),
                        ReportColumn("subTotal", "Taxable", true),
                        ReportColumn("cgst", "CGST", true),
                        ReportColumn("sgst", "SGST", true),
                        ReportColumn("igst", "IGST", true),
                        ReportColumn("netAmount", "Net Amt", true),
                        ReportColumn("balance", "Balance", true),
                        ReportColumn("agingBucket", "Aging"),
                        ReportColumn("status", "Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("GST Vouchers", rows.size.toString()),
                        ReportSummaryMetric("Taxable Turnover", "INR ${fmt0(totalTaxable)}", "Tax: INR ${fmt0(totalGst)}"),
                        ReportSummaryMetric("Receivable (AR)", "INR ${fmt0(totalReceivableBal)}"),
                        ReportSummaryMetric("Payable (AP)", "INR ${fmt0(totalPayableBal)}")
                    )
                )
            }

            // ==================== 8. NPD (1) ====================
            "rpt:npd:feasibility_pipeline" -> {
                val enquiries = salesDocs.filter { it.docType == "ENQUIRY" }
                val allSales = ds.salesDocs.filter { isNotCancelled(it.status) }
                val allPrcs = ds.prcs.filter { isNotCancelled(it.status) }
                val allPurch = ds.purchaseDocs.filter { isNotCancelled(it.status) }

                val rows = mutableListOf<ReportTableRow>()
                var pendingCnt = 0
                var feasibleCnt = 0
                var rejectedCnt = 0

                enquiries.forEach { enq ->
                    if (!inDateRange(enq.docDate, filters.dateFrom, filters.dateTo)) return@forEach
                    if (!matchesFilter(enq.customerName, filters.partyName)) return@forEach
                    val lines = GvplSalesCatalog.parseSalesLines(enq.itemsJson)
                    if (filters.itemName.isNotBlank() && lines.none { matchesFilter(it.itemName, filters.itemName) }) return@forEach
                    val queue = NpdValidation.classifyEnquiryQueue(enq).name
                    if (filters.statusFilter.isNotBlank()) {
                        val sf = filters.statusFilter.trim().uppercase(Locale.ROOT)
                        if (queue != sf && !enq.status.trim().equals(sf, true)) return@forEach
                    }
                    val links = NpdValidation.findEnquiryLinkedDocs(enq, allSales, allPrcs, allPurch)
                    val itemSummary = if (lines.isNotEmpty()) {
                        "${lines[0].itemName}${if (lines.size > 1) " +${lines.size - 1} more" else ""}"
                    } else "-"
                    val quotRef = links.activeQuotation?.docNo ?: links.quotations.firstOrNull()?.docNo ?: "-"
                    val prcRefs = (links.activeSamplePrcs.ifEmpty { links.samplePrcs }).joinToString(", ") { it.prcNo }.ifBlank { "-" }
                    val indentRefs = (links.activeIndents.ifEmpty { links.indents }).joinToString(", ") { it.docNo }.ifBlank { "-" }

                    if (!matchesSearch(listOf(enq.docNo, enq.customerName, enq.refNo, itemSummary, queue, quotRef, prcRefs, indentRefs), filters.search)) return@forEach

                    when (queue) {
                        "ACCEPTED" -> feasibleCnt++
                        "REJECTED" -> rejectedCnt++
                        "PENDING" -> pendingCnt++
                    }
                    val feasLines = lines.count { it.feasibilityStatus.equals("FEASIBLE", true) }
                    val nfLines = lines.count { it.feasibilityStatus.equals("NOT_FEASIBLE", true) }
                    val lineBreakdown = if (lines.isNotEmpty()) "${feasLines}F / ${nfLines}NF / ${lines.size}T" else "-"

                    rows.add(
                        ReportTableRow(
                            id = enq.id,
                            statusCellKey = "queueBucket",
                            cells = mapOf(
                                "docNo" to enq.docNo,
                                "docDate" to enq.docDate,
                                "customerName" to enq.customerName.ifBlank { "-" },
                                "itemSummary" to itemSummary,
                                "lineCount" to lines.size.toString(),
                                "lineBreakdown" to lineBreakdown,
                                "queueBucket" to queue,
                                "linkedQuot" to quotRef,
                                "linkedSamplePrc" to prcRefs,
                                "linkedIndent" to indentRefs,
                                "status" to enq.status
                            )
                        )
                    )
                }

                GeneratedReportResult(
                    reportKey = reportKey,
                    title = "NPD Feasibility & Sample PRC Pipeline",
                    subtitle = "Engineering feasibility review, per-line breakdown & linked Quotation / Sample PRC / Indent trace",
                    columns = listOf(
                        ReportColumn("docNo", "Enquiry No"),
                        ReportColumn("docDate", "Date"),
                        ReportColumn("customerName", "Customer"),
                        ReportColumn("itemSummary", "Requested Valve(s)"),
                        ReportColumn("lineCount", "Lines", true),
                        ReportColumn("lineBreakdown", "Line F/NF/Tot"),
                        ReportColumn("queueBucket", "Feasibility"),
                        ReportColumn("linkedQuot", "Quotation"),
                        ReportColumn("linkedSamplePrc", "Sample PRC"),
                        ReportColumn("linkedIndent", "Indent Ref"),
                        ReportColumn("status", "Doc Status")
                    ),
                    rows = rows,
                    summaryMetrics = listOf(
                        ReportSummaryMetric("NPD Enquiries", rows.size.toString()),
                        ReportSummaryMetric("Pending Review", pendingCnt.toString()),
                        ReportSummaryMetric("Feasible / Accepted", feasibleCnt.toString()),
                        ReportSummaryMetric("Not Feasible", rejectedCnt.toString())
                    )
                )
            }

            else -> GeneratedReportResult(
                reportKey = reportKey,
                title = "Report",
                subtitle = "Select a report from Report Hub",
                columns = emptyList(),
                rows = emptyList(),
                summaryMetrics = emptyList()
            )
        }
    }

    fun buildPrcJobCostingReportResult(
        rows: List<EnterpriseEngines.PrcJobCostRow>,
        selectedFy: String,
        scopeByFy: Boolean,
        statusFilter: String = ""
    ): GeneratedReportResult {
        val totalRev = rows.sumOf { it.sellingRevenue }
        val totalActual = rows.sumOf { it.actualTotalCost }
        val totalProfit = totalRev - totalActual
        val avgMargin = if (totalRev > 0.0) (totalProfit / totalRev) * 100.0 else 0.0
        val fyNote = if (scopeByFy && selectedFy.isNotBlank()) "FY $selectedFy" else "All Financial Years"
        val stNote = if (statusFilter.isNotBlank()) " • Status: $statusFilter" else ""

        return GeneratedReportResult(
            reportKey = "rpt:production:prc_job_costing",
            title = "PRC Job Costing & Profit Margin Statement",
            subtitle = "$fyNote$stNote • BOM + Actual RM Issue + Master Rates",
            columns = listOf(
                ReportColumn("prcNo", "PRC No"),
                ReportColumn("prcDate", "Date"),
                ReportColumn("productName", "Product"),
                ReportColumn("customerName", "Customer"),
                ReportColumn("qty", "Qty", true),
                ReportColumn("rawMaterialCost", "RM Cost", true),
                ReportColumn("outsourceCost", "Outsource", true),
                ReportColumn("machiningLabourCost", "Machining", true),
                ReportColumn("scrapRecovery", "-Scrap Rec", true),
                ReportColumn("actualTotalCost", "Total Cost", true),
                ReportColumn("actualUnitCost", "Unit Cost", true),
                ReportColumn("sellingRevenue", "Revenue", true),
                ReportColumn("netProfit", "Net Profit", true),
                ReportColumn("marginPercent", "Margin %", true),
                ReportColumn("costBasis", "RM Basis")
            ),
            rows = rows.map { r ->
                ReportTableRow(
                    id = r.prcNo,
                    statusCellKey = "costBasis",
                    cells = mapOf(
                        "prcNo" to r.prcNo,
                        "prcDate" to r.prcDate.ifBlank { "-" },
                        "productName" to r.productName,
                        "customerName" to r.customerName,
                        "qty" to fmt2(r.qty),
                        "rawMaterialCost" to fmt2(r.rawMaterialCost),
                        "outsourceCost" to fmt2(r.outsourceCost),
                        "machiningLabourCost" to fmt2(r.machiningLabourCost),
                        "scrapRecovery" to fmt2(r.scrapRecovery),
                        "actualTotalCost" to fmt2(r.actualTotalCost),
                        "actualUnitCost" to fmt2(r.actualUnitCost),
                        "sellingRevenue" to fmt2(r.sellingRevenue),
                        "netProfit" to fmt2(r.netProfit),
                        "marginPercent" to String.format(Locale.US, "%.1f%%", r.marginPercent),
                        "costBasis" to r.costBasis
                    )
                )
            },
            summaryMetrics = listOf(
                ReportSummaryMetric("Evaluated PRCs", rows.size.toString()),
                ReportSummaryMetric("Total Revenue", "INR ${fmt0(totalRev)}"),
                ReportSummaryMetric("Actual Mfg Cost", "INR ${fmt0(totalActual)}"),
                ReportSummaryMetric("Net Profit (Margin)", "INR ${fmt0(totalProfit)}", String.format(Locale.US, "%.1f%%", avgMargin))
            )
        )
    }

    private fun esc(v: String): String = v
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun buildBrandedReportHtml(
        result: GeneratedReportResult,
        filters: ReportFilterState,
        company: CompanyInfo?,
        fyLabel: String
    ): String {
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(java.util.Date())
        val landscape = result.columns.size >= 8
        val activeFilters = buildList {
            add("Scope: ${if (filters.scopeByFy && fyLabel.isNotBlank()) "Active FY ($fyLabel)" else "All Financial Years"}")
            if (filters.dateFrom.isNotBlank() || filters.dateTo.isNotBlank()) add("Period: ${filters.dateFrom.ifBlank { "Start" }} to ${filters.dateTo.ifBlank { "Today" }}")
            if (filters.statusFilter.isNotBlank()) add("Status: ${filters.statusFilter}")
            if (filters.itemName.isNotBlank()) add("Item: ${filters.itemName}")
            if (filters.partyName.isNotBlank()) add("Party: ${filters.partyName}")
            if (filters.machineName.isNotBlank()) add("Machine: ${filters.machineName}")
            if (filters.operatorName.isNotBlank()) add("Operator: ${filters.operatorName}")
            if (filters.processName.isNotBlank()) add("Process: ${filters.processName}")
            if (filters.reasonName.isNotBlank()) add("Reason: ${filters.reasonName}")
            if (result.reportKey == "rpt:store:bill_of_material") add("Cost Basis: ${if (filters.bomMode == "ACTUAL_BOM") "Actual BOM" else "Old Cost"}")
            if (result.reportKey == "rpt:quality:supplier_rating_summary") add("Scope: ${filters.ratingScope}")
        }

        val kpiHtml = result.summaryMetrics.joinToString("") { m ->
            """<div style="flex:1;min-width:110px;border:1px solid #cbd5e1;background:#f8fafc;border-radius:4px;padding:6px 8px;">
                <div style="font-size:9px;text-transform:uppercase;color:#475569;font-weight:700;">${esc(m.label)}</div>
                <div style="font-size:12.5px;font-weight:800;color:#0f172a;margin-top:2px;">${esc(m.value)}</div>
                ${if (m.sub.isNotBlank()) """<div style="font-size:8.5px;color:#64748b;">${esc(m.sub)}</div>""" else ""}
            </div>"""
        }

        val paretoSvgHtml = if (result.reportKey == "rpt:quality:pareto_analysis_report" && result.paretoBars.isNotEmpty()) {
            val maxQty = max(1.0, result.paretoBars.maxOf { it.qty })
            val rowH = 22
            val height = result.paretoBars.size * rowH + 26
            val svgRows = result.paretoBars.mapIndexed { idx, b ->
                val y = 16 + idx * rowH
                val barW = max(4, ((b.qty / maxQty) * 300.0).roundToInt())
                val fill = if (b.vital) "#b91c1c" else "#2563eb"
                val lbl = if (b.reason.length > 26) b.reason.take(24) + ".." else b.reason
                """<text x="4" y="${y + 13}" font-size="9.5" fill="#1e293b">${esc(lbl)}</text>
                   <rect x="190" y="${y + 3}" width="$barW" height="12" rx="2" fill="$fill" />
                   <text x="${198 + barW}" y="${y + 13}" font-size="9" font-weight="700" fill="#0f172a">${fmt0(b.qty)} (${fmt2(b.pct)}% | Cum ${fmt2(b.cumPct)}%)</text>"""
            }.joinToString("")
            """<div style="border:1px solid #cbd5e1;padding:8px;margin-bottom:8px;background:#f8fafc;">
                <div style="font-size:9.5px;font-weight:700;color:#334155;margin-bottom:4px;">PARETO 80/20 VISUAL BREAKDOWN</div>
                <svg width="100%" viewBox="0 0 680 $height">$svgRows</svg>
            </div>"""
        } else ""

        val ths = result.columns.joinToString("") { c ->
            """<th class="${if (c.alignRight) "r" else ""}">${esc(c.label)}</th>"""
        }
        val trs = if (result.rows.isNotEmpty()) {
            result.rows.joinToString("") { r ->
                val tds = result.columns.joinToString("") { c ->
                    """<td class="${if (c.alignRight) "r" else ""}">${esc(r.cells[c.key] ?: "-")}</td>"""
                }
                "<tr>$tds</tr>"
            }
        } else {
            """<tr><td colspan="${max(1, result.columns.size)}" class="c" style="padding:16px;color:#64748b;">No records match filters.</td></tr>"""
        }

        return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<style>
  @page { size: A4 ${if (landscape) "landscape" else "portrait"}; margin: 9mm; }
  * { box-sizing: border-box; }
  body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; color: #0f172a; font-size: 10px; margin: 0; padding: 6px; background: #fff; }
  .sheet { border: 1.5px solid #1e293b; position: relative; background: #fff; }
  .gvpl-lh { width: 100%; background: #fff; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1e293b; }
  .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
  .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; overflow: hidden; }
  .gvpl-wm img { width: 65%; max-width: 420px; height: auto; opacity: 0.085; transform: rotate(-22deg); object-fit: contain; }
  .above { position: relative; z-index: 1; }
  .docbar { display:flex; justify-content:space-between; align-items:center; padding:6px 10px; background:#f1f5f9; border-bottom:1.5px solid #1e293b; }
  .doctitle { font-size:13px; font-weight:800; color:#0f172a; text-transform:uppercase; }
  .docsub { font-size:9.5px; color:#475569; margin-top:1px; }
  .meta { text-align:right; font-size:9.5px; color:#1e293b; }
  .body-pad { padding: 9px 10px; }
  .kpi-row { display:flex; gap:8px; margin-bottom:9px; flex-wrap:wrap; }
  .filter-bar { font-size:9.5px; color:#334155; background:#f8fafc; border:1px dashed #94a3b8; padding:4px 8px; margin-bottom:8px; }
  table { width:100%; border-collapse:collapse; font-variant-numeric:tabular-nums; }
  th, td { border:1px solid #475569; padding:4px 5px; font-size:9px; text-align:left; vertical-align:top; }
  th { background:#e2e8f0; color:#0f172a; font-weight:700; text-transform:uppercase; font-size:8.4px; }
  tr:nth-child(even) td { background:#f8fafc; }
  .r { text-align:right; }
  .c { text-align:center; }
  .sign-row { display:flex; justify-content:space-between; margin-top:16px; padding-top:8px; border-top:1px solid #cbd5e1; font-size:9.5px; color:#334155; }
</style>
</head>
<body>
  <div class="sheet">
    <div class="gvpl-wm"><img src="__GVPL_WATERMARK_DATA_URI__" alt="" /></div>
    <div class="above">
      <div class="gvpl-lh"><img src="__GVPL_LETTERHEAD_DATA_URI__" alt="GVPL Letterhead" /></div>
      <div class="docbar">
        <div>
          <div class="doctitle">${esc(result.title)}</div>
          <div class="docsub">${esc(result.subtitle)}</div>
        </div>
        <div class="meta">
          <div><strong>FY:</strong> ${esc(fyLabel)} &nbsp;|&nbsp; <strong>Date:</strong> ${esc(today)}</div>
          <div><strong>Rows:</strong> ${result.rows.size} &nbsp;|&nbsp; ${esc(company?.companyName ?: "Ghanshyam Valves Pvt. Ltd.")}</div>
        </div>
      </div>
      <div class="body-pad">
        ${if (activeFilters.isNotEmpty()) """<div class="filter-bar"><strong>Filters:</strong> ${esc(activeFilters.joinToString("  •  "))}</div>""" else ""}
        ${if (result.bomHeaderSummary.isNotBlank()) """<div class="filter-bar"><strong>BOM Rollup:</strong> ${esc(result.bomHeaderSummary)}</div>""" else ""}
        <div class="kpi-row">$kpiHtml</div>
        $paretoSvgHtml
        <table><thead><tr>$ths</tr></thead><tbody>$trs</tbody></table>
        <div class="sign-row">
          <div>GVPL Nexus ERP Report Hub</div>
          <div>Prepared By: _________________ &nbsp;&nbsp; Verified By: _________________</div>
        </div>
      </div>
    </div>
  </div>
</body>
</html>"""
    }
}
