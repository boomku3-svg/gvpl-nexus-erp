package com.example

import com.example.data.BomDefinitionRecord
import com.example.data.ConfigMasterRecord
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.QcRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NbterpParityWorkflowTest {

    @Test
    fun `PRC required materials and process route round-trip cleanly from Item Workbench`() {
        val fgItem = ItemRecord(
            id = "fg-1",
            itemType = "FINISH_GOODS",
            itemCode = "GV-25-800",
            itemName = "25mm Gate Valve 800# A105",
            uom = "NOS",
            weightKg = 4.2
        )
        val rmItem = ItemRecord(
            id = "rm-1",
            itemType = "RAW_MATERIAL",
            itemCode = "RM-A105-32",
            itemName = "ASTM A105 Round Bar 32mm",
            uom = "KGS",
            price = 185.0
        )
        val wb = ItemWorkbenchCatalog.WorkbenchData(
            processes = listOf(
                ItemWorkbenchCatalog.ProcessRow(seq = 1, processNo = "P01", processName = "Cutting"),
                ItemWorkbenchCatalog.ProcessRow(seq = 2, processNo = "P02", processName = "Forging"),
                ItemWorkbenchCatalog.ProcessRow(seq = 3, processNo = "P03", processName = "Finish Machining")
            ),
            bomMaterials = listOf(
                ItemWorkbenchCatalog.MaterialRow(
                    partCode = "RM-A105-32",
                    componentName = "ASTM A105 Round Bar 32mm",
                    requiredQty = 2.5,
                    uom = "KGS",
                    unitCost = 185.0,
                    requiredInProcess = "Cutting"
                )
            ),
            inspectionParams = listOf(
                ItemWorkbenchCatalog.InspectionParamRow(
                    paramName = "Bore Diameter",
                    specification = "25.00 mm",
                    tolerance = "+/- 0.05",
                    checkMethod = "Vernier Caliper",
                    sampleFreq = "5 Pcs / Lot",
                    stageName = "Finish Machining"
                )
            )
        )
        val bomDef = BomDefinitionRecord(
            id = "bom-1",
            parentItemId = fgItem.id,
            parentItemName = fgItem.itemName,
            workbenchJson = ItemWorkbenchCatalog.serialize(wb)
        )
        val prc = PrcRecord(
            id = "prc-1",
            prcNo = "PRC/26-27/101",
            productName = fgItem.itemName,
            qty = 20.0,
            currentStage = "Cutting",
            status = "IN_PROGRESS",
            stageStockQty = 20.0
        )
        val stagesCfg = listOf(
            ConfigMasterRecord(id = "s1", masterType = "PROCESS_STAGE", name = "Forging", category = "Forging", status = "ACTIVE")
        )

        val hydratedMats = ProductionCatalog.buildDefaultPrcMaterials(prc, listOf(fgItem, rmItem), listOf(bomDef))
        assertEquals(1, hydratedMats.size)
        assertEquals("ASTM A105 Round Bar 32mm", hydratedMats[0].itemName)
        assertEquals(50.0, hydratedMats[0].requiredQty, 0.001)
        assertEquals("Cutting", hydratedMats[0].requiredInProcess)

        val serializedMats = ProductionCatalog.serializePrcRequiredMaterials(hydratedMats)
        val parsedMats = ProductionCatalog.parsePrcRequiredMaterials(serializedMats)
        assertEquals(hydratedMats, parsedMats)

        val route = ProductionCatalog.buildDefaultPrcRoute(prc, listOf(fgItem, rmItem), listOf(bomDef), stagesCfg)
        assertEquals(listOf("Cutting", "Forging", "Finish Machining"), route.map { it.processName })
        assertTrue(route[0].isInitial)
        assertTrue(route[1].isOutsource)

        val parsedRoute = ProductionCatalog.parsePrcProcessRoute(ProductionCatalog.serializePrcProcessRoute(route))
        assertEquals(route, parsedRoute)

        val resolvedWb = ItemWorkbenchCatalog.resolveWorkbench(fgItem.itemName, listOf(fgItem, rmItem), listOf(bomDef))
        assertNotNull(resolvedWb)
        val qcRows = ItemWorkbenchCatalog.toQcParameterRows(resolvedWb!!.inspectionParams, "Finish Machining")
        assertEquals(1, qcRows.size)
        assertEquals("-0.05", qcRows[0].tolMin)
        assertEquals("+0.05", qcRows[0].tolMax)
    }

    @Test
    fun `StageBoard computes 4-metric In, OK, PendingQC and Stock accurately`() {
        val prcs = listOf(
            PrcRecord(
                id = "p1",
                prcNo = "PRC/26-27/1",
                currentStage = "Finish Machining",
                qty = 40.0,
                completedQty = 10.0,
                pendingQcQty = 5.0,
                stageStockQty = 25.0,
                status = "IN_PROGRESS"
            )
        )
        val logs = listOf(
            ProcessLogRecord(
                id = "l1",
                prcId = "p1",
                prcNo = "PRC/26-27/1",
                stageName = "Ruff Machining",
                nextStage = "Finish Machining",
                actionType = "MOVEMENT",
                acceptedQty = 30.0
            ),
            ProcessLogRecord(
                id = "l2",
                prcId = "p1",
                prcNo = "PRC/26-27/1",
                stageName = "Finish Machining",
                actionType = "ACCEPT",
                acceptedQty = 12.0
            )
        )
        val cards = ProductionCatalog.computeStageBoardCards(
            configMasters = emptyList(),
            prcs = prcs,
            qcRecords = emptyList<QcRecord>(),
            processLogs = logs
        )
        val finishCard = cards.firstOrNull { it.stageName == "Finish Machining" }
        assertNotNull(finishCard)
        assertEquals(30.0, finishCard!!.inQty, 0.001)
        assertEquals(12.0, finishCard.okQty, 0.001)
        assertEquals(5.0, finishCard.pendingQc, 0.001)
        assertEquals(25.0, finishCard.stock, 0.001)
        assertEquals(1, finishCard.activePrcCount)
    }
}
