package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class AccountsGstCapabilities(
    val canWrite: Boolean = false,
    val canModify: Boolean = false,
    val canDelete: Boolean = false,
    val isAdmin: Boolean = false
)

data class AccountsValidationOutcome(
    val hardErrors: List<String> = emptyList(),
    val softWarnings: List<String> = emptyList()
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class ThreeWayMatchResult(
    val status: String, // MATCHED | MISMATCH | NO_PO | NO_GRN | DUPLICATE_BILL | NOT_APPLICABLE
    val poDoc: PurchaseDocRecord? = null,
    val grnTxns: List<StoreTxnRecord> = emptyList(),
    val poAmount: Double = 0.0,
    val grnReceivedQty: Double = 0.0,
    val billQty: Double = 0.0,
    val varianceAmount: Double = 0.0,
    val issues: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val isMatched: Boolean get() = status == "MATCHED"
}

data class VoucherTotals(
    val subTotal: Double,
    val freightAmount: Double,
    val packingAmount: Double,
    val taxableTotal: Double,
    val cgstAmount: Double,
    val sgstAmount: Double,
    val igstAmount: Double,
    val totalTax: Double,
    val tcsBase: Double,
    val tcsAmount: Double,
    val tdsAmount: Double,
    val grossBeforeRound: Double,
    val roundOffAmount: Double,
    val netAmount: Double
)

data class InvoiceFromDcPlan(
    val voucher: FinanceVoucherRecord? = null,
    val hardErrors: List<String> = emptyList(),
    val softWarnings: List<String> = emptyList()
) {
    val isValid: Boolean get() = voucher != null && hardErrors.isEmpty()
}

data class SettlementValidationResult(
    val normalizedAmount: Double = 0.0,
    val newPaidAmount: Double = 0.0,
    val newBalanceAmount: Double = 0.0,
    val newStatus: String = "UNPAID",
    val hardErrors: List<String> = emptyList(),
    val softWarnings: List<String> = emptyList()
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class ExportCrateSummary(
    val crateNo: String,
    val grossWtKg: Double,
    val netWtKg: Double,
    val cbm: Double
)

object AccountsGstValidation {
    val VALID_GST_SLABS: Set<Double> = setOf(0.0, 5.0, 12.0, 18.0, 28.0)
    val VALID_TDS_SECTIONS: Set<String> = setOf("194C", "194J", "194Q", "194I", "194A", "194H", "206C", "206C(1H)")
    val SETTLEABLE_TYPES: Set<String> = setOf("SALES_INVOICE", "EXPORT_INVOICE", "PURCHASE_BILL", "DEBIT_NOTE", "CREDIT_NOTE")
    val CANCELLED_STATUSES: Set<String> = setOf("CANCELLED", "SHORT_CLOSE", "SHORT_CLOSED", "REJECTED")

    private val PAN_REGEX = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")
    private val IRN_HEX_REGEX = Regex("^[0-9A-Fa-f]{64}$")
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val DMY_DATE_REGEX = Regex("^\\d{2}-\\d{2}-\\d{4}$")

    fun round2(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return round(value * 100.0) / 100.0
    }

    fun normalizeIsoDate(raw: String): String {
        val t = raw.trim()
        if (ISO_DATE_REGEX.matches(t)) return t
        if (DMY_DATE_REGEX.matches(t)) {
            val parts = t.split("-")
            if (parts.size == 3) return "${parts[2]}-${parts[1]}-${parts[0]}"
        }
        return t
    }

    fun isValidDateString(raw: String): Boolean {
        val iso = normalizeIsoDate(raw)
        if (!ISO_DATE_REGEX.matches(iso)) return false
        return runCatching {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.isLenient = false
            val parsed = sdf.parse(iso)
            parsed != null
        }.getOrDefault(false)
    }

    fun isDateAfterOrEqual(dateA: String, dateB: String): Boolean {
        val a = normalizeIsoDate(dateA)
        val b = normalizeIsoDate(dateB)
        if (!isValidDateString(a) || !isValidDateString(b)) return true
        return a >= b
    }

    fun currentFinancialYear(dateStr: String? = null): String {
        val iso = if (!dateStr.isNullOrBlank()) normalizeIsoDate(dateStr) else SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val parts = iso.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull()
        val month = parts.getOrNull(1)?.toIntOrNull()
        if (year != null && month != null) {
            val startYr = if (month >= 4) year % 100 else (year - 1) % 100
            val endYr = (startYr + 1) % 100
            return "${startYr.toString().padStart(2, '0')}-${endYr.toString().padStart(2, '0')}"
        }
        val fallback = SimpleDateFormat("yyyy-MM", Locale.US).format(Date()).split("-")
        val y = fallback[0].toInt()
        val m = fallback[1].toInt()
        val s = if (m >= 4) y % 100 else (y - 1) % 100
        return "${s.toString().padStart(2, '0')}-${((s + 1) % 100).toString().padStart(2, '0')}"
    }

    fun hasIrn(v: FinanceVoucherRecord): Boolean = v.irnNo.trim().isNotEmpty()

    fun isVoucherCancelled(v: FinanceVoucherRecord): Boolean =
        v.status.trim().uppercase() == "CANCELLED"

    fun isVoucherPaid(v: FinanceVoucherRecord): Boolean =
        v.status.trim().uppercase() == "PAID"

    fun isVoucherLocked(v: FinanceVoucherRecord): Boolean =
        hasIrn(v) || isVoucherCancelled(v) || isVoucherPaid(v)

    fun voucherLockReason(v: FinanceVoucherRecord): String? = when {
        hasIrn(v) -> "e-Invoice IRN generated"
        isVoucherCancelled(v) -> "Voucher is CANCELLED"
        isVoucherPaid(v) -> "Voucher is PAID/Settled"
        else -> null
    }

    fun canEditVoucher(v: FinanceVoucherRecord, caps: AccountsGstCapabilities): Boolean {
        if (isVoucherLocked(v)) return caps.isAdmin
        return caps.canModify || caps.isAdmin
    }

    fun canDeleteVoucher(v: FinanceVoucherRecord, caps: AccountsGstCapabilities): Boolean {
        if (isVoucherLocked(v)) return caps.isAdmin
        return caps.canDelete || caps.isAdmin
    }

    fun canCancelVoucher(v: FinanceVoucherRecord, caps: AccountsGstCapabilities): Boolean {
        if (isVoucherCancelled(v)) return false
        if (hasIrn(v) || isVoucherPaid(v)) return caps.isAdmin
        return caps.canModify || caps.canDelete || caps.isAdmin
    }

    fun canReopenVoucher(v: FinanceVoucherRecord, caps: AccountsGstCapabilities): Boolean {
        return isVoucherCancelled(v) && caps.isAdmin
    }

    fun voucherPrefix(voucherType: String): String = when (voucherType.trim().uppercase()) {
        "SALES_INVOICE" -> "INV"
        "EXPORT_INVOICE" -> "EXP"
        "PURCHASE_BILL" -> "PB"
        "RECEIPT" -> "RCPT"
        "PAYMENT" -> "PAY"
        "CREDIT_NOTE" -> "CN"
        "DEBIT_NOTE" -> "DN"
        else -> "VCH"
    }

    fun nextSequentialDocNo(prefix: String, fy: String, existingNos: List<String>, minDigits: Int = 3): String {
        val cleanPrefix = prefix.trim().uppercase()
        val cleanFy = fy.trim()
        val regex = Regex("^${Regex.escape(cleanPrefix)}/${Regex.escape(cleanFy)}/(\\d+)$", RegexOption.IGNORE_CASE)
        var maxSeq = 0
        for (no in existingNos) {
            val m = regex.find(no.trim()) ?: continue
            val seq = m.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
            if (seq > maxSeq) maxSeq = seq
        }
        return "$cleanPrefix/$cleanFy/${(maxSeq + 1).toString().padStart(minDigits, '0')}"
    }

    fun nextVoucherDocNo(voucherType: String, fy: String, existingVouchers: List<FinanceVoucherRecord>): String =
        nextSequentialDocNo(voucherPrefix(voucherType), fy, existingVouchers.map { it.voucherNo })

    fun nextFactoryExpenseNo(fy: String, existingExpenses: List<FactoryExpenseRecord>): String =
        nextSequentialDocNo("FEX", fy, existingExpenses.map { it.expenseNo })

    fun nextBankingDocNo(recordType: String, fy: String, existingRecords: List<BankingComplianceRecord>): String {
        val prefix = when (recordType.trim().uppercase()) {
            "PDC_CHEQUE" -> "PDC"
            "BANK_RECON" -> "BRS"
            "TDS_ENTRY" -> "TDS"
            else -> "BNK"
        }
        return nextSequentialDocNo(prefix, fy, existingRecords.map { it.docNo })
    }

    /**
     * Standard GST + TCS + TDS + Round-Off calculator.
     * Standardized across Android and Desktop Web: TCS base = (subTotal + freight + packing + tax).
     */
    fun computeVoucherTotals(
        subTotal: Double,
        freightAmount: Double = 0.0,
        packingAmount: Double = 0.0,
        gstType: String = "CGST_SGST",
        gstPercent: Double = 18.0,
        tcsPercent: Double = 0.0,
        tdsAmount: Double = 0.0,
        applyRoundOff: Boolean = true
    ): VoucherTotals {
        val safeSub = if (subTotal.isFinite() && subTotal > 0) subTotal else 0.0
        val safeFreight = if (freightAmount.isFinite() && freightAmount > 0) freightAmount else 0.0
        val safePacking = if (packingAmount.isFinite() && packingAmount > 0) packingAmount else 0.0
        val safeGstPct = if (gstPercent.isFinite() && gstPercent > 0) gstPercent else 0.0
        val safeTcsPct = if (tcsPercent.isFinite() && tcsPercent > 0) tcsPercent else 0.0
        val safeTds = if (tdsAmount.isFinite() && tdsAmount > 0) tdsAmount else 0.0

        val taxableTotal = round2(safeSub + safeFreight + safePacking)
        val normGst = gstType.trim().uppercase()
        val cgst = if (normGst == "CGST_SGST") round2(taxableTotal * (safeGstPct / 2.0) / 100.0) else 0.0
        val sgst = if (normGst == "CGST_SGST") round2(taxableTotal * (safeGstPct / 2.0) / 100.0) else 0.0
        val igst = if (normGst == "IGST") round2(taxableTotal * safeGstPct / 100.0) else 0.0
        val totalTax = round2(cgst + sgst + igst)

        // Sec 206C(1H) GST-inclusive TCS base standardized across Android & Desktop Web
        val tcsBase = round2(taxableTotal + totalTax)
        val tcs = round2(tcsBase * safeTcsPct / 100.0)
        val grossBeforeRound = round2(tcsBase + tcs - safeTds)
        val net = if (applyRoundOff) round(grossBeforeRound) else grossBeforeRound
        val roundOff = round2(net - grossBeforeRound)

        return VoucherTotals(
            subTotal = round2(safeSub),
            freightAmount = round2(safeFreight),
            packingAmount = round2(safePacking),
            taxableTotal = taxableTotal,
            cgstAmount = cgst,
            sgstAmount = sgst,
            igstAmount = igst,
            totalTax = totalTax,
            tcsBase = tcsBase,
            tcsAmount = tcs,
            tdsAmount = round2(safeTds),
            grossBeforeRound = grossBeforeRound,
            roundOffAmount = roundOff,
            netAmount = round2(net)
        )
    }

    /**
     * Line-wise mixed-GST voucher calculator preserving per-item GST slabs (e.g. 5% + 12% + 18%).
     * Freight & packing default to the weighted-average line GST rate unless explicitly overridden.
     */
    fun computeMixedGstVoucherTotals(
        lines: List<SalesLineItem>,
        gstType: String = "CGST_SGST",
        freightAmount: Double = 0.0,
        packingAmount: Double = 0.0,
        freightPackingGstPercent: Double? = null,
        fallbackGstPercent: Double = 18.0,
        tcsPercent: Double = 0.0,
        tdsAmount: Double = 0.0,
        applyRoundOff: Boolean = true
    ): VoucherTotals {
        val normGst = gstType.trim().uppercase()
        if (lines.isEmpty()) {
            val effPct = if (normGst == "EXEMPT") 0.0 else (freightPackingGstPercent ?: fallbackGstPercent)
            return computeVoucherTotals(
                subTotal = 0.0,
                freightAmount = freightAmount,
                packingAmount = packingAmount,
                gstType = gstType,
                gstPercent = effPct,
                tcsPercent = tcsPercent,
                tdsAmount = tdsAmount,
                applyRoundOff = applyRoundOff
            )
        }
        val safeFreight = if (freightAmount.isFinite() && freightAmount > 0.0) freightAmount else 0.0
        val safePacking = if (packingAmount.isFinite() && packingAmount > 0.0) packingAmount else 0.0
        val safeTcsPct = if (tcsPercent.isFinite() && tcsPercent > 0.0) tcsPercent else 0.0
        val safeTds = if (tdsAmount.isFinite() && tdsAmount > 0.0) tdsAmount else 0.0

        var subTotalRaw = 0.0
        var cgstRaw = 0.0
        var sgstRaw = 0.0
        var igstRaw = 0.0
        lines.forEach { ln ->
            val qty = if (ln.qty.isFinite() && ln.qty > 0.0) ln.qty else 0.0
            val price = if (ln.price.isFinite() && ln.price > 0.0) ln.price else 0.0
            val gross = qty * price
            val disc = if (ln.discPercent.isFinite()) ln.discPercent.coerceIn(0.0, 100.0) else 0.0
            val lineTaxable = round2(gross - (gross * disc / 100.0))
            val lineGstPct = if (normGst == "EXEMPT") 0.0 else (if (ln.gstPercent.isFinite() && ln.gstPercent > 0.0) ln.gstPercent else 0.0)
            subTotalRaw += lineTaxable
            when (normGst) {
                "CGST_SGST" -> {
                    val halfTax = round2(lineTaxable * (lineGstPct / 2.0) / 100.0)
                    cgstRaw += halfTax
                    sgstRaw += halfTax
                }
                "IGST" -> {
                    igstRaw += round2(lineTaxable * lineGstPct / 100.0)
                }
            }
        }

        val fpTotal = round2(safeFreight + safePacking)
        if (fpTotal > 0.0 && normGst != "EXEMPT") {
            val lineTaxSum = cgstRaw + sgstRaw + igstRaw
            val fpRate = when {
                freightPackingGstPercent != null && freightPackingGstPercent.isFinite() && freightPackingGstPercent >= 0.0 ->
                    freightPackingGstPercent
                subTotalRaw > 0.0 -> (lineTaxSum / subTotalRaw) * 100.0
                else -> if (fallbackGstPercent.isFinite() && fallbackGstPercent >= 0.0) fallbackGstPercent else 0.0
            }
            when (normGst) {
                "CGST_SGST" -> {
                    val halfFp = round2(fpTotal * (fpRate / 2.0) / 100.0)
                    cgstRaw += halfFp
                    sgstRaw += halfFp
                }
                "IGST" -> {
                    igstRaw += round2(fpTotal * fpRate / 100.0)
                }
            }
        }

        val subTotal = round2(subTotalRaw)
        val taxableTotal = round2(subTotal + safeFreight + safePacking)
        val cgstAmount = round2(cgstRaw)
        val sgstAmount = round2(sgstRaw)
        val igstAmount = round2(igstRaw)
        val totalTax = round2(cgstAmount + sgstAmount + igstAmount)
        val tcsBase = round2(taxableTotal + totalTax)
        val tcs = round2(tcsBase * safeTcsPct / 100.0)
        val grossBeforeRound = round2(tcsBase + tcs - safeTds)
        val net = if (applyRoundOff) round(grossBeforeRound) else grossBeforeRound
        val roundOff = round2(net - grossBeforeRound)

        return VoucherTotals(
            subTotal = subTotal,
            freightAmount = round2(safeFreight),
            packingAmount = round2(safePacking),
            taxableTotal = taxableTotal,
            cgstAmount = cgstAmount,
            sgstAmount = sgstAmount,
            igstAmount = igstAmount,
            totalTax = totalTax,
            tcsBase = tcsBase,
            tcsAmount = tcs,
            tdsAmount = round2(safeTds),
            grossBeforeRound = grossBeforeRound,
            roundOffAmount = roundOff,
            netAmount = round2(net)
        )
    }

    private val NON_BILLABLE_GRN_STATUSES: Set<String> = setOf(
        "REJECTED", "HOLD", "QC_HOLD", "PENDING", "PENDING_INSPECTION", "INWARD_PENDING", "DRAFT"
    )

    fun resolveGrnBillableAcceptedQty(grn: StoreTxnRecord): Double {
        val statusUpper = grn.status.trim().uppercase()
        if (statusUpper in NON_BILLABLE_GRN_STATUSES) return 0.0
        if (grn.acceptedQty.isFinite() && grn.acceptedQty > 0.0) return grn.acceptedQty
        if (grn.rejectedQty > 0.0 || grn.missedQty > 0.0 || grn.scrapQty > 0.0) return 0.0
        return if (grn.qty.isFinite() && grn.qty > 0.0) grn.qty else 0.0
    }

    fun isValidGstSlab(gstPercent: Double): Boolean =
        gstPercent.isFinite() && VALID_GST_SLABS.any { abs(it - gstPercent) < 0.001 }

    fun validateGstinField(gstin: String, label: String = "GSTIN", required: Boolean = false): Pair<List<String>, List<String>> {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val clean = gstin.trim().uppercase().replace(" ", "")
        if (clean.isEmpty()) {
            if (required) errors += "$label is required."
            return errors to warnings
        }
        if (clean.equals("URP", true) || clean.equals("UNREGISTERED", true)) {
            if (required) errors += "Registered $label is required (cannot be URP)."
            return errors to warnings
        }
        val res = GvplAccountCatalog.verifyIndianGstin(clean)
        if (!res.valid) {
            errors += "$label is invalid: ${res.message}"
        } else if (!GvplAccountCatalog.verifyGstinChecksum(clean)) {
            errors += "$label check digit failed. Please verify the 15th character of $clean."
        }
        return errors to warnings
    }

    fun validatePanField(pan: String, gstin: String = "", required: Boolean = true): Pair<List<String>, List<String>> {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val cleanPan = pan.trim().uppercase().replace(" ", "")
        if (cleanPan.isEmpty()) {
            if (required) errors += "Party PAN is required (format AAAAA9999A)."
            return errors to warnings
        }
        if (!PAN_REGEX.matches(cleanPan)) {
            errors += "Invalid PAN format '$cleanPan'. Expected 5 letters + 4 digits + 1 letter (e.g., AAKCG2599R)."
        }
        val cleanGstin = gstin.trim().uppercase().replace(" ", "")
        if (cleanGstin.length == 15) {
            val embeddedPan = cleanGstin.substring(2, 12)
            if (PAN_REGEX.matches(cleanPan) && embeddedPan != cleanPan) {
                warnings += "PAN ($cleanPan) differs from GSTIN-embedded PAN ($embeddedPan)."
            }
        }
        return errors to warnings
    }

    fun isValidIrn(raw: String): Boolean = IRN_HEX_REGEX.matches(raw.trim())

    fun parseExportCrates(json: String?): List<ExportCrateSummary> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ExportCrateSummary(
                            crateNo = o.optString("crateNo", "CR-${i + 1}"),
                            grossWtKg = o.optDouble("grossWtKg", o.optDouble("grossWeightKg", 0.0)).takeIf { it.isFinite() } ?: 0.0,
                            netWtKg = o.optDouble("netWtKg", o.optDouble("netWeightKg", 0.0)).takeIf { it.isFinite() } ?: 0.0,
                            cbm = o.optDouble("cbm", 0.0).takeIf { it.isFinite() } ?: 0.0
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun evaluateThreeWayMatch(
        bill: FinanceVoucherRecord,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        existingVouchers: List<FinanceVoucherRecord>,
        amountTolerance: Double = 10.0
    ): ThreeWayMatchResult {
        if (!bill.voucherType.equals("PURCHASE_BILL", true)) {
            return ThreeWayMatchResult(status = "NOT_APPLICABLE")
        }
        val issues = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // Duplicate vendor bill check
        val refClean = bill.refDocNo.trim().lowercase()
        val partyClean = bill.partyName.trim().lowercase()
        if (refClean.isNotEmpty() && partyClean.isNotEmpty()) {
            val dup = existingVouchers.firstOrNull {
                it.id != bill.id &&
                    it.voucherType.equals("PURCHASE_BILL", true) &&
                    !isVoucherCancelled(it) &&
                    it.partyName.trim().lowercase() == partyClean &&
                    it.refDocNo.trim().lowercase() == refClean
            }
            if (dup != null) {
                issues += "Duplicate vendor bill ref '${bill.refDocNo}' already logged under ${dup.voucherNo}."
                return ThreeWayMatchResult(
                    status = "DUPLICATE_BILL",
                    issues = issues,
                    warnings = warnings
                )
            }
        }

        val poNo = bill.soOrPoNo.trim()
        if (poNo.isEmpty()) {
            issues += "Purchase Order (PO) reference is missing for 3-way match."
            return ThreeWayMatchResult(status = "NO_PO", issues = issues, warnings = warnings)
        }

        val po = purchaseDocs.firstOrNull {
            it.docType.equals("PO", true) &&
                it.docNo.trim().equals(poNo, true) &&
                it.status.trim().uppercase() !in CANCELLED_STATUSES
        }
        if (po == null) {
            issues += "Active PO '$poNo' not found (check PO number or cancelled/rejected status)."
            return ThreeWayMatchResult(status = "NO_PO", issues = issues, warnings = warnings)
        }

        val grnTxns = storeTxns.filter {
            it.txnType.equals("GRN", true) &&
                it.poNo.trim().equals(poNo, true) &&
                it.status.trim().uppercase() !in CANCELLED_STATUSES
        }
        if (grnTxns.isEmpty()) {
            issues += "No active GRN posted against PO '$poNo'."
            return ThreeWayMatchResult(
                status = "NO_GRN",
                poDoc = po,
                poAmount = po.netAmount,
                issues = issues,
                warnings = warnings
            )
        }

        if (po.partyName.isNotBlank() && bill.partyName.isNotBlank() &&
            !po.partyName.trim().equals(bill.partyName.trim(), true)
        ) {
            issues += "Supplier mismatch: bill is for '${bill.partyName}' but PO '$poNo' belongs to '${po.partyName}'."
        }

        val grnReceivedQty = round2(grnTxns.sumOf { resolveGrnBillableAcceptedQty(it) })
        if (grnReceivedQty <= 0.0) {
            val blockedSummary = grnTxns.joinToString(", ") {
                val idLabel = it.docNo.ifBlank { "GRN" }
                "$idLabel (${it.status.ifBlank { "UNINSPECTED" }})"
            }
            issues += "GRN(s) against PO '$poNo' have 0 billable accepted quantity ($blockedSummary)."
        }
        val poLinesQty = round2(GvplPurchaseCatalog.parsePurchaseLineItems(po).sumOf { it.qty.coerceAtLeast(0.0) })
        val poExpectedQty = if (poLinesQty > 0.0) poLinesQty else round2(po.orderQty.coerceAtLeast(0.0))

        val billLines = GvplSalesCatalog.parseSalesLines(bill.itemsJson)
        val billQty = round2(billLines.sumOf { it.qty.coerceAtLeast(0.0) })

        val priorBills = existingVouchers.filter {
            it.id != bill.id &&
                it.voucherType.equals("PURCHASE_BILL", true) &&
                !isVoucherCancelled(it) &&
                it.soOrPoNo.trim().equals(poNo, true)
        }
        val priorBilledQty = round2(priorBills.sumOf { pv ->
            GvplSalesCatalog.parseSalesLines(pv.itemsJson).sumOf { it.qty.coerceAtLeast(0.0) }
        })
        val priorBilledAmt = round2(priorBills.sumOf { it.netAmount.coerceAtLeast(0.0) })
        val cumQty = round2(priorBilledQty + billQty)
        val cumAmt = round2(priorBilledAmt + bill.netAmount)

        if (cumQty > 0.0 && grnReceivedQty > 0.0 && cumQty > grnReceivedQty + 0.001) {
            issues += if (priorBilledQty > 0.0) {
                "Cumulative billed quantity ($cumQty: prior $priorBilledQty + current $billQty) exceeds GRN accepted quantity ($grnReceivedQty)."
            } else {
                "Billed quantity ($billQty) exceeds GRN accepted quantity ($grnReceivedQty)."
            }
        }

        val variance = round2(cumAmt - po.netAmount)
        if (po.netAmount > 0.0) {
            if (cumAmt > po.netAmount + amountTolerance) {
                issues += if (priorBilledAmt > 0.0) {
                    "Cumulative billed amount (₹${"%.2f".format(Locale.US, cumAmt)} = prior ₹${"%.2f".format(Locale.US, priorBilledAmt)} + current ₹${"%.2f".format(Locale.US, bill.netAmount)}) exceeds PO amount (₹${"%.2f".format(Locale.US, po.netAmount)}) by ₹${"%.2f".format(Locale.US, variance)} (tolerance ₹${"%.0f".format(Locale.US, amountTolerance)})."
                } else {
                    "Bill amount (₹${"%.2f".format(Locale.US, bill.netAmount)}) differs from PO amount (₹${"%.2f".format(Locale.US, po.netAmount)}) by ₹${"%.2f".format(Locale.US, abs(variance))} (tolerance ₹${"%.0f".format(Locale.US, amountTolerance)})."
                }
            } else if (cumAmt < po.netAmount - amountTolerance) {
                val isPartialBill =
                    priorBills.isNotEmpty() ||
                        (billQty > 0.0 && grnReceivedQty > 0.0 && cumQty < grnReceivedQty - 0.001) ||
                        (billQty > 0.0 && poExpectedQty > 0.0 && cumQty < poExpectedQty - 0.001)
                if (isPartialBill) {
                    val pending = round2(po.netAmount - cumAmt)
                    warnings += "Partial billing active against PO '$poNo': cumulative ₹${"%.2f".format(Locale.US, cumAmt)} billed of ₹${"%.2f".format(Locale.US, po.netAmount)} (₹${"%.2f".format(Locale.US, pending)} remaining)."
                } else {
                    issues += "Bill amount (₹${"%.2f".format(Locale.US, bill.netAmount)}) differs from PO amount (₹${"%.2f".format(Locale.US, po.netAmount)}) by ₹${"%.2f".format(Locale.US, abs(variance))} (tolerance ₹${"%.0f".format(Locale.US, amountTolerance)})."
                }
            } else if (abs(variance) > 0.01) {
                warnings += "Minor rounding variance of ₹${"%.2f".format(Locale.US, variance)} vs PO."
            }
        }

        val finalStatus = if (issues.isEmpty()) "MATCHED" else "MISMATCH"
        return ThreeWayMatchResult(
            status = finalStatus,
            poDoc = po,
            grnTxns = grnTxns,
            poAmount = round2(po.netAmount),
            grnReceivedQty = grnReceivedQty,
            billQty = billQty,
            varianceAmount = variance,
            issues = issues,
            warnings = warnings
        )
    }

    fun validateVoucher(
        voucher: FinanceVoucherRecord,
        existingVouchers: List<FinanceVoucherRecord>,
        purchaseDocs: List<PurchaseDocRecord> = emptyList(),
        storeTxns: List<StoreTxnRecord> = emptyList(),
        isEdit: Boolean = false,
        previousVoucher: FinanceVoucherRecord? = null,
        gstPercent: Double? = null,
        isAdmin: Boolean = false,
        overrideReason: String = "",
        strictThreeWay: Boolean = true
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val vType = voucher.voucherType.trim().uppercase()

        if (isEdit && previousVoucher != null && isVoucherLocked(previousVoucher)) {
            if (!isAdmin) {
                errors += "Voucher ${previousVoucher.voucherNo} is locked (${voucherLockReason(previousVoucher)}). Admin override required."
            } else if (overrideReason.trim().isEmpty()) {
                errors += "Admin override reason is required to modify locked voucher ${previousVoucher.voucherNo}."
            }
        }

        if (voucher.partyName.trim().isEmpty()) {
            errors += "Party name is required."
        }
        if (voucher.voucherDate.trim().isEmpty() || !isValidDateString(voucher.voucherDate)) {
            errors += "Valid voucher date (YYYY-MM-DD) is required."
        }
        if (voucher.dueDate.trim().isNotEmpty()) {
            if (!isValidDateString(voucher.dueDate)) {
                errors += "Invalid due date format (use YYYY-MM-DD)."
            } else if (!isDateAfterOrEqual(voucher.dueDate, voucher.voucherDate)) {
                errors += "Due date cannot be earlier than voucher date."
            }
        }

        val isExport = voucher.isExport || vType == "EXPORT_INVOICE"
        if (!isExport && voucher.gstType.uppercase() != "EXEMPT" && voucher.partyGstin.trim().isNotEmpty()) {
            val (gErr, gWarn) = validateGstinField(voucher.partyGstin, "Party GSTIN", required = false)
            errors += gErr
            warnings += gWarn
        }

        if (gstPercent != null && !isValidGstSlab(gstPercent)) {
            errors += "GST slab $gstPercent% is invalid. Use 0%, 5%, 12%, 18%, or 28%."
        }

        if (!voucher.netAmount.isFinite() || voucher.netAmount <= 0.0) {
            errors += "Net voucher amount must be greater than zero."
        }
        if (vType in setOf("SALES_INVOICE", "EXPORT_INVOICE", "PURCHASE_BILL", "CREDIT_NOTE", "DEBIT_NOTE")) {
            if (!voucher.subTotal.isFinite() || voucher.subTotal <= 0.0) {
                errors += "Taxable subtotal must be greater than zero."
            }
        }
        if (voucher.freightAmount < 0 || voucher.packingAmount < 0 || voucher.tcsAmount < 0 || voucher.tdsAmount < 0) {
            errors += "Freight, packing, TCS, and TDS amounts cannot be negative."
        }

        if (voucher.paidAmount < 0.0) {
            errors += "Paid amount cannot be negative."
        }
        if (voucher.paidAmount > voucher.netAmount + 0.01 && voucher.netAmount > 0.0) {
            errors += "Paid amount (₹${"%.2f".format(Locale.US, voucher.paidAmount)}) cannot exceed Net amount (₹${"%.2f".format(Locale.US, voucher.netAmount)})."
        }

        // Duplicate voucherNo check
        val vNoClean = voucher.voucherNo.trim().lowercase()
        if (vNoClean.isNotEmpty()) {
            val dupNo = existingVouchers.firstOrNull {
                it.id != voucher.id && it.voucherNo.trim().lowercase() == vNoClean
            }
            if (dupNo != null) {
                errors += "Voucher number '${voucher.voucherNo}' already exists."
            }
        }

        // Credit/Debit note mandatory reference invoice/bill
        if (vType == "CREDIT_NOTE" || vType == "DEBIT_NOTE") {
            if (voucher.refDocNo.trim().isEmpty()) {
                errors += "Reference invoice/bill number is required for ${vType.replace('_', ' ')}."
            }
        }

        // Purchase bill 3-way check
        if (vType == "PURCHASE_BILL") {
            val match = evaluateThreeWayMatch(voucher, purchaseDocs, storeTxns, existingVouchers)
            if (match.status == "DUPLICATE_BILL") {
                errors += match.issues
            } else if (!match.isMatched && strictThreeWay) {
                if (isAdmin && overrideReason.trim().isNotEmpty()) {
                    warnings += match.issues.map { "Admin Override: $it" }
                } else {
                    errors += match.issues
                }
            } else {
                warnings += match.issues
            }
            warnings += match.warnings
        }

        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    fun validateExportInvoice(
        voucher: FinanceVoucherRecord,
        existingVouchers: List<FinanceVoucherRecord>,
        isEdit: Boolean = false,
        previousVoucher: FinanceVoucherRecord? = null,
        isAdmin: Boolean = false,
        overrideReason: String = ""
    ): AccountsValidationOutcome {
        val base = validateVoucher(
            voucher = voucher.copy(voucherType = "EXPORT_INVOICE", isExport = true),
            existingVouchers = existingVouchers,
            isEdit = isEdit,
            previousVoucher = previousVoucher,
            isAdmin = isAdmin,
            overrideReason = overrideReason,
            strictThreeWay = false
        )
        val errors = base.hardErrors.toMutableList()
        val warnings = base.softWarnings.toMutableList()

        val cur = voucher.currency.trim().uppercase()
        if (cur.isEmpty() || cur == "INR") {
            errors += "Export invoice currency must be a foreign currency (e.g., USD, EUR, GBP)."
        }
        if (!voucher.exchangeRate.isFinite() || voucher.exchangeRate <= 0.0) {
            errors += "Exchange rate must be greater than zero."
        }
        if (voucher.portOfLoading.trim().isEmpty()) {
            errors += "Port of loading is required for export invoices."
        }
        if (voucher.portOfDischarge.trim().isEmpty()) {
            errors += "Port of discharge is required for export invoices."
        }
        if (voucher.incoterms.trim().isEmpty()) {
            errors += "Incoterms (FOB, CIF, EXW, DDP, etc.) are required."
        }
        val lutOrIgst = voucher.lutOrIgstType.trim().uppercase()
        if (lutOrIgst.isNotEmpty() && lutOrIgst != "LUT" && lutOrIgst != "IGST" && !lutOrIgst.contains("EXP")) {
            errors += "LUT / IGST treatment must be LUT (Zero-Rated) or IGST (With Tax)."
        }

        val lines = GvplSalesCatalog.parseSalesLines(voucher.itemsJson)
        if (lines.isEmpty()) {
            errors += "At least one export line item with qty and rate is required."
        } else {
            lines.forEachIndexed { idx, line ->
                if (line.qty <= 0.0) errors += "Line ${idx + 1} (${line.itemName}): quantity must be greater than zero."
                if (line.price <= 0.0) errors += "Line ${idx + 1} (${line.itemName}): unit rate must be greater than zero."
                if (line.hsnCode.trim().length < 4) warnings += "Line ${idx + 1} (${line.itemName}): HSN/HS code should be at least 4 digits."
            }
        }

        val crates = parseExportCrates(voucher.packingCratesJson)
        crates.forEachIndexed { idx, c ->
            if (c.grossWtKg < 0.0 || c.netWtKg < 0.0) {
                errors += "Crate ${c.crateNo.ifBlank { "#${idx + 1}" }}: weights cannot be negative."
            }
            if (c.grossWtKg > 0.0 && c.netWtKg > 0.0 && c.grossWtKg + 0.001 < c.netWtKg) {
                errors += "Crate ${c.crateNo.ifBlank { "#${idx + 1}" }}: gross weight cannot be less than net weight."
            }
            if (c.cbm <= 0.0 && (c.grossWtKg > 0.0 || c.netWtKg > 0.0)) {
                warnings += "Crate ${c.crateNo.ifBlank { "#${idx + 1}" }}: CBM volume is zero."
            }
        }

        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    /**
     * Multi-line Invoice-from-DC builder.
     * Blocks CANCELLED or already-invoiced DCs, parses dc.itemsJson via parseSalesLines,
     * matches SO line rates when missing on DC, and never falls back to a hardcoded rate like 1250.
     */
    fun buildInvoiceFromDispatchPlan(
        dc: DispatchRecord,
        salesDocs: List<SalesDocRecord>,
        existingVouchers: List<FinanceVoucherRecord>,
        todayIso: String,
        dueDateIso: String,
        gstType: String = "CGST_SGST",
        defaultGstPercent: Double = 18.0,
        freightAmount: Double = 0.0,
        packingAmount: Double = 0.0,
        tcsPercent: Double = 0.0,
        tdsPercent: Double = 0.0
    ): InvoiceFromDcPlan {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (dc.status.trim().uppercase() == "CANCELLED") {
            return InvoiceFromDcPlan(hardErrors = listOf("Delivery Challan ${dc.dispatchNo} is CANCELLED and cannot be billed."))
        }
        val alreadyBilled = existingVouchers.firstOrNull {
            !isVoucherCancelled(it) &&
                it.voucherType.uppercase() in setOf("SALES_INVOICE", "EXPORT_INVOICE") &&
                (it.refDocNo.trim().equals(dc.dispatchNo.trim(), true) ||
                    (dc.invoiceNo.isNotBlank() && it.voucherNo.trim().equals(dc.invoiceNo.trim(), true)))
        }
        if (alreadyBilled != null) {
            return InvoiceFromDcPlan(hardErrors = listOf("Delivery Challan ${dc.dispatchNo} is already billed under ${alreadyBilled.voucherNo}."))
        }

        val matchingSo = salesDocs.firstOrNull {
            it.docType.equals("SALES_ORDER", true) &&
                dc.soNo.isNotBlank() &&
                it.docNo.trim().equals(dc.soNo.trim(), true)
        }
        val soLines = matchingSo?.let { GvplSalesCatalog.parseSalesLines(it.itemsJson) } ?: emptyList()
        val dcLines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)

        val resolvedLines: MutableList<SalesLineItem> = mutableListOf()
        if (dcLines.isNotEmpty()) {
            dcLines.forEachIndexed { idx, line ->
                val matchedSoLine = soLines.firstOrNull {
                    (line.itemCode.isNotBlank() && it.itemCode.equals(line.itemCode, true)) ||
                        it.itemName.equals(line.itemName, true)
                } ?: soLines.getOrNull(idx)
                val qty = if (line.qty > 0.0) line.qty else 0.0
                val rate = when {
                    line.price > 0.0 -> line.price
                    matchedSoLine != null && matchedSoLine.price > 0.0 -> matchedSoLine.price
                    else -> 0.0
                }
                val gstPct = when {
                    line.gstPercent > 0.0 -> line.gstPercent
                    matchedSoLine != null && matchedSoLine.gstPercent > 0.0 -> matchedSoLine.gstPercent
                    else -> defaultGstPercent
                }
                if (qty <= 0.0) {
                    errors += "Line ${idx + 1} (${line.itemName}): quantity must be greater than zero."
                }
                if (rate <= 0.0) {
                    errors += "Line ${idx + 1} (${line.itemName}): missing unit rate (not found on DC or SO ${dc.soNo.ifBlank { "—" }}). Enter rate manually before billing."
                }
                resolvedLines += line.copy(
                    qty = qty,
                    price = rate,
                    gstPercent = gstPct,
                    hsnCode = line.hsnCode.ifBlank { matchedSoLine?.hsnCode ?: "84818030" },
                    uom = line.uom.ifBlank { matchedSoLine?.uom ?: "NOS" }
                )
            }
        } else {
            val qty = dc.totalQty
            val itemName = dc.productName.trim().ifBlank { soLines.firstOrNull()?.itemName ?: "" }
            if (itemName.isBlank()) {
                errors += "Delivery Challan ${dc.dispatchNo} has no item name or line items."
            }
            if (qty <= 0.0) {
                errors += "Delivery Challan ${dc.dispatchNo} quantity must be greater than zero."
            }
            val matchedSoLine = soLines.firstOrNull {
                itemName.isNotBlank() && it.itemName.equals(itemName, true)
            } ?: soLines.firstOrNull()
            val rate = matchedSoLine?.price ?: 0.0
            if (rate <= 0.0) {
                errors += "Unit rate not found for '${itemName.ifBlank { dc.dispatchNo }}' on linked SO ${dc.soNo.ifBlank { "—" }}. Create invoice manually with verified rate."
            }
            if (errors.isEmpty()) {
                resolvedLines += SalesLineItem(
                    itemName = itemName,
                    itemCode = matchedSoLine?.itemCode ?: "",
                    hsnCode = matchedSoLine?.hsnCode ?: "84818030",
                    uom = matchedSoLine?.uom ?: "NOS",
                    qty = qty,
                    price = rate,
                    gstPercent = matchedSoLine?.gstPercent?.takeIf { it > 0.0 } ?: defaultGstPercent
                )
            }
        }

        if (errors.isNotEmpty()) {
            return InvoiceFromDcPlan(hardErrors = errors, softWarnings = warnings)
        }

        val normGstType = when (matchingSo?.gstType?.uppercase()) {
            "LOCAL" -> "CGST_SGST"
            "INTERSTATE" -> "IGST"
            "WITHOUT_GST" -> "EXEMPT"
            else -> gstType.trim().uppercase().ifBlank { "CGST_SGST" }
        }
        val baseTotals = computeMixedGstVoucherTotals(
            lines = resolvedLines,
            gstType = normGstType,
            freightAmount = freightAmount,
            packingAmount = packingAmount,
            fallbackGstPercent = defaultGstPercent,
            applyRoundOff = false
        )
        val safeTdsPct = if (tdsPercent.isFinite() && tdsPercent > 0.0) tdsPercent else 0.0
        val computedTds = if (safeTdsPct > 0.0) round2(baseTotals.subTotal * safeTdsPct / 100.0) else 0.0
        val totals = computeMixedGstVoucherTotals(
            lines = resolvedLines,
            gstType = normGstType,
            freightAmount = freightAmount,
            packingAmount = packingAmount,
            fallbackGstPercent = defaultGstPercent,
            tcsPercent = tcsPercent,
            tdsAmount = computedTds,
            applyRoundOff = true
        )
        val itemsArr = JSONArray()
        resolvedLines.forEach { ln ->
            itemsArr.put(
                JSONObject()
                    .put("itemCode", ln.itemCode)
                    .put("itemName", ln.itemName)
                    .put("hsnCode", ln.hsnCode)
                    .put("uom", ln.uom)
                    .put("qty", ln.qty)
                    .put("price", ln.price)
                    .put("discPercent", ln.discPercent)
                    .put("gstPercent", ln.gstPercent)
            )
        }
        val fy = currentFinancialYear(todayIso)
        val voucherNo = nextVoucherDocNo("SALES_INVOICE", fy, existingVouchers)
        val voucher = FinanceVoucherRecord(
            voucherType = "SALES_INVOICE",
            voucherNo = voucherNo,
            voucherDate = todayIso,
            dueDate = dueDateIso,
            partyName = dc.customerName.trim(),
            partyGstin = dc.customerGstin.trim().uppercase(),
            partyType = "CUSTOMER",
            gstType = normGstType,
            refDocNo = dc.dispatchNo.trim(),
            soOrPoNo = dc.soNo.trim().ifBlank { dc.prcNo.trim() },
            vehicleNo = dc.vehicleNo.trim(),
            transportName = dc.transportName.trim(),
            itemsJson = itemsArr.toString(),
            subTotal = totals.subTotal,
            freightAmount = totals.freightAmount,
            packingAmount = totals.packingAmount,
            cgstAmount = totals.cgstAmount,
            sgstAmount = totals.sgstAmount,
            igstAmount = totals.igstAmount,
            tcsAmount = totals.tcsAmount,
            tdsAmount = totals.tdsAmount,
            roundOffAmount = totals.roundOffAmount,
            netAmount = totals.netAmount,
            paidAmount = 0.0,
            balanceAmount = totals.netAmount,
            status = "UNPAID",
            remark = "Billed from DC ${dc.dispatchNo}${if (dc.soNo.isNotBlank()) " / SO ${dc.soNo}" else ""}"
        )
        return InvoiceFromDcPlan(voucher = voucher, softWarnings = warnings)
    }

    /**
     * Strictly blocks over-settlement and locked/non-settleable documents.
     */
    fun validateSettlement(
        voucher: FinanceVoucherRecord,
        amount: Double,
        paymentMode: String,
        paymentRef: String
    ): SettlementValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val vType = voucher.voucherType.trim().uppercase()

        if (vType !in SETTLEABLE_TYPES) {
            errors += "Voucher type ${vType.replace('_', ' ')} cannot be settled."
        }
        if (isVoucherCancelled(voucher)) {
            errors += "Voucher ${voucher.voucherNo} is CANCELLED and cannot be settled."
        }
        if (isVoucherPaid(voucher)) {
            errors += "Voucher ${voucher.voucherNo} is already PAID in full."
        }
        val currentBalance = round2((voucher.netAmount - voucher.paidAmount).coerceAtLeast(0.0))
        if (currentBalance <= 0.009) {
            errors += "Voucher ${voucher.voucherNo} has zero pending balance."
        }
        if (!amount.isFinite() || amount <= 0.0) {
            errors += "Settlement amount must be greater than zero."
        } else if (currentBalance > 0.0 && amount > currentBalance + 0.01) {
            errors += "Over-settlement blocked: ₹${"%.2f".format(Locale.US, amount)} exceeds pending balance ₹${"%.2f".format(Locale.US, currentBalance)}."
        }
        if (paymentMode.trim().isEmpty()) {
            errors += "Payment mode is required."
        }
        if (paymentMode.trim().uppercase() in setOf("NEFT", "RTGS", "UPI", "CHEQUE", "DD") && paymentRef.trim().isEmpty()) {
            warnings += "Reference/UTR/Cheque number is recommended for ${paymentMode.trim().uppercase()} settlements."
        }

        if (errors.isNotEmpty()) {
            return SettlementValidationResult(hardErrors = errors, softWarnings = warnings)
        }

        val normAmt = round2(amount)
        val newPaid = round2(voucher.paidAmount + normAmt)
        val newBal = round2((voucher.netAmount - newPaid).coerceAtLeast(0.0))
        val newStatus = if (newBal <= 0.01) "PAID" else "PARTIAL"
        return SettlementValidationResult(
            normalizedAmount = normAmt,
            newPaidAmount = newPaid,
            newBalanceAmount = newBal,
            newStatus = newStatus,
            softWarnings = warnings
        )
    }

    fun validateEInvoiceIrn(
        voucher: FinanceVoucherRecord,
        irnNo: String,
        ackNo: String,
        ackDate: String,
        isAdmin: Boolean = false,
        overrideReason: String = ""
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (isVoucherCancelled(voucher) && !(isAdmin && overrideReason.trim().isNotEmpty())) {
            errors += "Cannot attach IRN to a CANCELLED voucher without Admin override reason."
        }
        if (hasIrn(voucher)) {
            if (!isAdmin) {
                errors += "IRN is already locked on ${voucher.voucherNo}. Admin override required to replace."
            } else if (overrideReason.trim().isEmpty()) {
                errors += "Admin override reason is required to replace existing IRN on ${voucher.voucherNo}."
            }
        }
        val cleanIrn = irnNo.trim()
        if (!isValidIrn(cleanIrn)) {
            errors += "IRN must be a valid 64-character hexadecimal SHA-256 string (currently ${cleanIrn.length} chars)."
        }
        if (ackNo.trim().isEmpty()) {
            errors += "Acknowledgement Number (Ack No) is required."
        }
        if (ackDate.trim().isEmpty() || !isValidDateString(ackDate)) {
            errors += "Valid Acknowledgement Date (YYYY-MM-DD) is required."
        } else if (isValidDateString(voucher.voucherDate) && !isDateAfterOrEqual(ackDate, voucher.voucherDate)) {
            warnings += "Ack Date ($ackDate) is earlier than Voucher Date (${voucher.voucherDate})."
        }

        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    fun validatePdcBankEntry(
        record: BankingComplianceRecord,
        existingRecords: List<BankingComplianceRecord>,
        isEdit: Boolean = false,
        previousRecord: BankingComplianceRecord? = null,
        isAdmin: Boolean = false,
        overrideReason: String = ""
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (isEdit && previousRecord != null && previousRecord.status.equals("BOUNCED", true)) {
            if (!isAdmin) {
                errors += "Bounced cheque ${previousRecord.docNo} is locked. Admin override required to modify or reopen."
            } else if (overrideReason.trim().isEmpty()) {
                errors += "Admin override reason is required to reopen bounced cheque ${previousRecord.docNo}."
            }
        }
        if (record.partyName.trim().isEmpty()) {
            errors += "Party name is required."
        }
        if (record.bankName.trim().isEmpty()) {
            errors += "Bank name is required."
        }
        if (record.chequeNo.trim().isEmpty()) {
            errors += "Cheque / UTR number is required."
        }
        if (record.entryDate.trim().isEmpty() || !isValidDateString(record.entryDate)) {
            errors += "Valid entry date (YYYY-MM-DD) is required."
        }
        if (record.recordType.equals("PDC_CHEQUE", true)) {
            if (record.chequeDate.trim().isEmpty() || !isValidDateString(record.chequeDate)) {
                errors += "Valid cheque date (YYYY-MM-DD) is required."
            }
        }
        if (!record.amount.isFinite() || record.amount <= 0.0) {
            errors += "Amount must be greater than zero."
        }
        val chqClean = record.chequeNo.trim().lowercase()
        val bankClean = record.bankName.trim().lowercase()
        if (chqClean.isNotEmpty() && bankClean.isNotEmpty()) {
            val dup = existingRecords.firstOrNull {
                it.id != record.id &&
                    it.recordType.equals(record.recordType, true) &&
                    it.bankName.trim().lowercase() == bankClean &&
                    it.chequeNo.trim().lowercase() == chqClean
            }
            if (dup != null) {
                errors += "Duplicate cheque/UTR '${record.chequeNo}' already recorded for ${record.bankName} (${dup.docNo})."
            }
        }

        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    fun validateTdsTcsEntry(
        record: BankingComplianceRecord,
        existingRecords: List<BankingComplianceRecord>,
        partyGstin: String = "",
        isEdit: Boolean = false,
        previousRecord: BankingComplianceRecord? = null,
        isAdmin: Boolean = false,
        overrideReason: String = ""
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (isEdit && previousRecord != null && previousRecord.status.equals("FILED", true)) {
            if (!isAdmin) {
                errors += "Filed TDS/TCS entry ${previousRecord.docNo} is locked. Admin override required."
            } else if (overrideReason.trim().isEmpty()) {
                errors += "Admin override reason is required to modify filed entry ${previousRecord.docNo}."
            }
        }
        if (record.partyName.trim().isEmpty()) {
            errors += "Party name is required."
        }
        val (pErr, pWarn) = validatePanField(record.partyPan, partyGstin, required = true)
        errors += pErr
        warnings += pWarn

        val section = record.tdsSection.trim().uppercase()
        if (section.isEmpty() || section !in VALID_TDS_SECTIONS) {
            errors += "Select a valid TDS/TCS section (${VALID_TDS_SECTIONS.joinToString(", ")})."
        }
        if (record.entryDate.trim().isEmpty() || !isValidDateString(record.entryDate)) {
            errors += "Valid entry date (YYYY-MM-DD) is required."
        }
        if (!record.taxableBase.isFinite() || record.taxableBase <= 0.0) {
            errors += "Taxable base amount must be greater than zero."
        }
        if (!record.ratePercent.isFinite() || record.ratePercent <= 0.0 || record.ratePercent > 100.0) {
            errors += "Rate (%) must be greater than 0 and at most 100."
        }
        if (!record.amount.isFinite() || record.amount <= 0.0) {
            errors += "Computed TDS/TCS amount must be greater than zero."
        } else if (record.taxableBase.isFinite() && record.taxableBase > 0.0 &&
            record.ratePercent.isFinite() && record.ratePercent > 0.0
        ) {
            val expectedAmt = round2(record.taxableBase * record.ratePercent / 100.0)
            if (abs(record.amount - expectedAmt) > 1.0) {
                errors += "Entered TDS/TCS amount (₹${"%.2f".format(Locale.US, record.amount)}) does not match ₹${"%.2f".format(Locale.US, expectedAmt)} (${record.ratePercent}% of ₹${"%.2f".format(Locale.US, record.taxableBase)}, ±₹1 rounding allowed)."
            }
        }
        val refClean = record.voucherRefNo.trim().lowercase()
        val partyClean = record.partyName.trim().lowercase()
        if (refClean.isNotEmpty() && section.isNotEmpty() && partyClean.isNotEmpty()) {
            val dup = existingRecords.firstOrNull {
                it.id != record.id &&
                    it.recordType.equals("TDS_ENTRY", true) &&
                    it.tdsSection.trim().uppercase() == section &&
                    it.partyName.trim().lowercase() == partyClean &&
                    it.voucherRefNo.trim().lowercase() == refClean
            }
            if (dup != null) {
                errors += "Duplicate $section entry already exists for ${record.partyName} against '${record.voucherRefNo}' (${dup.docNo})."
            }
        }
        if (record.status.trim().uppercase() in setOf("FILED", "DEPOSITED") && record.challanNo.trim().isEmpty()) {
            errors += "Challan number is required when marking TDS/TCS as ${record.status}."
        }

        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    fun validateFactoryExpense(
        expense: FactoryExpenseRecord,
        existingExpenses: List<FactoryExpenseRecord>
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (expense.expenseDate.trim().isEmpty() || !isValidDateString(expense.expenseDate)) {
            errors += "Valid expense date (YYYY-MM-DD) is required."
        }
        if (expense.category.trim().isEmpty()) {
            errors += "Expense category is required."
        }
        if (expense.vendorName.trim().isEmpty()) {
            errors += "Vendor / payee name is required."
        }
        if (!expense.taxableAmount.isFinite() || expense.taxableAmount <= 0.0) {
            errors += "Taxable amount must be greater than zero."
        }
        if (!isValidGstSlab(expense.gstPercent)) {
            errors += "GST slab ${expense.gstPercent}% is invalid. Use 0%, 5%, 12%, 18%, or 28%."
        }
        if (expense.itcEligible || expense.gstin.trim().isNotEmpty()) {
            val (gErr, gWarn) = validateGstinField(expense.gstin, "Vendor GSTIN", required = expense.itcEligible)
            errors += gErr
            warnings += gWarn
        }
        val refClean = expense.refNo.trim().lowercase()
        val vendorClean = expense.vendorName.trim().lowercase()
        if (refClean.isNotEmpty() && vendorClean.isNotEmpty()) {
            val dup = existingExpenses.firstOrNull {
                it.id != expense.id &&
                    it.vendorName.trim().lowercase() == vendorClean &&
                    it.refNo.trim().lowercase() == refClean
            }
            if (dup != null) {
                errors += "Duplicate expense bill ref '${expense.refNo}' for ${expense.vendorName} (${dup.expenseNo})."
            }
        }
        return AccountsValidationOutcome(errors.distinct(), warnings.distinct())
    }

    fun validateMiracleImportVoucherRow(
        voucher: FinanceVoucherRecord,
        existingVouchers: List<FinanceVoucherRecord>
    ): AccountsValidationOutcome {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (voucher.voucherNo.trim().isEmpty()) {
            errors += "Missing voucher number."
        } else if (existingVouchers.any { it.voucherNo.trim().equals(voucher.voucherNo.trim(), true) }) {
            errors += "Duplicate voucher number '${voucher.voucherNo}'."
        }
        if (voucher.partyName.trim().isEmpty()) {
            errors += "Missing party name."
        }
        if (!voucher.netAmount.isFinite() || voucher.netAmount <= 0.0) {
            errors += "Invalid net amount (${voucher.netAmount})."
        }
        if (voucher.voucherDate.trim().isNotEmpty() && !isValidDateString(voucher.voucherDate)) {
            errors += "Invalid voucher date '${voucher.voucherDate}'."
        }
        if (voucher.partyGstin.trim().isNotEmpty() &&
            !voucher.isExport &&
            !voucher.partyGstin.equals("URP", true)
        ) {
            val (gErr, gWarn) = validateGstinField(voucher.partyGstin, "GSTIN", required = false)
            errors += gErr
            warnings += gWarn
        }
        return AccountsValidationOutcome(errors, warnings)
    }
}
