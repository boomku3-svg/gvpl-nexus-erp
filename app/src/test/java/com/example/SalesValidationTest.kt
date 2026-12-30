package com.example

import com.example.data.CrmServiceRecord
import com.example.data.DispatchRecord
import com.example.data.ErpValidation
import com.example.data.GvplSalesCatalog
import com.example.data.GvplUserCatalog
import com.example.data.ItemRecord
import com.example.data.PrcRecord
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesDueStatus
import com.example.data.SalesFeasibilityEngine
import com.example.data.SalesLineItem
import com.example.data.SalesOrderEngineeringMeta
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
class SalesValidationTest {

    private fun makeLine(
        itemName: String = "Needle Valve 1/2\" NPT",
        qty: Double = 10.0,
        price: Double = 500.0,
        discPercent: Double = 0.0,
        gstPercent: Double = 18.0,
        toolCost: Double = 0.0,
        deliveryDate: String = "2026-07-01"
    ) = SalesLineItem(
        itemName = itemName,
        qty = qty,
        price = price,
        discPercent = discPercent,
        gstPercent = gstPercent,
        toolCost = toolCost,
        deliveryDate = deliveryDate
    )

    private fun makeSalesDoc(
        id: String = "so_1",
        docType: String = "SALES_ORDER",
        docNo: String = "SO/26-27/1",
        revNo: String = "00",
        docDate: String = "2026-06-15",
        deliveryDate: String = "2026-07-15",
        customerName: String = "Apex Valves Ltd",
        sourceDocId: String = "",
        sourceDocNo: String = "",
        status: String = "PENDING",
        feasibleStatus: String = "FEASIBLE",
        freightAmount: Double = 0.0,
        packingAmount: Double = 0.0,
        lines: List<SalesLineItem> = listOf(makeLine())
    ) = SalesDocRecord(
        id = id,
        docType = docType,
        docNo = docNo,
        revNo = revNo,
        docDate = docDate,
        deliveryDate = deliveryDate,
        customerName = customerName,
        sourceDocId = sourceDocId,
        sourceDocNo = sourceDocNo,
        status = status,
        feasibleStatus = feasibleStatus,
        freightAmount = freightAmount,
        packingAmount = packingAmount,
        itemsJson = GvplSalesCatalog.serializeSalesLines(lines)
    )

    private fun makeFgItem(
        itemName: String = "Needle Valve 1/2\" NPT",
        stockQty: Double = 20.0
    ) = ItemRecord(
        id = "fg_1",
        itemType = "FINISH_GOODS",
        itemCode = "FG-NV-05",
        itemName = itemName,
        category = "Needle Valve",
        uom = "NOS",
        stockQty = stockQty,
        price = 500.0
    )

    private fun makeFinalQcPass(
        itemName: String = "Needle Valve 1/2\" NPT",
        reportNo: String = "FQ/26-27/001"
    ) = QcRecord(
        id = "qc_1",
        qcModule = "FINAL_QC",
        reportNo = reportNo,
        productName = itemName,
        acceptedQty = 12.0,
        result = "PASS"
    )

    private fun makePrc(
        id: String = "prc_1",
        prcNo: String = "PRC/26-27/1",
        soNo: String = "SO/26-27/1",
        productName: String = "Needle Valve 1/2\" NPT",
        qty: Double = 10.0,
        completedQty: Double = 10.0,
        status: String = "COMPLETED"
    ) = PrcRecord(
        id = id,
        prcNo = prcNo,
        soNo = soNo,
        productName = productName,
        qty = qty,
        completedQty = completedQty,
        batchNo = "B-001",
        status = status
    )

    @Test
    fun crmCollectionMapsToPackingDispatchAndRbacEnforcesAdminOverride() {
        assertEquals("Packing & Dispatch", GvplUserCatalog.collectionToModuleKey("crm_and_service_records"))

        val operator = SalesValidation.buildRbacCapabilities(
            isAdmin = false,
            canWriteSales = true,
            canModifySales = true,
            canDeleteSales = false,
            canModifyNpd = true,
            canWritePurchase = false,
            canWriteProduction = false
        )
        assertTrue(operator.canWriteSales)
        assertTrue(operator.canModifySales)
        assertFalse(operator.canDeleteSales)
        assertTrue(operator.canModifyNpd)
        assertFalse(operator.canOverrideClosed)

        val npdOnly = SalesValidation.buildRbacCapabilities(
            isAdmin = false,
            canWriteSales = false,
            canModifySales = false,
            canDeleteSales = false,
            canModifyNpd = true
        )
        val enq = makeSalesDoc(id = "enq_1", docType = "ENQUIRY", docNo = "ENQ/26-27/1", status = "PENDING")
        assertTrue(
            SalesValidation.validateSalesDocSave(
                doc = enq,
                lines = listOf(makeLine(price = 0.0)),
                existingDocs = listOf(enq),
                previousDoc = enq,
                rbac = npdOnly
            ).valid
        )
        val so = makeSalesDoc(id = "so_1", status = "COMPLETED")
        assertFalse(
            SalesValidation.validateSalesDocSave(
                doc = so.copy(status = "PENDING"),
                lines = listOf(makeLine()),
                existingDocs = listOf(so),
                previousDoc = so,
                rbac = operator
            ).valid
        )

        val admin = SalesValidation.buildRbacCapabilities(
            isAdmin = true,
            canWriteSales = false,
            canModifySales = false,
            canDeleteSales = false
        )
        assertTrue(
            SalesValidation.validateSalesDocSave(
                doc = so.copy(status = "PENDING"),
                lines = listOf(makeLine()),
                existingDocs = listOf(so),
                previousDoc = so,
                rbac = admin
            ).valid
        )
    }

    @Test
    fun salesLinesAndDocValidationBlockZeroQtyBadRatesDatesDuplicatesAndAllowQuoteRevisions() {
        assertFalse(SalesValidation.validateSalesLines(listOf(makeLine(qty = 0.0)), "SALES_ORDER").isEmpty())
        assertTrue(SalesValidation.validateSalesLines(listOf(makeLine(price = 0.0)), "ENQUIRY").isEmpty())
        assertFalse(SalesValidation.validateSalesLines(listOf(makeLine(price = 0.0)), "QUOTATION").isEmpty())
        assertFalse(SalesValidation.validateSalesLines(listOf(makeLine(discPercent = 105.0)), "QUOTATION").isEmpty())
        assertFalse(SalesValidation.validateSalesLines(listOf(makeLine(gstPercent = 32.0)), "QUOTATION").isEmpty())

        val badDateDoc = makeSalesDoc(id = "", docDate = "2026-06-15", deliveryDate = "2026-06-10")
        assertFalse(SalesValidation.validateSalesDocSave(badDateDoc, listOf(makeLine()), emptyList()).valid)

        val existingQ = makeSalesDoc(id = "sq_1", docType = "QUOTATION", docNo = "SQ/26-27/1", revNo = "00", sourceDocId = "enq_1")
        val dupRev = makeSalesDoc(id = "", docType = "QUOTATION", docNo = "SQ/26-27/1", revNo = "00")
        assertFalse(SalesValidation.validateSalesDocSave(dupRev, listOf(makeLine()), listOf(existingQ)).valid)

        val nextRev = makeSalesDoc(id = "", docType = "QUOTATION", docNo = "SQ/26-27/1", revNo = "01")
        assertTrue(SalesValidation.validateSalesDocSave(nextRev, listOf(makeLine()), listOf(existingQ)).valid)

        val dupConversion = makeSalesDoc(id = "", docType = "QUOTATION", docNo = "SQ/26-27/2", sourceDocId = "enq_1", sourceDocNo = "ENQ/26-27/1")
        assertFalse(SalesValidation.validateSalesDocSave(dupConversion, listOf(makeLine()), listOf(existingQ)).valid)

        val enq = makeSalesDoc(id = "enq_1", docType = "ENQUIRY", docNo = "ENQ/26-27/1", feasibleStatus = "NOT_FEASIBLE")
        assertFalse(SalesValidation.validateConversionEligibility(enq, "QUOTATION", emptyList()).valid)
        assertFalse(
            SalesValidation.validateConversionEligibility(
                enq.copy(feasibleStatus = "FEASIBLE"),
                "QUOTATION",
                listOf(existingQ)
            ).valid
        )
    }

    @Test
    fun salesDocDeleteBlocksLinkedDownstreamDispatchAndPrc() {
        val enq = makeSalesDoc(id = "enq_1", docType = "ENQUIRY", docNo = "ENQ/26-27/1")
        val quote = makeSalesDoc(id = "sq_1", docType = "QUOTATION", docNo = "SQ/26-27/1", sourceDocId = "enq_1")
        assertFalse(SalesValidation.validateSalesDocDelete(enq, listOf(enq, quote), emptyList(), emptyList()).valid)

        val so = makeSalesDoc(id = "so_1", docType = "SALES_ORDER", docNo = "SO/26-27/1")
        val dc = DispatchRecord(id = "dc_1", recordType = "DELIVERY_CHALLAN", dispatchNo = "DC/26-27/1", soNo = "SO/26-27/1", status = "DISPATCHED")
        assertFalse(SalesValidation.validateSalesDocDelete(so, listOf(so), listOf(dc), emptyList()).valid)

        val prc = makePrc(soNo = "SO/26-27/1", status = "IN_PROGRESS")
        assertFalse(SalesValidation.validateSalesDocDelete(so, listOf(so), emptyList(), listOf(prc)).valid)
    }

    @Test
    fun packingAndChallanValidationBlockOverPackOverChallanNegativeStockAndBatchMismatch() {
        val so = makeSalesDoc(id = "so_1", docNo = "SO/26-27/1", lines = listOf(makeLine(qty = 10.0)))
        val fg = makeFgItem(stockQty = 12.0)
        val qc = makeFinalQcPass()
        val prc = makePrc(qty = 12.0, completedQty = 12.0)

        val existingPack = DispatchRecord(
            id = "pk_1",
            recordType = "PACKING",
            dispatchNo = "PP/26-27/1",
            soNo = "SO/26-27/1",
            customerName = "Apex Valves Ltd",
            productName = fg.itemName,
            totalQty = 6.0,
            status = "PACKED"
        )
        val overPack = existingPack.copy(id = "", dispatchNo = "PP/26-27/2", totalQty = 5.0)
        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = overPack,
                existingDispatches = listOf(existingPack),
                allSalesDocs = listOf(so),
                items = listOf(fg),
                prcs = listOf(prc),
                qcRecords = listOf(qc)
            ).valid
        )

        val batchMismatchPack = existingPack.copy(
            id = "",
            dispatchNo = "PP/26-27/3",
            totalQty = 4.0,
            batchDetailsJson = """[{"location":"FG","batchNo":"B-001","currentStock":12,"packingQty":3}]"""
        )
        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = batchMismatchPack,
                existingDispatches = listOf(existingPack),
                allSalesDocs = listOf(so),
                items = listOf(fg),
                prcs = listOf(prc),
                qcRecords = listOf(qc)
            ).valid
        )

        // Challan referencing active Packing blocks Packing delete for non-Admin
        val linkedDc = DispatchRecord(
            id = "dc_1",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/26-27/1",
            soNo = "SO/26-27/1",
            customerName = "Apex Valves Ltd",
            productName = fg.itemName,
            totalQty = 6.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 6.0))),
            status = "READY",
            remark = "From Packing PP/26-27/1"
        )
        val nonAdmin = SalesValidation.buildRbacCapabilities(false, true, true, true)
        assertFalse(SalesValidation.validateDispatchDelete(existingPack, listOf(existingPack, linkedDc), nonAdmin).valid)

        // Over-challan vs SO remaining (10 - 6 = 4 remaining)
        val overDc = linkedDc.copy(
            id = "",
            dispatchNo = "DC/26-27/2",
            totalQty = 5.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 5.0))),
            remark = ""
        )
        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = overDc,
                existingDispatches = listOf(linkedDc),
                allSalesDocs = listOf(so),
                items = listOf(fg),
                prcs = listOf(prc),
                qcRecords = listOf(qc)
            ).valid
        )

        // Batch box qty exceeding batch stock
        val overBatchDc = linkedDc.copy(
            id = "",
            dispatchNo = "DC/26-27/3",
            totalQty = 3.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(qty = 3.0))),
            batchDetailsJson = """[{"location":"FG","batchNo":"B-001","stock":2,"boxQty":3}]""",
            remark = ""
        )
        assertFalse(
            SalesValidation.validateDispatchSave(
                dsp = overBatchDc,
                existingDispatches = listOf(linkedDc),
                allSalesDocs = listOf(so),
                items = listOf(fg),
                prcs = listOf(prc),
                qcRecords = listOf(qc)
            ).valid
        )

        // Duplicate SO line aggregation in ErpValidation.validateDeliveryChallanAgainstSo
        val aggSoLines = listOf(makeLine(itemName = "Valve A", qty = 4.0), makeLine(itemName = "Valve A", qty = 6.0))
        assertNull(
            ErpValidation.validateDeliveryChallanAgainstSo(
                dcLines = listOf("Valve A" to 5.0, "Valve A" to 5.0),
                so = so,
                soLines = aggSoLines,
                alreadyDispatchedByItem = emptyMap()
            )
        )
        assertNotNull(
            ErpValidation.validateDeliveryChallanAgainstSo(
                dcLines = listOf("Valve A" to 6.0, "Valve A" to 5.0),
                so = so,
                soLines = aggSoLines,
                alreadyDispatchedByItem = emptyMap()
            )
        )
    }

    @Test
    fun crmServiceValidationAndSequenceGeneration() {
        val existing = listOf(
            CrmServiceRecord(id = "c1", recordType = "CRM_FOLLOWUP", docNo = "CRM/26-27/005", customerName = "Apex", status = "OPEN"),
            CrmServiceRecord(id = "w1", recordType = "WARRANTY_SERVICE", docNo = "WRN/26-27/002", customerName = "Apex", status = "CLOSED")
        )
        assertEquals("CRM/26-27/006", SalesValidation.nextCrmDocNo("CRM_FOLLOWUP", "26-27", existing))
        assertEquals("WRN/26-27/003", SalesValidation.nextCrmDocNo("WARRANTY_SERVICE", "26-27", existing))

        val lostNoReason = CrmServiceRecord(
            id = "",
            recordType = "CRM_FOLLOWUP",
            docNo = "CRM/26-27/006",
            customerName = "Apex",
            stage = "LOST",
            lostReason = "",
            status = "LOST"
        )
        assertFalse(SalesValidation.validateCrmServiceSave(lostNoReason, existing).valid)

        val badWarrantyDates = CrmServiceRecord(
            id = "",
            recordType = "WARRANTY_SERVICE",
            docNo = "WRN/26-27/003",
            customerName = "Apex",
            warrantyStartDate = "2026-06-20",
            warrantyEndDate = "2026-06-10",
            serviceCost = 100.0
        )
        assertFalse(SalesValidation.validateCrmServiceSave(badWarrantyDates, existing).valid)

        val nonAdmin = SalesValidation.buildRbacCapabilities(false, true, true, true)
        assertFalse(SalesValidation.validateCrmServiceDelete(existing[1], nonAdmin).valid)
    }

    @Test
    fun catalogHelpersPreserveZeroQtyClampChargesComputeDueStatusAndFilterMonitorLines() {
        val parsed = GvplSalesCatalog.parseSalesLines("""[{"itemName":"Ball Valve","qty":0,"price":100}]""")
        assertEquals(1, parsed.size)
        assertEquals(0.0, parsed[0].qty, 0.0001)

        val tax = GvplSalesCatalog.calculateTaxSummary(
            lines = listOf(makeLine(qty = 1.0, price = 100.0, gstPercent = 18.0)),
            freightAmount = -50.0,
            packingAmount = Double.NaN,
            gstType = "LOCAL"
        )
        assertEquals(0.0, tax.freightAmount, 0.0001)
        assertEquals(0.0, tax.packingAmount, 0.0001)
        assertEquals(118.0, tax.netAmount, 0.01)

        assertEquals(SalesDueStatus.OVERDUE, SalesValidation.computeSalesDueStatus(-2, 5.0))
        assertEquals(SalesDueStatus.DUE_TODAY, SalesValidation.computeSalesDueStatus(0, 5.0))
        assertEquals(SalesDueStatus.UPCOMING, SalesValidation.computeSalesDueStatus(3, 5.0))
        assertEquals(SalesDueStatus.NONE, SalesValidation.computeSalesDueStatus(-2, 0.0))

        val so = makeSalesDoc(id = "so_1", docNo = "SO/26-27/1", lines = listOf(makeLine(itemName = "Valve A", qty = 10.0)))
        val blankSoPrc = makePrc(id = "p_blank", soNo = "", productName = "Valve A", qty = 7.0, completedQty = 0.0, status = "IN_PROGRESS")
        val cancelledDc = DispatchRecord(
            id = "dc_c",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/C",
            soNo = "SO/26-27/1",
            productName = "Valve A",
            totalQty = 4.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(itemName = "Valve A", qty = 4.0))),
            status = "CANCELLED"
        )
        val unrelatedDc = DispatchRecord(
            id = "dc_u",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/U",
            soNo = "SO/26-27/1",
            productName = "Other Valve",
            totalQty = 3.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(itemName = "Other Valve", qty = 3.0))),
            status = "DISPATCHED"
        )
        val monitor = GvplSalesCatalog.buildOrderMonitorLines(
            salesOrders = listOf(so),
            items = listOf(makeFgItem(itemName = "Valve A", stockQty = 5.0)),
            prcs = listOf(blankSoPrc),
            dispatches = listOf(cancelledDc, unrelatedDc)
        )
        assertEquals(1, monitor.size)
        assertEquals(0.0, monitor[0].wipQty, 0.0001)
        assertEquals(0.0, monitor[0].dispatchQty, 0.0001)
        assertEquals(10.0, monitor[0].pendingQty, 0.0001)

        // Feasibility subtracts already-dispatched qty from other open SO reservations
        val otherSo = makeSalesDoc(id = "so_other", docNo = "SO/26-27/9", lines = listOf(makeLine(itemName = "Valve A", qty = 10.0)))
        val partialDc = DispatchRecord(
            id = "dc_p",
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = "DC/9",
            soNo = "SO/26-27/9",
            productName = "Valve A",
            totalQty = 6.0,
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(makeLine(itemName = "Valve A", qty = 6.0))),
            status = "DISPATCHED"
        )
        val reportWithoutDc = SalesFeasibilityEngine.evaluate(
            lines = listOf(makeLine(itemName = "Valve A", qty = 4.0)),
            allItems = listOf(makeFgItem(itemName = "Valve A", stockQty = 10.0)),
            allSalesDocs = listOf(otherSo),
            allPurchaseDocs = emptyList(),
            downtimeRecords = emptyList(),
            currentOrderId = "",
            meta = SalesOrderEngineeringMeta(),
            allDispatches = emptyList()
        )
        val reportWithDc = SalesFeasibilityEngine.evaluate(
            lines = listOf(makeLine(itemName = "Valve A", qty = 4.0)),
            allItems = listOf(makeFgItem(itemName = "Valve A", stockQty = 10.0)),
            allSalesDocs = listOf(otherSo),
            allPurchaseDocs = emptyList(),
            downtimeRecords = emptyList(),
            currentOrderId = "",
            meta = SalesOrderEngineeringMeta(),
            allDispatches = listOf(partialDc)
        )
        assertTrue(reportWithDc.components.first().freeStockQty > reportWithoutDc.components.first().freeStockQty)
    }

    @Test
    fun multipleRevisionsOfOneQuotationCannotBothConvertToSalesOrder() {
        val quoteRev0 = makeSalesDoc(
            id = "qt_rev0",
            docType = "QUOTATION",
            docNo = "QT/26-27/1",
            revNo = "00",
            status = "COMPLETED"
        )
        val quoteRev1 = makeSalesDoc(
            id = "qt_rev1",
            docType = "QUOTATION",
            docNo = "qt/26-27/1",
            revNo = "01",
            status = "APPROVED"
        )
        val activeSo = makeSalesDoc(
            id = "so_1",
            docType = "SALES_ORDER",
            docNo = "SO/26-27/1",
            sourceDocId = "qt_rev0",
            sourceDocNo = "QT/26-27/1",
            status = "APPROVED"
        )

        val eligBlocked = SalesValidation.validateConversionEligibility(
            sourceDoc = quoteRev1,
            targetDocType = "SALES_ORDER",
            existingDocs = listOf(quoteRev0, quoteRev1, activeSo)
        )
        assertFalse(eligBlocked.valid)
        assertTrue(eligBlocked.errors.any { it.contains("already converted", ignoreCase = true) })

        val saveBlocked = SalesValidation.validateSalesDocSave(
            doc = makeSalesDoc(
                id = "",
                docType = "SALES_ORDER",
                docNo = "SO/26-27/2",
                sourceDocId = "qt_rev1",
                sourceDocNo = "QT/26-27/1",
                status = "PENDING"
            ),
            lines = listOf(makeLine()),
            existingDocs = listOf(quoteRev0, quoteRev1, activeSo)
        )
        assertFalse(saveBlocked.valid)
        assertTrue(saveBlocked.errors.any { it.contains("already converted", ignoreCase = true) })

        val allowedAfterCancel = SalesValidation.validateSalesDocSave(
            doc = makeSalesDoc(
                id = "",
                docType = "SALES_ORDER",
                docNo = "SO/26-27/2",
                sourceDocId = "qt_rev1",
                sourceDocNo = "QT/26-27/1",
                status = "PENDING"
            ),
            lines = listOf(makeLine()),
            existingDocs = listOf(quoteRev0, quoteRev1, activeSo.copy(status = "CANCELLED"))
        )
        assertTrue(allowedAfterCancel.valid)
    }

    @Test
    fun feasibilityEngineConsumesSharedFgStockAcrossMultipleLines() {
        val report = SalesFeasibilityEngine.evaluate(
            lines = listOf(
                makeLine(itemName = "Needle Valve 1/2\" NPT", qty = 6.0),
                makeLine(itemName = "Needle Valve 1/2\" NPT", qty = 6.0)
            ),
            allItems = listOf(makeFgItem(itemName = "Needle Valve 1/2\" NPT", stockQty = 8.0)),
            allSalesDocs = emptyList(),
            allPurchaseDocs = emptyList(),
            downtimeRecords = emptyList(),
            currentOrderId = "",
            meta = SalesOrderEngineeringMeta(),
            allDispatches = emptyList()
        )
        val row = report.components.first()
        assertEquals(12.0, row.requiredQty, 0.001)
        assertEquals(4.0, row.shortageQty, 0.001)
        assertEquals("SHORTAGE", row.status)
    }
}
