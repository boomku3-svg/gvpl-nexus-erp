package com.example

import com.example.data.ChallanBatchRow
import com.example.data.DispatchLogisticsMeta
import com.example.data.DispatchRecord
import com.example.data.ErpValidation
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.PackingBatchRow
import com.example.data.PackingDispatchEngine
import com.example.data.PodStatus
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.SalesValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PackingDispatchEngineTest {

    private fun makeLine(
        itemId: String = "fg_1",
        itemCode: String = "FG-GV-25",
        itemName: String = "Gate Valve 25MM",
        qty: Double = 20.0,
        price: Double = 1200.0
    ) = SalesLineItem(
        itemId = itemId,
        itemCode = itemCode,
        itemName = itemName,
        partDrgNo = "DRG-25",
        materialGrade = "A105",
        hsnCode = "84818030",
        uom = "NOS",
        fgWeightKg = 2.5,
        qty = qty,
        price = price,
        gstPercent = 18.0,
        revisionNo = "00",
        drawingReceipt = "YES",
        deliveryDate = "2026-07-15"
    )

    private fun makeSo(lines: List<SalesLineItem>) = SalesDocRecord(
        id = "so_1",
        docType = "SALES_ORDER",
        docNo = "SO/26-27/101",
        docDate = "2026-06-10",
        customerName = "Titan Flow Controls",
        customerGstin = "24AABCT1234E1Z5",
        currency = "INR",
        gstType = "LOCAL",
        refNo = "PO-901",
        refDate = "2026-06-09",
        deliveryDate = "2026-07-15",
        feasibleStatus = "FEASIBLE",
        status = "APPROVED",
        itemsJson = GvplSalesCatalog.serializeSalesLines(lines)
    )

    private val fgItem1 = ItemRecord(
        id = "fg_1",
        itemType = "FINISH_GOODS",
        itemCode = "FG-GV-25",
        itemName = "Gate Valve 25MM",
        category = "Gate Valve",
        uom = "NOS",
        stockQty = 40.0,
        weightKg = 2.5,
        price = 1200.0,
        gstPercent = 18.0
    )

    private val fgItem2 = ItemRecord(
        id = "fg_2",
        itemType = "FINISH_GOODS",
        itemCode = "FG-BV-15",
        itemName = "Ball Valve 15MM",
        category = "Ball Valve",
        uom = "NOS",
        stockQty = 25.0,
        weightKg = 1.5,
        price = 800.0,
        gstPercent = 18.0
    )

    private val qcPass1 = QcRecord(
        id = "qc_1",
        qcModule = "FINAL_INSPECTION",
        testCategory = "FINAL_INSPECTION",
        reportNo = "FQ/26-27/11",
        productName = "Gate Valve 25MM",
        acceptedQty = 40.0,
        inspectedQty = 40.0,
        result = "PASS"
    )

    private val prc1 = PrcRecord(
        id = "prc_1",
        prcNo = "PRC/26-27/51",
        soNo = "SO/26-27/101",
        productName = "Gate Valve 25MM",
        qty = 30.0,
        completedQty = 30.0,
        batchNo = "B-2651",
        status = "COMPLETED"
    )

    private val prc2 = PrcRecord(
        id = "prc_2",
        prcNo = "PRC/26-27/52",
        soNo = "SO/26-27/101",
        productName = "Ball Valve 15MM",
        qty = 20.0,
        completedQty = 20.0,
        batchNo = "B-2652",
        status = "COMPLETED"
    )

    @Test
    fun partialAndMultiChallanPackingToDcReturnsRemainingQtyAndBlocksOverDispatch() {
        val so = makeSo(listOf(makeLine(qty = 25.0)))
        val packing = DispatchRecord(
            id = "pk_1",
            recordType = "PACKING",
            dispatchNo = "PP/26-27/10",
            dispatchDate = "2026-06-20",
            soNo = "SO/26-27/101",
            prcNo = "PRC/26-27/51",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            qtyPerBox = 5.0,
            boxCount = 4,
            totalQty = 20.0,
            netWeightKg = 50.0,
            grossWeightKg = 54.0,
            batchDetailsJson = """[{"batchNo":"B-2651","currentStock":30,"packingQty":20}]""",
            status = "PACKED"
        )
        val dc1 = DispatchRecord(
            id = "dc_1",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/10",
            dispatchDate = "2026-06-21",
            soNo = "SO/26-27/101",
            prcNo = "PRC/26-27/51",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            totalQty = 12.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 12.0))),
            batchDetailsJson = """[{"location":"FG Store","batchNo":"B-2651","stock":20,"boxQty":12}]""",
            boxDetailsText = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
                "Wooden Crate 1-3",
                DispatchLogisticsMeta(packingNo = "PP/26-27/10")
            ),
            status = "DISPATCHED",
            remark = "From Packing PP/26-27/10"
        )
        val cancelledDc = dc1.copy(
            id = "dc_c",
            dispatchNo = "DC/26-27/10-X",
            totalQty = 8.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 8.0))),
            status = "CANCELLED"
        )

        val consumption = PackingDispatchEngine.computePackingSlipConsumption(packing, listOf(packing, dc1, cancelledDc))
        assertEquals(20.0, consumption.packedQty, 0.001)
        assertEquals(12.0, consumption.dispatchedQty, 0.001)
        assertEquals(8.0, consumption.remainingQty, 0.001)
        assertEquals(listOf("DC/26-27/10"), consumption.linkedChallanNos)

        val result = PackingDispatchEngine.buildChallanPrefillFromPacking(
            packing = packing,
            allDispatches = listOf(packing, dc1, cancelledDc),
            allSalesDocs = listOf(so),
            items = listOf(fgItem1),
            prcs = listOf(prc1)
        )
        val prefill = result.prefill
        assertEquals(8.0, prefill.totalQty, 0.001)
        assertEquals(2, prefill.boxCount)
        assertEquals(20.0, prefill.netWeightKg, 0.001)
        assertEquals(21.6, prefill.grossWeightKg, 0.001)
        val dc2Batches = GvplSalesCatalog.parseChallanBatches(prefill.batchDetailsJson)
        assertEquals(1, dc2Batches.size)
        assertEquals("B-2651", dc2Batches[0].batchNo)
        assertEquals(8.0, dc2Batches[0].boxQty, 0.001)

        val overDc = prefill.copy(
            id = "",
            dispatchNo = "DC/26-27/11",
            dispatchDate = "2026-06-22",
            totalQty = 9.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 9.0))),
            batchDetailsJson = """[{"location":"FG Store","batchNo":"B-2651","stock":18,"boxQty":9}]"""
        )
        val saveRes = SalesValidation.validateDispatchSave(
            dsp = overDc,
            existingDispatches = listOf(packing, dc1),
            allSalesDocs = listOf(so),
            items = listOf(fgItem1),
            prcs = listOf(prc1),
            qcRecords = listOf(qcPass1)
        )
        assertFalse(saveRes.valid)
        assertTrue(saveRes.errors.any { it.contains("exceeds remaining Packing Slip PP/26-27/10 balance") })
    }

    @Test
    fun soRemainingPrefillSkipsFulfilledLinesAllocatesRealBatchesAndRejectsSyntheticSoBatches() {
        val so = makeSo(
            listOf(
                makeLine(itemName = "Gate Valve 25MM", qty = 10.0),
                makeLine(itemId = "fg_2", itemCode = "FG-BV-15", itemName = "Ball Valve 15MM", qty = 12.0)
            )
        )
        val prevDc = DispatchRecord(
            id = "dc_prev",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/21",
            soNo = "SO/26-27/101",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            totalQty = 10.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(itemName = "Gate Valve 25MM", qty = 10.0))),
            batchDetailsJson = """[{"location":"FG Store","batchNo":"B-2651","stock":30,"boxQty":10}]""",
            status = "DISPATCHED"
        )

        val plan = PackingDispatchEngine.buildChallanPrefillFromSoRemaining(
            so = so,
            dispatches = listOf(prevDc),
            items = listOf(fgItem1, fgItem2),
            prcs = listOf(prc1, prc2)
        )
        assertEquals(1, plan.skippedCount)
        assertEquals(1, plan.lines.size)
        assertEquals("Ball Valve 15MM", plan.lines[0].itemName)
        assertEquals(12.0, plan.remainingTotalQty, 0.001)
        assertEquals(1, plan.batches.size)
        assertEquals("B-2652", plan.batches[0].batchNo)
        assertEquals(12.0, plan.batches[0].boxQty, 0.001)
        assertFalse(plan.batches.any { it.batchNo.uppercase().startsWith("SO-") })

        val gateErrors = ErpValidation.evaluateDeliveryChallanGate(
            dcLines = listOf("Gate Valve 25MM" to 5.0),
            items = listOf(fgItem1),
            qcRecords = listOf(qcPass1),
            dispatches = emptyList(),
            dcBatches = listOf(ChallanBatchRow(location = "FG Store", batchNo = "SO-SO/26-27/101", stock = 10.0, boxQty = 5.0)),
            prcs = listOf(prc1)
        )
        assertTrue(gateErrors.any { it.contains("synthetic SO placeholder") })
    }

    @Test
    fun exhaustedPrcBatchesBlockPackingAndBatchOverAllocationEvenWhenStaleFgStockExists() {
        val staleFg = fgItem1.copy(stockQty = 99.0)
        val fullPack = DispatchRecord(
            id = "pk_full",
            recordType = "PACKING",
            dispatchNo = "PP/26-27/30",
            soNo = "SO/26-27/101",
            prcNo = "PRC/26-27/51",
            productName = "Gate Valve 25MM",
            totalQty = 30.0,
            batchDetailsJson = """[{"batchNo":"B-2651","currentStock":30,"packingQty":30}]""",
            status = "PACKED"
        )
        val packErr = ErpValidation.evaluatePackingGate(
            productName = "Gate Valve 25MM",
            packingQty = 5.0,
            batches = listOf(PackingBatchRow(batchNo = "B-2651", currentStock = 30.0, packingQty = 5.0)),
            items = listOf(staleFg),
            prcs = listOf(prc1),
            qcRecords = listOf(qcPass1),
            dispatches = listOf(fullPack)
        )
        assertNotNull(packErr)
        assertTrue(packErr!!.contains("0 unpacked"))

        val priorDc = DispatchRecord(
            id = "dc_b1",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/31",
            soNo = "SO/26-27/101",
            productName = "Gate Valve 25MM",
            totalQty = 25.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 25.0))),
            batchDetailsJson = """[{"location":"FG Store","batchNo":"B-2651","stock":30,"boxQty":25}]""",
            status = "DISPATCHED"
        )
        val dcErrors = ErpValidation.evaluateDeliveryChallanGate(
            dcLines = listOf("Gate Valve 25MM" to 10.0),
            items = listOf(staleFg),
            qcRecords = listOf(qcPass1),
            dispatches = listOf(priorDc),
            dcBatches = listOf(ChallanBatchRow(location = "FG Store", batchNo = "B-2651", stock = 30.0, boxQty = 10.0)),
            prcs = listOf(prc1)
        )
        assertTrue(dcErrors.any { it.contains("exceeds remaining PRC completed qty (5") })
    }

    @Test
    fun logisticsValidationEnforcesEwayPhonePodProofDateAndWeights() {
        val badMeta = DispatchLogisticsMeta(
            packingNo = "PP/26-27/1",
            ewayBillNo = "12345",
            lrDate = "2026-06-20",
            driverPhone = "98765",
            podStatus = PodStatus.DELIVERED,
            podDate = "2026-06-18",
            receivedBy = ""
        )
        val errs = PackingDispatchEngine.validateDispatchLogisticsMeta(badMeta, "2026-06-20")
        assertTrue(errs.any { it.contains("12-digit") })
        assertTrue(errs.any { it.contains("at least 10 digits") })
        assertTrue(errs.any { it.contains("cannot be before Dispatch Date") })

        val missingProof = PackingDispatchEngine.validateDispatchLogisticsMeta(
            DispatchLogisticsMeta(
                ewayBillNo = "123456789012",
                lrDate = "2026-06-20",
                driverPhone = "9876543210",
                podStatus = PodStatus.DELIVERED
            ),
            "2026-06-20"
        )
        assertTrue(missingProof.any { it.contains("POD Date or Receiver Name") })

        val badWeightDc = DispatchRecord(
            id = "",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/40",
            dispatchDate = "2026-06-20",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            totalQty = 5.0,
            netWeightKg = 25.0,
            grossWeightKg = 20.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 5.0))),
            status = "READY"
        )
        val res = SalesValidation.validateDispatchSave(
            dsp = badWeightDc,
            existingDispatches = emptyList(),
            allSalesDocs = emptyList(),
            items = listOf(fgItem1),
            prcs = listOf(prc1),
            qcRecords = listOf(qcPass1)
        )
        assertFalse(res.valid)
        assertTrue(res.errors.any { it.contains("Gross Weight") })
    }

    @Test
    fun podDeliveredAndBilledLocksBlockNonAdminAndAllowAdminOverride() {
        val so = makeSo(listOf(makeLine(qty = 20.0)))
        val nonAdmin = SalesValidation.buildRbacCapabilities(
            isAdmin = false,
            canWriteSales = true,
            canModifySales = true,
            canDeleteSales = true
        )
        val admin = SalesValidation.buildRbacCapabilities(
            isAdmin = true,
            canWriteSales = false,
            canModifySales = false,
            canDeleteSales = false
        )

        val podDeliveredDc = DispatchRecord(
            id = "dc_pod",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/50",
            dispatchDate = "2026-06-20",
            soNo = "SO/26-27/101",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            totalQty = 5.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 5.0))),
            boxDetailsText = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
                "Box 1",
                DispatchLogisticsMeta(podStatus = PodStatus.DELIVERED, podDate = "2026-06-22", receivedBy = "R. Mehta")
            ),
            status = "DISPATCHED"
        )

        val billedDc = DispatchRecord(
            id = "dc_inv",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/51",
            dispatchDate = "2026-06-20",
            soNo = "SO/26-27/101",
            customerName = "Titan Flow Controls",
            productName = "Gate Valve 25MM",
            totalQty = 5.0,
            invoiceNo = "INV/26-27/009",
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 5.0))),
            status = "READY"
        )
        val invVoucher = FinanceVoucherRecord(
            id = "v_1",
            voucherType = "SALES_INVOICE",
            voucherNo = "INV/26-27/009",
            refDocNo = "DC/26-27/51",
            status = "POSTED"
        )

        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = podDeliveredDc,
                existingDispatches = listOf(podDeliveredDc),
                allSalesDocs = listOf(so),
                items = listOf(fgItem1),
                prcs = listOf(prc1),
                qcRecords = listOf(qcPass1),
                previousDispatch = podDeliveredDc,
                rbac = nonAdmin
            ).valid
        )
        assertTrue(
            SalesValidation.validateDispatchSave(
                dsp = podDeliveredDc,
                existingDispatches = listOf(podDeliveredDc),
                allSalesDocs = listOf(so),
                items = listOf(fgItem1),
                prcs = listOf(prc1),
                qcRecords = listOf(qcPass1),
                previousDispatch = podDeliveredDc,
                rbac = admin
            ).valid
        )

        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = billedDc,
                existingDispatches = listOf(billedDc),
                allSalesDocs = listOf(so),
                items = listOf(fgItem1),
                prcs = listOf(prc1),
                qcRecords = listOf(qcPass1),
                previousDispatch = billedDc,
                rbac = nonAdmin,
                financeVouchers = listOf(invVoucher)
            ).valid
        )
        assertFalse(
            SalesValidation.validateDispatchDelete(
                dsp = billedDc,
                existingDispatches = listOf(billedDc),
                rbac = nonAdmin,
                financeVouchers = listOf(invVoucher)
            ).valid
        )
        assertTrue(
            SalesValidation.validateDispatchDelete(
                dsp = billedDc,
                existingDispatches = listOf(billedDc),
                rbac = admin,
                financeVouchers = listOf(invVoucher)
            ).valid
        )
    }

    @Test
    fun boxDetailsLogisticsSerializationObeysLengthCapAndInvoiceLookupIgnoresCancelled() {
        val longNotes = "Crate note ".repeat(220)
        val encoded = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
            longNotes,
            DispatchLogisticsMeta(
                packingNo = "PP/26-27/99",
                ewayBillNo = "123456789012",
                lrDate = "2026-06-21",
                driverPhone = "9876543210",
                podStatus = PodStatus.DELIVERED,
                podDate = "2026-06-22",
                receivedBy = "Store Receiver"
            )
        )
        assertTrue(encoded.length <= 1450)

        val parsed = PackingDispatchEngine.parseLogisticsMeta(encoded)
        assertEquals("PP/26-27/99", parsed.packingNo)
        assertEquals("123456789012", parsed.ewayBillNo)
        assertEquals("2026-06-21", parsed.lrDate)
        assertEquals("9876543210", parsed.driverPhone)
        assertEquals(PodStatus.DELIVERED, parsed.podStatus)
        assertEquals("2026-06-22", parsed.podDate)
        assertEquals("Store Receiver", parsed.receivedBy)
        assertFalse(PackingDispatchEngine.stripLogisticsMeta(encoded).contains("[LOGISTICS_JSON]"))

        val dc = DispatchRecord(id = "dc_x", dispatchNo = "DC/26-27/77")
        val cancelledInv = FinanceVoucherRecord(
            id = "v_c",
            voucherType = "SALES_INVOICE",
            voucherNo = "INV/26-27/077",
            refDocNo = "DC/26-27/77",
            status = "CANCELLED"
        )
        val activeInv = cancelledInv.copy(
            id = "v_a",
            voucherNo = "INV/26-27/078",
            status = "POSTED"
        )
        assertNull(PackingDispatchEngine.findLinkedInvoiceForChallan(dc, listOf(cancelledInv)))
        assertEquals(
            "INV/26-27/078",
            PackingDispatchEngine.findLinkedInvoiceForChallan(dc, listOf(cancelledInv, activeInv))?.voucherNo
        )
    }

    @Test
    fun challanPrefillUsesItemWeightThenSoFgWeightThenZeroWithoutFabricatingBoxQty() {
        val zeroWtItem = fgItem1.copy(
            id = "fg_zero_wt",
            itemCode = "ZV-1",
            itemName = "Zero Item Wt Valve",
            packingType = "",
            weightKg = 0.0
        )
        val soFromSoWt = makeSo(listOf(makeLine(qty = 10.0).copy(itemName = "Zero Item Wt Valve", itemCode = "ZV-1", fgWeightKg = 4.2)))
            .copy(docNo = "SO/26-27/999")
        val planFromSoWt = PackingDispatchEngine.buildChallanPrefillFromSoRemaining(
            so = soFromSoWt,
            dispatches = emptyList(),
            items = listOf(zeroWtItem),
            prcs = emptyList()
        )
        assertEquals(42.0, planFromSoWt.netWeightKg, 0.001)
        assertEquals(0.0, planFromSoWt.qtyPerBox, 0.001)
        assertEquals("", planFromSoWt.packingStandard)

        val soZeroBoth = makeSo(listOf(makeLine(qty = 10.0).copy(itemName = "Zero Both Valve", itemCode = "ZBV-1", fgWeightKg = 0.0)))
            .copy(docNo = "SO/26-27/998")
        val planZeroBoth = PackingDispatchEngine.buildChallanPrefillFromSoRemaining(
            so = soZeroBoth,
            dispatches = emptyList(),
            items = listOf(zeroWtItem.copy(id = "fg_zero_both", itemCode = "ZBV-1", itemName = "Zero Both Valve", weightKg = 0.0)),
            prcs = emptyList()
        )
        assertEquals(0.0, planZeroBoth.netWeightKg, 0.001)
    }

    @Test
    fun recomputeChallanDeltaPreservesManualBoxesWeightsAndUntouchedOrEditedBatches() {
        val line1Old = makeLine(itemName = "Gate Valve 25MM", qty = 10.0).copy(fgWeightKg = 2.5)
        val line2 = makeLine(itemId = "fg_2", itemCode = "FG-BV-15", itemName = "Ball Valve 15MM", qty = 5.0).copy(fgWeightKg = 1.5)
        val line1New = line1Old.copy(qty = 14.0)
        val currentBatches = listOf(
            com.example.data.ChallanBatchRow(location = "FG Store", batchNo = "B-2651", stock = 20.0, boxQty = 9.0),
            com.example.data.ChallanBatchRow(location = "FG Store", batchNo = "B-2652", stock = 20.0, boxQty = 3.0)
        )

        val preservedAllManual = PackingDispatchEngine.recomputeChallanDeltaForLineChange(
            previousLines = listOf(line1Old, line2),
            nextLines = listOf(line1New, line2),
            oldLine = line1Old,
            newLine = line1New,
            currentBoxCount = 9,
            currentNetWeightKg = 88.5,
            currentGrossWeightKg = 99.0,
            currentPackingStandard = "BOX",
            currentPackingMaterial = "Box",
            currentQtyPerBox = 5.0,
            currentBatches = currentBatches,
            manualBoxes = true,
            manualNetWeight = true,
            manualGrossWeight = true,
            manualBatchKeys = setOf("b-2651"),
            items = listOf(fgItem1, fgItem2),
            prcs = listOf(prc1, prc2),
            dispatches = emptyList()
        )
        assertEquals(9, preservedAllManual.boxCount)
        assertEquals(88.5, preservedAllManual.netWeightKg, 0.001)
        assertEquals(99.0, preservedAllManual.grossWeightKg, 0.001)
        assertEquals(9.0, preservedAllManual.batches.first { it.batchNo == "B-2651" }.boxQty, 0.001)
        assertEquals(3.0, preservedAllManual.batches.first { it.batchNo == "B-2652" }.boxQty, 0.001)

        val autoDelta = PackingDispatchEngine.recomputeChallanDeltaForLineChange(
            previousLines = listOf(line1Old, line2),
            nextLines = listOf(line1New, line2),
            oldLine = line1Old,
            newLine = line1New,
            currentBoxCount = 4,
            currentNetWeightKg = 32.5,
            currentGrossWeightKg = 35.7,
            currentPackingStandard = "BOX",
            currentPackingMaterial = "Box",
            currentQtyPerBox = 5.0,
            currentBatches = currentBatches,
            manualBoxes = false,
            manualNetWeight = false,
            manualGrossWeight = false,
            manualBatchKeys = emptySet(),
            items = listOf(fgItem1, fgItem2),
            prcs = listOf(prc1, prc2),
            dispatches = emptyList()
        )
        assertEquals(42.5, autoDelta.netWeightKg, 0.001)
        assertEquals(14.0, autoDelta.batches.first { it.batchNo == "B-2651" }.boxQty, 0.001)
        assertEquals(3.0, autoDelta.batches.first { it.batchNo == "B-2652" }.boxQty, 0.001)
    }
}

