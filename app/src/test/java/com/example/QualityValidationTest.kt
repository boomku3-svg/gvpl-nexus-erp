package com.example

import com.example.data.CapaRecord
import com.example.data.GvplQualityCatalog
import com.example.data.GvplUserCatalog
import com.example.data.QaComplianceRecord
import com.example.data.QcRecord
import com.example.data.QualityDetails
import com.example.data.QualityValidation
import com.example.data.ValveSerialRecord
import com.example.data.toCreateMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QualityValidationTest {

    private fun makeQc(
        id: String = "qc_1",
        qcModule: String = "HYDRO_NDT",
        reportNo: String = "QC/26-27/001",
        subStatus: String = "COMPLETED",
        refDocNo: String = "",
        inspectedQty: Double = 10.0,
        details: QualityDetails = QualityDetails()
    ) = QcRecord(
        id = id,
        qcModule = qcModule,
        reportNo = reportNo,
        inspectionDate = "15-06-2026",
        productName = "15MM GATE VALVE A-105",
        subStatus = subStatus,
        refDocNo = refDocNo,
        inspectedQty = inspectedQty,
        acceptedQty = inspectedQty,
        rejectedQty = 0.0,
        detailsJson = GvplQualityCatalog.serializeDetails(details)
    )

    private fun makeCalCert(
        id: String = "qa_1",
        docNo: String = "CAL/26-27/001",
        dueDate: String = "2027-05-31",
        lastDate: String = "2026-06-01",
        status: String = "VALID"
    ) = QaComplianceRecord(
        id = id,
        recordType = "CALIBRATION",
        docNo = docNo,
        title = "Master Hydro Gauge 0-100 Bar",
        gaugeCode = "PG-01",
        nablCertNo = "NABL/2026/099",
        lastDate = lastDate,
        dueDate = dueDate,
        status = status
    )

    @Test
    fun validateExactQtyBreakdownEnforcesExactSumAndBlocksZeroOrNegative() {
        val ok = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Ok Qty" to 18.0, "Reject Qty" to 1.5, "Short Qty" to 0.5),
            expectedQty = 20.0,
            expectedLabel = "GRN Qty"
        )
        assertTrue(ok.valid)

        val mismatch = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Ok Qty" to 15.0, "Reject Qty" to 2.0, "Short Qty" to 0.0),
            expectedQty = 20.0,
            expectedLabel = "GRN Qty"
        )
        assertFalse(mismatch.valid)
        assertTrue(mismatch.errors.first().contains("Quantity mismatch", ignoreCase = true))

        val zeroTotal = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to 0.0, "Rejected Qty" to 0.0),
            expectedQty = 10.0,
            expectedLabel = "Challan Qty"
        )
        assertFalse(zeroTotal.valid)

        val negative = QualityValidation.validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to 12.0, "Rejected Qty" to -2.0),
            expectedQty = 10.0,
            expectedLabel = "Challan Qty"
        )
        assertFalse(negative.valid)
    }

    @Test
    fun evaluateFinalQcGaugeGateBlocksOverdueOrMissingAndAllowsValidGaugeOrNablCert() {
        val today = LocalDate.of(2026, 6, 15)
        val empty = QualityValidation.evaluateFinalQcGaugeGate(emptyList(), emptyList(), today)
        assertFalse(empty.allowed)
        assertTrue(empty.reason.orEmpty().contains("Final QC Blocked"))

        val overdueGauge = makeQc(
            id = "g1",
            qcModule = "GAUGE_STOCK",
            subStatus = "IN_STOCK",
            details = QualityDetails(gaugeCode = "PG-01", calDate = "2025-06-01", dueDate = "2026-06-01")
        )
        val overdueGate = QualityValidation.evaluateFinalQcGaugeGate(listOf(overdueGauge), emptyList(), today)
        assertFalse(overdueGate.allowed)
        assertEquals(1, overdueGate.overdueGaugeCount)

        val nonUseGauge = makeQc(
            id = "g2",
            qcModule = "GAUGE_STOCK",
            subStatus = "NON_USE",
            details = QualityDetails(gaugeCode = "PG-02", calDate = "2026-06-01", dueDate = "2027-06-01")
        )
        assertFalse(QualityValidation.evaluateFinalQcGaugeGate(listOf(nonUseGauge), emptyList(), today).allowed)

        val validGauge = makeQc(
            id = "g3",
            qcModule = "GAUGE_STOCK",
            subStatus = "ISSUED",
            details = QualityDetails(gaugeCode = "PG-03", calDate = "2026-06-01", dueDate = "2026-12-31")
        )
        val byStock = QualityValidation.evaluateFinalQcGaugeGate(listOf(overdueGauge, validGauge), emptyList(), today)
        assertTrue(byStock.allowed)
        assertEquals(1, byStock.validGaugeCount)
        assertEquals(1, byStock.overdueGaugeCount)

        val byCert = QualityValidation.evaluateFinalQcGaugeGate(
            emptyList(),
            listOf(makeCalCert(dueDate = "2026-08-01", status = "VALID")),
            today
        )
        assertTrue(byCert.allowed)
    }

    @Test
    fun validateGaugeStockAndCompleteQcChallanBlockOverdueAndDuplicateCodes() {
        val today = LocalDate.of(2026, 6, 15)
        val existing = makeQc(
            id = "g1",
            qcModule = "GAUGE_STOCK",
            refDocNo = "PG-01",
            details = QualityDetails(gaugeCode = "PG-01", dueDate = "2027-01-01")
        )

        val dup = QualityValidation.validateGaugeStockRecord(
            gaugeCode = "pg-01",
            productName = "Vernier",
            subStatus = "IN_STOCK",
            frequencyMonths = 12,
            calDate = "2026-06-01",
            dueDate = "2027-06-01",
            existingGauges = listOf(existing),
            today = today
        )
        assertFalse(dup.valid)

        val overdue = QualityValidation.validateGaugeStockRecord(
            gaugeCode = "PG-02",
            productName = "Pressure Gauge",
            subStatus = "IN_STOCK",
            frequencyMonths = 12,
            calDate = "2025-06-01",
            dueDate = "2026-05-01",
            existingGauges = listOf(existing),
            today = today
        )
        assertFalse(overdue.valid)
        assertTrue(overdue.errors.first().contains("Overdue Calibration Date blocked"))

        val challanNoCert = QualityValidation.validateCompleteQcChallan(
            challanType = "Calibration",
            certNo = "",
            calDate = "2026-06-15",
            dueDate = "2027-06-15",
            today = today
        )
        assertFalse(challanNoCert.valid)

        val challanOverdue = QualityValidation.validateCompleteQcChallan(
            challanType = "Calibration",
            certNo = "NABL-777",
            calDate = "2025-06-10",
            dueDate = "2026-06-10",
            today = today
        )
        assertFalse(challanOverdue.valid)

        val challanOk = QualityValidation.validateCompleteQcChallan(
            challanType = "Calibration",
            certNo = "NABL-777",
            calDate = "2026-06-15",
            dueDate = "2027-06-15",
            today = today
        )
        assertTrue(challanOk.valid)
    }

    @Test
    fun validateQaComplianceRecordEnforcesCalibrationTpiAndDocVaultRules() {
        val today = LocalDate.of(2026, 6, 15)
        val overdueCal = makeCalCert(dueDate = "2026-06-01", lastDate = "2025-06-01", status = "VALID")
        assertFalse(QualityValidation.validateQaComplianceRecord(overdueCal, emptyList(), today).valid)

        val tpiNoIrn = QaComplianceRecord(
            recordType = "TPI_INSPECTION",
            docNo = "TPI/26-27/001",
            title = "IBR Steam Valve Witness",
            agencyName = "TUV India",
            lastDate = "2026-06-15",
            releaseNoteNo = "",
            status = "RELEASED"
        )
        assertFalse(QualityValidation.validateQaComplianceRecord(tpiNoIrn, emptyList(), today).valid)

        val docNoRev = QaComplianceRecord(
            recordType = "DOC_VAULT",
            docNo = "DOC/26-27/001",
            title = "GA Drawing Gate Valve",
            drawingRev = "",
            effectiveDate = "2026-06-15",
            status = "ACTIVE"
        )
        assertFalse(QualityValidation.validateQaComplianceRecord(docNoRev, emptyList(), today).valid)
    }

    @Test
    fun rejectionReviewComputesReviewedTotalAndBlocksOverDisposition() {
        val r1 = makeQc(
            id = "rr_1",
            qcModule = "REJECTION_REVIEW",
            reportNo = "RR/26-27/001",
            refDocNo = "GRN/26-27/009",
            inspectedQty = 4.0,
            details = QualityDetails(sourceType = "GRN", sourceDocId = "grn_9")
        ).copy(testMethod = "GRN")
        val r2 = makeQc(
            id = "rr_2",
            qcModule = "REJECTION_REVIEW",
            reportNo = "RR/26-27/002",
            refDocNo = "GRN/26-27/009",
            inspectedQty = 2.0,
            details = QualityDetails(sourceType = "GRN")
        ).copy(testMethod = "GRN")

        val reviewed = QualityValidation.computeReviewedQtyForSource("grn_9", "GRN", "GRN/26-27/009", listOf(r1, r2))
        assertEquals(6.0, reviewed, 0.001)

        val over = QualityValidation.validateRejectionReview(
            reportNo = "RR/26-27/003",
            reviewDate = "15-06-2026",
            productName = "A105 Bonnet",
            decision = "SCRAP",
            reviewQty = 5.0,
            maxAvailableQty = 4.0,
            existingReviews = listOf(r1, r2)
        )
        assertFalse(over.valid)

        val valid = QualityValidation.validateRejectionReview(
            reportNo = "RR/26-27/003",
            reviewDate = "15-06-2026",
            productName = "A105 Bonnet",
            decision = "REWORK",
            reviewQty = 4.0,
            maxAvailableQty = 4.0,
            existingReviews = listOf(r1, r2)
        )
        assertTrue(valid.valid)
    }

    @Test
    fun tpQcSarVendorPdiHydroCapaAndSerialValidationsWorkEndToEnd() {
        assertTrue(
            QualityValidation.validateTpQcRecord(
                reportNo = "TP/01",
                inspectionDate = "15-06-2026",
                productName = "Body",
                agencyName = "SGS",
                challanNo = "CH-1",
                samplingQty = 5.0,
                acceptedQty = 4.0,
                rejectedQty = 1.0,
                existingQcRecords = emptyList()
            ).valid
        )
        assertFalse(
            QualityValidation.validateSarIprRecord(
                reportNo = "IPR/01",
                inspectionDate = "15-06-2026",
                productName = "Body",
                prcNo = "PRC/01",
                processName = "CNC Turning",
                samplingQty = 0.0,
                existingQcRecords = emptyList()
            ).valid
        )
        assertFalse(
            QualityValidation.validateVendorInspectionRecord(
                reportNo = "VQC/01",
                inspectionDate = "15-06-2026",
                challanQty = 20.0,
                samplingQty = 25.0,
                acceptedQty = 20.0,
                rejectedQty = 0.0,
                existingQcRecords = emptyList()
            ).valid
        )
        assertTrue(
            QualityValidation.validatePdiRecord(
                reportNo = "PDI/01",
                inspectionDate = "15-06-2026",
                lotNo = "LOT-1",
                inspectedQty = 15.0,
                acceptedQty = 15.0,
                rejectedQty = 0.0,
                existingQcRecords = emptyList()
            ).valid
        )
        assertFalse(
            QualityValidation.validateHydroNdtRecord(
                reportNo = "QC/01",
                inspectionDate = "15-06-2026",
                productName = "Gate Valve",
                testCategory = "HYDRO_PNEUMATIC",
                shellPressureBar = 38.0,
                seatPressureBar = 28.0,
                pneumaticPressureBar = 6.0,
                holdTimeSec = 0,
                inspectedQty = 10.0,
                acceptedQty = 10.0,
                rejectedQty = 0.0,
                existingQcRecords = emptyList()
            ).valid
        )

        val closeMissingD4 = CapaRecord(
            capaNo = "CAPA/26-27/002",
            customerName = "L&T",
            productName = "Ball Valve",
            complaintDate = "15-06-2026",
            status = "CLOSED",
            rootCause5Why = "",
            correctiveAction = "Retrain"
        )
        assertFalse(QualityValidation.validateCapaRecord(closeMissingD4, emptyList()).valid)

        val blockedSerial = ValveSerialRecord(
            serialNo = "GVPL/26-27/001-001",
            hydroResult = "PENDING",
            ndtStatus = "PASS",
            finalResult = "PASS"
        )
        assertFalse(QualityValidation.validateValveSerialRecord(blockedSerial).valid)
    }

    @Test
    fun rbacCapabilitiesAndCollectionMappingAreConsistent() {
        val op = QualityValidation.buildRbacCapabilities(
            isAdmin = false,
            canWrite = true,
            canModify = true,
            canDelete = false
        )
        assertTrue(op.canWriteQuality)
        assertTrue(op.canModifyQuality)
        assertFalse(op.canDeleteQuality)
        assertFalse(op.canOverrideCompletedQc)
        assertFalse(op.canLoadQualityDefaults)

        val admin = QualityValidation.buildRbacCapabilities(
            isAdmin = true,
            canWrite = false,
            canModify = false,
            canDelete = false
        )
        assertTrue(admin.canOverrideCompletedQc)
        assertTrue(admin.canLoadQualityDefaults)
        assertTrue(admin.canDeleteQuality)

        assertEquals("Quality & NDT", GvplUserCatalog.collectionToModuleKey("qa_compliance_records"))
        assertEquals("Quality & NDT", GvplUserCatalog.collectionToModuleKey("capa_records"))
        assertEquals("Quality & NDT", GvplUserCatalog.collectionToModuleKey("valve_serials"))
        assertEquals("Quality & NDT", GvplUserCatalog.collectionToModuleKey("qc_records"))
    }

    @Test
    fun rejectionReviewConsequenceFlagAndGaugeNextDueDateCalculation() {
        val defaultQc = QcRecord(reportNo = "RR/26-27/010", qcModule = "REJECTION_REVIEW")
        assertFalse(defaultQc.consequenceApplied)
        assertEquals(false, defaultQc.toCreateMap("u1", emptyList())["consequenceApplied"])

        val lockedQc = defaultQc.copy(consequenceApplied = true)
        assertTrue(lockedQc.consequenceApplied)
        assertEquals(true, lockedQc.toCreateMap("u1", emptyList())["consequenceApplied"])

        assertEquals("2027-06-15", GvplQualityCatalog.computeNextDueDate("2026-06-15", 12))
        assertEquals("2026-07-15", GvplQualityCatalog.computeNextDueDate("15-01-2026", 6))
        assertEquals("2027-02-28", GvplQualityCatalog.computeNextDueDate("2026-02-28", 12))
    }

    @Test
    fun rejectionReviewAdminOverrideExcludesSelfFromDuplicateAndQtyCaps() {
        val existing = QcRecord(
            id = "rr-1",
            reportNo = "RR/26-27/050",
            inspectionDate = "15-06-2026",
            productName = "WCB Body",
            testCategory = "REJECTION_REVIEW",
            testMethod = "MANUFACTURING",
            qcModule = "REJECTION_REVIEW",
            refDocNo = "PRC/26-27/010",
            inspectedQty = 5.0,
            decision = "SCRAP",
            consequenceApplied = true,
            detailsJson = GvplQualityCatalog.serializeDetails(QualityDetails(sourceType = "MANUFACTURING", sourceDocId = "pl-1"))
        )
        val other = existing.copy(id = "rr-2", reportNo = "RR/26-27/051", inspectedQty = 2.0)
        val all = listOf(existing, other)

        // Excluding rr-1 counts only rr-2 (2.0), leaving 6.0 - 2.0 = 4.0 qty when source had 6.0
        val alreadyOther = QualityValidation.computeReviewedQtyForSource(
            sourceDocId = "pl-1",
            sourceType = "MANUFACTURING",
            refDocNo = "PRC/26-27/010",
            reviewedRecords = all,
            excludeReviewId = existing.id
        )
        assertEquals(2.0, alreadyOther, 0.001)

        // Duplicate check blocks if editingId is blank, succeeds when editingId == existing.id
        val blocked = QualityValidation.validateRejectionReview(
            reportNo = existing.reportNo,
            reviewDate = existing.inspectionDate,
            productName = existing.productName,
            decision = "REWORK",
            reviewQty = 4.0,
            maxAvailableQty = 4.0,
            existingReviews = all,
            editingId = ""
        )
        assertFalse(blocked.valid)

        val allowedOverride = QualityValidation.validateRejectionReview(
            reportNo = existing.reportNo,
            reviewDate = existing.inspectionDate,
            productName = existing.productName,
            decision = "REWORK",
            reviewQty = 4.0,
            maxAvailableQty = 4.0,
            existingReviews = all,
            editingId = existing.id
        )
        assertTrue(allowedOverride.valid)
    }

    @Test
    fun qaComplianceRejectsOversizedPhotoProofWithoutTruncating() {
        val rec = QaComplianceRecord(
            docNo = "CAL/26-27/001",
            recordType = "CALIBRATION",
            title = "Pressure Gauge 0-100 Bar",
            gaugeCode = "PG-01",
            nablCertNo = "NABL-991",
            lastDate = "2026-06-01",
            dueDate = "2027-06-01",
            status = "VALID",
            photoProofDataUrl = "data:image/jpeg;base64," + "A".repeat(150000)
        )
        val res = QualityValidation.validateQaComplianceRecord(rec, emptyList(), LocalDate.of(2026, 6, 15))
        assertFalse(res.valid)
        assertTrue(res.errors.any { it.contains("too large", ignoreCase = true) })
    }
}
