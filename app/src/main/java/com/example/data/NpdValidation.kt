package com.example.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class NpdQueueBucket {
    PENDING,
    ACCEPTED,
    REJECTED,
    CANCELLED
}

data class NpdRbacCapabilities(
    val isAdmin: Boolean,
    val canApproveNpd: Boolean,
    val canModifyNpd: Boolean,
    val canWriteSales: Boolean,
    val canWriteProduction: Boolean,
    val canWritePurchase: Boolean
) {
    val canDecideNpd: Boolean get() = isAdmin || canApproveNpd || canModifyNpd
    val canReopenOrOverride: Boolean get() = isAdmin
    val canManageNfReasons: Boolean get() = canDecideNpd
    val canPromoteItems: Boolean get() = canDecideNpd
}

data class NpdValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class NpdEnquiryLinks(
    val quotations: List<SalesDocRecord> = emptyList(),
    val activeQuotation: SalesDocRecord? = null,
    val samplePrcs: List<PrcRecord> = emptyList(),
    val activeSamplePrcs: List<PrcRecord> = emptyList(),
    val indents: List<PurchaseDocRecord> = emptyList(),
    val activeIndents: List<PurchaseDocRecord> = emptyList()
)

object NpdValidation {
    val DEFAULT_NF_REASONS = listOf(
        "NF - 001 — Manufacturing facility not available.",
        "NF - 002 — Critical Parts",
        "NF - 003 — Customer's stringent requirement",
        "NF - 004 — Not suitable for our machines."
    )

    val ACTIVE_PRC_STATUSES = setOf("PLANNING", "IN_PROGRESS", "ON_HOLD")
    val CLOSED_ENQUIRY_STATUSES = setOf("CANCELLED", "COMPLETED", "SHORT_CLOSED")
    val CLOSED_INDENT_STATUSES = setOf("CANCELLED", "REJECTED", "CLOSED", "COMPLETED")
    private val VALID_LINE_FEASIBILITY = setOf("PENDING", "FEASIBLE", "NOT_FEASIBLE")

    fun normKey(value: String?): String = value.orEmpty().trim().lowercase(Locale.US)

    fun escapeHtml(raw: Any?): String = raw?.toString().orEmpty()
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    fun formatQty(value: Double): String {
        if (!value.isFinite()) return "0"
        val rounded = (value * 1000.0).roundToLong() / 1000.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.0005) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canApproveNpd: Boolean,
        canModifyNpd: Boolean,
        canWriteSales: Boolean,
        canWriteProduction: Boolean,
        canWritePurchase: Boolean
    ): NpdRbacCapabilities = NpdRbacCapabilities(
        isAdmin = isAdmin,
        canApproveNpd = isAdmin || canApproveNpd,
        canModifyNpd = isAdmin || canModifyNpd,
        canWriteSales = isAdmin || canWriteSales,
        canWriteProduction = isAdmin || canWriteProduction,
        canWritePurchase = isAdmin || canWritePurchase
    )

    fun isCancelledEnquiry(enquiry: SalesDocRecord): Boolean =
        enquiry.status.trim().uppercase(Locale.US) == "CANCELLED"

    fun isClosedLockedEnquiry(enquiry: SalesDocRecord): Boolean =
        enquiry.status.trim().uppercase(Locale.US) in CLOSED_ENQUIRY_STATUSES

    fun classifyEnquiryQueue(enquiry: SalesDocRecord): NpdQueueBucket {
        val status = enquiry.status.trim().uppercase(Locale.US)
        val feas = enquiry.feasibleStatus.trim().ifBlank { "PENDING" }.uppercase(Locale.US)
        return when {
            status == "CANCELLED" -> NpdQueueBucket.CANCELLED
            feas == "NOT_FEASIBLE" || status == "REGRETTED" -> NpdQueueBucket.REJECTED
            feas == "FEASIBLE" -> NpdQueueBucket.ACCEPTED
            else -> NpdQueueBucket.PENDING
        }
    }

    fun nextNfReasonCode(configMasters: List<ConfigMasterRecord>): String {
        val nfRecords = configMasters.filter { it.masterType == "NON_FEASIBILITY_REASON" }
        var maxSeq = if (nfRecords.isNotEmpty()) 0 else DEFAULT_NF_REASONS.size
        val seqRegex = Regex("(\\d+)\\s*$")
        nfRecords.forEach { rec ->
            val seq = seqRegex.find(rec.code.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (seq != null && seq > maxSeq) maxSeq = seq
        }
        return "NF - ${String.format(Locale.US, "%03d", maxSeq + 1)}"
    }

    fun validateNfReasonSave(
        code: String,
        name: String,
        configMasters: List<ConfigMasterRecord>,
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        if (!rbac.canManageNfReasons) {
            errors += "Access denied: NPD Approve or Modify permission required to add Non-Feasibility reasons."
        }
        val cleanName = name.trim()
        val cleanCode = code.trim().ifBlank { nextNfReasonCode(configMasters) }
        if (cleanName.isBlank()) {
            errors += "Reason description is required."
        }
        if (cleanCode.isBlank()) {
            errors += "Reason code is required."
        }
        val active = configMasters.filter {
            it.masterType == "NON_FEASIBILITY_REASON" && !it.status.equals("INACTIVE", true)
        }
        if (active.any { normKey(it.code) == normKey(cleanCode) }) {
            errors += "Non-Feasibility reason code \"$cleanCode\" already exists."
        }
        if (cleanName.isNotBlank() && active.any { normKey(it.name) == normKey(cleanName) }) {
            errors += "Non-Feasibility reason \"$cleanName\" already exists."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun findMatchingNewEnquiryItems(
        lines: List<SalesLineItem>,
        items: List<ItemRecord>
    ): List<ItemRecord> {
        val seenIds = mutableSetOf<String>()
        val result = mutableListOf<ItemRecord>()
        lines.forEach { ln ->
            val matched = (ln.itemId.takeIf { it.isNotBlank() }?.let { id -> items.firstOrNull { it.id == id } })
                ?: (ln.itemName.takeIf { it.isNotBlank() }?.let { nm -> items.firstOrNull { normKey(it.itemName) == normKey(nm) } })
            if (matched != null &&
                matched.enquiryStatus.equals("NEW_ENQUIRY", true) &&
                seenIds.add(matched.id)
            ) {
                result += matched
            }
        }
        return result
    }

    fun findEnquiryLinkedDocs(
        enquiry: SalesDocRecord,
        salesDocs: List<SalesDocRecord>,
        prcs: List<PrcRecord>,
        purchaseDocs: List<PurchaseDocRecord>
    ): NpdEnquiryLinks {
        val enqId = enquiry.id.trim()
        val enqNoKey = normKey(enquiry.docNo)

        val quotations = salesDocs.filter { d ->
            if (!d.docType.equals("QUOTATION", true)) return@filter false
            if (enqId.isNotBlank() && d.sourceDocId.trim() == enqId) return@filter true
            enqNoKey.isNotBlank() && d.sourceDocId.isBlank() && normKey(d.sourceDocNo) == enqNoKey
        }
        val activeQuotation = quotations.firstOrNull {
            val st = it.status.trim().uppercase(Locale.US)
            st != "CANCELLED" && st != "REGRETTED"
        }

        val samplePrcs = prcs.filter { p ->
            if (enqNoKey.isBlank()) return@filter false
            val isNpdRoute = p.mfgRoute.equals("NPD", true)
            val soMatch = normKey(p.soNo) == enqNoKey
            val remarkMatch = p.remark.lowercase(Locale.US).contains(enqNoKey)
            (isNpdRoute && (soMatch || remarkMatch)) || soMatch
        }
        val activeSamplePrcs = samplePrcs.filter { it.status.trim().uppercase(Locale.US) in ACTIVE_PRC_STATUSES }

        val indents = purchaseDocs.filter { pd ->
            if (!pd.docType.equals("INDENT", true) || enqNoKey.isBlank()) return@filter false
            normKey(pd.quotNo) == enqNoKey || pd.remark.lowercase(Locale.US).contains(enqNoKey)
        }
        val activeIndents = indents.filter { it.status.trim().uppercase(Locale.US) !in CLOSED_INDENT_STATUSES }

        return NpdEnquiryLinks(
            quotations = quotations,
            activeQuotation = activeQuotation,
            samplePrcs = samplePrcs,
            activeSamplePrcs = activeSamplePrcs,
            indents = indents,
            activeIndents = activeIndents
        )
    }

    fun validateLineFeasibility(lines: List<SalesLineItem>): NpdValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var feasibleCount = 0
        var notFeasibleCount = 0

        lines.forEachIndexed { idx, ln ->
            val label = "Line ${idx + 1}${if (ln.itemName.isNotBlank()) " (${ln.itemName})" else ""}"
            if (!ln.qty.isFinite() || ln.qty <= 0.0) {
                errors += "$label: Quantity must be greater than 0."
            }
            if (!ln.toolCost.isFinite() || ln.toolCost < 0.0) {
                errors += "$label: Tooling cost cannot be negative."
            }
            if (!ln.estLeadTimeDays.isFinite() || ln.estLeadTimeDays < 0.0) {
                errors += "$label: Estimated lead time cannot be negative."
            }
            val st = ln.feasibilityStatus.trim().ifBlank { "PENDING" }.uppercase(Locale.US)
            if (st !in VALID_LINE_FEASIBILITY) {
                errors += "$label: Invalid feasibility status \"${ln.feasibilityStatus}\"."
            } else if (st == "FEASIBLE") {
                feasibleCount++
            } else if (st == "NOT_FEASIBLE") {
                notFeasibleCount++
            }
        }

        if (lines.isNotEmpty() && notFeasibleCount > 0 && feasibleCount > 0) {
            warnings += "Partial feasibility: $feasibleCount line(s) Feasible and $notFeasibleCount line(s) Not Feasible."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateApproveDecision(
        enquiry: SalesDocRecord,
        lines: List<SalesLineItem>,
        targetDate: String = "",
        estLeadTimeDays: Double = 0.0,
        overrideReason: String = "",
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!rbac.canDecideNpd) {
            errors += "Access denied: NPD Approve or Modify permission required to mark enquiries feasible."
        }
        if (isClosedLockedEnquiry(enquiry)) {
            if (!rbac.canReopenOrOverride) {
                errors += "Enquiry ${enquiry.docNo} is ${enquiry.status.replace('_', ' ')} and locked. Only Admin can override."
            } else if (overrideReason.trim().length < 3) {
                errors += "Admin override reason (min 3 characters) is required for closed Enquiry ${enquiry.docNo}."
            }
        }
        if (targetDate.trim().isNotBlank() && GvplSalesCatalog.parseAnyDate(targetDate.trim()) == null) {
            errors += "Invalid target completion date \"$targetDate\"."
        }
        if (!estLeadTimeDays.isFinite() || estLeadTimeDays < 0.0) {
            errors += "Estimated overall lead time cannot be negative."
        }

        val lineRes = validateLineFeasibility(lines)
        errors += lineRes.errors
        warnings += lineRes.warnings

        if (lines.isNotEmpty()) {
            val anyFeasible = lines.any { it.feasibilityStatus.trim().equals("FEASIBLE", true) }
            val allNotFeasible = lines.all { it.feasibilityStatus.trim().equals("NOT_FEASIBLE", true) }
            if (allNotFeasible && !anyFeasible) {
                errors += "All enquiry lines are marked NOT FEASIBLE. Use Reject instead, or mark at least one line FEASIBLE."
            }
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateRejectDecision(
        enquiry: SalesDocRecord,
        reason: String,
        salesDocs: List<SalesDocRecord>,
        prcs: List<PrcRecord>,
        overrideReason: String = "",
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!rbac.canDecideNpd) {
            errors += "Access denied: NPD Approve or Modify permission required to reject enquiries."
        }
        if (reason.trim().isBlank()) {
            errors += "Please select or enter a Non-Feasibility reason."
        }
        if (isClosedLockedEnquiry(enquiry)) {
            if (!rbac.canReopenOrOverride) {
                errors += "Enquiry ${enquiry.docNo} is ${enquiry.status.replace('_', ' ')} and locked. Only Admin can override."
            } else if (overrideReason.trim().length < 3) {
                errors += "Admin override reason (min 3 characters) is required for closed Enquiry ${enquiry.docNo}."
            }
        }

        val links = findEnquiryLinkedDocs(enquiry, salesDocs, prcs, emptyList())
        val blockers = mutableListOf<String>()
        links.activeQuotation?.let { blockers += "Quotation ${it.docNo}" }
        if (links.activeSamplePrcs.isNotEmpty()) {
            blockers += "Sample PRC ${links.activeSamplePrcs.joinToString(", ") { it.prcNo }}"
        }
        if (blockers.isNotEmpty()) {
            val joined = blockers.joinToString("; ")
            if (!rbac.canReopenOrOverride) {
                errors += "Cannot reject ${enquiry.docNo}: active downstream document(s) exist ($joined). Admin override required."
            } else if (overrideReason.trim().length < 3) {
                errors += "Active downstream document(s) exist ($joined). Enter Admin override reason (min 3 characters)."
            } else {
                warnings += "Overriding active downstream link(s): $joined."
            }
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateReopenDecision(
        enquiry: SalesDocRecord,
        reopenReason: String,
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        if (!rbac.canReopenOrOverride) {
            errors += "Only Admin can reopen rejected, accepted, or closed NPD enquiries."
        }
        if (reopenReason.trim().length < 3) {
            errors += "Reopen reason (minimum 3 characters) is required."
        }
        if (classifyEnquiryQueue(enquiry) == NpdQueueBucket.PENDING && !isClosedLockedEnquiry(enquiry)) {
            errors += "Enquiry ${enquiry.docNo} is already Pending NPD review."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateQuotationHandoff(
        enquiry: SalesDocRecord,
        salesDocs: List<SalesDocRecord>,
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        if (!rbac.canWriteSales) {
            errors += "Access denied: Sales Write permission required to raise a Quotation."
        }
        when (classifyEnquiryQueue(enquiry)) {
            NpdQueueBucket.CANCELLED -> errors += "Cannot raise Quotation: Enquiry ${enquiry.docNo} is CANCELLED."
            NpdQueueBucket.REJECTED -> errors += "Cannot raise Quotation: Enquiry ${enquiry.docNo} is marked NOT FEASIBLE / REGRETTED."
            else -> Unit
        }
        val links = findEnquiryLinkedDocs(enquiry, salesDocs, emptyList(), emptyList())
        links.activeQuotation?.let {
            errors += "Duplicate Quotation blocked: ${enquiry.docNo} already has Quotation ${it.docNo}."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateSamplePrcHandoff(
        enquiry: SalesDocRecord,
        itemName: String,
        qty: Double,
        prcs: List<PrcRecord>,
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        if (!rbac.canWriteProduction) {
            errors += "Access denied: Production Write permission required to raise a Sample PRC."
        }
        when (classifyEnquiryQueue(enquiry)) {
            NpdQueueBucket.CANCELLED -> errors += "Cannot raise Sample PRC: Enquiry ${enquiry.docNo} is CANCELLED."
            NpdQueueBucket.REJECTED -> errors += "Cannot raise Sample PRC: Enquiry ${enquiry.docNo} is NOT FEASIBLE / REGRETTED."
            else -> Unit
        }
        val cleanItem = itemName.trim()
        if (cleanItem.isBlank()) {
            errors += "Select an enquiry line item for the Sample PRC."
        }
        if (!qty.isFinite() || qty <= 0.0) {
            errors += "Sample PRC quantity must be greater than 0."
        }
        val enqNoKey = normKey(enquiry.docNo)
        val itemKey = normKey(cleanItem)
        val dup = prcs.firstOrNull { p ->
            p.status.trim().uppercase(Locale.US) in ACTIVE_PRC_STATUSES &&
                normKey(p.soNo) == enqNoKey &&
                normKey(p.productName) == itemKey
        }
        if (dup != null) {
            errors += "Duplicate Sample PRC blocked: open PRC ${dup.prcNo} (${dup.status}) already exists for \"$cleanItem\"."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateIndentHandoff(
        enquiry: SalesDocRecord,
        itemName: String,
        qty: Double,
        purchaseDocs: List<PurchaseDocRecord>,
        rbac: NpdRbacCapabilities
    ): NpdValidationResult {
        val errors = mutableListOf<String>()
        if (!rbac.canWritePurchase) {
            errors += "Access denied: Purchase Write permission required to raise a Purchase Indent."
        }
        when (classifyEnquiryQueue(enquiry)) {
            NpdQueueBucket.CANCELLED -> errors += "Cannot raise Purchase Indent: Enquiry ${enquiry.docNo} is CANCELLED."
            NpdQueueBucket.REJECTED -> errors += "Cannot raise Purchase Indent: Enquiry ${enquiry.docNo} is NOT FEASIBLE / REGRETTED."
            else -> Unit
        }
        val cleanItem = itemName.trim()
        if (cleanItem.isBlank()) {
            errors += "Select an enquiry line item for the Purchase Indent."
        }
        if (!qty.isFinite() || qty <= 0.0) {
            errors += "Purchase Indent quantity must be greater than 0."
        }
        val enqNoKey = normKey(enquiry.docNo)
        val itemKey = normKey(cleanItem)
        val dup = purchaseDocs.firstOrNull { pd ->
            if (!pd.docType.equals("INDENT", true)) return@firstOrNull false
            if (pd.status.trim().uppercase(Locale.US) in CLOSED_INDENT_STATUSES) return@firstOrNull false
            val refsEnq = normKey(pd.quotNo) == enqNoKey || pd.remark.lowercase(Locale.US).contains(enqNoKey)
            if (!refsEnq) return@firstOrNull false
            normKey(pd.itemName) == itemKey ||
                pd.lineItemsText.lowercase(Locale.US).contains(itemKey) ||
                pd.remark.lowercase(Locale.US).contains(itemKey)
        }
        if (dup != null) {
            errors += "Duplicate Purchase Indent blocked: open Indent ${dup.docNo} (${dup.status}) already exists for \"$cleanItem\"."
        }
        return NpdValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun extractEnquiryRefsForItem(item: ItemRecord, enquiries: List<SalesDocRecord>): List<SalesDocRecord> {
        val itemId = item.id.trim()
        val itemNameKey = normKey(item.itemName)
        return enquiries.filter { se ->
            GvplSalesCatalog.parseSalesLines(se.itemsJson).any { ln ->
                (itemId.isNotBlank() && ln.itemId == itemId) ||
                    (itemNameKey.isNotBlank() && normKey(ln.itemName) == itemNameKey)
            }
        }
    }
}
