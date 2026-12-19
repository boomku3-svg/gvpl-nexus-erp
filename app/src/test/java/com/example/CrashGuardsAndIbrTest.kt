package com.example

import com.example.data.DispatchRecord
import com.example.data.ErpConstants
import com.example.data.GvplSalesCatalog
import com.example.data.GvplUserCatalog
import com.example.data.IbrEngine
import com.example.data.IbrLogRecord
import com.example.data.IbrMoveRecord
import com.example.data.IbrMtcRecord
import com.example.data.ItemRecord
import com.example.data.PrcRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.SnapshotCoercion
import com.example.data.WorkspaceMember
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

    @Test
    fun `Strict IBR detection excludes non-IBR items and isolates mixed SO lines`() {
        assertFalse(IbrEngine.hasPositiveIbrMarker("25mm Calibration Block"))
        assertFalse(IbrEngine.hasPositiveIbrMarker("Fibre Gasket 15mm"))
        assertFalse(IbrEngine.hasPositiveIbrMarker("15mm Non-IBR Gate Valve A105"))
        assertTrue(IbrEngine.hasNonIbrExclusion("15mm NON IBR Gate Valve"))
        assertTrue(IbrEngine.hasPositiveIbrMarker("20mm IBR Gate Valve 800# A105"))
        assertTrue(IbrEngine.hasPositiveIbrMarker("Form III-C Certified Forging"))

        val ibrItem = ItemRecord(id = "i-ibr", itemName = "25mm Globe Valve 800#", category = "IBR Valves", materialGrade = "ASTM A105")
        val commItem = ItemRecord(id = "i-comm", itemName = "15mm Gate Valve 800# A105 FB", category = "Forged Valves", materialGrade = "ASTM A105")
        val items = listOf(ibrItem, commItem)
        assertTrue(IbrEngine.isItemRecordIbr(ibrItem))
        assertFalse(IbrEngine.isItemRecordIbr(commItem))

        val headerIbrSo = SalesDocRecord(
            id = "so-h",
            docType = "SALES_ORDER",
            docNo = "SO/26-27/201",
            remark = "IBR Certificate (Form III-C)"
        )
        val mixedLines = listOf(
            SalesLineItem(itemName = "20mm IBR Gate Valve 800# A105", qty = 6.0),
            SalesLineItem(itemName = "15mm Gate Valve 800# A105 FB", qty = 10.0),
            SalesLineItem(itemName = "25mm Non-IBR Check Valve A105", qty = 4.0)
        )
        assertTrue(IbrEngine.evaluateSalesOrderLineIbr(headerIbrSo, mixedLines[0], mixedLines, items))
        assertFalse(IbrEngine.evaluateSalesOrderLineIbr(headerIbrSo, mixedLines[1], mixedLines, items))
        assertFalse(IbrEngine.evaluateSalesOrderLineIbr(headerIbrSo, mixedLines[2], mixedLines, items))

        val itemMasterLine = SalesLineItem(itemId = "i-ibr", itemName = "25mm Globe Valve 800#", qty = 4.0)
        assertTrue(IbrEngine.evaluateSalesOrderLineIbr(SalesDocRecord(id = "so-im", docType = "SALES_ORDER"), itemMasterLine, listOf(itemMasterLine), items))

        // Unmarked SO lines fall back to SO header IBR tag
        val plainLines = listOf(SalesLineItem(itemName = "40mm Forged Piston Valve A105", qty = 5.0))
        assertTrue(IbrEngine.evaluateSalesOrderLineIbr(headerIbrSo, plainLines[0], plainLines, items))
        assertFalse(IbrEngine.evaluateSalesOrderLineIbr(SalesDocRecord(id = "so-c", docType = "SALES_ORDER"), plainLines[0], plainLines, items))

        // Store / QC / PRC / Challan gating
        assertFalse(IbrEngine.isStoreOrQcIbr("15mm Gate Valve 800# A105 FB", "Commercial batch", items))
        assertFalse(IbrEngine.isStoreOrQcIbr("15mm Non-IBR Body", "", items))
        assertTrue(IbrEngine.isStoreOrQcIbr("25mm Globe Valve 800#", "", items))
        assertTrue(IbrEngine.isStoreOrQcIbr("20mm Forging", "IBR Form 3C", items))

        assertFalse(IbrEngine.isPrcIbr(PrcRecord(prcNo = "PRC-1", productName = "15mm Gate Valve 800# A105 FB"), items))
        assertTrue(IbrEngine.isPrcIbr(PrcRecord(prcNo = "PRC-2", productName = "25mm Globe Valve 800#"), items))
        assertTrue(IbrEngine.isPrcIbr(PrcRecord(prcNo = "PRC-3", productName = "15mm Valve", remark = "IBR Form III-C"), items))
    }

    @Test
    fun `Admin preset grants full RWMDA permissions and protects bootstrapped owner email`() {
        assertEquals("boomku3@gmail.com", ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL)
        val adminPreset = GvplUserCatalog.buildRolePreset("admin")
        val allPages = GvplUserCatalog.GENERAL_PERMISSION_MODULES.flatMap { it.pages }
        val allReports = GvplUserCatalog.REPORT_PERMISSION_MODULES.flatMap { it.reports }
        assertTrue(allPages.isNotEmpty())
        assertTrue(allReports.isNotEmpty())
        allPages.forEach { page ->
            val expected = if (page.hasApprove) "RWMDA" else "RWMD"
            assertEquals("Page ${page.key} must have full $expected access for admin", expected, adminPreset[page.key])
        }
        allReports.forEach { rpt ->
            assertEquals("Report ${rpt.key} must have R access for admin", "R", adminPreset[rpt.key])
        }

        val restrictedMember = WorkspaceMember(
            uid = "u-admin",
            email = "admin2@gvpl.in",
            role = "admin",
            active = true,
            permissions = mapOf("_mode" to "READ_ONLY")
        )
        assertTrue(GvplUserCatalog.hasPermission(restrictedMember, true, "gen:store:grn", 'D'))
        assertTrue(GvplUserCatalog.hasPermission(restrictedMember, true, "gen:purchase:purchase_order", 'A'))
    }
}

