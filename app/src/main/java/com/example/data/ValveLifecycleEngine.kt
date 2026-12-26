package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

enum class ClosureDirection { BI_DIRECTIONAL, UNI_DIRECTIONAL, NA }

enum class SpecialValveTestKey {
    TRUNNION_BEARING,
    BELLOW_HELIUM,
    SAFETY_POP,
    CONTROL_CV,
    CRYOGENIC_COLD_BOX,
    FIRE_SAFE,
    FUGITIVE_EMISSION,
    TORQUE_TEST
}

data class ValveLifecycleSpec(
    val code: String,
    val name: String,
    val family: String,
    val closureDirection: ClosureDirection,
    val backseatApplicable: Boolean,
    val specialTests: List<SpecialValveTestKey>,
    val defaultRoutingSteps: List<String>,
    val requiredSubChecks: List<String> = emptyList()
)

data class ValveTestPressureResult(
    val cwpBar: Double,
    val shellHydroBar: Double,
    val backseatHydroBar: Double,
    val seatHydroBar: Double,
    val airSeatBar: Double,
    val closureDirection: ClosureDirection,
    val backseatApplicable: Boolean,
    val minHoldTimeSec: Int,
    val chlorideLimitPpm: Int?,
    val testMedium: String,
    val defaultLeakageRate: String,
    val specialTests: List<SpecialValveTestKey>
)

data class SalesQapMeta(
    val designStandard: String = "ASME B16.34",
    val pressureClass: String = "150#",
    val sizeNbDn: String = "",
    val endConnection: String = "Flanged RF",
    val inspectionAgency: String = "In-House QC",
    val qapStatus: String = "PENDING",
    val qapDocRef: String = "",
    val gadStatus: String = "PENDING",
    val gadDocRef: String = ""
)

data class SerialAssemblyMeta(
    val stemHeatNo: String = "",
    val seatMaterial: String = "",
    val gasketSpec: String = "",
    val glandPacking: String = "",
    val boltingSpec: String = "",
    val actuatorMake: String = "",
    val actuatorModel: String = "",
    val gearRatio: String = "",
    val limitSwitch: String = ""
)

data class TpiWitnessMeta(
    val holdPoints: List<String> = listOf("PENDING", "PENDING", "PENDING", "PENDING"),
    val callLetterNo: String = "",
    val callDate: String = "",
    val ibrForm3cSigned: Boolean = false,
    val ibrHardPunchVerified: Boolean = false
)

data class Stage8DispatchMeta(
    val blastingStandard: String = "Sa 2.5",
    val primerCoat: String = "",
    val intermediateCoat: String = "",
    val finishCoat: String = "",
    val dftMicrons: Double = 0.0,
    val adhesionOk: Boolean = false,
    val ralCode: String = "",
    val nameplateVerified: Boolean = false,
    val flowArrowVerified: Boolean = false,
    val monogramVerified: Boolean = false,
    val monogramType: String = "",
    val adminOverrideReason: String = ""
)

data class ComplianceGateResult(
    val allowed: Boolean,
    val requiresAdminOverride: Boolean,
    val blockers: List<String>,
    val warnings: List<String>
)

object ValveLifecycleEngine {

    val DESIGN_STANDARDS = listOf(
        "API 600", "API 6D", "API 602", "API 594", "API 609",
        "ASME B16.34", "BS 1873", "DIN", "IS"
    )

    val PRESSURE_CLASSES_FULL = listOf(
        "150#", "300#", "600#", "800#", "900#", "1500#", "2500#",
        "PN10", "PN16", "PN25", "PN40"
    )

    val END_CONNECTIONS_FULL = listOf(
        "Flanged RF", "Flanged RTJ", "BW (Butt Weld)", "SW (Socket Weld)",
        "Screwed (NPT/BSP)", "Tri-Clamp", "Wafer", "Lug"
    )

    val INSPECTION_AGENCIES = listOf(
        "In-House QC", "IBR (Indian Boiler Regulations)", "TUV", "Lloyds (LR)",
        "BV (Bureau Veritas)", "DNV", "EIL", "PDIL", "SGS", "Client TPI"
    )

    val QAP_APPROVAL_STATUSES = listOf("PENDING", "SUBMITTED", "APPROVED", "HOLD")

    val MATERIAL_GRADES_FULL = listOf(
        "WCB", "WCC", "LCB", "CF8", "CF8M", "CF3", "CF3M",
        "A105", "F304", "F316", "F11", "F22", "Duplex (F51/2205)",
        "Monel 400", "Cast Iron", "Bronze"
    )

    val COMPONENT_ROLES = listOf(
        "Body", "Bonnet", "Disc", "Wedge", "Ball", "Plug", "Stem", "Seat Ring", "Bolts"
    )

    val MTC_TYPES = listOf("EN 10204 3.1", "EN 10204 3.2", "Pending MTC")

    val NDT_METHODS = listOf(
        "VT (MSS SP-55)", "RT (ASME B16.34)", "UT", "MPI / MT", "LPI / PT", "PMI"
    )

    val SPECIAL_PROCESS_OPTIONS = listOf(
        "Hardfacing / Stelliting", "PWHT", "Nitriding", "Pickling / Passivation"
    )

    val SEAT_MATERIAL_OPTIONS = listOf(
        "PTFE", "RPTFE", "PEEK", "Viton", "EPDM", "Metal-to-Metal", "Stellite"
    )

    val GASKET_OPTIONS = listOf(
        "Spiral Wound SS316+Graphite", "PTFE", "SS316L+Graphite", "Ring Joint (RTJ)", "Graphite"
    )

    val GLAND_PACKING_OPTIONS = listOf(
        "Graphite", "PTFE", "Braided Graphite + Inconel Wire", "Grafoil"
    )

    val BOLTING_OPTIONS = listOf("B7/2H", "B8/8", "B8M/8M", "L7/4", "B16/4")

    val LEAKAGE_RATE_OPTIONS = listOf(
        "API 598 Zero Leakage",
        "ISO 5208 Rate A",
        "ISO 5208 Rate B",
        "ISO 5208 Rate C",
        "ISO 5208 Rate D"
    )

    val TPI_HOLD_POINT_LABELS = listOf(
        "1. Raw Material / MTC Review",
        "2. Hydro / Air Seat Test Witness",
        "3. Strip-down / Dimensional Check",
        "4. Final Visual & Stamping"
    )

    val HOLD_POINT_STATUSES = listOf("PENDING", "WITNESSED", "APPROVED", "HOLD", "N/A")

    val BLASTING_STANDARDS = listOf("Sa 2.5", "Sa 2.0", "St 3", "SS Pickled / Passivated")

    val VALVE_FAMILIES = listOf(
        "Gate", "Globe & Needle", "Ball", "Check & NRV",
        "Butterfly", "Plug, Diaphragm & Pinch",
        "Safety, Relief & Control", "Specialty, Strainers & Traps"
    )

    private val GATE_STEPS = listOf(
        "RM / Casting Receipt & MTC Verify",
        "NDT (VT MSS SP-55 / RT / MPI)",
        "CNC / VTL Body & Bonnet Machining",
        "Hardfacing / Stelliting (Wedge/Seat)",
        "Flange Drilling & Face-to-Face QC",
        "Sub-Assembly & Stem/Trim Mapping",
        "API 598 Shell / Backseat / Seat Hydro & Air",
        "TPI / IBR Witness & IRN",
        "Blasting Sa 2.5, Painting DFT & Nameplate"
    )

    private val GLOBE_STEPS = listOf(
        "RM / Forging Receipt & MTC Verify",
        "NDT (VT / UT / MPI / PMI)",
        "CNC Body, Seat Pocket & Bonnet Machining",
        "Plug/Disc Lapping & Stelliting",
        "Stem Threading & In-Process Dim QC",
        "Sub-Assembly & Soft/Gland Packing Check",
        "API 598 Shell / Backseat / Uni-Seat Hydro & Air",
        "TPI / IBR Witness & IRN",
        "Painting DFT, Nameplate & Dispatch"
    )

    private val BALL_STEPS = listOf(
        "RM / Bar / Casting Receipt & MTC Verify",
        "NDT (VT / LPI / PMI)",
        "CNC Body & End-Piece Machining",
        "Ball Grinding & Mirror Lapping",
        "Drilling & Anti-Blowout Stem Slot",
        "PTFE/RPTFE/PEEK Seat & Assembly",
        "API 598 Bi-Dir Hydro & Air Seat Test",
        "Torque / Fire-Safe / Witness Verification",
        "Painting DFT, Nameplate & Packing"
    )

    private val CHECK_STEPS = listOf(
        "RM / Casting Receipt & MTC Verify",
        "NDT (VT / RT / LPI)",
        "CNC / VTL Body & Seat Machining",
        "Hinge / Spring / Disc Sub-Assembly",
        "Uni-Dir Seat Closure & Hydro Test",
        "TPI / IBR Witness & IRN",
        "Painting DFT, Flow Arrow Nameplate & Packing"
    )

    private val BUTTERFLY_STEPS = listOf(
        "RM / Casting Receipt & MTC Verify",
        "NDT (VT / MPI / PMI)",
        "VTL Body, Shaft Bore & Disc Machining",
        "Liner / Metal-Seat Assembly & Torque Check",
        "Gearbox / Actuator Mounting",
        "API 598 Bi-Dir Hydro & Air Seat Test",
        "Painting DFT, Nameplate & Packing"
    )

    private val PLUG_DIAPHRAGM_STEPS = listOf(
        "RM / Casting Receipt & MTC Verify",
        "NDT (VT / LPI / PMI)",
        "CNC Body & Cavity Machining",
        "Sleeve / Diaphragm / Plug Fitting",
        "Hydro Shell & Closure Test",
        "Painting DFT, Nameplate & Packing"
    )

    private val SAFETY_CONTROL_STEPS = listOf(
        "RM / Forging Receipt & MTC Verify",
        "NDT (VT / UT / LPI / PMI)",
        "Precision Nozzle / Trim Machining",
        "Spring / Actuator Calibration & Assembly",
        "Shell Hydro & Set/Pop-Up or Cv Test",
        "TPI / IBR Witness & Seal/Stamping",
        "Painting DFT, Nameplate & Packing"
    )

    private val SPECIALTY_STEPS = listOf(
        "RM / Casting Receipt & MTC Verify",
        "NDT (VT / LPI)",
        "CNC / VTL Machining & Drilling",
        "Screen / Trim / Glass Assembly",
        "Hydro Shell & Functional QC",
        "Painting DFT, Nameplate & Packing"
    )

    val CATALOG: List<ValveLifecycleSpec> = listOf(
        // Gate (8)
        ValveLifecycleSpec("GV", "GATE VALVE", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GATE_STEPS),
        ValveLifecycleSpec("FBGV", "FB GATE VALVE (FULL BORE)", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST, SpecialValveTestKey.FUGITIVE_EMISSION), GATE_STEPS),
        ValveLifecycleSpec("RBGV", "RB GATE VALVE (REDUCED BORE)", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GATE_STEPS),
        ValveLifecycleSpec("GBGV", "GB GATE VALVE (GEAR BOX)", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GATE_STEPS + "Gearbox Mounting & Ratio Check", listOf("Gearbox Make/Model/Ratio")),
        ValveLifecycleSpec("KNGV", "KNIFE GATE VALVE", "Gate", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), GATE_STEPS, listOf("Blade Flatness & Elastomer Seal")),
        ValveLifecycleSpec("SLGV", "SLAB GATE VALVE", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), GATE_STEPS),
        ValveLifecycleSpec("TCGV", "THROUGH CONDUIT GATE VALVE", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.FUGITIVE_EMISSION, SpecialValveTestKey.TORQUE_TEST), GATE_STEPS),
        ValveLifecycleSpec("PSGV", "PARALLEL SLIDE GATE VALVE", "Gate", ClosureDirection.BI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GATE_STEPS),
        // Globe & Needle (9)
        ValveLifecycleSpec("GLV", "GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GLOBE_STEPS),
        ValveLifecycleSpec("FBGL", "FB GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GLOBE_STEPS),
        ValveLifecycleSpec("YGLV", "Y-GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GLOBE_STEPS),
        ValveLifecycleSpec("YFGL", "Y-FB GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GLOBE_STEPS),
        ValveLifecycleSpec("AGLV", "ANGLE GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.TORQUE_TEST), GLOBE_STEPS),
        ValveLifecycleSpec("BSGL", "BELLOW SEAL GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, listOf(SpecialValveTestKey.BELLOW_HELIUM, SpecialValveTestKey.FUGITIVE_EMISSION), GLOBE_STEPS + "Bellow Helium Leak Test", listOf("Bellow Welding & Helium Leak Check")),
        ValveLifecycleSpec("NDLV", "NEEDLE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), GLOBE_STEPS),
        ValveLifecycleSpec("NDGL", "NEEDLE GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, emptyList(), GLOBE_STEPS),
        ValveLifecycleSpec("FNDG", "FB NEEDLE GLOBE VALVE", "Globe & Needle", ClosureDirection.UNI_DIRECTIONAL, true, emptyList(), GLOBE_STEPS),
        // Ball (10)
        ValveLifecycleSpec("BV", "BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("FBBV", "FB BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.FUGITIVE_EMISSION, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("RBBV", "RB BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("WFBV", "WAFER BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("FLBV", "FLOATING BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("TRBV", "TRUNNION MOUNTED BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TRUNNION_BEARING, SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.FUGITIVE_EMISSION, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS + "Trunnion / Bearing Assembly Check", listOf("Trunnion Bearing & DBB Cavity Check")),
        ValveLifecycleSpec("3WBV", "THREE WAY BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("4WBV", "FOUR WAY BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("TEBV", "TOP ENTRY BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TRUNNION_BEARING, SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), BALL_STEPS),
        ValveLifecycleSpec("STCB", "SANITARY TRI-CLAMP BALL VALVE", "Ball", ClosureDirection.BI_DIRECTIONAL, false, emptyList(), BALL_STEPS + "Pickling / Passivation & Surface Ra Check"),
        // Check & NRV (16)
        ValveLifecycleSpec("CHKV", "CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("LCV", "LIFT CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("FBCK", "FB CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("SWCV", "SWING CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("PCKV", "PISTON CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("BCKV", "BALL CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("WFCV", "WAFER CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("DPCV", "DUAL PLATE CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("TDCV", "TILTING DISC CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("NZCV", "NOZZLE CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("STCV", "STOP CHECK VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, true, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("NRV", "NON-RETURN VALVE (NRV)", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("FLPN", "FLAP NRV", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("SPNV", "SPRING NRV", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("DLNV", "DUAL NRV", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        ValveLifecycleSpec("FTV", "FOOT VALVE", "Check & NRV", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), CHECK_STEPS),
        // Butterfly (6)
        ValveLifecycleSpec("BTFY", "BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        ValveLifecycleSpec("WBTF", "WAFER TYPE BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        ValveLifecycleSpec("LBTF", "LUG TYPE BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        ValveLifecycleSpec("DFBF", "DOUBLE FLANGED BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        ValveLifecycleSpec("TOBF", "TRIPLE OFFSET BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        ValveLifecycleSpec("HPBF", "HIGH PERFORMANCE BUTTERFLY VALVE", "Butterfly", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FIRE_SAFE, SpecialValveTestKey.FUGITIVE_EMISSION, SpecialValveTestKey.TORQUE_TEST), BUTTERFLY_STEPS),
        // Plug, Diaphragm & Pinch (9)
        ValveLifecycleSpec("PLGV", "PLUG VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("LPLG", "LUBRICATED PLUG VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("NPLG", "NON-LUBRICATED PLUG VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("SPLG", "SLEEVE LINED PLUG VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("EPLG", "ECCENTRIC PLUG VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.TORQUE_TEST), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("DPHM", "DIAPHRAGM VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, emptyList(), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("WDPH", "WEIR TYPE DIAPHRAGM VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, emptyList(), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("SDPH", "STRAIGHT THROUGH DIAPHRAGM VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, emptyList(), PLUG_DIAPHRAGM_STEPS),
        ValveLifecycleSpec("PNCH", "PINCH VALVE", "Plug, Diaphragm & Pinch", ClosureDirection.BI_DIRECTIONAL, false, emptyList(), PLUG_DIAPHRAGM_STEPS),
        // Safety, Relief & Control (9)
        ValveLifecycleSpec("SFV", "SAFETY VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.SAFETY_POP), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("PRV", "PRESSURE RELIEF VALVE (PRV)", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.SAFETY_POP), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("SPRV", "SAFETY RELIEF VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.SAFETY_POP), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("PORV", "PILOT OPERATED RELIEF VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.SAFETY_POP), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("PRDV", "PRESSURE REDUCING VALVE (PRV)", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.CONTROL_CV), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("VBV", "VACUUM BREAKER VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.BELLOW_HELIUM), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("CTLV", "CONTROL VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.CONTROL_CV), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("SLNV", "SOLENOID VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, listOf(SpecialValveTestKey.CONTROL_CV), SAFETY_CONTROL_STEPS),
        ValveLifecycleSpec("FLTV", "FLOAT VALVE", "Safety, Relief & Control", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SAFETY_CONTROL_STEPS),
        // Specialty, Strainers, Traps & Accessories (18)
        ValveLifecycleSpec("FLBV2", "FLUSH BOTTOM VALVE", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("TKBV", "TANK BOTTOM VALVE", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("MNFV", "MANIFOLD VALVE (2-WAY / 3-WAY / 5-WAY)", "Specialty, Strainers & Traps", ClosureDirection.BI_DIRECTIONAL, false, listOf(SpecialValveTestKey.FUGITIVE_EMISSION), SPECIALTY_STEPS),
        ValveLifecycleSpec("ARV", "AIR RELEASE VALVE", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("QEV", "QUICK EXHAUST VALVE", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("SHLV", "SHUTTLE VALVE", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("YSTR", "Y-STRAINER", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("BSST", "BASKET STRAINER", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("BKST", "BUCKET STRAINER", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("TSTR", "T-TYPE STRAINER", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("STTP", "STEAM TRAP", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("TDTP", "TD TRAP (THERMODYNAMIC)", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("BFST", "BALL FLOAT STEAM TRAP", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("IBST", "INVERTED BUCKET STEAM TRAP", "Specialty, Strainers & Traps", ClosureDirection.UNI_DIRECTIONAL, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("SGLS", "SIGHT GLASS", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("IGLS", "INLINE SIGHT GLASS", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), SPECIALTY_STEPS),
        ValveLifecycleSpec("TEST", "TEST", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), listOf("Dimensional & Hardness QC", "Hydro / Functional QC", "Packing")),
        ValveLifecycleSpec("SPARE", "SPARE", "Specialty, Strainers & Traps", ClosureDirection.NA, false, emptyList(), listOf("CNC Precision Machining", "Dimensional & Hardness QC", "Packing"))
    )

    private val CWP_CS = mapOf(
        "150#" to 19.6, "300#" to 51.1, "600#" to 102.1, "800#" to 136.2,
        "900#" to 153.2, "1500#" to 255.3, "2500#" to 425.5,
        "PN10" to 10.0, "PN16" to 16.0, "PN25" to 25.0, "PN40" to 40.0
    )

    private val CWP_SS = mapOf(
        "150#" to 19.0, "300#" to 49.6, "600#" to 99.3, "800#" to 132.4,
        "900#" to 148.9, "1500#" to 248.2, "2500#" to 413.7,
        "PN10" to 10.0, "PN16" to 16.0, "PN25" to 25.0, "PN40" to 40.0
    )

    private val CWP_ALLOY = mapOf(
        "150#" to 19.8, "300#" to 51.7, "600#" to 103.4, "800#" to 137.9,
        "900#" to 155.1, "1500#" to 258.6, "2500#" to 430.9,
        "PN10" to 10.0, "PN16" to 16.0, "PN25" to 25.0, "PN40" to 40.0
    )

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0

    fun isStainlessOrAlloy(materialGrade: String?): Boolean {
        val g = materialGrade.orEmpty().uppercase()
        return Regex("CF8|CF3|F304|F316|SS304|SS316|DUPLEX|F51|2205|MONEL").containsMatchIn(g)
    }

    fun findSpec(valveTypeOrName: String?): ValveLifecycleSpec? {
        val q = valveTypeOrName.orEmpty().trim().uppercase()
        if (q.isEmpty()) return null
        CATALOG.firstOrNull { it.name.uppercase() == q || it.code.uppercase() == q }?.let { return it }
        return CATALOG.filter { item ->
            val clean = item.name.uppercase().replace(Regex("\\s*\\(.*?\\)\\s*"), "").trim()
            clean.length >= 4 && q.contains(clean)
        }.maxByOrNull { it.name.length }
    }

    fun resolveDynamicProcessSteps(
        valveTypeOrName: String,
        configMasters: List<ConfigMasterRecord>
    ): List<String> {
        val spec = findSpec(valveTypeOrName)
        val defaults = spec?.defaultRoutingSteps ?: GATE_STEPS
        val famKey = spec?.family?.trim()?.lowercase().orEmpty()
        val typeKey = valveTypeOrName.trim().lowercase()
        val custom = configMasters
            .filter { it.masterType == "PROCESS_STAGE" && it.status == "ACTIVE" }
            .filter { c ->
                val cat = c.category.trim().lowercase()
                val ref = c.refCode.trim().lowercase()
                (cat.isNotEmpty() || ref.isNotEmpty()) && (
                    cat == typeKey || (famKey.isNotEmpty() && cat == famKey) || (typeKey.isNotEmpty() && ref.isNotEmpty() && typeKey.contains(ref))
                )
            }
            .sortedBy { if (it.numericA > 0) it.numericA else 999.0 }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
        return if (custom.isEmpty()) defaults else (custom + defaults).distinct()
    }

    fun calculateTestPressures(
        pressureClass: String = "150#",
        materialGrade: String = "WCB",
        valveTypeName: String = "",
        sizeMm: Double = 50.0
    ): ValveTestPressureResult {
        val raw = pressureClass.trim().uppercase().ifEmpty { "150#" }
        val normCls = if (raw.startsWith("PN") || raw.endsWith("#")) raw else "$raw#"
        val mat = materialGrade.uppercase()
        val isSs = isStainlessOrAlloy(mat)
        val isAlloy = Regex("F11|F22|WC6|WC9").containsMatchIn(mat)
        val table = when {
            isSs -> CWP_SS
            isAlloy -> CWP_ALLOY
            else -> CWP_CS
        }
        val cwp = table[normCls] ?: 19.6
        val spec = findSpec(valveTypeName)
        val dir = spec?.closureDirection ?: ClosureDirection.BI_DIRECTIONAL
        val backseat = spec?.backseatApplicable ?: false
        val holdSec = when {
            sizeMm <= 50 -> 60
            sizeMm <= 150 -> 120
            sizeMm <= 300 -> 180
            else -> 300
        }
        val isMetalSeat = spec != null && (spec.family == "Gate" || spec.family == "Globe & Needle")
        return ValveTestPressureResult(
            cwpBar = cwp,
            shellHydroBar = round1(cwp * 1.5),
            backseatHydroBar = if (backseat) round1(cwp * 1.1) else 0.0,
            seatHydroBar = round1(cwp * 1.1),
            airSeatBar = 6.0,
            closureDirection = dir,
            backseatApplicable = backseat,
            minHoldTimeSec = holdSec,
            chlorideLimitPpm = if (isSs) 30 else null,
            testMedium = if (isSs) "Water + Corrosion Inhibitor (Chloride < 30 ppm)" else "Water with Corrosion Inhibitor",
            defaultLeakageRate = if (isMetalSeat) "API 598 Zero Leakage" else "ISO 5208 Rate A",
            specialTests = spec?.specialTests ?: emptyList()
        )
    }

    private const val QAP_TAG = "@QAP::"
    private const val ASM_TAG = "@ASM::"
    private const val TPI_TAG = "@TPI::"
    private const val S8_TAG = "@S8::"

    fun parseSalesQapMeta(remark: String?): SalesQapMeta {
        val txt = remark.orEmpty()
        val idx = txt.indexOf(QAP_TAG)
        if (idx < 0) return SalesQapMeta()
        val line = txt.substring(idx + QAP_TAG.length).lineSequence().firstOrNull()?.trim().orEmpty()
        return runCatching {
            val o = JSONObject(line)
            val norm = { s: String -> s.uppercase().takeIf { it in QAP_APPROVAL_STATUSES } ?: "PENDING" }
            SalesQapMeta(
                designStandard = o.optString("ds", "ASME B16.34"),
                pressureClass = o.optString("pc", "150#"),
                sizeNbDn = o.optString("sz", ""),
                endConnection = o.optString("ec", "Flanged RF"),
                inspectionAgency = o.optString("ia", "In-House QC"),
                qapStatus = norm(o.optString("qs", "PENDING")),
                qapDocRef = o.optString("qr", ""),
                gadStatus = norm(o.optString("gs", "PENDING")),
                gadDocRef = o.optString("gr", "")
            )
        }.getOrDefault(SalesQapMeta())
    }

    fun stripSalesQapMeta(remark: String?): String =
        remark.orEmpty().lines().filterNot { it.trim().startsWith(QAP_TAG) }.joinToString("\n").trim()

    fun mergeSalesQapMeta(plainRemark: String, meta: SalesQapMeta): String {
        val clean = stripSalesQapMeta(plainRemark)
        val o = JSONObject()
            .put("ds", meta.designStandard)
            .put("pc", meta.pressureClass)
            .put("sz", meta.sizeNbDn)
            .put("ec", meta.endConnection)
            .put("ia", meta.inspectionAgency)
            .put("qs", meta.qapStatus)
            .put("qr", meta.qapDocRef)
            .put("gs", meta.gadStatus)
            .put("gr", meta.gadDocRef)
        val tag = "$QAP_TAG$o"
        val combined = listOf(clean, tag).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.length <= 600) return combined
        val maxClean = (600 - tag.length - 1).coerceAtLeast(0)
        return if (maxClean > 0) "${clean.take(maxClean)}\n$tag" else tag.take(600)
    }

    fun parseSerialAssemblyMeta(remark: String?): SerialAssemblyMeta {
        val txt = remark.orEmpty()
        val idx = txt.indexOf(ASM_TAG)
        if (idx < 0) return SerialAssemblyMeta()
        val line = txt.substring(idx + ASM_TAG.length).lineSequence().firstOrNull()?.trim().orEmpty()
        return runCatching {
            val o = JSONObject(line)
            SerialAssemblyMeta(
                stemHeatNo = o.optString("st"),
                seatMaterial = o.optString("sm"),
                gasketSpec = o.optString("gk"),
                glandPacking = o.optString("gp"),
                boltingSpec = o.optString("bl"),
                actuatorMake = o.optString("am"),
                actuatorModel = o.optString("ad"),
                gearRatio = o.optString("gr"),
                limitSwitch = o.optString("ls")
            )
        }.getOrDefault(SerialAssemblyMeta())
    }

    fun stripSerialAssemblyMeta(remark: String?): String =
        remark.orEmpty().lines().filterNot { it.trim().startsWith(ASM_TAG) }.joinToString("\n").trim()

    fun mergeSerialAssemblyMeta(plainRemark: String, meta: SerialAssemblyMeta): String {
        val clean = stripSerialAssemblyMeta(plainRemark)
        val o = JSONObject()
        if (meta.stemHeatNo.isNotBlank()) o.put("st", meta.stemHeatNo.trim())
        if (meta.seatMaterial.isNotBlank()) o.put("sm", meta.seatMaterial.trim())
        if (meta.gasketSpec.isNotBlank()) o.put("gk", meta.gasketSpec.trim())
        if (meta.glandPacking.isNotBlank()) o.put("gp", meta.glandPacking.trim())
        if (meta.boltingSpec.isNotBlank()) o.put("bl", meta.boltingSpec.trim())
        if (meta.actuatorMake.isNotBlank()) o.put("am", meta.actuatorMake.trim())
        if (meta.actuatorModel.isNotBlank()) o.put("ad", meta.actuatorModel.trim())
        if (meta.gearRatio.isNotBlank()) o.put("gr", meta.gearRatio.trim())
        if (meta.limitSwitch.isNotBlank()) o.put("ls", meta.limitSwitch.trim())
        if (o.length() == 0) return clean
        val tag = "$ASM_TAG$o"
        val combined = listOf(clean, tag).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.length <= 500) return combined
        val maxClean = (500 - tag.length - 1).coerceAtLeast(0)
        return if (maxClean > 0) "${clean.take(maxClean)}\n$tag" else tag.take(500)
    }

    fun parseTpiWitnessMeta(remark: String?): TpiWitnessMeta {
        val txt = remark.orEmpty()
        val idx = txt.indexOf(TPI_TAG)
        if (idx < 0) return TpiWitnessMeta()
        val line = txt.substring(idx + TPI_TAG.length).lineSequence().firstOrNull()?.trim().orEmpty()
        return runCatching {
            val o = JSONObject(line)
            val arr = o.optJSONArray("hp") ?: JSONArray()
            val hp = List(4) { i -> arr.optString(i, "PENDING").ifBlank { "PENDING" } }
            TpiWitnessMeta(
                holdPoints = hp,
                callLetterNo = o.optString("cl"),
                callDate = o.optString("cd"),
                ibrForm3cSigned = o.optInt("i3", 0) == 1,
                ibrHardPunchVerified = o.optInt("ip", 0) == 1
            )
        }.getOrDefault(TpiWitnessMeta())
    }

    fun stripTpiWitnessMeta(remark: String?): String =
        remark.orEmpty().lines().filterNot { it.trim().startsWith(TPI_TAG) }.joinToString("\n").trim()

    fun mergeTpiWitnessMeta(plainRemark: String, meta: TpiWitnessMeta): String {
        val clean = stripTpiWitnessMeta(plainRemark)
        val arr = JSONArray()
        meta.holdPoints.take(4).forEach { arr.put(it) }
        while (arr.length() < 4) arr.put("PENDING")
        val o = JSONObject()
            .put("hp", arr)
            .put("cl", meta.callLetterNo.trim())
            .put("cd", meta.callDate.trim())
            .put("i3", if (meta.ibrForm3cSigned) 1 else 0)
            .put("ip", if (meta.ibrHardPunchVerified) 1 else 0)
        val tag = "$TPI_TAG$o"
        val combined = listOf(clean, tag).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.length <= 600) return combined
        val maxClean = (600 - tag.length - 1).coerceAtLeast(0)
        return if (maxClean > 0) "${clean.take(maxClean)}\n$tag" else tag.take(600)
    }

    fun parseStage8DispatchMeta(text: String?): Stage8DispatchMeta {
        val txt = text.orEmpty()
        val idx = txt.indexOf(S8_TAG)
        if (idx < 0) return Stage8DispatchMeta()
        val line = txt.substring(idx + S8_TAG.length).lineSequence().firstOrNull()?.trim().orEmpty()
        return runCatching {
            val o = JSONObject(line)
            Stage8DispatchMeta(
                blastingStandard = o.optString("bs", "Sa 2.5"),
                primerCoat = o.optString("pr"),
                intermediateCoat = o.optString("ic"),
                finishCoat = o.optString("fc"),
                dftMicrons = o.optDouble("df", 0.0),
                adhesionOk = o.optInt("ad", 0) == 1,
                ralCode = o.optString("rl"),
                nameplateVerified = o.optInt("nv", 0) == 1,
                flowArrowVerified = o.optInt("fa", 0) == 1,
                monogramVerified = o.optInt("mv", 0) == 1,
                monogramType = o.optString("mt"),
                adminOverrideReason = o.optString("ao")
            )
        }.getOrDefault(Stage8DispatchMeta())
    }

    fun stripStage8DispatchMeta(text: String?): String =
        text.orEmpty().lines().filterNot { it.trim().startsWith(S8_TAG) }.joinToString("\n").trim()

    fun mergeStage8DispatchMeta(plainBoxDetails: String, meta: Stage8DispatchMeta): String {
        val clean = stripStage8DispatchMeta(plainBoxDetails)
        val o = JSONObject()
            .put("bs", meta.blastingStandard)
            .put("pr", meta.primerCoat.trim())
            .put("ic", meta.intermediateCoat.trim())
            .put("fc", meta.finishCoat.trim())
            .put("df", meta.dftMicrons)
            .put("ad", if (meta.adhesionOk) 1 else 0)
            .put("rl", meta.ralCode.trim())
            .put("nv", if (meta.nameplateVerified) 1 else 0)
            .put("fa", if (meta.flowArrowVerified) 1 else 0)
            .put("mv", if (meta.monogramVerified) 1 else 0)
            .put("mt", meta.monogramType.trim())
            .put("ao", meta.adminOverrideReason.trim())
        val tag = "$S8_TAG$o"
        val combined = listOf(clean, tag).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.length <= 1500) return combined
        val maxClean = (1500 - tag.length - 1).coerceAtLeast(0)
        return if (maxClean > 0) "${clean.take(maxClean)}\n$tag" else tag.take(1500)
    }

    fun isExternalInspectionAgency(agency: String?): Boolean {
        val a = agency.orEmpty().trim().lowercase()
        return a.isNotEmpty() && a != "in-house qc" && a != "inhouse" && a != "none"
    }

    fun isIbrAgency(agency: String?): Boolean = agency.orEmpty().uppercase().contains("IBR")

    fun evaluateQapGadGate(salesDoc: SalesDocRecord?): ComplianceGateResult {
        if (salesDoc == null) return ComplianceGateResult(true, false, emptyList(), emptyList())
        val meta = parseSalesQapMeta(salesDoc.remark)
        val blockers = mutableListOf<String>()
        if (isExternalInspectionAgency(meta.inspectionAgency)) {
            if (meta.qapStatus != "APPROVED") {
                blockers += "QAP status is ${meta.qapStatus} (must be APPROVED for ${meta.inspectionAgency})."
            }
            if (meta.gadStatus != "APPROVED") {
                blockers += "GAD status is ${meta.gadStatus} (must be APPROVED for ${meta.inspectionAgency})."
            }
        } else if (meta.qapStatus == "HOLD" || meta.gadStatus == "HOLD") {
            blockers += "QAP or GAD is currently on HOLD."
        }
        return ComplianceGateResult(blockers.isEmpty(), blockers.isNotEmpty(), blockers, emptyList())
    }

    fun evaluateInwardMtcGate(
        mtcVerified: Boolean,
        foundryName: String,
        inspectionAgency: String,
        ibrFormRef: String,
        ibrStampVerified: Boolean,
        result: String
    ): ComplianceGateResult {
        val blockers = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (result.equals("PASS", ignoreCase = true)) {
            if (!mtcVerified) {
                blockers += "EN 10204 3.1 / 3.2 MTC is not verified. Verify MTC before passing Inward QC."
            }
            if (isIbrAgency(inspectionAgency)) {
                if (ibrFormRef.isBlank()) {
                    blockers += "IBR Form III-C / III-G endorsement reference is required for IBR raw material."
                }
                if (!ibrStampVerified) {
                    blockers += "IBR Inspector stamp verification is required before passing IBR raw material."
                }
            }
            if (foundryName.isBlank()) {
                warnings += "Foundry / Supplier name is recommended for casting/forging traceability."
            }
        }
        return ComplianceGateResult(blockers.isEmpty(), blockers.isNotEmpty(), blockers, warnings)
    }

    fun evaluateDispatchComplianceGate(
        soNo: String,
        prcNo: String,
        salesDocs: List<SalesDocRecord>,
        qcRecords: List<QcRecord>,
        qaRecords: List<QaComplianceRecord>,
        valveSerials: List<ValveSerialRecord>,
        stage8: Stage8DispatchMeta,
        requireStage8Checks: Boolean = false
    ): ComplianceGateResult {
        val blockers = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val soKey = soNo.trim().lowercase()
        val prcKey = prcNo.trim().lowercase()
        val linkedSo = if (soKey.isNotEmpty()) {
            salesDocs.firstOrNull { it.docType == "SALES_ORDER" && it.docNo.trim().lowercase() == soKey }
        } else null
        val qapMeta = linkedSo?.let { parseSalesQapMeta(it.remark) }
        val needsTpi = qapMeta != null && isExternalInspectionAgency(qapMeta.inspectionAgency)
        val needsIbr = qapMeta != null && isIbrAgency(qapMeta.inspectionAgency)

        if (needsTpi) {
            val tpiMatch = qaRecords.firstOrNull {
                it.recordType == "TPI_INSPECTION" && (
                    (soKey.isNotEmpty() && it.soNo.trim().lowercase() == soKey) ||
                        (prcKey.isNotEmpty() && it.prcNo.trim().lowercase() == prcKey)
                    )
            }
            if (tpiMatch == null) {
                blockers += "TPI / IRN record missing for ${qapMeta?.inspectionAgency} order."
            } else {
                if (tpiMatch.status != "RELEASED" || tpiMatch.releaseNoteNo.isBlank()) {
                    blockers += "Inspection Release Note (IRN) is not RELEASED for ${tpiMatch.docNo}."
                }
                if (needsIbr) {
                    val tm = parseTpiWitnessMeta(tpiMatch.remark)
                    if (!tm.ibrForm3cSigned || !tm.ibrHardPunchVerified) {
                        blockers += "IBR Form III-C signing and body hard-punch verification must be completed."
                    }
                }
            }
        }

        val linkedSerials = if (prcKey.isNotEmpty()) {
            valveSerials.filter { it.prcNo.trim().lowercase() == prcKey }
        } else emptyList()
        if (linkedSerials.isNotEmpty()) {
            val missingMtc = linkedSerials.count { it.mtcNo.isBlank() }
            if (missingMtc > 0) {
                blockers += "$missingMtc valve serial(s) are missing EN 10204 MTC numbers."
            }
        } else if (prcKey.isNotEmpty()) {
            val failedInward = qcRecords.firstOrNull {
                it.prcNo.trim().lowercase() == prcKey &&
                    it.qcModule.ifBlank { it.testCategory }.equals("INWARD_QC", ignoreCase = true) &&
                    it.result == "FAIL"
            }
            if (failedInward != null) {
                blockers += "Linked Inward QC ${failedInward.reportNo} is marked FAIL."
            }
        }

        if (requireStage8Checks) {
            if (stage8.dftMicrons <= 0.0) {
                blockers += "Painting DFT (micron reading) must be > 0 before dispatch release."
            }
            if (!stage8.nameplateVerified) {
                blockers += "SS Nameplate verification must be checked before dispatch release."
            }
            if (!stage8.flowArrowVerified) {
                warnings += "Flow direction arrow verification is not ticked."
            }
        }

        return ComplianceGateResult(blockers.isEmpty(), blockers.isNotEmpty(), blockers, warnings)
    }

    fun buildInspectionCallLetterText(
        companyName: String,
        tpi: QaComplianceRecord,
        meta: TpiWitnessMeta
    ): String {
        val hpLines = TPI_HOLD_POINT_LABELS.mapIndexed { idx, label ->
            "  $label : ${meta.holdPoints.getOrElse(idx) { "PENDING" }}"
        }.joinToString("\n")
        return buildString {
            appendLine("$companyName — INSPECTION CALL LETTER")
            appendLine("Call Letter No: ${meta.callLetterNo.ifBlank { tpi.docNo }} | Date: ${meta.callDate.ifBlank { tpi.lastDate }}")
            appendLine("Inspection Agency: ${tpi.agencyName.ifBlank { "TPI / IBR" }}")
            appendLine("Customer: ${tpi.customerName.ifBlank { "-" }} | SO No: ${tpi.soNo.ifBlank { "-" }} | PRC No: ${tpi.prcNo.ifBlank { "-" }}")
            appendLine("Valve Serial(s): ${tpi.valveSerialNo.ifBlank { "As per PRC lot" }}")
            appendLine("Title / Scope: ${tpi.title}")
            appendLine()
            appendLine("Witness Hold Points:")
            appendLine(hpLines)
            appendLine()
            appendLine("IBR Form III-C Signed: ${if (meta.ibrForm3cSigned) "YES" else "PENDING"}")
            appendLine("IBR Body Hard-Punch Verified: ${if (meta.ibrHardPunchVerified) "YES" else "PENDING"}")
            appendLine("IRN / Release Note No: ${tpi.releaseNoteNo.ifBlank { "PENDING" }} | Status: ${tpi.status}")
        }
    }

    fun buildSsNameplateText(
        companyName: String,
        serial: ValveSerialRecord,
        asm: SerialAssemblyMeta
    ): String = buildString {
        appendLine("SS NAMEPLATE — $companyName")
        appendLine("Valve Type: ${serial.valveType.ifBlank { serial.productName }}")
        appendLine("Size / Class: ${serial.sizeRating.ifBlank { "-" }} | Flow Direction: ----->")
        appendLine("Body / Bonnet / Trim / Stem Heat: ${serial.bodyHeatNo.ifBlank { "-" }} / ${serial.bonnetHeatNo.ifBlank { "-" }} / ${serial.trimHeatNo.ifBlank { "-" }} / ${asm.stemHeatNo.ifBlank { "-" }}")
        appendLine("Material Grade: ${serial.materialGrade.ifBlank { "-" }} | Seat: ${asm.seatMaterial.ifBlank { "-" }}")
        appendLine("Shell / Seat / Air Test (bar): ${serial.shellTestBar} / ${serial.seatTestBar} / ${serial.airTestBar}")
        appendLine("Serial No: ${serial.serialNo} | MTC: ${serial.mtcNo.ifBlank { "-" }}")
    }
}
