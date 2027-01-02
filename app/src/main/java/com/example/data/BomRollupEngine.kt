package com.example.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

data class BomRollupNode(
    val nodeId: String,
    val level: Int,
    val itemName: String,
    val partCode: String,
    val componentType: String,
    val procurementType: String, // MANUFACTURE | PURCHASE
    val executionType: String,   // INSIDE | SUBCONTRACT | PURCHASE
    val uom: String,
    val stageUsed: String,
    val childBomId: String,
    val childBomNo: String,
    val leadTimeDays: Int,
    val qtyPerParent: Double,
    val scrapAllowancePct: Double,
    val effectiveQtyPerParent: Double,
    val cumulativeNetQty: Double,
    val cumulativeEffectiveQty: Double,
    val unitCost: Double,
    val unitWeightKg: Double,
    val materialCost: Double,
    val routingInsideCost: Double,
    val routingSubcontractCost: Double,
    val rolledUpTotalCost: Double,
    val rolledUpNetWeightKg: Double,
    val rolledUpGrossWeightKg: Double,
    val isCycle: Boolean,
    val cyclePath: List<String>,
    val isDepthTruncated: Boolean,
    val children: List<BomRollupNode>
)

data class BomFlattenedMaterialRow(
    val itemName: String,
    val partCode: String,
    val uom: String,
    val componentType: String,
    val procurementType: String,
    val totalNetQty: Double,
    val totalEffectiveQty: Double,
    val unitCost: Double,
    val totalMaterialCost: Double,
    val unitWeightKg: Double,
    val totalNetWeightKg: Double,
    val totalGrossWeightKg: Double,
    val occurrenceCount: Int
)

data class BomRoutingGroupRollup(
    val bomId: String,
    val bomNo: String,
    val itemName: String,
    val level: Int,
    val cumulativeEffectiveQty: Double,
    val insideCost: Double,
    val subcontractCost: Double,
    val totalProcessCost: Double,
    val steps: List<MultiLevelBomStep>
)

data class BomRollupWarning(
    val code: String,     // BOM_CYCLE | DEPTH_CAP_REACHED | MISSING_COST | MISSING_WEIGHT | UNKNOWN_WEIGHT_UOM
    val severity: String, // ERROR | WARNING
    val itemName: String,
    val message: String,
    val path: List<String>
)

data class BomRollupReport(
    val rootItemName: String,
    val rootQty: Double,
    val maxDepth: Int,
    val root: BomRollupNode,
    val flatNodes: List<BomRollupNode>,
    val flattenedMaterials: List<BomFlattenedMaterialRow>,
    val routingGroups: List<BomRoutingGroupRollup>,
    val materialCost: Double,
    val insideProcessCost: Double,
    val subcontractProcessCost: Double,
    val totalProcessCost: Double,
    val totalCost: Double,
    val unitCost: Double,
    val netWeightKg: Double,
    val grossWeightKg: Double,
    val unitNetWeightKg: Double,
    val unitGrossWeightKg: Double,
    val hasCycle: Boolean,
    val cyclePaths: List<List<String>>,
    val isDepthTruncated: Boolean,
    val warnings: List<BomRollupWarning>
)

/**
 * Pure deterministic BigDecimal multi-level BOM cost, weight, scrap, routing,
 * and cycle-safe rollup engine. Zero UI/database imports.
 */
object BomRollupEngine {
    const val DEFAULT_MAX_DEPTH = 6
    private const val INTERNAL_SCALE = 12
    private const val QTY_SCALE = 4
    private const val WEIGHT_SCALE = 3
    private const val COST_SCALE = 2
    private const val PCT_SCALE = 2
    private val HUNDRED = BigDecimal("100")

    private fun bd(value: Double): BigDecimal {
        if (!value.isFinite()) return BigDecimal.ZERO
        return BigDecimal.valueOf(value)
    }

    private fun bdRound(value: BigDecimal, scale: Int): Double {
        val d = value.setScale(scale, RoundingMode.HALF_UP).toDouble()
        return if (d == -0.0) 0.0 else d
    }

    private fun resolveMassToKgFactor(rawUom: String): Pair<BigDecimal, Boolean> {
        return when (rawUom.trim().uppercase(Locale.US)) {
            "", "KG", "KGS", "KILOGRAM", "KILOGRAMS" -> BigDecimal.ONE to true
            "G", "GM", "GMS", "GRAM", "GRAMS" -> BigDecimal("0.001") to true
            "MT", "TON", "TONNE", "TONNES" -> BigDecimal("1000") to true
            "LB", "LBS", "POUND", "POUNDS" -> BigDecimal("0.45359237") to true
            else -> BigDecimal.ONE to false
        }
    }

    private data class InternalRollupResult(
        val node: BomRollupNode,
        val materialDec: BigDecimal,
        val insideDec: BigDecimal,
        val subcontractDec: BigDecimal,
        val netWeightDec: BigDecimal,
        val grossWeightDec: BigDecimal
    )

    private class InternalLeafAcc(
        val itemName: String,
        val partCode: String,
        val uom: String,
        val componentType: String,
        val procurementType: String,
        var netQty: BigDecimal,
        var effQty: BigDecimal,
        var matCost: BigDecimal,
        var netWeight: BigDecimal,
        var grossWeight: BigDecimal,
        val unitCost: BigDecimal,
        val unitWeightKg: BigDecimal,
        var occurrenceCount: Int
    )

    private class InternalRoutingAcc(
        val bomId: String,
        val bomNo: String,
        val itemName: String,
        val level: Int,
        var cumEffQty: BigDecimal,
        var insideCost: BigDecimal,
        var subcontractCost: BigDecimal,
        val steps: List<MultiLevelBomStep>
    )

    fun evaluateMultiLevelBomRollup(
        rootItemName: String,
        rootQty: Double = 1.0,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>,
        maxDepth: Int = DEFAULT_MAX_DEPTH
    ): BomRollupReport {
        val safeMaxDepth = maxDepth.coerceAtLeast(1)
        val rootQtyDec = if (rootQty.isFinite() && rootQty > 0.0) bd(rootQty) else BigDecimal.ONE
        val engBoms = MrpAndBomTreeEngine.extractEngineeringBoms(bomDefinitions)

        val flatNodes = mutableListOf<BomRollupNode>()
        val leafMap = linkedMapOf<String, InternalLeafAcc>()
        val routingMap = linkedMapOf<String, InternalRoutingAcc>()
        val cyclePaths = mutableListOf<List<String>>()
        val warnings = mutableListOf<BomRollupWarning>()
        val seenWarningKeys = mutableSetOf<String>()
        var anyDepthTruncated = false

        fun pushWarning(w: BomRollupWarning) {
            val key = "${w.code}|${w.itemName}|${w.path.joinToString(">")}"
            if (seenWarningKeys.add(key)) {
                warnings += w
            }
        }

        fun buildNode(
            name: String,
            code: String,
            level: Int,
            pathId: String,
            qtyPerParentDec: BigDecimal,
            scrapPctDec: BigDecimal,
            lineUnitCostDec: BigDecimal,
            lineWeightDec: BigDecimal,
            lineWeightUom: String,
            cumNetDec: BigDecimal,
            cumEffDec: BigDecimal,
            stageUsed: String,
            preferredBomId: String,
            ancestorKeys: Set<String>,
            ancestorNames: List<String>
        ): InternalRollupResult {
            val normKey = name.trim().lowercase(Locale.US)
            val normCode = code.trim().lowercase(Locale.US)
            val item = items.firstOrNull {
                it.itemName.trim().lowercase(Locale.US) == normKey ||
                    (normCode.isNotEmpty() && it.itemCode.trim().lowercase(Locale.US) == normCode)
            }
            val displayName = item?.itemName ?: name
            val displayCode = item?.itemCode?.ifBlank { code } ?: code.ifBlank { "-" }
            val policy = item?.let { EnterpriseUpgradeEngine.parseItemPolicyMeta(it) }
            val bom = MrpAndBomTreeEngine.findBomForTarget(name, code, items, engBoms, preferredBomId)
            val hdr = MrpAndBomTreeEngine.parseMultiLevelHeaderMeta(bom)
            val steps = MrpAndBomTreeEngine.extractRoutingStepsFromBom(bom, item, items)
            val hasSub = steps.any { it.executionType == "SUBCONTRACT" }

            val isCycle = normKey in ancestorKeys
            val cyclePath = if (isCycle) ancestorNames + displayName else emptyList()
            val nextAncestorKeys = ancestorKeys + normKey
            val nextAncestorNames = ancestorNames + displayName

            val scrapFactor = BigDecimal.ONE.add(scrapPctDec.divide(HUNDRED, INTERNAL_SCALE, RoundingMode.HALF_UP))
            val effectiveQtyPerParentDec = qtyPerParentDec.multiply(scrapFactor).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)

            val itemPriceDec = bd((item?.price ?: 0.0).coerceAtLeast(0.0))
            val resolvedUnitCostDec = if (lineUnitCostDec > BigDecimal.ZERO) lineUnitCostDec else itemPriceDec

            val resolvedUnitWeightDec = when {
                lineWeightDec > BigDecimal.ZERO -> {
                    val (factor, known) = resolveMassToKgFactor(lineWeightUom)
                    if (!known) {
                        pushWarning(
                            BomRollupWarning(
                                code = "UNKNOWN_WEIGHT_UOM",
                                severity = "WARNING",
                                itemName = displayName,
                                message = "Unknown weight UOM \"$lineWeightUom\" on \"$displayName\" — treated as KG.",
                                path = nextAncestorNames
                            )
                        )
                    }
                    lineWeightDec.multiply(factor).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                }
                (item?.weightKg ?: 0.0) > 0.0 -> bd(item!!.weightKg)
                else -> BigDecimal.ZERO
            }

            if (isCycle) {
                cyclePaths += cyclePath
                pushWarning(
                    BomRollupWarning(
                        code = "BOM_CYCLE",
                        severity = "ERROR",
                        itemName = displayName,
                        message = "Circular BOM dependency detected: ${cyclePath.joinToString(" -> ")}",
                        path = cyclePath
                    )
                )
            }

            val parsedLines = if (bom != null) Phase3Engines.parseBomLines(bom.bomLinesJson) else emptyList()
            val hasExpandableChildren = bom != null && parsedLines.isNotEmpty() && !isCycle
            val isDepthTruncated = hasExpandableChildren && level >= safeMaxDepth
            if (isDepthTruncated) {
                anyDepthTruncated = true
                pushWarning(
                    BomRollupWarning(
                        code = "DEPTH_CAP_REACHED",
                        severity = "WARNING",
                        itemName = displayName,
                        message = "BOM depth cap ($safeMaxDepth) reached at \"$displayName\" (${hdr.bomNumber}). Sub-components not expanded further.",
                        path = nextAncestorNames
                    )
                )
            }

            val childResults = mutableListOf<InternalRollupResult>()
            if (hasExpandableChildren && !isDepthTruncated) {
                parsedLines.forEachIndexed { idx, ln ->
                    val lineQty = bd(ln.qtyPerValve.takeIf { it.isFinite() && it > 0.0 } ?: 0.0)
                    val rawScrap = (ln.scrapAllowancePct.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0)
                    val lineScrap = bd(rawScrap)
                    val lineScrapFactor = BigDecimal.ONE.add(lineScrap.divide(HUNDRED, INTERNAL_SCALE, RoundingMode.HALF_UP))
                    val childEffPerParent = lineQty.multiply(lineScrapFactor).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    val childCumNet = cumNetDec.multiply(lineQty).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    val childCumEff = cumEffDec.multiply(childEffPerParent).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    val childUnitCost = bd((ln.unitCost.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0))
                    val childUnitWeight = bd((ln.unitWeightKg.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0))

                    childResults += buildNode(
                        name = ln.partName,
                        code = ln.partCode,
                        level = level + 1,
                        pathId = "$pathId.$idx",
                        qtyPerParentDec = lineQty,
                        scrapPctDec = lineScrap,
                        lineUnitCostDec = childUnitCost,
                        lineWeightDec = childUnitWeight,
                        lineWeightUom = ln.weightUom.ifBlank { "KG" },
                        cumNetDec = childCumNet,
                        cumEffDec = childCumEff,
                        stageUsed = ln.stageUsed,
                        preferredBomId = ln.childBomId,
                        ancestorKeys = nextAncestorKeys,
                        ancestorNames = nextAncestorNames
                    )
                }
            }

            val children = childResults.map { it.node }
            val procurementType = when {
                children.isNotEmpty() -> "MANUFACTURE"
                policy != null -> policy.procurementType
                item?.itemType == "RAW_MATERIAL" -> "PURCHASE"
                else -> "MANUFACTURE"
            }
            val execType = when {
                procurementType == "PURCHASE" -> "PURCHASE"
                hasSub -> "SUBCONTRACT"
                else -> "INSIDE"
            }

            var materialDec = BigDecimal.ZERO
            var insideDec = BigDecimal.ZERO
            var subcontractDec = BigDecimal.ZERO
            var netWeightDec = BigDecimal.ZERO
            var grossWeightDec = BigDecimal.ZERO

            if (!isCycle) {
                var ownInsidePerUnit = BigDecimal.ZERO
                var ownSubPerUnit = BigDecimal.ZERO
                if (bom != null && steps.isNotEmpty()) {
                    steps.forEach { st ->
                        val stCost = bd((st.processCost.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0))
                        if (st.executionType == "SUBCONTRACT") {
                            ownSubPerUnit = ownSubPerUnit.add(stCost)
                        } else {
                            ownInsidePerUnit = ownInsidePerUnit.add(stCost)
                        }
                    }
                    val ownInsideScaled = cumEffDec.multiply(ownInsidePerUnit).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    val ownSubScaled = cumEffDec.multiply(ownSubPerUnit).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    insideDec = insideDec.add(ownInsideScaled)
                    subcontractDec = subcontractDec.add(ownSubScaled)

                    val rKey = bom.id.ifBlank { "${level}_${hdr.bomNumber.ifBlank { displayName }}" }
                    val existingRouting = routingMap[rKey]
                    if (existingRouting != null) {
                        existingRouting.cumEffQty = existingRouting.cumEffQty.add(cumEffDec)
                        existingRouting.insideCost = existingRouting.insideCost.add(ownInsideScaled)
                        existingRouting.subcontractCost = existingRouting.subcontractCost.add(ownSubScaled)
                    } else {
                        routingMap[rKey] = InternalRoutingAcc(
                            bomId = bom.id,
                            bomNo = hdr.bomNumber.ifBlank { bom.drawingNo.ifBlank { displayCode } },
                            itemName = displayName,
                            level = level,
                            cumEffQty = cumEffDec,
                            insideCost = ownInsideScaled,
                            subcontractCost = ownSubScaled,
                            steps = steps
                        )
                    }
                }

                if (childResults.isNotEmpty()) {
                    var childNetWt = BigDecimal.ZERO
                    var childGrossWt = BigDecimal.ZERO
                    childResults.forEach { cr ->
                        materialDec = materialDec.add(cr.materialDec)
                        insideDec = insideDec.add(cr.insideDec)
                        subcontractDec = subcontractDec.add(cr.subcontractDec)
                        childNetWt = childNetWt.add(cr.netWeightDec)
                        childGrossWt = childGrossWt.add(cr.grossWeightDec)
                    }
                    if (childGrossWt > BigDecimal.ZERO || childNetWt > BigDecimal.ZERO) {
                        netWeightDec = childNetWt
                        grossWeightDec = childGrossWt
                    } else if (resolvedUnitWeightDec > BigDecimal.ZERO) {
                        netWeightDec = cumNetDec.multiply(resolvedUnitWeightDec).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                        grossWeightDec = cumEffDec.multiply(resolvedUnitWeightDec).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    }
                } else {
                    materialDec = cumEffDec.multiply(resolvedUnitCostDec).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    netWeightDec = cumNetDec.multiply(resolvedUnitWeightDec).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)
                    grossWeightDec = cumEffDec.multiply(resolvedUnitWeightDec).setScale(INTERNAL_SCALE, RoundingMode.HALF_UP)

                    if (resolvedUnitCostDec.compareTo(BigDecimal.ZERO) == 0) {
                        pushWarning(
                            BomRollupWarning(
                                code = "MISSING_COST",
                                severity = "WARNING",
                                itemName = displayName,
                                message = "Zero unit cost on leaf component \"$displayName\".",
                                path = nextAncestorNames
                            )
                        )
                    }
                    if (resolvedUnitWeightDec.compareTo(BigDecimal.ZERO) == 0) {
                        pushWarning(
                            BomRollupWarning(
                                code = "MISSING_WEIGHT",
                                severity = "WARNING",
                                itemName = displayName,
                                message = "Zero unit weight on leaf component \"$displayName\".",
                                path = nextAncestorNames
                            )
                        )
                    }

                    val leafUom = item?.uom?.ifBlank { "NOS" } ?: "NOS"
                    val leafKey = "$normKey|${displayCode.trim().lowercase(Locale.US)}|${leafUom.trim().lowercase(Locale.US)}"
                    val existingLeaf = leafMap[leafKey]
                    if (existingLeaf != null) {
                        existingLeaf.netQty = existingLeaf.netQty.add(cumNetDec)
                        existingLeaf.effQty = existingLeaf.effQty.add(cumEffDec)
                        existingLeaf.matCost = existingLeaf.matCost.add(materialDec)
                        existingLeaf.netWeight = existingLeaf.netWeight.add(netWeightDec)
                        existingLeaf.grossWeight = existingLeaf.grossWeight.add(grossWeightDec)
                        existingLeaf.occurrenceCount += 1
                    } else {
                        leafMap[leafKey] = InternalLeafAcc(
                            itemName = displayName,
                            partCode = displayCode,
                            uom = leafUom,
                            componentType = item?.itemType ?: if (level == 0) "FINISH_GOODS" else "RAW_MATERIAL",
                            procurementType = procurementType,
                            netQty = cumNetDec,
                            effQty = cumEffDec,
                            matCost = materialDec,
                            netWeight = netWeightDec,
                            grossWeight = grossWeightDec,
                            unitCost = resolvedUnitCostDec,
                            unitWeightKg = resolvedUnitWeightDec,
                            occurrenceCount = 1
                        )
                    }
                }
            }

            val totalNodeCostDec = materialDec.add(insideDec).add(subcontractDec)

            val node = BomRollupNode(
                nodeId = "L${level}_$pathId",
                level = level,
                itemName = displayName,
                partCode = displayCode,
                componentType = item?.itemType ?: if (level == 0) "FINISH_GOODS" else "RAW_MATERIAL",
                procurementType = procurementType,
                executionType = execType,
                uom = item?.uom?.ifBlank { "NOS" } ?: "NOS",
                stageUsed = stageUsed,
                childBomId = bom?.id.orEmpty(),
                childBomNo = if (bom != null) hdr.bomNumber else "",
                leadTimeDays = policy?.leadTimeDays ?: hdr.leadTimeDays,
                qtyPerParent = bdRound(qtyPerParentDec, QTY_SCALE),
                scrapAllowancePct = bdRound(scrapPctDec, PCT_SCALE),
                effectiveQtyPerParent = bdRound(effectiveQtyPerParentDec, QTY_SCALE),
                cumulativeNetQty = bdRound(cumNetDec, QTY_SCALE),
                cumulativeEffectiveQty = bdRound(cumEffDec, QTY_SCALE),
                unitCost = bdRound(resolvedUnitCostDec, COST_SCALE),
                unitWeightKg = bdRound(resolvedUnitWeightDec, WEIGHT_SCALE),
                materialCost = bdRound(materialDec, COST_SCALE),
                routingInsideCost = bdRound(insideDec, COST_SCALE),
                routingSubcontractCost = bdRound(subcontractDec, COST_SCALE),
                rolledUpTotalCost = bdRound(totalNodeCostDec, COST_SCALE),
                rolledUpNetWeightKg = bdRound(netWeightDec, WEIGHT_SCALE),
                rolledUpGrossWeightKg = bdRound(grossWeightDec, WEIGHT_SCALE),
                isCycle = isCycle,
                cyclePath = cyclePath,
                isDepthTruncated = isDepthTruncated,
                children = children
            )

            return InternalRollupResult(
                node = node,
                materialDec = materialDec,
                insideDec = insideDec,
                subcontractDec = subcontractDec,
                netWeightDec = netWeightDec,
                grossWeightDec = grossWeightDec
            )
        }

        val rootRes = buildNode(
            name = rootItemName,
            code = "",
            level = 0,
            pathId = "0",
            qtyPerParentDec = BigDecimal.ONE,
            scrapPctDec = BigDecimal.ZERO,
            lineUnitCostDec = BigDecimal.ZERO,
            lineWeightDec = BigDecimal.ZERO,
            lineWeightUom = "KG",
            cumNetDec = rootQtyDec,
            cumEffDec = rootQtyDec,
            stageUsed = "Final Assembly",
            preferredBomId = "",
            ancestorKeys = emptySet(),
            ancestorNames = emptyList()
        )

        fun walkFlat(n: BomRollupNode) {
            flatNodes += n
            n.children.forEach(::walkFlat)
        }
        walkFlat(rootRes.node)

        val flattenedMaterials = leafMap.values.map { l ->
            BomFlattenedMaterialRow(
                itemName = l.itemName,
                partCode = l.partCode,
                uom = l.uom,
                componentType = l.componentType,
                procurementType = l.procurementType,
                totalNetQty = bdRound(l.netQty, QTY_SCALE),
                totalEffectiveQty = bdRound(l.effQty, QTY_SCALE),
                unitCost = bdRound(l.unitCost, COST_SCALE),
                totalMaterialCost = bdRound(l.matCost, COST_SCALE),
                unitWeightKg = bdRound(l.unitWeightKg, WEIGHT_SCALE),
                totalNetWeightKg = bdRound(l.netWeight, WEIGHT_SCALE),
                totalGrossWeightKg = bdRound(l.grossWeight, WEIGHT_SCALE),
                occurrenceCount = l.occurrenceCount
            )
        }

        val routingGroups = routingMap.values.map { g ->
            BomRoutingGroupRollup(
                bomId = g.bomId,
                bomNo = g.bomNo,
                itemName = g.itemName,
                level = g.level,
                cumulativeEffectiveQty = bdRound(g.cumEffQty, QTY_SCALE),
                insideCost = bdRound(g.insideCost, COST_SCALE),
                subcontractCost = bdRound(g.subcontractCost, COST_SCALE),
                totalProcessCost = bdRound(g.insideCost.add(g.subcontractCost), COST_SCALE),
                steps = g.steps
            )
        }

        val totalProcessDec = rootRes.insideDec.add(rootRes.subcontractDec)
        val grandTotalDec = rootRes.materialDec.add(totalProcessDec)

        return BomRollupReport(
            rootItemName = rootRes.node.itemName,
            rootQty = bdRound(rootQtyDec, QTY_SCALE),
            maxDepth = safeMaxDepth,
            root = rootRes.node,
            flatNodes = flatNodes,
            flattenedMaterials = flattenedMaterials,
            routingGroups = routingGroups,
            materialCost = bdRound(rootRes.materialDec, COST_SCALE),
            insideProcessCost = bdRound(rootRes.insideDec, COST_SCALE),
            subcontractProcessCost = bdRound(rootRes.subcontractDec, COST_SCALE),
            totalProcessCost = bdRound(totalProcessDec, COST_SCALE),
            totalCost = bdRound(grandTotalDec, COST_SCALE),
            unitCost = bdRound(grandTotalDec.divide(rootQtyDec, INTERNAL_SCALE, RoundingMode.HALF_UP), COST_SCALE),
            netWeightKg = bdRound(rootRes.netWeightDec, WEIGHT_SCALE),
            grossWeightKg = bdRound(rootRes.grossWeightDec, WEIGHT_SCALE),
            unitNetWeightKg = bdRound(rootRes.netWeightDec.divide(rootQtyDec, INTERNAL_SCALE, RoundingMode.HALF_UP), WEIGHT_SCALE),
            unitGrossWeightKg = bdRound(rootRes.grossWeightDec.divide(rootQtyDec, INTERNAL_SCALE, RoundingMode.HALF_UP), WEIGHT_SCALE),
            hasCycle = cyclePaths.isNotEmpty(),
            cyclePaths = cyclePaths,
            isDepthTruncated = anyDepthTruncated,
            warnings = warnings
        )
    }
}
