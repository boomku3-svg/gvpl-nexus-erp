package com.example.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlin.math.abs
import kotlin.math.roundToLong

data class QualityRbacCapabilities(
    val isAdmin: Boolean,
    val canWriteQuality: Boolean,
    val canModifyQuality: Boolean,
    val canDeleteQuality: Boolean,
    val canOverrideCompletedQc: Boolean,
    val canLoadQualityDefaults: Boolean
)

data class QualityValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class CalibratedGaugeGateResult(
    val allowed: Boolean,
    val validGaugeCount: Int,
    val overdueGaugeCount: Int,
    val reason: String? = null
)

object QualityValidation {
    const val EPS = 0.001

    private val STRICT_DATE_FORMATS = listOf(
        DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
    )

    fun roundQty(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 1000.0).roundToLong() / 1000.0
    }

    fun normKey(value: String?): String = value.orEmpty().trim().lowercase()

    fun todayIsoLocal(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseStrictDate(raw: String?): LocalDate? {
        val clean = raw.orEmpty().trim()
        if (clean.isBlank()) return null
        for (fmt in STRICT_DATE_FORMATS) {
            val parsed = runCatching { LocalDate.parse(clean, fmt) }.getOrNull()
            if (parsed != null && parsed.year in 1970..2100) return parsed
        }
        return null
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canWrite: Boolean,
        canModify: Boolean,
        canDelete: Boolean
    ): QualityRbacCapabilities = QualityRbacCapabilities(
        isAdmin = isAdmin,
        canWriteQuality = isAdmin || canWrite,
        canModifyQuality = isAdmin || canModify,
        canDeleteQuality = isAdmin || canDelete,
        canOverrideCompletedQc = isAdmin,
        canLoadQualityDefaults = isAdmin
    )

    fun validateExactQtyBreakdown(
        parts: List<Pair<String, Double>>,
        expectedQty: Double,
        expectedLabel: String = "Expected Qty"
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        for ((label, value) in parts) {
            if (!value.isFinite() || value < 0.0) {
                errors += "$label cannot be negative."
            }
        }
        val cap = roundQty(expectedQty)
        if (!expectedQty.isFinite() || cap <= 0.0) {
            errors += "$expectedLabel must be greater than 0."
        }
        val sum = roundQty(parts.sumOf { if (it.second.isFinite()) it.second else 0.0 })
        if (sum <= 0.0) {
            errors += "Total quantity entered must be greater than 0."
        } else if (cap > 0.0 && abs(sum - cap) > EPS) {
            val formula = parts.joinToString(" + ") { "${it.first} (${roundQty(it.second)})" }
            errors += "Quantity mismatch: $formula = $sum, which must equal $expectedLabel ($cap)."
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun evaluateFinalQcGaugeGate(
        qcRecords: List<QcRecord>,
        qaComplianceRecords: List<QaComplianceRecord>,
        today: LocalDate = LocalDate.now()
    ): CalibratedGaugeGateResult {
        val activeStockGauges = qcRecords.filter { g ->
            if (GvplQualityCatalog.effectiveModule(g) != "GAUGE_STOCK") return@filter false
            val st = g.subStatus.ifBlank { "IN_STOCK" }.trim().uppercase()
            st == "IN_STOCK" || st == "ISSUED"
        }
        val calCerts = qaComplianceRecords.filter { it.recordType == "CALIBRATION" }

        var validCount = 0
        var overdueCount = 0

        for (g in activeStockGauges) {
            val det = GvplQualityCatalog.parseDetails(g.detailsJson)
            val due = parseStrictDate(det.dueDate)
            val cal = parseStrictDate(det.calDate)
            if (due == null || (cal != null && due.isBefore(cal)) || due.isBefore(today)) {
                overdueCount++
            } else {
                validCount++
            }
        }

        for (c in calCerts) {
            val st = c.status.ifBlank { "VALID" }.trim().uppercase()
            if (st == "REJECTED" || st == "OUT_FOR_CAL") continue
            val due = parseStrictDate(c.dueDate)
            val cal = parseStrictDate(c.lastDate)
            if (due == null || st == "OVERDUE" || due.isBefore(today) || (cal != null && due.isBefore(cal))) {
                overdueCount++
            } else {
                validCount++
            }
        }

        if (validCount == 0) {
            val reason = if (overdueCount > 0) {
                "Final QC Blocked: All $overdueCount active gauge(s)/calibration record(s) are overdue or missing a valid due date. Calibrate at least 1 gauge in Gauges Stock or NABL Calibration first."
            } else {
                "Final QC Blocked: No active calibrated gauge (In Stock / Issued or Valid NABL Calibration) with a non-overdue due date found. Add/calibrate a gauge first."
            }
            return CalibratedGaugeGateResult(
                allowed = false,
                validGaugeCount = 0,
                overdueGaugeCount = overdueCount,
                reason = reason
            )
        }
        return CalibratedGaugeGateResult(
            allowed = true,
            validGaugeCount = validCount,
            overdueGaugeCount = overdueCount
        )
    }

    fun validateGaugeStockRecord(
        gaugeCode: String,
        productName: String,
        subStatus: String,
        frequencyMonths: Int,
        calDate: String,
        dueDate: String,
        existingGauges: List<QcRecord>,
        editingId: String = "",
        today: LocalDate = LocalDate.now()
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val codeTrim = gaugeCode.trim()
        val nameTrim = productName.trim()
        val stUpper = subStatus.ifBlank { "IN_STOCK" }.trim().uppercase()

        if (codeTrim.isBlank()) errors += "Gauge Code is required."
        if (nameTrim.isBlank()) errors += "Gauge / Instrument Name is required."

        if (codeTrim.isNotBlank()) {
            val dup = existingGauges.firstOrNull { g ->
                g.id != editingId &&
                    GvplQualityCatalog.effectiveModule(g) == "GAUGE_STOCK" &&
                    normKey(GvplQualityCatalog.parseDetails(g.detailsJson).gaugeCode.ifBlank { g.refDocNo }) == normKey(codeTrim)
            }
            if (dup != null) errors += "Duplicate Gauge Code \"$codeTrim\" already exists."
        }

        if (frequencyMonths !in 1..120) {
            errors += "Calibration Frequency (Months) must be between 1 and 120."
        }

        val calClean = calDate.trim()
        val dueClean = dueDate.trim()
        val calParsed = if (calClean.isNotBlank()) parseStrictDate(calClean) else null
        val dueParsed = if (dueClean.isNotBlank()) parseStrictDate(dueClean) else null

        if (calClean.isNotBlank() && calParsed == null) {
            errors += "Calibration Date must be valid (YYYY-MM-DD or DD-MM-YYYY)."
        }
        if (dueClean.isNotBlank() && dueParsed == null) {
            errors += "Next Due Date must be valid (YYYY-MM-DD or DD-MM-YYYY)."
        }
        if (calParsed != null && dueParsed != null && dueParsed.isBefore(calParsed)) {
            errors += "Calibration Due Date ($dueParsed) cannot be earlier than Calibration Date ($calParsed)."
        }

        if (stUpper == "IN_STOCK" || stUpper == "ISSUED") {
            if (dueClean.isBlank()) {
                errors += "Next Calibration Due Date is required for $stUpper gauges."
            } else if (dueParsed != null && dueParsed.isBefore(today)) {
                errors += "Overdue Calibration Date blocked ($dueParsed < $today). Renew calibration or mark gauge IN_CALIBRATION / REJECTED / NON_USE."
            }
        } else if (dueParsed != null && dueParsed.isBefore(today)) {
            warnings += "Gauge due date ($dueParsed) is currently overdue."
        }

        return QualityValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateCompleteQcChallan(
        challanType: String,
        certNo: String,
        calDate: String,
        dueDate: String,
        today: LocalDate = LocalDate.now()
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        val calParsed = parseStrictDate(calDate)
        val dueParsed = parseStrictDate(dueDate)
        val isCal = challanType.contains("calibrat", ignoreCase = true)

        if (calDate.isBlank() || calParsed == null) {
            errors += "Calibration / Return Date must be a valid date."
        }
        if (dueDate.isBlank() || dueParsed == null) {
            errors += "Next Due Date must be a valid date."
        }
        if (isCal && certNo.isBlank()) {
            errors += "NABL Certificate Number is required to complete a Calibration QC Challan."
        }
        if (calParsed != null && dueParsed != null && dueParsed.isBefore(calParsed)) {
            errors += "Next Due Date ($dueParsed) cannot be before Calibration Date ($calParsed)."
        }
        if (dueParsed != null && dueParsed.isBefore(today)) {
            errors += "Overdue Next Due Date blocked ($dueParsed < $today). Enter a valid future due date."
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateQaComplianceRecord(
        rec: QaComplianceRecord,
        existingRecords: List<QaComplianceRecord>,
        today: LocalDate = LocalDate.now()
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (rec.docNo.isBlank()) errors += "Document / Certificate No. is required."
        if (rec.title.isBlank()) errors += "Title / Instrument / Subject is required."

        if (rec.docNo.isNotBlank()) {
            val dup = existingRecords.firstOrNull { r ->
                r.id != rec.id && r.recordType == rec.recordType && normKey(r.docNo) == normKey(rec.docNo)
            }
            if (dup != null) errors += "Duplicate Document No. \"${rec.docNo.trim()}\" already exists."
        }

        val st = rec.status.trim().uppercase()
        when (rec.recordType) {
            "CALIBRATION" -> {
                if (rec.gaugeCode.isBlank()) errors += "Gauge Code is required."
                if (rec.nablCertNo.isBlank()) errors += "NABL Certificate No. is required."
                val lastParsed = parseStrictDate(rec.lastDate)
                val dueParsed = parseStrictDate(rec.dueDate)
                if (rec.lastDate.isBlank() || lastParsed == null) {
                    errors += "Last Calibration Date must be a valid date."
                }
                if (rec.dueDate.isBlank() || dueParsed == null) {
                    errors += "Calibration Due Date must be a valid date."
                }
                if (lastParsed != null && dueParsed != null && dueParsed.isBefore(lastParsed)) {
                    errors += "Due Date ($dueParsed) cannot be earlier than Last Calibration Date ($lastParsed)."
                }
                if ((st == "VALID" || st == "DUE_SOON") && dueParsed != null && dueParsed.isBefore(today)) {
                    errors += "Overdue Calibration Due Date blocked ($dueParsed < $today). Set status to OVERDUE or OUT_FOR_CAL, or renew Due Date."
                }
            }
            "TPI_INSPECTION" -> {
                if (rec.agencyName.isBlank()) errors += "TPI Agency Name is required."
                if (rec.lastDate.isNotBlank() && parseStrictDate(rec.lastDate) == null) {
                    errors += "Inspection Date must be a valid date."
                }
                if (st == "RELEASED" && rec.releaseNoteNo.isBlank()) {
                    errors += "Release Note No. is required when marking TPI Witness as RELEASED."
                }
            }
            "DOC_VAULT" -> {
                if (rec.drawingRev.isBlank()) errors += "Revision No. is required for controlled documents."
                if (rec.effectiveDate.isNotBlank() && parseStrictDate(rec.effectiveDate) == null) {
                    errors += "Effective Date must be a valid date."
                }
            }
        }
        if (rec.photoProofDataUrl.length > 150000) {
            errors += "Attached photo/proof is too large (${rec.photoProofDataUrl.length} chars, max 150000). Compress or upload to Drive instead; record was not saved."
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateTpQcRecord(
        reportNo: String,
        inspectionDate: String,
        productName: String,
        agencyName: String,
        challanNo: String,
        samplingQty: Double,
        acceptedQty: Double? = null,
        rejectedQty: Double? = null,
        existingQcRecords: List<QcRecord>,
        editingId: String = ""
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "Report No. is required."
        if (productName.isBlank()) errors += "Product / Material Name is required."
        if (agencyName.isBlank()) errors += "Testing Agency / Lab Name is required."
        if (challanNo.isBlank()) errors += "Test Challan / Reference No. is required."
        if (inspectionDate.isBlank() || parseStrictDate(inspectionDate) == null) {
            errors += "Inspection Date must be a valid date."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingQcRecords.firstOrNull {
                it.id != editingId &&
                    GvplQualityCatalog.effectiveModule(it) == "TP_QC" &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate T.P. QC Report No. \"${reportNo.trim()}\" already exists."
        }
        if (!samplingQty.isFinite() || samplingQty <= 0.0) {
            errors += "Sample Qty must be greater than 0."
        }
        if (acceptedQty != null || rejectedQty != null) {
            val acc = acceptedQty ?: 0.0
            val rej = rejectedQty ?: 0.0
            if (acc > 0.0 || rej > 0.0) {
                val res = validateExactQtyBreakdown(
                    parts = listOf("Accepted Qty" to acc, "Rejected Qty" to rej),
                    expectedQty = samplingQty,
                    expectedLabel = "Sample Qty"
                )
                if (!res.valid) errors += res.errors
            }
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateSarIprRecord(
        reportNo: String,
        inspectionDate: String,
        productName: String,
        prcNo: String,
        processName: String,
        samplingQty: Double,
        acceptedQty: Double = 0.0,
        rejectedQty: Double = 0.0,
        existingQcRecords: List<QcRecord>,
        editingId: String = ""
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "Report No. is required."
        if (productName.isBlank()) errors += "Product Name is required."
        if (prcNo.isBlank()) errors += "PRC No. is required."
        if (processName.isBlank()) errors += "Process / Stage Name is required."
        if (inspectionDate.isBlank() || parseStrictDate(inspectionDate) == null) {
            errors += "Inspection Date must be a valid date."
        }
        if (!samplingQty.isFinite() || samplingQty <= 0.0) {
            errors += "Sampling Qty must be greater than 0."
        }
        if (acceptedQty < 0.0 || rejectedQty < 0.0) {
            errors += "Accepted and Rejected quantities cannot be negative."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingQcRecords.firstOrNull {
                it.id != editingId &&
                    (GvplQualityCatalog.effectiveModule(it) == "SAR" || GvplQualityCatalog.effectiveModule(it) == "IPR") &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate SAR/IPR Report No. \"${reportNo.trim()}\" already exists."
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateVendorInspectionRecord(
        reportNo: String,
        inspectionDate: String,
        challanQty: Double,
        samplingQty: Double,
        acceptedQty: Double,
        rejectedQty: Double,
        existingQcRecords: List<QcRecord>,
        editingId: String = ""
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "Report No. is required."
        if (inspectionDate.isBlank() || parseStrictDate(inspectionDate) == null) {
            errors += "Inspection Date must be a valid date."
        }
        if (!samplingQty.isFinite() || samplingQty <= 0.0) {
            errors += "Sampling Qty must be greater than 0."
        } else if (challanQty > 0.0 && samplingQty > challanQty + EPS) {
            errors += "Sampling Qty (${roundQty(samplingQty)}) cannot exceed Challan Qty (${roundQty(challanQty)})."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingQcRecords.firstOrNull {
                it.id != editingId &&
                    GvplQualityCatalog.effectiveModule(it) == "VENDOR_INSPECTION" &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate Vendor QC Report No. \"${reportNo.trim()}\" already exists."
        }
        val res = validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to acceptedQty, "Rejected Qty" to rejectedQty),
            expectedQty = challanQty,
            expectedLabel = "Challan Qty"
        )
        if (!res.valid) errors += res.errors
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validatePdiRecord(
        reportNo: String,
        inspectionDate: String,
        lotNo: String,
        inspectedQty: Double,
        acceptedQty: Double,
        rejectedQty: Double,
        existingQcRecords: List<QcRecord>,
        editingId: String = ""
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "PDI Report No. is required."
        if (lotNo.isBlank()) errors += "Lot No. is required."
        if (inspectionDate.isBlank() || parseStrictDate(inspectionDate) == null) {
            errors += "Inspection Date must be a valid date."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingQcRecords.firstOrNull {
                it.id != editingId &&
                    GvplQualityCatalog.effectiveModule(it) == "PDI" &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate PDI Report No. \"${reportNo.trim()}\" already exists."
        }
        val res = validateExactQtyBreakdown(
            parts = listOf("Cleared Qty" to acceptedQty, "Rejected Qty" to rejectedQty),
            expectedQty = inspectedQty,
            expectedLabel = "Inspected Qty"
        )
        if (!res.valid) errors += res.errors
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateHydroNdtRecord(
        reportNo: String,
        inspectionDate: String,
        productName: String,
        testCategory: String,
        shellPressureBar: Double,
        seatPressureBar: Double,
        pneumaticPressureBar: Double,
        holdTimeSec: Int,
        inspectedQty: Double,
        acceptedQty: Double,
        rejectedQty: Double,
        existingQcRecords: List<QcRecord>,
        editingId: String = "",
        prcQty: Double? = null,
        alreadyAcceptedQty: Double = 0.0
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "QC Report No. is required."
        if (productName.isBlank()) errors += "Product Name is required."
        if (inspectionDate.isBlank() || parseStrictDate(inspectionDate) == null) {
            errors += "Inspection Date must be a valid date."
        }
        if (shellPressureBar < 0.0 || seatPressureBar < 0.0 || pneumaticPressureBar < 0.0) {
            errors += "Test pressures cannot be negative."
        }
        if (holdTimeSec < 0) errors += "Hold time cannot be negative."
        if (testCategory == "HYDRO_PNEUMATIC" && holdTimeSec <= 0) {
            errors += "Hold Time (sec) must be greater than 0 for Hydrostatic / Pneumatic testing."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingQcRecords.firstOrNull {
                it.id != editingId &&
                    GvplQualityCatalog.effectiveModule(it) == "HYDRO_NDT" &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate QC Report No. \"${reportNo.trim()}\" already exists."
        }
        val res = validateExactQtyBreakdown(
            parts = listOf("Accepted Qty" to acceptedQty, "Rejected Qty" to rejectedQty),
            expectedQty = inspectedQty,
            expectedLabel = "Inspected Qty"
        )
        if (!res.valid) errors += res.errors
        if (prcQty != null && prcQty > 0.0) {
            val cleanPrcQty = roundQty(prcQty)
            if (inspectedQty > cleanPrcQty + EPS) {
                errors += "Inspected Qty (${roundQty(inspectedQty)}) cannot exceed selected PRC Qty ($cleanPrcQty)."
            }
            if (acceptedQty > cleanPrcQty + EPS) {
                errors += "Accepted Qty (${roundQty(acceptedQty)}) cannot exceed selected PRC Qty ($cleanPrcQty)."
            }
            if (rejectedQty > cleanPrcQty + EPS) {
                errors += "Rejected Qty (${roundQty(rejectedQty)}) cannot exceed selected PRC Qty ($cleanPrcQty)."
            }
            val prevAccepted = roundQty(alreadyAcceptedQty.coerceAtLeast(0.0))
            if (acceptedQty > 0.0 && prevAccepted + acceptedQty > cleanPrcQty + EPS) {
                val remaining = roundQty((cleanPrcQty - prevAccepted).coerceAtLeast(0.0))
                errors += "Cumulative Accepted Qty (${roundQty(prevAccepted + acceptedQty)}) exceeds PRC Qty ($cleanPrcQty) for ${testCategory.replace('_', ' ')}. Already passed: $prevAccepted, remaining: $remaining."
            }
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun computeReviewedQtyForSource(
        sourceDocId: String,
        sourceType: String,
        refDocNo: String,
        reviewedRecords: List<QcRecord>,
        excludeReviewId: String = ""
    ): Double {
        var total = 0.0
        for (r in reviewedRecords) {
            if (excludeReviewId.isNotBlank() && r.id == excludeReviewId) continue
            if (GvplQualityCatalog.effectiveModule(r) != "REJECTION_REVIEW") continue
            val det = GvplQualityCatalog.parseDetails(r.detailsJson)
            val sameDocId = sourceDocId.isNotBlank() && det.sourceDocId.isNotBlank() && det.sourceDocId == sourceDocId
            val sameFallback = det.sourceDocId.isBlank() &&
                normKey(det.sourceType.ifBlank { r.testMethod }) == normKey(sourceType) &&
                normKey(r.refDocNo) == normKey(refDocNo)
            if (sameDocId || sameFallback) {
                total = roundQty(total + r.inspectedQty.coerceAtLeast(0.0))
            }
        }
        return total
    }

    fun validateRejectionReview(
        reportNo: String,
        reviewDate: String,
        productName: String,
        decision: String,
        reviewQty: Double,
        maxAvailableQty: Double,
        existingReviews: List<QcRecord>,
        editingId: String = ""
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (reportNo.isBlank()) errors += "Review Report No. is required."
        if (productName.isBlank()) errors += "Product / Item Name is required."
        if (decision.isBlank()) errors += "Disposition Decision is required."
        if (reviewDate.isBlank() || parseStrictDate(reviewDate) == null) {
            errors += "Review Date must be a valid date."
        }
        if (!reviewQty.isFinite() || reviewQty <= 0.0) {
            errors += "Review Quantity must be greater than 0."
        } else if (maxAvailableQty > 0.0 && reviewQty > maxAvailableQty + EPS) {
            errors += "Review Quantity (${roundQty(reviewQty)}) exceeds remaining pending rejection qty (${roundQty(maxAvailableQty)})."
        }
        if (reportNo.isNotBlank()) {
            val dup = existingReviews.firstOrNull {
                it.id != editingId &&
                    GvplQualityCatalog.effectiveModule(it) == "REJECTION_REVIEW" &&
                    normKey(it.reportNo) == normKey(reportNo)
            }
            if (dup != null) errors += "Duplicate Rejection Review No. \"${reportNo.trim()}\" already exists."
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateCapaRecord(
        capa: CapaRecord,
        existingCapas: List<CapaRecord>
    ): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (capa.customerName.isBlank()) errors += "Customer Name is required."
        if (capa.productName.isBlank()) errors += "Valve / Product Name is required."
        if (capa.complaintDate.isNotBlank() && parseStrictDate(capa.complaintDate) == null) {
            errors += "Complaint Date must be a valid date."
        }
        if (!capa.returnQty.isFinite() || capa.returnQty < 0.0) {
            errors += "Affected / Return Qty cannot be negative."
        }
        if (capa.capaNo.isNotBlank()) {
            val dup = existingCapas.firstOrNull { c ->
                c.id != capa.id && normKey(c.capaNo) == normKey(capa.capaNo)
            }
            if (dup != null) errors += "Duplicate CAPA No. \"${capa.capaNo.trim()}\" already exists."
        }
        if (capa.status.equals("CLOSED", ignoreCase = true)) {
            if (capa.rootCause5Why.isBlank()) {
                errors += "D4 Root Cause (5-Why) is required before closing CAPA 8D."
            }
            if (capa.correctiveAction.isBlank()) {
                errors += "D5 Corrective Action is required before closing CAPA 8D."
            }
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateValveSerialRecord(serial: ValveSerialRecord): QualityValidationResult {
        val errors = mutableListOf<String>()
        if (serial.serialNo.isBlank()) errors += "Valve Serial Number is required."
        if (serial.shellTestBar < 0.0 || serial.seatTestBar < 0.0 || serial.airTestBar < 0.0 || serial.holdTimeSec < 0) {
            errors += "API 598 test pressures and hold time cannot be negative."
        }
        if (serial.finalResult.equals("PASS", ignoreCase = true)) {
            if (!serial.hydroResult.equals("PASS", ignoreCase = true)) {
                errors += "Final Certified Result cannot be PASS until Hydro Result is PASS."
            }
            if (!serial.ndtStatus.equals("PASS", ignoreCase = true) && !serial.ndtStatus.equals("N/A", ignoreCase = true)) {
                errors += "Final Certified Result cannot be PASS when NDT Status is PENDING or FAIL."
            }
        }
        return QualityValidationResult(valid = errors.isEmpty(), errors = errors)
    }
}
