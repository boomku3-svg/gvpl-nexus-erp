package com.example

import com.example.data.ConflictDiffEngine
import com.example.data.FieldDiffKind
import com.example.data.FieldResolutionChoice
import com.example.data.LocaleAndStepHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3UiUxTest {

    @Test
    fun conflictDiffDetectsSimultaneousEditsAndMergesFieldByField() {
        val base = ConflictDiffEngine.createBaseline(
            entityType = "SALES_ORDER",
            entityId = "so_1",
            label = "SO/26-27/001",
            recordFields = mapOf(
                "customerName" to "Apex Energy",
                "dueDate" to "2026-12-30",
                "status" to "PENDING",
                "remark" to "Initial"
            )
        )
        val mine = base.baseFields + mapOf(
            "status" to "APPROVED",
            "remark" to "QC hydro passed"
        )
        val server = base.baseFields + mapOf(
            "dueDate" to "2027-01-05",
            "remark" to "Store pending heat 409"
        )

        val analysis = ConflictDiffEngine.analyze(
            baseline = base,
            localFields = mine,
            serverFields = server,
            specs = ConflictDiffEngine.SALES_ORDER_FIELDS
        )

        assertTrue(analysis.hasConflict)
        assertEquals(1, analysis.conflictCount)
        assertEquals(1, analysis.localOnlyCount)
        assertEquals(1, analysis.serverOnlyCount)
        assertEquals(FieldDiffKind.CONFLICT, analysis.items.first { it.key == "remark" }.kind)

        val resolved = ConflictDiffEngine.setFieldResolution(
            analysis.items,
            "remark",
            FieldResolutionChoice.SERVER
        )
        val merged = ConflictDiffEngine.applyResolutions(server, resolved)
        assertEquals("APPROVED", merged["status"])
        assertEquals("2027-01-05", merged["dueDate"])
        assertEquals("Store pending heat 409", merged["remark"])
    }

    @Test
    fun conflictDiffNonOverlappingChangesDoNotRaiseConflict() {
        val base = ConflictDiffEngine.createBaseline(
            entityType = "QC",
            entityId = "qc_1",
            label = "QC-001",
            recordFields = mapOf(
                "heatNo" to "HT-1",
                "shellPressureBar" to "30",
                "result" to "PENDING"
            )
        )
        val analysis = ConflictDiffEngine.analyze(
            baseline = base,
            localFields = base.baseFields + mapOf("result" to "PASS"),
            serverFields = base.baseFields + mapOf("shellPressureBar" to "32"),
            specs = ConflictDiffEngine.QC_RECORD_FIELDS
        )
        assertFalse(analysis.hasConflict)
        val merged = ConflictDiffEngine.applyResolutions(
            base.baseFields + mapOf("shellPressureBar" to "32"),
            analysis.items
        )
        assertEquals("PASS", merged["result"])
        assertEquals("32", merged["shellPressureBar"])
    }

    @Test
    fun indianLocaleHelpersFormatCurrencyDatesStepsAndTraceScores() {
        assertEquals("INR 1.43 Cr", LocaleAndStepHelpers.formatInrCompact(14_250_000.0))
        assertEquals("INR 8.50 L", LocaleAndStepHelpers.formatInrCompact(850_000.0))
        assertEquals("INR 12,45,000", LocaleAndStepHelpers.formatInrGrouped(1_245_000.0, showDecimals = false))
        assertEquals("28-12-2026", LocaleAndStepHelpers.formatDateDdMmYyyy("2026-12-28"))
        assertEquals("28-12-2026", LocaleAndStepHelpers.formatDateDdMmYyyy("28-12-2026"))
        assertEquals("-", LocaleAndStepHelpers.formatDateDdMmYyyy(""))

        assertEquals(2, LocaleAndStepHelpers.findFirstInvalidStep(listOf(0, 0, 3, 0)))
        assertEquals(-1, LocaleAndStepHelpers.findFirstInvalidStep(listOf(0, 0, 0)))

        assertEquals(100, LocaleAndStepHelpers.scoreTraceabilityMatch("vlv-01", listOf("VLV-01", "SO-1")))
        assertTrue(
            LocaleAndStepHelpers.scoreTraceabilityMatch("vlv", listOf("VLV-01")) >
                LocaleAndStepHelpers.scoreTraceabilityMatch("ht-9", listOf("VLV-01", "HT-99"))
        )
        assertEquals(0, LocaleAndStepHelpers.scoreTraceabilityMatch("zzz", listOf("VLV-01")))
    }

    @Test
    fun conflictDiffEngineSupportsPrcOutsourceChallanAndSalesDocTypedMerges() {
        val baseChallan = com.example.data.OutsourceChallanRecord(
            id = "oc1",
            challanNo = "JW/26-27/001",
            vendorName = "Precision Machining",
            processName = "CNC Turning",
            challanQty = 10.0,
            okQty = 0.0,
            rejQty = 0.0,
            pendingQty = 10.0,
            status = "SENT",
            remark = "Batch 1"
        )
        val localChallan = baseChallan.copy(okQty = 6.0, pendingQty = 4.0, remark = "Local QC note")
        val serverChallan = baseChallan.copy(vehicleNo = "GJ-01-AB-1234", remark = "Server transport note")

        val baseSnap = ConflictDiffEngine.createBaseline(
            entityType = "OUTSOURCE_CHALLAN",
            entityId = "oc1",
            label = "JW/26-27/001",
            recordFields = ConflictDiffEngine.challanToConflictFields(baseChallan)
        )
        val analysis = ConflictDiffEngine.analyze(
            baseline = baseSnap,
            localFields = ConflictDiffEngine.challanToConflictFields(localChallan),
            serverFields = ConflictDiffEngine.challanToConflictFields(serverChallan),
            specs = ConflictDiffEngine.OUTSOURCE_CHALLAN_FIELDS
        )
        assertTrue(analysis.hasConflict)
        assertEquals(1, analysis.conflictCount)
        assertEquals(FieldDiffKind.CONFLICT, analysis.items.first { it.key == "remark" }.kind)

        val resolved = ConflictDiffEngine.setFieldResolution(analysis.items, "remark", FieldResolutionChoice.SERVER)
        val mergedChallan = ConflictDiffEngine.applyChallanResolutions(serverChallan, localChallan, resolved)
        assertEquals(6.0, mergedChallan.okQty, 0.001)
        assertEquals("GJ-01-AB-1234", mergedChallan.vehicleNo)
        assertEquals(
            "Server transport note",
            com.example.data.EnterpriseUpgradeEngine.stripOutsourceScoMeta(mergedChallan.remark)
        )
        assertEquals(6.0, com.example.data.EnterpriseUpgradeEngine.parseOutsourceScoMeta(mergedChallan).processedQty, 0.001)

        val baseSo = com.example.data.SalesDocRecord(
            id = "so1", docType = "SALES_ORDER", docNo = "SO/1",
            customerName = "Apex", status = "PENDING",
            termsAndConditions = "[GVPL_SO_GOV]{\"paymentTerms\":\"30 Days\"}[/GVPL_SO_GOV]"
        )
        val localSo = baseSo.copy(termsAndConditions = "[GVPL_SO_GOV]{\"paymentTerms\":\"45 Days\"}[/GVPL_SO_GOV]")
        val serverSo = baseSo.copy(status = "APPROVED")
        val soAnalysis = ConflictDiffEngine.analyze(
            baseline = ConflictDiffEngine.createBaseline("SALES_ORDER", "so1", "SO/1", ConflictDiffEngine.salesDocToConflictFields(baseSo)),
            localFields = ConflictDiffEngine.salesDocToConflictFields(localSo),
            serverFields = ConflictDiffEngine.salesDocToConflictFields(serverSo),
            specs = ConflictDiffEngine.SALES_ORDER_FIELDS
        )
        assertFalse(soAnalysis.hasConflict)
        val mergedSo = ConflictDiffEngine.applySalesDocResolutions(serverSo, localSo, soAnalysis.items)
        assertEquals("APPROVED", mergedSo.status)
        assertTrue(mergedSo.termsAndConditions.contains("45 Days"))
    }
}
