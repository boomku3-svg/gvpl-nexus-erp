package com.example

import com.example.data.DispatchRecord
import com.example.data.GvplSalesCatalog
import com.example.data.IbrEngine
import com.example.data.IbrLogRecord
import com.example.data.IbrMoveRecord
import com.example.data.IbrMtcRecord
import com.example.data.ItemRecord
import com.example.data.PrcRecord
import com.example.data.SalesDocRecord
import com.example.data.SnapshotCoercion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashGuardsAndIbrTest {

    @Test
    fun `SnapshotCoercion handles malformed primitives and lists safely`() {
        assertEquals("abc", SnapshotCoercion.str("abc"))
        assertEquals("fallback", SnapshotCoercion.str(null, "fallback"))
        assertEquals(12.5, SnapshotCoercion.dbl("12.5", 0.0), 0.001)
        assertEquals(7.0, SnapshotCoercion.dbl(Double.NaN, 7.0), 0.001)
        assertEquals(4, SnapshotCoercion.intVal("4.9", 0))
        assertTrue(SnapshotCoercion.boolVal("YES", false))
        assertFalse(SnapshotCoercion.boolVal("0", true))
        assertEquals("[{\"text\":\"ok\"}]", SnapshotCoercion.jsonArrayStr("[{\"text\":\"ok\"}]"))
        assertEquals("[]", SnapshotCoercion.jsonArrayStr(null, "[]"))
        assertEquals("[]", SnapshotCoercion.jsonArrayStr(12345, "[]"))
        assertEquals(listOf("u1", "u2"), SnapshotCoercion.members(listOf("u1", "", null, "u2")))
    }

    @Test
    fun `GvplSalesCatalog tolerates corrupt JSON and blank dispatch fields`() {
        assertTrue(GvplSalesCatalog.parseSalesLines("{bad json").isEmpty())
        assertTrue(GvplSalesCatalog.parseChallanBatches("not-array").isEmpty())
        assertTrue(GvplSalesCatalog.parsePackingBatches(null).isEmpty())

        assertEquals(
            "PACKING",
            GvplSalesCatalog.effectiveDispatchType(DispatchRecord(dispatchNo = "PP/25-26/001", recordType = ""))
        )
        assertEquals(
            "DELIVERY_CHALLAN",
            GvplSalesCatalog.effectiveDispatchType(DispatchRecord())
        )
        assertEquals("03", GvplSalesCatalog.nextRevisionNo("02"))
        assertEquals("01", GvplSalesCatalog.nextRevisionNo("bad"))
        assertNotNull(GvplSalesCatalog.parseAnyDate("2026-01-15"))

        val so = SalesDocRecord(
            id = "so-1",
            docType = "SALES_ORDER",
            docNo = "SO/25-26/001",
            customerName = "Apex Valves",
            status = "APPROVED",
            itemsJson = "{broken"
        )
        val lines = GvplSalesCatalog.buildOrderMonitorLines(
            salesOrders = listOf(so),
            items = listOf(ItemRecord(itemName = "15mm Gate Valve 800#", stockQty = 2.0)),
            prcs = listOf(PrcRecord(prcNo = "PRC-1", soNo = "SO/25-26/001", productName = "15mm Gate Valve 800#", status = "RUNNING", qty = 3.0)),
            dispatches = listOf(
                DispatchRecord(
                    recordType = "DELIVERY_CHALLAN",
                    soNo = "SO/25-26/001",
                    itemsJson = "{broken"
                )
            )
        )
        assertEquals(1, lines.size)
        assertEquals("(No items)", lines[0].line.itemName)
    }

    @Test
    fun `IbrEngine calculates size ladder, client lock, and edit or delete guards`() {
        val spec = IbrEngine.parseOrderSpec("15mm Gate Valve 800# A105 FB")
        assertEquals(15, spec.nominalSizeMm)
        assertEquals(20, spec.calculatedForgingMm)
        assertEquals("A105", spec.materialKey)

        assertNotNull(IbrEngine.parseFlexDate("2026-01-15"))
        assertNotNull(IbrEngine.parseFlexDate("15/01/2026"))
        assertTrue(IbrEngine.parseRemarks("{corrupt").isEmpty())
        assertEquals(listOf("https://example.com/mtc.pdf"), IbrEngine.parseDocs("https://example.com/mtc.pdf"))

        val reservedMtc = IbrMtcRecord(
            id = "m1",
            no = "GVPL/IBR/01",
            material = "ASTM A105",
            qty = 10.0,
            used = 2.0,
            description = "20mm Body",
            custodyLocation = "OFFICE",
            clientLock = "BHEL"
        )
        val openMtc = IbrMtcRecord(
            id = "m2",
            no = "GVPL/IBR/02",
            material = "ASTM A105",
            qty = 5.0,
            used = 0.0,
            description = "20mm Body",
            custodyLocation = "OFFICE"
        )

        val summary = IbrEngine.matchForOrderLine("15mm Gate Valve 800# A105 FB", "Reliance", 8.0, listOf(reservedMtc, openMtc))
        assertEquals(5.0, summary.totalAvailable, 0.001)
        assertEquals("Partial Stock", summary.statusLabel)

        val blocked = IbrEngine.validateRelease(reservedMtc, "Reliance", 1.0)
        assertFalse(blocked.allowed)

        val ok = IbrEngine.validateRelease(reservedMtc, "BHEL", 2.0)
        assertTrue(ok.allowed)
        assertEquals("MTC SEND PENDING", ok.assignedStatus)

        assertFalse(IbrEngine.canEditMtc(reservedMtc, emptyList(), true).allowed)
        assertTrue(IbrEngine.canEditMtc(openMtc, emptyList(), true).allowed)
        assertFalse(IbrEngine.canDeleteMtc(openMtc, listOf(IbrLogRecord(id = "l1", mtcId = "m2")), emptyList()).allowed)
        assertFalse(IbrEngine.canDeleteMtc(openMtc, emptyList(), listOf(IbrMoveRecord(id = "mv1", mtcId = "m2", returned = false))).allowed)
    }
}
