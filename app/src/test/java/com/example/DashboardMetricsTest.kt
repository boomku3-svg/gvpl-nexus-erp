package com.example

import com.example.data.BomDefinitionRecord
import com.example.data.CloudSyncLevel
import com.example.data.DashboardMetrics
import com.example.data.DispatchRecord
import com.example.data.FinanceVoucherRecord
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import com.example.data.ShiftAttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DashboardMetricsTest {

    private val today = "2026-08-15"

    @Test
    fun realAprMarTrendBucketsDatedOrdersAndInvoicesWithZeroMonthsAtZero() {
        val salesDocs = listOf(
            SalesDocRecord(id = "so1", docType = "SALES_ORDER", docDate = "2026-04-10", status = "APPROVED", netAmount = 100000.0),
            SalesDocRecord(id = "so2", docType = "SALES_ORDER", docDate = "15-08-2026", status = "PENDING", netAmount = 250000.0),
            SalesDocRecord(id = "so3", docType = "SALES_ORDER", docDate = "2026-08-20", status = "CANCELLED", netAmount = 999999.0),
            SalesDocRecord(id = "so4", docType = "SALES_ORDER", docDate = "2027-01-05", status = "COMPLETED", netAmount = 50000.0),
            SalesDocRecord(id = "qt1", docType = "QUOTATION", docDate = "2026-08-01", status = "PENDING", netAmount = 75000.0)
        )
        val vouchers = listOf(
            FinanceVoucherRecord(id = "v1", voucherType = "SALES_INVOICE", voucherDate = "2026-05-12", status = "PAID", netAmount = 80000.0),
            FinanceVoucherRecord(id = "v2", voucherType = "EXPORT_INVOICE", voucherDate = "20-08-2026", status = "UNPAID", isExport = true, exchangeRate = 84.0, netAmount = 1000.0),
            FinanceVoucherRecord(id = "v3", voucherType = "SALES_INVOICE", voucherDate = "2026-08-22", status = "CANCELLED", netAmount = 500000.0)
        )

        val snap = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = emptyList(),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = salesDocs,
            allSalesDocs = salesDocs,
            outsourceChallans = emptyList(),
            financeVouchers = vouchers,
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )

        assertEquals(12, snap.monthlyTrend.size)
        val byMonth = snap.monthlyTrend.associateBy { it.monthLabel }
        assertEquals(100000.0, byMonth["Apr"]!!.salesOrderValue, 0.01)
        assertEquals(0.0, byMonth["Apr"]!!.invoiceValue, 0.01)
        assertEquals(0.0, byMonth["May"]!!.salesOrderValue, 0.01)
        assertEquals(80000.0, byMonth["May"]!!.invoiceValue, 0.01)
        assertEquals(250000.0, byMonth["Aug"]!!.salesOrderValue, 0.01)
        assertEquals(84000.0, byMonth["Aug"]!!.invoiceValue, 0.01)
        assertEquals(50000.0, byMonth["Jan"]!!.salesOrderValue, 0.01)
        assertEquals(0.0, byMonth["Jun"]!!.salesOrderValue, 0.01)
        assertEquals(0.0, byMonth["Jun"]!!.invoiceValue, 0.01)
        assertEquals(0.0, byMonth["Feb"]!!.salesOrderValue, 0.01)
        assertEquals(0.0, byMonth["Mar"]!!.invoiceValue, 0.01)
        assertEquals(2, snap.openSalesOrderCount)
        assertEquals(1, snap.pendingQuotationCount)
    }

    @Test
    fun statusFiltersExcludeClosedPosCancelledDispatchesAndCountOnHoldPrcs() {
        val prcs = listOf(
            PrcRecord(id = "p1", prcNo = "PRC/1", batchNo = "B1", status = "PLANNING", currentStage = "Cutting", qty = 100.0),
            PrcRecord(id = "p2", prcNo = "PRC/2", batchNo = "B2", status = "IN_PROGRESS", currentStage = "Assembly", qty = 50.0, completedQty = 10.0),
            PrcRecord(id = "p3", prcNo = "PRC/3", batchNo = "B3", status = "ON_HOLD", currentStage = "Testing", qty = 20.0),
            PrcRecord(id = "p4", prcNo = "PRC/4", batchNo = "B4", status = "COMPLETED", currentStage = "Assembly", qty = 40.0, completedQty = 40.0),
            PrcRecord(id = "p5", prcNo = "PRC/5", batchNo = "B5", status = "SHORT_CLOSED", currentStage = "Cutting", qty = 30.0)
        )
        val pos = listOf(
            PurchaseDocRecord(id = "po1", docType = "PO", status = "PENDING"),
            PurchaseDocRecord(id = "po2", docType = "PO", status = "APPROVED"),
            PurchaseDocRecord(id = "po3", docType = "PO", status = "COMPLETED"),
            PurchaseDocRecord(id = "po4", docType = "PO", status = "CANCELLED"),
            PurchaseDocRecord(id = "po5", docType = "PO", status = "SHORT_CLOSED"),
            PurchaseDocRecord(id = "po6", docType = "PO", status = "REJECTED")
        )
        val dispatches = listOf(
            DispatchRecord(id = "d1", recordType = "PACKING", status = "PACKED", prcNo = "PRC/2", totalQty = 25.0, batchDetailsJson = """[{"batchNo":"B2","packingQty":25}]"""),
            DispatchRecord(id = "d2", recordType = "DELIVERY_CHALLAN", status = "READY", dispatchDate = "2026-08-15"),
            DispatchRecord(id = "d3", recordType = "DELIVERY_CHALLAN", status = "CANCELLED", dispatchDate = "2026-08-15"),
            DispatchRecord(id = "d4", recordType = "DELIVERY_CHALLAN", status = "DISPATCHED", dispatchDate = "15-08-2026"),
            DispatchRecord(id = "d5", recordType = "DELIVERY_CHALLAN", status = "DELAYED", dispatchDate = "2026-08-10")
        )

        val snap = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = emptyList(),
            prcs = prcs,
            purchaseDocs = pos,
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = dispatches,
            allDispatches = dispatches,
            salesDocs = emptyList(),
            allSalesDocs = emptyList(),
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )

        assertEquals(3, snap.activePrcs)
        assertEquals(1, snap.onHoldPrcs)
        assertEquals(2, snap.openPoCount)
        assertEquals(2, snap.pendingChallanCount) // READY + DELAYED
        assertEquals(1, snap.pendingPackingCount)
        assertEquals(1, snap.delayedDispatchCount)
        assertEquals(1, snap.todayDispatchCount)

        val byStage = snap.stageWorkloads.associateBy { it.stageName }
        assertEquals(25.0, byStage["Assembly"]!!.pendingQty, 0.01) // 50 - max(10, 25) = 25
        assertEquals(1, byStage["Assembly"]!!.prcCount) // COMPLETED excluded
        assertEquals(20.0, byStage["Testing"]!!.pendingQty, 0.01) // ON_HOLD included
        assertEquals(100.0, byStage["Cutting"]!!.pendingQty, 0.01) // SHORT_CLOSED excluded
    }

    @Test
    fun qcPassRateUsesDecidedOnlyAndReturnsNullWhenNoDecidedReports() {
        val pendingOnly = listOf(
            QcRecord(id = "q1", result = "PENDING"),
            QcRecord(id = "q2", result = "HOLD")
        )
        val snapEmpty = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = emptyList(),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = pendingOnly,
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = emptyList(),
            allSalesDocs = emptyList(),
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )
        assertNull(snapEmpty.qcPassRatePct)
        assertEquals(0, snapEmpty.qcDecidedCount)
        assertEquals(2, snapEmpty.qcPendingHoldCount)

        val mixed = pendingOnly + listOf(
            QcRecord(id = "q3", result = "PASS"),
            QcRecord(id = "q4", result = "PASS"),
            QcRecord(id = "q5", result = "PASS"),
            QcRecord(id = "q6", result = "FAIL")
        )
        val snapMixed = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = emptyList(),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = mixed,
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = emptyList(),
            allSalesDocs = emptyList(),
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )
        assertEquals(4, snapMixed.qcDecidedCount)
        assertEquals(75.0, snapMixed.qcPassRatePct!!, 0.01)
    }

    @Test
    fun shiftCountsTodayOnlyAndBreakdownsExcludePmPlanAndResolved() {
        val attendance = listOf(
            ShiftAttendanceRecord(id = "a1", attendanceDate = "2026-08-15", status = "PRESENT"),
            ShiftAttendanceRecord(id = "a2", attendanceDate = "15-08-2026", status = "OVERTIME"),
            ShiftAttendanceRecord(id = "a3", attendanceDate = "2026-08-15", status = "ABSENT"),
            ShiftAttendanceRecord(id = "a4", attendanceDate = "2026-08-14", status = "PRESENT")
        )
        val downtime = listOf(
            MachineDowntimeRecord(id = "m1", recordType = "BREAKDOWN", status = "OPEN"),
            MachineDowntimeRecord(id = "m2", recordType = "BREAKDOWN", status = "IN_REPAIR"),
            MachineDowntimeRecord(id = "m3", recordType = "BREAKDOWN", status = "RESOLVED"),
            MachineDowntimeRecord(id = "m4", recordType = "PM_PLAN", status = "OPEN")
        )

        val snap = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = emptyList(),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = emptyList(),
            allSalesDocs = emptyList(),
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = attendance,
            machineDowntime = downtime,
            todayIso = today
        )
        assertEquals(2, snap.todayShiftPresent)
        assertEquals(3, snap.todayShiftLogged)
        assertEquals(2, snap.openBreakdowns)
    }

    @Test
    fun demandCoverageIsNullWithoutDemandAndCapsPerDemandedItem() {
        val items = listOf(
            ItemRecord(id = "i1", itemName = "Valve A", stockQty = 500.0, price = 100.0, minStockQty = 0.0),
            ItemRecord(id = "i2", itemName = "Valve B", stockQty = 20.0, price = 200.0, minStockQty = 0.0)
        )
        val noDemand = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = items,
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = emptyList(),
            allSalesDocs = emptyList(),
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )
        assertNull(noDemand.demandCoveragePct)
        assertEquals(0, noDemand.mrpShortageCount)

        val sales = listOf(
            SalesDocRecord(
                id = "so1",
                docType = "SALES_ORDER",
                docNo = "SO/1",
                docDate = "2026-08-10",
                status = "PENDING",
                itemsJson = """[{"itemName":"Valve A","qty":100},{"itemName":"Valve B","qty":100}]"""
            )
        )
        val withDemand = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = items,
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = sales,
            allSalesDocs = sales,
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )
        // Valve A covered 100/100 + Valve B covered 20/100 = 120/200 = 60%
        assertEquals(60.0, withDemand.demandCoveragePct!!, 0.01)
        assertEquals(1, withDemand.mrpShortageCount) // Valve B short by 80 even though minStockQty == 0
    }

    @Test
    fun cloudSyncBadgeReflectsErrorsPendingCacheAndLive() {
        assertEquals(CloudSyncLevel.PARTIAL, DashboardMetrics.resolveCloudSyncBadge(2, 1, 1, false, "10:00").level)
        assertEquals(CloudSyncLevel.ERROR, DashboardMetrics.resolveCloudSyncBadge(34, 0, 0, false, "10:00").level)
        assertEquals(CloudSyncLevel.CACHE, DashboardMetrics.resolveCloudSyncBadge(0, 0, 0, false, "10:00", isDeviceOffline = true, offlineGraceElapsed = true).level)
        assertEquals(CloudSyncLevel.PENDING, DashboardMetrics.resolveCloudSyncBadge(0, 3, 1, false, "10:00").level)
        assertEquals(CloudSyncLevel.LIVE, DashboardMetrics.resolveCloudSyncBadge(0, 0, 2, false, "10:00").level)
        assertEquals(CloudSyncLevel.SYNCING, DashboardMetrics.resolveCloudSyncBadge(0, 0, 0, false, null).level)
        assertEquals(CloudSyncLevel.LIVE, DashboardMetrics.resolveCloudSyncBadge(0, 0, 0, false, "10:05").level)
    }

    @Test
    fun dashboardMrpShortagesExplodeBomDefinitionsToMatchMrpScreen() {
        val parentFg = ItemRecord(
            id = "fg_bom",
            itemType = "FINISH_GOODS",
            itemName = "Gate Valve 40MM BOM",
            stockQty = 0.0,
            minStockQty = 0.0
        )
        val childRm = ItemRecord(
            id = "rm_bom",
            itemType = "RAW_MATERIAL",
            itemName = "WCB Casting 40MM",
            stockQty = 10.0,
            minStockQty = 0.0
        )
        val bom = BomDefinitionRecord(
            id = "bom_1",
            parentItemId = "fg_bom",
            parentItemName = "Gate Valve 40MM BOM",
            drawingNo = "DRG-40",
            bomLinesJson = """[{"partName":"WCB Casting 40MM","qtyPerValve":2,"uom":"NOS"}]""",
            workbenchJson = """{"bomMaterials":[{"componentName":"WCB Casting 40MM","requiredQty":2,"uom":"NOS"}]}""",
            status = "ACTIVE"
        )
        val sales = listOf(
            SalesDocRecord(
                id = "so_bom",
                docType = "SALES_ORDER",
                docNo = "SO/26-27/77",
                docDate = "2026-08-12",
                status = "APPROVED",
                itemsJson = """[{"itemName":"Gate Valve 40MM BOM","qty":10}]"""
            )
        )

        val withoutBom = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = listOf(parentFg, childRm),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = sales,
            allSalesDocs = sales,
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today
        )
        assertEquals(1, withoutBom.mrpShortageCount)

        val withBom = DashboardMetrics.compute(
            financialYear = "2026-27",
            items = listOf(parentFg, childRm),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            qcRecords = emptyList(),
            dispatches = emptyList(),
            allDispatches = emptyList(),
            salesDocs = sales,
            allSalesDocs = sales,
            outsourceChallans = emptyList(),
            financeVouchers = emptyList(),
            shiftAttendance = emptyList(),
            machineDowntime = emptyList(),
            todayIso = today,
            bomDefinitions = listOf(bom)
        )
        assertEquals(2, withBom.mrpShortageCount)
    }

    @Test
    fun syncErrorSignatureAndNullSafeCursorMapPreventEmptyCollectionNpe() {
        val cursorMap = java.util.concurrent.ConcurrentHashMap<String, String>()
        DashboardMetrics.putOrRemove(cursorMap, "items", "doc-33")
        assertEquals("doc-33", cursorMap["items"])

        // Empty snapshot returns null; putOrRemove must remove instead of throwing NullPointerException
        DashboardMetrics.putOrRemove(cursorMap, "items", null)
        assertEquals(null, cursorMap["items"])
        DashboardMetrics.putOrRemove(cursorMap, "ai_learning_memory", null)
        assertEquals(0, cursorMap.size)

        val bareNpe = NullPointerException()
        val hint = DashboardMetrics.formatThrowableHint(bareNpe, "Cloud sync error")
        assertTrue(hint.contains("NullPointerException"))
        assertTrue(hint.contains("at "))
        val withMsg = IllegalStateException("Custom failure detail")
        assertEquals("Custom failure detail", DashboardMetrics.formatThrowableHint(withMsg))

        val sigA = DashboardMetrics.buildSyncErrorSignature(
            mapOf("qc_records" to "UNAVAILABLE", "ai_learning_memory" to "NullPointerException")
        )
        val sigB = DashboardMetrics.buildSyncErrorSignature(
            mapOf("ai_learning_memory" to "NullPointerException", "qc_records" to "UNAVAILABLE")
        )
        assertEquals(sigA, sigB)
        assertFalse(DashboardMetrics.shouldShowPartialSyncBanner(sigA, sigB))

        val sigChanged = DashboardMetrics.buildSyncErrorSignature(
            mapOf("ai_learning_memory" to "NullPointerException", "qc_records" to "PERMISSION_DENIED")
        )
        assertTrue(DashboardMetrics.shouldShowPartialSyncBanner(sigChanged, sigA))
        assertFalse(DashboardMetrics.shouldShowPartialSyncBanner("", null))
    }
}
