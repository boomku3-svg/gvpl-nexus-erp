package com.example.data

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Pure calculation, standards lookup, validation, and zero-emoji submittal export engine
 * for Valve Engineering Tools. Shared across Android UI and JVM unit tests with exact parity
 * to Desktop Web valveEngineeringEngine.ts.
 */
object ValveEngineeringEngine {

    const val BAR_TO_PSI = 14.5037738
    const val BAR_TO_KGCM2 = 1.0197162
    const val BAR_TO_MPA = 0.1
    const val CV_TO_KV = 0.865
    const val DROPS_PER_ML = 16.0

    // ---------------- DATA MODELS ----------------

    data class AlloySpec(
        val key: String,
        val label: String,
        val densityGcm3: Double,
        val specNote: String,
        val defaultRatePerKg: Double
    )

    enum class WeightShape(val key: String, val label: String) {
        ROUND_BAR("ROUND_BAR", "Round Bar"),
        HOLLOW_PIPE("HOLLOW_PIPE", "Hollow Pipe / Billet"),
        SQUARE_BAR("SQUARE_BAR", "Square Bar"),
        HEX_BAR("HEX_BAR", "Hex Bar"),
        PLATE_FLAT("PLATE_FLAT", "Plate / Flat"),
        FLANGE_RING("FLANGE_RING", "Flange Ring");

        companion object {
            fun fromKey(key: String): WeightShape = entries.firstOrNull { it.key == key } ?: ROUND_BAR
        }
    }

    data class WeightResult(
        val valid: Boolean,
        val errors: List<String>,
        val warnings: List<String>,
        val unitNetKg: Double = 0.0,
        val unitGrossKg: Double = 0.0,
        val totalNetKg: Double = 0.0,
        val totalGrossKg: Double = 0.0,
        val totalMetricTons: Double = 0.0,
        val totalMaterialCost: Double = 0.0,
        val unitMaterialCost: Double = 0.0,
        val wastageKg: Double = 0.0
    )

    enum class PressureUnit(val key: String, val label: String, val shortLabel: String) {
        BAR("BAR", "bar", "bar"),
        PSI("PSI", "psi", "psi"),
        KGCM2("KGCM2", "kg/cm2", "kg/cm2"),
        MPA("MPA", "MPa", "MPa");

        fun fromBar(bar: Double): Double = when (this) {
            BAR -> bar
            PSI -> bar * BAR_TO_PSI
            KGCM2 -> bar * BAR_TO_KGCM2
            MPA -> bar * BAR_TO_MPA
        }

        companion object {
            fun fromKey(k: String): PressureUnit = entries.firstOrNull { it.key == k } ?: BAR
        }
    }

    data class MaterialGroupSpec(
        val key: String,
        val label: String,
        val shortLabel: String,
        val asmeTable: String,
        val cwpByClassBar: Map<String, Double>
    )

    data class NpsSpec(
        val nps: String,
        val inches: Double,
        val dn: Int
    )

    enum class ValveTestCategory(val key: String, val label: String) {
        NON_CHECK("NON_CHECK", "Gate / Globe / Ball / Butterfly"),
        CHECK("CHECK", "Check / NRV Valve");

        companion object {
            fun fromKey(k: String): ValveTestCategory = entries.firstOrNull { it.key == k } ?: NON_CHECK
        }
    }

    enum class SeatType(val key: String, val label: String) {
        RESILIENT("RESILIENT", "Resilient / Soft Seated"),
        METAL("METAL", "Metal Seated");

        companion object {
            fun fromKey(k: String): SeatType = entries.firstOrNull { it.key == k } ?: METAL
        }
    }

    data class Api598Result(
        val valid: Boolean,
        val standardLabel: String,
        val materialGroup: MaterialGroupSpec,
        val pressureClass: String,
        val npsSpec: NpsSpec,
        val isPnSeries: Boolean,
        val cwpBar: Double,
        val shellHydroBar: Double,
        val seatHydroBar: Double,
        val backseatHydroBar: Double?,
        val pneumaticLowBarMin: Double,
        val pneumaticLowBarMax: Double,
        val pneumaticLowBarNominal: Double,
        val shellDurationSec: Int,
        val backseatDurationSec: Int?,
        val closureDurationSec: Int,
        val shellLeakageRule: String,
        val closureLiquidLeakageDropsPerMin: Int,
        val closureGasLeakageBubblesPerMin: Int,
        val closureLiquidLeakageMlPerMin: Double,
        val closureLeakageSummary: String,
        val notes: List<String>
    )

    enum class PricingMode(val key: String, val label: String) {
        MARGIN("MARGIN", "Gross Margin %"),
        MARKUP("MARKUP", "Markup %");

        companion object {
            fun fromKey(k: String): PricingMode = entries.firstOrNull { it.key == k } ?: MARGIN
        }
    }

    enum class TaxSplitMode(val key: String, val label: String) {
        LOCAL("LOCAL", "Intra-State (CGST + SGST)"),
        INTERSTATE("INTERSTATE", "Inter-State (IGST)"),
        WITHOUT_GST("WITHOUT_GST", "Without GST / Export LUT");

        companion object {
            fun fromKey(k: String): TaxSplitMode = entries.firstOrNull { it.key == k } ?: LOCAL
        }
    }

    data class CostingInput(
        val rmCostPerUnit: Double,
        val machiningCostPerUnit: Double,
        val trimTestingCostPerUnit: Double,
        val overheadPct: Double,
        val pricingPct: Double,
        val pricingMode: PricingMode,
        val qty: Double,
        val gstPct: Double,
        val taxSplitMode: TaxSplitMode
    )

    data class CostingResult(
        val valid: Boolean,
        val errors: List<String>,
        val warnings: List<String>,
        val directUnitCost: Double = 0.0,
        val overheadUnitAmount: Double = 0.0,
        val mfgUnitCost: Double = 0.0,
        val sellUnitPrice: Double = 0.0,
        val unitProfit: Double = 0.0,
        val effectiveMarginPct: Double = 0.0,
        val effectiveMarkupPct: Double = 0.0,
        val batchSubTotal: Double = 0.0,
        val cgstAmount: Double = 0.0,
        val sgstAmount: Double = 0.0,
        val igstAmount: Double = 0.0,
        val totalGstAmount: Double = 0.0,
        val batchGrandTotal: Double = 0.0
    )

    data class BomCostRollup(
        val bomId: String,
        val parentItemName: String,
        val parentItemCode: String,
        val componentCount: Int,
        val totalRmCost: Double,
        val totalCost: Double,
        val resolvedFromMasterCount: Int
    )

    enum class FlowUnit(val key: String, val label: String, val toGpmFactor: Double) {
        GPM("GPM", "US GPM", 1.0),
        M3H("M3H", "m3/h", 4.4028675),
        LPM("LPM", "LPM", 0.2641721);

        companion object {
            fun fromKey(k: String): FlowUnit = entries.firstOrNull { it.key == k } ?: M3H
        }
    }

    data class FlowSizingResult(
        val valid: Boolean,
        val errors: List<String>,
        val warnings: List<String>,
        val flowGpm: Double = 0.0,
        val flowM3h: Double = 0.0,
        val dpBar: Double = 0.0,
        val dpPsi: Double = 0.0,
        val requiredCv: Double = 0.0,
        val requiredKv: Double = 0.0,
        val estimatedVelocityMs: Double = 0.0,
        val gasQuickCv: Double = 0.0,
        val gasChokedRisk: Boolean = false,
        val sizingStatus: String = "OK"
    )

    data class FlangeDimension(
        val nps: String,
        val dn: Int,
        val pressureClass: String,
        val odMm: Double,
        val pcdMm: Double,
        val boltCount: Int,
        val holeDiaMm: Double,
        val boltSizeIn: String,
        val rfHeightMm: Double
    )

    data class ValveCatalogRef(
        val code: String,
        val label: String,
        val family: String,
        val categoryName: String,
        val baseWeightKg15mm: Double,
        val totalLeadDays: Double,
        val routeSummary: String,
        val trimComponents: List<String>
    )

    data class ConversionLine(val label: String, val value: String)

    data class GstResult(
        val valid: Boolean,
        val errors: List<String>,
        val taxableValue: Double = 0.0,
        val gstAmount: Double = 0.0,
        val cgstAmount: Double = 0.0,
        val sgstAmount: Double = 0.0,
        val igstAmount: Double = 0.0,
        val grandTotal: Double = 0.0
    )

    // ---------------- VERIFIED STANDARDS CATALOGS ----------------

    val VALVE_ALLOYS: List<AlloySpec> = listOf(
        AlloySpec("A105", "ASTM A105 / WCB (Carbon Steel)", 7.85, "Forged / Cast Carbon Steel", 115.0),
        AlloySpec("SS304", "ASTM A182 F304 / CF8 (SS304)", 7.93, "Austenitic Stainless 304", 240.0),
        AlloySpec("SS316", "ASTM A182 F316 / CF8M (SS316)", 8.00, "Corrosion-Resistant SS316", 340.0),
        AlloySpec("F11", "ASTM A182 F11 / WC6 (1.25Cr-0.5Mo)", 7.86, "High-Temp Cr-Mo Alloy", 165.0),
        AlloySpec("F22", "ASTM A182 F22 / WC9 (2.25Cr-1Mo)", 7.86, "High-Temp Steam Cr-Mo", 195.0),
        AlloySpec("F51", "ASTM A182 F51 / S31803 (Duplex 2205)", 7.80, "Duplex Stainless Steel", 460.0),
        AlloySpec("MONEL", "ASTM B564 N04400 (Monel 400)", 8.80, "Marine / Acid Nickel-Copper", 1450.0),
        AlloySpec("BRONZE", "ASTM B148 / Gunmetal (Bronze)", 8.80, "Marine / Non-Ferrous Trim", 780.0),
        AlloySpec("BRASS", "ASTM B124 / Brass Rod", 8.49, "Instrument / Low-Pressure Trim", 610.0)
    )

    val PRESSURE_CLASSES: List<String> = listOf(
        "150#", "300#", "600#", "800#", "900#", "1500#", "2500#",
        "PN10", "PN16", "PN25", "PN40"
    )

    // Verified ASME B16.34 Standard Class CWP (bar at -29C to 38C)
    val MATERIAL_GROUPS: List<MaterialGroupSpec> = listOf(
        MaterialGroupSpec(
            key = "GRP_1_1",
            label = "Group 1.1 — A105 / WCB / LF2 (Carbon Steel)",
            shortLabel = "Grp 1.1 (A105/WCB)",
            asmeTable = "Table 2-1.1",
            cwpByClassBar = mapOf(
                "150#" to 19.6, "300#" to 51.1, "600#" to 102.1, "800#" to 136.2,
                "900#" to 153.2, "1500#" to 255.3, "2500#" to 425.5
            )
        ),
        MaterialGroupSpec(
            key = "GRP_1_9",
            label = "Group 1.9 — F11 Cl.2 / WC6 (1.25Cr-0.5Mo)",
            shortLabel = "Grp 1.9 (F11/WC6)",
            asmeTable = "Table 2-1.9",
            cwpByClassBar = mapOf(
                "150#" to 19.8, "300#" to 51.7, "600#" to 103.4, "800#" to 137.9,
                "900#" to 155.1, "1500#" to 258.6, "2500#" to 430.9
            )
        ),
        MaterialGroupSpec(
            key = "GRP_1_10",
            label = "Group 1.10 — F22 Cl.3 / WC9 (2.25Cr-1Mo)",
            shortLabel = "Grp 1.10 (F22/WC9)",
            asmeTable = "Table 2-1.10",
            cwpByClassBar = mapOf(
                "150#" to 19.8, "300#" to 51.7, "600#" to 103.4, "800#" to 137.9,
                "900#" to 155.1, "1500#" to 258.6, "2500#" to 430.9
            )
        ),
        MaterialGroupSpec(
            key = "GRP_2_1",
            label = "Group 2.1 — F304 / CF8 (SS304)",
            shortLabel = "Grp 2.1 (F304/CF8)",
            asmeTable = "Table 2-2.1",
            cwpByClassBar = mapOf(
                "150#" to 19.0, "300#" to 49.6, "600#" to 99.3, "800#" to 132.4,
                "900#" to 148.9, "1500#" to 248.2, "2500#" to 413.7
            )
        ),
        MaterialGroupSpec(
            key = "GRP_2_2",
            label = "Group 2.2 — F316 / CF8M (SS316)",
            shortLabel = "Grp 2.2 (F316/CF8M)",
            asmeTable = "Table 2-2.2",
            cwpByClassBar = mapOf(
                "150#" to 19.0, "300#" to 49.6, "600#" to 99.3, "800#" to 132.4,
                "900#" to 148.9, "1500#" to 248.2, "2500#" to 413.7
            )
        ),
        MaterialGroupSpec(
            key = "GRP_2_8",
            label = "Group 2.8 — F51 / S31803 (Duplex 2205)",
            shortLabel = "Grp 2.8 (F51 Duplex)",
            asmeTable = "Table 2-2.8",
            cwpByClassBar = mapOf(
                "150#" to 20.0, "300#" to 51.7, "600#" to 103.4, "800#" to 137.9,
                "900#" to 155.1, "1500#" to 258.6, "2500#" to 430.9
            )
        )
    )

    val PN_RATINGS_BAR: Map<String, Double> = mapOf(
        "PN10" to 10.0,
        "PN16" to 16.0,
        "PN25" to 25.0,
        "PN40" to 40.0
    )

    val VALVE_NPS_SPECS: List<NpsSpec> = listOf(
        NpsSpec("1/2\"", 0.5, 15),
        NpsSpec("3/4\"", 0.75, 20),
        NpsSpec("1\"", 1.0, 25),
        NpsSpec("1-1/4\"", 1.25, 32),
        NpsSpec("1-1/2\"", 1.5, 40),
        NpsSpec("2\"", 2.0, 50),
        NpsSpec("2-1/2\"", 2.5, 65),
        NpsSpec("3\"", 3.0, 80),
        NpsSpec("4\"", 4.0, 100),
        NpsSpec("5\"", 5.0, 125),
        NpsSpec("6\"", 6.0, 150),
        NpsSpec("8\"", 8.0, 200),
        NpsSpec("10\"", 10.0, 250),
        NpsSpec("12\"", 12.0, 300),
        NpsSpec("14\"", 14.0, 350),
        NpsSpec("16\"", 16.0, 400),
        NpsSpec("18\"", 18.0, 450),
        NpsSpec("20\"", 20.0, 500),
        NpsSpec("24\"", 24.0, 600)
    )

    // ASME B16.5 Flange Dimensions (mm) — NPS 1/2" to 12", Class 150#, 300#, 600#
    val ASME_B16_5_FLANGES: List<FlangeDimension> = listOf(
        // Class 150 (RF = 1.6 mm)
        FlangeDimension("1/2\"", 15, "150#", 90.0, 60.3, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("3/4\"", 20, "150#", 100.0, 69.9, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("1\"", 25, "150#", 110.0, 79.4, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("1-1/4\"", 32, "150#", 115.0, 88.9, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("1-1/2\"", 40, "150#", 125.0, 98.4, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("2\"", 50, "150#", 150.0, 120.7, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("2-1/2\"", 65, "150#", 180.0, 139.7, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("3\"", 80, "150#", 190.0, 152.4, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("4\"", 100, "150#", 230.0, 190.5, 8, 19.1, "5/8\"", 1.6),
        FlangeDimension("5\"", 125, "150#", 255.0, 215.9, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("6\"", 150, "150#", 280.0, 241.3, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("8\"", 200, "150#", 345.0, 298.5, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("10\"", 250, "150#", 405.0, 362.0, 12, 25.4, "7/8\"", 1.6),
        FlangeDimension("12\"", 300, "150#", 485.0, 431.8, 12, 25.4, "7/8\"", 1.6),
        // Class 300 (RF = 1.6 mm)
        FlangeDimension("1/2\"", 15, "300#", 95.0, 66.7, 4, 15.9, "1/2\"", 1.6),
        FlangeDimension("3/4\"", 20, "300#", 115.0, 82.6, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("1\"", 25, "300#", 125.0, 88.9, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("1-1/4\"", 32, "300#", 135.0, 98.4, 4, 19.1, "5/8\"", 1.6),
        FlangeDimension("1-1/2\"", 40, "300#", 155.0, 114.3, 4, 22.2, "3/4\"", 1.6),
        FlangeDimension("2\"", 50, "300#", 165.0, 127.0, 8, 19.1, "5/8\"", 1.6),
        FlangeDimension("2-1/2\"", 65, "300#", 190.0, 149.2, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("3\"", 80, "300#", 210.0, 168.3, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("4\"", 100, "300#", 255.0, 200.0, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("5\"", 125, "300#", 280.0, 235.0, 8, 22.2, "3/4\"", 1.6),
        FlangeDimension("6\"", 150, "300#", 320.0, 269.9, 12, 22.2, "3/4\"", 1.6),
        FlangeDimension("8\"", 200, "300#", 380.0, 330.2, 12, 25.4, "7/8\"", 1.6),
        FlangeDimension("10\"", 250, "300#", 445.0, 387.4, 16, 28.6, "1\"", 1.6),
        FlangeDimension("12\"", 300, "300#", 520.0, 450.8, 16, 31.8, "1-1/8\"", 1.6),
        // Class 600 (RF = 6.4 mm)
        FlangeDimension("1/2\"", 15, "600#", 95.0, 66.7, 4, 15.9, "1/2\"", 6.4),
        FlangeDimension("3/4\"", 20, "600#", 115.0, 82.6, 4, 19.1, "5/8\"", 6.4),
        FlangeDimension("1\"", 25, "600#", 125.0, 88.9, 4, 19.1, "5/8\"", 6.4),
        FlangeDimension("1-1/4\"", 32, "600#", 135.0, 98.4, 4, 19.1, "5/8\"", 6.4),
        FlangeDimension("1-1/2\"", 40, "600#", 155.0, 114.3, 4, 22.2, "3/4\"", 6.4),
        FlangeDimension("2\"", 50, "600#", 165.0, 127.0, 8, 19.1, "5/8\"", 6.4),
        FlangeDimension("2-1/2\"", 65, "600#", 190.0, 149.2, 8, 22.2, "3/4\"", 6.4),
        FlangeDimension("3\"", 80, "600#", 210.0, 168.3, 8, 22.2, "3/4\"", 6.4),
        FlangeDimension("4\"", 100, "600#", 275.0, 215.9, 8, 25.4, "7/8\"", 6.4),
        FlangeDimension("5\"", 125, "600#", 330.0, 266.7, 8, 28.6, "1\"", 6.4),
        FlangeDimension("6\"", 150, "600#", 355.0, 292.1, 12, 28.6, "1\"", 6.4),
        FlangeDimension("8\"", 200, "600#", 420.0, 349.3, 12, 31.8, "1-1/8\"", 6.4),
        FlangeDimension("10\"", 250, "600#", 510.0, 431.8, 16, 34.9, "1-1/4\"", 6.4),
        FlangeDimension("12\"", 300, "600#", 560.0, 489.0, 20, 34.9, "1-1/4\"", 6.4)
    )

    private const val ROUTE_FORGED = "Bar Cutting -> Forging & HT -> Rough CNC -> Finish CNC/VMC -> Drilling -> Seat Lapping -> Assembly -> API 598 Test -> Paint & Pack"
    private const val ROUTE_BALL = "Bar Cutting & Forging -> CNC Body/Ends -> Ball Grind & Mirror Lap -> Drilling/Slot -> PTFE Seat Assembly -> API 598 Test -> Pack"
    private const val ROUTE_CAST = "Casting Inward/Shot Blast -> VTL/CNC Machining -> Flange Drilling -> Trim Assembly -> API 598 Test -> Epoxy Paint & Pack"
    private const val ROUTE_SPARE = "CNC Precision Machining -> Dimensional & Hardness QC -> Packing"

    // GVPL 34-Type Valve Catalog & Routing Reference (matches Desktop Web valveEngineeringCatalog.ts)
    val GVPL_VALVE_TYPES: List<ValveCatalogRef> = listOf(
        ValveCatalogRef("FBBV", "FB BALL", "Ball", "BALL VALVE", 2.4, 10.0, ROUTE_BALL, listOf("Mirror Ball", "PTFE Seat Ring", "Anti-Blowout Stem", "Lever Handle")),
        ValveCatalogRef("RBBV", "RB BALL", "Ball", "BALL VALVE", 2.0, 10.0, ROUTE_BALL, listOf("Reduced Bore Ball", "PTFE Seat Ring", "Stem", "Lever Handle")),
        ValveCatalogRef("WFBV", "WAFER BALL", "Ball", "BALL VALVE", 2.8, 10.0, ROUTE_BALL, listOf("Wafer Body", "SS Ball", "PTFE Seat Ring", "Stem")),
        ValveCatalogRef("BALL", "BALL", "Ball", "BALL VALVE", 2.2, 10.0, ROUTE_BALL, listOf("Machined Ball", "PTFE Seat Ring", "Stem", "Gland Nut")),
        ValveCatalogRef("GATE", "GATE", "Gate", "GATE VALVE", 2.6, 12.5, ROUTE_FORGED, listOf("Solid Wedge", "Rising Stem", "Seat Ring", "Handwheel")),
        ValveCatalogRef("FBGV", "FB GATE", "Gate", "GATE VALVE", 3.0, 12.5, ROUTE_FORGED, listOf("Full Bore Wedge", "Rising Stem", "Seat Ring", "Handwheel")),
        ValveCatalogRef("GBGV", "GB GATE", "Gate", "GATE VALVE", 3.2, 12.5, ROUTE_FORGED, listOf("Flexible Wedge", "OS&Y Stem", "Backseat Bush", "Handwheel")),
        ValveCatalogRef("KNGV", "KNIFE GATE", "Gate", "KNIFE GATE VALVE", 5.5, 9.0, ROUTE_CAST, listOf("Knife Gate Blade", "Elastomer Seat", "Yoke & Stem", "Handwheel")),
        ValveCatalogRef("GLOB", "GLOBE", "Globe", "GLOBE VALVE", 2.8, 12.5, ROUTE_FORGED, listOf("Conical Plug Disc", "Globe Stem", "Seat Ring", "Handwheel")),
        ValveCatalogRef("FBGL", "FB GLOBE", "Globe", "GLOBE VALVE", 3.1, 12.5, ROUTE_FORGED, listOf("Full Bore Plug", "Globe Stem", "Seat Ring", "Handwheel")),
        ValveCatalogRef("YGLB", "Y-GLOBE", "Globe", "Y-GLOBE VALVE", 3.4, 12.5, ROUTE_FORGED, listOf("Y-Pattern Body", "Parabolic Plug", "Rising Stem", "Handwheel")),
        ValveCatalogRef("YFGL", "Y-FB GLOBE", "Globe", "Y-GLOBE VALVE", 3.8, 12.5, ROUTE_FORGED, listOf("Y-Pattern FB Body", "Parabolic Plug", "Rising Stem", "Handwheel")),
        ValveCatalogRef("NDGL", "NEEDLE GLOBE", "Globe", "NEEDLE VALVE", 1.8, 12.5, ROUTE_FORGED, listOf("Needle Tip Stem", "Bonnet Nut", "PTFE Packing", "T-Bar Handle")),
        ValveCatalogRef("FNDG", "FB NEEDLE GLOBE", "Globe", "NEEDLE VALVE", 2.0, 12.5, ROUTE_FORGED, listOf("FB Needle Stem", "Bonnet Union", "Grafoil Packing", "T-Bar Handle")),
        ValveCatalogRef("NDLV", "NEEDLE VALVE", "Needle", "NEEDLE VALVE", 1.2, 12.5, ROUTE_FORGED, listOf("Bar Stock Body", "Non-Rotating Needle Tip", "PTFE Packing", "T-Handle")),
        ValveCatalogRef("CHKV", "CHECK", "Check", "LIFT CHECK VALVE", 2.3, 12.5, ROUTE_FORGED, listOf("Piston Disc", "Check Spring", "Cover Gasket", "Seat Ring")),
        ValveCatalogRef("FBCK", "FB CHECK", "Check", "LIFT CHECK VALVE", 2.6, 12.5, ROUTE_FORGED, listOf("Full Bore Disc", "Inconel Spring", "Bolted Cover", "Seat Ring")),
        ValveCatalogRef("SWCK", "SWING CHECK", "Check", "SWING CHECK VALVE", 3.4, 9.0, ROUTE_CAST, listOf("Swing Disc", "Hinge Arm & Pin", "Bolted Cover", "Seat Ring")),
        ValveCatalogRef("FLPN", "FLAP NRV", "Check", "SWING CHECK VALVE", 2.8, 9.0, ROUTE_CAST, listOf("Flap Disc", "Hinge Pin", "Elastomer Seal")),
        ValveCatalogRef("DLNV", "DUAL NRV", "Check", "WAFER CHECK VALVE", 3.6, 9.0, ROUTE_CAST, listOf("Dual Plate Disc Pair", "Torsion Spring", "Hinge & Stop Pin")),
        ValveCatalogRef("BLCK", "BALL CHECK", "Check", "LIFT CHECK VALVE", 2.4, 12.5, ROUTE_FORGED, listOf("Precision Check Ball", "Bolted Cap", "Seat Ring")),
        ValveCatalogRef("NRVS", "NRV SPRING", "Check", "LIFT CHECK VALVE", 1.9, 12.5, ROUTE_FORGED, listOf("Spring Loaded Disc", "SS316 Compression Spring", "Seat Ring")),
        ValveCatalogRef("WFCK", "WAFER CHECK", "Check", "WAFER CHECK VALVE", 2.2, 9.0, ROUTE_CAST, listOf("Wafer Disc", "SS Spring", "O-Ring Seal")),
        ValveCatalogRef("PSTN", "PISTON", "Piston", "GLOBE VALVE", 3.0, 12.5, ROUTE_FORGED, listOf("SS Piston", "Lantern Bush", "Graphite Valve Rings", "Handwheel")),
        ValveCatalogRef("BTFY", "BUTTERFLY", "Butterfly", "BUTTERFLY VALVE", 4.2, 9.0, ROUTE_CAST, listOf("Butterfly Disc", "EPDM/PTFE Liner", "Through Shaft", "Gear/Lever")),
        ValveCatalogRef("STTP", "STEAM TRAP", "Trap", "STEAM TRAP", 1.6, 12.5, ROUTE_FORGED, listOf("Thermodynamic Disc", "Integral Strainer Screen", "Top Cap")),
        ValveCatalogRef("TDTP", "TD TRAP", "Trap", "STEAM TRAP", 1.5, 12.5, ROUTE_FORGED, listOf("Lapped TD Disc", "SS Mesh Strainer", "Insulated Cap")),
        ValveCatalogRef("YSTR", "Y-STRAINER", "Strainer", "Y-STRAINER", 2.4, 9.0, ROUTE_CAST, listOf("SS316 Perforated Screen", "Drain Plug", "Cover Gasket")),
        ValveCatalogRef("BKST", "BUCKET STRAINER", "Strainer", "BASKET STRAINER", 4.8, 9.0, ROUTE_CAST, listOf("Bucket Filter Basket", "Bolted Cover", "Drain Plug")),
        ValveCatalogRef("BSST", "BASKET STRAINER", "Strainer", "BASKET STRAINER", 5.2, 9.0, ROUTE_CAST, listOf("SS316 Mesh Basket", "Quick-Open Cover", "Vent & Drain Plug")),
        ValveCatalogRef("SPRV", "SAFETY & PRESSURE RELIEF", "Safety", "SAFETY RELIEF VALVE", 3.5, 12.5, ROUTE_FORGED, listOf("Nozzle Seat", "Pop Disc & Guide", "Calibrated Alloy Spring", "Adjusting Screw")),
        ValveCatalogRef("DPHM", "DIAPHRAGM", "Diaphragm", "DIAPHRAGM VALVE", 3.2, 9.0, ROUTE_CAST, listOf("PTFE/EPDM Diaphragm", "Compressor & Spindle", "Bonnet & Handwheel")),
        ValveCatalogRef("IGLS", "GLASS / INLINE GLASS", "Sight Glass", "SIGHT GLASS", 2.5, 9.0, ROUTE_CAST, listOf("Borosilicate Sight Glass", "PTFE Cushion Gasket", "Tie Bolts")),
        ValveCatalogRef("TSPR", "TEST & SPARE", "Spares", "TEST & SPARE", 1.0, 2.5, ROUTE_SPARE, listOf("Spare Trim Kit", "Gasket & Packing Set"))
    )

    // ---------------- 1. ALLOY WEIGHT CALCULATOR ----------------

    fun calculateWeight(
        shape: WeightShape,
        densityGcm3: Double,
        dimAMm: Double,
        dimBMm: Double,
        lengthOrThicknessMm: Double,
        qty: Double,
        ratePerKg: Double,
        wastagePct: Double
    ): WeightResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!densityGcm3.isFinite() || densityGcm3 <= 0.0) errors.add("Material density must be greater than 0 g/cm3.")
        if (!dimAMm.isFinite() || dimAMm <= 0.0) errors.add("Primary dimension must be greater than 0 mm.")
        if (!lengthOrThicknessMm.isFinite() || lengthOrThicknessMm <= 0.0) errors.add("Length / thickness must be greater than 0 mm.")
        if (!qty.isFinite() || qty <= 0.0) errors.add("Quantity must be greater than 0.")
        if (!ratePerKg.isFinite() || ratePerKg < 0.0) errors.add("Material rate cannot be negative.")
        if (!wastagePct.isFinite() || wastagePct < 0.0 || wastagePct > 60.0) errors.add("Cutting wastage / saw kerf must be between 0% and 60%.")

        val needsDimB = shape == WeightShape.HOLLOW_PIPE || shape == WeightShape.FLANGE_RING || shape == WeightShape.PLATE_FLAT
        if (needsDimB && (!dimBMm.isFinite() || dimBMm < 0.0)) {
            errors.add("Secondary dimension cannot be negative.")
        }
        if ((shape == WeightShape.HOLLOW_PIPE || shape == WeightShape.FLANGE_RING) && dimBMm >= dimAMm && dimAMm > 0.0) {
            errors.add("Inner bore ID (${fmt1(dimBMm)} mm) must be strictly less than outer diameter OD (${fmt1(dimAMm)} mm).")
        }
        if (shape == WeightShape.PLATE_FLAT && dimBMm <= 0.0) {
            errors.add("Plate thickness must be greater than 0 mm.")
        }
        if (wastagePct > 25.0 && wastagePct <= 60.0) {
            warnings.add("High cutting / forging wastage (${fmt1(wastagePct)}%). Verify saw kerf and end-bit allowance.")
        }

        if (errors.isNotEmpty()) {
            return WeightResult(valid = false, errors = errors, warnings = warnings)
        }

        val volumeMm3 = when (shape) {
            WeightShape.ROUND_BAR -> (PI / 4.0) * dimAMm * dimAMm * lengthOrThicknessMm
            WeightShape.HOLLOW_PIPE, WeightShape.FLANGE_RING -> (PI / 4.0) * (dimAMm * dimAMm - dimBMm * dimBMm) * lengthOrThicknessMm
            WeightShape.SQUARE_BAR -> dimAMm * dimAMm * lengthOrThicknessMm
            WeightShape.HEX_BAR -> 0.8660254037844386 * dimAMm * dimAMm * lengthOrThicknessMm
            WeightShape.PLATE_FLAT -> dimAMm * dimBMm * lengthOrThicknessMm
        }

        // mm^3 / 1000 = cm^3; cm^3 * g/cm^3 / 1000 = kg
        val unitNetKg = (volumeMm3 / 1_000_000.0) * densityGcm3
        val unitGrossKg = unitNetKg * (1.0 + wastagePct / 100.0)
        val totalNetKg = unitNetKg * qty
        val totalGrossKg = unitGrossKg * qty
        val wastageKg = totalGrossKg - totalNetKg
        val totalMetricTons = totalGrossKg / 1000.0
        val unitMaterialCost = unitGrossKg * ratePerKg
        val totalMaterialCost = totalGrossKg * ratePerKg

        return WeightResult(
            valid = true,
            errors = emptyList(),
            warnings = warnings,
            unitNetKg = unitNetKg,
            unitGrossKg = unitGrossKg,
            totalNetKg = totalNetKg,
            totalGrossKg = totalGrossKg,
            totalMetricTons = totalMetricTons,
            totalMaterialCost = totalMaterialCost,
            unitMaterialCost = unitMaterialCost,
            wastageKg = wastageKg
        )
    }

    // ---------------- 2. API 598 / ASME B16.34 PRESSURE TEST ----------------

    fun calculateApi598(
        pressureClass: String,
        materialGroupKey: String,
        nps: String,
        valveCategory: ValveTestCategory,
        seatType: SeatType
    ): Api598Result {
        val group = MATERIAL_GROUPS.firstOrNull { it.key == materialGroupKey } ?: MATERIAL_GROUPS.first()
        val npsSpec = VALVE_NPS_SPECS.firstOrNull { it.nps == nps } ?: VALVE_NPS_SPECS.first { it.nps == "2\"" }
        val isPn = PN_RATINGS_BAR.containsKey(pressureClass)
        val cwpBar = if (isPn) {
            PN_RATINGS_BAR[pressureClass] ?: 16.0
        } else {
            group.cwpByClassBar[pressureClass] ?: group.cwpByClassBar["800#"] ?: 136.2
        }

        // Exact ASME B16.34 / API 598 multipliers
        val shellBar = cwpBar * 1.5
        val seatBar = cwpBar * 1.1
        val backseatBar = if (valveCategory == ValveTestCategory.NON_CHECK) cwpBar * 1.1 else null

        // API 598 Table 4 minimum test durations (seconds)
        val sizeIn = npsSpec.inches
        val shellDurationSec = when {
            sizeIn <= 2.0 -> 15
            sizeIn <= 6.0 -> 60
            sizeIn <= 12.0 -> 120
            else -> 300
        }
        val backseatDurationSec = if (valveCategory == ValveTestCategory.NON_CHECK) {
            if (sizeIn <= 2.0) 15 else 60
        } else null
        val closureDurationSec = when {
            valveCategory == ValveTestCategory.CHECK -> if (sizeIn <= 6.0) 60 else 120
            sizeIn <= 2.0 -> 15
            sizeIn <= 6.0 -> 60
            else -> 120
        }

        // API 598 Table 5 / Table 6 max allowable closure leakage
        val (liqDrops, gasBubbles, summary) = when {
            seatType == SeatType.RESILIENT -> Triple(
                0,
                0,
                "0 drops/min liquid | 0 bubbles/min gas (Bubble-tight)"
            )
            valveCategory == ValveTestCategory.CHECK -> {
                val npsFactor = max(1, sizeIn.roundToLong().toInt())
                val drops = if (sizeIn <= 2.0) 0 else npsFactor * 3
                val bubbles = if (sizeIn <= 2.0) 0 else npsFactor * 6
                if (drops == 0) {
                    Triple(0, 0, "0 drops/min (No visible leakage, Check <= NPS 2)")
                } else {
                    Triple(
                        drops,
                        bubbles,
                        "Max $drops drops/min (~${fmt2(drops / DROPS_PER_ML)} mL/min) or $bubbles bubbles/min (Check, 3 drops/in)"
                    )
                }
            }
            sizeIn <= 2.0 -> Triple(0, 0, "0 drops/min liquid | 0 bubbles/min gas (Zero visible leakage)")
            sizeIn <= 6.0 -> Triple(12, 24, "Max 12 drops/min (${fmt2(12.0 / DROPS_PER_ML)} mL/min) | 24 bubbles/min")
            sizeIn <= 12.0 -> Triple(20, 40, "Max 20 drops/min (${fmt2(20.0 / DROPS_PER_ML)} mL/min) | 40 bubbles/min")
            else -> {
                val npsCeil = sizeIn.roundToLong().toInt()
                val drops = npsCeil * 2
                val bubbles = npsCeil * 4
                Triple(drops, bubbles, "Max $drops drops/min (${fmt2(drops / DROPS_PER_ML)} mL/min) | $bubbles bubbles/min (2 drops/in NPS)")
            }
        }

        val notes = mutableListOf<String>()
        if (isPn) {
            notes.add("PN series uses nominal rating ${fmt1(cwpBar)} bar (EN 12266-1 / API 598 test multipliers applied).")
        } else {
            notes.add("ASME B16.34 ${group.asmeTable} (-29 C to 38 C) baseline CWP = ${fmt1(cwpBar)} bar.")
        }
        if (pressureClass == "800#") {
            notes.add("Class 800 is an intermediate forged-valve rating interpolated per API 602 / ASME B16.34.")
        }
        notes.add("1 mL liquid = 16 drops (API 598 Table 6 equivalence).")
        if (valveCategory == ValveTestCategory.CHECK) {
            notes.add("Check valves do not undergo a backseat test.")
        }

        return Api598Result(
            valid = true,
            standardLabel = if (isPn) "EN 12266-1 / API 598" else "API 598 / ASME B16.34 (${group.asmeTable})",
            materialGroup = group,
            pressureClass = pressureClass,
            npsSpec = npsSpec,
            isPnSeries = isPn,
            cwpBar = cwpBar,
            shellHydroBar = shellBar,
            seatHydroBar = seatBar,
            backseatHydroBar = backseatBar,
            pneumaticLowBarMin = 5.5,
            pneumaticLowBarMax = 7.0,
            pneumaticLowBarNominal = 6.0,
            shellDurationSec = shellDurationSec,
            backseatDurationSec = backseatDurationSec,
            closureDurationSec = closureDurationSec,
            shellLeakageRule = "0 visible leakage (No weeping, drops, or pressure drop)",
            closureLiquidLeakageDropsPerMin = liqDrops,
            closureGasLeakageBubblesPerMin = gasBubbles,
            closureLiquidLeakageMlPerMin = liqDrops / DROPS_PER_ML,
            closureLeakageSummary = summary,
            notes = notes
        )
    }

    // ---------------- 3. VALVE COSTING & QUOTE ESTIMATOR ----------------

    fun calculateValveCosting(input: CostingInput): CostingResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!input.rmCostPerUnit.isFinite() || input.rmCostPerUnit < 0.0) errors.add("RM / forging cost cannot be negative.")
        if (!input.machiningCostPerUnit.isFinite() || input.machiningCostPerUnit < 0.0) errors.add("Machining cost cannot be negative.")
        if (!input.trimTestingCostPerUnit.isFinite() || input.trimTestingCostPerUnit < 0.0) errors.add("Trim & testing cost cannot be negative.")
        if (!input.overheadPct.isFinite() || input.overheadPct < 0.0 || input.overheadPct > 200.0) errors.add("Overhead % must be between 0% and 200%.")
        if (!input.qty.isFinite() || input.qty <= 0.0) errors.add("Order quantity must be greater than 0.")
        if (!input.gstPct.isFinite() || input.gstPct < 0.0 || input.gstPct > 28.0) errors.add("GST % must be between 0% and 28%.")
        if (!input.pricingPct.isFinite() || input.pricingPct < 0.0) {
            errors.add("Margin / Markup % cannot be negative.")
        } else if (input.pricingMode == PricingMode.MARGIN && input.pricingPct >= 100.0) {
            errors.add("Gross Margin % must be strictly less than 100%.")
        } else if (input.pricingMode == PricingMode.MARKUP && input.pricingPct > 500.0) {
            warnings.add("Unusually high Markup % (${fmt1(input.pricingPct)}%). Verify pricing target.")
        }

        val direct = input.rmCostPerUnit + input.machiningCostPerUnit + input.trimTestingCostPerUnit
        if (direct <= 0.0 && errors.isEmpty()) {
            warnings.add("Total direct unit cost is zero. Enter RM, machining, or pull an ERP item/BOM cost.")
        }
        if (input.pricingMode == PricingMode.MARGIN && input.pricingPct >= 80.0 && input.pricingPct < 100.0) {
            warnings.add("Very high Gross Margin % (${fmt1(input.pricingPct)}%) sharply multiplies selling price.")
        }

        if (errors.isNotEmpty()) {
            return CostingResult(valid = false, errors = errors, warnings = warnings)
        }

        val overheadUnitAmount = direct * (input.overheadPct / 100.0)
        val mfgUnitCost = direct + overheadUnitAmount

        val sellUnitPrice = when (input.pricingMode) {
            PricingMode.MARGIN -> mfgUnitCost / (1.0 - input.pricingPct / 100.0)
            PricingMode.MARKUP -> mfgUnitCost * (1.0 + input.pricingPct / 100.0)
        }
        val unitProfit = sellUnitPrice - mfgUnitCost
        val effectiveMarginPct = if (sellUnitPrice > 0.0) (unitProfit / sellUnitPrice) * 100.0 else 0.0
        val effectiveMarkupPct = if (mfgUnitCost > 0.0) (unitProfit / mfgUnitCost) * 100.0 else 0.0

        val batchSubTotal = sellUnitPrice * input.qty
        val effectiveGstPct = if (input.taxSplitMode == TaxSplitMode.WITHOUT_GST) 0.0 else input.gstPct
        val totalGst = batchSubTotal * (effectiveGstPct / 100.0)
        val cgst = if (input.taxSplitMode == TaxSplitMode.LOCAL) totalGst / 2.0 else 0.0
        val sgst = if (input.taxSplitMode == TaxSplitMode.LOCAL) totalGst / 2.0 else 0.0
        val igst = if (input.taxSplitMode == TaxSplitMode.INTERSTATE) totalGst else 0.0

        return CostingResult(
            valid = true,
            errors = emptyList(),
            warnings = warnings,
            directUnitCost = direct,
            overheadUnitAmount = overheadUnitAmount,
            mfgUnitCost = mfgUnitCost,
            sellUnitPrice = sellUnitPrice,
            unitProfit = unitProfit,
            effectiveMarginPct = effectiveMarginPct,
            effectiveMarkupPct = effectiveMarkupPct,
            batchSubTotal = batchSubTotal,
            cgstAmount = cgst,
            sgstAmount = sgst,
            igstAmount = igst,
            totalGstAmount = totalGst,
            batchGrandTotal = batchSubTotal + totalGst
        )
    }

    fun computeBomRollup(bom: BomDefinitionRecord, items: List<ItemRecord>): BomCostRollup {
        val lines = Phase3Engines.parseBomLines(bom.bomLinesJson)
        var rmCost = 0.0
        var total = 0.0
        var resolvedFromMaster = 0
        lines.forEach { ln ->
            val masterItem = items.firstOrNull {
                (ln.partCode.isNotBlank() && it.itemCode.equals(ln.partCode, true)) ||
                    it.itemName.equals(ln.partName, true)
            }
            val unitRate = when {
                ln.unitCost > 0.0 -> ln.unitCost
                masterItem != null && masterItem.price > 0.0 -> {
                    resolvedFromMaster++
                    masterItem.price
                }
                else -> 0.0
            }
            val lineTotal = unitRate * ln.qtyPerValve.coerceAtLeast(0.0)
            total += lineTotal
            if (ln.componentType.contains("RAW", true) || ln.componentType.contains("RM", true) || ln.componentType.contains("FORG", true) || ln.componentType.contains("CAST", true)) {
                rmCost += lineTotal
            }
        }
        val finalTotal = if (total > 0.0) total else bom.totalEstCost
        val finalRm = if (rmCost > 0.0) rmCost else finalTotal
        return BomCostRollup(
            bomId = bom.id,
            parentItemName = bom.parentItemName,
            parentItemCode = bom.parentItemCode,
            componentCount = lines.size,
            totalRmCost = finalRm,
            totalCost = finalTotal,
            resolvedFromMasterCount = resolvedFromMaster
        )
    }

    // ---------------- 4. Cv / Kv FLOW SIZING ----------------

    fun cvToKv(cv: Double): Double = cv * CV_TO_KV
    fun kvToCv(kv: Double): Double = kv / CV_TO_KV

    fun calculateLiquidFlowSizing(
        flowValue: Double,
        flowUnit: FlowUnit,
        specificGravity: Double,
        dpValue: Double,
        dpIsBar: Boolean,
        nps: String,
        inletPressureBar: Double = 6.0
    ): FlowSizingResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!flowValue.isFinite() || flowValue <= 0.0) errors.add("Flow rate must be greater than 0.")
        if (!specificGravity.isFinite() || specificGravity <= 0.0) errors.add("Specific gravity (SG) must be greater than 0.")
        if (!dpValue.isFinite() || dpValue <= 0.0) errors.add("Pressure drop (dP) must be greater than 0.")
        if (!inletPressureBar.isFinite() || inletPressureBar < 0.0) errors.add("Inlet pressure cannot be negative.")

        if (errors.isNotEmpty()) {
            return FlowSizingResult(valid = false, errors = errors, warnings = warnings)
        }

        val flowGpm = flowValue * flowUnit.toGpmFactor
        val flowM3h = flowGpm / FlowUnit.M3H.toGpmFactor
        val dpBar = if (dpIsBar) dpValue else dpValue / BAR_TO_PSI
        val dpPsi = dpBar * BAR_TO_PSI

        // Liquid Cv = Q(GPM) * sqrt(SG / dP(psi))
        val requiredCv = flowGpm * sqrt(specificGravity / dpPsi)
        val requiredKv = cvToKv(requiredCv)

        val npsSpec = VALVE_NPS_SPECS.firstOrNull { it.nps == nps } ?: VALVE_NPS_SPECS.first { it.nps == "2\"" }
        val boreMeters = (npsSpec.dn.coerceAtLeast(10)) / 1000.0
        val areaM2 = (PI / 4.0) * boreMeters * boreMeters
        val flowM3s = flowM3h / 3600.0
        val velocityMs = if (areaM2 > 0.0) flowM3s / areaM2 else 0.0

        // Quick gas/steam index: choked check when dP >= 0.5 * P1 (abs approx)
        val p1AbsBar = max(1.013, inletPressureBar + 1.013)
        val choked = dpBar >= 0.5 * p1AbsBar
        val effectiveDpPsi = if (choked) (0.5 * p1AbsBar) * BAR_TO_PSI else dpPsi
        val gasQuickCv = flowGpm * sqrt(1.0 / max(0.01, effectiveDpPsi * p1AbsBar * BAR_TO_PSI)) * 2.1

        val status = when {
            velocityMs > 5.0 -> "HIGH_VELOCITY"
            velocityMs < 0.5 -> "OVERSIZED"
            choked -> "CHOKED_RISK"
            else -> "OPTIMAL"
        }

        if (velocityMs > 5.0) {
            warnings.add("High liquid velocity (${fmt2(velocityMs)} m/s) for NPS ${npsSpec.nps}. Consider stepping up 1–2 valve sizes.")
        } else if (velocityMs < 0.5) {
            warnings.add("Very low liquid velocity (${fmt2(velocityMs)} m/s) for NPS ${npsSpec.nps}. Valve may be oversized for control duty.")
        }
        if (choked) {
            warnings.add("Pressure drop exceeds 50% of inlet absolute pressure. Check cavitation / flashing or choked gas flow.")
        }

        return FlowSizingResult(
            valid = true,
            errors = emptyList(),
            warnings = warnings,
            flowGpm = flowGpm,
            flowM3h = flowM3h,
            dpBar = dpBar,
            dpPsi = dpPsi,
            requiredCv = requiredCv,
            requiredKv = requiredKv,
            estimatedVelocityMs = velocityMs,
            gasQuickCv = gasQuickCv,
            gasChokedRisk = choked,
            sizingStatus = status
        )
    }

    // ---------------- 5. UNIT & GST CONVERTER ----------------

    fun convertUnitCategory(category: String, value: Double): List<ConversionLine> = when (category) {
        "Pressure" -> listOf(
            ConversionLine("${fmt3(value)} bar -> psi", "${fmt3(value * BAR_TO_PSI)} psi"),
            ConversionLine("${fmt3(value)} bar -> kg/cm2", "${fmt3(value * BAR_TO_KGCM2)} kg/cm2"),
            ConversionLine("${fmt3(value)} bar -> MPa", "${fmt3(value * BAR_TO_MPA)} MPa"),
            ConversionLine("${fmt3(value)} bar -> kPa", "${fmt3(value * 100.0)} kPa"),
            ConversionLine("${fmt3(value)} psi -> bar", "${fmt3(value / BAR_TO_PSI)} bar"),
            ConversionLine("${fmt3(value)} kg/cm2 -> bar", "${fmt3(value / BAR_TO_KGCM2)} bar")
        )
        "Length / Bore" -> listOf(
            ConversionLine("${fmt3(value)} mm -> inches", "${fmt3(value / 25.4)} in"),
            ConversionLine("${fmt3(value)} inches -> mm", "${fmt3(value * 25.4)} mm"),
            ConversionLine("${fmt3(value)} mm -> feet", "${fmt3(value / 304.8)} ft"),
            ConversionLine("${fmt3(value)} m -> feet", "${fmt3(value * 3.28084)} ft")
        )
        "Weight" -> listOf(
            ConversionLine("${fmt3(value)} kg -> pounds (lb)", "${fmt3(value * 2.2046226)} lb"),
            ConversionLine("${fmt3(value)} lb -> kg", "${fmt3(value / 2.2046226)} kg"),
            ConversionLine("${fmt3(value)} kg -> Metric Ton (MT)", "${fmt3(value / 1000.0)} MT"),
            ConversionLine("${fmt3(value)} MT -> kg", "${fmt3(value * 1000.0)} kg")
        )
        "Temperature" -> {
            val cToF = (value * 9.0 / 5.0) + 32.0
            val cToK = value + 273.15
            val fToC = (value - 32.0) * 5.0 / 9.0
            val kToC = value - 273.15
            listOf(
                ConversionLine("${fmt2(value)} C -> F", "${fmt2(cToF)} F"),
                ConversionLine("${fmt2(value)} C -> K", "${fmt2(cToK)} K"),
                ConversionLine("${fmt2(value)} F -> C", "${fmt2(fToC)} C"),
                ConversionLine("${fmt2(value)} K -> C", "${fmt2(kToC)} C")
            )
        }
        "Torque" -> listOf(
            ConversionLine("${fmt3(value)} N-m -> ft-lb", "${fmt3(value * 0.737562)} ft-lb"),
            ConversionLine("${fmt3(value)} N-m -> in-lb", "${fmt3(value * 8.850746)} in-lb"),
            ConversionLine("${fmt3(value)} N-m -> kg-m", "${fmt3(value * 0.101972)} kg-m"),
            ConversionLine("${fmt3(value)} ft-lb -> N-m", "${fmt3(value * 1.355818)} N-m"),
            ConversionLine("${fmt3(value)} kg-m -> N-m", "${fmt3(value * 9.80665)} N-m")
        )
        "Flow / Cv-Kv" -> listOf(
            ConversionLine("${fmt3(value)} Cv -> Kv", "${fmt3(cvToKv(value))} Kv"),
            ConversionLine("${fmt3(value)} Kv -> Cv", "${fmt3(kvToCv(value))} Cv"),
            ConversionLine("${fmt3(value)} m3/h -> US GPM", "${fmt3(value * FlowUnit.M3H.toGpmFactor)} GPM"),
            ConversionLine("${fmt3(value)} US GPM -> m3/h", "${fmt3(value / FlowUnit.M3H.toGpmFactor)} m3/h"),
            ConversionLine("${fmt3(value)} m3/h -> LPM", "${fmt3(value * (1000.0 / 60.0))} LPM"),
            ConversionLine("${fmt3(value)} LPM -> US GPM", "${fmt3(value * FlowUnit.LPM.toGpmFactor)} GPM")
        )
        else -> emptyList()
    }

    fun calculateGst(
        amount: Double,
        gstPct: Double,
        exclusive: Boolean,
        taxSplitMode: TaxSplitMode
    ): GstResult {
        val errors = mutableListOf<String>()
        if (!amount.isFinite() || amount < 0.0) errors.add("Amount cannot be negative.")
        if (!gstPct.isFinite() || gstPct < 0.0 || gstPct > 28.0) errors.add("GST slab must be between 0% and 28%.")
        if (errors.isNotEmpty()) return GstResult(valid = false, errors = errors)

        val effectiveRate = if (taxSplitMode == TaxSplitMode.WITHOUT_GST) 0.0 else gstPct
        val base = if (exclusive) amount else amount / (1.0 + effectiveRate / 100.0)
        val gstAmt = if (exclusive) base * (effectiveRate / 100.0) else amount - base
        val cgst = if (taxSplitMode == TaxSplitMode.LOCAL) gstAmt / 2.0 else 0.0
        val sgst = if (taxSplitMode == TaxSplitMode.LOCAL) gstAmt / 2.0 else 0.0
        val igst = if (taxSplitMode == TaxSplitMode.INTERSTATE) gstAmt else 0.0
        return GstResult(
            valid = true,
            errors = emptyList(),
            taxableValue = base,
            gstAmount = gstAmt,
            cgstAmount = cgst,
            sgstAmount = sgst,
            igstAmount = igst,
            grandTotal = base + gstAmt
        )
    }

    // ---------------- 6. EXPORTS (CSV, COPY TEXT, BRANDED HTML PDF) ----------------

    fun escapeCsvCell(value: String): String {
        val cleaned = value.replace("\r\n", " ").replace("\r", " ").replace("\n", " ")
        val isNum = cleaned.trim().matches(Regex("^-?\\d+(\\.\\d+)?$"))
        val safe = if (!isNum && cleaned.isNotEmpty() && cleaned[0] in charArrayOf('=', '+', '-', '@', '\t')) {
            "'$cleaned"
        } else {
            cleaned
        }
        return if (safe.contains(",") || safe.contains("\"")) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }

    fun buildQuoteShareText(
        company: CompanyInfo,
        valveDescription: String,
        size: String,
        pressureClass: String,
        material: String,
        qty: Double,
        gstPct: Double,
        pricingMode: PricingMode,
        taxSplitMode: TaxSplitMode,
        result: CostingResult
    ): String = buildString {
        appendLine("${company.companyName.ifBlank { "Ghanshyam Valves Private Limited" }} — Valve Quotation Estimate")
        appendLine("Item: $valveDescription | Size: $size | Class: $pressureClass | Material: $material")
        appendLine("Quantity: ${fmtQty(qty)} Nos")
        appendLine("Unit Price: INR ${fmtInrPlain(result.sellUnitPrice)} (Ex-Works)")
        appendLine("Taxable Value: INR ${fmtInrPlain(result.batchSubTotal)}")
        when (taxSplitMode) {
            TaxSplitMode.LOCAL -> {
                appendLine("CGST (${fmt1(gstPct / 2.0)}%): INR ${fmtInrPlain(result.cgstAmount)}")
                appendLine("SGST (${fmt1(gstPct / 2.0)}%): INR ${fmtInrPlain(result.sgstAmount)}")
            }
            TaxSplitMode.INTERSTATE -> appendLine("IGST (${fmt1(gstPct)}%): INR ${fmtInrPlain(result.igstAmount)}")
            TaxSplitMode.WITHOUT_GST -> appendLine("GST: 0% (Without GST / Export LUT)")
        }
        appendLine("Grand Total: INR ${fmtInrPlain(result.batchGrandTotal)}")
        appendLine("Basis: ${pricingMode.label} | Eff. Margin ${fmt1(result.effectiveMarginPct)}% / Markup ${fmt1(result.effectiveMarkupPct)}%")
    }.trimEnd()

    fun buildApi598ShareText(
        company: CompanyInfo,
        res: Api598Result,
        unit: PressureUnit
    ): String = buildString {
        appendLine("${company.companyName.ifBlank { "Ghanshyam Valves Private Limited" }} — API 598 Test Sheet")
        appendLine("Standard: ${res.standardLabel}")
        appendLine("Class: ${res.pressureClass} | Size: NPS ${res.npsSpec.nps} (DN${res.npsSpec.dn})")
        appendLine("Material: ${res.materialGroup.label}")
        appendLine("CWP Rating: ${fmt1(unit.fromBar(res.cwpBar))} ${unit.shortLabel}")
        appendLine("Hydro Shell (1.5x): ${fmt1(unit.fromBar(res.shellHydroBar))} ${unit.shortLabel} | Min Hold: ${res.shellDurationSec} s")
        if (res.backseatHydroBar != null && res.backseatDurationSec != null) {
            appendLine("Hydro Backseat (1.1x): ${fmt1(unit.fromBar(res.backseatHydroBar))} ${unit.shortLabel} | Min Hold: ${res.backseatDurationSec} s")
        }
        appendLine("Hydro Seat Closure (1.1x): ${fmt1(unit.fromBar(res.seatHydroBar))} ${unit.shortLabel} | Min Hold: ${res.closureDurationSec} s")
        appendLine("Pneumatic Air Seat: ${fmt1(unit.fromBar(res.pneumaticLowBarMin))} - ${fmt1(unit.fromBar(res.pneumaticLowBarMax))} ${unit.shortLabel}")
        appendLine("Shell Leakage Limit: ${res.shellLeakageRule}")
        appendLine("Closure Leakage Limit: ${res.closureLeakageSummary}")
    }.trimEnd()

    fun buildWeightShareText(
        company: CompanyInfo,
        shape: WeightShape,
        alloy: AlloySpec,
        dimSummary: String,
        qty: Double,
        wastagePct: Double,
        ratePerKg: Double,
        res: WeightResult
    ): String = buildString {
        appendLine("${company.companyName.ifBlank { "Ghanshyam Valves Private Limited" }} — RM Weight & Cost")
        appendLine("Shape: ${shape.label} | Grade: ${alloy.label}")
        appendLine("Dimensions: $dimSummary | Qty: ${fmtQty(qty)} | Wastage: ${fmt1(wastagePct)}%")
        appendLine("Net Unit Wt: ${fmt3(res.unitNetKg)} kg | Gross Unit Wt: ${fmt3(res.unitGrossKg)} kg")
        appendLine("Total Gross Wt: ${fmt3(res.totalGrossKg)} kg (${fmt3(res.totalMetricTons)} MT)")
        appendLine("Rate: INR ${fmtInrPlain(ratePerKg)}/kg | Est. RM Cost: INR ${fmtInrPlain(res.totalMaterialCost)}")
    }.trimEnd()

    fun buildBrandedReportHtml(
        company: CompanyInfo,
        title: String,
        subtitle: String,
        rows: List<Pair<String, String>>,
        footerNote: String = "Generated from GVPL Nexus ERP — Valve Engineering Tools"
    ): String {
        val esc: (String) -> String = { s ->
            s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        }
        val rowsHtml = rows.joinToString("\n") { (k, v) ->
            "<tr><td class='k'>${esc(k)}</td><td class='v'>${esc(v)}</td></tr>"
        }
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: Arial, sans-serif; color: #0f172a; margin: 24px; font-size: 12px; }
                .hdr { border-bottom: 2px solid #1d4ed8; padding-bottom: 10px; margin-bottom: 16px; display: flex; justify-content: space-between; align-items: flex-end; }
                .co { font-size: 18px; font-weight: 700; color: #0f172a; }
                .meta { font-size: 10px; color: #475569; margin-top: 3px; }
                .badge { background: #eff6ff; color: #1d4ed8; border: 1px solid #bfdbfe; padding: 4px 10px; border-radius: 4px; font-size: 10px; font-weight: 700; }
                h2 { margin: 0 0 4px 0; font-size: 15px; }
                .sub { color: #475569; font-size: 11px; margin-bottom: 14px; }
                table { width: 100%; border-collapse: collapse; margin-top: 8px; }
                td { border: 1px solid #cbd5e1; padding: 7px 10px; }
                td.k { width: 42%; background: #f8fafc; font-weight: 600; color: #334155; }
                td.v { width: 58%; font-family: Consolas, monospace; color: #0f172a; }
                .ftr { margin-top: 20px; border-top: 1px solid #cbd5e1; padding-top: 8px; font-size: 10px; color: #64748b; display: flex; justify-content: space-between; }
              </style>
            </head>
            <body>
              <div class="hdr">
                <div>
                  <div class="co">${esc(company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })}</div>
                  <div class="meta">${esc(company.address)} | GSTIN: ${esc(company.gstin)} | ${esc(company.phone)}</div>
                </div>
                <div class="badge">ENGINEERING SUBMITTAL</div>
              </div>
              <h2>${esc(title)}</h2>
              <div class="sub">${esc(subtitle)}</div>
              <table>
                $rowsHtml
              </table>
              <div class="ftr">
                <span>${esc(footerNote)}</span>
                <span>Authorized QA / Engineering Sign-Off</span>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun buildFlangeTableHtml(company: CompanyInfo, flanges: List<FlangeDimension>, filterClass: String): String {
        val esc: (String) -> String = { s ->
            s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        }
        val bodyRows = flanges.joinToString("\n") { f ->
            "<tr><td>${esc(f.nps)}</td><td>DN${f.dn}</td><td>${esc(f.pressureClass)}</td><td>${fmt1(f.odMm)}</td><td>${fmt1(f.pcdMm)}</td><td>${f.boltCount}</td><td>${fmt1(f.holeDiaMm)}</td><td>${esc(f.boltSizeIn)}</td><td>${fmt1(f.rfHeightMm)}</td></tr>"
        }
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: Arial, sans-serif; color: #0f172a; margin: 22px; font-size: 11px; }
                .hdr { border-bottom: 2px solid #1d4ed8; padding-bottom: 8px; margin-bottom: 12px; }
                .co { font-size: 17px; font-weight: 700; }
                .meta { font-size: 10px; color: #475569; }
                table { width: 100%; border-collapse: collapse; margin-top: 10px; }
                th { background: #1e293b; color: #ffffff; padding: 6px; text-align: left; font-size: 10px; }
                td { border: 1px solid #cbd5e1; padding: 5px 6px; font-family: Consolas, monospace; }
              </style>
            </head>
            <body>
              <div class="hdr">
                <div class="co">${esc(company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })}</div>
                <div class="meta">ASME B16.5 Flange Dimension Reference — Class: ${esc(filterClass)}</div>
              </div>
              <table>
                <thead><tr><th>NPS</th><th>DN</th><th>Class</th><th>OD (mm)</th><th>PCD (mm)</th><th>Bolts</th><th>Hole (mm)</th><th>Bolt Dia</th><th>RF (mm)</th></tr></thead>
                <tbody>$bodyRows</tbody>
              </table>
            </body>
            </html>
        """.trimIndent()
    }

    // ---------------- FORMATTING HELPERS ----------------

    fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    fun fmt3(v: Double): String = String.format(Locale.US, "%.3f", v)
    fun fmtQty(v: Double): String = if (abs(v - v.roundToLong()) < 0.001) v.roundToLong().toString() else fmt2(v)
    fun fmtInrPlain(v: Double): String = String.format(Locale.US, "%.2f", v)
}
