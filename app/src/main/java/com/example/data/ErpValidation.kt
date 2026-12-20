package com.example.data

import kotlin.math.roundToLong

data class QtyBreakdownCheck(
    val valid: Boolean,
    val sum: Double,
    val remaining: Double,
    val error: String? = null
)

data class PartyTaxDefaults(
    val ledgerGroup: String,
    val tdsApplicable: Boolean,
    val tdsPercent: Double,
    val tcsApplicable: Boolean,
    val tcsPercent: Double
)

object ErpValidation {
    private const val EPS = 0.001

    fun roundQty(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 1000.0).roundToLong() / 1000.0
    }

    /**
     * Validates that inspected breakdown quantities (e.g. OK + Rejected + Short/Missed/Scrap)
     * have no negative values, at least one positive value, and strictly do NOT exceed maxQty.
     */
    fun validateBreakdownWithinLimit(
        parts: List<Pair<String, Double>>,
        maxQty: Double,
        docLabel: String = "Received Qty"
    ): QtyBreakdownCheck {
        for ((label, value) in parts) {
            if (!value.isFinite() || value < 0.0) {
                return QtyBreakdownCheck(
                    valid = false,
                    sum = 0.0,
                    remaining = roundQty(maxQty.coerceAtLeast(0.0)),
                    error = "$label cannot be negative."
                )
            }
        }
        val sum = roundQty(parts.sumOf { it.second })
        val cap = roundQty(maxQty.coerceAtLeast(0.0))
        val remaining = roundQty(cap - sum)

        if (sum <= 0.0) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "Enter at least one quantity greater than 0 (max $cap)."
            )
        }
        if (cap <= 0.0) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "$docLabel is 0 - no pending quantity available."
            )
        }
        if (sum > cap + EPS) {
            return QtyBreakdownCheck(
                valid = false,
                sum = sum,
                remaining = remaining,
                error = "Total entered ($sum) exceeds $docLabel ($cap) by ${roundQty(sum - cap)}. Reduce quantities to $cap or less."
            )
        }
        return QtyBreakdownCheck(valid = true, sum = sum, remaining = remaining, error = null)
    }

    fun validateSingleQtyWithinCap(
        qty: Double,
        maxAllowed: Double,
        fieldLabel: String = "Quantity",
        capLabel: String = "Pending Qty"
    ): String? {
        if (!qty.isFinite() || qty <= 0.0) {
            return "$fieldLabel must be greater than 0."
        }
        val cap = roundQty(maxAllowed.coerceAtLeast(0.0))
        if (qty > cap + EPS) {
            return "$fieldLabel (${roundQty(qty)}) cannot exceed $capLabel ($cap)."
        }
        return null
    }

    fun validateGrnAgainstPo(
        lines: List<Pair<String, Double>>,
        po: PurchaseDocRecord?,
        poLines: List<PurchaseLineItem>
    ): String? {
        if (po == null) return null
        val st = po.status.uppercase()
        if (st == "COMPLETED" || st == "SHORT_CLOSE" || st == "CANCELLED") {
            return "PO ${po.docNo} is already $st and cannot receive more material."
        }
        if (poLines.isEmpty()) {
            val poPend = if (po.pendingQty > 0.0) po.pendingQty else (po.orderQty - po.receiveQty).coerceAtLeast(0.0)
            val totalGrn = roundQty(lines.sumOf { it.second.coerceAtLeast(0.0) })
            if (poPend > 0.0 && totalGrn > poPend + EPS) {
                return "GRN total ($totalGrn) exceeds PO ${po.docNo} pending qty (${roundQty(poPend)})."
            }
            return null
        }
        for ((itemName, qty) in lines) {
            val target = poLines.firstOrNull { it.itemName.trim().equals(itemName.trim(), ignoreCase = true) } ?: continue
            val linePend = (target.qty - target.receiveQty).coerceAtLeast(0.0)
            if (qty > linePend + EPS) {
                return "GRN qty (${roundQty(qty)}) for \"$itemName\" exceeds PO pending qty (${roundQty(linePend)})."
            }
        }
        return null
    }

    fun validateDeliveryChallanAgainstSo(
        dcLines: List<Pair<String, Double>>,
        so: SalesDocRecord?,
        soLines: List<SalesLineItem>,
        alreadyDispatchedByItem: Map<String, Double>
    ): String? {
        if (so == null) return null
        if (soLines.isEmpty()) {
            val prevTotal = alreadyDispatchedByItem.values.sum()
            val dcTotal = roundQty(dcLines.sumOf { it.second.coerceAtLeast(0.0) })
            if (dcTotal <= 0.0) return "Dispatch quantity must be greater than 0."
            val soQty = soLines.sumOf { it.qty }
            if (soQty > 0.0 && dcTotal > (soQty - prevTotal).coerceAtLeast(0.0) + EPS) {
                return "Dispatch qty ($dcTotal) exceeds SO remaining qty (${roundQty((soQty - prevTotal).coerceAtLeast(0.0))})."
            }
            return null
        }
        for ((itemName, qty) in dcLines) {
            val key = itemName.trim().lowercase()
            val soLine = soLines.firstOrNull { it.itemName.trim().lowercase() == key } ?: continue
            val prev = (alreadyDispatchedByItem[key] ?: 0.0).coerceAtLeast(0.0)
            val remaining = roundQty((soLine.qty - prev).coerceAtLeast(0.0))
            if (qty > remaining + EPS) {
                return "Dispatch qty (${roundQty(qty)}) for \"$itemName\" exceeds remaining SO qty ($remaining)."
            }
        }
        return null
    }

    fun computeAlreadyDispatchedForSo(
        soNo: String,
        existingDispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): Map<String, Double> {
        if (soNo.isBlank()) return emptyMap()
        val acc = mutableMapOf<String, Double>()
        existingDispatches.forEach { d ->
            if (d.id == excludeDispatchId) return@forEach
            if (!d.soNo.equals(soNo.trim(), ignoreCase = true)) return@forEach
            if (d.status.equals("CANCELLED", ignoreCase = true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "DELIVERY_CHALLAN") return@forEach
            val lines = GvplSalesCatalog.parseSalesLines(d.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val k = ln.itemName.trim().lowercase()
                    if (k.isNotBlank() && ln.qty > 0.0) {
                        acc[k] = roundQty((acc[k] ?: 0.0) + ln.qty)
                    }
                }
            } else if (d.productName.isNotBlank() && d.totalQty > 0.0) {
                val k = d.productName.trim().lowercase()
                acc[k] = roundQty((acc[k] ?: 0.0) + d.totalQty)
            }
        }
        return acc
    }

    fun defaultLedgerGroupForPartyType(partyType: String): String {
        val t = partyType.trim().uppercase()
        return if (t == "CUSTOMER" || t == "LEAD") "Sundry Debtors" else "Sundry Creditors"
    }

    fun resolvePartyTaxDefaults(party: PartyRecord?): PartyTaxDefaults {
        val ledgerGroup = party?.ledgerGroup?.trim()?.takeIf { it.isNotBlank() }
            ?: defaultLedgerGroupForPartyType(party?.partyType.orEmpty())
        val tdsApplicable = party?.tdsApplicable == true
        val tdsPercent = if (tdsApplicable) (party?.tdsPercent ?: 0.0).coerceIn(0.0, 100.0) else 0.0
        val tcsApplicable = party?.tcsApplicable == true
        val tcsPercent = if (tcsApplicable) (party?.tcsPercent ?: 0.0).coerceIn(0.0, 100.0) else 0.0
        return PartyTaxDefaults(
            ledgerGroup = ledgerGroup,
            tdsApplicable = tdsApplicable,
            tdsPercent = tdsPercent,
            tcsApplicable = tcsApplicable,
            tcsPercent = tcsPercent
        )
    }

    fun sanitizeRegistrationType(reg: String): String = when (reg.trim()) {
        "Registerd", "registerd" -> "Registered"
        "Un-Registerd", "Un-registerd", "un-registerd" -> "Un-Registered"
        "" -> "Registered"
        else -> reg.trim()
    }
}
