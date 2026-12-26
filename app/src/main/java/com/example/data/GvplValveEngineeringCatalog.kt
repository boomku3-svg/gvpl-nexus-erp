package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round

data class ValveRoutingStep(
    val stage: String,
    val days: Double,
    val outsourced: Boolean = false
)

data class ItemEngineeringMeta(
    val valveType: String = "",
    val size: String = "",
    val pressureClass: String = "",
    val endConnection: String = "",
    val rmWeightKgPerPc: Double = 0.0,
    val totalRoutingDays: Double = 0.0,
    val routingSteps: List<ValveRoutingStep> = emptyList()
)

data class ValveTypeSpec(
    val code: String,
    val label: String,
    val family: String,
    val categoryName: String,
    val baseWeightKg15mm: Double,
    val defaultRouting: List<ValveRoutingStep>,
    val trimComponents: List<String>
)

data class ValveTemplateResult(
    val suggestedCode: String,
    val suggestedName: String,
    val categoryName: String,
    val hsnCode: String,
    val estimatedWeightKg: Double,
    val rmWeightKgPerPc: Double,
    val bomLines: List<BomLine>,
    val meta: ItemEngineeringMeta
)

data class ExplodedBomComponent(
    val itemName: String,
    val item: ItemRecord?,
    val requiredQty: Double,
    val uom: String,
    val level: Int,
    val sourceType: String, // RAW_MATERIAL, CONSUMABLE, SEMI_FINISH, PACKING_MATERIAL, UNCATALOGED
    val parentName: String
)

object GvplValveEngineeringCatalog {
    const val ENG_META_PREFIX = "@ENG_META::"

    val pressureClasses = listOf(
        "150#", "300#", "600#", "800#", "900#", "1500#", "2500#", "3000#", "6000#",
        "PN10", "PN16", "PN25", "PN40"
    )

    val valveSizes = listOf(
        "15MM", "20MM", "25MM", "32MM", "40MM", "50MM", "65MM", "80MM",
        "100MM", "125MM", "150MM", "200MM", "250MM", "300MM", "400MM", "500MM", "600MM"
    )

    val endConnections = listOf(
        "SW (Socket Weld)",
        "NPT Screwed",
        "BSP Screwed",
        "BW (Butt Weld)",
        "RF Flanged",
        "RTJ Flanged",
        "Wafer",
        "Lug",
        "Tri-Clamp"
    )

    private val forgedRouting = listOf(
        ValveRoutingStep("Round Bar Cutting", 1.0, outsourced = true),
        ValveRoutingStep("Closed-Die Forging & HT", 3.0, outsourced = true),
        ValveRoutingStep("Rough CNC Turning", 1.5, outsourced = false),
        ValveRoutingStep("Finish CNC / VMC Machining", 2.0, outsourced = false),
        ValveRoutingStep("Drilling & Tapping", 1.0, outsourced = false),
        ValveRoutingStep("Seat Lapping / Stellite", 1.0, outsourced = false),
        ValveRoutingStep("Valve Assembly", 1.0, outsourced = false),
        ValveRoutingStep("Hydro / Pneumatic QC Test", 1.0, outsourced = false),
        ValveRoutingStep("Painting, Tagging & Packing", 1.0, outsourced = false)
    )

    private val ballRouting = listOf(
        ValveRoutingStep("Bar Cutting & Forging", 2.5, outsourced = true),
        ValveRoutingStep("CNC Body & End Piece Machining", 2.0, outsourced = false),
        ValveRoutingStep("Ball Grinding & Mirror Lapping", 1.5, outsourced = true),
        ValveRoutingStep("Drilling & Stem Slot Milling", 1.0, outsourced = false),
        ValveRoutingStep("PTFE Seat & Valve Assembly", 1.0, outsourced = false),
        ValveRoutingStep("API 598 Hydro & Air Test", 1.0, outsourced = false),
        ValveRoutingStep("Painting & Export Packing", 1.0, outsourced = false)
    )

    private val castRouting = listOf(
        ValveRoutingStep("Casting Procurement / Shot Blast", 3.0, outsourced = true),
        ValveRoutingStep("VTL / CNC Body Machining", 2.0, outsourced = false),
        ValveRoutingStep("Flange Drilling & Face Grooving", 1.0, outsourced = false),
        ValveRoutingStep("Disc / Trim Assembly", 1.0, outsourced = false),
        ValveRoutingStep("Hydro Shell & Seat QC Test", 1.0, outsourced = false),
        ValveRoutingStep("Epoxy Painting & Packing", 1.0, outsourced = false)
    )

    val valveTypes: List<ValveTypeSpec> = listOf(
        ValveTypeSpec("FBBV", "FB BALL", "Ball", "BALL VALVE", 2.4, ballRouting, listOf("Mirror Ball", "PTFE Seat Ring", "Anti-Blowout Stem", "Lever Handle")),
        ValveTypeSpec("RBBV", "RB BALL", "Ball", "BALL VALVE", 2.0, ballRouting, listOf("Reduced Bore Ball", "PTFE Seat Ring", "Stem", "Lever Handle")),
        ValveTypeSpec("WFBV", "WAFER BALL", "Ball", "BALL VALVE", 2.8, ballRouting, listOf("Wafer Body", "SS Ball", "PTFE Seat Ring", "Stem")),
        ValveTypeSpec("BALL", "BALL", "Ball", "BALL VALVE", 2.2, ballRouting, listOf("Machined Ball", "PTFE Seat Ring", "Stem", "Gland Nut")),
        ValveTypeSpec("GATE", "GATE", "Gate", "GATE VALVE", 2.6, forgedRouting, listOf("Solid Wedge", "Rising Stem", "Seat Ring", "Handwheel")),
        ValveTypeSpec("FBGV", "FB GATE", "Gate", "GATE VALVE", 3.0, forgedRouting, listOf("Full Bore Wedge", "Rising Stem", "Seat Ring", "Handwheel")),
        ValveTypeSpec("GBGV", "GB GATE", "Gate", "GATE VALVE", 3.2, forgedRouting, listOf("Flexible Wedge", "OS&Y Stem", "Backseat Bush", "Handwheel")),
        ValveTypeSpec("KNGV", "KNIFE GATE", "Gate", "KNIFE GATE VALVE", 5.5, castRouting, listOf("Knife Gate Blade", "Elastomer Seat", "Yoke & Stem", "Handwheel")),
        ValveTypeSpec("GLOB", "GLOBE", "Globe", "GLOBE VALVE", 2.8, forgedRouting, listOf("Conical Plug Disc", "Globe Stem", "Seat Ring", "Handwheel")),
        ValveTypeSpec("FBGL", "FB GLOBE", "Globe", "GLOBE VALVE", 3.1, forgedRouting, listOf("Full Bore Plug", "Globe Stem", "Seat Ring", "Handwheel")),
        ValveTypeSpec("YGLB", "Y-GLOBE", "Globe", "Y-GLOBE VALVE", 3.4, forgedRouting, listOf("Y-Pattern Body", "Parabolic Plug", "Rising Stem", "Handwheel")),
        ValveTypeSpec("YFGL", "Y-FB GLOBE", "Globe", "Y-GLOBE VALVE", 3.8, forgedRouting, listOf("Y-Pattern FB Body", "Parabolic Plug", "Rising Stem", "Handwheel")),
        ValveTypeSpec("NDGL", "NEEDLE GLOBE", "Globe", "NEEDLE VALVE", 1.8, forgedRouting, listOf("Needle Tip Stem", "Bonnet Nut", "PTFE Packing", "T-Bar Handle")),
        ValveTypeSpec("FNDG", "FB NEEDLE GLOBE", "Globe", "NEEDLE VALVE", 2.0, forgedRouting, listOf("FB Needle Stem", "Bonnet Union", "Grafoil Packing", "T-Bar Handle")),
        ValveTypeSpec("NDLV", "NEEDLE VALVE", "Needle", "NEEDLE VALVE", 1.2, forgedRouting, listOf("Bar Stock Body", "Non-Rotating Needle Tip", "PTFE Packing", "T-Handle")),
        ValveTypeSpec("CHKV", "CHECK", "Check", "LIFT CHECK VALVE", 2.3, forgedRouting, listOf("Piston Disc", "Check Spring", "Cover Gasket", "Seat Ring")),
        ValveTypeSpec("FBCK", "FB CHECK", "Check", "LIFT CHECK VALVE", 2.6, forgedRouting, listOf("Full Bore Disc", "Inconel Spring", "Bolted Cover", "Seat Ring")),
        ValveTypeSpec("SWCK", "SWING CHECK", "Check", "SWING CHECK VALVE", 3.4, castRouting, listOf("Swing Disc", "Hinge Arm & Pin", "Bolted Cover", "Seat Ring")),
        ValveTypeSpec("FLPN", "FLAP NRV", "Check", "SWING CHECK VALVE", 2.8, castRouting, listOf("Flap Disc", "Hinge Pin", "Elastomer Seal")),
        ValveTypeSpec("DLNV", "DUAL NRV", "Check", "WAFER CHECK VALVE", 3.6, castRouting, listOf("Dual Plate Disc Pair", "Torsion Spring", "Hinge & Stop Pin")),
        ValveTypeSpec("BLCK", "BALL CHECK", "Check", "LIFT CHECK VALVE", 2.4, forgedRouting, listOf("Precision Check Ball", "Bolted Cap", "Seat Ring")),
        ValveTypeSpec("NRVS", "NRV SPRING", "Check", "LIFT CHECK VALVE", 1.9, forgedRouting, listOf("Spring Loaded Disc", "SS316 Compression Spring", "Seat Ring")),
        ValveTypeSpec("WFCK", "WAFER CHECK", "Check", "WAFER CHECK VALVE", 2.2, castRouting, listOf("Wafer Disc", "SS Spring", "O-Ring Seal")),
        ValveTypeSpec("PSTN", "PISTON", "Piston", "GLOBE VALVE", 3.0, forgedRouting, listOf("SS Piston", "Lantern Bush", "Graphite Valve Rings", "Handwheel")),
        ValveTypeSpec("BTFY", "BUTTERFLY", "Butterfly", "BUTTERFLY VALVE", 4.2, castRouting, listOf("Butterfly Disc", "EPDM/PTFE Liner", "Through Shaft", "Gear/Lever")),
        ValveTypeSpec("STTP", "STEAM TRAP", "Trap", "STEAM TRAP", 1.6, forgedRouting, listOf("Thermodynamic Disc", "Integral Strainer Screen", "Top Cap")),
        ValveTypeSpec("TDTP", "TD TRAPE", "Trap", "STEAM TRAP", 1.5, forgedRouting, listOf("Lapped TD Disc", "SS Mesh Strainer", "Insulated Cap")),
        ValveTypeSpec("YSTR", "Y-STRAINER", "Strainer", "Y-STRAINER", 2.4, castRouting, listOf("SS316 Perforated Screen", "Drain Plug", "Cover Gasket")),
        ValveTypeSpec("BKST", "BUCKET STRAINER", "Strainer", "BASKET STRAINER", 4.8, castRouting, listOf("Bucket Filter Basket", "Bolted Cover", "Drain Plug")),
        ValveTypeSpec("BSST", "BASKET STRAINER", "Strainer", "BASKET STRAINER", 5.2, castRouting, listOf("SS316 Mesh Basket", "Quick-Open Cover", "Vent & Drain Plug")),
        ValveTypeSpec("SPRV", "SAFETY & PRESSURE RELIEF", "Safety", "SAFETY RELIEF VALVE", 3.5, forgedRouting, listOf("Nozzle Seat", "Pop Disc & Guide", "Calibrated Alloy Spring", "Adjusting Screw")),
        ValveTypeSpec("DPHM", "DIAPHRAGM", "Diaphragm", "DIAPHRAGM VALVE", 3.2, castRouting, listOf("PTFE/EPDM Diaphragm", "Compressor & Spindle", "Bonnet & Handwheel")),
        ValveTypeSpec("IGLS", "GLASS / INLINE GLASS", "Sight Glass", "SIGHT GLASS", 2.5, castRouting, listOf("Borosilicate Sight Glass", "PTFE Cushion Gasket", "Tie Bolts")),
        ValveTypeSpec("TSPR", "TEST & SPARE", "Spares", "TEST & SPARE", 1.0, listOf(
            ValveRoutingStep("CNC Precision Machining", 1.5, outsourced = false),
            ValveRoutingStep("Dimensional & Hardness QC", 0.5, outsourced = false),
            ValveRoutingStep("Packing", 0.5, outsourced = false)
        ), listOf("Spare Trim Kit", "Gasket & Packing Set"))
    )

    fun parseEngMeta(rawBomSummary: String?): ItemEngineeringMeta {
        if (rawBomSummary.isNullOrBlank()) return ItemEngineeringMeta()
        val metaLine = rawBomSummary.lines()
            .map { it.trim() }
            .firstOrNull { it.startsWith(ENG_META_PREFIX) }
            ?: return ItemEngineeringMeta()
        val jsonStr = metaLine.removePrefix(ENG_META_PREFIX).trim()
        return runCatching {
            val obj = JSONObject(jsonStr)
            val stepsArr = obj.optJSONArray("routing") ?: JSONArray()
            val steps = buildList {
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optJSONObject(i) ?: continue
                    val stage = s.optString("stage").trim()
                    if (stage.isNotBlank()) {
                        add(
                            ValveRoutingStep(
                                stage = stage,
                                days = s.optDouble("days", 1.0).coerceAtLeast(0.0),
                                outsourced = s.optBoolean("outsourced", false)
                            )
                        )
                    }
                }
            }
            val totalDays = obj.optDouble("totalDays", steps.sumOf { it.days })
            ItemEngineeringMeta(
                valveType = obj.optString("valveType", ""),
                size = obj.optString("size", ""),
                pressureClass = obj.optString("pressureClass", ""),
                endConnection = obj.optString("endConnection", ""),
                rmWeightKgPerPc = obj.optDouble("rmWeightKgPerPc", 0.0).coerceAtLeast(0.0),
                totalRoutingDays = totalDays.coerceAtLeast(0.0),
                routingSteps = steps
            )
        }.getOrDefault(ItemEngineeringMeta())
    }

    fun serializeBomWithMeta(lines: List<BomLine>, meta: ItemEngineeringMeta?): String {
        val base = BomSerializer.serialize(lines)
        if (meta == null || (
                meta.valveType.isBlank() &&
                    meta.size.isBlank() &&
                    meta.pressureClass.isBlank() &&
                    meta.endConnection.isBlank() &&
                    meta.rmWeightKgPerPc <= 0.0 &&
                    meta.totalRoutingDays <= 0.0 &&
                    meta.routingSteps.isEmpty()
                )
        ) {
            return base
        }
        val obj = JSONObject().apply {
            if (meta.valveType.isNotBlank()) put("valveType", meta.valveType)
            if (meta.size.isNotBlank()) put("size", meta.size)
            if (meta.pressureClass.isNotBlank()) put("pressureClass", meta.pressureClass)
            if (meta.endConnection.isNotBlank()) put("endConnection", meta.endConnection)
            if (meta.rmWeightKgPerPc > 0.0) put("rmWeightKgPerPc", round2(meta.rmWeightKgPerPc))
            val computedTotal = if (meta.totalRoutingDays > 0.0) meta.totalRoutingDays else meta.routingSteps.sumOf { it.days }
            if (computedTotal > 0.0) put("totalDays", round2(computedTotal))
            if (meta.routingSteps.isNotEmpty()) {
                val arr = JSONArray()
                meta.routingSteps.forEach { st ->
                    arr.put(
                        JSONObject().apply {
                            put("stage", st.stage)
                            put("days", round2(st.days))
                            put("outsourced", st.outsourced)
                        }
                    )
                }
                put("routing", arr)
            }
        }
        val metaLine = "$ENG_META_PREFIX$obj"
        return listOf(base, metaLine).filter { it.isNotBlank() }.joinToString("\n").take(7800)
    }

    fun buildValveTemplate(
        valveTypeLabel: String,
        size: String,
        pressureClass: String,
        endConnection: String,
        materialGrade: String
    ): ValveTemplateResult {
        val spec = valveTypes.firstOrNull { it.label.equals(valveTypeLabel, true) } ?: valveTypes.first()
        val cleanSize = size.ifBlank { "15MM" }.uppercase()
        val cleanClass = pressureClass.ifBlank { "800#" }.uppercase()
        val cleanEnd = endConnection.ifBlank { "SW (Socket Weld)" }
        val endShort = cleanEnd.substringBefore(" ").uppercase()
        val cleanGrade = materialGrade.ifBlank { "ASTM A 105" }
        val gradeShort = cleanGrade
            .replace("ASTM A ", "A", true)
            .replace("Gr. ", "", true)
            .replace("TYPE ", "", true)
            .trim()
            .take(12)

        val sizeMm = cleanSize.filter { it.isDigit() }.toDoubleOrNull() ?: 15.0
        val sizeFactor = max(1.0, (sizeMm / 15.0) * 0.85)
        val classNum = cleanClass.filter { it.isDigit() }.toDoubleOrNull() ?: 800.0
        val classFactor = when {
            classNum >= 2500 -> 1.85
            classNum >= 1500 -> 1.55
            classNum >= 800 -> 1.25
            classNum >= 300 -> 1.05
            else -> 0.90
        }
        val finishedWeight = round2(spec.baseWeightKg15mm * sizeFactor * classFactor)
        val rawBarWeight = round2(finishedWeight * 1.48) // ~32% forging + machining allowance

        val prefix = "$cleanSize ${spec.label} $cleanClass $gradeShort"
        val suggestedName = "$cleanSize ${spec.label} VALVE $cleanClass $gradeShort $endShort".replace("VALVE VALVE", "VALVE")
        val suggestedCode = "${spec.code}-${cleanSize.removeSuffix("MM")}-${cleanClass.replace("#", "")}-${endShort.take(3)}"

        val lines = mutableListOf<BomLine>()
        lines += BomLine("$prefix BODY (MACHINED SFG)", 1.0)
        if (spec.family != "Butterfly" && spec.family != "Sight Glass") {
            lines += BomLine("$prefix BONNET / COVER (SFG)", 1.0)
        }
        spec.trimComponents.forEach { comp ->
            lines += BomLine("$cleanSize $comp ($gradeShort)", 1.0)
        }
        lines += BomLine("STUD BOLTS & NUTS ($cleanSize $cleanClass)", if (sizeMm >= 50) 8.0 else 4.0)
        lines += BomLine("SPIRAL WOUND GASKET & GRAFOIL PACKING ($cleanSize $cleanClass)", 1.0)
        lines += BomLine("RAW ROUND BAR / FORGING ($cleanGrade) [KG]", rawBarWeight)
        lines += BomLine("EXPORT BOX / WOODEN PACKING ($cleanSize)", 1.0)

        val scaledRouting = spec.defaultRouting.map { st ->
            val factor = if (sizeMm >= 100) 1.35 else if (sizeMm >= 50) 1.15 else 1.0
            st.copy(days = round2(ceil(st.days * factor * 2.0) / 2.0))
        }
        val totalDays = round2(scaledRouting.sumOf { it.days })

        return ValveTemplateResult(
            suggestedCode = suggestedCode,
            suggestedName = suggestedName,
            categoryName = spec.categoryName,
            hsnCode = "84818030",
            estimatedWeightKg = finishedWeight,
            rmWeightKgPerPc = rawBarWeight,
            bomLines = lines,
            meta = ItemEngineeringMeta(
                valveType = spec.label,
                size = cleanSize,
                pressureClass = cleanClass,
                endConnection = cleanEnd,
                rmWeightKgPerPc = rawBarWeight,
                totalRoutingDays = totalDays,
                routingSteps = scaledRouting
            )
        )
    }

    /**
     * Multi-level BOM explosion: expands attached Product Groups, direct BOM lines,
     * and recursively expands any SEMI_FINISH / sub-assembly item that defines its own BOM.
     */
    fun explodeItemBomRecursive(
        rootItem: ItemRecord?,
        rootItemName: String,
        orderQty: Double,
        allItems: List<ItemRecord>
    ): List<ExplodedBomComponent> {
        val qty = orderQty.coerceAtLeast(0.0)
        if (qty <= 0.0) return emptyList()
        val itemByName = allItems.associateBy { it.itemName.trim().lowercase() }
        val resolvedRoot = rootItem ?: itemByName[rootItemName.trim().lowercase()]
        val results = mutableListOf<ExplodedBomComponent>()

        fun visit(item: ItemRecord, multiplier: Double, level: Int, path: Set<String>) {
            val key = item.itemName.trim().lowercase()
            if (key in path || level > 5) return
            val nextPath = path + key

            // 1. Expand attached Product Groups (kit BOMs)
            val groups = BomSerializer.parseGroups(item.groupName)
            groups.forEach { grpName ->
                val grp = allItems.firstOrNull {
                    it.itemType == "PRODUCT_GROUP" && it.itemName.equals(grpName, true)
                }
                if (grp != null) {
                    BomSerializer.parse(grp.bomSummary).forEach { line ->
                        val childQty = line.qty * multiplier
                        val childRec = itemByName[line.itemName.trim().lowercase()]
                        val childHasSubBom = childRec != null &&
                            (BomSerializer.parse(childRec.bomSummary).isNotEmpty() || BomSerializer.parseGroups(childRec.groupName).isNotEmpty())
                        results += ExplodedBomComponent(
                            itemName = line.itemName,
                            item = childRec,
                            requiredQty = round2(childQty),
                            uom = childRec?.uom?.ifBlank { guessUom(line.itemName) } ?: guessUom(line.itemName),
                            level = level,
                            sourceType = childRec?.itemType ?: guessSourceType(line.itemName),
                            parentName = grp.itemName
                        )
                        if (childHasSubBom && childRec != null) {
                            visit(childRec, childQty, level + 1, nextPath)
                        }
                    }
                }
            }

            // 2. Expand direct BOM lines
            BomSerializer.parse(item.bomSummary).forEach { line ->
                val childQty = line.qty * multiplier
                val childRec = itemByName[line.itemName.trim().lowercase()]
                val childHasSubBom = childRec != null &&
                    (BomSerializer.parse(childRec.bomSummary).isNotEmpty() || BomSerializer.parseGroups(childRec.groupName).isNotEmpty())
                results += ExplodedBomComponent(
                    itemName = line.itemName,
                    item = childRec,
                    requiredQty = round2(childQty),
                    uom = childRec?.uom?.ifBlank { guessUom(line.itemName) } ?: guessUom(line.itemName),
                    level = level,
                    sourceType = childRec?.itemType ?: guessSourceType(line.itemName),
                    parentName = item.itemName
                )
                if (childHasSubBom && childRec != null) {
                    visit(childRec, childQty, level + 1, nextPath)
                }
            }
        }

        if (resolvedRoot != null) {
            visit(resolvedRoot, qty, 1, emptySet())
        }

        // Aggregate duplicate component names cleanly while preserving first-seen level/parent
        val merged = linkedMapOf<String, ExplodedBomComponent>()
        results.forEach { comp ->
            val k = comp.itemName.trim().lowercase()
            val prev = merged[k]
            if (prev == null) {
                merged[k] = comp
            } else {
                merged[k] = prev.copy(requiredQty = round2(prev.requiredQty + comp.requiredQty))
            }
        }
        return merged.values.toList()
    }

    private fun guessUom(name: String): String {
        val up = name.uppercase()
        return if (up.contains("[KG]") || up.contains("ROUND BAR") || up.contains("BILLET") || up.contains("SCRAP") || up.contains("BHUKKI")) "KGS" else "NOS"
    }

    private fun guessSourceType(name: String): String {
        val up = name.uppercase()
        return when {
            up.contains("ROUND BAR") || up.contains("FORGING") || up.contains("CASTING") || up.contains("BILLET") -> "RAW_MATERIAL"
            up.contains("BOX") || up.contains("CRATE") || up.contains("PACKING") -> "PACKING_MATERIAL"
            up.contains("BODY") || up.contains("BONNET") || up.contains("SFG") -> "SEMI_FINISH"
            up.contains("BOLT") || up.contains("GASKET") || up.contains("SPRING") || up.contains("PTFE") || up.contains("HANDLE") -> "CONSUMABLE"
            else -> "UNCATALOGED"
        }
    }

    val allLifecycleValveNames: List<String>
        get() = ValveLifecycleEngine.CATALOG.map { it.name }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
