package com.example.data

import java.util.Calendar
import java.util.Locale

data class PurchaseDocValidationResult(
    val normalized: PurchaseDocRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>,
    val downgradedForMdApproval: Boolean
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class VendorRateValidationResult(
    val normalized: VendorRateRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class PoTaxSlabSummary(
    val distinctRates: List<Double>,
    val isMixedSlabs: Boolean,
    val slabLabel: String
)

data class PoApprovalEvaluation(
    val status: String,
    val remark: String,
    val downgradedForMdApproval: Boolean
)

data class ManualReceiveEvaluation(
    val updatedLines: List<PurchaseLineItem>,
    val hardErrors: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

enum class PoBucketTab {
    PENDING,
    APPROVED,
    COMPLETED,
    SHORT_CLOSE
}

object PurchaseValidation {

    private val GSTIN_SYNTAX_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")

    fun normalizeDocType(raw: String?): String {
        return when (raw.orEmpty().trim().uppercase(Locale.ROOT)) {
            "PO" -> "PO"
            "RFQ" -> "RFQ"
            else -> "INDENT"
        }
    }

    fun isValidGstinSyntax(gstin: String?): Boolean {
        val clean = gstin.orEmpty().trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "")
        if (clean.isEmpty()) return true
        return GSTIN_SYNTAX_REGEX.matches(clean)
    }

    fun parseStrictDateMs(raw: String?): Long? {
        val s = raw.orEmpty().trim()
        if (s.isEmpty()) return null
        val day: Int
        val month: Int
        val year: Int
        val iso = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(s)
        if (iso != null) {
            year = iso.groupValues[1].toInt()
            month = iso.groupValues[2].toInt()
            day = iso.groupValues[3].toInt()
        } else {
            val dmy = Regex("^(\\d{2})[-/](\\d{2})[-/](\\d{4})$").matchEntire(s) ?: return null
            day = dmy.groupValues[1].toInt()
            month = dmy.groupValues[2].toInt()
            year = dmy.groupValues[3].toInt()
        }
        if (year !in 1990..2100 || month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return runCatching {
            val ts = cal.timeInMillis
            if (cal.get(Calendar.YEAR) != year || cal.get(Calendar.MONTH) != month - 1 || cal.get(Calendar.DAY_OF_MONTH) != day) {
                null
            } else {
                ts
            }
        }.getOrNull()
    }

    fun isValidPurchaseDate(raw: String?): Boolean = parseStrictDateMs(raw) != null

    fun isEndDateBeforeStartDate(startRaw: String?, endRaw: String?): Boolean {
        val startMs = parseStrictDateMs(startRaw) ?: return false
        val endMs = parseStrictDateMs(endRaw) ?: return false
        return endMs < startMs
    }

    fun deterministicPurchaseSampleId(docNo: String): String {
        val slug = docNo.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return "sample_${slug.ifBlank { "po" }}"
    }

    fun nextSequentialPartyCode(existingParties: List<PartyRecord>): String {
        var maxNum = 0
        val regex = Regex("^(?:GVPL-)?P-(\\d+)$", RegexOption.IGNORE_CASE)
        existingParties.forEach { p ->
            val match = regex.matchEntire(p.partyCode.trim()) ?: return@forEach
            val n = match.groupValues[1].toIntOrNull() ?: return@forEach
            if (n > maxNum) maxNum = n
        }
        return "GVPL-P-${String.format(Locale.US, "%03d", maxNum + 1)}"
    }

    fun summarizePurchaseTaxSlabs(lines: List<PurchaseLineItem>, isInterstate: Boolean): PoTaxSlabSummary {
        val distinct = lines.map { GvplPurchaseCatalog.round2(it.gstPercent.coerceIn(0.0, 100.0)) }
            .distinct()
            .sorted()
        if (distinct.isEmpty()) {
            return PoTaxSlabSummary(
                distinctRates = listOf(18.0),
                isMixedSlabs = false,
                slabLabel = if (isInterstate) "IGST 18%" else "CGST 9% + SGST 9%"
            )
        }
        if (distinct.size == 1) {
            val g = distinct.first()
            val half = GvplPurchaseCatalog.round2(g / 2.0)
            val fmtG = formatRatePct(g)
            val fmtH = formatRatePct(half)
            return PoTaxSlabSummary(
                distinctRates = distinct,
                isMixedSlabs = false,
                slabLabel = if (isInterstate) "IGST $fmtG%" else "CGST $fmtH% + SGST $fmtH%"
            )
        }
        val joined = distinct.joinToString(" / ") { "${formatRatePct(it)}%" }
        return PoTaxSlabSummary(
            distinctRates = distinct,
            isMixedSlabs = true,
            slabLabel = if (isInterstate) "IGST Mixed ($joined)" else "CGST+SGST Mixed ($joined)"
        )
    }

    private fun formatRatePct(value: Double): String {
        return if (value == value.toLong().toDouble()) "${value.toLong()}" else String.format(Locale.US, "%.2f", value)
    }

    fun poLineBucketMatches(
        docStatus: String,
        line: PurchaseLineItem,
        bucket: PoBucketTab
    ): Boolean {
        val st = docStatus.trim().uppercase(Locale.ROOT)
        val isLineShortClosed = line.shortClosed
        return when (bucket) {
            PoBucketTab.PENDING -> st == "PENDING"
            PoBucketTab.SHORT_CLOSE -> st == "SHORT_CLOSE" || (st != "PENDING" && isLineShortClosed)
            PoBucketTab.COMPLETED -> {
                if (isLineShortClosed && st != "COMPLETED") false
                else st == "COMPLETED" || (st == "APPROVED" && !isLineShortClosed && line.qty > 0.0 && line.receiveQty >= line.qty)
            }
            PoBucketTab.APPROVED -> {
                st == "APPROVED" && !isLineShortClosed && (line.qty <= 0.0 || line.receiveQty < line.qty)
            }
        }
    }

    fun canApprovePurchaseDoc(
        docType: String,
        netAmount: Double,
        hasApprovePerm: Boolean,
        isAdmin: Boolean
    ): Boolean {
        if (docType.equals("PO", ignoreCase = true) && EnterpriseEngines.isHighValuePo(netAmount)) {
            return isAdmin
        }
        return isAdmin || hasApprovePerm
    }

    fun evaluatePoApprovalState(
        docType: String,
        netAmount: Double,
        requestedStatus: String,
        isEditing: Boolean,
        isAdmin: Boolean,
        remark: String
    ): PoApprovalEvaluation {
        val cleanRemark = remark.trim()
        if (!docType.equals("PO", ignoreCase = true)) {
            return PoApprovalEvaluation(requestedStatus, cleanRemark, false)
        }
        val highValue = EnterpriseEngines.isHighValuePo(netAmount)
        if (highValue && !isAdmin && (requestedStatus.equals("APPROVED", true) || !isEditing)) {
            val tagged = if (cleanRemark.contains(EnterpriseEngines.PO_APPROVAL_TAG)) cleanRemark
            else "${EnterpriseEngines.PO_APPROVAL_TAG} $cleanRemark".trim()
            return PoApprovalEvaluation("PENDING", tagged, true)
        }
        if (requestedStatus.equals("APPROVED", true) && isAdmin) {
            return PoApprovalEvaluation(
                "APPROVED",
                cleanRemark.replace(EnterpriseEngines.PO_APPROVAL_TAG, "").trim(),
                false
            )
        }
        return PoApprovalEvaluation(requestedStatus, cleanRemark, false)
    }

    fun validateAndNormalizePurchaseDoc(
        raw: PurchaseDocRecord,
        lines: List<PurchaseLineItem>,
        editingId: String?,
        existingDocs: List<PurchaseDocRecord>,
        parties: List<PartyRecord>,
        companyGstin: String?,
        isAdmin: Boolean,
        actorName: String
    ): PurchaseDocValidationResult {
        val hardErrors = mutableListOf<String>()
        val softWarnings = mutableListOf<String>()

        val docType = normalizeDocType(raw.docType)
        val docNo = raw.docNo.trim()
        val docDate = raw.docDate.trim()
        val deliveryDate = raw.deliveryDate.trim()
        val partyName = raw.partyName.trim()
        val gstin = raw.gstin.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "")

        if (docNo.isEmpty()) {
            hardErrors.add("$docType Number is required.")
        } else {
            val dup = existingDocs.firstOrNull {
                it.id != (editingId ?: "") &&
                    it.docType.equals(docType, true) &&
                    it.docNo.trim().equals(docNo, ignoreCase = true)
            }
            if (dup != null) {
                hardErrors.add("$docType Number \"$docNo\" already exists.")
            }
        }

        if (docDate.isEmpty() || !isValidPurchaseDate(docDate)) {
            hardErrors.add("$docType Date is required in a valid DD-MM-YYYY or YYYY-MM-DD format.")
        }

        if (deliveryDate.isNotEmpty()) {
            if (!isValidPurchaseDate(deliveryDate)) {
                hardErrors.add("Delivery Date is not a valid calendar date.")
            } else if (isEndDateBeforeStartDate(docDate, deliveryDate)) {
                hardErrors.add("Delivery Date cannot be earlier than the document date.")
            }
        }

        if ((docType == "RFQ" || docType == "PO") && partyName.isEmpty()) {
            hardErrors.add("Supplier / Vendor Name is required.")
        }

        if (gstin.isNotEmpty() && !isValidGstinSyntax(gstin)) {
            hardErrors.add("Supplier GSTIN format is invalid (expected 15-character GSTIN like 24AAKCG2599R1ZP).")
        }

        val matchedParty = if (partyName.isNotEmpty()) {
            parties.firstOrNull { it.companyName.trim().equals(partyName, ignoreCase = true) }
        } else null
        if (matchedParty != null && !matchedParty.active) {
            softWarnings.add("Supplier \"${matchedParty.companyName}\" is marked Inactive in Account Master.")
        }
        if (docType == "PO" && gstin.isEmpty() && matchedParty?.gstin.orEmpty().isBlank()) {
            softWarnings.add("Supplier GSTIN is blank; CGST/SGST intra-state GST will be assumed unless party state is outside Gujarat.")
        }

        val effectiveLines = if (lines.isNotEmpty()) lines else GvplPurchaseCatalog.parsePurchaseLineItems(raw)
        if (effectiveLines.isEmpty()) {
            hardErrors.add("At least 1 item line is required.")
        }

        var hasZeroRatePoLine = false
        val normalizedLines = effectiveLines.mapIndexed { idx, ln ->
            val label = "Line ${idx + 1}"
            val itemName = ln.itemName.trim()
            val qty = ln.qty
            val receiveQty = ln.receiveQty
            val rate = ln.rate
            val discPct = ln.discountPercent
            val gstPct = ln.gstPercent
            val lnDelDate = ln.deliveryDate.trim()

            if (itemName.isEmpty()) {
                hardErrors.add("$label: Item Name is required.")
            }
            if (!qty.isFinite() || qty <= 0.0) {
                hardErrors.add("$label: Order Qty must be greater than 0.")
            }
            if (!receiveQty.isFinite() || receiveQty < 0.0) {
                hardErrors.add("$label: Received Qty cannot be negative.")
            } else if (qty.isFinite() && qty > 0.0 && receiveQty > qty + 0.0001) {
                hardErrors.add("$label: Received Qty ($receiveQty) cannot exceed Order Qty ($qty).")
            }
            if (!rate.isFinite() || rate < 0.0) {
                hardErrors.add("$label: Rate cannot be negative.")
            } else if (docType == "PO" && rate == 0.0) {
                hasZeroRatePoLine = true
            }
            if (!discPct.isFinite() || discPct < 0.0 || discPct > 100.0) {
                hardErrors.add("$label: Discount % must be between 0 and 100.")
            }
            if (!gstPct.isFinite() || gstPct < 0.0 || gstPct > 100.0) {
                hardErrors.add("$label: GST % must be between 0 and 100.")
            }
            if (lnDelDate.isNotEmpty()) {
                if (!isValidPurchaseDate(lnDelDate)) {
                    hardErrors.add("$label: Line Delivery Date is invalid.")
                } else if (isEndDateBeforeStartDate(docDate, lnDelDate)) {
                    hardErrors.add("$label: Delivery Date cannot be earlier than document date.")
                }
            }

            ln.copy(
                id = ln.id.ifBlank { "ln_${idx + 1}" },
                itemType = ln.itemType.ifBlank { "Raw Material" },
                itemName = itemName,
                hsnCode = ln.hsnCode.trim(),
                materialGrade = ln.materialGrade.trim(),
                uom = ln.uom.trim().ifBlank { "NOS" },
                qty = if (qty.isFinite()) GvplPurchaseCatalog.round2(qty) else 0.0,
                receiveQty = if (receiveQty.isFinite()) GvplPurchaseCatalog.round2(receiveQty) else 0.0,
                rate = if (rate.isFinite()) GvplPurchaseCatalog.round2(rate) else 0.0,
                discountPercent = if (discPct.isFinite()) GvplPurchaseCatalog.round2(discPct) else 0.0,
                gstPercent = if (gstPct.isFinite()) GvplPurchaseCatalog.round2(gstPct) else 0.0,
                deliveryDate = lnDelDate,
                remark = ln.remark.trim()
            )
        }

        if (hasZeroRatePoLine) {
            softWarnings.add("One or more PO lines have a 0.00 rate. Verify whether this is intentional (e.g., Free-of-Cost / Trial supply).")
        }

        val tcsPercent = raw.tcsPercent
        val tdsPercent = raw.tdsPercent
        if (!tcsPercent.isFinite() || tcsPercent < 0.0 || tcsPercent > 100.0) {
            hardErrors.add("TCS % must be between 0 and 100.")
        }
        if (!tdsPercent.isFinite() || tdsPercent < 0.0 || tdsPercent > 100.0) {
            hardErrors.add("TDS % must be between 0 and 100.")
        }
        if (raw.leadTimeDays < 0 || raw.moq < 0.0) {
            hardErrors.add("Lead Time Days and MOQ cannot be negative.")
        }

        val effectiveGstin = gstin.ifBlank { matchedParty?.gstin.orEmpty() }
        val isInterstate = GvplPurchaseCatalog.isInterstateTransaction(
            companyGstin.orEmpty().ifBlank { "24AAKCG2599R1ZP" },
            effectiveGstin,
            matchedParty?.state
        )
        val totals = GvplPurchaseCatalog.calculatePurchaseTotals(
            lines = normalizedLines,
            isInterstate = isInterstate,
            tcsPercent = tcsPercent.coerceAtLeast(0.0),
            tdsPercent = tdsPercent.coerceAtLeast(0.0)
        )

        val approvalEval = evaluatePoApprovalState(
            docType = docType,
            netAmount = totals.netAmount,
            requestedStatus = raw.status,
            isEditing = !editingId.isNullOrBlank(),
            isAdmin = isAdmin,
            remark = raw.remark
        )
        if (approvalEval.downgradedForMdApproval) {
            softWarnings.add("Net PO value exceeds ₹50,000. Status has been queued as PENDING for Managing Director / Admin approval.")
        }

        val effectiveHeaderDelivery = deliveryDate.ifBlank {
            normalizedLines.firstOrNull { it.deliveryDate.isNotBlank() }?.deliveryDate.orEmpty()
        }

        val normalized = raw.copy(
            docType = docType,
            docNo = docNo,
            docDate = docDate,
            deliveryDate = effectiveHeaderDelivery,
            partyName = partyName,
            gstin = effectiveGstin,
            refNo = raw.refNo.trim(),
            refDate = raw.refDate.trim(),
            indentRefNo = raw.indentRefNo.trim(),
            deliveryAddress = raw.deliveryAddress.trim(),
            deliveryPincode = raw.deliveryPincode.trim(),
            itemName = GvplPurchaseCatalog.summarizeLineItemName(normalizedLines),
            uom = normalizedLines.firstOrNull()?.uom ?: raw.uom.ifBlank { "NOS" },
            orderQty = totals.totalQty,
            receiveQty = totals.totalReceiveQty,
            pendingQty = totals.totalPendingQty,
            rate = normalizedLines.firstOrNull()?.rate ?: 0.0,
            discount = totals.discountTotal,
            cgstPercent = totals.effectiveCgstPercent,
            sgstPercent = totals.effectiveSgstPercent,
            igstPercent = totals.effectiveIgstPercent,
            tcsPercent = GvplPurchaseCatalog.round2(tcsPercent.coerceAtLeast(0.0)),
            tcsAmount = totals.tcsAmount,
            tdsPercent = GvplPurchaseCatalog.round2(tdsPercent.coerceAtLeast(0.0)),
            tdsAmount = totals.tdsAmount,
            roundOff = totals.roundOff,
            subTotal = totals.subTotal,
            netAmount = totals.netAmount,
            leadTimeDays = raw.leadTimeDays.coerceAtLeast(0),
            moq = GvplPurchaseCatalog.round2(raw.moq.coerceAtLeast(0.0)),
            quotNo = raw.quotNo.trim(),
            quotDate = raw.quotDate.trim(),
            feasible = raw.feasible.trim(),
            quotRemark = raw.quotRemark.trim(),
            termsText = raw.termsText.trim(),
            status = approvalEval.status,
            lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(normalizedLines),
            remark = approvalEval.remark,
            createdByName = raw.createdByName.trim().ifBlank { actorName.ifBlank { "GVPL" } },
            updatedByName = actorName.ifBlank { "GVPL" }
        )

        return PurchaseDocValidationResult(
            normalized = normalized,
            hardErrors = hardErrors,
            softWarnings = softWarnings,
            downgradedForMdApproval = approvalEval.downgradedForMdApproval
        )
    }

    fun validateManualPoReceive(
        lines: List<PurchaseLineItem>,
        recvInputs: Map<String, String>,
        isAdmin: Boolean
    ): ManualReceiveEvaluation {
        val hardErrors = mutableListOf<String>()
        if (!isAdmin) {
            hardErrors.add("Manual Purchase Receive override is restricted to Admins. Please post a Store GRN from the Store module.")
            return ManualReceiveEvaluation(lines, hardErrors)
        }
        val updated = lines.mapIndexed { idx, ln ->
            val rawStr = (recvInputs[ln.id] ?: ln.receiveQty.toString()).trim()
            val parsed = if (rawStr.isEmpty()) 0.0 else rawStr.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed < 0.0) {
                hardErrors.add("Line ${idx + 1} (${ln.itemName}): Received Qty cannot be negative.")
                ln
            } else if (parsed > ln.qty + 0.0001) {
                hardErrors.add("Line ${idx + 1} (${ln.itemName}): Received Qty ($parsed) cannot exceed Order Qty (${ln.qty}).")
                ln
            } else {
                ln.copy(receiveQty = GvplPurchaseCatalog.round2(parsed))
            }
        }
        return ManualReceiveEvaluation(updated, hardErrors)
    }

    fun validateVendorRateContract(
        raw: VendorRateRecord,
        contractRateText: String?,
        scrapPctText: String?,
        editingId: String?,
        existingRates: List<VendorRateRecord>
    ): VendorRateValidationResult {
        val hardErrors = mutableListOf<String>()
        val softWarnings = mutableListOf<String>()

        val vendorName = raw.vendorName.trim()
        val processName = raw.processName.trim()
        val itemName = raw.itemName.trim()
        val uom = raw.uom.trim().uppercase(Locale.ROOT).ifBlank { "NOS" }
        val validFrom = raw.validFrom.trim()
        val validTo = raw.validTo.trim()
        val upStatus = raw.status.trim().uppercase(Locale.ROOT)
        val status = when (upStatus) {
            "INACTIVE" -> "INACTIVE"
            "EXPIRED" -> "EXPIRED"
            else -> "ACTIVE"
        }
        val remark = raw.remark.trim()

        if (vendorName.isEmpty()) hardErrors.add("Vendor / Job-Worker Name is required.")
        if (processName.isEmpty()) hardErrors.add("Process Name is required.")

        val rateVal = if (contractRateText != null) {
            val trimmed = contractRateText.trim()
            if (trimmed.isEmpty()) {
                hardErrors.add("Contract Rate is required.")
                null
            } else trimmed.toDoubleOrNull()
        } else raw.contractRate

        if (rateVal == null && (contractRateText == null || contractRateText.trim().isNotEmpty())) {
            hardErrors.add("Contract Rate must be a valid number.")
        } else if (rateVal != null) {
            if (!rateVal.isFinite() || rateVal < 0.0) {
                hardErrors.add("Contract Rate must be a non-negative number.")
            } else if (rateVal == 0.0) {
                softWarnings.add("Contract Rate is 0.00 INR.")
            }
        }

        val scrapVal = if (scrapPctText != null) {
            val trimmed = scrapPctText.trim()
            if (trimmed.isEmpty()) 0.0 else trimmed.toDoubleOrNull()
        } else raw.scrapAllowancePct
        if (scrapVal == null || !scrapVal.isFinite() || scrapVal < 0.0 || scrapVal > 100.0) {
            hardErrors.add("Scrap Allowance % must be between 0 and 100.")
        }

        if (validFrom.isNotEmpty() && !isValidPurchaseDate(validFrom)) {
            hardErrors.add("Valid From date is invalid.")
        }
        if (validTo.isNotEmpty() && !isValidPurchaseDate(validTo)) {
            hardErrors.add("Valid To date is invalid.")
        }
        if (validFrom.isNotEmpty() && validTo.isNotEmpty() && isEndDateBeforeStartDate(validFrom, validTo)) {
            hardErrors.add("Valid To date cannot be earlier than Valid From date.")
        }

        if (status == "ACTIVE" && vendorName.isNotEmpty() && processName.isNotEmpty()) {
            val dup = existingRates.firstOrNull {
                it.id != (editingId ?: "") &&
                    it.status.equals("ACTIVE", ignoreCase = true) &&
                    it.vendorName.trim().equals(vendorName, ignoreCase = true) &&
                    it.processName.trim().equals(processName, ignoreCase = true) &&
                    it.itemName.trim().equals(itemName, ignoreCase = true)
            }
            if (dup != null) {
                softWarnings.add(
                    "Another ACTIVE contract already exists for $vendorName — $processName" +
                        if (itemName.isNotEmpty()) " ($itemName)." else "."
                )
            }
        }

        val normalized = raw.copy(
            vendorName = vendorName,
            processName = processName,
            itemName = itemName,
            uom = uom,
            contractRate = if (rateVal != null && rateVal.isFinite()) GvplPurchaseCatalog.round2(rateVal.coerceAtLeast(0.0)) else 0.0,
            scrapAllowancePct = if (scrapVal != null && scrapVal.isFinite()) GvplPurchaseCatalog.round2(scrapVal.coerceAtLeast(0.0)) else 0.0,
            validFrom = validFrom,
            validTo = validTo,
            status = status,
            remark = remark
        )

        return VendorRateValidationResult(
            normalized = normalized,
            hardErrors = hardErrors,
            softWarnings = softWarnings
        )
    }
}
