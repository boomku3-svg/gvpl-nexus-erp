package com.example

import com.example.data.ApprovalStateValues
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.FinanceVoucherRecord
import com.example.data.InvoiceGovernanceMeta
import com.example.data.ItemPolicyMeta
import com.example.data.ItemRecord
import com.example.data.MrpAndBomTreeEngine
import com.example.data.MrpDemandLine
import com.example.data.OutsourceChallanRecord
import com.example.data.OutsourceScoMeta
import com.example.data.ProcessLogEnterpriseMeta
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesGovernanceMeta
import com.example.data.SerialSf7AndTraceEngine
import com.example.data.SerialSf7Meta
import com.example.data.StoreTxnRecord
import com.example.data.StoreWarehouseMeta
import com.example.data.ValveSerialRecord
import com.example.data.WarehouseBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EnterpriseUpgradeEnginesTest {

    @Test
    fun codecsRoundTripCleanly() {
        val polMerged = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
            "Legacy summary",
            ItemPolicyMeta(procurementType = "MANUFACTURE", trackingRule = "SERIALIZED", leadTimeDays = 14)
        )
        val pol = EnterpriseUpgradeEngine.parseItemPolicyMeta(
            ItemRecord(itemType = "RAW_MATERIAL", bomSummary = polMerged)
        )
        assertEquals("MANUFACTURE", pol.procurementType)
        assertEquals("SERIALIZED", pol.trackingRule)
        assertEquals(14, pol.leadTimeDays)

        val soMerged = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
            "Payment 30 days",
            SalesGovernanceMeta(
                approvalState = ApprovalStateValues.PENDING_APPROVAL,
                isIbrOrder = true,
                closeShortQty = 2.0
            )
        )
        assertEquals("Payment 30 days", EnterpriseUpgradeEngine.stripSalesGovernanceMeta(soMerged))
        val soGov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(
            SalesDocRecord(docNo = "SO-1", status = "PENDING", termsAndConditions = soMerged)
        )
        assertTrue(soGov.isIbrOrder)
        assertEquals(ApprovalStateValues.PENDING_APPROVAL, soGov.approvalState)
        assertEquals(2.0, soGov.closeShortQty, 0.001)

        val whMerged = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
            "Note",
            StoreWarehouseMeta(
                warehouseBucket = WarehouseBucket.WIP,
                mrNo = "MR/26-27/001",
                testCertNo = "TC-99"
            )
        )
        val wh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(
            StoreTxnRecord(txnType = "ISSUE", location = "WIP", status = "COMPLETED", lineItemsText = whMerged)
        )
        assertEquals(WarehouseBucket.WIP, wh.warehouseBucket)
        assertEquals("MR/26-27/001", wh.mrNo)
        assertEquals("TC-99", wh.testCertNo)

        val scoMerged = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
            "Machining",
            OutsourceScoMeta(scoNo = "SCO/26-27/001", declaredScrapQty = 1.0)
        )
        val sco = EnterpriseUpgradeEngine.parseOutsourceScoMeta(
            OutsourceChallanRecord(challanNo = "DC/26-27/001", remark = scoMerged)
        )
        assertEquals("SCO/26-27/001", sco.scoNo)
        assertEquals(1.0, sco.declaredScrapQty, 0.001)

        val plogMerged = EnterpriseUpgradeEngine.mergeProcessLogMeta(
            "Run 1",
            ProcessLogEnterpriseMeta(wipHeatLot = "HT-101", selectedSerials = "GV-01,GV-02")
        )
        val plog = EnterpriseUpgradeEngine.parseProcessLogMeta(plogMerged)
        assertEquals("HT-101", plog.wipHeatLot)
        assertEquals("GV-01,GV-02", plog.selectedSerials)

        val sf7Merged = EnterpriseUpgradeEngine.mergeSf7Meta(
            "Hydro pass",
            SerialSf7Meta(sfCode = "1110000", warehouse = WarehouseBucket.WIP, salesOrderRef = "SO-1")
        )
        val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(
            ValveSerialRecord(hydroResult = "PASS", remark = sf7Merged)
        )
        assertEquals("1110000", sf7.sfCode)
        assertEquals(WarehouseBucket.WIP, sf7.warehouse)

        val invMerged = EnterpriseUpgradeEngine.mergeInvoiceGovernanceMeta(
            "[]",
            InvoiceGovernanceMeta(
                pickedSerials = listOf("GV-01", "GV-02"),
                invoicePrefix = "IBR/",
                approvalState = ApprovalStateValues.PENDING_APPROVAL
            )
        )
        val invGov = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(
            FinanceVoucherRecord(packingCratesJson = invMerged, soOrPoNo = "SO-1")
        )
        assertEquals(listOf("GV-01", "GV-02"), invGov.pickedSerials)
        assertEquals("IBR/", invGov.invoicePrefix)
    }

    @Test
    fun makerCheckerDefaultsToAutoApprove() {
        val auto = EnterpriseUpgradeEngine.resolveTransactionApproval(
            strictMakerCheckerEnabled = false,
            operatorMode = "MAKER",
            actorName = "Raj",
            nowStamp = "26-12-2026"
        )
        assertEquals(ApprovalStateValues.APPROVED, auto.approvalState)

        val pending = EnterpriseUpgradeEngine.resolveTransactionApproval(
            strictMakerCheckerEnabled = true,
            operatorMode = "MAKER",
            actorName = "Raj",
            nowStamp = "26-12-2026"
        )
        assertEquals(ApprovalStateValues.PENDING_APPROVAL, pending.approvalState)
    }

    @Test
    fun sf7AndGrnScOffsetMath() {
        assertEquals("1111000", SerialSf7AndTraceEngine.sfCodeFromCompletedCount(4))
        assertEquals(5, SerialSf7AndTraceEngine.completedStagesFromSfCode("1111100"))

        val ok = SerialSf7AndTraceEngine.evaluateGrnScOffset(10.0, 2.0, 5.0, 1.0, 1.0, 1.0)
        assertTrue(ok.ok)
        assertEquals(8.0, ok.totalAccountedQty, 0.001)
        assertEquals(0.0, ok.remainingDcAfterOffset, 0.001)

        val over = SerialSf7AndTraceEngine.evaluateGrnScOffset(10.0, 4.0, 5.0, 2.0, 0.0, 0.0)
        assertFalse(over.ok)
    }

    @Test
    fun demoBundleDrivesBomMrpLedgerBucketsAndTraceability() {
        val bundle = SerialSf7AndTraceEngine.buildDualEnterpriseDemoBundle("26-27", "Test Admin")
        val items = bundle.items.map { it.second.copy(id = it.first) }
        val boms = bundle.boms.map { it.second.copy(id = it.first) }
        val salesDocs = bundle.salesDocs.map { it.second.copy(id = it.first) }
        val purchaseDocs = bundle.purchaseDocs.map { it.second.copy(id = it.first) }
        val storeTxns = bundle.storeTxns.map { it.second.copy(id = it.first) }
        val challans = bundle.outsourceChallans.map { it.second.copy(id = it.first) }
        val prcs = bundle.prcs.map { it.second.copy(id = it.first) }
        val serials = bundle.serials.map { it.second.copy(id = it.first) }
        val qcRecords = bundle.qcRecords.map { it.second.copy(id = it.first) }
        val qaRecords = bundle.qaRecords.map { it.second.copy(id = it.first) }

        val tree = MrpAndBomTreeEngine.buildMultiLevelBomTree(
            rootItemName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)",
            rootQty = 4.0,
            items = items,
            bomDefinitions = boms
        )
        assertTrue(tree.children.isNotEmpty())
        assertFalse(tree.isCycle)

        val demandLines = MrpAndBomTreeEngine.loadMrpDemandLines(salesDocs, "31-03-2027")
        val mrpRun = MrpAndBomTreeEngine.executeBackwardMrpRun(
            mrpNo = "MRP/26-27/TEST",
            unitName = "GVPL Unit 1",
            runDate = "26-12-2026",
            cutOffDate = "31-03-2027",
            demandLines = demandLines,
            items = items,
            bomDefinitions = boms,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns
        )
        val mrpDoc = MrpAndBomTreeEngine.serializeMrpRunToBomRecord(mrpRun)
        assertEquals("MRP_RUN", mrpDoc.drawingRev)
        val parsedBack = MrpAndBomTreeEngine.parseMrpRunFromBomRecord(mrpDoc.copy(id = "m1"))
        assertNotNull(parsedBack)
        assertEquals("MRP/26-27/TEST", parsedBack?.mrpNo)

        val ledger = EnterpriseUpgradeEngine.computeSevenWarehouseLedger(items, storeTxns, prcs, challans, serials)
        assertTrue(ledger.rows.isNotEmpty())

        val buckets = SerialSf7AndTraceEngine.computePendingSoDispatchBuckets(salesDocs, emptyList(), prcs, serials, qaRecords)
        assertTrue(buckets.size >= 2)

        val sampleSerial = serials.first()
        val dossier = SerialSf7AndTraceEngine.build360TraceabilityDossier(
            rawQuery = sampleSerial.serialNo,
            salesDocs = salesDocs,
            purchaseDocs = purchaseDocs,
            storeTxns = storeTxns,
            prcOrders = prcs,
            processLogs = emptyList(),
            outsourceChallans = challans,
            qcRecords = qcRecords,
            qaComplianceRecords = qaRecords,
            valveSerials = serials,
            dispatchRecords = emptyList(),
            financeVouchers = emptyList(),
            ibrMtcs = emptyList(),
            ibrLogs = emptyList()
        )
        assertEquals("SERIAL", dossier.matchedType)
        assertTrue(dossier.fgAndDispatchSection.serials.isNotEmpty())
    }

    @Test
    fun backwardMrpDoesNotDoubleCountFullyReceivedApprovedPoAsOpenPo() {
        val items = listOf(
            ItemRecord(id = "fg1", itemType = "FINISHED_GOOD", itemCode = "FG-1", itemName = "Test Gate Valve", uom = "NOS", price = 500.0)
        )
        val receivedPo = PurchaseDocRecord(
            id = "po_done",
            docType = "PO",
            docNo = "PO/26-27/099",
            itemName = "Test Gate Valve",
            orderQty = 10.0,
            receiveQty = 10.0,
            pendingQty = 0.0,
            status = "APPROVED",
            lineItemsText = """[{"id":"ln1","itemName":"Test Gate Valve","qty":10,"receiveQty":10,"rate":500}]"""
        )
        val demand = listOf(
            MrpDemandLine(
                soId = "so1",
                soNo = "SO/26-27/099",
                soDate = "01-04-2026",
                customerName = "Alpha Valves",
                deliveryDate = "30-04-2026",
                isIbrOrder = false,
                itemName = "Test Gate Valve",
                qty = 5.0,
                selected = true
            )
        )
        val run = MrpAndBomTreeEngine.executeBackwardMrpRun(
            mrpNo = "MRP/26-27/NO-DBL",
            unitName = "GVPL Unit 1",
            runDate = "01-04-2026",
            cutOffDate = "30-04-2026",
            demandLines = demand,
            items = items,
            bomDefinitions = emptyList(),
            purchaseDocs = listOf(receivedPo),
            storeTxns = emptyList()
        )
        val rootLine = run.plannedLines.first()
        assertEquals(0.0, rootLine.openPoQty, 0.001)
        assertEquals(5.0, rootLine.netShortageQty, 0.001)
    }

    @Test
    fun sf7MakerCheckerStagingAndApprovalCommitPreservesAsmMetadataAndRejectsToQuarantine() {
        val serial = ValveSerialRecord(
            id = "vs_1",
            serialNo = "GV-26-001",
            prcNo = "PRC/26-27/001",
            soNo = "SO/26-27/001",
            customerName = "Apex Petrochem",
            productName = "2\" 800# Gate Valve",
            valveType = "GATE",
            sizeRating = "2\" #800",
            materialGrade = "ASTM A105",
            bodyHeatNo = "BH-101",
            hydroResult = "PASS",
            ndtStatus = "PASS",
            finalResult = "PASS",
            packingNo = "",
            remark = "@ASM::{\"b\":\"BH-101\"}\n@SF7::1111110|WIP|SO/26-27/001|MRP-1"
        )
        val stage7 = SerialSf7AndTraceEngine.SF7_STAGE_DEFS[6]
        val stagedQc = SerialSf7AndTraceEngine.buildPerSerialQcRecordPayload(
            serial = serial,
            stageDef = stage7,
            inspectorName = "Maker QA",
            inspectionDate = "2026-12-26",
            reportNo = "QC-SF7-PRC001-001",
            salesOrderRef = "SO/26-27/001",
            mrpRef = "MRP-1",
            result = "PASS",
            approvalState = ApprovalStateValues.PENDING_APPROVAL,
            stagedTransition = SerialSf7AndTraceEngine.Sf7StagedTransition(
                serialId = serial.id,
                priorSfCode = "1111110",
                pendingSfCode = "1111111",
                priorWarehouse = WarehouseBucket.WIP,
                pendingWarehouse = WarehouseBucket.FG,
                pendingHydroResult = "PASS",
                pendingNdtStatus = "PASS",
                pendingFinalResult = "PASS",
                pendingPackingNo = "FG-PRC/26-27/001",
                priorHydroResult = "PASS",
                priorNdtStatus = "PASS",
                priorFinalResult = "PASS",
                priorPackingNo = ""
            )
        )
        // Pending Maker submission stays HOLD/PENDING so downstream dispatch cannot bypass Checker approval
        assertEquals("PENDING", stagedQc.result)
        assertEquals(ApprovalStateValues.PENDING_APPROVAL, stagedQc.subStatus)
        assertEquals(0.0, stagedQc.acceptedQty, 0.001)

        val approved = SerialSf7AndTraceEngine.resolveSf7QcApprovalUpdate(
            qc = stagedQc,
            serial = serial,
            actorName = "Chief Approver",
            timestamp = "26-12-2026 14:30"
        )
        assertEquals("PASS", approved.qcPatch.result)
        assertEquals(ApprovalStateValues.APPROVED, approved.qcPatch.subStatus)
        assertEquals(1.0, approved.qcPatch.acceptedQty, 0.001)
        assertNotNull(approved.serialPatch)
        assertEquals("FG-PRC/26-27/001", approved.serialPatch?.packingNo)
        assertTrue(approved.serialPatch?.remark.orEmpty().contains("@ASM::"))
        val approvedMeta = EnterpriseUpgradeEngine.inferSf7FromSerial(
            serial.copy(
                packingNo = approved.serialPatch?.packingNo.orEmpty(),
                remark = approved.serialPatch?.remark.orEmpty()
            )
        )
        assertEquals("1111111", approvedMeta.sfCode)
        assertEquals(WarehouseBucket.FG, approvedMeta.warehouse)

        val rejected = SerialSf7AndTraceEngine.resolveSf7QcRejectionUpdate(
            qc = stagedQc,
            serial = serial,
            actorName = "Chief Approver",
            timestamp = "26-12-2026 14:35",
            cleanReason = "Paint peel"
        )
        assertEquals("FAIL", rejected.qcPatch.result)
        assertEquals(ApprovalStateValues.REJECTED, rejected.qcPatch.subStatus)
        assertEquals(1.0, rejected.qcPatch.rejectedQty, 0.001)
        assertEquals(0.0, rejected.qcPatch.acceptedQty, 0.001)
        assertNotNull(rejected.serialPatch)
        assertEquals("", rejected.serialPatch?.packingNo)
        assertEquals("FAIL", rejected.serialPatch?.finalResult)
        val rejectedMeta = EnterpriseUpgradeEngine.inferSf7FromSerial(
            serial.copy(remark = rejected.serialPatch?.remark.orEmpty())
        )
        assertEquals("1111110", rejectedMeta.sfCode)
        assertEquals(WarehouseBucket.REJECTION, rejectedMeta.warehouse)
    }

    @Test
    fun stockVerificationGovernanceMetaAndValveCategoryNormalizationComplyWithRules() {
        val whText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
            "",
            StoreWarehouseMeta(
                warehouseBucket = WarehouseBucket.RAW,
                approvalState = ApprovalStateValues.PENDING_APPROVAL
            )
        )
        val txn = StoreTxnRecord(
            txnType = "STOCK_VERIFICATION",
            docNo = "SV/26-27/001",
            itemName = "ASTM A105 Round Bar",
            lineItemsText = whText,
            status = "PENDING",
            qty = 45.0
        )
        val parsedWh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(txn)
        assertEquals(WarehouseBucket.RAW, parsedWh.warehouseBucket)
        assertEquals(ApprovalStateValues.PENDING_APPROVAL, parsedWh.approvalState)
        assertEquals(1, com.example.data.StoreCatalog.parseStoreLineItems(txn).size)

        assertEquals("CAST", com.example.data.AiActionExecutor.normalizePrcValveCategory("Cast Steel", "", "6\" Globe Valve"))
        assertEquals("FORGED", com.example.data.AiActionExecutor.normalizePrcValveCategory("Valve", "", "2\" Gate Valve"))
    }
}

