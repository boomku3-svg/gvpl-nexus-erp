package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CloudSyncLevel {
    LIVE,
    SYNCING,
    CACHE,
    PARTIAL,
    PENDING,
    ERROR
}

data class CloudSyncBadgeState(
    val level: CloudSyncLevel,
    val label: String,
    val detail: String
)

data class MonthlySalesInvoicePoint(
    val monthLabel: String,
    val yearMonthKey: String,
    val salesOrderValue: Double,
    val invoiceValue: Double
)

data class DashboardStageWorkload(
    val stageName: String,
    val pendingQc: Double,
    val pendingQty: Double,
    val stockQty: Double,
    val prcCount: Int
)

data class DashboardMetricsSnapshot(
    val totalPrcs: Int = 0,
    val activePrcs: Int = 0,
    val onHoldPrcs: Int = 0,
    val completedPrcs: Int = 0,
    val totalOrderValue: Double = 0.0,
    val orderAvgValue: Double = 0.0,
    val conversionRatePct: Double = 0.0,
    val openSalesOrderCount: Int = 0,
    val openSalesOrderValue: Double = 0.0,
    val openDemandQty: Double = 0.0,
    val pendingQuotationCount: Int = 0,
    val pendingEnquiryCount: Int = 0,
    val openPoCount: Int = 0,
    val inventoryValue: Double = 0.0,
    val mrpShortageCount: Int = 0,
    val lowStockCount: Int = 0,
    val demandCoveragePct: Double? = null,
    val qcDecidedCount: Int = 0,
    val qcPassedCount: Int = 0,
    val qcFailedCount: Int = 0,
    val qcPendingHoldCount: Int = 0,
    val qcPassRatePct: Double? = null,
    val defectRatePct: Double = 0.0,
    val pendingChallanCount: Int = 0,
    val pendingPackingCount: Int = 0,
    val delayedDispatchCount: Int = 0,
    val delayAndHoldCount: Int = 0,
    val todayDispatchCount: Int = 0,
    val oeePct: Double = 0.0,
    val totalPendingOutsource: Double = 0.0,
    val todayShiftPresent: Int = 0,
    val todayShiftLogged: Int = 0,
    val openBreakdowns: Int = 0,
    val monthlyTrend: List<MonthlySalesInvoicePoint> = emptyList(),
    val stageWorkloads: List<DashboardStageWorkload> = emptyList()
)

object DashboardMetrics {

    private val FY_MONTHS = listOf(
        4 to "Apr",
        5 to "May",
        6 to "Jun",
        7 to "Jul",
        8 to "Aug",
        9 to "Sep",
        10 to "Oct",
        11 to "Nov",
        12 to "Dec",
        1 to "Jan",
        2 to "Feb",
        3 to "Mar"
    )

    private val ACTIVE_PRC_STATUSES = setOf("PLANNING", "IN_PROGRESS", "ON_HOLD")
    private val OPEN_PO_STATUSES = setOf("PENDING", "APPROVED")
    private val CLOSED_SALES_STATUSES = setOf("COMPLETED", "CANCELLED", "SHORT_CLOSED", "REGRETTED")
    private val CLOSED_DISPATCH_STATUSES = setOf("DISPATCHED", "COMPLETED", "CANCELLED")
    private val PRESENT_SHIFT_STATUSES = setOf("PRESENT", "OVERTIME")

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /**
     * Parses YYYY-MM-DD, YYYY/MM/DD, DD-MM-YYYY, DD/MM/YYYY, or DD-MM-YY safely.
     * Returns Triple(year, month 1..12, day 1..31), or null if invalid.
     */
    fun parseFlexibleDate(raw: String?): Triple<Int, Int, Int>? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().substringBefore('T').substringBefore(' ')
        val parts = cleaned.split('-', '/', '.')
        if (parts.size != 3) return null
        val a = parts[0].toIntOrNull() ?: return null
        val b = parts[1].toIntOrNull() ?: return null
        val c = parts[2].toIntOrNull() ?: return null
        val (year, month, day) = when {
            parts[0].length == 4 -> Triple(a, b, c)
            parts[2].length == 4 -> Triple(c, b, a)
            parts[2].length == 2 -> Triple(2000 + c, b, a)
            else -> return null
        }
        if (year < 2000 || year > 2100) return null
        if (month !in 1..12 || day !in 1..31) return null
        return Triple(year, month, day)
    }

    fun toIsoDateOrNull(raw: String?): String? {
        val (y, m, d) = parseFlexibleDate(raw) ?: return null
        return "%04d-%02d-%02d".format(Locale.US, y, m, d)
    }

    fun toYearMonthKey(raw: String?): String? {
        val (y, m, _) = parseFlexibleDate(raw) ?: return null
        return "%04d-%02d".format(Locale.US, y, m)
    }

    fun matchesDateIso(raw: String?, targetIso: String): Boolean {
        val parsed = toIsoDateOrNull(raw) ?: return false
        val target = toIsoDateOrNull(targetIso) ?: targetIso.trim()
        return parsed == target
    }

    /**
     * Extracts the starting calendar year for an Indian FY string like "2026-27".
     */
    fun parseFyStartYear(financialYear: String?, fallbackYear: Int = 2026): Int {
        if (financialYear.isNullOrBlank()) return fallbackYear
        val match = Regex("""(\d{4})""").find(financialYear)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: fallbackYear
    }

    fun resolveCloudSyncBadge(
        syncErrorsCount: Int,
        pendingSyncCount: Int,
        fromCacheCount: Int,
        isForceSyncing: Boolean,
        lastServerSyncAt: String?,
        isDeviceOffline: Boolean = false,
        offlineGraceElapsed: Boolean = false,
        totalCollections: Int = 34
    ): CloudSyncBadgeState = when {
        isForceSyncing -> CloudSyncBadgeState(
            level = CloudSyncLevel.SYNCING,
            label = "Syncing",
            detail = "Verifying collections with Cloud Server"
        )
        syncErrorsCount >= totalCollections && syncErrorsCount > 0 -> CloudSyncBadgeState(
            level = CloudSyncLevel.ERROR,
            label = "Sync Err ($syncErrorsCount)",
            detail = "All $syncErrorsCount collections failed to sync"
        )
        isDeviceOffline && offlineGraceElapsed -> CloudSyncBadgeState(
            level = CloudSyncLevel.CACHE,
            label = "Offline Cache",
            detail = "No internet connection — auto-reconnecting when online"
        )
        syncErrorsCount > 0 -> CloudSyncBadgeState(
            level = CloudSyncLevel.PARTIAL,
            label = "Partial Sync ($syncErrorsCount)",
            detail = "$syncErrorsCount of $totalCollections collections reported an issue; others remain live"
        )
        pendingSyncCount > 0 -> CloudSyncBadgeState(
            level = CloudSyncLevel.PENDING,
            label = "Sync ($pendingSyncCount)",
            detail = "$pendingSyncCount pending offline write${if (pendingSyncCount > 1) "s" else ""}"
        )
        fromCacheCount >= totalCollections && offlineGraceElapsed && lastServerSyncAt.isNullOrBlank() -> CloudSyncBadgeState(
            level = CloudSyncLevel.CACHE,
            label = "Offline Cache",
            detail = "Showing cached data while waiting for server"
        )
        lastServerSyncAt.isNullOrBlank() -> CloudSyncBadgeState(
            level = CloudSyncLevel.SYNCING,
            label = "Syncing",
            detail = "Connecting to Cloud Firestore"
        )
        else -> CloudSyncBadgeState(
            level = CloudSyncLevel.LIVE,
            label = "Synced",
            detail = "Live server sync: $lastServerSyncAt"
        )
    }

    /**
     * Deterministic sorted signature for the current set of failing collections and error codes.
     * Used to keep the Partial Sync warning banner hidden until the error set changes or resets.
     */
    fun buildSyncErrorSignature(
        errorInfoCodes: Map<String, String>,
        fallbackErrorKeys: Collection<String> = emptyList()
    ): String {
        val entries = if (errorInfoCodes.isNotEmpty()) {
            errorInfoCodes.entries.map { (k, v) -> "${k.trim()}=${v.trim()}" }
        } else {
            fallbackErrorKeys.map { "${it.trim()}=ERROR" }
        }
        return entries.filter { it.isNotBlank() && !it.startsWith("=") }.distinct().sorted().joinToString("|")
    }

    fun shouldShowPartialSyncBanner(
        currentSignature: String,
        dismissedSignature: String?
    ): Boolean = currentSignature.isNotBlank() && currentSignature != dismissedSignature

    /**
     * Produces a diagnostic message for non-Firestore exceptions whose localizedMessage is null,
     * including the class name and top stack frame instead of an opaque generic string.
     */
    fun formatThrowableHint(
        error: Throwable,
        fallback: String = "Cloud sync error"
    ): String {
        val msg = error.localizedMessage?.trim().takeUnless { it.isNullOrBlank() }
            ?: error.message?.trim().takeUnless { it.isNullOrBlank() }
        if (msg != null) return msg
        val topFrame = error.stackTrace.firstOrNull()?.let { f ->
            val file = f.fileName ?: f.className.substringAfterLast('.')
            "$file:${f.lineNumber}"
        }
        return if (topFrame != null) {
            "${error.javaClass.simpleName} at $topFrame"
        } else {
            "${error.javaClass.simpleName}: $fallback"
        }
    }

    /**
     * Null-safe map write for Java ConcurrentHashMap which throws NullPointerException on null values.
     */
    fun <K : Any, V : Any> putOrRemove(map: MutableMap<K, V>, key: K, value: V?) {
        if (value != null) {
            map[key] = value
        } else {
            map.remove(key)
        }
    }

    fun compute(
        financialYear: String,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        qcRecords: List<QcRecord>,
        dispatches: List<DispatchRecord>,
        allDispatches: List<DispatchRecord>,
        salesDocs: List<SalesDocRecord>,
        allSalesDocs: List<SalesDocRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        financeVouchers: List<FinanceVoucherRecord>,
        shiftAttendance: List<ShiftAttendanceRecord>,
        machineDowntime: List<MachineDowntimeRecord>,
        todayIso: String = todayIso(),
        bomDefinitions: List<BomDefinitionRecord> = emptyList()
    ): DashboardMetricsSnapshot {
        val totalPrcs = prcs.size
        val activePrcs = prcs.count { it.status.uppercase() in ACTIVE_PRC_STATUSES }
        val onHoldPrcs = prcs.count { it.status.uppercase() == "ON_HOLD" }
        val completedPrcs = prcs.count { it.status.uppercase() == "COMPLETED" }
        val totalOrderValue = prcs.sumOf { it.orderValue }
        val orderAvgValue = if (totalPrcs > 0) totalOrderValue / totalPrcs else 0.0
        val completedOrActive = prcs.count {
            val s = it.status.uppercase()
            s == "COMPLETED" || s == "IN_PROGRESS"
        }
        val conversionRate = if (totalPrcs > 0) completedOrActive * 100.0 / totalPrcs else 0.0

        // Sales & quotations
        val openSalesOrders = salesDocs.filter {
            it.docType.uppercase() == "SALES_ORDER" && it.status.uppercase() !in CLOSED_SALES_STATUSES
        }
        val openSalesOrderValue = openSalesOrders.sumOf { it.netAmount }
        val pendingQuotationCount = salesDocs.count {
            it.docType.uppercase() == "QUOTATION" && it.status.uppercase() == "PENDING"
        }
        val pendingEnquiryCount = salesDocs.count {
            it.docType.uppercase() == "ENQUIRY" && it.status.uppercase() == "PENDING"
        }

        // Purchase orders: strictly PENDING / APPROVED only
        val openPoCount = purchaseDocs.count {
            it.docType.uppercase() == "PO" && it.status.uppercase() in OPEN_PO_STATUSES
        }

        // Inventory & Live MRP Shortages
        val inventoryValue = items.sumOf { it.stockQty * it.price }
        val lowStockCount = items.count { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }
        val mrpRows = ProductionCatalog.computeMrpRows(
            items = items,
            prcs = prcs,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns,
            salesDocs = allSalesDocs,
            dispatches = allDispatches,
            bomDefinitions = bomDefinitions
        )
        val mrpShortageCount = mrpRows.count { it.netShortage > 0.0 }

        // Apples-to-apples Finished Goods Demand Coverage (capped per demanded item)
        val liveOpenDemandByItem = ProductionCatalog.computeLiveOpenDemandByItem(allSalesDocs, allDispatches)
        val openDemandQty = liveOpenDemandByItem.values.sum()
        val stockByItemKey = items.groupBy { it.itemName.trim().lowercase() }
            .mapValues { (_, list) -> list.sumOf { it.stockQty.coerceAtLeast(0.0) } }
        val demandCoveragePct = if (openDemandQty > 0.0) {
            val covered = liveOpenDemandByItem.entries.sumOf { (itemKey, reqQty) ->
                val avail = stockByItemKey[itemKey] ?: 0.0
                minOf(avail, reqQty)
            }
            (covered * 100.0 / openDemandQty).coerceIn(0.0, 100.0)
        } else {
            null
        }

        // QC Pass Rate (decided PASS / FAIL only — null when 0 decided)
        val qcPassed = qcRecords.count { it.result.uppercase() == "PASS" }
        val qcFailed = qcRecords.count { it.result.uppercase() == "FAIL" }
        val qcDecided = qcPassed + qcFailed
        val qcPendingHold = qcRecords.count {
            val r = it.result.uppercase()
            r == "PENDING" || r == "HOLD"
        }
        val qcPassRatePct = if (qcDecided > 0) qcPassed * 100.0 / qcDecided else null

        val totalInspected = qcRecords.sumOf { it.inspectedQty }
        val totalRejected = qcRecords.sumOf { it.rejectedQty } + prcs.sumOf { it.rejectedQty }
        val totalProduced = prcs.sumOf { it.completedQty }.coerceAtLeast(totalInspected)
        val defectRatePct = if (totalProduced > 0.0) {
            (totalRejected * 100.0 / totalProduced).coerceIn(0.0, 100.0)
        } else {
            0.0
        }

        // Dispatches: exclude CANCELLED and separate PACKING vs DELIVERY_CHALLAN
        val nonCancelledDispatches = dispatches.filter { it.status.uppercase() != "CANCELLED" }
        val pendingChallanCount = nonCancelledDispatches.count {
            it.recordType.uppercase() != "PACKING" && it.status.uppercase() !in CLOSED_DISPATCH_STATUSES
        }
        val pendingPackingCount = nonCancelledDispatches.count {
            it.recordType.uppercase() == "PACKING" && it.status.uppercase() !in CLOSED_DISPATCH_STATUSES
        }
        val delayedDispatchCount = nonCancelledDispatches.count {
            it.status.uppercase() == "DELAYED"
        }
        val todayDispatchCount = nonCancelledDispatches.count {
            val st = it.status.uppercase()
            it.recordType.uppercase() != "PACKING" &&
                (st == "DISPATCHED" || st == "COMPLETED") &&
                matchesDateIso(it.dispatchDate, todayIso)
        }

        // Plant OEE
        val totalPlannedQty = prcs.sumOf { it.qty }
        val completionRatio = if (totalPlannedQty > 0.0) (prcs.sumOf { it.completedQty } / totalPlannedQty) else 0.0
        val qualityRatio = (1.0 - defectRatePct / 100.0).coerceIn(0.0, 1.0)
        val oeePct = if (totalPrcs > 0) {
            (0.85 * (0.55 + 0.45 * completionRatio) * qualityRatio * 100.0).coerceIn(0.0, 99.0)
        } else {
            0.0
        }

        // Pending outsource qty
        val totalPendingOutsource = outsourceChallans
            .filter { it.status.uppercase() == "PENDING" }
            .sumOf { it.pendingQty }

        // Today-only shift attendance & open machine breakdowns (exclude PM_PLAN)
        val todayAttendance = shiftAttendance.filter { matchesDateIso(it.attendanceDate, todayIso) }
        val todayShiftPresent = todayAttendance.count { it.status.uppercase() in PRESENT_SHIFT_STATUSES }
        val openBreakdowns = machineDowntime.count {
            it.recordType.uppercase() != "PM_PLAN" &&
                it.status.uppercase() != "RESOLVED" &&
                it.status.uppercase() != "COMPLETED"
        }

        // Stage workload: strictly active PRCs (PLANNING / IN_PROGRESS / ON_HOLD), deducting completed/packed/dispatched qty
        val packedByBatch = ErpValidation.computePackedQtyByBatch(allDispatches)
        val dispatchedByBatch = ErpValidation.computeDispatchedQtyByBatch(allDispatches)
        val activePrcList = prcs.filter { it.status.uppercase() in ACTIVE_PRC_STATUSES }
        val pendingVcs = outsourceChallans.filter { it.status.uppercase() == "PENDING" }

        fun remainingOpenQty(p: PrcRecord): Double {
            val prcKey = p.prcNo.trim().lowercase()
            val batchKey = p.batchNo.trim().lowercase()
            val packed = maxOf(
                packedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) packedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val dispatched = maxOf(
                dispatchedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) dispatchedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val fulfilled = maxOf(p.completedQty, packed, dispatched)
            return (p.qty - fulfilled).coerceAtLeast(0.0)
        }

        val stageWorkloads = ErpConstants.PROCESS_STAGES.map { stage ->
            val matchingPrcs = activePrcList.filter { it.currentStage.equals(stage, ignoreCase = true) }
            val matchingVcs = pendingVcs.filter { it.processName.equals(stage, ignoreCase = true) }
            val pending = matchingPrcs.sumOf { remainingOpenQty(it) } +
                matchingVcs.sumOf { it.pendingQty.coerceAtLeast(0.0) }
            DashboardStageWorkload(
                stageName = stage,
                pendingQc = matchingPrcs.sumOf { it.pendingQcQty.coerceAtLeast(0.0) },
                pendingQty = pending,
                stockQty = matchingPrcs.sumOf { it.stageStockQty.coerceAtLeast(0.0) },
                prcCount = matchingPrcs.size
            )
        }

        // Real 12-month Apr–Mar Sales Orders & Invoices aggregation (ZERO fake curve)
        val fallbackStartYear = parseFlexibleDate(todayIso)?.let { (y, m, _) ->
            if (m >= 4) y else y - 1
        } ?: 2026
        val fyStartYear = parseFyStartYear(financialYear, fallbackStartYear)

        val soByMonth = mutableMapOf<String, Double>()
        salesDocs.filter {
            it.docType.uppercase() == "SALES_ORDER" && it.status.uppercase() != "CANCELLED"
        }.forEach { so ->
            val key = toYearMonthKey(so.docDate) ?: return@forEach
            soByMonth[key] = (soByMonth[key] ?: 0.0) + so.netAmount
        }

        val invByMonth = mutableMapOf<String, Double>()
        financeVouchers.filter {
            val t = it.voucherType.uppercase()
            (t == "SALES_INVOICE" || t == "EXPORT_INVOICE") && it.status.uppercase() != "CANCELLED"
        }.forEach { v ->
            val key = toYearMonthKey(v.voucherDate) ?: return@forEach
            val fx = if (v.isExport && v.exchangeRate > 1.0) v.exchangeRate else 1.0
            invByMonth[key] = (invByMonth[key] ?: 0.0) + (v.netAmount * fx)
        }

        val monthlyTrend = FY_MONTHS.map { (monthNum, label) ->
            val calYear = if (monthNum >= 4) fyStartYear else fyStartYear + 1
            val key = "%04d-%02d".format(Locale.US, calYear, monthNum)
            MonthlySalesInvoicePoint(
                monthLabel = label,
                yearMonthKey = key,
                salesOrderValue = soByMonth[key] ?: 0.0,
                invoiceValue = invByMonth[key] ?: 0.0
            )
        }

        return DashboardMetricsSnapshot(
            totalPrcs = totalPrcs,
            activePrcs = activePrcs,
            onHoldPrcs = onHoldPrcs,
            completedPrcs = completedPrcs,
            totalOrderValue = totalOrderValue,
            orderAvgValue = orderAvgValue,
            conversionRatePct = conversionRate,
            openSalesOrderCount = openSalesOrders.size,
            openSalesOrderValue = openSalesOrderValue,
            openDemandQty = openDemandQty,
            pendingQuotationCount = pendingQuotationCount,
            pendingEnquiryCount = pendingEnquiryCount,
            openPoCount = openPoCount,
            inventoryValue = inventoryValue,
            mrpShortageCount = mrpShortageCount,
            lowStockCount = lowStockCount,
            demandCoveragePct = demandCoveragePct,
            qcDecidedCount = qcDecided,
            qcPassedCount = qcPassed,
            qcFailedCount = qcFailed,
            qcPendingHoldCount = qcPendingHold,
            qcPassRatePct = qcPassRatePct,
            defectRatePct = defectRatePct,
            pendingChallanCount = pendingChallanCount,
            pendingPackingCount = pendingPackingCount,
            delayedDispatchCount = delayedDispatchCount,
            delayAndHoldCount = delayedDispatchCount + onHoldPrcs,
            todayDispatchCount = todayDispatchCount,
            oeePct = oeePct,
            totalPendingOutsource = totalPendingOutsource,
            todayShiftPresent = todayShiftPresent,
            todayShiftLogged = todayAttendance.size,
            openBreakdowns = openBreakdowns,
            monthlyTrend = monthlyTrend,
            stageWorkloads = stageWorkloads
        )
    }
}
