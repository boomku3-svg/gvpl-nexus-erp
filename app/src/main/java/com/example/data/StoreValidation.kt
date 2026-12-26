package com.example.data

import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToLong

data class StoreRbacCapabilities(
    val isAdmin: Boolean,
    val canWriteStore: Boolean,
    val canModifyStore: Boolean,
    val canDeleteStore: Boolean,
    val canManageOpeningStock: Boolean,
    val canApproveStockAdjustment: Boolean,
    val canOverrideCompletedInspection: Boolean,
    val canLoadStoreDefaults: Boolean
)

data class StoreStockCheckLine(
    val itemName: String,
    val qty: Double,
    val location: String = "",
    val rack: String = "",
    val heatBatchNo: String = ""
)

object StoreValidation {
    const val EPS = 0.001

    fun roundQty(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 1000.0).roundToLong() / 1000.0
    }

    fun norm(value: String?): String = value.orEmpty().trim().lowercase()

    fun isStockVerificationPosted(txn: StoreTxnRecord): Boolean {
        if (!txn.txnType.equals("STOCK_VERIFICATION", ignoreCase = true)) return true
        return when (txn.status.trim().uppercase()) {
            "APPROVED", "VERIFIED", "COMPLETED" -> true
            else -> false
        }
    }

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

    fun isValidPhone(phone: String?, required: Boolean = false): String? {
        val raw = phone.orEmpty().trim()
        if (raw.isBlank()) return if (required) "Phone number is required." else null
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 7..15) {
            return "Phone number must contain 7 to 15 digits."
        }
        return null
    }

    fun buildRbacCapabilities(
        isAdmin: Boolean,
        canWrite: Boolean,
        canModify: Boolean,
        canDelete: Boolean
    ): StoreRbacCapabilities = StoreRbacCapabilities(
        isAdmin = isAdmin,
        canWriteStore = isAdmin || canWrite,
        canModifyStore = isAdmin || canModify,
        canDeleteStore = isAdmin || canDelete,
        canManageOpeningStock = isAdmin,
        canApproveStockAdjustment = isAdmin,
        canOverrideCompletedInspection = isAdmin,
        canLoadStoreDefaults = isAdmin
    )

    fun findDuplicateStoreDocNo(
        docNo: String,
        txnType: String,
        existingTxns: List<StoreTxnRecord>,
        excludeId: String = ""
    ): StoreTxnRecord? {
        val target = norm(docNo)
        if (target.isBlank()) return null
        return existingTxns.firstOrNull {
            it.id != excludeId &&
                it.txnType.equals(txnType, ignoreCase = true) &&
                norm(it.docNo) == target
        }
    }

    fun isPoEligibleForGrn(
        po: PurchaseDocRecord,
        poLines: List<PurchaseLineItem> = GvplPurchaseCatalog.parsePurchaseLineItems(po)
    ): Boolean {
        if (!po.docType.equals("PO", ignoreCase = true)) return false
        if (!po.status.trim().equals("APPROVED", ignoreCase = true)) return false
        if (poLines.isNotEmpty()) {
            return poLines.any { !it.shortClosed && roundQty(it.qty - it.receiveQty) > EPS }
        }
        val pend = if (po.pendingQty > 0.0 || po.receiveQty > 0.0) {
            max(0.0, po.orderQty - po.receiveQty)
        } else {
            max(0.0, po.orderQty)
        }
        return pend > EPS
    }

    fun validateGrnAgainstPoStrict(
        lines: List<Pair<String, Double>>,
        po: PurchaseDocRecord?,
        poLines: List<PurchaseLineItem>,
        existingGrns: List<StoreTxnRecord> = emptyList(),
        excludeGrnId: String = "",
        poNoInput: String = ""
    ): String? {
        val cleanPoInput = poNoInput.trim()
        if (po == null) {
            if (cleanPoInput.isNotBlank()) {
                return "Purchase Order $cleanPoInput not found. Select an Approved PO or leave PO No. blank for Direct GRN."
            }
            return null
        }
        val st = po.status.trim().uppercase()
        if (st != "APPROVED") {
            return "PO ${po.docNo} is ${st.ifBlank { "PENDING" }}. Store GRN inward receipts allow Approved POs only."
        }
        if (lines.isEmpty()) return "Add at least one GRN line item."

        val prevCreditByItem = mutableMapOf<String, Double>()
        var prevCreditTotal = 0.0
        if (excludeGrnId.isNotBlank()) {
            val prevGrn = existingGrns.firstOrNull { it.id == excludeGrnId && it.txnType.equals("GRN", ignoreCase = true) }
            if (prevGrn != null && norm(prevGrn.poNo) == norm(po.docNo)) {
                StoreCatalog.parseStoreLineItems(prevGrn).forEach { pl ->
                    val k = norm(pl.itemName)
                    val q = max(0.0, pl.qty)
                    if (k.isNotBlank() && q > 0.0) {
                        prevCreditByItem[k] = roundQty((prevCreditByItem[k] ?: 0.0) + q)
                        prevCreditTotal = roundQty(prevCreditTotal + q)
                    }
                }
            }
        }

        val requestedByItem = linkedMapOf<String, Pair<String, Double>>()
        var requestedTotal = 0.0
        lines.forEach { (rawName, qty) ->
            val displayName = rawName.trim()
            if (displayName.isBlank()) return "GRN line item name is required."
            if (!qty.isFinite() || qty <= 0.0) {
                return "GRN qty for \"$displayName\" must be greater than 0."
            }
            val k = norm(displayName)
            val prev = requestedByItem[k]?.second ?: 0.0
            requestedByItem[k] = displayName to roundQty(prev + qty)
            requestedTotal = roundQty(requestedTotal + qty)
        }

        if (poLines.isEmpty()) {
            val basePend = if (po.pendingQty > 0.0 || po.receiveQty > 0.0) {
                max(0.0, po.orderQty - po.receiveQty)
            } else {
                max(0.0, po.orderQty)
            }
            val allowed = roundQty(basePend + prevCreditTotal)
            if (requestedTotal > allowed + EPS) {
                return "GRN total ($requestedTotal) exceeds PO ${po.docNo} pending qty ($allowed)."
            }
            return null
        }

        requestedByItem.forEach { (itemKey, pair) ->
            val (displayName, reqQty) = pair
            val matching = poLines.filter { norm(it.itemName) == itemKey }
            if (matching.isEmpty()) {
                return "Item \"$displayName\" is not listed on PO ${po.docNo}."
            }
            val active = matching.filter { !it.shortClosed }
            if (active.isEmpty()) {
                return "Item \"$displayName\" is short-closed on PO ${po.docNo} and cannot receive more material."
            }
            val baseLinePending = active.fold(0.0) { acc, pl ->
                roundQty(acc + max(0.0, pl.qty - pl.receiveQty))
            }
            val allowed = roundQty(baseLinePending + (prevCreditByItem[itemKey] ?: 0.0))
            if (reqQty > allowed + EPS) {
                return "GRN qty ($reqQty) for \"$displayName\" exceeds PO ${po.docNo} pending qty ($allowed)."
            }
        }
        return null
    }

    fun evaluatePoStatusAfterGrn(
        po: PurchaseDocRecord,
        updatedLines: List<PurchaseLineItem>,
        totalOrder: Double,
        totalPending: Double
    ): String {
        val current = po.status.trim().uppercase()
        if (current == "SHORT_CLOSE" || current == "CANCELLED" || current == "CLOSED") {
            return current
        }
        if (updatedLines.isNotEmpty()) {
            val openLines = updatedLines.filter { !it.shortClosed }
            if (openLines.isEmpty()) return "SHORT_CLOSE"
            val allOpenFulfilled = openLines.all { roundQty(max(0.0, it.qty - it.receiveQty)) <= EPS }
            return if (allOpenFulfilled) "COMPLETED" else "APPROVED"
        }
        return if (totalOrder > 0.0 && totalPending <= EPS) "COMPLETED" else "APPROVED"
    }

    fun validateStoreGrnInput(
        docNo: String,
        txnDate: String,
        challanInvNo: String,
        challanInvDate: String = "",
        partyName: String = "",
        lines: List<Pair<String, Double>>,
        linePrices: List<Double> = emptyList(),
        po: PurchaseDocRecord? = null,
        poLines: List<PurchaseLineItem> = emptyList(),
        existingTxns: List<StoreTxnRecord> = emptyList(),
        excludeGrnId: String = "",
        poNoInput: String = "",
        requireParty: Boolean = false
    ): String? {
        if (docNo.isBlank()) return "GRN No. is required."
        if (findDuplicateStoreDocNo(docNo, "GRN", existingTxns, excludeGrnId) != null) {
            return "GRN No. \"${docNo.trim()}\" already exists."
        }
        if (parseStrictDateMillis(txnDate) == null) return "Valid GRN Date is required."
        if (challanInvNo.isBlank()) return "Challan / Invoice No. is required."
        if (challanInvDate.isNotBlank() && parseStrictDateMillis(challanInvDate) == null) {
            return "Challan / Invoice Date is invalid."
        }
        if (requireParty && partyName.isBlank()) return "Supplier / Party Name is required."
        if (lines.isEmpty()) return "Add at least one item line with GRN Qty > 0."
        lines.forEachIndexed { idx, (name, qty) ->
            if (name.isBlank()) return "GRN line item name is required."
            if (!qty.isFinite() || qty <= 0.0) return "GRN qty for \"$name\" must be greater than 0."
            val price = linePrices.getOrNull(idx)
            if (price != null && (!price.isFinite() || price < 0.0)) {
                return "GRN rate for \"$name\" cannot be negative."
            }
        }
        return validateGrnAgainstPoStrict(
            lines = lines,
            po = po,
            poLines = poLines,
            existingGrns = existingTxns,
            excludeGrnId = excludeGrnId,
            poNoInput = poNoInput
        )
    }

    fun validateStoreLocationInput(
        docNo: String,
        areaName: String,
        rack: String,
        existingTxns: List<StoreTxnRecord>,
        excludeId: String = ""
    ): String? {
        if (docNo.isBlank()) return "Location Code (Doc No.) is required."
        if (areaName.isBlank()) return "Store Area / Location Name is required."
        if (rack.isBlank()) return "Rack / Bin Code is required."
        if (findDuplicateStoreDocNo(docNo, "STORE_LOCATION", existingTxns, excludeId) != null) {
            return "Location Code \"${docNo.trim()}\" already exists."
        }
        val areaKey = norm(areaName)
        val rackKey = norm(rack)
        val dupRack = existingTxns.firstOrNull {
            it.id != excludeId &&
                it.txnType.equals("STORE_LOCATION", ignoreCase = true) &&
                norm(it.rack) == rackKey &&
                (norm(it.location) == areaKey || norm(it.itemName) == areaKey)
        }
        if (dupRack != null) {
            return "Rack \"${rack.trim()}\" already exists in \"${areaName.trim()}\"."
        }
        return null
    }

    fun validateIssueItemType(
        txnType: String,
        item: ItemRecord?,
        prcRequiredMaterialNames: Set<String> = emptySet()
    ): String? {
        if (item == null) return null
        val normalizedType = txnType.trim().uppercase()
        if (normalizedType !in setOf("RM_ISSUE", "TOOL_ISSUE")) return null
        if (item.itemType == "FINISH_GOODS") {
            return "Cannot issue Finished Goods via RM/Tool Issue."
        }
        if (normalizedType == "TOOL_ISSUE") {
            if (item.itemType != "CONSUMABLE") {
                return "Tool Issue allows only Consumable items (\"${item.itemName}\" is ${item.itemType.replace('_', ' ')})."
            }
            return null
        }
        val itemKey = norm(item.itemName)
        val inPrcBom = itemKey.isNotBlank() && prcRequiredMaterialNames.any { norm(it) == itemKey }
        if (item.itemType in setOf("RAW_MATERIAL", "SEMI_FINISH", "PACKING_MATERIAL") ||
            (item.itemType == "CONSUMABLE" && inPrcBom)
        ) {
            return null
        }
        if (item.itemType == "CONSUMABLE") {
            return "Consumable \"${item.itemName}\" can be issued via RM Issue only when it is in the selected PRC's Required Materials (otherwise use Tool Issue)."
        }
        return "RM/SF Issue allows Raw Material, Semi-Finish, Packing Material, or PRC BOM Consumable items (\"${item.itemName}\" is ${item.itemType.replace('_', ' ')})."
    }

    fun validateStoreStockIssue(
        txnType: String,
        entries: List<StoreStockCheckLine>,
        items: List<ItemRecord>,
        storeTxns: List<StoreTxnRecord>,
        excludeTxnId: String = ""
    ): String? {
        if (entries.isEmpty()) return "Add at least one item line with quantity greater than 0."

        val prevCreditByItem = mutableMapOf<String, Double>()
        val prevCreditByBucket = mutableMapOf<String, Double>()
        val prevCreditByBatch = mutableMapOf<String, Double>()

        if (excludeTxnId.isNotBlank()) {
            val prevTxn = storeTxns.firstOrNull { it.id == excludeTxnId }
            if (prevTxn != null && prevTxn.txnType.uppercase() in setOf("RM_ISSUE", "TOOL_ISSUE", "OUT_CHALLAN", "MANUAL_REJECTION")) {
                val prevLines = StoreCatalog.parseStoreLineItems(prevTxn)
                var remainingRet = if (prevTxn.txnType.equals("MANUAL_REJECTION", ignoreCase = true)) {
                    0.0
                } else {
                    max(0.0, prevTxn.returnQty)
                }
                prevLines.forEach { pl ->
                    val q = max(0.0, pl.qty)
                    val retHere = if (prevTxn.txnType.equals("MANUAL_REJECTION", ignoreCase = true)) {
                        0.0
                    } else {
                        minOf(q, remainingRet)
                    }
                    if (retHere > 0.0) remainingRet = max(0.0, remainingRet - retHere)
                    val netOut = max(0.0, roundQty(q - retHere))
                    val itemK = norm(pl.itemName)
                    if (itemK.isNotBlank() && netOut > 0.0) {
                        prevCreditByItem[itemK] = roundQty((prevCreditByItem[itemK] ?: 0.0) + netOut)
                        val rackKey = norm(pl.rack.ifBlank { prevTxn.rack.ifBlank { pl.location.ifBlank { prevTxn.location.ifBlank { "rm a-1" } } } })
                        val batchKey = norm(pl.heatBatchNo.ifBlank { prevTxn.heatBatchNo.ifBlank { "default" } })
                        prevCreditByBucket["$itemK::$rackKey::$batchKey"] =
                            roundQty((prevCreditByBucket["$itemK::$rackKey::$batchKey"] ?: 0.0) + netOut)
                        prevCreditByBatch["$itemK::$batchKey"] =
                            roundQty((prevCreditByBatch["$itemK::$batchKey"] ?: 0.0) + netOut)
                    }
                }
            }
        }

        val reqByItem = linkedMapOf<String, Pair<String, Double>>()
        data class BucketReq(val displayName: String, val rack: String, val batch: String, val qty: Double, val hasExplicitBatch: Boolean)
        val reqByBucket = linkedMapOf<String, BucketReq>()

        entries.forEach { entry ->
            val displayName = entry.itemName.trim()
            if (displayName.isBlank()) return "Item Name is required."
            if (!entry.qty.isFinite() || entry.qty <= 0.0) {
                return "Quantity for \"$displayName\" must be greater than 0."
            }
            val itemK = norm(displayName)
            val prevItemQty = reqByItem[itemK]?.second ?: 0.0
            reqByItem[itemK] = displayName to roundQty(prevItemQty + entry.qty)

            val rawBatch = entry.heatBatchNo.trim()
            val rawRack = entry.rack.ifBlank { entry.location }.trim()
            val normBatch = norm(rawBatch)
            val hasExplicitBatch = normBatch.isNotBlank() && normBatch != "general" && normBatch != "default"
            val effBatchKey = if (hasExplicitBatch) normBatch else "default"
            val effRackKey = norm(rawRack.ifBlank { "rm a-1" })
            val bucketKey = "$itemK::$effRackKey::$effBatchKey"
            val prevB = reqByBucket[bucketKey]
            reqByBucket[bucketKey] = BucketReq(
                displayName = displayName,
                rack = rawRack.ifBlank { "RM A-1" },
                batch = rawBatch.ifBlank { "DEFAULT" },
                qty = roundQty((prevB?.qty ?: 0.0) + entry.qty),
                hasExplicitBatch = (prevB?.hasExplicitBatch == true) || hasExplicitBatch
            )
        }

        val actionVerb = when (txnType.uppercase()) {
            "MANUAL_REJECTION" -> "reject"
            "OUT_CHALLAN" -> "dispatch"
            else -> "issue"
        }

        reqByItem.forEach { (itemK, pair) ->
            val (displayName, qty) = pair
            val matchedItem = items.firstOrNull { norm(it.itemName) == itemK }
            val currentStock = max(0.0, matchedItem?.stockQty ?: 0.0)
            val available = roundQty(currentStock + (prevCreditByItem[itemK] ?: 0.0))
            if (qty > available + EPS) {
                return "Insufficient stock for \"$displayName\": available balance is $available, cannot $actionVerb $qty."
            }
        }

        reqByBucket.values.forEach { req ->
            if (!req.hasExplicitBatch) return@forEach
            val itemK = norm(req.displayName)
            val batches = StoreCatalog.computeBatchStockForItem(req.displayName, storeTxns)
            val namedBatches = batches.filter {
                val bk = norm(it.heatBatchNo)
                bk.isNotBlank() && bk != "general" && bk != "default"
            }
            val rackK = norm(req.rack)
            val batchK = norm(req.batch)
            val exactMatch = batches.firstOrNull { b ->
                norm(b.heatBatchNo) == batchK && (rackK.isBlank() || norm(b.rack.ifBlank { b.location }) == rackK)
            }
            if (exactMatch != null) {
                val bucketK = "$itemK::${norm(exactMatch.rack.ifBlank { exactMatch.location })}::$batchK"
                val availBucket = roundQty(max(0.0, exactMatch.availableQty) + (prevCreditByBucket[bucketK] ?: 0.0))
                if (req.qty > availBucket + EPS) {
                    return "Batch \"${req.batch}\" (${exactMatch.rack}) available qty is $availBucket for \"${req.displayName}\" - cannot $actionVerb ${req.qty}."
                }
            } else {
                val sameBatchRows = batches.filter { norm(it.heatBatchNo) == batchK }
                if (sameBatchRows.isNotEmpty()) {
                    val totalBatch = roundQty(
                        sameBatchRows.sumOf { max(0.0, it.availableQty) } + (prevCreditByBatch["$itemK::$batchK"] ?: 0.0)
                    )
                    if (req.qty > totalBatch + EPS) {
                        return "Batch \"${req.batch}\" available qty is $totalBatch for \"${req.displayName}\" - cannot $actionVerb ${req.qty}."
                    }
                } else if (namedBatches.isNotEmpty()) {
                    val credit = prevCreditByBatch["$itemK::$batchK"] ?: 0.0
                    if (req.qty > credit + EPS) {
                        return "Batch \"${req.batch}\" has $credit available stock for \"${req.displayName}\" - select an available heat/batch."
                    }
                }
            }
        }
        return null
    }

    fun pendingReturnQty(txn: StoreTxnRecord): Double {
        val closed = txn.returnQty + txn.missedQty + txn.rejectedQty + txn.scrapQty
        return roundQty(max(0.0, txn.qty - closed))
    }

    fun validateStoreReturnInput(
        returnedQty: Double,
        previouslyReturned: Double,
        originalQty: Double,
        txnDate: String,
        returnedDate: String,
        missedQty: Double = 0.0,
        brokenQty: Double = 0.0,
        scrapQty: Double = 0.0
    ): String? {
        if (!returnedQty.isFinite() || returnedQty < 0.0 ||
            !missedQty.isFinite() || missedQty < 0.0 ||
            !brokenQty.isFinite() || brokenQty < 0.0 ||
            !scrapQty.isFinite() || scrapQty < 0.0
        ) {
            return "Return, Missed, Broken, and Scrap quantities cannot be negative."
        }
        val totalNow = roundQty(returnedQty + missedQty + brokenQty + scrapQty)
        if (totalNow <= 0.0) {
            return "Enter at least one quantity greater than 0."
        }
        val maxAllowed = roundQty(max(0.0, originalQty - previouslyReturned))
        if (maxAllowed <= 0.0) {
            return "This issue has no pending returnable quantity left."
        }
        if (totalNow > maxAllowed + EPS) {
            return "Total accounted qty ($totalNow) exceeds pending returnable balance ($maxAllowed)."
        }
        val retMs = parseStrictDateMillis(returnedDate) ?: return "Valid Return Date is required."
        val txnMs = parseStrictDateMillis(txnDate)
        if (txnMs != null && retMs < txnMs) {
            return "Return Date cannot be earlier than Issue Date."
        }
        return null
    }

    fun validateStockVerificationInput(
        docNo: String,
        txnDate: String,
        itemName: String,
        physicalQty: Double,
        existingTxns: List<StoreTxnRecord>,
        excludeId: String = ""
    ): String? {
        if (docNo.isBlank()) return "Verification Doc No. is required."
        if (findDuplicateStoreDocNo(docNo, "STOCK_VERIFICATION", existingTxns, excludeId) != null) {
            return "Verification Doc No. \"${docNo.trim()}\" already exists."
        }
        if (parseStrictDateMillis(txnDate) == null) return "Valid Verification Date is required."
        if (itemName.isBlank()) return "Item Name is required."
        if (!physicalQty.isFinite() || physicalQty < 0.0) return "Physical Stock Qty cannot be negative."
        return null
    }

    fun validateOpeningStockInput(
        docNo: String,
        txnDate: String,
        itemName: String,
        qty: Double,
        price: Double,
        existingTxns: List<StoreTxnRecord>,
        excludeId: String = "",
        isAdmin: Boolean
    ): String? {
        if (!isAdmin) return "Only Admin can create or modify Opening Stock entries."
        if (docNo.isBlank()) return "Opening Stock Doc No. is required."
        if (findDuplicateStoreDocNo(docNo, "OPENING_STOCK", existingTxns, excludeId) != null) {
            return "Opening Stock Doc No. \"${docNo.trim()}\" already exists."
        }
        if (parseStrictDateMillis(txnDate) == null) return "Valid Opening Stock Date is required."
        if (itemName.isBlank()) return "Item Name is required."
        if (!qty.isFinite() || qty <= 0.0) return "Opening Qty must be greater than 0."
        if (!price.isFinite() || price < 0.0) return "Unit Rate cannot be negative."
        return null
    }

    fun validateStorePurchaseRequestInput(
        docNo: String,
        docDate: String,
        deliveryDate: String = "",
        lines: List<Pair<String, Double>>,
        existingPurchaseDocs: List<PurchaseDocRecord>,
        excludeId: String = ""
    ): String? {
        if (docNo.isBlank()) return "Requisition Doc No. is required."
        val dup = existingPurchaseDocs.firstOrNull {
            it.id != excludeId &&
                it.docType.equals("INDENT", ignoreCase = true) &&
                norm(it.docNo) == norm(docNo)
        }
        if (dup != null) return "Purchase Requisition \"${docNo.trim()}\" already exists."
        val reqMs = parseStrictDateMillis(docDate) ?: return "Valid Request Date is required."
        if (deliveryDate.isNotBlank()) {
            val delMs = parseStrictDateMillis(deliveryDate) ?: return "Required By / Delivery Date is invalid."
            if (delMs < reqMs) return "Required By Date cannot be earlier than Request Date."
        }
        if (lines.isEmpty()) return "Add at least one requested item with quantity > 0."
        lines.forEach { (name, qty) ->
            if (name.isBlank()) return "Requested item name is required."
            if (!qty.isFinite() || qty <= 0.0) return "Requested qty for \"$name\" must be greater than 0."
        }
        return null
    }

    fun validateGateAuditScrapInput(
        record: GateAndAuditRecord,
        existingRecords: List<GateAndAuditRecord>
    ): String? {
        val rType = record.recordType.trim().uppercase()
        val docNo = record.docNo.trim()
        if (docNo.isBlank()) return "Document No. is required."
        val dup = existingRecords.firstOrNull {
            it.id != record.id &&
                it.recordType.equals(rType, ignoreCase = true) &&
                norm(it.docNo) == norm(docNo)
        }
        if (dup != null) return "Document No. \"$docNo\" already exists."
        val entryMs = parseStrictDateMillis(record.entryDate) ?: return "Valid Entry Date is required."

        if (!record.qty.isFinite() || record.qty < 0.0) return "Quantity cannot be negative."
        if (!record.grossWeightKg.isFinite() || record.grossWeightKg < 0.0) return "Gross weight cannot be negative."
        if (!record.tareWeightKg.isFinite() || record.tareWeightKg < 0.0) return "Tare weight cannot be negative."
        if (!record.ratePerUnit.isFinite() || record.ratePerUnit < 0.0) return "Rate per unit cannot be negative."
        if (record.grossWeightKg > 0.0 && record.tareWeightKg > record.grossWeightKg + EPS) {
            return "Tare weight (${record.tareWeightKg} kg) cannot exceed Gross weight (${record.grossWeightKg} kg)."
        }

        if (rType == "STOCK_AUDIT") {
            if (record.itemName.isBlank()) return "Item Name is required for Physical Stock Audit."
            if (!record.systemQty.isFinite() || record.systemQty < 0.0) return "System Qty cannot be negative."
            if (!record.physicalQty.isFinite() || record.physicalQty < 0.0) return "Physical Qty cannot be negative."
            if (record.id.isNotBlank()) {
                val existing = existingRecords.firstOrNull { it.id == record.id }
                if (existing != null && existing.approvalStatus.uppercase() in setOf("APPROVED", "REJECTED")) {
                    return "Audit ${existing.docNo} is already ${existing.approvalStatus} and cannot be edited."
                }
            }
            return null
        }

        if (rType == "SCRAP_REGISTER") {
            if (record.itemName.isBlank()) return "Scrap Item / Turnings description is required."
            val netWt = roundQty(max(0.0, record.grossWeightKg - record.tareWeightKg))
            if (netWt <= 0.0 && record.qty <= 0.0) {
                return "Enter Net Weight > 0 (Gross - Tare) or Scrap Qty > 0."
            }
            if (record.actualReturnDate.isNotBlank()) {
                val actMs = parseStrictDateMillis(record.actualReturnDate) ?: return "Actual Return Date is invalid."
                if (actMs < entryMs) return "Return Date cannot be earlier than Entry Date."
            }
            return null
        }

        if (record.partyName.isBlank()) {
            return if (rType == "VISITOR") "Visitor / Company Name is required." else "Party / Vendor Name is required."
        }
        isValidPhone(record.driverPhone, required = false)?.let { return it }
        if (record.expectedReturnDate.isNotBlank()) {
            val expMs = parseStrictDateMillis(record.expectedReturnDate) ?: return "Expected Return Date is invalid."
            if (expMs < entryMs) return "Expected Return Date cannot be earlier than Entry Date."
        }
        if (record.actualReturnDate.isNotBlank()) {
            val actMs = parseStrictDateMillis(record.actualReturnDate) ?: return "Actual Return Date is invalid."
            if (actMs < entryMs) return "Actual Return Date cannot be earlier than Entry Date."
        }
        return null
    }
}
