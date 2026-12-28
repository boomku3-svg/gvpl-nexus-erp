package com.example

import com.example.data.DispatchRecord
import com.example.data.ItemRecord
import com.example.data.OrderTracking360Engine
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.PresenceEngine
import com.example.data.PresenceSessionRecord
import com.example.data.SalesDocRecord
import com.example.data.SmartAlertsEngine
import com.example.data.V2vTransferEngine
import com.example.data.ValveSerialCounterEngine
import com.example.data.WorkspaceMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GvplUpgradeSuiteTest {
    @Test
    fun presenceStaleTtlAndMultiDeviceDeduplication() {
        val now = 1_700_000_000_000L
        assertEquals(45_000L, PresenceEngine.STALE_SESSION_TTL_MS)
        val pc = PresenceSessionRecord(
            id = "u1__pc__s1",
            uid = "u1",
            displayName = "Admin",
            deviceId = "pc",
            sessionId = "s1",
            platform = "web",
            status = "online",
            clientHeartbeatMs = now - 10_000L
        )
        val android = PresenceSessionRecord(
            id = "u1__mob__s2",
            uid = "u1",
            displayName = "Admin",
            deviceId = "mob",
            sessionId = "s2",
            platform = "android",
            status = "online",
            clientHeartbeatMs = now - 5_000L
        )
        val ghost = PresenceSessionRecord(
            id = "u2__pc__s3",
            uid = "u2",
            displayName = "Ghost",
            deviceId = "pc",
            sessionId = "s3",
            platform = "web",
            status = "online",
            clientHeartbeatMs = now - 60_000L
        )
        assertTrue(PresenceEngine.isPresenceSessionOnline(pc, now))
        assertFalse(PresenceEngine.isPresenceSessionOnline(ghost, now))

        val members = listOf(
            WorkspaceMember(uid = "u1", displayName = "Admin", email = "a@gvpl.in", role = "admin", active = true),
            WorkspaceMember(uid = "u2", displayName = "Ghost", email = "g@gvpl.in", role = "staff", active = true)
        )
        val deduped = PresenceEngine.aggregateOnlineUsers(listOf(pc, android, ghost), members, now)
        assertEquals(1, deduped.size)
        assertEquals("u1", deduped[0].uid)
        assertTrue(deduped[0].platforms.contains("web"))
        assertTrue(deduped[0].platforms.contains("android"))
    }

    @Test
    fun valveSerialFormattingAndModePlanning() {
        assertEquals("G260001", ValveSerialCounterEngine.formatValveSerial("G26", 1L, 4))
        assertEquals("G2600042", ValveSerialCounterEngine.formatValveSerial("G26", 42L, 5))
        assertEquals(
            listOf("G260010", "G260011", "G260012"),
            ValveSerialCounterEngine.generateSequentialSerials("G26", 10L, 3, 4)
        )
        assertEquals("AUTO", ValveSerialCounterEngine.normalizeSerialMode("auto"))
        assertEquals("CUSTOM", ValveSerialCounterEngine.normalizeSerialMode("CUSTOM"))
        assertEquals("NONE", ValveSerialCounterEngine.normalizeSerialMode("invalid"))
        assertEquals(
            listOf("C-1", "C-2", "C-3"),
            ValveSerialCounterEngine.parseSerialListText("C-1, C-2\nC-1  C-3")
        )
    }

    @Test
    fun order360WeightedCompletionMatchesWeights() {
        val full = OrderTracking360Engine.computeWeightedCompletion(1.0, 1.0, 1.0, 1.0)
        assertEquals(100, full.weightedPct)
        val partial = OrderTracking360Engine.computeWeightedCompletion(1.0, 0.5, 0.0, 0.0)
        assertEquals(38, partial.weightedPct)
        val rmQc = OrderTracking360Engine.computeWeightedCompletion(1.0, 0.0, 1.0, 0.0)
        assertEquals(35, rmQc.weightedPct)
    }

    @Test
    fun v2vCarryForwardValueAndOverdueSlaAlerts() {
        val parent = OutsourceChallanRecord(
            id = "vc1",
            challanNo = "VC/26-27/001",
            challanDate = "2026-12-01",
            deliveryDate = "2026-12-10",
            expectedReturnDate = "2026-12-10",
            vendorName = "Vendor A Machining",
            prcNo = "PRC/26-27/001",
            productName = "Gate Valve Body 4\"",
            processName = "CNC Turning",
            challanQty = 10.0,
            pendingQty = 10.0,
            rate = 150.0,
            materialValue = 20_000.0,
            status = "PENDING"
        )
        val calc = V2vTransferEngine.computeCarriedMaterialValue(parent, 10.0)
        assertEquals(20_000.0, calc.incomingMaterialValue, 0.01)
        assertEquals(1_500.0, calc.jobWorkCost, 0.01)
        assertEquals(21_500.0, calc.carriedMaterialValue, 0.01)

        val child = V2vTransferEngine.buildChildChallan(
            parentChallan = parent,
            newChallanNo = "VC/26-27/002",
            transferDate = "2026-12-12",
            toVendorName = "Vendor B Coating",
            nextProcessName = "Shot Blasting",
            transferQty = 10.0,
            expectedReturnDate = "2026-12-20",
            nextRate = 80.0
        )
        assertEquals("V2V_TRANSFER", child.transferType)
        assertEquals("vc1", child.sourceChallanId)
        assertEquals(21_500.0, child.carriedMaterialValue, 0.01)
        assertTrue(V2vTransferEngine.isChallanOverdue(parent, "2026-12-15"))
        assertFalse(V2vTransferEngine.isChallanOverdue(parent, "2026-12-08"))

        val so = SalesDocRecord(
            id = "so1",
            docType = "SALES_ORDER",
            docNo = "SO/26-27/001",
            customerName = "Apex Energy",
            itemsJson = """[{"itemName":"Ball Valve 2\"","qty":20,"rate":5000,"uom":"NOS"}]""",
            status = "APPROVED"
        )
        val prc = PrcRecord(
            id = "prc1",
            prcNo = "PRC/26-27/001",
            soNo = "SO/26-27/001",
            productName = "Ball Valve 2\"",
            qty = 8.0,
            status = "IN_PROGRESS"
        )
        val overdueChallan = parent.copy(expectedReturnDate = "2020-01-01", deliveryDate = "2020-01-01")
        val alerts = SmartAlertsEngine.computeAlerts(
            items = listOf(ItemRecord(id = "i1", itemName = "Ball Valve 2\"", stockQty = 5.0, minStockQty = 0.0)),
            prcs = listOf(prc),
            qcRecords = emptyList(),
            configMasters = emptyList(),
            outsourceChallans = listOf(overdueChallan),
            dispatches = emptyList<DispatchRecord>(),
            machineDowntime = emptyList(),
            members = emptyList(),
            salesDocs = listOf(so),
            purchaseDocs = emptyList(),
            qaComplianceRecords = emptyList(),
            gateAndAuditRecords = emptyList(),
            toolingAssets = emptyList(),
            bankingComplianceRecords = emptyList(),
            isAdmin = false
        )
        assertTrue(alerts.any { it.title.contains("Overdue Vendor SLA") })
        assertTrue(alerts.any { it.title.contains("SO Short by 7 pcs") })
    }
}
