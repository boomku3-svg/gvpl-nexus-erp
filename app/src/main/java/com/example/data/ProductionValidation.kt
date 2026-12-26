package com.example.data

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class ProductionRbacCapabilities(
    val isAdmin: Boolean,
    val canWriteProduction: Boolean,
    val canModifyProduction: Boolean,
    val canDeleteProduction: Boolean,
    val canLoadProductionDefaults: Boolean
)

data class ProductionValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class BomShortageLine(
    val itemName: String,
    val required: Double,
    val issued: Double,
    val storeStock: Double,
    val shortfall: Double,
    val uom: String
)

data class BomStartGateSummary(
    val totalLines: Int,
    val shortageLines: List<BomShortageLine>,
    val unissuedCount: Int,
    val warnings: List<String>
)

data class PrcStartGateEvaluation(
    val hasSavedRoute: Boolean,
    val hasIssuedMaterial: Boolean,
    val requiresOverride: Boolean,
    val canStart: Boolean,
    val missingReasons: List<String>
)

data class QrStageLogCheck(
    val valid: Boolean,
    val error: String? = null,
    val warning: String? = null,
    val maxAllowed: Double = 0.0
)

data class PrcCountersUpdate(
    val currentStage: String,
    val completedQty: Double,
    val rejectedQty: Double,
    val pendingQcQty: Double,
    val stageStockQty: Double,
    val pendingAfter: Double
)

data class OutsourceChallanLineInput(
    val prcNo: String,
    val processName: String,
    val challanQty: Double,
    val rate: Double = 0.0,
    val materialWeight: Double = 0.0,
    val materialPrice: Double = 0.0,
    val preProcessCost: Double = 0.0
)

data class JobWorkBillEligibility(
    val valid: Boolean,
    val error: String? = null,
    val billQty: Double = 0.0,
    val unitRate: Double = 0.0,
    val matchedRate: VendorRateRecord? = null
)

object ProductionValidation {
    const val EPS = 0.001

    fun roundQty(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 1000.0).roundToLong() / 1000.0
    }

    fun norm(value: String?): String = value.orEmpty().trim().lowercase()

    fun parseStrictDateMillis(raw: String?): Long? {
        val clean = raw.orEmpty().trim()
        if (clean.isBlank()) return null
        val dmy = Regex("^(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4})$").find(clean)
        val iso = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})$").find(clean)
        val y: Int
        val m: Int
        val d: Int
        when {
            dmy != null -> {
                d = dmy.groupValues[1].toIntOrNull() ?: return null
                m = dmy.groupValues[2].toIntOrNull() ?: return null
                y = dmy.groupValues[3].toIntOrNull() ?: return null
            }
            iso != null -> {
                y = iso.groupValues[1].toIntOrNull() ?: return null
                m = iso.groupValues[2].toIntOrNull() ?: return null
                d = iso.groupValues[3].toIntOrNull() ?: return null
            }
            else -> return null
        }
        if (y !in 1970..2100 || m !in 1..12 || d !in 1..31) return null
        return runCatching {
            Calendar.getInstance().apply {
                isLenient = false
                clear()
                set(y, m - 1, d, 0, 0, 0)
            }.timeInMillis
        }.getOrNull()
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canWrite: Boolean,
        canModify: Boolean,
        canDelete: Boolean
    ): ProductionRbacCapabilities = ProductionRbacCapabilities(
        isAdmin = isAdmin,
        canWriteProduction = isAdmin || canWrite,
        canModifyProduction = isAdmin || canModify,
        canDeleteProduction = isAdmin || canDelete,
        canLoadProductionDefaults = isAdmin
    )

    fun computeOpenPrcRemaining(prc: PrcRecord): Double =
        max(0.0, roundQty(prc.qty - prc.completedQty - prc.rejectedQty))

    fun validatePrcRecord(
        prcNo: String,
        prcDate: String,
        targetDate: String,
        soDate: String = "",
        productName: String,
        qty: Double,
        completedQty: Double,
        orderValue: Double = 0.0,
        status: String,
        existingPrcs: List<PrcRecord>,
        editingId: String = "",
        qcRecords: List<QcRecord> = emptyList(),
        outsourceChallans: List<OutsourceChallanRecord> = emptyList()
    ): ProductionValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val prcNoTrim = prcNo.trim()
        val prodTrim = productName.trim()

        if (prcNoTrim.isBlank()) errors += "PRC Number is required."
        if (prodTrim.isBlank()) errors += "Product / Valve Item is required."

        if (prcNoTrim.isNotBlank()) {
            val dup = existingPrcs.firstOrNull {
                it.id != editingId && norm(it.prcNo) == norm(prcNoTrim)
            }
            if (dup != null) errors += "Duplicate PRC Number \"$prcNoTrim\" already exists."
        }

        val prcDateMs = parseStrictDateMillis(prcDate)
        if (prcDate.isBlank() || prcDateMs == null) {
            errors += "PRC Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
        }
        val targetClean = targetDate.trim()
        if (targetClean.isNotBlank()) {
            val targetMs = parseStrictDateMillis(targetClean)
            if (targetMs == null) {
                errors += "Target Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
            } else if (prcDateMs != null && targetMs < prcDateMs) {
                errors += "Target Date ($targetClean) cannot be earlier than PRC Date ($prcDate)."
            }
        }
        if (soDate.isNotBlank() && parseStrictDateMillis(soDate) == null) {
            errors += "SO Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
        }

        if (!qty.isFinite() || qty <= 0.0) {
            errors += "Order Qty must be greater than 0."
        }
        if (!completedQty.isFinite() || completedQty < 0.0) {
            errors += "Completed Qty cannot be negative."
        } else if (qty.isFinite() && qty > 0.0 && completedQty > qty + EPS) {
            errors += "Completed Qty (${roundQty(completedQty)}) cannot exceed Order Qty (${roundQty(qty)})."
        }
        if (!orderValue.isFinite() || orderValue < 0.0) {
            errors += "Order Value cannot be negative."
        }

        if (status.equals("COMPLETED", true) && prcNoTrim.isNotBlank()) {
            val openChallans = outsourceChallans.count {
                norm(it.prcNo) == norm(prcNoTrim) && !it.status.equals("COMPLETED", true)
            }
            if (openChallans > 0) {
                warnings += "$openChallans Outsource Challan(s) for $prcNoTrim are still PENDING inward."
            }
            val openFinalQc = qcRecords.count {
                norm(it.prcNo) == norm(prcNoTrim) &&
                    (it.testCategory == "FINAL_INSPECTION" || it.qcModule == "FINAL_INSPECTION") &&
                    it.result.equals("PENDING", true)
            }
            if (openFinalQc > 0) {
                warnings += "$openFinalQc Final Inspection QC ticket(s) for $prcNoTrim are still PENDING."
            }
        }

        return ProductionValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun evaluatePrcStartGateBom(
        materials: List<ProductionCatalog.PrcRequiredMaterialLine>,
        items: List<ItemRecord>
    ): BomStartGateSummary {
        val shortageLines = mutableListOf<BomShortageLine>()
        var unissuedCount = 0
        for (m in materials) {
            val matched = items.firstOrNull { norm(it.itemName) == norm(m.itemName) }
            val stock = max(0.0, matched?.stockQty ?: 0.0)
            val req = max(0.0, m.requiredQty)
            val issued = max(0.0, m.issuedQty)
            val pendingNeed = max(0.0, req - issued)
            if (pendingNeed > EPS) unissuedCount++
            if (pendingNeed > stock + EPS) {
                shortageLines += BomShortageLine(
                    itemName = m.itemName,
                    required = roundQty(req),
                    issued = roundQty(issued),
                    storeStock = roundQty(stock),
                    shortfall = roundQty(pendingNeed - stock),
                    uom = m.uom.ifBlank { "NOS" }
                )
            }
        }
        val warnings = mutableListOf<String>()
        if (materials.isEmpty()) {
            warnings += "No BOM components linked yet — verify Store raw material issue manually."
        } else {
            if (shortageLines.isNotEmpty()) {
                val preview = shortageLines.take(2).joinToString(", ") { "${it.itemName}: short ${it.shortfall} ${it.uom}" }
                warnings += "Low Store RM stock for ${shortageLines.size} BOM item(s) ($preview)."
            }
            if (unissuedCount > 0) {
                warnings += "$unissuedCount BOM component(s) have pending Store RM issue against this PRC."
            }
        }
        return BomStartGateSummary(
            totalLines = materials.size,
            shortageLines = shortageLines,
            unissuedCount = unissuedCount,
            warnings = warnings
        )
    }

    fun evaluatePrcStartGateRequirements(
        prc: PrcRecord,
        materials: List<ProductionCatalog.PrcRequiredMaterialLine>,
        isAdmin: Boolean,
        adminOverride: Boolean,
        overrideReason: String
    ): PrcStartGateEvaluation {
        val savedRoute = ProductionCatalog.parsePrcProcessRoute(prc.processRouteJson)
        val hasSavedRoute = savedRoute.isNotEmpty()
        val hasIssuedMaterial = prc.issuedQty > EPS || materials.any { it.issuedQty > EPS }
        val missingReasons = mutableListOf<String>()
        if (!hasSavedRoute) {
            missingReasons += "Save a Process Route on this PRC first (Set Processes)."
        }
        if (!hasIssuedMaterial) {
            missingReasons += "Issue at least one Required Material from Store (RM_ISSUE) first."
        }
        val requiresOverride = missingReasons.isNotEmpty()
        val overrideValid = isAdmin && adminOverride && overrideReason.trim().length >= 5
        return PrcStartGateEvaluation(
            hasSavedRoute = hasSavedRoute,
            hasIssuedMaterial = hasIssuedMaterial,
            requiresOverride = requiresOverride,
            canStart = !requiresOverride || overrideValid,
            missingReasons = missingReasons
        )
    }

    fun validateQrStageLog(
        prc: PrcRecord,
        actionType: String,
        stageName: String,
        nextStage: String = "",
        acceptedQty: Double,
        rejectedQty: Double,
        logDate: String = ""
    ): QrStageLogCheck {
        val st = prc.status.trim().uppercase()
        val openRem = computeOpenPrcRemaining(prc)
        if (st == "COMPLETED" || st == "SHORT_CLOSED") {
            return QrStageLogCheck(
                valid = false,
                error = "PRC ${prc.prcNo} is ${st.replace('_', ' ')} and cannot accept new shop-floor logs.",
                maxAllowed = 0.0
            )
        }
        if (st == "PLANNING") {
            return QrStageLogCheck(
                valid = false,
                error = "PRC ${prc.prcNo} is still in PLANNING. Confirm the Start Gate in SOP Desk before logging production.",
                maxAllowed = 0.0
            )
        }
        if (stageName.isBlank()) {
            return QrStageLogCheck(valid = false, error = "Process Stage is required.", maxAllowed = openRem)
        }
        if (actionType == "MOVEMENT" && nextStage.isBlank()) {
            return QrStageLogCheck(valid = false, error = "Next Stage is required for Stage Movement.", maxAllowed = openRem)
        }
        if (logDate.isNotBlank() && parseStrictDateMillis(logDate) == null) {
            return QrStageLogCheck(valid = false, error = "Log Date must be a valid date.", maxAllowed = openRem)
        }
        if (!acceptedQty.isFinite() || acceptedQty < 0.0) {
            return QrStageLogCheck(valid = false, error = "OK / Accepted Qty cannot be negative.", maxAllowed = openRem)
        }
        if (!rejectedQty.isFinite() || rejectedQty < 0.0) {
            return QrStageLogCheck(valid = false, error = "Rejected Qty cannot be negative.", maxAllowed = openRem)
        }
        if (actionType == "CHALLAN_REQUEST") {
            if (rejectedQty > EPS) {
                return QrStageLogCheck(valid = false, error = "Challan Request cannot include Rejected Qty.", maxAllowed = openRem)
            }
            if (acceptedQty <= EPS) {
                return QrStageLogCheck(valid = false, error = "Challan Qty must be greater than 0.", maxAllowed = openRem)
            }
        } else if (acceptedQty + rejectedQty <= EPS) {
            return QrStageLogCheck(valid = false, error = "Enter OK or Rejected quantity greater than 0.", maxAllowed = openRem)
        }
        if (openRem <= EPS) {
            return QrStageLogCheck(
                valid = false,
                error = "Remaining open quantity on ${prc.prcNo} is 0 (Done: ${prc.completedQty}, Rej: ${prc.rejectedQty} of ${prc.qty}).",
                maxAllowed = 0.0
            )
        }
        if (acceptedQty + rejectedQty > openRem + EPS) {
            return QrStageLogCheck(
                valid = false,
                error = "Logged qty (${roundQty(acceptedQty + rejectedQty)}) exceeds open PRC capacity ($openRem remaining of ${prc.qty}).",
                maxAllowed = openRem
            )
        }

        var warning: String? = null
        val routeSteps = ProductionCatalog.parsePrcProcessRoute(prc.processRouteJson)
        if (routeSteps.isNotEmpty() && actionType == "MOVEMENT" && nextStage.isNotBlank()) {
            val curIdx = routeSteps.indexOfFirst { norm(it.processName) == norm(stageName) }
            val nxtIdx = routeSteps.indexOfFirst { norm(it.processName) == norm(nextStage) }
            if (nxtIdx < 0) {
                warning = "Stage \"${nextStage.trim()}\" is not in ${prc.prcNo}'s configured Process Route."
            } else if (curIdx >= 0 && nxtIdx > curIdx + 1) {
                warning = "Skipping route step(s): jumping from \"$stageName\" directly to \"${nextStage.trim()}\"."
            }
        }
        return QrStageLogCheck(valid = true, warning = warning, maxAllowed = openRem)
    }

    fun computeNextPrcCountersAfterStageLog(
        prc: PrcRecord,
        actionType: String,
        acceptedQty: Double,
        rejectedQty: Double,
        nextStage: String
    ): PrcCountersUpdate {
        val isMovement = actionType == "MOVEMENT" && nextStage.isNotBlank()
        val stageChanged = isMovement && norm(nextStage) != norm(prc.currentStage)
        val newCompleted = max(0.0, roundQty(prc.completedQty))
        val openBefore = max(0.0, roundQty(prc.qty - newCompleted - prc.rejectedQty))
        val baseStageQty = if (prc.stageStockQty > EPS) prc.stageStockQty else openBefore
        val remainingAtSource = max(0.0, roundQty(baseStageQty - acceptedQty - rejectedQty))
        val fullMove = stageChanged && remainingAtSource <= EPS
        val effectiveNext = if (fullMove) nextStage.trim() else prc.currentStage
        val movedToFir = isMovement && norm(nextStage) == "final inspection"
        val newRejected = min(max(0.0, prc.qty - newCompleted), roundQty(prc.rejectedQty + rejectedQty))
        val openAfter = max(0.0, roundQty(prc.qty - newCompleted - newRejected))
        val nextPendingQc = if (movedToFir) {
            min(openAfter, roundQty(prc.pendingQcQty + acceptedQty))
        } else {
            min(openAfter, max(0.0, roundQty(prc.pendingQcQty)))
        }
        val nextStageStock = when {
            fullMove -> min(openAfter, max(0.0, roundQty(acceptedQty)))
            stageChanged -> min(openAfter, remainingAtSource)
            actionType == "ACCEPT" || isMovement -> min(
                openAfter,
                roundQty(max(0.0, prc.stageStockQty) + max(0.0, acceptedQty))
            )
            else -> min(openAfter, max(0.0, roundQty(prc.stageStockQty)))
        }
        return PrcCountersUpdate(
            currentStage = effectiveNext,
            completedQty = newCompleted,
            rejectedQty = newRejected,
            pendingQcQty = nextPendingQc,
            stageStockQty = nextStageStock,
            pendingAfter = openAfter
        )
    }

    fun computeQrLogDeletionReversal(prc: PrcRecord, deletedLog: ProcessLogRecord): PrcRecord {
        val acc = max(0.0, deletedLog.acceptedQty)
        val rej = max(0.0, deletedLog.rejectedQty)
        val nextRej = max(0.0, roundQty(prc.rejectedQty - rej))
        val wasMoveToFir = deletedLog.actionType == "MOVEMENT" && norm(deletedLog.nextStage) == "final inspection"
        val nextPendingQc = if (wasMoveToFir) {
            max(0.0, roundQty(prc.pendingQcQty - acc))
        } else {
            prc.pendingQcQty
        }
        val openCap = max(0.0, roundQty(prc.qty - prc.completedQty - nextRej))
        var nextCurrentStage = prc.currentStage
        var nextStageStock = max(0.0, prc.stageStockQty)
        val stageDiff = deletedLog.nextStage.isNotBlank() && norm(deletedLog.stageName) != norm(deletedLog.nextStage)

        if (deletedLog.actionType == "ACCEPT") {
            nextStageStock = max(0.0, roundQty(nextStageStock - acc))
        } else if (deletedLog.actionType == "MOVEMENT") {
            nextStageStock = when {
                stageDiff && norm(prc.currentStage) == norm(deletedLog.nextStage) -> {
                    val fallbackStage = deletedLog.stageName.ifBlank { deletedLog.processFrom }.ifBlank { prc.currentStage }.trim()
                    nextCurrentStage = fallbackStage
                    openCap
                }
                stageDiff && norm(prc.currentStage) == norm(deletedLog.stageName) -> {
                    roundQty(nextStageStock + acc + rej)
                }
                else -> max(0.0, roundQty(nextStageStock - acc))
            }
        }

        return prc.copy(
            currentStage = nextCurrentStage,
            rejectedQty = nextRej,
            pendingQcQty = min(openCap, nextPendingQc),
            stageStockQty = min(openCap, max(0.0, nextStageStock))
        )
    }

    fun resolveVendorContractRate(
        vendorName: String,
        processName: String,
        productName: String,
        vendorRates: List<VendorRateRecord>
    ): VendorRateRecord? {
        val vKey = norm(vendorName)
        val pKey = norm(processName)
        val itemKey = norm(productName)
        if (vKey.isBlank() || pKey.isBlank()) return null
        val active = vendorRates.filter {
            it.status.equals("ACTIVE", true) && norm(it.vendorName) == vKey && norm(it.processName) == pKey
        }
        return active.firstOrNull { itemKey.isNotBlank() && norm(it.itemName) == itemKey }
            ?: active.firstOrNull { norm(it.itemName).isBlank() }
    }

    fun computeOpenChallanCapacityForPrcProcess(
        prc: PrcRecord,
        processName: String,
        existingChallans: List<OutsourceChallanRecord>,
        excludeChallanId: String = ""
    ): Double {
        val openPrc = computeOpenPrcRemaining(prc)
        val alreadyOutAtStage = existingChallans
            .filter {
                it.id != excludeChallanId &&
                    norm(it.prcNo) == norm(prc.prcNo) &&
                    norm(it.processName) == norm(processName)
            }
            .sumOf { max(0.0, it.challanQty - it.wpReturnQty) }
        return max(0.0, roundQty(openPrc - alreadyOutAtStage))
    }

    fun validateOutsourceChallan(
        challanNo: String,
        challanDate: String,
        deliveryDate: String = "",
        vendorName: String,
        lines: List<OutsourceChallanLineInput>,
        existingChallans: List<OutsourceChallanRecord>,
        prcs: List<PrcRecord>,
        editingId: String = ""
    ): ProductionValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val cleanChallan = challanNo.trim()
        if (cleanChallan.isBlank()) errors += "Challan No. is required."
        if (vendorName.isBlank()) errors += "Jobwork Vendor is required."

        val chDateMs = parseStrictDateMillis(challanDate)
        if (challanDate.isBlank() || chDateMs == null) {
            errors += "Challan Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
        }
        if (deliveryDate.isNotBlank()) {
            val delMs = parseStrictDateMillis(deliveryDate)
            if (delMs == null) {
                errors += "Delivery Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
            } else if (chDateMs != null && delMs < chDateMs) {
                errors += "Delivery Date ($deliveryDate) cannot be earlier than Challan Date ($challanDate)."
            }
        }
        if (lines.isEmpty()) errors += "Add at least one PRC jobwork row."

        val baseMatch = Regex("^(.*\\/)(\\d+)$").find(cleanChallan)
        val batchByPrcProcess = mutableMapOf<String, Double>()

        lines.forEachIndexed { idx, ln ->
            val rowNo = idx + 1
            val lineChallanNo = if (idx == 0 || editingId.isNotBlank()) {
                cleanChallan
            } else if (baseMatch != null) {
                val base = baseMatch.groupValues[2].toIntOrNull() ?: 0
                "${baseMatch.groupValues[1]}${base + idx}"
            } else {
                "$cleanChallan-${idx + 1}"
            }
            if (existingChallans.any { it.id != editingId && norm(it.challanNo) == norm(lineChallanNo) }) {
                errors += "Duplicate Challan No. \"$lineChallanNo\" already exists."
            }
            if (ln.prcNo.isBlank()) errors += "Row $rowNo: PRC No. is required."
            if (ln.processName.isBlank()) errors += "Row $rowNo: Challan Process is required."
            if (!ln.challanQty.isFinite() || ln.challanQty <= 0.0) {
                errors += "Row $rowNo: Challan Qty must be greater than 0."
            }
            if (ln.rate < 0.0 || ln.materialWeight < 0.0 || ln.materialPrice < 0.0 || ln.preProcessCost < 0.0) {
                errors += "Row $rowNo: Rate, weight, and cost fields cannot be negative."
            }
            if (abs(ln.rate) < EPS) {
                warnings += "Row $rowNo (${ln.prcNo.ifBlank { "Item" }}): Process rate is 0."
            }
            val matchedPrc = prcs.firstOrNull { norm(it.prcNo) == norm(ln.prcNo) }
            if (matchedPrc != null) {
                val pst = matchedPrc.status.trim().uppercase()
                if (pst == "SHORT_CLOSED" || pst == "COMPLETED") {
                    errors += "Row $rowNo: PRC ${matchedPrc.prcNo} is $pst and cannot be outsourced."
                } else if (ln.challanQty > 0.0) {
                    val key = "${norm(matchedPrc.prcNo)}::${norm(ln.processName)}"
                    val cumulative = (batchByPrcProcess[key] ?: 0.0) + ln.challanQty
                    batchByPrcProcess[key] = cumulative
                    val cap = computeOpenChallanCapacityForPrcProcess(
                        prc = matchedPrc,
                        processName = ln.processName,
                        existingChallans = existingChallans,
                        excludeChallanId = editingId
                    )
                    if (cumulative > cap + EPS) {
                        errors += "Row $rowNo: Challan qty (${roundQty(cumulative)}) for ${matchedPrc.prcNo} (${ln.processName}) exceeds remaining open PRC stage capacity ($cap)."
                    }
                }
            }
        }
        return ProductionValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateReceiveJobworkInput(
        inwardDate: String,
        okQty: Double,
        rejQty: Double,
        wpReturnQty: Double,
        pendingCap: Double,
        netWeightBefore: Double,
        netWeightAfter: Double,
        scrapWeight: Double
    ): String? {
        if (inwardDate.isBlank() || parseStrictDateMillis(inwardDate) == null) {
            return "Inward Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
        }
        if (!okQty.isFinite() || okQty < 0.0 || !rejQty.isFinite() || rejQty < 0.0 || !wpReturnQty.isFinite() || wpReturnQty < 0.0) {
            return "Inward quantities cannot be negative."
        }
        if (netWeightBefore < 0.0 || netWeightAfter < 0.0 || scrapWeight < 0.0) {
            return "Material and scrap weights cannot be negative."
        }
        val total = roundQty(okQty + rejQty + wpReturnQty)
        if (total <= EPS) {
            return "Enter at least one positive OK, Rejection, or W.P. Return quantity."
        }
        val cap = max(0.0, roundQty(pendingCap))
        if (total > cap + EPS) {
            return "Total inward ($total) exceeds pending challan qty ($cap)."
        }
        return null
    }

    fun validateJobWorkBillEligibility(
        challan: OutsourceChallanRecord,
        existingVouchers: List<FinanceVoucherRecord>,
        vendorRates: List<VendorRateRecord>
    ): JobWorkBillEligibility {
        val dupBill = existingVouchers.firstOrNull {
            it.voucherType.equals("PURCHASE_BILL", true) && norm(it.refDocNo) == norm(challan.challanNo)
        }
        if (dupBill != null) {
            return JobWorkBillEligibility(
                valid = false,
                error = "Job-Work Purchase Bill ${dupBill.voucherNo} already exists for Challan ${challan.challanNo}."
            )
        }
        if (challan.okQty <= EPS) {
            return JobWorkBillEligibility(
                valid = false,
                error = "Record Inward OK quantity on Challan ${challan.challanNo} before generating a Job-Work Bill."
            )
        }
        val matchedRate = resolveVendorContractRate(
            challan.vendorName,
            challan.processName,
            challan.productName,
            vendorRates
        )
        val perPcApprox = if (challan.challanQty > 0.0 && challan.approxRate > 0.0) {
            challan.approxRate / challan.challanQty
        } else 0.0
        val unitRate = when {
            matchedRate != null -> matchedRate.contractRate
            challan.rate > 0.0 -> challan.rate
            else -> perPcApprox
        }
        if (!unitRate.isFinite() || unitRate <= 0.0) {
            return JobWorkBillEligibility(
                valid = false,
                error = "Set a Vendor Rate Contract or Challan Process Rate (> 0) for ${challan.challanNo} before billing.",
                billQty = roundQty(challan.okQty),
                matchedRate = matchedRate
            )
        }
        return JobWorkBillEligibility(
            valid = true,
            billQty = roundQty(challan.okQty),
            unitRate = (unitRate * 100.0).roundToLong() / 100.0,
            matchedRate = matchedRate
        )
    }

    fun validateProcessMaster(
        name: String,
        code: String,
        existingMasters: List<ConfigMasterRecord>,
        editingId: String = ""
    ): String? {
        val cleanName = name.trim()
        val cleanCode = code.trim()
        if (cleanName.isBlank()) return "Process Name is required."
        if (cleanCode.isBlank()) return "Process Code is required."
        val processes = existingMasters.filter { it.masterType == "PROCESS_STAGE" && it.id != editingId }
        if (processes.any { norm(it.name) == norm(cleanName) }) return "Process \"$cleanName\" already exists."
        if (processes.any { norm(it.code) == norm(cleanCode) }) return "Process Code \"$cleanCode\" already exists."
        return null
    }

    fun validateReasonMaster(
        masterType: String,
        code: String,
        name: String,
        existingMasters: List<ConfigMasterRecord>,
        editingId: String = ""
    ): String? {
        val cleanCode = code.trim()
        val cleanName = name.trim()
        if (cleanCode.isBlank()) return "Reason Code is required."
        if (cleanName.isBlank()) return "Reason Description is required."
        val sameType = existingMasters.filter { it.masterType == masterType && it.id != editingId }
        if (sameType.any { norm(it.code) == norm(cleanCode) }) {
            return "Duplicate Reason Code \"$cleanCode\" in ${masterType.replace('_', ' ')}."
        }
        if (sameType.any { norm(it.name) == norm(cleanName) }) {
            return "Reason \"$cleanName\" already exists in ${masterType.replace('_', ' ')}."
        }
        return null
    }

    fun validateToolingAsset(
        assetType: String,
        assetCode: String,
        assetName: String,
        currentShots: Double,
        maxLifeShots: Double,
        qty: Double,
        unitCost: Double,
        existingAssets: List<ToolingAssetRecord>,
        editingId: String = ""
    ): String? {
        if (assetName.isBlank()) return "Asset / Tool Insert name is required."
        val cleanCode = assetCode.trim()
        if (cleanCode.isNotBlank() && existingAssets.any { it.id != editingId && norm(it.assetCode) == norm(cleanCode) }) {
            return "Duplicate Tooling Code \"$cleanCode\" already exists."
        }
        if (assetType == "TOOL_CONSUMPTION") {
            if (!qty.isFinite() || qty <= 0.0) return "Tool Insert Qty must be greater than 0."
            if (!unitCost.isFinite() || unitCost < 0.0) return "Tool Rate cannot be negative."
        } else {
            if (!currentShots.isFinite() || currentShots < 0.0) return "Current Shots cannot be negative."
            if (!maxLifeShots.isFinite() || maxLifeShots < 1.0) return "Max Shot Life must be at least 1."
        }
        return null
    }

    fun validateScheduleReschedule(
        prcDate: String,
        targetDate: String,
        nextStage: String
    ): String? {
        if (nextStage.isBlank()) return "Assigned Stage is required."
        if (targetDate.isBlank()) return "Target Delivery Date is required."
        val targetMs = parseStrictDateMillis(targetDate)
            ?: return "Target Delivery Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD)."
        val prcMs = parseStrictDateMillis(prcDate)
        if (prcMs != null && targetMs < prcMs) {
            return "Target Delivery Date ($targetDate) cannot be earlier than PRC Date ($prcDate)."
        }
        return null
    }

    fun sortScheduledPrcsChronologically(prcs: List<PrcRecord>): List<PrcRecord> =
        prcs.sortedWith(
            compareBy<PrcRecord>(
                { parseStrictDateMillis(it.targetDate) ?: Long.MAX_VALUE },
                { it.prcNo }
            )
        )
}
