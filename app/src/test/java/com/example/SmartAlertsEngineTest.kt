package com.example

import com.example.data.AlertSeverity
import com.example.data.AlertTriageEntry
import com.example.data.AppSettingsState
import com.example.data.DispatchRecord
import com.example.data.ErpSmartAlert
import com.example.data.GateAndAuditRecord
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SmartAlertsEngine
import com.example.data.WorkspaceMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartAlertsEngineTest {

    private fun compute(
        items: List<ItemRecord> = emptyList(),
        prcs: List<PrcRecord> = emptyList(),
        dispatches: List<DispatchRecord> = emptyList(),
        outsourceChallans: List<OutsourceChallanRecord> = emptyList(),
        machineDowntime: List<MachineDowntimeRecord> = emptyList(),
        members: List<WorkspaceMember> = emptyList(),
        purchaseDocs: List<PurchaseDocRecord> = emptyList(),
        gateAndAuditRecords: List<GateAndAuditRecord> = emptyList(),
        isAdmin: Boolean = false,
        lowStockMultiplier: Float = 1.0f
    ): List<ErpSmartAlert> = SmartAlertsEngine.computeAlerts(
        items = items,
        prcs = prcs,
        qcRecords = emptyList(),
        configMasters = emptyList(),
        outsourceChallans = outsourceChallans,
        dispatches = dispatches,
        machineDowntime = machineDowntime,
        members = members,
        salesDocs = emptyList(),
        purchaseDocs = purchaseDocs,
        qaComplianceRecords = emptyList(),
        gateAndAuditRecords = gateAndAuditRecords,
        toolingAssets = emptyList(),
        bankingComplianceRecords = emptyList(),
        isAdmin = isAdmin,
        lowStockMultiplier = lowStockMultiplier
    )

    @Test
    fun zeroStockWithZeroMinAndZeroShortage_doesNotEmitFalseAlarm() {
        val unconfigured = ItemRecord(
            id = "i1",
            itemCode = "RAW-01",
            itemName = "Unconfigured Item",
            uom = "NOS",
            stockQty = 0.0,
            minStockQty = 0.0,
            demandQty = 0.0
        )
        val shortageItem = ItemRecord(
            id = "i2",
            itemCode = "RAW-02",
            itemName = "Shortage Item",
            uom = "NOS",
            stockQty = 10.0,
            minStockQty = 0.0,
            demandQty = 15.0
        )
        val alerts = compute(items = listOf(unconfigured, shortageItem))
        assertEquals(1, alerts.size)
        assertEquals("stock_i2", alerts[0].id)
        assertEquals(AlertSeverity.CRITICAL, alerts[0].severity)
        assertEquals("i2", alerts[0].targetItemId)
    }

    @Test
    fun lowStockMultiplier_scalesThreshold() {
        val item = ItemRecord(
            id = "i3",
            itemCode = "BV-01",
            itemName = "Ball Valve Body",
            uom = "PCS",
            stockQty = 12.0,
            minStockQty = 10.0,
            demandQty = 0.0
        )
        assertTrue(compute(items = listOf(item), lowStockMultiplier = 1.0f).isEmpty())

        val scaled = compute(items = listOf(item), lowStockMultiplier = 1.5f)
        assertEquals(1, scaled.size)
        assertEquals(AlertSeverity.WARNING, scaled[0].severity)
    }

    @Test
    fun emitsOnHoldPrcDelayedDispatchAndPendingOutsource_withoutSilentCap() {
        val prcs = (1..8).map {
            PrcRecord(id = "p$it", prcNo = "PRC-$it", productName = "Valve $it", customerName = "Cust", currentStage = "CNC", status = "ON_HOLD")
        }
        val dispatches = listOf(
            DispatchRecord(id = "d1", dispatchNo = "DSP-1", customerName = "Apex", boxCount = 4, targetDate = "2026-12-01", status = "DELAYED")
        )
        val outs = listOf(
            OutsourceChallanRecord(id = "o1", challanNo = "OC-1", vendorName = "V1", processName = "Plating", pendingQty = 15.0, status = "PENDING"),
            OutsourceChallanRecord(id = "o2", challanNo = "OC-2", vendorName = "V2", processName = "Heat", pendingQty = 0.0, status = "PENDING")
        )
        val alerts = compute(prcs = prcs, dispatches = dispatches, outsourceChallans = outs)
        assertEquals(8, alerts.count { it.category == SmartAlertsEngine.CAT_PRODUCTION })
        assertEquals(1, alerts.count { it.category == SmartAlertsEngine.CAT_SALES_DISPATCH })
        assertEquals(1, alerts.count { it.category == SmartAlertsEngine.CAT_OUTSOURCE })
    }

    @Test
    fun machineBreakdowns_excludeResolvedCompletedAndPmPlan() {
        val logs = listOf(
            MachineDowntimeRecord(id = "m1", machineName = "VMC-1", recordType = "BREAKDOWN", status = "OPEN", downtimeMinutes = 30),
            MachineDowntimeRecord(id = "m2", machineName = "VMC-2", recordType = "BREAKDOWN", status = "RESOLVED", downtimeMinutes = 20),
            MachineDowntimeRecord(id = "m3", machineName = "VMC-3", recordType = "BREAKDOWN", status = "COMPLETED", downtimeMinutes = 15),
            MachineDowntimeRecord(id = "m4", machineName = "VMC-4", recordType = "PM_PLAN", status = "OPEN", downtimeMinutes = 10)
        )
        val alerts = compute(machineDowntime = logs)
        assertEquals(listOf("dt_m1"), alerts.map { it.id })
    }

    @Test
    fun adminOnlyApprovals_hiddenFromNonAdminAndShownForAdmin() {
        val members = listOf(WorkspaceMember(uid = "u_pend", email = "new@gvpl.in", displayName = "New Staff", role = "pending", active = false))
        val pos = listOf(PurchaseDocRecord(id = "po9", docNo = "PO-9", docType = "PO", partyName = "Vendor X", netAmount = 75_000.0, status = "PENDING"))
        val audits = listOf(GateAndAuditRecord(id = "a1", docNo = "AUD-1", recordType = "STOCK_AUDIT", itemName = "Stem", varianceQty = -2.0, uom = "PCS", approvalStatus = "PENDING"))

        val staffAlerts = compute(members = members, purchaseDocs = pos, gateAndAuditRecords = audits, isAdmin = false)
        assertTrue(staffAlerts.none { it.category == SmartAlertsEngine.CAT_APPROVALS })

        val adminAlerts = compute(members = members, purchaseDocs = pos, gateAndAuditRecords = audits, isAdmin = true)
        assertEquals(3, adminAlerts.count { it.category == SmartAlertsEngine.CAT_APPROVALS })
        val poAlert = adminAlerts.firstOrNull { it.id == "po_approval_po9" }
        assertNotNull(poAlert)
        assertEquals("po9", poAlert?.targetPoId)
        assertTrue(poAlert?.adminOnly == true)
    }

    @Test
    fun filterAlerts_handlesTriageExpiredSnoozeSearchSeverityAndCategory() {
        val now = 1_000_000L
        val a1 = ErpSmartAlert("s1", "Low Stock: Body", "Shortage 5", SmartAlertsEngine.CAT_INVENTORY, AlertSeverity.CRITICAL, com.example.data.ErpDestination.ITEM_MASTER, "BD-1")
        val a2 = ErpSmartAlert("s2", "Pending Outsource: OC-1", "Vendor V1", SmartAlertsEngine.CAT_OUTSOURCE, AlertSeverity.WARNING, com.example.data.ErpDestination.OUTSOURCE, "OC-1")
        val a3 = ErpSmartAlert("s3", "PRC On Hold: PRC-9", "CNC halted", SmartAlertsEngine.CAT_PRODUCTION, AlertSeverity.CRITICAL, com.example.data.ErpDestination.PRODUCTION, "PRC-9")

        val triage = mapOf(
            "s1" to AlertTriageEntry(mode = "ACK", untilMillis = Long.MAX_VALUE),
            "s2" to AlertTriageEntry(mode = "SNOOZE", untilMillis = now + 60_000L),
            "s3" to AlertTriageEntry(mode = "SNOOZE", untilMillis = now - 1_000L) // expired -> active
        )

        assertFalse(SmartAlertsEngine.isTriaged(triage["s3"], now))
        assertEquals("1m", SmartAlertsEngine.formatSnoozeRemaining(now + 60_000L, now))

        val active = SmartAlertsEngine.filterAlerts(listOf(a1, a2, a3), triage, showTriaged = false, categoryFilter = "ALL", severityFilter = "ALL", searchQuery = "", nowMs = now)
        assertEquals(listOf("s3"), active.map { it.id })

        val triaged = SmartAlertsEngine.filterAlerts(listOf(a1, a2, a3), triage, showTriaged = true, categoryFilter = "ALL", severityFilter = "WARNING", searchQuery = "vendor", nowMs = now)
        assertEquals(listOf("s2"), triaged.map { it.id })

        val disabled = AppSettingsState(alertsEnabled = true, alertLowStock = false)
        assertFalse(SmartAlertsEngine.isCategoryEnabled(SmartAlertsEngine.CAT_INVENTORY, disabled))
        assertTrue(SmartAlertsEngine.isCategoryEnabled(SmartAlertsEngine.CAT_QUALITY, disabled))
    }

    @Test
    fun sortOrder_placesCriticalBeforeWarning() {
        val alerts = compute(
            outsourceChallans = listOf(
                OutsourceChallanRecord(id = "o1", challanNo = "OC-1", vendorName = "V1", processName = "Plating", pendingQty = 5.0, status = "PENDING")
            ),
            prcs = listOf(
                PrcRecord(id = "p1", prcNo = "PRC-1", productName = "Valve", customerName = "C1", currentStage = "CNC", status = "ON_HOLD")
            )
        )
        assertEquals(AlertSeverity.CRITICAL, alerts[0].severity)
        assertEquals(AlertSeverity.WARNING, alerts[1].severity)
    }
}
