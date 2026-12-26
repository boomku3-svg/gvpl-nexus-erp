package com.example.data

import java.util.Locale
import kotlin.math.roundToLong

data class SalesRbacCapabilities(
    val isAdmin: Boolean,
    val canWriteSales: Boolean,
    val canModifySales: Boolean,
    val canDeleteSales: Boolean,
    val canModifyNpd: Boolean,
    val canWritePurchase: Boolean,
    val canWriteProduction: Boolean,
    val canOverrideClosed: Boolean
)

data class SalesValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

enum class SalesDueStatus {
    OVERDUE,
    DUE_TODAY,
    UPCOMING,
    NONE
}

object SalesValidation {
    const val EPS = 0.001

    private val CLOSED_SALES_DOC_STATUSES = setOf("COMPLETED", "SHORT_CLOSED", "CANCELLED", "CLOSED", "REGRETTED")
    private val CLOSED_PACKING_STATUSES = setOf("COMPLETED", "DISPATCHED", "CANCELLED", "CLOSED")
    private val CLOSED_CHALLAN_STATUSES = setOf("DISPATCHED", "DELIVERED", "COMPLETED", "CANCELLED", "CLOSED")
    private val CLOSED_CRM_STATUSES = setOf("WON", "LOST", "CLOSED", "EXPIRED")

    fun normKey(v: String?): String = v.orEmpty().trim().lowercase(Locale.US)

    fun roundQty(v: Double): Double {
        if (!v.isFinite()) return 0.0
        return (v * 1000.0).roundToLong() / 1000.0
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canWriteSales: Boolean,
        canModifySales: Boolean,
        canDeleteSales: Boolean,
        canModifyNpd: Boolean = false,
        canWritePurchase: Boolean = false,
        canWriteProduction: Boolean = false
    ): SalesRbacCapabilities = SalesRbacCapabilities(
        isAdmin = isAdmin,
        canWriteSales = isAdmin || canWriteSales,
        canModifySales = isAdmin || canModifySales,
        canDeleteSales = isAdmin || canDeleteSales,
        canModifyNpd = isAdmin || canModifyNpd,
        canWritePurchase = isAdmin || canWritePurchase,
        canWriteProduction = isAdmin || canWriteProduction,
        canOverrideClosed = isAdmin
    )

    fun isClosedSalesDocStatus(status: String?): Boolean =
        status.orEmpty().trim().uppercase(Locale.US) in CLOSED_SALES_DOC_STATUSES

    fun isClosedDispatchStatus(recordType: String, status: String?): Boolean {
        val st = status.orEmpty().trim().uppercase(Locale.US)
        return if (recordType.equals("PACKING", ignoreCase = true)) {
            st in CLOSED_PACKING_STATUSES
        } else {
            st in CLOSED_CHALLAN_STATUSES
        }
    }

    fun isClosedCrmStatus(status: String?): Boolean =
        status.orEmpty().trim().uppercase(Locale.US) in CLOSED_CRM_STATUSES

    fun computeSalesDueStatus(dueDays: Int?, pendingQty: Double): SalesDueStatus {
        if (pendingQty <= EPS || dueDays == null) return SalesDueStatus.NONE
        return when {
            dueDays < 0 -> SalesDueStatus.OVERDUE
            dueDays == 0 -> SalesDueStatus.DUE_TODAY
            else -> SalesDueStatus.UPCOMING
        }
    }

    fun nextCrmDocNo(
        recordType: String,
        fyShort: String,
        existing: List<CrmServiceRecord>
    ): String {
        val prefix = if (recordType.equals("WARRANTY_SERVICE", true)) "WRN" else "CRM"
        val base = "$prefix/$fyShort/"
        val maxSeq = existing.mapNotNull { rec ->
            val raw = rec.docNo.trim()
            if (!raw.startsWith("$prefix/", ignoreCase = true)) return@mapNotNull null
            if (raw.startsWith(base, ignoreCase = true)) {
                raw.substringAfterLast("/").toIntOrNull()
            } else {
                Regex("(\\d+)$").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }
        }.maxOrNull() ?: 0
        return "$base${String.format(Locale.US, "%03d", maxSeq + 1)}"
    }

    fun validateSalesLines(
        lines: List<SalesLineItem>,
        docType: String
    ): List<String> {
        val errors = mutableListOf<String>()
        if (lines.isEmpty()) {
            errors += "Add at least one line item."
            return errors
        }
        val normalizedType = docType.trim().uppercase(Locale.US)
        val allowZeroRate = normalizedType == "ENQUIRY"
        lines.forEachIndexed { idx, line ->
            val label = "Line ${idx + 1}${if (line.itemName.isNotBlank()) " (${line.itemName.trim()})" else ""}"
            if (line.itemName.isBlank()) {
                errors += "$label: Item Name is required."
            }
            if (!line.qty.isFinite() || line.qty <= 0.0) {
                errors += "$label: Quantity must be greater than 0."
            }
            if (!line.price.isFinite() || line.price < 0.0) {
                errors += "$label: Rate cannot be negative."
            } else if (!allowZeroRate && line.price <= 0.0) {
                errors += "$label: Rate must be greater than 0 for ${normalizedType.replace('_', ' ')}."
            }
            if (!line.toolCost.isFinite() || line.toolCost < 0.0) {
                errors += "$label: Tool cost cannot be negative."
            }
            if (!line.discPercent.isFinite() || line.discPercent < 0.0 || line.discPercent > 100.0) {
                errors += "$label: Discount % must be between 0 and 100."
            }
            if (!line.gstPercent.isFinite() || line.gstPercent < 0.0 || line.gstPercent > 28.0) {
                errors += "$label: GST % must be between 0 and 28."
            }
            if (line.deliveryDate.isNotBlank() && GvplSalesCatalog.parseAnyDate(line.deliveryDate) == null) {
                errors += "$label: Invalid delivery date \"${line.deliveryDate}\"."
            }
        }
        return errors
    }

    fun validateSalesDocSave(
        doc: SalesDocRecord,
        lines: List<SalesLineItem>,
        existingDocs: List<SalesDocRecord>,
        previousDoc: SalesDocRecord? = null,
        rbac: SalesRbacCapabilities? = null
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val isEdit = doc.id.isNotBlank()
        val docType = doc.docType.trim().uppercase(Locale.US)
        val docLabel = docType.replace('_', ' ')

        if (rbac != null) {
            if (!isEdit && !rbac.canWriteSales) {
                errors += "Access denied: Sales Write permission required to create $docLabel."
            }
            val npdEnquiryModify = isEdit && docType == "ENQUIRY" && rbac.canModifyNpd
            if (isEdit && !rbac.canModifySales && !npdEnquiryModify) {
                errors += "Access denied: Sales Modify permission required to edit $docLabel."
            }
            if (isEdit && previousDoc != null && isClosedSalesDocStatus(previousDoc.status) && !rbac.canOverrideClosed) {
                errors += "$docLabel ${previousDoc.docNo} is ${previousDoc.status.replace('_', ' ')} and locked. Only Admin can edit or reopen closed documents."
            }
        }

        if (doc.customerName.trim().isBlank()) {
            errors += "Customer is required."
        }
        val docDateStr = doc.docDate.trim()
        val docDate = if (docDateStr.isBlank()) null else GvplSalesCatalog.parseAnyDate(docDateStr)
        if (docDateStr.isBlank()) {
            errors += "Document Date is required."
        } else if (docDate == null) {
            errors += "Invalid Document Date \"$docDateStr\"."
        }
        val deliveryDateStr = doc.deliveryDate.trim()
        if (deliveryDateStr.isNotBlank()) {
            val delDate = GvplSalesCatalog.parseAnyDate(deliveryDateStr)
            if (delDate == null) {
                errors += "Invalid Delivery Date \"$deliveryDateStr\"."
            } else if (docDate != null && delDate.before(docDate)) {
                errors += "Delivery Date ($deliveryDateStr) cannot be before Document Date ($docDateStr)."
            }
        }
        if (doc.refDate.trim().isNotBlank() && GvplSalesCatalog.parseAnyDate(doc.refDate) == null) {
            errors += "Invalid Reference Date \"${doc.refDate}\"."
        }
        if (!doc.freightAmount.isFinite() || doc.freightAmount < 0.0) {
            errors += "Freight Amount cannot be negative."
        }
        if (!doc.packingAmount.isFinite() || doc.packingAmount < 0.0) {
            errors += "Packing Amount cannot be negative."
        }

        val docNo = doc.docNo.trim()
        val revNo = doc.revNo.trim().ifBlank { "00" }
        if (docNo.isNotBlank()) {
            val dup = existingDocs.firstOrNull { ex ->
                if (ex.id == doc.id) return@firstOrNull false
                if (!ex.docType.equals(docType, true)) return@firstOrNull false
                if (!normKey(ex.docNo).equals(normKey(docNo))) return@firstOrNull false
                if (docType == "QUOTATION") {
                    normKey(ex.revNo.ifBlank { "00" }) == normKey(revNo)
                } else {
                    true
                }
            }
            if (dup != null) {
                errors += if (docType == "QUOTATION") {
                    "Duplicate Quotation \"$docNo\" Rev \"$revNo\" already exists."
                } else {
                    "Duplicate $docLabel number \"$docNo\" already exists."
                }
            }
        }

        // Block duplicate conversions from the same source enquiry / quotation
        val srcId = doc.sourceDocId.trim()
        val srcNo = doc.sourceDocNo.trim()
        val normSrcNo = normKey(srcNo)
        if (!isEdit && ((docType == "QUOTATION" && srcId.isNotBlank()) ||
                (docType == "SALES_ORDER" && (srcId.isNotBlank() || normSrcNo.isNotBlank())))
        ) {
            val existingDownstream = existingDocs.firstOrNull { ex ->
                val sameId = srcId.isNotBlank() && ex.sourceDocId.trim() == srcId
                val sameSourceQuotationNo = docType == "SALES_ORDER" &&
                    normSrcNo.isNotBlank() &&
                    normKey(ex.sourceDocNo) == normSrcNo
                ex.id != doc.id &&
                    ex.docType.equals(docType, true) &&
                    !ex.status.equals("CANCELLED", true) &&
                    !ex.status.equals("REGRETTED", true) &&
                    !(docType == "QUOTATION" && docNo.isNotBlank() && normKey(ex.docNo) == normKey(docNo)) &&
                    (sameId || sameSourceQuotationNo)
            }
            if (existingDownstream != null) {
                val srcLabel = if (docType == "QUOTATION") "Enquiry" else "Quotation"
                errors += "Duplicate conversion blocked: $srcLabel ${doc.sourceDocNo.ifBlank { srcId }} already converted to ${existingDownstream.docNo}."
            }
        }

        // Check if quotation revision is being used for an SO without approval
        if (docType == "SALES_ORDER" && !isEdit && srcId.isNotBlank()) {
            val srcQuote = existingDocs.firstOrNull { it.id == srcId && it.docType.equals("QUOTATION", true) }
            if (srcQuote != null && srcQuote.status.equals("CANCELLED", true)) {
                errors += "Cannot convert cancelled Quotation ${srcQuote.docNo} to a Sales Order."
            }
        }

        val lineErrors = validateSalesLines(lines, docType)
        errors += lineErrors

        // Line-level delivery date vs document date check
        if (docDate != null) {
            lines.forEachIndexed { idx, line ->
                val lDel = GvplSalesCatalog.parseAnyDate(line.deliveryDate)
                if (lDel != null && lDel.before(docDate)) {
                    errors += "Line ${idx + 1} (${line.itemName.trim()}): Delivery date (${line.deliveryDate}) cannot be before Document Date ($docDateStr)."
                }
            }
        }

        return SalesValidationResult(valid = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun validateConversionEligibility(
        sourceDoc: SalesDocRecord,
        targetDocType: String,
        existingDocs: List<SalesDocRecord>
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val target = targetDocType.trim().uppercase(Locale.US)
        if (sourceDoc.status.equals("CANCELLED", true) || sourceDoc.status.equals("REGRETTED", true)) {
            errors += "Cannot convert ${sourceDoc.docNo} because status is ${sourceDoc.status.replace('_', ' ')}."
        }
        if (target == "QUOTATION" && sourceDoc.feasibleStatus.equals("NOT_FEASIBLE", true)) {
            errors += "Cannot convert Enquiry ${sourceDoc.docNo}: feasibility is marked NOT FEASIBLE."
        }
        val normSourceNo = normKey(sourceDoc.docNo)
        val dup = existingDocs.firstOrNull { ex ->
            val sameId = sourceDoc.id.isNotBlank() && ex.sourceDocId.trim() == sourceDoc.id.trim()
            val sameSourceQuotationNo = target == "SALES_ORDER" &&
                normSourceNo.isNotBlank() &&
                normKey(ex.sourceDocNo) == normSourceNo
            ex.docType.equals(target, true) &&
                !ex.status.equals("CANCELLED", true) &&
                !ex.status.equals("REGRETTED", true) &&
                (sameId || sameSourceQuotationNo)
        }
        if (dup != null) {
            errors += "${sourceDoc.docNo} was already converted to ${dup.docNo}."
        }
        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateSalesDocDelete(
        doc: SalesDocRecord,
        existingDocs: List<SalesDocRecord>,
        dispatches: List<DispatchRecord>,
        prcs: List<PrcRecord>,
        rbac: SalesRbacCapabilities? = null
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val docType = doc.docType.trim().uppercase(Locale.US)
        val docLabel = docType.replace('_', ' ')

        if (rbac != null) {
            if (!rbac.canDeleteSales) {
                errors += "Access denied: Sales Delete permission required to delete $docLabel."
            }
            if (isClosedSalesDocStatus(doc.status) && !rbac.canOverrideClosed) {
                errors += "$docLabel ${doc.docNo} is ${doc.status.replace('_', ' ')} and locked. Only Admin can delete closed documents."
            }
        }

        if (docType == "ENQUIRY" || docType == "QUOTATION") {
            val child = existingDocs.firstOrNull {
                it.id != doc.id &&
                    it.sourceDocId.isNotBlank() &&
                    it.sourceDocId == doc.id &&
                    !it.status.equals("CANCELLED", true)
            }
            if (child != null) {
                errors += "Cannot delete ${doc.docNo}: linked downstream document ${child.docNo} exists."
            }
        }

        if (docType == "SALES_ORDER") {
            val linkedDispatch = dispatches.firstOrNull {
                normKey(it.soNo) == normKey(doc.docNo) &&
                    doc.docNo.isNotBlank() &&
                    !it.status.equals("CANCELLED", true)
            }
            if (linkedDispatch != null) {
                errors += "Cannot delete Sales Order ${doc.docNo}: linked ${GvplSalesCatalog.effectiveDispatchType(linkedDispatch).replace('_', ' ')} ${linkedDispatch.dispatchNo} exists."
            }
            val linkedPrc = prcs.firstOrNull {
                normKey(it.soNo) == normKey(doc.docNo) &&
                    doc.docNo.isNotBlank() &&
                    it.status != "CANCELLED" &&
                    it.status != "SHORT_CLOSED"
            }
            if (linkedPrc != null) {
                errors += "Cannot delete Sales Order ${doc.docNo}: linked PRC ${linkedPrc.prcNo} exists."
            }
        }

        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun computeAlreadyPackedForSo(
        soNo: String,
        existingDispatches: List<DispatchRecord>,
        excludeDispatchId: String = ""
    ): Map<String, Double> {
        if (soNo.isBlank()) return emptyMap()
        val acc = mutableMapOf<String, Double>()
        val targetSo = normKey(soNo)
        existingDispatches.forEach { d ->
            if (excludeDispatchId.isNotBlank() && d.id == excludeDispatchId) return@forEach
            if (normKey(d.soNo) != targetSo) return@forEach
            if (d.status.equals("CANCELLED", true)) return@forEach
            if (GvplSalesCatalog.effectiveDispatchType(d) != "PACKING") return@forEach
            val k = normKey(d.productName)
            if (k.isNotBlank() && d.totalQty > 0.0) {
                acc[k] = roundQty((acc[k] ?: 0.0) + d.totalQty)
            }
        }
        return acc
    }

    fun validatePackingAgainstSo(
        productName: String,
        packingQty: Double,
        so: SalesDocRecord?,
        soLines: List<SalesLineItem>,
        alreadyPackedByItem: Map<String, Double>
    ): String? {
        if (so == null) return null
        val st = so.status.trim().uppercase(Locale.US)
        if (st in setOf("CANCELLED", "SHORT_CLOSED", "REGRETTED")) {
            return "Sales Order ${so.docNo} is $st and cannot be packed."
        }
        if (soLines.isEmpty()) return null
        val key = normKey(productName)
        val matchingLines = soLines.filter { normKey(it.itemName) == key }
        if (matchingLines.isEmpty()) return null
        val orderedQty = roundQty(matchingLines.sumOf { it.qty.coerceAtLeast(0.0) })
        val prevPacked = (alreadyPackedByItem[key] ?: 0.0).coerceAtLeast(0.0)
        val remaining = roundQty((orderedQty - prevPacked).coerceAtLeast(0.0))
        if (packingQty > remaining + EPS) {
            return "Packing qty (${roundQty(packingQty)}) for \"$productName\" exceeds remaining SO ${so.docNo} qty ($remaining of $orderedQty)."
        }
        return null
    }

    fun validateDispatchSave(
        dsp: DispatchRecord,
        existingDispatches: List<DispatchRecord>,
        allSalesDocs: List<SalesDocRecord>,
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        previousDispatch: DispatchRecord? = null,
        rbac: SalesRbacCapabilities? = null,
        financeVouchers: List<FinanceVoucherRecord> = emptyList()
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val isEdit = dsp.id.isNotBlank()
        val normType = GvplSalesCatalog.effectiveDispatchType(dsp)
        val label = if (normType == "PACKING") "Packing Slip" else "Delivery Challan"

        if (rbac != null) {
            if (!isEdit && !rbac.canWriteSales) {
                errors += "Access denied: Packing & Dispatch Write permission required to create $label."
            }
            if (isEdit && !rbac.canModifySales) {
                errors += "Access denied: Packing & Dispatch Modify permission required to edit $label."
            }
            if (isEdit && previousDispatch != null) {
                val prevPodDelivered = normType == "DELIVERY_CHALLAN" &&
                    PackingDispatchEngine.parseLogisticsMeta(previousDispatch.boxDetailsText).podStatus == PodStatus.DELIVERED
                val linkedInv = if (normType == "DELIVERY_CHALLAN") {
                    PackingDispatchEngine.findLinkedInvoiceForChallan(previousDispatch, financeVouchers)
                } else null
                val isBilled = normType == "DELIVERY_CHALLAN" &&
                    (previousDispatch.invoiceNo.isNotBlank() || linkedInv != null)
                if ((isClosedDispatchStatus(normType, previousDispatch.status) || prevPodDelivered || isBilled) && !rbac.canOverrideClosed) {
                    val lockReason = when {
                        isBilled -> "linked to Tax Invoice ${linkedInv?.voucherNo ?: previousDispatch.invoiceNo}"
                        prevPodDelivered -> "POD DELIVERED"
                        else -> previousDispatch.status
                    }
                    errors += "$label ${previousDispatch.dispatchNo} is $lockReason and locked. Only Admin can edit or reopen locked dispatch records."
                }
            }
        }

        if (dsp.customerName.trim().isBlank()) {
            errors += "Customer is required."
        }
        if (dsp.dispatchDate.trim().isNotBlank() && GvplSalesCatalog.parseAnyDate(dsp.dispatchDate) == null) {
            errors += "Invalid date \"${dsp.dispatchDate}\"."
        }
        if (dsp.targetDate.trim().isNotBlank() && GvplSalesCatalog.parseAnyDate(dsp.targetDate) == null) {
            errors += "Invalid target date \"${dsp.targetDate}\"."
        }
        if (dsp.netWeightKg < 0.0 || dsp.grossWeightKg < 0.0) {
            errors += "Net and Gross weights cannot be negative."
        }
        if (dsp.grossWeightKg > 0.0 && dsp.netWeightKg > 0.0 && dsp.grossWeightKg + EPS < dsp.netWeightKg) {
            errors += "Gross Weight (${dsp.grossWeightKg} kg) cannot be less than Net Weight (${dsp.netWeightKg} kg)."
        }

        val logistics = PackingDispatchEngine.parseLogisticsMeta(dsp.boxDetailsText)
        errors += PackingDispatchEngine.validateDispatchLogisticsMeta(logistics, dsp.dispatchDate.trim())

        val docNo = dsp.dispatchNo.trim()
        if (docNo.isNotBlank()) {
            val dup = existingDispatches.firstOrNull {
                it.id != dsp.id &&
                    GvplSalesCatalog.effectiveDispatchType(it) == normType &&
                    normKey(it.dispatchNo) == normKey(docNo)
            }
            if (dup != null) {
                errors += "Duplicate $label number \"$docNo\" already exists."
            }
        }

        if (!dsp.status.equals("CANCELLED", true)) {
            val linkedSo = if (dsp.soNo.isNotBlank()) {
                allSalesDocs.firstOrNull {
                    it.docType.equals("SALES_ORDER", true) && normKey(it.docNo) == normKey(dsp.soNo)
                }
            } else null

            if (normType == "PACKING") {
                val packBatches = GvplSalesCatalog.parsePackingBatches(dsp.batchDetailsJson)
                if (packBatches.any { it.packingQty < 0.0 }) {
                    errors += "Batch packing qty cannot be negative."
                }
                val activeBatchSum = roundQty(packBatches.sumOf { it.packingQty.coerceAtLeast(0.0) })
                if (activeBatchSum > 0.0 && kotlin.math.abs(activeBatchSum - dsp.totalQty) > EPS) {
                    errors += "Total Packing Qty (${roundQty(dsp.totalQty)}) must match sum of batch quantities ($activeBatchSum)."
                }
                if (linkedSo != null) {
                    val soLines = GvplSalesCatalog.parseSalesLines(linkedSo.itemsJson)
                    val packedForSo = computeAlreadyPackedForSo(linkedSo.docNo, existingDispatches, dsp.id)
                    val soErr = validatePackingAgainstSo(dsp.productName, dsp.totalQty, linkedSo, soLines, packedForSo)
                    if (soErr != null) errors += soErr
                }
                val gateErr = ErpValidation.evaluatePackingGate(
                    productName = dsp.productName,
                    packingQty = dsp.totalQty,
                    batches = packBatches,
                    items = items,
                    prcs = prcs,
                    qcRecords = qcRecords,
                    dispatches = existingDispatches,
                    excludeDispatchId = dsp.id
                )
                if (gateErr != null) errors += gateErr
            } else {
                val dcLinesParsed = GvplSalesCatalog.parseSalesLines(dsp.itemsJson)
                val dcLines = if (dcLinesParsed.isNotEmpty()) {
                    dcLinesParsed.map { it.itemName to it.qty }
                } else if (dsp.productName.isNotBlank()) {
                    listOf(dsp.productName to dsp.totalQty)
                } else emptyList()

                if (dcLines.any { !it.second.isFinite() || it.second <= 0.0 }) {
                    errors += "All Delivery Challan item quantities must be greater than 0."
                }
                val dcBatches = GvplSalesCatalog.parseChallanBatches(dsp.batchDetailsJson)
                if (dcBatches.any { it.boxQty < 0.0 }) {
                    errors += "Challan batch box qty cannot be negative."
                }
                val dcBatchSum = roundQty(dcBatches.sumOf { it.boxQty.coerceAtLeast(0.0) })
                val totalDcLineQty = roundQty(dcLines.sumOf { it.second.coerceAtLeast(0.0) })
                if (dcBatchSum > 0.0 && totalDcLineQty > 0.0 && dcBatchSum > totalDcLineQty + EPS) {
                    errors += "Batch qty sum ($dcBatchSum) exceeds total Challan qty ($totalDcLineQty)."
                }
                dcBatches.forEach { b ->
                    if (b.stock > 0.0 && b.boxQty > b.stock + EPS) {
                        errors += "Batch ${b.batchNo} qty (${b.boxQty}) exceeds batch stock (${b.stock})."
                    }
                }

                val linkedPackingNo = PackingDispatchEngine.extractLinkedPackingNo(dsp)
                if (linkedPackingNo.isNotBlank()) {
                    val linkedPacking = existingDispatches.firstOrNull {
                        GvplSalesCatalog.effectiveDispatchType(it) == "PACKING" &&
                            normKey(it.dispatchNo) == normKey(linkedPackingNo)
                    }
                    if (linkedPacking != null) {
                        if (linkedPacking.status.equals("CANCELLED", true)) {
                            errors += "Cannot dispatch against cancelled Packing Slip ${linkedPacking.dispatchNo}."
                        } else {
                            val consumption = PackingDispatchEngine.computePackingSlipConsumption(linkedPacking, existingDispatches, dsp.id)
                            val pkProdKey = normKey(linkedPacking.productName)
                            val matchingLineQty = if (pkProdKey.isNotBlank()) {
                                dcLines.filter { normKey(it.first) == pkProdKey }.sumOf { it.second.coerceAtLeast(0.0) }
                            } else totalDcLineQty
                            val reqAgainstPk = roundQty(if (matchingLineQty > 0.0) matchingLineQty else totalDcLineQty)
                            if (reqAgainstPk > consumption.remainingQty + EPS) {
                                errors += "Dispatch qty ($reqAgainstPk) exceeds remaining Packing Slip ${linkedPacking.dispatchNo} balance (${consumption.remainingQty} of ${consumption.packedQty})."
                            }
                        }
                    }
                }

                if (linkedSo != null) {
                    val soSt = linkedSo.status.trim().uppercase(Locale.US)
                    if (soSt in setOf("CANCELLED", "SHORT_CLOSED", "REGRETTED")) {
                        errors += "Sales Order ${linkedSo.docNo} is $soSt and cannot be dispatched."
                    } else {
                        val soLines = GvplSalesCatalog.parseSalesLines(linkedSo.itemsJson)
                        val alreadyDispatched = ErpValidation.computeAlreadyDispatchedForSo(
                            linkedSo.docNo, existingDispatches, excludeDispatchId = dsp.id
                        )
                        val soErr = ErpValidation.validateDeliveryChallanAgainstSo(dcLines, linkedSo, soLines, alreadyDispatched)
                        if (soErr != null) errors += soErr
                    }
                }
                val gateErrors = ErpValidation.evaluateDeliveryChallanGate(
                    dcLines = dcLines,
                    items = items,
                    qcRecords = qcRecords,
                    dispatches = existingDispatches,
                    excludeDispatchId = dsp.id,
                    dcBatches = dcBatches,
                    prcs = prcs
                )
                errors += gateErrors
            }
        }

        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateDispatchDelete(
        dsp: DispatchRecord,
        existingDispatches: List<DispatchRecord>,
        rbac: SalesRbacCapabilities? = null,
        financeVouchers: List<FinanceVoucherRecord> = emptyList()
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val normType = GvplSalesCatalog.effectiveDispatchType(dsp)
        val label = if (normType == "PACKING") "Packing Slip" else "Delivery Challan"

        if (rbac != null) {
            if (!rbac.canDeleteSales) {
                errors += "Access denied: Packing & Dispatch Delete permission required to delete $label."
            }
            val podDelivered = normType == "DELIVERY_CHALLAN" &&
                PackingDispatchEngine.parseLogisticsMeta(dsp.boxDetailsText).podStatus == PodStatus.DELIVERED
            if ((isClosedDispatchStatus(normType, dsp.status) || podDelivered) && !rbac.canOverrideClosed) {
                errors += "$label ${dsp.dispatchNo} is ${if (podDelivered) "POD DELIVERED" else dsp.status} and locked. Only Admin can delete closed dispatch records."
            }
        }

        if (normType == "DELIVERY_CHALLAN") {
            val linkedInv = PackingDispatchEngine.findLinkedInvoiceForChallan(dsp, financeVouchers)
            val invRef = linkedInv?.voucherNo ?: dsp.invoiceNo.trim()
            if (invRef.isNotBlank() && rbac?.canOverrideClosed != true) {
                errors += "Cannot delete Delivery Challan ${dsp.dispatchNo}: billed under Tax Invoice $invRef. Only Admin can override."
            }
        }

        if (normType == "PACKING" && dsp.dispatchNo.isNotBlank()) {
            val linkedChallan = existingDispatches.firstOrNull { ex ->
                ex.id != dsp.id &&
                    GvplSalesCatalog.effectiveDispatchType(ex) == "DELIVERY_CHALLAN" &&
                    !ex.status.equals("CANCELLED", true) &&
                    (normKey(PackingDispatchEngine.extractLinkedPackingNo(ex)) == normKey(dsp.dispatchNo) ||
                        (PackingDispatchEngine.extractLinkedPackingNo(ex).isBlank() &&
                            dsp.prcNo.isNotBlank() &&
                            normKey(ex.prcNo) == normKey(dsp.prcNo) &&
                            normKey(ex.soNo) == normKey(dsp.soNo) &&
                            dsp.soNo.isNotBlank()))
            }
            if (linkedChallan != null && rbac?.canOverrideClosed != true) {
                errors += "Cannot delete Packing ${dsp.dispatchNo}: referenced by Delivery Challan ${linkedChallan.dispatchNo}."
            }
        }

        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateCrmServiceSave(
        rec: CrmServiceRecord,
        existingRecords: List<CrmServiceRecord>,
        previousRecord: CrmServiceRecord? = null,
        rbac: SalesRbacCapabilities? = null
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val isEdit = rec.id.isNotBlank()
        val isWarranty = rec.recordType.equals("WARRANTY_SERVICE", true)
        val label = if (isWarranty) "Warranty / AMC Record" else "CRM Lead"

        if (rbac != null) {
            if (!isEdit && !rbac.canWriteSales) {
                errors += "Access denied: Sales Write permission required to create $label."
            }
            if (isEdit && !rbac.canModifySales) {
                errors += "Access denied: Sales Modify permission required to edit $label."
            }
            if (isEdit && previousRecord != null && isClosedCrmStatus(previousRecord.status) && !rbac.canOverrideClosed) {
                errors += "$label ${previousRecord.docNo} is ${previousRecord.status} and locked. Only Admin can edit or reopen closed records."
            }
        }

        if (rec.customerName.trim().isBlank()) {
            errors += "Customer Name is required."
        }
        val docNo = rec.docNo.trim()
        if (docNo.isNotBlank()) {
            val dup = existingRecords.firstOrNull {
                it.id != rec.id && normKey(it.docNo) == normKey(docNo)
            }
            if (dup != null) {
                errors += "Duplicate reference number \"$docNo\" already exists."
            }
        }

        if (!isWarranty) {
            if (!rec.expectedValue.isFinite() || rec.expectedValue < 0.0) {
                errors += "Expected Deal Value cannot be negative."
            }
            if (rec.followUpDate.isNotBlank() && GvplSalesCatalog.parseAnyDate(rec.followUpDate) == null) {
                errors += "Invalid Follow-Up Date \"${rec.followUpDate}\"."
            }
            if (rec.stage.equals("LOST", true) && rec.lostReason.trim().isBlank()) {
                errors += "Lost Reason is required when marking a CRM Lead as LOST."
            }
        } else {
            if (!rec.serviceCost.isFinite() || rec.serviceCost < 0.0) {
                errors += "Service Cost cannot be negative."
            }
            val start = if (rec.warrantyStartDate.isNotBlank()) GvplSalesCatalog.parseAnyDate(rec.warrantyStartDate) else null
            val end = if (rec.warrantyEndDate.isNotBlank()) GvplSalesCatalog.parseAnyDate(rec.warrantyEndDate) else null
            if (rec.warrantyStartDate.isNotBlank() && start == null) {
                errors += "Invalid Warranty Start Date \"${rec.warrantyStartDate}\"."
            }
            if (rec.warrantyEndDate.isNotBlank() && end == null) {
                errors += "Invalid Warranty / AMC End Date \"${rec.warrantyEndDate}\"."
            }
            if (start != null && end != null && end.before(start)) {
                errors += "Warranty / AMC End Date cannot be before Start Date."
            }
        }

        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateCrmServiceDelete(
        rec: CrmServiceRecord,
        rbac: SalesRbacCapabilities? = null
    ): SalesValidationResult {
        val errors = mutableListOf<String>()
        val label = if (rec.recordType.equals("WARRANTY_SERVICE", true)) "Warranty / AMC Record" else "CRM Lead"
        if (rbac != null) {
            if (!rbac.canDeleteSales) {
                errors += "Access denied: Sales Delete permission required to delete $label."
            }
            if (isClosedCrmStatus(rec.status) && !rbac.canOverrideClosed) {
                errors += "$label ${rec.docNo} is ${rec.status} and locked. Only Admin can delete closed records."
            }
        }
        return SalesValidationResult(valid = errors.isEmpty(), errors = errors)
    }
}
