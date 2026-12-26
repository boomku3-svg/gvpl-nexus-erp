package com.example

import com.example.data.ConfigMasterRecord
import com.example.data.DispatchLogisticsMeta
import com.example.data.DispatchRecord
import com.example.data.EnterpriseEngines
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplReportEngine
import com.example.data.GvplSalesCatalog
import com.example.data.GvplUserCatalog
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.PackingDispatchEngine
import com.example.data.PodStatus
import com.example.data.PrcRecord
import com.example.data.ProcessLogRecord
import com.example.data.PurchaseDocRecord
import com.example.data.QcRecord
import com.example.data.ReportDataset
import com.example.data.ReportFilterState
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.StoreTxnRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportEngineTest {

    private fun baseDataset(
        items: List<ItemRecord> = emptyList(),
        purchaseDocs: List<PurchaseDocRecord> = emptyList(),
        storeTxns: List<StoreTxnRecord> = emptyList(),
        prcs: List<PrcRecord> = emptyList(),
        processLogs: List<ProcessLogRecord> = emptyList(),
        qcRecords: List<QcRecord> = emptyList(),
        dispatches: List<DispatchRecord> = emptyList(),
        salesDocs: List<SalesDocRecord> = emptyList(),
        machineDowntimes: List<MachineDowntimeRecord> = emptyList(),
        configMasters: List<ConfigMasterRecord> = emptyList(),
        financeVouchers: List<FinanceVoucherRecord> = emptyList(),
        selectedFy: String = "26-27"
    ) = ReportDataset(
        companyInfo = null,
        items = items,
        parties = emptyList(),
        purchaseDocs = purchaseDocs,
        storeTxns = storeTxns,
        prcs = prcs,
        processLogs = processLogs,
        outsourceChallans = emptyList(),
        qcRecords = qcRecords,
        dispatches = dispatches,
        salesDocs = salesDocs,
        machineDowntimes = machineDowntimes,
        configMasters = configMasters,
        financeVouchers = financeVouchers,
        selectedFy = selectedFy
    )

    @Test
    fun catalogHas8ModulesAnd30UniqueReportKeys() {
        assertEquals(8, GvplUserCatalog.REPORT_PERMISSION_MODULES.size)
        val keys = GvplUserCatalog.REPORT_PERMISSION_MODULES.flatMap { m -> m.reports.map { it.key } }
        assertEquals(30, keys.size)
        assertEquals(30, keys.toSet().size)
        assertTrue("rpt:sales:quotation_pipeline" in keys)
        assertTrue("rpt:sales:dispatch_pod_register" in keys)
        assertTrue("rpt:accounts:gst_aging_register" in keys)
        assertTrue("rpt:npd:feasibility_pipeline" in keys)

        assertTrue(GvplReportEngine.filterCapabilities("rpt:accounts:gst_aging_register").status)
        assertFalse(GvplReportEngine.filterCapabilities("rpt:store:bill_of_material").scopeByFy)
    }

    @Test
    fun fyScopingAndCancelledExclusionWorkAcrossRegisters() {
        val ds = baseDataset(
            purchaseDocs = listOf(
                PurchaseDocRecord(id = "po-26", docType = "PO", docNo = "PO/26-27/001", docDate = "2026-05-10", partyName = "Sup A", itemName = "Cast", orderQty = 10.0, status = "APPROVED"),
                PurchaseDocRecord(id = "po-25", docType = "PO", docNo = "PO/25-26/099", docDate = "2026-02-10", partyName = "Sup A", itemName = "Cast", orderQty = 20.0, status = "COMPLETED"),
                PurchaseDocRecord(id = "po-can", docType = "PO", docNo = "PO/26-27/002", docDate = "2026-05-12", partyName = "Sup A", itemName = "Cast", orderQty = 5.0, status = "CANCELLED")
            )
        )

        val activeRes = GvplReportEngine.generate("rpt:purchase:purchase_order_monitoring", ds, ReportFilterState(scopeByFy = true))
        assertEquals(1, activeRes.rows.size)
        assertEquals("PO/26-27/001", activeRes.rows[0].cells["docNo"])

        val allRes = GvplReportEngine.generate("rpt:purchase:purchase_order_monitoring", ds, ReportFilterState(scopeByFy = false))
        assertEquals(2, allRes.rows.size)
        assertTrue(allRes.rows.none { it.cells["docNo"] == "PO/26-27/002" })
    }

    @Test
    fun incomingRejectionAvoidsDoubleCountingLinkedIqc() {
        val grn = StoreTxnRecord(
            id = "grn-1",
            txnType = "GRN",
            docNo = "GRN/26-27/010",
            txnDate = "2026-05-18",
            partyName = "Shree Castings",
            itemName = "WCB Casting 50MM",
            qty = 50.0,
            acceptedQty = 45.0,
            rejectedQty = 5.0,
            status = "COMPLETED"
        )
        val iqc = QcRecord(
            id = "qc-1",
            reportNo = "IQC/26-27/010",
            inspectionDate = "2026-05-19",
            productName = "WCB Casting 50MM",
            qcModule = "INWARD_QC",
            refDocNo = "GRN/26-27/010",
            partyName = "Shree Castings",
            inspectedQty = 50.0,
            acceptedQty = 45.0,
            rejectedQty = 5.0,
            result = "FAIL",
            remarks = "Blowholes"
        )
        val res = GvplReportEngine.generate(
            "rpt:purchase:incoming_rejection_short",
            baseDataset(storeTxns = listOf(grn), qcRecords = listOf(iqc)),
            ReportFilterState()
        )
        assertEquals(1, res.rows.size)
        assertEquals("5.00", res.summaryMetrics[1].value)
    }

    @Test
    fun oeeUsesMastersCopqHasNoFloorAndMtbfOrdersChronologically() {
        val shiftMaster = ConfigMasterRecord(id = "cfg-s", masterType = "SHIFT", code = "SH-DAY", name = "DAY", numericA = 10.0, numericC = 600.0, status = "ACTIVE")
        val machineMaster = ConfigMasterRecord(id = "cfg-m", masterType = "MACHINE", code = "MC-1", name = "CNC-01", numericA = 4.0, numericB = 40.0, status = "ACTIVE")
        val ds = baseDataset(
            configMasters = listOf(shiftMaster, machineMaster),
            processLogs = listOf(
                ProcessLogRecord(id = "pl-1", prcNo = "PRC/26-27/001", logDate = "2026-05-25", machineName = "CNC-01", shiftName = "DAY", acceptedQty = 32.0, rejectedQty = 4.0),
                ProcessLogRecord(id = "pl-2", prcNo = "PRC/26-27/001", logDate = "2026-05-25", machineName = "CNC-01", shiftName = "DAY", acceptedQty = 4.0, rejectedQty = 0.0)
            ),
            machineDowntimes = listOf(
                MachineDowntimeRecord(
                    id = "dt-2", logNo = "BD/26-27/002", logDate = "2026-05-28", machineName = "CNC-01",
                    startTime = "14:00", endTime = "16:00", downtimeMinutes = 120, status = "RESOLVED", recordType = "BREAKDOWN"
                ),
                MachineDowntimeRecord(
                    id = "dt-1", logNo = "BD/26-27/001", logDate = "2026-05-25", machineName = "CNC-01",
                    startTime = "08:00", endTime = "09:00", downtimeMinutes = 60, status = "RESOLVED", recordType = "BREAKDOWN"
                )
            )
        )

        val oee = GvplReportEngine.generate("rpt:production:oee_register", ds, ReportFilterState())
        assertEquals(1, oee.rows.size)
        assertEquals("70.00%", oee.rows[0].cells["availabilityPct"])
        assertEquals("63.00%", oee.rows[0].cells["oeePct"])

        val copqEmpty = GvplReportEngine.generate("rpt:quality:cost_of_poor_quality", baseDataset(), ReportFilterState())
        assertEquals(0, copqEmpty.rows.size)
        assertEquals("INR 0", copqEmpty.summaryMetrics[0].value)

        val bd = GvplReportEngine.generate("rpt:maintenance:breakdown_maintenance_register", ds, ReportFilterState())
        assertEquals(2, bd.rows.size)
        assertEquals("BD/26-27/001", bd.rows[0].cells["logNo"])
        assertEquals("-", bd.rows[0].cells["tbfHrs"])
        assertEquals("BD/26-27/002", bd.rows[1].cells["logNo"])
        assertEquals("72.00", bd.rows[1].cells["tbfHrs"])
    }

    @Test
    fun fourNewReportsReturnLiveSalesDispatchGstAndNpdData() {
        val enq = SalesDocRecord(
            id = "enq-1", docType = "ENQUIRY", docNo = "SE/26-27/001", docDate = "2026-05-15",
            customerName = "Apex Industrial", feasibleStatus = "FEASIBLE", status = "APPROVED",
            itemsJson = GvplSalesCatalog.serializeSalesLines(
                listOf(
                    SalesLineItem(itemName = "Gate Valve 50MM", qty = 10.0, price = 2000.0, feasibilityStatus = "FEASIBLE"),
                    SalesLineItem(itemName = "Globe Valve 80MM", qty = 5.0, price = 3000.0, feasibilityStatus = "NOT_FEASIBLE")
                )
            )
        )
        val quot = SalesDocRecord(
            id = "qt-1", docType = "QUOTATION", docNo = "QT/26-27/001", docDate = "2026-05-18",
            customerName = "Apex Industrial", sourceDocId = "enq-1", sourceDocNo = "SE/26-27/001",
            subTotal = 20000.0, netAmount = 23600.0, status = "APPROVED",
            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(SalesLineItem(itemName = "Gate Valve 50MM", qty = 10.0, price = 2000.0)))
        )
        val so = SalesDocRecord(
            id = "so-1", docType = "SALES_ORDER", docNo = "SO/26-27/001", docDate = "2026-05-20",
            customerName = "Apex Industrial", sourceDocId = "qt-1", sourceDocNo = "QT/26-27/001",
            subTotal = 20000.0, netAmount = 23600.0, status = "APPROVED"
        )
        val dc = DispatchRecord(
            id = "dc-1", dispatchNo = "DC/26-27/001", dispatchDate = "2026-06-01",
            customerName = "Apex Industrial", soNo = "SO/26-27/001", invoiceNo = "INV/26-27/001",
            recordType = "DELIVERY_CHALLAN", productName = "Gate Valve 50MM", totalQty = 10.0, boxCount = 2,
            lrNo = "LR-882",
            boxDetailsText = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
                "Wooden boxes",
                DispatchLogisticsMeta(ewayBillNo = "EWB-123456", podStatus = PodStatus.DELIVERED, podDate = "2026-06-03", receivedBy = "Store Incharge")
            ),
            status = "DISPATCHED"
        )
        val inv = FinanceVoucherRecord(
            id = "fv-1", voucherType = "SALES_INVOICE", voucherNo = "INV/26-27/001", voucherDate = "2026-06-01",
            dueDate = "2026-07-01", partyName = "Apex Industrial", partyGstin = "24AABCA0000A1Z5",
            subTotal = 20000.0, cgstAmount = 1800.0, sgstAmount = 1800.0, netAmount = 23600.0,
            paidAmount = 10000.0, balanceAmount = 13600.0, status = "PARTIAL"
        )

        val ds = baseDataset(salesDocs = listOf(enq, quot, so), dispatches = listOf(dc), financeVouchers = listOf(inv))

        val qtRes = GvplReportEngine.generate("rpt:sales:quotation_pipeline", ds, ReportFilterState())
        assertEquals(1, qtRes.rows.size)
        assertEquals("CONVERTED", qtRes.rows[0].cells["status"])
        assertEquals("SO/26-27/001", qtRes.rows[0].cells["linkedSoNo"])

        val podRes = GvplReportEngine.generate("rpt:sales:dispatch_pod_register", ds, ReportFilterState())
        assertEquals(1, podRes.rows.size)
        assertEquals("DELIVERED", podRes.rows[0].cells["podStatus"])
        assertEquals("EWB-123456", podRes.rows[0].cells["ewayBillNo"])

        val gstRes = GvplReportEngine.generate("rpt:accounts:gst_aging_register", ds, ReportFilterState())
        assertEquals(1, gstRes.rows.size)
        assertEquals("13,600.00", gstRes.rows[0].cells["balance"])

        val npdRes = GvplReportEngine.generate("rpt:npd:feasibility_pipeline", ds, ReportFilterState())
        assertEquals(1, npdRes.rows.size)
        assertEquals("1F / 1NF / 2T", npdRes.rows[0].cells["lineBreakdown"])
        assertEquals("QT/26-27/001", npdRes.rows[0].cells["linkedQuot"])
    }

    @Test
    fun prcJobCostingUsesBomMasterRatesAndBuildsReportResult() {
        val fg = ItemRecord(
            id = "fg-1", itemType = "FINISH_GOODS", itemName = "Gate Valve 50MM", price = 2500.0,
            bomSummary = "WCB Casting 50MM :: 1\nStem SS316 :: 1"
        )
        val rm1 = ItemRecord(id = "rm-1", itemType = "RAW_MATERIAL", itemName = "WCB Casting 50MM", price = 450.0)
        val rm2 = ItemRecord(id = "rm-2", itemType = "RAW_MATERIAL", itemName = "Stem SS316", price = 150.0)
        val stageCfg = ConfigMasterRecord(
            id = "st-m", masterType = "PROCESS_STAGE", code = "STG-1", name = "Finish Machining",
            numericA = 90.0, status = "ACTIVE"
        )
        val prcs = listOf(
            PrcRecord(id = "p1", prcNo = "PRC/26-27/001", prcDate = "2026-05-22", productName = "Gate Valve 50MM", qty = 10.0, completedQty = 10.0, orderValue = 25000.0, status = "COMPLETED"),
            PrcRecord(id = "p2", prcNo = "PRC/26-27/002", prcDate = "2026-05-23", productName = "Gate Valve 50MM", qty = 5.0, status = "CANCELLED"),
            PrcRecord(id = "p3", prcNo = "PRC/25-26/080", prcDate = "2026-01-10", productName = "Gate Valve 50MM", qty = 5.0, status = "COMPLETED")
        )
        val logs = listOf(
            ProcessLogRecord(id = "l1", prcNo = "PRC/26-27/001", stageName = "Finish Machining", acceptedQty = 10.0, rejectedQty = 0.0)
        )

        val rows = EnterpriseEngines.computePrcJobCosting(
            prcs = prcs,
            items = listOf(fg, rm1, rm2),
            storeTxns = emptyList(),
            outsourceChallans = emptyList(),
            processLogs = logs,
            salesDocs = emptyList(),
            configMasters = listOf(stageCfg),
            selectedFy = "26-27",
            scopeByFy = true
        )

        assertEquals(1, rows.size)
        assertEquals("PRC/26-27/001", rows[0].prcNo)
        assertEquals("BOM_ESTIMATE", rows[0].costBasis)
        assertEquals(6000.0, rows[0].rawMaterialCost, 0.01)
        assertEquals(900.0, rows[0].machiningLabourCost, 0.01)

        val rep = GvplReportEngine.buildPrcJobCostingReportResult(rows, "26-27", true, "")
        assertEquals(1, rep.rows.size)
        assertEquals("BOM_ESTIMATE", rep.rows[0].cells["costBasis"])
    }

    @Test
    fun inventoryMonitoringReportUsesBomDefinitionsInMrp() {
        val fg = ItemRecord(id = "fg-bom", itemType = "FINISH_GOODS", itemCode = "FG-40", itemName = "Gate Valve 40MM BOM", stockQty = 0.0)
        val rm = ItemRecord(id = "rm-bom", itemType = "RAW_MATERIAL", itemCode = "RM-40", itemName = "WCB Casting 40MM", stockQty = 5.0)
        val bom = com.example.data.BomDefinitionRecord(
            id = "bom-1",
            parentItemId = "fg-bom",
            parentItemName = "Gate Valve 40MM BOM",
            drawingNo = "DRG-40",
            bomLinesJson = """[{"partName":"WCB Casting 40MM","qtyPerValve":3,"uom":"NOS"}]""",
            workbenchJson = """{"bomMaterials":[{"componentName":"WCB Casting 40MM","requiredQty":3,"uom":"NOS"}]}""",
            status = "ACTIVE"
        )
        val so = SalesDocRecord(
            id = "so-bom",
            docType = "SALES_ORDER",
            docNo = "SO/26-27/88",
            docDate = "2026-06-01",
            status = "APPROVED",
            itemsJson = """[{"itemName":"Gate Valve 40MM BOM","qty":10}]"""
        )
        val ds = baseDataset(items = listOf(fg, rm), salesDocs = listOf(so)).copy(bomDefinitions = listOf(bom))
        val invRep = GvplReportEngine.generate("rpt:store:inventory_monitoring", ds, ReportFilterState())
        val rmRow = invRep.rows.firstOrNull { it.cells["itemName"] == "WCB Casting 40MM" }
        assertTrue(rmRow != null)
        assertEquals("30.00", rmRow!!.cells["demand"])
        assertEquals("25.00", rmRow.cells["netShortage"])
    }
}
