package com.example

import com.example.data.ConfigMasterRecord
import com.example.data.FinanceVoucherRecord
import com.example.data.ItemRecord
import com.example.data.OutsourceChallanLineInput
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.ProductionCatalog
import com.example.data.ProductionValidation
import com.example.data.QcRecord
import com.example.data.StoreTxnRecord
import com.example.data.ToolingAssetRecord
import com.example.data.VendorRateRecord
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
class ProductionValidationTest {

    private fun makeItem(
        id: String = "item_1",
        name: String = "A105 Round Bar 45MM",
        stockQty: Double = 0.0,
        minStockQty: Double = 50.0
    ) = ItemRecord(
        id = id,
        itemType = "RAW_MATERIAL",
        itemCode = "RM-001",
        itemName = name,
        uom = "KG",
        stockQty = stockQty,
        minStockQty = minStockQty,
        price = 85.0
    )

    private fun makePrc(
        id: String = "prc_1",
        prcNo: String = "PRC/26-27/001",
        prcDate: String = "10-06-2026",
        targetDate: String = "25-06-2026",
        qty: Double = 100.0,
        completedQty: Double = 0.0,
        rejectedQty: Double = 0.0,
        status: String = "IN_PROGRESS",
        currentStage: String = "Cutting",
        stageStockQty: Double = 100.0,
        processRouteJson: String = ""
    ) = PrcRecord(
        id = id,
        prcNo = prcNo,
        prcDate = prcDate,
        targetDate = targetDate,
        customerName = "HAWA ENGINEERS LTD.",
        productName = "15MM GATE VALVE A-105",
        qty = qty,
        completedQty = completedQty,
        rejectedQty = rejectedQty,
        status = status,
        currentStage = currentStage,
        stageStockQty = stageStockQty,
        processRouteJson = processRouteJson
    )

    private fun makeChallan(
        id: String = "vc_1",
        challanNo: String = "VC/26-27/001",
        prcNo: String = "PRC/26-27/001",
        processName: String = "Forging",
        challanQty: Double = 100.0,
        okQty: Double = 0.0,
        pendingQty: Double = 100.0,
        rate: Double = 42.0,
        status: String = "PENDING"
    ) = OutsourceChallanRecord(
        id = id,
        challanNo = challanNo,
        challanDate = "12-06-2026",
        deliveryDate = "20-06-2026",
        vendorName = "SHREE FORGE JOBWORK",
        prcNo = prcNo,
        productName = "15MM GATE VALVE A-105",
        processName = processName,
        challanQty = challanQty,
        okQty = okQty,
        pendingQty = pendingQty,
        rate = rate,
        approxRate = challanQty * rate,
        status = status
    )

    @Test
    fun mrpAvailableStockUsesLiveStockQtyZeroEvenWithHistoricalGrns() {
        val item = makeItem(stockQty = 0.0, minStockQty = 100.0)
        val grnTxn = StoreTxnRecord(
            id = "tx_1",
            txnType = "GRN",
            docNo = "GRN/26-27/001",
            txnDate = "01-06-2026",
            itemName = item.itemName,
            qty = 500.0,
            acceptedQty = 500.0,
            status = "COMPLETED"
        )
        val rows = ProductionCatalog.computeMrpRows(
            items = listOf(item),
            prcs = emptyList(),
            purchaseDocs = emptyList(),
            storeTxns = listOf(grnTxn)
        )
        assertEquals(1, rows.size)
        assertEquals(0.0, rows[0].availableStock, 0.001)
        assertEquals(100.0, rows[0].netShortage, 0.001)
    }

    @Test
    fun productionRbacRestrictsDefaultsToAdminAndSplitsWmd() {
        val writerOnly = ProductionValidation.buildRbacCapabilities(
            isAdmin = false,
            canWrite = true,
            canModify = false,
            canDelete = false
        )
        assertTrue(writerOnly.canWriteProduction)
        assertFalse(writerOnly.canModifyProduction)
        assertFalse(writerOnly.canDeleteProduction)
        assertFalse(writerOnly.canLoadProductionDefaults)

        val admin = ProductionValidation.buildRbacCapabilities(
            isAdmin = true,
            canWrite = false,
            canModify = false,
            canDelete = false
        )
        assertTrue(admin.canWriteProduction)
        assertTrue(admin.canModifyProduction)
        assertTrue(admin.canDeleteProduction)
        assertTrue(admin.canLoadProductionDefaults)
    }

    @Test
    fun prcValidationBlocksDupAndInvertedDatesAndWarnsOnCompletionOpenLinks() {
        val existing = listOf(makePrc(id = "p_exist", prcNo = "PRC/26-27/001"))
        val dup = ProductionValidation.validatePrcRecord(
            prcNo = " prc/26-27/001 ",
            prcDate = "10-06-2026",
            targetDate = "15-06-2026",
            productName = "15MM GATE VALVE",
            qty = 50.0,
            completedQty = 0.0,
            status = "PLANNING",
            existingPrcs = existing
        )
        assertFalse(dup.valid)
        assertTrue(dup.errors.any { it.contains("Duplicate PRC Number") })

        val badDate = ProductionValidation.validatePrcRecord(
            prcNo = "PRC/26-27/002",
            prcDate = "15-06-2026",
            targetDate = "10-06-2026",
            productName = "15MM GATE VALVE",
            qty = 50.0,
            completedQty = 0.0,
            status = "PLANNING",
            existingPrcs = existing
        )
        assertFalse(badDate.valid)
        assertTrue(badDate.errors.any { it.contains("earlier than PRC Date") })

        val completeWarn = ProductionValidation.validatePrcRecord(
            prcNo = "PRC/26-27/001",
            prcDate = "10-06-2026",
            targetDate = "25-06-2026",
            productName = "15MM GATE VALVE A-105",
            qty = 100.0,
            completedQty = 100.0,
            status = "COMPLETED",
            existingPrcs = existing,
            editingId = "p_exist",
            qcRecords = listOf(
                QcRecord(
                    id = "q1",
                    reportNo = "QC/01",
                    prcNo = "PRC/26-27/001",
                    testCategory = "FINAL_INSPECTION",
                    result = "PENDING"
                )
            ),
            outsourceChallans = listOf(makeChallan(status = "PENDING"))
        )
        assertTrue(completeWarn.valid)
        assertEquals(2, completeWarn.warnings.size)
    }

    @Test
    fun startGateBomSurfacesLowStockNonBlockingWarnings() {
        val mat = ProductionCatalog.PrcRequiredMaterialLine(
            itemName = "A105 Round Bar 45MM",
            qtyPerPc = 2.0,
            requiredQty = 200.0,
            issuedQty = 40.0,
            uom = "KG"
        )
        val summary = ProductionValidation.evaluatePrcStartGateBom(
            materials = listOf(mat),
            items = listOf(makeItem(stockQty = 50.0))
        )
        assertEquals(1, summary.shortageLines.size)
        assertEquals(110.0, summary.shortageLines[0].shortfall, 0.001)
        assertEquals(1, summary.unissuedCount)
        assertTrue(summary.warnings.any { it.contains("Low Store RM stock") })
    }

    @Test
    fun qrStageLogBlocksInvalidStatusAndOverLogClampsCountersAndReversesOnDelete() {
        val routeJson = ProductionCatalog.serializePrcProcessRoute(
            listOf(
                ProductionCatalog.PrcProcessStep(1, "Cutting", isInitial = true),
                ProductionCatalog.PrcProcessStep(2, "Forging", isOutsource = true),
                ProductionCatalog.PrcProcessStep(3, "Final Inspection")
            )
        )
        assertFalse(
            ProductionValidation.validateQrStageLog(
                prc = makePrc(status = "PLANNING"),
                actionType = "ADD_LOG",
                stageName = "Cutting",
                acceptedQty = 10.0,
                rejectedQty = 0.0
            ).valid
        )
        assertFalse(
            ProductionValidation.validateQrStageLog(
                prc = makePrc(status = "SHORT_CLOSED"),
                actionType = "ADD_LOG",
                stageName = "Cutting",
                acceptedQty = 5.0,
                rejectedQty = 0.0
            ).valid
        )

        val activePrc = makePrc(
            qty = 100.0,
            completedQty = 60.0,
            rejectedQty = 10.0,
            stageStockQty = 30.0,
            processRouteJson = routeJson
        )
        val overCheck = ProductionValidation.validateQrStageLog(
            prc = activePrc,
            actionType = "MOVEMENT",
            stageName = "Cutting",
            nextStage = "Forging",
            acceptedQty = 25.0,
            rejectedQty = 10.0
        )
        assertFalse(overCheck.valid)
        assertEquals(30.0, overCheck.maxAllowed, 0.001)

        val jumpCheck = ProductionValidation.validateQrStageLog(
            prc = activePrc,
            actionType = "MOVEMENT",
            stageName = "Cutting",
            nextStage = "Final Inspection",
            acceptedQty = 20.0,
            rejectedQty = 5.0
        )
        assertTrue(jumpCheck.valid)
        assertTrue(jumpCheck.warning?.contains("Skipping route step") == true)

        val counters = ProductionValidation.computeNextPrcCountersAfterStageLog(
            prc = activePrc,
            actionType = "MOVEMENT",
            acceptedQty = 20.0,
            rejectedQty = 5.0,
            nextStage = "Final Inspection"
        )
        assertEquals(15.0, counters.rejectedQty, 0.001)
        assertEquals(25.0, counters.pendingAfter, 0.001)
        assertEquals(20.0, counters.pendingQcQty, 0.001)
        assertTrue(counters.stageStockQty <= counters.pendingAfter + 0.001)

        val loggedPrc = activePrc.copy(
            rejectedQty = counters.rejectedQty,
            pendingQcQty = counters.pendingQcQty,
            stageStockQty = counters.stageStockQty
        )
        val reversed = ProductionValidation.computeQrLogDeletionReversal(
            prc = loggedPrc,
            deletedLog = ProcessLogRecord(
                id = "log_1",
                prcId = activePrc.id,
                prcNo = activePrc.prcNo,
                actionType = "MOVEMENT",
                nextStage = "Final Inspection",
                acceptedQty = 20.0,
                rejectedQty = 5.0
            )
        )
        assertEquals(10.0, reversed.rejectedQty, 0.001)
        assertEquals(0.0, reversed.pendingQcQty, 0.001)
    }

    @Test
    fun outsourceMultiStageCapacityInwardBoundsAndDuplicateBillingChecks() {
        val prc = makePrc(qty = 600.0)
        val cuttingChallan = makeChallan(
            id = "vc_cut",
            challanNo = "VC/26-27/001",
            prcNo = prc.prcNo,
            processName = "Cutting",
            challanQty = 600.0,
            okQty = 600.0,
            pendingQty = 0.0,
            status = "COMPLETED"
        )
        val forgingCap = ProductionValidation.computeOpenChallanCapacityForPrcProcess(
            prc = prc,
            processName = "Forging",
            existingChallans = listOf(cuttingChallan)
        )
        assertEquals(600.0, forgingCap, 0.001)

        val overCut = ProductionValidation.validateOutsourceChallan(
            challanNo = "VC/26-27/002",
            challanDate = "14-06-2026",
            deliveryDate = "20-06-2026",
            vendorName = "SHREE FORGE",
            lines = listOf(OutsourceChallanLineInput(prc.prcNo, "Cutting", 10.0, rate = 25.0)),
            existingChallans = listOf(cuttingChallan),
            prcs = listOf(prc)
        )
        assertFalse(overCut.valid)
        assertTrue(overCut.errors.any { it.contains("exceeds remaining open PRC stage capacity") })

        val inwardErr = ProductionValidation.validateReceiveJobworkInput(
            inwardDate = "15-06-2026",
            okQty = 80.0,
            rejQty = 30.0,
            wpReturnQty = 0.0,
            pendingCap = 100.0,
            netWeightBefore = 100.0,
            netWeightAfter = 90.0,
            scrapWeight = 5.0
        )
        assertNotNull(inwardErr)

        val vendorRate = VendorRateRecord(
            id = "vr_1",
            vendorName = "SHREE FORGE JOBWORK",
            processName = "Forging",
            contractRate = 55.0,
            status = "ACTIVE"
        )
        val unreceived = makeChallan(challanNo = "VC/26-27/010", okQty = 0.0, rate = 0.0)
        assertFalse(ProductionValidation.validateJobWorkBillEligibility(unreceived, emptyList(), emptyList()).valid)

        val noRate = makeChallan(challanNo = "VC/26-27/011", okQty = 50.0, rate = 0.0)
        assertFalse(ProductionValidation.validateJobWorkBillEligibility(noRate, emptyList(), emptyList()).valid)

        val dupVoucher = FinanceVoucherRecord(
            id = "fv_1",
            voucherType = "PURCHASE_BILL",
            voucherNo = "PB/26-27/001",
            refDocNo = "VC/26-27/011"
        )
        val validChallan = makeChallan(challanNo = "VC/26-27/011", okQty = 50.0, rate = 55.0)
        assertFalse(ProductionValidation.validateJobWorkBillEligibility(validChallan, listOf(dupVoucher), listOf(vendorRate)).valid)

        val okBill = ProductionValidation.validateJobWorkBillEligibility(validChallan, emptyList(), listOf(vendorRate))
        assertTrue(okBill.valid)
        assertEquals(55.0, okBill.unitRate, 0.001)
        assertEquals(50.0, okBill.billQty, 0.001)
    }

    @Test
    fun mastersToolingAndChronologicalScheduleSortWorkAccurately() {
        val masters = listOf(
            ConfigMasterRecord(id = "m1", masterType = "PROCESS_STAGE", code = "PRC-01", name = "Cutting"),
            ConfigMasterRecord(id = "m2", masterType = "REJECTION_REASON", code = "RJ - 001", name = "Dent")
        )
        assertNotNull(ProductionValidation.validateProcessMaster("Cutting", "PRC-99", masters))
        assertNull(ProductionValidation.validateProcessMaster("Honing", "PRC-99", masters))
        assertNotNull(ProductionValidation.validateReasonMaster("REJECTION_REASON", "RJ - 001", "Crack", masters))
        assertNull(ProductionValidation.validateReasonMaster("IDLE_REASON", "RJ - 001", "Crack", masters))

        val assets = listOf(ToolingAssetRecord(id = "t1", assetType = "FORGING_DIE", assetCode = "DIE-01", assetName = "Gate Die"))
        assertNotNull(ProductionValidation.validateToolingAsset("FORGING_DIE", "die-01", "New", 0.0, 1000.0, 1.0, 0.0, assets))
        assertNotNull(ProductionValidation.validateToolingAsset("TOOL_CONSUMPTION", "INS-1", "Insert", 0.0, 1.0, 0.0, 100.0, assets))

        val sorted = ProductionValidation.sortScheduledPrcsChronologically(
            listOf(
                makePrc(id = "p_jun", prcNo = "PRC/02", targetDate = "02-06-2026"),
                makePrc(id = "p_may", prcNo = "PRC/01", targetDate = "29-05-2026")
            )
        )
        assertEquals(listOf("p_may", "p_jun"), sorted.map { it.id })

        assertNotNull(ProductionValidation.validateScheduleReschedule("10-06-2026", "05-06-2026", "Cutting"))
        assertNull(ProductionValidation.validateScheduleReschedule("10-06-2026", "15-06-2026", "Cutting"))
    }

    @Test
    fun startGateEnforcesSavedRouteIssuedMaterialAndAdminOverrideReason() {
        val unreadyPrc = makePrc(status = "PLANNING", processRouteJson = "").copy(issuedQty = 0.0)
        val noMaterial = emptyList<ProductionCatalog.PrcRequiredMaterialLine>()

        val blocked = ProductionValidation.evaluatePrcStartGateRequirements(
            prc = unreadyPrc,
            materials = noMaterial,
            isAdmin = false,
            adminOverride = true,
            overrideReason = "Bypassing"
        )
        assertFalse(blocked.hasSavedRoute)
        assertFalse(blocked.hasIssuedMaterial)
        assertTrue(blocked.requiresOverride)
        assertFalse(blocked.canStart)
        assertEquals(2, blocked.missingReasons.size)

        val shortReason = ProductionValidation.evaluatePrcStartGateRequirements(
            prc = unreadyPrc,
            materials = noMaterial,
            isAdmin = true,
            adminOverride = true,
            overrideReason = "ok"
        )
        assertFalse(shortReason.canStart)

        val adminOverrideOk = ProductionValidation.evaluatePrcStartGateRequirements(
            prc = unreadyPrc,
            materials = noMaterial,
            isAdmin = true,
            adminOverride = true,
            overrideReason = "Urgent sample batch approved"
        )
        assertTrue(adminOverrideOk.canStart)

        val routeJson = ProductionCatalog.serializePrcProcessRoute(
            listOf(ProductionCatalog.PrcProcessStep(seq = 1, processName = "Cutting", isInitial = true))
        )
        val readyPrc = unreadyPrc.copy(processRouteJson = routeJson, issuedQty = 12.0)
        val readyEval = ProductionValidation.evaluatePrcStartGateRequirements(
            prc = readyPrc,
            materials = listOf(ProductionCatalog.PrcRequiredMaterialLine(itemName = "A105 Bar", requiredQty = 12.0, issuedQty = 12.0)),
            isAdmin = false,
            adminOverride = false,
            overrideReason = ""
        )
        assertTrue(readyEval.hasSavedRoute)
        assertTrue(readyEval.hasIssuedMaterial)
        assertFalse(readyEval.requiresOverride)
        assertTrue(readyEval.canStart)
    }

    @Test
    fun partialStageMovementAndAcceptLogDeletionReverseStageStock() {
        val prc = makePrc(qty = 100.0, currentStage = "Cutting", stageStockQty = 100.0)
        val partialMove = ProductionValidation.computeNextPrcCountersAfterStageLog(
            prc = prc,
            actionType = "MOVEMENT",
            acceptedQty = 10.0,
            rejectedQty = 0.0,
            nextStage = "Forging"
        )
        assertEquals("Cutting", partialMove.currentStage)
        assertEquals(90.0, partialMove.stageStockQty, 0.001)

        val acceptPrc = makePrc(qty = 100.0, currentStage = "Cutting", stageStockQty = 20.0)
        val acceptCounters = ProductionValidation.computeNextPrcCountersAfterStageLog(
            prc = acceptPrc,
            actionType = "ACCEPT",
            acceptedQty = 15.0,
            rejectedQty = 0.0,
            nextStage = ""
        )
        assertEquals(35.0, acceptCounters.stageStockQty, 0.001)

        val acceptReversed = ProductionValidation.computeQrLogDeletionReversal(
            prc = acceptPrc.copy(stageStockQty = acceptCounters.stageStockQty),
            deletedLog = ProcessLogRecord(
                id = "log_acc",
                prcId = acceptPrc.id,
                prcNo = acceptPrc.prcNo,
                stageName = "Cutting",
                actionType = "ACCEPT",
                acceptedQty = 15.0
            )
        )
        assertEquals(20.0, acceptReversed.stageStockQty, 0.001)

        val movedFullPrc = makePrc(qty = 50.0, currentStage = "Forging", stageStockQty = 50.0)
        val fullMoveReversed = ProductionValidation.computeQrLogDeletionReversal(
            prc = movedFullPrc,
            deletedLog = ProcessLogRecord(
                id = "log_mv",
                prcId = movedFullPrc.id,
                prcNo = movedFullPrc.prcNo,
                stageName = "Cutting",
                processFrom = "Cutting",
                nextStage = "Forging",
                actionType = "MOVEMENT",
                acceptedQty = 50.0
            )
        )
        assertEquals("Cutting", fullMoveReversed.currentStage)
    }
}
