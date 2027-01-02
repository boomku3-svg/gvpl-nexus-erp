package com.example.data

import kotlin.math.max

data class ItemValidationResult(
    val normalized: ItemRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class ItemConfigValidationResult(
    val normalized: ConfigMasterRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class ValveBomValidationResult(
    val normalized: BomDefinitionRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class BomIssueEvaluation(
    val canIssue: Boolean,
    val hardError: String?,
    val warnings: List<String>,
    val alreadyIssuedCount: Int,
    val shortageLineCount: Int,
    val exploded: List<Phase3Engines.BomExplosionRow>
)

/**
 * Unified Item Master, Item Config-Master, Valve BOM, sequential code generation,
 * deterministic default IDs, and Store RM Auto-Issue validation.
 */
object ItemValidation {

    private val HSN_REGEX = Regex("^[0-9]{4,8}$")

    fun isDiscontinuedItem(mfgStatus: String): Boolean =
        mfgStatus.trim().equals("Discontinued", ignoreCase = true)

    fun isLowOrShortageItem(item: ItemRecord): Boolean {
        if (item.itemType == "PRODUCT_GROUP" || isDiscontinuedItem(item.mfgStatus)) return false
        if (item.netShortage > 0.0) return true
        return item.minStockQty > 0.0 && item.stockQty < item.minStockQty
    }

    fun isMissingHsn(item: ItemRecord): Boolean =
        item.itemType != "PRODUCT_GROUP" && item.hsnCode.trim().isBlank()

    fun nextSequentialCode(
        prefix: String,
        existingCodes: Collection<String>,
        startAt: Int = 101
    ): String {
        val cleanPrefix = prefix.trim().uppercase()
        val pattern = Regex("^${Regex.escape(cleanPrefix)}-(\\d+)$", RegexOption.IGNORE_CASE)
        var maxNum = startAt - 1
        for (code in existingCodes) {
            val match = pattern.matchEntire(code.trim()) ?: continue
            val parsed = match.groupValues[1].toIntOrNull() ?: continue
            if (parsed > maxNum) maxNum = parsed
        }
        return "$cleanPrefix-${maxNum + 1}"
    }

    fun deterministicItemDefaultId(masterType: String, code: String): String {
        val normType = masterType.trim().uppercase()
        val cleanCode = code.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val prefix = when (normType) {
            "ITEM_CATEGORY" -> "itm_cat"
            "MATERIAL_GRADE" -> "itm_grd"
            "SCRAP_GROUP" -> "itm_scr"
            else -> "itm_cfg"
        }
        val suffix = if (normType == "SCRAP_GROUP" && cleanCode.startsWith("scr_")) {
            cleanCode.removePrefix("scr_")
        } else cleanCode
        return "${prefix}_${suffix}"
    }

    private fun parseNonNegativeDouble(
        label: String,
        text: String?,
        fallback: Double,
        errors: MutableList<String>,
        maxVal: Double = Double.POSITIVE_INFINITY
    ): Double {
        if (text != null) {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return 0.0
            val parsed = trimmed.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed < 0.0) {
                errors += "$label must be a valid non-negative number."
                return 0.0
            }
            if (parsed > maxVal) {
                errors += "$label cannot exceed ${if (maxVal == 100.0) "100%" else maxVal.toString()}."
                return maxVal
            }
            return parsed
        }
        if (!fallback.isFinite() || fallback < 0.0) {
            errors += "$label must be a valid non-negative number."
            return 0.0
        }
        if (fallback > maxVal) {
            errors += "$label cannot exceed ${if (maxVal == 100.0) "100%" else maxVal.toString()}."
            return maxVal
        }
        return fallback
    }

    fun validateAndNormalizeItem(
        raw: ItemRecord,
        existingItems: List<ItemRecord>,
        gstPercentText: String? = null,
        priceText: String? = null,
        weightKgText: String? = null,
        minStockQtyText: String? = null,
        stockQtyText: String? = null,
        lockStockOnEdit: Boolean = true
    ): ItemValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val isNew = raw.id.isBlank()
        val existingSelf = if (!isNew) existingItems.firstOrNull { it.id == raw.id } else null
        val itemType = (existingSelf?.itemType ?: raw.itemType).trim().uppercase().ifBlank { "FINISH_GOODS" }
        val isGroup = itemType == "PRODUCT_GROUP"
        val cleanName = raw.itemName.trim()
        val cleanCode = raw.itemCode.trim().uppercase()
        val cleanCategory = if (isGroup) "Product Group" else raw.category.trim()
        val cleanHsn = raw.hsnCode.trim().replace(" ", "")
        val cleanGrade = raw.materialGrade.trim()
        val cleanMake = raw.makeBrand.trim()
        val cleanUom = raw.uom.trim().uppercase().ifBlank {
            when (itemType) {
                "RAW_MATERIAL" -> "KGS"
                "PRODUCT_GROUP" -> "SET"
                else -> "NOS"
            }
        }
        val cleanPacking = raw.packingType.trim().ifBlank { "No" }
        val cleanEnquiry = if (itemType == "FINISH_GOODS") {
            raw.enquiryStatus.trim().uppercase().ifBlank { "EXISTING" }
        } else "EXISTING"

        if (cleanName.length < 2) {
            errors += if (isGroup) "Group Name is required (at least 2 characters)." else "Item Name is required (at least 2 characters)."
        }
        if (!isGroup && cleanCategory.isBlank()) {
            errors += "Category is required. Select one or add a new category."
        }

        val selfId = raw.id.trim()
        if (cleanName.isNotBlank()) {
            val dupName = existingItems.firstOrNull {
                it.id != selfId && it.itemName.trim().equals(cleanName, ignoreCase = true)
            }
            if (dupName != null) {
                errors += "Duplicate item name: \"${dupName.itemName}\" already exists (${dupName.itemType.replace('_', ' ')})."
            }
        }
        if (cleanCode.isNotBlank()) {
            val dupCode = existingItems.firstOrNull {
                it.id != selfId && it.itemCode.trim().equals(cleanCode, ignoreCase = true)
            }
            if (dupCode != null) {
                errors += "Duplicate Item Code \"$cleanCode\" is already used by \"${dupCode.itemName}\"."
            }
        }

        if (!isGroup && cleanHsn.isNotBlank() && !HSN_REGEX.matches(cleanHsn)) {
            errors += "HSN Code must be 4 to 8 digits."
        }

        val gstPct = if (isGroup) 0.0 else parseNonNegativeDouble("GST (%)", gstPercentText, raw.gstPercent, errors, maxVal = 100.0)
        val price = if (isGroup) 0.0 else parseNonNegativeDouble("Rate / Price", priceText, raw.price, errors)
        val weightKg = if (isGroup || itemType == "CONSUMABLE") 0.0 else parseNonNegativeDouble("Weight (kg)", weightKgText, raw.weightKg, errors)
        val minStockQty = if (isGroup) 0.0 else parseNonNegativeDouble("Min Stock Qty", minStockQtyText, raw.minStockQty, errors)

        val resolvedStockQty = when {
            isGroup -> 0.0
            !isNew && lockStockOnEdit && existingSelf != null -> existingSelf.stockQty
            else -> parseNonNegativeDouble("Opening Stock Qty", stockQtyText, raw.stockQty, errors)
        }

        // Soft warnings for optional blanks
        if (!isGroup) {
            if (cleanCode.isBlank()) warnings += "Item Code is blank."
            if (cleanHsn.isBlank()) warnings += "HSN Code is blank."
            if ((itemType == "RAW_MATERIAL" || itemType == "FINISH_GOODS" || itemType == "SEMI_FINISH") && cleanGrade.isBlank()) {
                warnings += "Material Grade is blank."
            }
            if ((itemType == "CONSUMABLE" || itemType == "PACKING_MATERIAL") && cleanMake.isBlank()) {
                warnings += "Make / Brand is blank."
            }
            if (price == 0.0 && !isDiscontinuedItem(raw.mfgStatus)) warnings += "Unit Price is 0."
            if (minStockQty == 0.0 && !isDiscontinuedItem(raw.mfgStatus)) warnings += "Min Stock Qty is 0 (no low-stock alert will fire)."
            if (itemType == "FINISH_GOODS" && raw.groupName.isBlank() && BomSerializer.parse(raw.bomSummary).isEmpty()) {
                warnings += "No Product Group or direct BOM parts linked yet."
            }
        } else if (BomSerializer.parse(raw.bomSummary).isEmpty()) {
            warnings += "Product Group has no BOM parts added yet."
        }

        val normalized = raw.copy(
            itemType = itemType,
            itemCode = cleanCode,
            itemName = cleanName,
            category = cleanCategory,
            groupName = if (itemType == "FINISH_GOODS") raw.groupName else "",
            customerName = raw.customerName.trim(),
            enquiryStatus = cleanEnquiry,
            materialGrade = cleanGrade,
            uom = cleanUom,
            hsnCode = cleanHsn,
            gstPercent = gstPct,
            price = price,
            weightKg = weightKg,
            minStockQty = minStockQty,
            stockQty = resolvedStockQty,
            mfgStatus = raw.mfgStatus.trim(),
            makeBrand = cleanMake,
            packingType = cleanPacking,
            remark = raw.remark.trim()
        )
        return ItemValidationResult(normalized, errors, warnings)
    }

    fun validateItemConfigMaster(
        raw: ConfigMasterRecord,
        existingConfigs: List<ConfigMasterRecord>,
        gstText: String? = null
    ): ItemConfigValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val masterType = raw.masterType.trim().uppercase()
        val cleanName = raw.name.trim()
        val cleanCode = raw.code.trim().uppercase()
        val cleanHsn = raw.ledgerName.trim().replace(" ", "")
        val selfId = raw.id.trim()
        val sameType = existingConfigs.filter { it.masterType.equals(masterType, ignoreCase = true) }

        if (cleanName.isBlank()) {
            errors += "Name is required."
        }
        if (masterType == "ITEM_CATEGORY" && cleanCode.isBlank()) {
            errors += "Category Code is required."
        }

        if (cleanName.isNotBlank()) {
            val dupName = sameType.firstOrNull {
                it.id != selfId && it.name.trim().equals(cleanName, ignoreCase = true)
            }
            if (dupName != null) {
                errors += "Duplicate entry: \"${dupName.name}\" already exists."
            }
        }
        if (cleanCode.isNotBlank()) {
            val dupCode = sameType.firstOrNull {
                it.id != selfId && it.code.trim().equals(cleanCode, ignoreCase = true)
            }
            if (dupCode != null) {
                errors += "Duplicate code \"$cleanCode\" is already used by \"${dupCode.name}\"."
            }
        }

        if (masterType == "ITEM_CATEGORY") {
            val parent = raw.parentGroup.trim()
            if (parent.isNotBlank() && !parent.equals("NA", ignoreCase = true) && parent.equals(cleanName, ignoreCase = true)) {
                errors += "Category cannot be its own parent."
            }
        }

        val gstPct = if (masterType == "MACHINE" || masterType == "GAUGE") {
            if (cleanHsn.isNotBlank() && !HSN_REGEX.matches(cleanHsn)) {
                errors += "HSN Code must be 4 to 8 digits."
            }
            parseNonNegativeDouble("GST (%)", gstText, raw.numericA, errors, maxVal = 100.0)
        } else {
            raw.numericA
        }

        if (masterType == "MACHINE") {
            if (cleanCode.isBlank()) warnings += "Machine Code is blank."
            if (raw.refCode.trim().isBlank()) warnings += "Serial No. is blank."
            if (raw.entryType.trim().isBlank()) warnings += "Installed On date is blank."
        }
        if (masterType == "GAUGE" && cleanHsn.isBlank()) {
            warnings += "HSN Code is blank."
        }

        val normalized = raw.copy(
            masterType = masterType,
            code = cleanCode,
            name = cleanName,
            parentGroup = raw.parentGroup.trim().ifBlank { if (masterType == "ITEM_CATEGORY") "NA" else "" },
            category = raw.category.trim(),
            subtitle = raw.subtitle.trim(),
            refCode = raw.refCode.trim(),
            entryType = raw.entryType.trim(),
            symbol = raw.symbol.trim().ifBlank { if (masterType == "SCRAP_GROUP") "KGS" else "NOS" },
            ledgerName = cleanHsn,
            numericA = gstPct,
            effectIn = raw.effectIn.trim(),
            colorCode = raw.colorCode.trim(),
            details = raw.details.trim(),
            status = raw.status.ifBlank { "ACTIVE" }
        )
        return ItemConfigValidationResult(normalized, errors, warnings)
    }

    fun validateValveBom(
        raw: BomDefinitionRecord,
        existingBoms: List<BomDefinitionRecord>
    ): ValveBomValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val parentName = raw.parentItemName.trim()
        val parentCode = raw.parentItemCode.trim().uppercase()
        val drawingNo = raw.drawingNo.trim().uppercase()
        val drawingRev = raw.drawingRev.trim().ifBlank { "Rev 00" }
        val status = raw.status.trim().uppercase().ifBlank { "ACTIVE" }
        val lines = Phase3Engines.parseBomLines(raw.bomLinesJson)

        if (parentName.isBlank()) errors += "Finish Good Valve Name is required."
        if (drawingNo.isBlank()) errors += "Drawing No is required."
        if (lines.isEmpty()) errors += "Add at least one BOM component line."

        val selfId = raw.id.trim()
        if (drawingNo.isNotBlank() && !drawingRev.equals("MRP_RUN", ignoreCase = true)) {
            val dupDwg = existingBoms.firstOrNull {
                it.id != selfId &&
                    !it.drawingRev.trim().equals("MRP_RUN", ignoreCase = true) &&
                    it.drawingNo.trim().equals(drawingNo, ignoreCase = true) &&
                    it.drawingRev.trim().equals(drawingRev, ignoreCase = true)
            }
            if (dupDwg != null) {
                errors += "Duplicate Drawing \"$drawingNo\" ($drawingRev) already exists for ${dupDwg.parentItemName}."
            }
        }

        val seenParts = mutableSetOf<String>()
        lines.forEachIndexed { idx, ln ->
            val partKey = ln.partName.trim().lowercase()
            if (partKey.isBlank()) {
                errors += "BOM line ${idx + 1} is missing a Part Name."
            } else if (!seenParts.add(partKey)) {
                errors += "Duplicate BOM component: \"${ln.partName}\"."
            }
            if (!ln.qtyPerValve.isFinite() || ln.qtyPerValve <= 0.0) {
                errors += "Line \"${ln.partName.ifBlank { "#${idx + 1}" }}\": Qty per Valve must be greater than 0."
            }
            if (!ln.unitCost.isFinite() || ln.unitCost < 0.0) {
                errors += "Line \"${ln.partName.ifBlank { "#${idx + 1}" }}\": Unit Cost cannot be negative."
            }
            if (!ln.scrapAllowancePct.isFinite() || ln.scrapAllowancePct < 0.0 || ln.scrapAllowancePct > 100.0) {
                errors += "Line \"${ln.partName.ifBlank { "#${idx + 1}" }}\": Scrap Allowance (%) must be between 0 and 100."
            }
            if (!ln.unitWeightKg.isFinite() || ln.unitWeightKg < 0.0) {
                errors += "Line \"${ln.partName.ifBlank { "#${idx + 1}" }}\": Unit Weight cannot be negative."
            }
        }

        if (parentCode.isBlank()) warnings += "Valve Item Code is blank."
        val zeroCostLines = lines.count { it.unitCost == 0.0 }
        if (zeroCostLines > 0) warnings += "$zeroCostLines component line(s) have 0 unit cost."
        if (status == "DRAFT") warnings += "BOM is marked DRAFT — verify before releasing to production."
        if (status == "OBSOLETE") warnings += "BOM is OBSOLETE — Store RM auto-issue will be blocked."

        val estCost = lines.sumOf {
            val q = max(0.0, it.qtyPerValve)
            val c = max(0.0, it.unitCost)
            val s = it.scrapAllowancePct.coerceIn(0.0, 100.0)
            q * (1.0 + s / 100.0) * c
        }
        val normalized = raw.copy(
            parentItemCode = parentCode,
            parentItemName = parentName,
            drawingNo = drawingNo,
            drawingRev = drawingRev,
            totalEstCost = estCost,
            status = status,
            remark = raw.remark.trim()
        )
        return ValveBomValidationResult(normalized, errors, warnings)
    }

    fun evaluateBomPrcIssue(
        bom: BomDefinitionRecord,
        prc: PrcRecord?,
        items: List<ItemRecord>,
        storeTxns: List<StoreTxnRecord>,
        hasStoreWrite: Boolean
    ): BomIssueEvaluation {
        if (!hasStoreWrite) {
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "Store write permission is required to issue BOM materials.",
                warnings = emptyList(),
                alreadyIssuedCount = 0,
                shortageLineCount = 0,
                exploded = emptyList()
            )
        }
        if (prc == null) {
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "Select an active PRC batch first.",
                warnings = emptyList(),
                alreadyIssuedCount = 0,
                shortageLineCount = 0,
                exploded = emptyList()
            )
        }
        val fullExploded = Phase3Engines.explodeBomForPrc(bom, prc.qty, items)
        if (bom.status.equals("OBSOLETE", ignoreCase = true)) {
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "Cannot auto-issue from an OBSOLETE BOM (${bom.drawingNo} ${bom.drawingRev}).",
                warnings = emptyList(),
                alreadyIssuedCount = 0,
                shortageLineCount = fullExploded.count { it.shortageQty > 0.0 },
                exploded = fullExploded
            )
        }
        if (fullExploded.isEmpty()) {
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "No BOM components found for ${bom.drawingNo}.",
                warnings = emptyList(),
                alreadyIssuedCount = 0,
                shortageLineCount = 0,
                exploded = emptyList()
            )
        }

        val prcNoClean = prc.prcNo.trim()
        val prcMatIssuedMap = mutableMapOf<String, Double>()
        ProductionCatalog.parsePrcRequiredMaterials(prc.requiredMaterialsJson).forEach { m ->
            val k = m.itemName.trim().lowercase()
            if (k.isNotBlank()) {
                prcMatIssuedMap[k] = (prcMatIssuedMap[k] ?: 0.0) + max(0.0, m.issuedQty)
            }
        }
        val txnIssuedMap = mutableMapOf<String, Double>()
        storeTxns.filter {
            it.txnType.equals("RM_ISSUE", ignoreCase = true) &&
                it.prcNo.trim().equals(prcNoClean, ignoreCase = true)
        }.forEach { t ->
            val k = t.itemName.trim().lowercase()
            if (k.isNotBlank()) {
                val netIssued = max(0.0, t.qty - t.returnQty)
                txnIssuedMap[k] = (txnIssuedMap[k] ?: 0.0) + netIssued
            }
        }

        val exploded = fullExploded.map { row ->
            val key = row.line.partName.trim().lowercase()
            val alreadyIssued = max(prcMatIssuedMap[key] ?: 0.0, txnIssuedMap[key] ?: 0.0)
            val remainingReq = kotlin.math.round(max(0.0, row.requiredQty - alreadyIssued) * 1000.0) / 1000.0
            val shortage = kotlin.math.round(max(0.0, remainingReq - row.availableStock) * 1000.0) / 1000.0
            row.copy(
                requiredQty = remainingReq,
                shortageQty = shortage
            )
        }

        val warnings = mutableListOf<String>()
        val alreadyIssuedCount = storeTxns.count {
            it.txnType.equals("RM_ISSUE", ignoreCase = true) &&
                it.prcNo.trim().equals(prcNoClean, ignoreCase = true) &&
                it.remark.contains(bom.drawingNo.trim(), ignoreCase = true)
        }
        if (alreadyIssuedCount > 0 || prcMatIssuedMap.values.any { it > 0.001 }) {
            warnings += "Previous RM_ISSUE qty for ${prc.prcNo} was subtracted; showing remaining balance only."
        }
        if (bom.status.equals("DRAFT", ignoreCase = true)) {
            warnings += "This BOM is still marked DRAFT — confirm before issuing material."
        }

        val totalRemaining = exploded.sumOf { it.requiredQty }
        if (totalRemaining <= 0.001) {
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "All BOM components are already fully issued for ${prc.prcNo}.",
                warnings = warnings,
                alreadyIssuedCount = max(alreadyIssuedCount, 1),
                shortageLineCount = 0,
                exploded = exploded
            )
        }

        val shortRows = exploded.filter { it.requiredQty > 0.001 && it.shortageQty > 0.001 }
        val shortageLineCount = shortRows.size
        if (shortageLineCount > 0) {
            val preview = shortRows.take(3).joinToString(", ") { "${it.line.partName} (short ${it.shortageQty} ${it.line.uom})" }
            return BomIssueEvaluation(
                canIssue = false,
                hardError = "Insufficient Store stock for $preview. Add GRN or Opening Stock before BOM issue.",
                warnings = warnings,
                alreadyIssuedCount = alreadyIssuedCount,
                shortageLineCount = shortageLineCount,
                exploded = exploded
            )
        }

        return BomIssueEvaluation(
            canIssue = true,
            hardError = null,
            warnings = warnings,
            alreadyIssuedCount = alreadyIssuedCount,
            shortageLineCount = 0,
            exploded = exploded
        )
    }
}
