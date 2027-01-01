package com.example

import com.example.data.GateAndAuditRecord
import com.example.data.GvplPurchaseCatalog
import com.example.data.ItemCountersSync
import com.example.data.ItemRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.StoreCatalog
import com.example.data.StoreLineItem
import com.example.data.StoreStockCheckLine
import com.example.data.StoreTxnRecord
import com.example.data.StoreValidation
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
class StoreValidationTest {

    private fun makeItem(
        id: String = "item_1",
        name: String = "A105 Forged Body 2 Inch",
        stockQty: Double = 25.0
    ) = ItemRecord(
        id = id,
        itemType = "RAW_MATERIAL",
        itemCode = "RM-001",
        itemName = name,
        uom = "NOS",
        stockQty = stockQty,
        minStockQty = 5.0,
        price = 1200.0
    )

    private fun makePoLine(
        id: String = "pl_1",
        itemName: String = "A105 Forged Body 2 Inch",
        qty: Double = 20.0,
        receiveQty: Double = 5.0,
        shortClosed: Boolean = false
    ) = PurchaseLineItem(
        id = id,
        itemType = "Raw Material",
        itemName = itemName,
        uom = "NOS",
        qty = qty,
        receiveQty = receiveQty,
        rate = 1200.0,
        shortClosed = shortClosed
    )

    private fun makePo(
        id: String = "po_1",
        docNo: String = "PO/26-27/001",
        status: String = "APPROVED",
        lines: List<PurchaseLineItem> = listOf(makePoLine())
    ) = PurchaseDocRecord(
        id = id,
        docType = "PO",
        docNo = docNo,
        docDate = "20-05-2026",
        deliveryDate = "25-05-2026",
        partyName = "Bharat Forge & Castings",
        itemName = "A105 Forged Body 2 Inch",
        uom = "NOS",
        orderQty = lines.sumOf { it.qty },
        receiveQty = lines.sumOf { it.receiveQty },
        pendingQty = lines.sumOf { (it.qty - it.receiveQty).coerceAtLeast(0.0) },
        status = status,
        lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(lines)
    )

    private fun makeTxn(
        id: String = "txn_1",
        txnType: String = "GRN",
        docNo: String = "GI/26-27/001",
        txnDate: String = "20-05-2026",
        poNo: String = "PO/26-27/001",
        itemName: String = "A105 Forged Body 2 Inch",
        location: String = "Raw Material Area",
        rack: String = "RM A-1",
        heatBatchNo: String = "HT-101",
        qty: Double = 10.0,
        returnQty: Double = 0.0,
        stockBefore: Double = 0.0,
        status: String = "COMPLETED",
        lines: List<StoreLineItem> = emptyList()
    ) = StoreTxnRecord(
        id = id,
        txnType = txnType,
        docNo = docNo,
        txnDate = txnDate,
        partyName = "Bharat Forge & Castings",
        poNo = poNo,
        challanInvNo = "CH-101",
        itemName = itemName,
        itemCategory = "RAW_MATERIAL",
        uom = "NOS",
        location = location,
        rack = rack,
        heatBatchNo = heatBatchNo,
        qty = qty,
        returnQty = returnQty,
        stockBefore = stockBefore,
        status = status,
        lineItemsText = if (lines.isNotEmpty()) StoreCatalog.serializeStoreLineItems(lines) else ""
    )

    @Test
    fun checksApprovedPoEligibilityAndStrictGrnCaps() {
        val openLine = makePoLine(qty = 20.0, receiveQty = 5.0, shortClosed = false)
        val closedLine = makePoLine(id = "pl_2", qty = 10.0, receiveQty = 2.0, shortClosed = true)

        assertTrue(StoreValidation.isPoEligibleForGrn(makePo(status = "APPROVED"), listOf(openLine)))
        assertFalse(StoreValidation.isPoEligibleForGrn(makePo(status = "PENDING"), listOf(openLine)))
        assertFalse(StoreValidation.isPoEligibleForGrn(makePo(status = "REJECTED"), listOf(openLine)))
        assertFalse(StoreValidation.isPoEligibleForGrn(makePo(status = "SHORT_CLOSE"), listOf(openLine)))
        assertFalse(StoreValidation.isPoEligibleForGrn(makePo(status = "APPROVED"), listOf(closedLine)))

        val existingGrn = makeTxn(
            id = "grn_existing",
            docNo = "GI/26-27/001",
            poNo = "PO/26-27/001",
            qty = 15.0,
            lines = listOf(StoreLineItem(itemName = "A105 Forged Body 2 Inch", qty = 15.0, heatBatchNo = "HT-1"))
        )
        val poLines = listOf(makePoLine(qty = 20.0, receiveQty = 15.0))
        val po = makePo(status = "APPROVED", lines = poLines)

        val pendingErr = StoreValidation.validateGrnAgainstPoStrict(
            lines = listOf("A105 Forged Body 2 Inch" to 2.0),
            po = makePo(status = "PENDING", lines = poLines),
            poLines = poLines
        )
        assertTrue(pendingErr.orEmpty().contains("Approved POs only"))

        val overErr = StoreValidation.validateGrnAgainstPoStrict(
            lines = listOf("A105 Forged Body 2 Inch" to 8.0),
            po = po,
            poLines = poLines,
            existingGrns = listOf(existingGrn)
        )
        assertTrue(overErr.orEmpty().contains("exceeds PO"))

        val editOk = StoreValidation.validateGrnAgainstPoStrict(
            lines = listOf("A105 Forged Body 2 Inch" to 18.0),
            po = po,
            poLines = poLines,
            existingGrns = listOf(existingGrn),
            excludeGrnId = "grn_existing"
        )
        assertNull(editOk)

        val dupGrn = StoreValidation.validateStoreGrnInput(
            docNo = "GI/26-27/001",
            txnDate = "21-05-2026",
            challanInvNo = "CH-102",
            lines = listOf("A105 Forged Body 2 Inch" to 2.0),
            linePrices = listOf(1200.0),
            po = po,
            poLines = poLines,
            existingTxns = listOf(existingGrn)
        )
        assertTrue(dupGrn.orEmpty().contains("already exists"))

        assertEquals(
            "APPROVED",
            StoreValidation.evaluatePoStatusAfterGrn(
                po = makePo(status = "COMPLETED"),
                updatedLines = listOf(makePoLine(qty = 20.0, receiveQty = 12.0)),
                totalOrder = 20.0,
                totalPending = 8.0
            )
        )
    }

    @Test
    fun blocksZeroStockAndBatchOverIssueWithEditCredits() {
        val zeroItem = makeItem(id = "it_zero", name = "SS316 Bar 25mm", stockQty = 0.0)
        val liveItem = makeItem(id = "it_live", name = "A105 Forged Body 2 Inch", stockQty = 10.0)

        val grnA = makeTxn(id = "g1", docNo = "GI/26-27/001", heatBatchNo = "HT-A", rack = "RM A-1", qty = 6.0)
        val grnB = makeTxn(id = "g2", docNo = "GI/26-27/002", heatBatchNo = "HT-B", rack = "RM A-2", qty = 4.0)
        val existingIssue = makeTxn(
            id = "isu_1",
            txnType = "RM_ISSUE",
            docNo = "ISU/26-27/001",
            heatBatchNo = "HT-A",
            rack = "RM A-1",
            qty = 4.0,
            lines = listOf(
                StoreLineItem(
                    itemName = "A105 Forged Body 2 Inch",
                    qty = 4.0,
                    heatBatchNo = "HT-A",
                    location = "Raw Material Area",
                    rack = "RM A-1"
                )
            )
        )

        val zeroErr = StoreValidation.validateStoreStockIssue(
            txnType = "RM_ISSUE",
            entries = listOf(StoreStockCheckLine(itemName = "SS316 Bar 25mm", qty = 1.0)),
            items = listOf(zeroItem, liveItem),
            storeTxns = listOf(grnA, grnB)
        )
        assertTrue(zeroErr.orEmpty().contains("available balance is 0.0"))

        val batchErr = StoreValidation.validateStoreStockIssue(
            txnType = "OUT_CHALLAN",
            entries = listOf(
                StoreStockCheckLine(
                    itemName = "A105 Forged Body 2 Inch",
                    qty = 4.0,
                    location = "Raw Material Area",
                    rack = "RM A-1",
                    heatBatchNo = "HT-A"
                )
            ),
            items = listOf(liveItem),
            storeTxns = listOf(grnA, grnB, existingIssue)
        )
        assertTrue(batchErr.orEmpty().contains("Batch \"HT-A\""))

        val editOk = StoreValidation.validateStoreStockIssue(
            txnType = "RM_ISSUE",
            entries = listOf(
                StoreStockCheckLine(
                    itemName = "A105 Forged Body 2 Inch",
                    qty = 6.0,
                    location = "Raw Material Area",
                    rack = "RM A-1",
                    heatBatchNo = "HT-A"
                )
            ),
            items = listOf(liveItem),
            storeTxns = listOf(grnA, grnB, existingIssue),
            excludeTxnId = "isu_1"
        )
        assertNull(editOk)
    }

    @Test
    fun ignoresPendingStockVerificationUntilApproved() {
        val item = makeItem(stockQty = 10.0)
        val grn = makeTxn(id = "g1", txnType = "GRN", qty = 10.0, heatBatchNo = "HT-1", rack = "RM A-1")
        val pendingSv = makeTxn(
            id = "sv_1",
            txnType = "STOCK_VERIFICATION",
            docNo = "SV/26-27/001",
            qty = 25.0,
            stockBefore = 10.0,
            heatBatchNo = "HT-1",
            rack = "RM A-1",
            status = "PENDING"
        )

        assertFalse(StoreValidation.isStockVerificationPosted(pendingSv))
        assertFalse(StoreValidation.isStockVerificationPosted(pendingSv.copy(status = "PENDING_APPROVAL")))
        val pendingStocks = ItemCountersSync.computeExpectedStockByItem(listOf(grn, pendingSv))
        assertEquals(10.0, pendingStocks["a105 forged body 2 inch"] ?: -1.0, 0.001)
        assertEquals(10.0, StoreCatalog.computeBatchStockForItem("A105 Forged Body 2 Inch", listOf(grn, pendingSv)).first().availableQty, 0.001)

        val verifiedSv = pendingSv.copy(status = "VERIFIED")
        assertTrue(StoreValidation.isStockVerificationPosted(verifiedSv))
        assertTrue(StoreValidation.isStockVerificationPosted(pendingSv.copy(status = "APPROVED")))
        val verifiedStocks = ItemCountersSync.computeExpectedStockByItem(listOf(grn, verifiedSv))
        assertEquals(25.0, verifiedStocks["a105 forged body 2 inch"] ?: -1.0, 0.001)
    }

    @Test
    fun validatesLocationsReturnsPrsOpeningStockAuditScrapAndRbac() {
        val loc = makeTxn(
            id = "loc_1",
            txnType = "STORE_LOCATION",
            docNo = "LOC/26-27/001",
            itemName = "Main Store",
            location = "Raw Material Area",
            rack = "RM A-1"
        )
        assertNotNull(
            StoreValidation.validateStoreLocationInput(
                docNo = "LOC/26-27/002",
                areaName = "Raw Material Area",
                rack = "rm a-1",
                existingTxns = listOf(loc)
            )
        )

        assertTrue(
            StoreValidation.validateStoreReturnInput(
                returnedQty = 3.0,
                previouslyReturned = 2.0,
                originalQty = 4.0,
                txnDate = "20-05-2026",
                returnedDate = "22-05-2026"
            ).orEmpty().contains("exceeds pending returnable balance")
        )
        assertTrue(
            StoreValidation.validateStoreReturnInput(
                returnedQty = 1.0,
                previouslyReturned = 0.0,
                originalQty = 4.0,
                txnDate = "20-05-2026",
                returnedDate = "19-05-2026"
            ).orEmpty().contains("earlier than Issue Date")
        )

        assertTrue(
            StoreValidation.validateStorePurchaseRequestInput(
                docNo = "IND/26-27/001",
                docDate = "20-05-2026",
                deliveryDate = "18-05-2026",
                lines = listOf("A105 Forged Body 2 Inch" to 5.0),
                existingPurchaseDocs = emptyList()
            ).orEmpty().contains("earlier than Request Date")
        )

        assertTrue(
            StoreValidation.validateOpeningStockInput(
                docNo = "OP/26-27/001",
                txnDate = "20-05-2026",
                itemName = "A105 Forged Body 2 Inch",
                qty = 10.0,
                price = 100.0,
                existingTxns = emptyList(),
                isAdmin = false
            ).orEmpty().contains("Only Admin")
        )

        val badScrap = GateAndAuditRecord(
            id = "sc_1",
            recordType = "SCRAP_REGISTER",
            docNo = "SCR/26-27/001",
            entryDate = "20-05-2026",
            itemName = "SS Turnings",
            grossWeightKg = 50.0,
            tareWeightKg = 60.0
        )
        assertTrue(
            StoreValidation.validateGateAuditScrapInput(badScrap, emptyList()).orEmpty().contains("cannot exceed Gross weight")
        )

        val approvedAudit = GateAndAuditRecord(
            id = "aud_1",
            recordType = "STOCK_AUDIT",
            docNo = "AUD/26-27/001",
            entryDate = "20-05-2026",
            itemName = "A105 Forged Body 2 Inch",
            systemQty = 10.0,
            physicalQty = 12.0,
            approvalStatus = "APPROVED"
        )
        assertTrue(
            StoreValidation.validateGateAuditScrapInput(approvedAudit, listOf(approvedAudit)).orEmpty().contains("already APPROVED")
        )

        val caps = StoreValidation.buildRbacCapabilities(
            isAdmin = false,
            canWrite = true,
            canModify = true,
            canDelete = false
        )
        assertTrue(caps.canWriteStore)
        assertFalse(caps.canManageOpeningStock)
        assertFalse(caps.canApproveStockAdjustment)
        assertFalse(caps.canOverrideCompletedInspection)
        assertFalse(caps.canLoadStoreDefaults)
    }

    @Test
    fun issueItemTypeGuardsExcludeFinishGoodsAndEnforceModeAllowedTypes() {
        val rm = makeItem(id = "i_rm", name = "SS 316 Bar").copy(itemType = "RAW_MATERIAL")
        val sf = makeItem(id = "i_sf", name = "Machined Bonnet").copy(itemType = "SEMI_FINISH")
        val pkg = makeItem(id = "i_pk", name = "Export Plywood Box").copy(itemType = "PACKING_MATERIAL")
        val cons = makeItem(id = "i_cn", name = "Carbide Insert").copy(itemType = "CONSUMABLE")
        val bomCons = makeItem(id = "i_bc", name = "PTFE Gland Packing").copy(itemType = "CONSUMABLE")
        val fg = makeItem(id = "i_fg", name = "15MM Gate Valve").copy(itemType = "FINISH_GOODS")
        val prcReq = setOf("SS 316 Bar", "PTFE Gland Packing")

        assertNull(StoreValidation.validateIssueItemType("RM_ISSUE", rm, prcReq))
        assertNull(StoreValidation.validateIssueItemType("RM_ISSUE", sf, prcReq))
        assertNull(StoreValidation.validateIssueItemType("RM_ISSUE", pkg, prcReq))
        assertNull(StoreValidation.validateIssueItemType("RM_ISSUE", bomCons, prcReq))
        assertTrue(StoreValidation.validateIssueItemType("RM_ISSUE", cons, prcReq).orEmpty().contains("Required Materials"))
        assertTrue(StoreValidation.validateIssueItemType("RM_ISSUE", fg, prcReq).orEmpty().contains("Finished Goods"))

        assertNull(StoreValidation.validateIssueItemType("TOOL_ISSUE", cons, prcReq))
        assertTrue(StoreValidation.validateIssueItemType("TOOL_ISSUE", rm, prcReq).orEmpty().contains("Consumable"))
        assertTrue(StoreValidation.validateIssueItemType("TOOL_ISSUE", pkg, prcReq).orEmpty().contains("Consumable"))
        assertTrue(StoreValidation.validateIssueItemType("TOOL_ISSUE", fg, prcReq).orEmpty().contains("Finished Goods"))
    }
}
