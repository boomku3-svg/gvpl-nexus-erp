package com.example

import com.example.data.BomDefinitionRecord
import com.example.data.ConfigMasterRecord
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.QcRecord
import com.example.data.StoreCatalog
import com.example.data.StoreLineItem
import com.example.data.StoreTxnRecord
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
        assertEquals(30.0, finishCard.stock, 0.001)
        assertEquals(1, finishCard.activePrcCount)

        val partialPrc = PrcRecord(
            id = "p_part",
            prcNo = "PRC/26-27/2",
            currentStage = "Cutting",
            qty = 100.0,
            stageStockQty = 90.0,
            status = "IN_PROGRESS"
        )
        val partialLogs = listOf(
            ProcessLogRecord(
                id = "pl1",
                prcId = "p_part",
                prcNo = "PRC/26-27/2",
                stageName = "Cutting",
                nextStage = "Cutting",
                actionType = "LOG",
                acceptedQty = 100.0
            ),
            ProcessLogRecord(
                id = "pl2",
                prcId = "p_part",
                prcNo = "PRC/26-27/2",
                stageName = "Cutting",
                nextStage = "Forging",
                actionType = "MOVEMENT",
                acceptedQty = 10.0
            )
        )
        val splitCards = ProductionCatalog.computeStageBoardCards(emptyList(), listOf(partialPrc), emptyList(), partialLogs)
        val cuttingCard = splitCards.firstOrNull { it.stageName == "Cutting" }
        val forgingCard = splitCards.firstOrNull { it.stageName == "Forging" }
        assertEquals(100.0, cuttingCard?.inQty ?: 0.0, 0.001)
        assertEquals(0.0, cuttingCard?.okQty ?: -1.0, 0.001)
        assertEquals(90.0, cuttingCard?.stock ?: 0.0, 0.001)
        assertEquals(10.0, forgingCard?.inQty ?: 0.0, 0.001)
        assertEquals(0.0, forgingCard?.okQty ?: -1.0, 0.001)
        assertEquals(10.0, forgingCard?.stock ?: 0.0, 0.001)
    }

    @Test
    fun `StoreCatalog pro-rates multi-line returns, deducts 4-way inspection loss, sorts chronologically, and retains negative batches`() {
        val txns = listOf(
            StoreTxnRecord(
                id = "ti-1",
                txnType = "TOOL_ISSUE",
                docNo = "TIS/00001",
                txnDate = "02-05-2026",
                itemName = "End Mill 10mm (+1 more)",
                qty = 9.0,
                returnQty = 6.0, // 5 returned on line 1, 1 returned on line 2
                status = "PENDING_RETURN",
                lineItemsText = StoreCatalog.serializeStoreLineItems(
                    listOf(
                        StoreLineItem(id = "1", itemName = "End Mill 10mm", location = "Tool Crib", rack = "TC-2", heatBatchNo = "H-EM", qty = 5.0),
                        StoreLineItem(id = "2", itemName = "Carbide Insert CNMG", location = "Tool Crib", rack = "TC-1", heatBatchNo = "H-TC1", qty = 4.0)
                    )
                )
            ),
            StoreTxnRecord(
                id = "ins-1",
                txnType = "INSPECTION",
                docNo = "IIR/26-27/001",
                txnDate = "05-05-2026",
                itemName = "Carbide Insert CNMG",
                location = "Tool Crib",
                rack = "TC-1",
                heatBatchNo = "H-TC1",
                qty = 3.0,
                acceptedQty = 1.0,
                rejectedQty = 0.0,
                missedQty = 1.0,
                scrapQty = 1.0,
                status = "COMPLETED"
            ),
            // Placed out of chronological order with April date before May entries
            StoreTxnRecord(
                id = "op-1",
                txnType = "OPENING_STOCK",
                docNo = "OP/26-27/001",
                txnDate = "28-04-2026",
                itemName = "Carbide Insert CNMG",
                location = "Tool Crib",
                rack = "TC-1",
                heatBatchNo = "H-TC1",
                qty = 10.0,
                status = "COMPLETED"
            )
        )

        val batches = StoreCatalog.computeBatchStockForItem("Carbide Insert CNMG", txns)
        assertEquals(1, batches.size)
        assertEquals(5.0, batches[0].availableQty, 0.001)

        val ledger = StoreCatalog.computeItemHistoryLedger("Carbide Insert CNMG", txns)
        assertEquals(3, ledger.rows.size)
        // Verify chronological order across month boundary (28-04 -> 02-05 -> 05-05)
        assertEquals("28-04-2026", ledger.rows[0].txnDate)
        assertEquals("02-05-2026", ledger.rows[1].txnDate)
        assertEquals("05-05-2026", ledger.rows[2].txnDate)
        assertEquals(5.0, ledger.closingStock, 0.001)

        // Negative batch retention
        val negBatches = StoreCatalog.computeBatchStockForItem(
            "Brass Rod 12mm",
            listOf(
                StoreTxnRecord(
                    id = "rm-over",
                    txnType = "RM_ISSUE",
                    docNo = "ISU/00002",
                    txnDate = "07-05-2026",
                    itemName = "Brass Rod 12mm",
                    location = "Main Store",
                    rack = "RM-B1",
                    heatBatchNo = "H-BR",
                    qty = 5.0
                )
            )
        )
        assertEquals(1, negBatches.size)
        assertEquals(-5.0, negBatches[0].availableQty, 0.001)
    }

    @Test
    fun `Unsaved ItemWorkbenchCatalog buildDefault leaves processes packing and inspection params empty`() {
        val unsavedItem = ItemRecord(
            id = "fg-unsaved",
            itemType = "FINISH_GOODS",
            itemCode = "GV-NEW-50",
            itemName = "50mm Globe Valve",
            uom = "NOS",
            weightKg = 3.4,
            bomSummary = "ASTM A216 WCB Body::1"
        )
        val wb = ItemWorkbenchCatalog.buildDefault(unsavedItem, null, listOf(unsavedItem), emptyList())
        assertTrue(wb.processes.isEmpty())
        assertTrue(wb.processDetails.isEmpty())
        assertTrue(wb.packingStandards.isEmpty())
        assertTrue(wb.inspectionParams.isEmpty())
        assertEquals(1, wb.bomMaterials.size)
        assertEquals("ASTM A216 WCB Body", wb.bomMaterials[0].componentName)
    }
}

