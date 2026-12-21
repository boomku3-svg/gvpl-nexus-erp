package com.example

import com.example.data.DispatchRecord
import com.example.data.ErpValidation
import com.example.data.ItemCountersSync
import com.example.data.ItemRecord
import com.example.data.PackingBatchRow
import com.example.data.PrcRecord
import com.example.data.ProductionCatalog
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PackingDispatchMrpGateTest {

    private val fgName = "15MM GATE VALVE 800# A-105"
    private val bodyName = "15MM BODY 800# A-105"
    private val studName = "M10 STUD BOLT B7"

    @Test
    fun packingAndDeliveryChallanBlockReuseOfPackedBatchAndMissingStockOrQc() {
        val fgItem = ItemRecord(
            id = "fg-1",
            itemCode = "FG-15GV",
            itemName = fgName,
            itemType = "FINISH_GOODS",
            stockQty = 0.0,
            demandQty = 25.0,
            bomSummary = "$bodyName::1\n$studName::4"
        )
        val prc = PrcRecord(
            id = "prc-1",
            prcNo = "PRC/26-27/1",
            batchNo = "B-2601",
            productName = fgName,
            qty = 25.0,
            completedQty = 25.0,
            status = "COMPLETED"
        )
        val qcPass = QcRecord(
            id = "qc-1",
            qcModule = "FINAL_INSPECTION",
            testCategory = "FINAL_INSPECTION",
            result = "PASS",
            productName = fgName,
            acceptedQty = 25.0,
            inspectedQty = 25.0
        )
        val existingPacking = DispatchRecord(
            id = "pk-1",
            recordType = "PACKING",
            dispatchNo = "PK/26-27/1",
            soNo = "SO/26-27/1",
            prcNo = "PRC/26-27/1",
            productName = fgName,
            totalQty = 25.0,
            batchDetailsJson = """[{"batchNo":"B-2601","currentStock":25,"packingQty":25}]""",
            status = "PACKED"
        )
        val existingDc = DispatchRecord(
            id = "dc-1",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/1",
            soNo = "SO/26-27/1",
            prcNo = "PRC/26-27/1",
            productName = fgName,
            totalQty = 25.0,
            itemsJson = """[{"itemName":"$fgName","qty":25}]""",
            batchDetailsJson = """[{"batchNo":"B-2601","boxQty":25}]""",
            status = "DISPATCHED"
        )
        val dispatches = listOf(existingPacking, existingDc)

        // All 25 NOS from PRC/26-27/1 (B-2601) are already packed -> no unpacked batches left
        val unpacked = ErpValidation.computeUnpackedPrcBatches(
            productName = fgName,
            items = listOf(fgItem),
            prcs = listOf(prc),
            dispatches = dispatches
        )
        assertTrue(unpacked.isEmpty())

        // Trying to pack 10 NOS for SO/26-27/2 must be hard-blocked
        val packingErr = ErpValidation.evaluatePackingGate(
            productName = fgName,
            packingQty = 10.0,
            batches = listOf(PackingBatchRow(batchNo = "B-2601", currentStock = 25.0, packingQty = 10.0)),
            items = listOf(fgItem),
            prcs = listOf(prc),
            qcRecords = listOf(qcPass),
            dispatches = dispatches
        )
        assertNotNull(packingErr)
        assertTrue(packingErr!!.contains("0 unpacked"))

        // Trying to dispatch 10 NOS with 0 FG stock and 0 remaining QC PASS must be blocked for both stock & QC
        val dcErrors = ErpValidation.evaluateDeliveryChallanGate(
            dcLines = listOf(fgName to 10.0),
            items = listOf(fgItem),
            qcRecords = listOf(qcPass),
            dispatches = dispatches
        )
        assertTrue(dcErrors.any { it.contains("Stock Gate Blocked") })
        assertTrue(dcErrors.any { it.contains("QC Gate Blocked") })
    }

    @Test
    fun editingExistingDeliveryChallanCreditsBackPreviousQtyAndDoesNotSelfBlock() {
        val fgItem = ItemRecord(
            id = "fg-1",
            itemCode = "FG-15GV",
            itemName = fgName,
            itemType = "FINISH_GOODS",
            stockQty = 0.0
        )
        val qcPass = QcRecord(
            id = "qc-1",
            qcModule = "HYDRO_NDT",
            testCategory = "HYDRO_PNEUMATIC",
            result = "PASS",
            productName = fgName,
            acceptedQty = 25.0,
            inspectedQty = 25.0
        )
        val existingDc = DispatchRecord(
            id = "dc-1",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/1",
            soNo = "SO/26-27/1",
            productName = fgName,
            totalQty = 25.0,
            itemsJson = """[{"itemName":"$fgName","qty":25}]""",
            status = "DISPATCHED"
        )

        val errors = ErpValidation.evaluateDeliveryChallanGate(
            dcLines = listOf(fgName to 25.0),
            items = listOf(fgItem),
            qcRecords = listOf(qcPass),
            dispatches = listOf(existingDc),
            excludeDispatchId = "dc-1"
        )
        assertTrue("Expected no self-block when editing existing DC, got: $errors", errors.isEmpty())
    }

    @Test
    fun mrpZerosCompletedSoDemandAndDeductsPackedPrcQty() {
        val items = listOf(
            ItemRecord(
                id = "fg-1",
                itemCode = "FG-15GV",
                itemName = fgName,
                itemType = "FINISH_GOODS",
                stockQty = 0.0,
                demandQty = 25.0, // stale cached demand must be ignored when salesDocs are passed
                bomSummary = "$bodyName::1\n$studName::4"
            ),
            ItemRecord(id = "rm-body", itemCode = "RM-BODY", itemName = bodyName, itemType = "RAW_MATERIAL", stockQty = 0.0),
            ItemRecord(id = "rm-stud", itemCode = "RM-STUD", itemName = studName, itemType = "RAW_MATERIAL", stockQty = 0.0)
        )
        val openPrc = PrcRecord(
            id = "prc-1",
            prcNo = "PRC/26-27/1",
            batchNo = "B-2601",
            productName = fgName,
            qty = 25.0,
            completedQty = 0.0, // still marked open, but covered by PK/26-27/1
            status = "IN_PROGRESS"
        )
        val completedSalesDocs = listOf(
            SalesDocRecord(
                id = "so-1",
                docType = "SALES_ORDER",
                docNo = "SO/26-27/1",
                status = "COMPLETED",
                itemsJson = """[{"itemName":"$fgName","qty":25}]"""
            ),
            SalesDocRecord(
                id = "so-2",
                docType = "SALES_ORDER",
                docNo = "SO/26-27/2",
                status = "COMPLETED",
                itemsJson = """[{"itemName":"$fgName","qty":10}]"""
            )
        )
        val packing = DispatchRecord(
            id = "pk-1",
            recordType = "PACKING",
            dispatchNo = "PK/26-27/1",
            prcNo = "PRC/26-27/1",
            productName = fgName,
            totalQty = 25.0,
            batchDetailsJson = """[{"batchNo":"B-2601","currentStock":25,"packingQty":25}]""",
            status = "PACKED"
        )

        val rows = ProductionCatalog.computeMrpRows(
            items = items,
            prcs = listOf(openPrc),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            salesDocs = completedSalesDocs,
            dispatches = listOf(packing)
        )
        val bodyRow = rows.first { it.itemName == bodyName }
        val studRow = rows.first { it.itemName == studName }
        assertEquals(0.0, bodyRow.demand, 0.001)
        assertEquals(0.0, bodyRow.netShortage, 0.001)
        assertEquals(0.0, studRow.demand, 0.001)
        assertEquals(0.0, studRow.netShortage, 0.001)
    }

    @Test
    fun mrpComputesExactChildBomDemandForOpenPendingSalesOrder() {
        val items = listOf(
            ItemRecord(
                id = "fg-1",
                itemCode = "FG-15GV",
                itemName = fgName,
                itemType = "FINISH_GOODS",
                stockQty = 0.0,
                demandQty = 0.0,
                bomSummary = "$bodyName::1\n$studName::4"
            ),
            ItemRecord(id = "rm-body", itemCode = "RM-BODY", itemName = bodyName, itemType = "RAW_MATERIAL", stockQty = 0.0),
            ItemRecord(id = "rm-stud", itemCode = "RM-STUD", itemName = studName, itemType = "RAW_MATERIAL", stockQty = 0.0)
        )
        val pendingSo = SalesDocRecord(
            id = "so-3",
            docType = "SALES_ORDER",
            docNo = "SO/26-27/3",
            status = "PENDING",
            itemsJson = """[{"itemName":"$fgName","qty":10}]"""
        )

        val rows = ProductionCatalog.computeMrpRows(
            items = items,
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = emptyList(),
            salesDocs = listOf(pendingSo),
            dispatches = emptyList()
        )
        val bodyRow = rows.first { it.itemName == bodyName }
        val studRow = rows.first { it.itemName == studName }
        assertEquals(10.0, bodyRow.demand, 0.001)
        assertEquals(10.0, bodyRow.netShortage, 0.001)
        assertEquals(40.0, studRow.demand, 0.001)
        assertEquals(40.0, studRow.netShortage, 0.001)
    }

    @Test
    fun packingPassesOnlyWhenUnpackedStockAndFinalQcPassBothExist() {
        val fgItem = ItemRecord(
            id = "fg-1",
            itemCode = "FG-15GV",
            itemName = fgName,
            itemType = "FINISH_GOODS",
            stockQty = 10.0
        )
        val prc = PrcRecord(
            id = "prc-2",
            prcNo = "PRC/26-27/2",
            batchNo = "B-2602",
            productName = fgName,
            qty = 10.0,
            completedQty = 10.0,
            status = "COMPLETED"
        )
        val qcPass = QcRecord(
            id = "qc-2",
            qcModule = "PDI",
            testCategory = "FINAL_INSPECTION",
            result = "PASS",
            productName = fgName,
            acceptedQty = 10.0,
            inspectedQty = 10.0
        )
        assertNull(
            ErpValidation.evaluatePackingGate(
                productName = fgName,
                packingQty = 10.0,
                batches = listOf(PackingBatchRow(batchNo = "B-2602", currentStock = 10.0, packingQty = 10.0)),
                items = listOf(fgItem),
                prcs = listOf(prc),
                qcRecords = listOf(qcPass),
                dispatches = emptyList()
            )
        )
    }

    @Test
    fun salesOrderLifecycleImmediatelyUpdatesItemMasterOrderDemandAndMrp() {
        val fg25 = "25MM GATE VALVE 800# A-105"
        val body25 = "25MM BODY 800# A-105"
        val stud25 = "M12 STUD BOLT B7"

        // Carry stale cached demandQty = 99.0 to ensure live recalculation ignores stale counters
        val items = listOf(
            ItemRecord(
                id = "fg-25",
                itemCode = "FG-25GV",
                itemName = fg25,
                itemType = "FINISH_GOODS",
                stockQty = 0.0,
                minStockQty = 0.0,
                demandQty = 99.0,
                bomSummary = "$body25::1\n$stud25::4"
            ),
            ItemRecord(id = "rm-b25", itemCode = "RM-B25", itemName = body25, itemType = "RAW_MATERIAL", stockQty = 0.0),
            ItemRecord(id = "rm-s25", itemCode = "RM-S25", itemName = stud25, itemType = "RAW_MATERIAL", stockQty = 0.0)
        )

        fun assertDemandState(
            salesDocs: List<SalesDocRecord>,
            expectedFg: Double,
            expectedBody: Double,
            expectedStud: Double
        ) {
            val counters = ItemCountersSync.computeExpectedItemCounters(
                items = items,
                purchaseDocs = emptyList(),
                prcOrders = emptyList(),
                qcRecords = emptyList(),
                salesDocs = salesDocs,
                dispatchRecords = emptyList(),
                storeTxns = emptyList()
            )
            val orderDemand = ProductionCatalog.computeOrderDemandRows(
                items = items,
                prcs = emptyList(),
                salesDocs = salesDocs,
                dispatches = emptyList()
            )
            val mrp = ProductionCatalog.computeMrpRows(
                items = items,
                prcs = emptyList(),
                purchaseDocs = emptyList(),
                storeTxns = emptyList(),
                salesDocs = salesDocs,
                dispatches = emptyList()
            )
            val liveTotal = ProductionCatalog.computeLiveOpenDemandByItem(salesDocs, emptyList()).values.sum()

            assertEquals(expectedFg, counters["fg-25"]?.demandQty ?: -1.0, 0.001)
            assertEquals(expectedFg, orderDemand.first { it.id == "fg-25" }.totalDemand, 0.001)
            assertEquals(expectedFg, orderDemand.first { it.id == "fg-25" }.shortageQty, 0.001)
            assertEquals(expectedFg, mrp.first { it.id == "fg-25" }.demand, 0.001)
            assertEquals(expectedBody, mrp.first { it.id == "rm-b25" }.demand, 0.001)
            assertEquals(expectedStud, mrp.first { it.id == "rm-s25" }.demand, 0.001)
            assertEquals(expectedFg, liveTotal, 0.001)
        }

        // 1. Add pending Sales Order for 10 NOS
        assertDemandState(
            salesDocs = listOf(
                SalesDocRecord(
                    id = "so-life",
                    docType = "SALES_ORDER",
                    docNo = "SO/26-27/10",
                    status = "PENDING",
                    itemsJson = """[{"itemName":"$fg25","qty":10}]"""
                )
            ),
            expectedFg = 10.0,
            expectedBody = 10.0,
            expectedStud = 40.0
        )

        // 2. Edit quantity down to 4 NOS
        assertDemandState(
            salesDocs = listOf(
                SalesDocRecord(
                    id = "so-life",
                    docType = "SALES_ORDER",
                    docNo = "SO/26-27/10",
                    status = "APPROVED",
                    itemsJson = """[{"itemName":"$fg25","qty":4}]"""
                )
            ),
            expectedFg = 4.0,
            expectedBody = 4.0,
            expectedStud = 16.0
        )

        // 3. Status changes to CANCELLED, SHORT_CLOSED, or COMPLETED zero demand
        listOf("CANCELLED", "SHORT_CLOSED", "COMPLETED").forEach { status ->
            assertDemandState(
                salesDocs = listOf(
                    SalesDocRecord(
                        id = "so-life",
                        docType = "SALES_ORDER",
                        docNo = "SO/26-27/10",
                        status = status,
                        itemsJson = """[{"itemName":"$fg25","qty":4}]"""
                    )
                ),
                expectedFg = 0.0,
                expectedBody = 0.0,
                expectedStud = 0.0
            )
        }

        // 4. Delete order -> immediate 0 demand everywhere despite stale cached demandQty = 99.0
        assertDemandState(
            salesDocs = emptyList(),
            expectedFg = 0.0,
            expectedBody = 0.0,
            expectedStud = 0.0
        )
    }
}
