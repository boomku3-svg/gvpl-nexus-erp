import type {
  ConfigMasterRecord,
  DispatchRecord,
  QaComplianceRecord,
  QcRecord,
  SalesDocRecord,
  ValveSerialRecord,
} from '../types/erp';

// ---------------------------------------------------------------------------
// 1. STAGE 1–8 INDUSTRIAL VALVE STANDARDS & DROPDOWN CONSTANTS
// ---------------------------------------------------------------------------

export const DESIGN_STANDARDS = [
  'API 600',
  'API 6D',
  'API 602',
  'API 594',
  'API 609',
  'ASME B16.34',
  'BS 1873',
  'DIN',
  'IS',
] as const;

export const PRESSURE_CLASSES_FULL = [
  '150#',
  '300#',
  '600#',
  '800#',
  '900#',
  '1500#',
  '2500#',
  'PN10',
  'PN16',
  'PN25',
  'PN40',
] as const;

export const END_CONNECTIONS_FULL = [
  'Flanged RF',
  'Flanged RTJ',
  'BW (Butt Weld)',
  'SW (Socket Weld)',
  'Screwed (NPT/BSP)',
  'Tri-Clamp',
  'Wafer',
  'Lug',
] as const;

export const INSPECTION_AGENCIES = [
  'In-House QC',
  'IBR (Indian Boiler Regulations)',
  'TUV',
  'Lloyds (LR)',
  'BV (Bureau Veritas)',
  'DNV',
  'EIL',
  'PDIL',
  'SGS',
  'Client TPI',
] as const;

export const QAP_APPROVAL_STATUSES = ['PENDING', 'SUBMITTED', 'APPROVED', 'HOLD'] as const;
export type QapApprovalStatus = (typeof QAP_APPROVAL_STATUSES)[number];

export const MATERIAL_GRADES_FULL = [
  'WCB',
  'WCC',
  'LCB',
  'CF8',
  'CF8M',
  'CF3',
  'CF3M',
  'A105',
  'F304',
  'F316',
  'F11',
  'F22',
  'Duplex (F51/2205)',
  'Monel 400',
  'Cast Iron',
  'Bronze',
] as const;

export const COMPONENT_ROLES = [
  'Body',
  'Bonnet',
  'Disc',
  'Wedge',
  'Ball',
  'Plug',
  'Stem',
  'Seat Ring',
  'Bolts',
] as const;

export const MTC_TYPES = ['EN 10204 3.1', 'EN 10204 3.2', 'Pending MTC'] as const;

export const NDT_METHODS = [
  'VT (MSS SP-55)',
  'RT (ASME B16.34)',
  'UT',
  'MPI / MT',
  'LPI / PT',
  'PMI',
] as const;

export const SPECIAL_PROCESS_OPTIONS = [
  'Hardfacing / Stelliting',
  'PWHT',
  'Nitriding',
  'Pickling / Passivation',
] as const;

export const SEAT_MATERIAL_OPTIONS = [
  'PTFE',
  'RPTFE',
  'PEEK',
  'Viton',
  'EPDM',
  'Metal-to-Metal',
  'Stellite',
] as const;

export const GASKET_OPTIONS = [
  'Spiral Wound SS316+Graphite',
  'PTFE',
  'SS316L+Graphite',
  'Ring Joint (RTJ)',
  'Graphite',
] as const;

export const GLAND_PACKING_OPTIONS = [
  'Graphite',
  'PTFE',
  'Braided Graphite + Inconel Wire',
  'Grafoil',
] as const;

export const BOLTING_OPTIONS = [
  'B7/2H',
  'B8/8',
  'B8M/8M',
  'L7/4',
  'B16/4',
] as const;

export const LEAKAGE_RATE_OPTIONS = [
  'API 598 Zero Leakage',
  'ISO 5208 Rate A',
  'ISO 5208 Rate B',
  'ISO 5208 Rate C',
  'ISO 5208 Rate D',
] as const;

export const TPI_HOLD_POINT_LABELS = [
  '1. Raw Material / MTC Review',
  '2. Hydro / Air Seat Test Witness',
  '3. Strip-down / Dimensional Check',
  '4. Final Visual & Stamping',
] as const;

export const BLASTING_STANDARDS = [
  'Sa 2.5',
  'Sa 2.0',
  'St 3',
  'SS Pickled / Passivated',
] as const;

export const HOLD_POINT_STATUSES = ['PENDING', 'WITNESSED', 'APPROVED', 'HOLD', 'N/A'] as const;

// ---------------------------------------------------------------------------
// 2. 85-TYPE VALVE MASTER CATALOG & DYNAMIC ROUTING / SPECIAL TEST PROFILES
// ---------------------------------------------------------------------------

export type ClosureDirection = 'BI_DIRECTIONAL' | 'UNI_DIRECTIONAL' | 'N/A';

export type SpecialValveTestKey =
  | 'TRUNNION_BEARING'
  | 'BELLOW_HELIUM'
  | 'SAFETY_POP'
  | 'CONTROL_CV'
  | 'CRYOGENIC_COLD_BOX'
  | 'FIRE_SAFE'
  | 'FUGITIVE_EMISSION'
  | 'TORQUE_TEST';

export interface ValveLifecycleSpec {
  code: string;
  name: string;
  family:
    | 'Gate'
    | 'Globe & Needle'
    | 'Ball'
    | 'Check & NRV'
    | 'Butterfly'
    | 'Plug, Diaphragm & Pinch'
    | 'Safety, Relief & Control'
    | 'Specialty, Strainers & Traps';
  closureDirection: ClosureDirection;
  backseatApplicable: boolean;
  specialTests: SpecialValveTestKey[];
  defaultRoutingSteps: string[];
  requiredSubChecks: string[];
}

const GATE_STEPS = [
  'RM / Casting Receipt & MTC Verify',
  'NDT (VT MSS SP-55 / RT / MPI)',
  'CNC / VTL Body & Bonnet Machining',
  'Hardfacing / Stelliting (Wedge/Seat)',
  'Flange Drilling & Face-to-Face QC',
  'Sub-Assembly & Stem/Trim Mapping',
  'API 598 Shell / Backseat / Seat Hydro & Air',
  'TPI / IBR Witness & IRN',
  'Blasting Sa 2.5, Painting DFT & Nameplate',
];

const GLOBE_STEPS = [
  'RM / Forging Receipt & MTC Verify',
  'NDT (VT / UT / MPI / PMI)',
  'CNC Body, Seat Pocket & Bonnet Machining',
  'Plug/Disc Lapping & Stelliting',
  'Stem Threading & In-Process Dim QC',
  'Sub-Assembly & Soft/Gland Packing Check',
  'API 598 Shell / Backseat / Uni-Seat Hydro & Air',
  'TPI / IBR Witness & IRN',
  'Painting DFT, Nameplate & Dispatch',
];

const BALL_STEPS = [
  'RM / Bar / Casting Receipt & MTC Verify',
  'NDT (VT / LPI / PMI)',
  'CNC Body & End-Piece Machining',
  'Ball Grinding & Mirror Lapping',
  'Drilling & Anti-Blowout Stem Slot',
  'PTFE/RPTFE/PEEK Seat & Assembly',
  'API 598 Bi-Dir Hydro & Air Seat Test',
  'Torque / Fire-Safe / Witness Verification',
  'Painting DFT, Nameplate & Packing',
];

const CHECK_STEPS = [
  'RM / Casting Receipt & MTC Verify',
  'NDT (VT / RT / LPI)',
  'CNC / VTL Body & Seat Machining',
  'Hinge / Spring / Disc Sub-Assembly',
  'Uni-Dir Seat Closure & Hydro Test',
  'TPI / IBR Witness & IRN',
  'Painting DFT, Flow Arrow Nameplate & Packing',
];

const BUTTERFLY_STEPS = [
  'RM / Casting Receipt & MTC Verify',
  'NDT (VT / MPI / PMI)',
  'VTL Body, Shaft Bore & Disc Machining',
  'Liner / Metal-Seat Assembly & Torque Check',
  'Gearbox / Actuator Mounting',
  'API 598 Bi-Dir Hydro & Air Seat Test',
  'Painting DFT, Nameplate & Packing',
];

const PLUG_DIAPHRAGM_STEPS = [
  'RM / Casting Receipt & MTC Verify',
  'NDT (VT / LPI / PMI)',
  'CNC Body & Cavity Machining',
  'Sleeve / Diaphragm / Plug Fitting',
  'Hydro Shell & Closure Test',
  'Painting DFT, Nameplate & Packing',
];

const SAFETY_CONTROL_STEPS = [
  'RM / Forging Receipt & MTC Verify',
  'NDT (VT / UT / LPI / PMI)',
  'Precision Nozzle / Trim Machining',
  'Spring / Actuator Calibration & Assembly',
  'Shell Hydro & Set/Pop-Up or Cv Test',
  'TPI / IBR Witness & Seal/Stamping',
  'Painting DFT, Nameplate & Packing',
];

const SPECIALTY_STEPS = [
  'RM / Casting Receipt & MTC Verify',
  'NDT (VT / LPI)',
  'CNC / VTL Machining & Drilling',
  'Screen / Trim / Glass Assembly',
  'Hydro Shell & Functional QC',
  'Painting DFT, Nameplate & Packing',
];

function v(
  code: string,
  name: string,
  family: ValveLifecycleSpec['family'],
  closureDirection: ClosureDirection,
  backseatApplicable: boolean,
  defaultRoutingSteps: string[],
  specialTests: SpecialValveTestKey[] = [],
  requiredSubChecks: string[] = []
): ValveLifecycleSpec {
  return {
    code,
    name,
    family,
    closureDirection,
    backseatApplicable,
    specialTests,
    defaultRoutingSteps,
    requiredSubChecks,
  };
}

export const VALVE_LIFECYCLE_CATALOG: ValveLifecycleSpec[] = [
  // Gate Valves (8)
  v('GV', 'GATE VALVE', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['TORQUE_TEST']),
  v('FBGV', 'FB GATE VALVE (FULL BORE)', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['TORQUE_TEST', 'FUGITIVE_EMISSION']),
  v('RBGV', 'RB GATE VALVE (REDUCED BORE)', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['TORQUE_TEST']),
  v('GBGV', 'GB GATE VALVE (GEAR BOX)', 'Gate', 'BI_DIRECTIONAL', true, [...GATE_STEPS.slice(0, 6), 'Gearbox Mounting & Ratio Check', ...GATE_STEPS.slice(6)], ['TORQUE_TEST'], ['Gearbox Make/Model/Ratio']),
  v('KNGV', 'KNIFE GATE VALVE', 'Gate', 'BI_DIRECTIONAL', false, GATE_STEPS, ['TORQUE_TEST'], ['Blade Flatness & Elastomer Seal']),
  v('SLGV', 'SLAB GATE VALVE', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['FIRE_SAFE', 'TORQUE_TEST'], ['Floating Slab Seat Seal']),
  v('TCGV', 'THROUGH CONDUIT GATE VALVE', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['FIRE_SAFE', 'FUGITIVE_EMISSION', 'TORQUE_TEST'], ['Pigging Bore Alignment']),
  v('PSGV', 'PARALLEL SLIDE GATE VALVE', 'Gate', 'BI_DIRECTIONAL', true, GATE_STEPS, ['TORQUE_TEST'], ['Spring Loaded Parallel Discs']),

  // Globe & Needle Valves (9)
  v('GLV', 'GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS, ['TORQUE_TEST']),
  v('FBGL', 'FB GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS, ['TORQUE_TEST']),
  v('YGLV', 'Y-GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS, ['TORQUE_TEST']),
  v('YFGL', 'Y-FB GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS, ['TORQUE_TEST']),
  v('AGLV', 'ANGLE GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS, ['TORQUE_TEST']),
  v('BSGL', 'BELLOW SEAL GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, [...GLOBE_STEPS.slice(0, 6), 'Bellow Helium Leak Test', ...GLOBE_STEPS.slice(6)], ['BELLOW_HELIUM', 'FUGITIVE_EMISSION'], ['Bellow Welding & Helium Leak Check']),
  v('NDLV', 'NEEDLE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', false, GLOBE_STEPS),
  v('NDGL', 'NEEDLE GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS),
  v('FNDG', 'FB NEEDLE GLOBE VALVE', 'Globe & Needle', 'UNI_DIRECTIONAL', true, GLOBE_STEPS),

  // Ball Valves (10)
  v('BV', 'BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['FIRE_SAFE', 'TORQUE_TEST']),
  v('FBBV', 'FB BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['FIRE_SAFE', 'FUGITIVE_EMISSION', 'TORQUE_TEST']),
  v('RBBV', 'RB BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['FIRE_SAFE', 'TORQUE_TEST']),
  v('WFBV', 'WAFER BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['TORQUE_TEST']),
  v('FLBV', 'FLOATING BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['FIRE_SAFE', 'TORQUE_TEST']),
  v('TRBV', 'TRUNNION MOUNTED BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, [...BALL_STEPS.slice(0, 5), 'Trunnion / Bearing Assembly Check', ...BALL_STEPS.slice(5)], ['TRUNNION_BEARING', 'FIRE_SAFE', 'FUGITIVE_EMISSION', 'TORQUE_TEST'], ['Trunnion Bearing & DBB Cavity Check']),
  v('3WBV', 'THREE WAY BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['TORQUE_TEST'], ['L-Port / T-Port Flow Verification']),
  v('4WBV', 'FOUR WAY BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['TORQUE_TEST']),
  v('TEBV', 'TOP ENTRY BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, BALL_STEPS, ['TRUNNION_BEARING', 'FIRE_SAFE', 'TORQUE_TEST'], ['Top Entry Inline Repairability Check']),
  v('STCB', 'SANITARY TRI-CLAMP BALL VALVE', 'Ball', 'BI_DIRECTIONAL', false, [...BALL_STEPS.slice(0, 4), 'Pickling / Passivation & Surface Ra Check', ...BALL_STEPS.slice(4)], [], ['Pickling/Passivation & Sanitary Finish']),

  // Check & NRV Valves (16)
  v('CHKV', 'CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('LCV', 'LIFT CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('FBCK', 'FB CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('SWCV', 'SWING CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('PCKV', 'PISTON CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('BCKV', 'BALL CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('WFCV', 'WAFER CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('DPCV', 'DUAL PLATE CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS, [], ['Torsion Spring Return Check']),
  v('TDCV', 'TILTING DISC CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('NZCV', 'NOZZLE CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('STCV', 'STOP CHECK VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', true, CHECK_STEPS),
  v('NRV', 'NON-RETURN VALVE (NRV)', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('FLPN', 'FLAP NRV', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('SPNV', 'SPRING NRV', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('DLNV', 'DUAL NRV', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS),
  v('FTV', 'FOOT VALVE', 'Check & NRV', 'UNI_DIRECTIONAL', false, CHECK_STEPS, [], ['Suction Strainer Screen Check']),

  // Butterfly Valves (6)
  v('BTFY', 'BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['TORQUE_TEST']),
  v('WBTF', 'WAFER TYPE BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['TORQUE_TEST']),
  v('LBTF', 'LUG TYPE BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['TORQUE_TEST']),
  v('DFBF', 'DOUBLE FLANGED BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['TORQUE_TEST']),
  v('TOBF', 'TRIPLE OFFSET BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['FIRE_SAFE', 'TORQUE_TEST'], ['Metal-to-Metal Triple Offset Alignment']),
  v('HPBF', 'HIGH PERFORMANCE BUTTERFLY VALVE', 'Butterfly', 'BI_DIRECTIONAL', false, BUTTERFLY_STEPS, ['FIRE_SAFE', 'FUGITIVE_EMISSION', 'TORQUE_TEST']),

  // Plug, Diaphragm & Pinch Valves (9)
  v('PLGV', 'PLUG VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS, ['TORQUE_TEST']),
  v('LPLG', 'LUBRICATED PLUG VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS, ['TORQUE_TEST']),
  v('NPLG', 'NON-LUBRICATED PLUG VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS, ['TORQUE_TEST']),
  v('SPLG', 'SLEEVE LINED PLUG VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS, ['TORQUE_TEST']),
  v('EPLG', 'ECCENTRIC PLUG VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS, ['TORQUE_TEST']),
  v('DPHM', 'DIAPHRAGM VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS),
  v('WDPH', 'WEIR TYPE DIAPHRAGM VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS),
  v('SDPH', 'STRAIGHT THROUGH DIAPHRAGM VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS),
  v('PNCH', 'PINCH VALVE', 'Plug, Diaphragm & Pinch', 'BI_DIRECTIONAL', false, PLUG_DIAPHRAGM_STEPS),

  // Safety, Relief & Control Valves (9)
  v('SFV', 'SAFETY VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['SAFETY_POP'], ['Set Pressure Pop-up & Reseat']),
  v('PRV', 'PRESSURE RELIEF VALVE (PRV)', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['SAFETY_POP']),
  v('SPRV', 'SAFETY RELIEF VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['SAFETY_POP']),
  v('PORV', 'PILOT OPERATED RELIEF VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['SAFETY_POP']),
  v('PRDV', 'PRESSURE REDUCING VALVE (PRV)', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['CONTROL_CV']),
  v('VBV', 'VACUUM BREAKER VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['BELLOW_HELIUM']),
  v('CTLV', 'CONTROL VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['CONTROL_CV'], ['Cv / Stroke / Hysteresis Calibration']),
  v('SLNV', 'SOLENOID VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS, ['CONTROL_CV']),
  v('FLTV', 'FLOAT VALVE', 'Safety, Relief & Control', 'UNI_DIRECTIONAL', false, SAFETY_CONTROL_STEPS),

  // Specialty, Strainers, Traps & Accessories (18)
  v('FLBV2', 'FLUSH BOTTOM VALVE', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('TKBV', 'TANK BOTTOM VALVE', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('MNFV', 'MANIFOLD VALVE (2-WAY / 3-WAY / 5-WAY)', 'Specialty, Strainers & Traps', 'BI_DIRECTIONAL', false, SPECIALTY_STEPS, ['FUGITIVE_EMISSION']),
  v('ARV', 'AIR RELEASE VALVE', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('QEV', 'QUICK EXHAUST VALVE', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('SHLV', 'SHUTTLE VALVE', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('YSTR', 'Y-STRAINER', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('BSST', 'BASKET STRAINER', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('BKST', 'BUCKET STRAINER', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('TSTR', 'T-TYPE STRAINER', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('STTP', 'STEAM TRAP', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('TDTP', 'TD TRAP (THERMODYNAMIC)', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('BFST', 'BALL FLOAT STEAM TRAP', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('IBST', 'INVERTED BUCKET STEAM TRAP', 'Specialty, Strainers & Traps', 'UNI_DIRECTIONAL', false, SPECIALTY_STEPS),
  v('SGLS', 'SIGHT GLASS', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('IGLS', 'INLINE SIGHT GLASS', 'Specialty, Strainers & Traps', 'N/A', false, SPECIALTY_STEPS),
  v('TEST', 'TEST', 'Specialty, Strainers & Traps', 'N/A', false, ['Dimensional & Hardness QC', 'Hydro / Functional QC', 'Packing']),
  v('SPARE', 'SPARE', 'Specialty, Strainers & Traps', 'N/A', false, ['CNC Precision Machining', 'Dimensional & Hardness QC', 'Packing']),
];

export const VALVE_FAMILIES: ValveLifecycleSpec['family'][] = [
  'Gate',
  'Globe & Needle',
  'Ball',
  'Check & NRV',
  'Butterfly',
  'Plug, Diaphragm & Pinch',
  'Safety, Relief & Control',
  'Specialty, Strainers & Traps',
];

export function findValveLifecycleSpec(valveTypeOrName?: string | null): ValveLifecycleSpec | null {
  const q = String(valveTypeOrName || '').trim().toUpperCase();
  if (!q) return null;
  const exact = VALVE_LIFECYCLE_CATALOG.find(
    (item) => item.name.toUpperCase() === q || item.code.toUpperCase() === q
  );
  if (exact) return exact;
  // Longest substring match to avoid generic 'BALL VALVE' shadowing 'TRUNNION MOUNTED BALL VALVE'
  const candidates = VALVE_LIFECYCLE_CATALOG.filter((item) => {
    const clean = item.name.toUpperCase().replace(/\s*\(.*?\)\s*/g, '').trim();
    return clean.length >= 4 && q.includes(clean);
  }).sort((a, b) => b.name.length - a.name.length);
  return candidates[0] || null;
}

/**
 * Merges default routing steps for a valve type with user-customized PROCESS_STAGE records
 * stored in config_masters (category = valve family or exact valve type name).
 */
export function resolveDynamicProcessSteps(
  valveTypeOrName: string,
  configMasters: ConfigMasterRecord[]
): string[] {
  const spec = findValveLifecycleSpec(valveTypeOrName);
  const defaults = spec ? [...spec.defaultRoutingSteps] : [...GATE_STEPS];
  const famKey = (spec?.family || '').trim().toLowerCase();
  const typeKey = String(valveTypeOrName || '').trim().toLowerCase();

  const customSteps = configMasters
    .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
    .filter((c) => {
      const cat = String(c.category || '').trim().toLowerCase();
      const ref = String(c.refCode || '').trim().toLowerCase();
      if (!cat && !ref) return false;
      return cat === typeKey || (famKey && cat === famKey) || (typeKey && ref && typeKey.includes(ref));
    })
    .sort((a, b) => (Number(a.numericA) || 999) - (Number(b.numericA) || 999))
    .map((c) => c.name.trim())
    .filter(Boolean);

  if (customSteps.length === 0) return defaults;
  return Array.from(new Set([...customSteps, ...defaults]));
}

// ---------------------------------------------------------------------------
// 3. API 598 / EN 12266 / ISO 5208 AUTOMATED TEST PRESSURE CALCULATOR
// ---------------------------------------------------------------------------

export interface ValveTestPressureResult {
  cwpBar: number;
  shellHydroBar: number;
  backseatHydroBar: number;
  seatHydroBar: number;
  airSeatBar: number;
  closureDirection: ClosureDirection;
  backseatApplicable: boolean;
  minHoldTimeSec: number;
  chlorideLimitPpm: number | null;
  testMedium: string;
  defaultLeakageRate: string;
  specialTests: SpecialValveTestKey[];
}

const CWP_BY_CLASS_CS: Record<string, number> = {
  '150#': 19.6,
  '300#': 51.1,
  '600#': 102.1,
  '800#': 136.2,
  '900#': 153.2,
  '1500#': 255.3,
  '2500#': 425.5,
  PN10: 10.0,
  PN16: 16.0,
  PN25: 25.0,
  PN40: 40.0,
};

const CWP_BY_CLASS_SS: Record<string, number> = {
  '150#': 19.0,
  '300#': 49.6,
  '600#': 99.3,
  '800#': 132.4,
  '900#': 148.9,
  '1500#': 248.2,
  '2500#': 413.7,
  PN10: 10.0,
  PN16: 16.0,
  PN25: 25.0,
  PN40: 40.0,
};

const CWP_BY_CLASS_ALLOY: Record<string, number> = {
  '150#': 19.8,
  '300#': 51.7,
  '600#': 103.4,
  '800#': 137.9,
  '900#': 155.1,
  '1500#': 258.6,
  '2500#': 430.9,
  PN10: 10.0,
  PN16: 16.0,
  PN25: 25.0,
  PN40: 40.0,
};

function round1(val: number): number {
  return Math.round(val * 10) / 10;
}

export function isStainlessOrAlloyGrade(materialGrade?: string | null): boolean {
  const g = String(materialGrade || '').toUpperCase();
  return /CF8|CF3|F304|F316|SS304|SS316|DUPLEX|F51|2205|MONEL/.test(g);
}

export function calculateValveTestPressures(params: {
  pressureClass?: string;
  materialGrade?: string;
  valveTypeName?: string;
  sizeMm?: number;
}): ValveTestPressureResult {
  const clsRaw = String(params.pressureClass || '150#').trim().toUpperCase();
  const normCls = clsRaw.startsWith('PN') ? clsRaw : clsRaw.endsWith('#') ? clsRaw : `${clsRaw}#`;
  const mat = String(params.materialGrade || 'WCB').toUpperCase();
  const isSs = isStainlessOrAlloyGrade(mat);
  const isAlloy = /F11|F22|WC6|WC9/.test(mat);

  const table = isSs ? CWP_BY_CLASS_SS : isAlloy ? CWP_BY_CLASS_ALLOY : CWP_BY_CLASS_CS;
  const cwpBar = table[normCls] ?? CWP_BY_CLASS_CS['150#'];
  const spec = findValveLifecycleSpec(params.valveTypeName);

  const closureDirection: ClosureDirection = spec?.closureDirection ?? 'BI_DIRECTIONAL';
  const backseatApplicable = spec?.backseatApplicable ?? false;
  const sizeMm = Number(params.sizeMm) || 50;
  const minHoldTimeSec = sizeMm <= 50 ? 60 : sizeMm <= 150 ? 120 : sizeMm <= 300 ? 180 : 300;
  const isMetalSeat = Boolean(spec && (spec.family === 'Gate' || spec.family === 'Globe & Needle'));

  return {
    cwpBar,
    shellHydroBar: round1(cwpBar * 1.5),
    backseatHydroBar: backseatApplicable ? round1(cwpBar * 1.1) : 0,
    seatHydroBar: round1(cwpBar * 1.1),
    airSeatBar: 6.0,
    closureDirection,
    backseatApplicable,
    minHoldTimeSec,
    chlorideLimitPpm: isSs ? 30 : null,
    testMedium: isSs
      ? 'Water + Corrosion Inhibitor (Chloride < 30 ppm)'
      : 'Water with Corrosion Inhibitor',
    defaultLeakageRate: isMetalSeat ? 'API 598 Zero Leakage' : 'ISO 5208 Rate A',
    specialTests: spec?.specialTests ?? [],
  };
}

// ---------------------------------------------------------------------------
// 4. COMPACT ZERO-MIGRATION METADATA CODECS (WITHIN FIRESTORE SIZE CAPS)
// ---------------------------------------------------------------------------

export interface SalesQapMeta {
  designStandard: string;
  pressureClass: string;
  sizeNbDn: string;
  endConnection: string;
  inspectionAgency: string;
  qapStatus: QapApprovalStatus;
  qapDocRef: string;
  gadStatus: QapApprovalStatus;
  gadDocRef: string;
}

export const EMPTY_SALES_QAP_META: SalesQapMeta = {
  designStandard: 'ASME B16.34',
  pressureClass: '150#',
  sizeNbDn: '',
  endConnection: 'Flanged RF',
  inspectionAgency: 'In-House QC',
  qapStatus: 'PENDING',
  qapDocRef: '',
  gadStatus: 'PENDING',
  gadDocRef: '',
};

const QAP_TAG = '@QAP::';

export function parseSalesQapMeta(remark?: string | null): SalesQapMeta {
  const txt = String(remark || '');
  const idx = txt.indexOf(QAP_TAG);
  if (idx < 0) return { ...EMPTY_SALES_QAP_META };
  const line = txt.slice(idx + QAP_TAG.length).split(/\r?\n/)[0].trim();
  try {
    const o = JSON.parse(line) as Partial<Record<string, unknown>>;
    const normStatus = (v: unknown): QapApprovalStatus => {
      const s = String(v || 'PENDING').toUpperCase();
      return (QAP_APPROVAL_STATUSES as readonly string[]).includes(s) ? (s as QapApprovalStatus) : 'PENDING';
    };
    return {
      designStandard: String(o.ds || 'ASME B16.34'),
      pressureClass: String(o.pc || '150#'),
      sizeNbDn: String(o.sz || ''),
      endConnection: String(o.ec || 'Flanged RF'),
      inspectionAgency: String(o.ia || 'In-House QC'),
      qapStatus: normStatus(o.qs),
      qapDocRef: String(o.qr || ''),
      gadStatus: normStatus(o.gs),
      gadDocRef: String(o.gr || ''),
    };
  } catch {
    return { ...EMPTY_SALES_QAP_META };
  }
}

export function stripSalesQapMeta(remark?: string | null): string {
  return String(remark || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith(QAP_TAG))
    .join('\n')
    .trim();
}

export function mergeSalesQapMeta(plainRemark: string, meta: SalesQapMeta): string {
  const clean = stripSalesQapMeta(plainRemark);
  const packed = JSON.stringify({
    ds: meta.designStandard,
    pc: meta.pressureClass,
    sz: meta.sizeNbDn,
    ec: meta.endConnection,
    ia: meta.inspectionAgency,
    qs: meta.qapStatus,
    qr: meta.qapDocRef,
    gs: meta.gadStatus,
    gr: meta.gadDocRef,
  });
  const tag = `${QAP_TAG}${packed}`;
  const combined = [clean, tag].filter(Boolean).join('\n');
  if (combined.length <= 600) return combined;
  const maxClean = Math.max(0, 600 - tag.length - 1);
  return maxClean > 0 ? `${clean.slice(0, maxClean)}\n${tag}` : tag.slice(0, 600);
}

export interface SerialAssemblyMeta {
  stemHeatNo: string;
  seatMaterial: string;
  gasketSpec: string;
  glandPacking: string;
  boltingSpec: string;
  actuatorMake: string;
  actuatorModel: string;
  gearRatio: string;
  limitSwitch: string;
}

export const EMPTY_SERIAL_ASM_META: SerialAssemblyMeta = {
  stemHeatNo: '',
  seatMaterial: '',
  gasketSpec: '',
  glandPacking: '',
  boltingSpec: '',
  actuatorMake: '',
  actuatorModel: '',
  gearRatio: '',
  limitSwitch: '',
};

const ASM_TAG = '@ASM::';

export function parseSerialAssemblyMeta(remark?: string | null): SerialAssemblyMeta {
  const txt = String(remark || '');
  const idx = txt.indexOf(ASM_TAG);
  if (idx < 0) return { ...EMPTY_SERIAL_ASM_META };
  const line = txt.slice(idx + ASM_TAG.length).split(/\r?\n/)[0].trim();
  try {
    const o = JSON.parse(line) as Partial<Record<string, unknown>>;
    return {
      stemHeatNo: String(o.st || ''),
      seatMaterial: String(o.sm || ''),
      gasketSpec: String(o.gk || ''),
      glandPacking: String(o.gp || ''),
      boltingSpec: String(o.bl || ''),
      actuatorMake: String(o.am || ''),
      actuatorModel: String(o.ad || ''),
      gearRatio: String(o.gr || ''),
      limitSwitch: String(o.ls || ''),
    };
  } catch {
    return { ...EMPTY_SERIAL_ASM_META };
  }
}

export function stripSerialAssemblyMeta(remark?: string | null): string {
  return String(remark || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith(ASM_TAG))
    .join('\n')
    .trim();
}

export function mergeSerialAssemblyMeta(plainRemark: string, meta: SerialAssemblyMeta): string {
  const clean = stripSerialAssemblyMeta(plainRemark);
  const compact: Record<string, string> = {};
  if (meta.stemHeatNo.trim()) compact.st = meta.stemHeatNo.trim();
  if (meta.seatMaterial.trim()) compact.sm = meta.seatMaterial.trim();
  if (meta.gasketSpec.trim()) compact.gk = meta.gasketSpec.trim();
  if (meta.glandPacking.trim()) compact.gp = meta.glandPacking.trim();
  if (meta.boltingSpec.trim()) compact.bl = meta.boltingSpec.trim();
  if (meta.actuatorMake.trim()) compact.am = meta.actuatorMake.trim();
  if (meta.actuatorModel.trim()) compact.ad = meta.actuatorModel.trim();
  if (meta.gearRatio.trim()) compact.gr = meta.gearRatio.trim();
  if (meta.limitSwitch.trim()) compact.ls = meta.limitSwitch.trim();
  if (Object.keys(compact).length === 0) return clean;
  const tag = `${ASM_TAG}${JSON.stringify(compact)}`;
  const combined = [clean, tag].filter(Boolean).join('\n');
  if (combined.length <= 500) return combined;
  const maxClean = Math.max(0, 500 - tag.length - 1);
  return maxClean > 0 ? `${clean.slice(0, maxClean)}\n${tag}` : tag.slice(0, 500);
}

export interface TpiWitnessMeta {
  holdPoints: [string, string, string, string];
  callLetterNo: string;
  callDate: string;
  ibrForm3cSigned: boolean;
  ibrHardPunchVerified: boolean;
}

export const EMPTY_TPI_META: TpiWitnessMeta = {
  holdPoints: ['PENDING', 'PENDING', 'PENDING', 'PENDING'],
  callLetterNo: '',
  callDate: '',
  ibrForm3cSigned: false,
  ibrHardPunchVerified: false,
};

const TPI_TAG = '@TPI::';

export function parseTpiWitnessMeta(remark?: string | null): TpiWitnessMeta {
  const txt = String(remark || '');
  const idx = txt.indexOf(TPI_TAG);
  if (idx < 0) return { ...EMPTY_TPI_META, holdPoints: ['PENDING', 'PENDING', 'PENDING', 'PENDING'] };
  const line = txt.slice(idx + TPI_TAG.length).split(/\r?\n/)[0].trim();
  try {
    const o = JSON.parse(line) as Partial<Record<string, unknown>>;
    const hp = Array.isArray(o.hp) ? o.hp.map((x) => String(x || 'PENDING')) : [];
    return {
      holdPoints: [hp[0] || 'PENDING', hp[1] || 'PENDING', hp[2] || 'PENDING', hp[3] || 'PENDING'],
      callLetterNo: String(o.cl || ''),
      callDate: String(o.cd || ''),
      ibrForm3cSigned: Boolean(o.i3),
      ibrHardPunchVerified: Boolean(o.ip),
    };
  } catch {
    return { ...EMPTY_TPI_META, holdPoints: ['PENDING', 'PENDING', 'PENDING', 'PENDING'] };
  }
}

export function stripTpiWitnessMeta(remark?: string | null): string {
  return String(remark || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith(TPI_TAG))
    .join('\n')
    .trim();
}

export function mergeTpiWitnessMeta(plainRemark: string, meta: TpiWitnessMeta): string {
  const clean = stripTpiWitnessMeta(plainRemark);
  const tag = `${TPI_TAG}${JSON.stringify({
    hp: meta.holdPoints,
    cl: meta.callLetterNo.trim(),
    cd: meta.callDate.trim(),
    i3: meta.ibrForm3cSigned ? 1 : 0,
    ip: meta.ibrHardPunchVerified ? 1 : 0,
  })}`;
  const combined = [clean, tag].filter(Boolean).join('\n');
  if (combined.length <= 600) return combined;
  const maxClean = Math.max(0, 600 - tag.length - 1);
  return maxClean > 0 ? `${clean.slice(0, maxClean)}\n${tag}` : tag.slice(0, 600);
}

export interface Stage8DispatchMeta {
  blastingStandard: string;
  primerCoat: string;
  intermediateCoat: string;
  finishCoat: string;
  dftMicrons: number;
  adhesionOk: boolean;
  ralCode: string;
  nameplateVerified: boolean;
  flowArrowVerified: boolean;
  monogramVerified: boolean;
  monogramType: string;
  adminOverrideReason: string;
}

export const EMPTY_STAGE8_META: Stage8DispatchMeta = {
  blastingStandard: 'Sa 2.5',
  primerCoat: '',
  intermediateCoat: '',
  finishCoat: '',
  dftMicrons: 0,
  adhesionOk: false,
  ralCode: '',
  nameplateVerified: false,
  flowArrowVerified: false,
  monogramVerified: false,
  monogramType: '',
  adminOverrideReason: '',
};

const S8_TAG = '@S8::';

export function parseStage8DispatchMeta(text?: string | null): Stage8DispatchMeta {
  const txt = String(text || '');
  const idx = txt.indexOf(S8_TAG);
  if (idx < 0) return { ...EMPTY_STAGE8_META };
  const line = txt.slice(idx + S8_TAG.length).split(/\r?\n/)[0].trim();
  try {
    const o = JSON.parse(line) as Partial<Record<string, unknown>>;
    return {
      blastingStandard: String(o.bs || 'Sa 2.5'),
      primerCoat: String(o.pr || ''),
      intermediateCoat: String(o.ic || ''),
      finishCoat: String(o.fc || ''),
      dftMicrons: Number(o.df) || 0,
      adhesionOk: Boolean(o.ad),
      ralCode: String(o.rl || ''),
      nameplateVerified: Boolean(o.nv),
      flowArrowVerified: Boolean(o.fa),
      monogramVerified: Boolean(o.mv),
      monogramType: String(o.mt || ''),
      adminOverrideReason: String(o.ao || ''),
    };
  } catch {
    return { ...EMPTY_STAGE8_META };
  }
}

export function stripStage8DispatchMeta(text?: string | null): string {
  return String(text || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith(S8_TAG))
    .join('\n')
    .trim();
}

export function mergeStage8DispatchMeta(plainBoxDetails: string, meta: Stage8DispatchMeta): string {
  const clean = stripStage8DispatchMeta(plainBoxDetails);
  const tag = `${S8_TAG}${JSON.stringify({
    bs: meta.blastingStandard,
    pr: meta.primerCoat.trim(),
    ic: meta.intermediateCoat.trim(),
    fc: meta.finishCoat.trim(),
    df: meta.dftMicrons,
    ad: meta.adhesionOk ? 1 : 0,
    rl: meta.ralCode.trim(),
    nv: meta.nameplateVerified ? 1 : 0,
    fa: meta.flowArrowVerified ? 1 : 0,
    mv: meta.monogramVerified ? 1 : 0,
    mt: meta.monogramType.trim(),
    ao: meta.adminOverrideReason.trim(),
  })}`;
  const combined = [clean, tag].filter(Boolean).join('\n');
  if (combined.length <= 1500) return combined;
  const maxClean = Math.max(0, 1500 - tag.length - 1);
  return maxClean > 0 ? `${clean.slice(0, maxClean)}\n${tag}` : tag.slice(0, 1500);
}

// ---------------------------------------------------------------------------
// 5. HARD GATE EVALUATORS (BLOCK NORMAL USERS + AUDITED ADMIN OVERRIDE)
// ---------------------------------------------------------------------------

export interface ComplianceGateResult {
  allowed: boolean;
  requiresAdminOverride: boolean;
  blockers: string[];
  warnings: string[];
}

export function isExternalInspectionAgency(agency?: string | null): boolean {
  const a = String(agency || '').trim().toLowerCase();
  if (!a || a === 'in-house qc' || a === 'inhouse' || a === 'none') return false;
  return true;
}

export function isIbrInspectionAgency(agency?: string | null): boolean {
  return String(agency || '').toUpperCase().includes('IBR');
}

export function evaluateQapGadGate(salesDoc?: SalesDocRecord | null): ComplianceGateResult {
  if (!salesDoc) return { allowed: true, requiresAdminOverride: false, blockers: [], warnings: [] };
  const meta = parseSalesQapMeta(salesDoc.remark);
  const blockers: string[] = [];
  const warnings: string[] = [];
  if (isExternalInspectionAgency(meta.inspectionAgency)) {
    if (meta.qapStatus !== 'APPROVED') {
      blockers.push(`QAP status is ${meta.qapStatus} (must be APPROVED for ${meta.inspectionAgency}).`);
    }
    if (meta.gadStatus !== 'APPROVED') {
      blockers.push(`GAD status is ${meta.gadStatus} (must be APPROVED for ${meta.inspectionAgency}).`);
    }
  } else if (meta.qapStatus === 'HOLD' || meta.gadStatus === 'HOLD') {
    blockers.push('QAP or GAD is currently on HOLD.');
  }
  return {
    allowed: blockers.length === 0,
    requiresAdminOverride: blockers.length > 0,
    blockers,
    warnings,
  };
}

export interface InwardMtcCheckInput {
  mtcType?: string;
  mtcVerified?: boolean;
  foundryName?: string;
  inspectionAgency?: string;
  ibrFormRef?: string;
  ibrStampVerified?: boolean;
  result?: string;
}

export function evaluateInwardMtcGate(input: InwardMtcCheckInput): ComplianceGateResult {
  const blockers: string[] = [];
  const warnings: string[] = [];
  if (String(input.result || '').toUpperCase() === 'PASS') {
    if (!input.mtcVerified) {
      blockers.push('EN 10204 3.1 / 3.2 MTC is not verified. Verify MTC before passing Inward QC.');
    }
    if (isIbrInspectionAgency(input.inspectionAgency)) {
      if (!String(input.ibrFormRef || '').trim()) {
        blockers.push('IBR Form III-C / III-G endorsement reference is required for IBR raw material.');
      }
      if (!input.ibrStampVerified) {
        blockers.push('IBR Inspector stamp verification is required before passing IBR raw material.');
      }
    }
    if (!String(input.foundryName || '').trim()) {
      warnings.push('Foundry / Supplier name is recommended for casting/forging traceability.');
    }
  }
  return {
    allowed: blockers.length === 0,
    requiresAdminOverride: blockers.length > 0,
    blockers,
    warnings,
  };
}

export function evaluateDispatchComplianceGate(params: {
  soNo?: string;
  prcNo?: string;
  salesDocs: SalesDocRecord[];
  qcRecords: QcRecord[];
  qaRecords: QaComplianceRecord[];
  valveSerials: ValveSerialRecord[];
  stage8: Stage8DispatchMeta;
  requireStage8Checks?: boolean;
}): ComplianceGateResult {
  const blockers: string[] = [];
  const warnings: string[] = [];
  const soKey = String(params.soNo || '').trim().toLowerCase();
  const prcKey = String(params.prcNo || '').trim().toLowerCase();

  const linkedSo = soKey
    ? params.salesDocs.find((d) => d.docType === 'SALES_ORDER' && d.docNo.trim().toLowerCase() === soKey)
    : undefined;
  const qapMeta = linkedSo ? parseSalesQapMeta(linkedSo.remark) : null;
  const needsTpi = Boolean(qapMeta && isExternalInspectionAgency(qapMeta.inspectionAgency));
  const needsIbr = Boolean(qapMeta && isIbrInspectionAgency(qapMeta.inspectionAgency));

  if (needsTpi) {
    const tpiMatch = params.qaRecords.find(
      (r) =>
        r.recordType === 'TPI_INSPECTION' &&
        ((soKey && r.soNo.trim().toLowerCase() === soKey) ||
          (prcKey && r.prcNo.trim().toLowerCase() === prcKey))
    );
    if (!tpiMatch) {
      blockers.push(`TPI / IRN record missing for ${qapMeta?.inspectionAgency} order.`);
    } else {
      if (tpiMatch.status !== 'RELEASED' || !tpiMatch.releaseNoteNo.trim()) {
        blockers.push(`Inspection Release Note (IRN) is not RELEASED for ${tpiMatch.docNo}.`);
      }
      if (needsIbr) {
        const tm = parseTpiWitnessMeta(tpiMatch.remark);
        if (!tm.ibrForm3cSigned || !tm.ibrHardPunchVerified) {
          blockers.push('IBR Form III-C signing and body hard-punch verification must be completed.');
        }
      }
    }
  }

  // MTC check on linked Valve Serials or Inward QC
  const linkedSerials = prcKey
    ? params.valveSerials.filter((s) => s.prcNo.trim().toLowerCase() === prcKey)
    : [];
  if (linkedSerials.length > 0) {
    const missingMtc = linkedSerials.filter((s) => !s.mtcNo.trim());
    if (missingMtc.length > 0) {
      blockers.push(`${missingMtc.length} valve serial(s) are missing EN 10204 MTC numbers.`);
    }
  } else if (prcKey) {
    const failedInward = params.qcRecords.find(
      (q) =>
        q.prcNo.trim().toLowerCase() === prcKey &&
        String(q.qcModule || q.testCategory || '').toUpperCase() === 'INWARD_QC' &&
        q.result === 'FAIL'
    );
    if (failedInward) {
      blockers.push(`Linked Inward QC ${failedInward.reportNo} is marked FAIL.`);
    }
  }

  if (params.requireStage8Checks) {
    if (params.stage8.dftMicrons <= 0) {
      blockers.push('Painting DFT (micron reading) must be > 0 before dispatch release.');
    }
    if (!params.stage8.nameplateVerified) {
      blockers.push('SS Nameplate verification must be checked before dispatch release.');
    }
    if (!params.stage8.flowArrowVerified) {
      warnings.push('Flow direction arrow verification is not ticked.');
    }
  }

  return {
    allowed: blockers.length === 0,
    requiresAdminOverride: blockers.length > 0,
    blockers,
    warnings,
  };
}
