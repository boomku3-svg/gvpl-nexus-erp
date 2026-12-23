import { GVPL_VALVE_TYPES } from '../data/valveEngineeringCatalog';
import { parseBomLines } from './phase3Engines';
import type { BomDefinitionRecord, CompanyInfo, ItemRecord } from '../types/erp';

export const BAR_TO_PSI = 14.5037738;
export const BAR_TO_KGCM2 = 1.0197162;
export const BAR_TO_MPA = 0.1;
export const CV_TO_KV = 0.865;
export const DROPS_PER_ML = 16.0;

export type WeightShape = 'ROUND_BAR' | 'HOLLOW_PIPE' | 'SQUARE_BAR' | 'HEX_BAR' | 'PLATE_FLAT' | 'FLANGE_RING';
export type PressureUnit = 'BAR' | 'PSI' | 'KGCM2' | 'MPA';
export type ValveTestCategory = 'NON_CHECK' | 'CHECK';
export type SeatType = 'RESILIENT' | 'METAL';
export type PricingMode = 'MARGIN' | 'MARKUP';
export type TaxSplitMode = 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST';
export type FlowUnit = 'GPM' | 'M3H' | 'LPM';

export interface AlloySpec {
  key: string;
  label: string;
  densityGcm3: number;
  specNote: string;
  defaultRatePerKg: number;
}

export interface MaterialGroupSpec {
  key: string;
  label: string;
  shortLabel: string;
  asmeTable: string;
  cwpByClassBar: Record<string, number>;
}

export interface NpsSpec {
  nps: string;
  inches: number;
  dn: number;
}

export interface WeightResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  unitNetKg: number;
  unitGrossKg: number;
  totalNetKg: number;
  totalGrossKg: number;
  totalMetricTons: number;
  totalMaterialCost: number;
  unitMaterialCost: number;
  wastageKg: number;
}

export interface Api598Result {
  valid: boolean;
  standardLabel: string;
  materialGroup: MaterialGroupSpec;
  pressureClass: string;
  npsSpec: NpsSpec;
  isPnSeries: boolean;
  cwpBar: number;
  shellHydroBar: number;
  seatHydroBar: number;
  backseatHydroBar: number | null;
  pneumaticLowBarMin: number;
  pneumaticLowBarMax: number;
  pneumaticLowBarNominal: number;
  shellDurationSec: number;
  backseatDurationSec: number | null;
  closureDurationSec: number;
  shellLeakageRule: string;
  closureLiquidLeakageDropsPerMin: number;
  closureGasLeakageBubblesPerMin: number;
  closureLiquidLeakageMlPerMin: number;
  closureLeakageSummary: string;
  notes: string[];
}

export interface CostingInput {
  rmCostPerUnit: number;
  machiningCostPerUnit: number;
  trimTestingCostPerUnit: number;
  overheadPct: number;
  pricingPct: number;
  pricingMode: PricingMode;
  qty: number;
  gstPct: number;
  taxSplitMode: TaxSplitMode;
}

export interface CostingResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  directUnitCost: number;
  overheadUnitAmount: number;
  mfgUnitCost: number;
  sellUnitPrice: number;
  unitProfit: number;
  effectiveMarginPct: number;
  effectiveMarkupPct: number;
  batchSubTotal: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  totalGstAmount: number;
  batchGrandTotal: number;
}

export interface BomCostRollup {
  bomId: string;
  parentItemName: string;
  parentItemCode: string;
  componentCount: number;
  totalRmCost: number;
  totalCost: number;
  resolvedFromMasterCount: number;
}

export interface FlowSizingResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  flowGpm: number;
  flowM3h: number;
  dpBar: number;
  dpPsi: number;
  requiredCv: number;
  requiredKv: number;
  estimatedVelocityMs: number;
  gasQuickCv: number;
  gasChokedRisk: boolean;
  sizingStatus: 'OPTIMAL' | 'HIGH_VELOCITY' | 'OVERSIZED' | 'CHOKED_RISK';
}

export interface FlangeDimension {
  nps: string;
  dn: number;
  pressureClass: string;
  odMm: number;
  pcdMm: number;
  boltCount: number;
  holeDiaMm: number;
  boltSizeIn: string;
  rfHeightMm: number;
}

export interface GstResult {
  valid: boolean;
  errors: string[];
  taxableValue: number;
  gstAmount: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  grandTotal: number;
}

export const WEIGHT_SHAPES: Array<{ key: WeightShape; label: string }> = [
  { key: 'ROUND_BAR', label: 'Round Bar' },
  { key: 'HOLLOW_PIPE', label: 'Hollow Pipe / Billet' },
  { key: 'SQUARE_BAR', label: 'Square Bar' },
  { key: 'HEX_BAR', label: 'Hex Bar' },
  { key: 'PLATE_FLAT', label: 'Plate / Flat' },
  { key: 'FLANGE_RING', label: 'Flange Ring' },
];

export const VALVE_ALLOYS: AlloySpec[] = [
  { key: 'A105', label: 'ASTM A105 / WCB (Carbon Steel)', densityGcm3: 7.85, specNote: 'Forged / Cast Carbon Steel', defaultRatePerKg: 115 },
  { key: 'SS304', label: 'ASTM A182 F304 / CF8 (SS304)', densityGcm3: 7.93, specNote: 'Austenitic Stainless 304', defaultRatePerKg: 240 },
  { key: 'SS316', label: 'ASTM A182 F316 / CF8M (SS316)', densityGcm3: 8.0, specNote: 'Corrosion-Resistant SS316', defaultRatePerKg: 340 },
  { key: 'F11', label: 'ASTM A182 F11 / WC6 (1.25Cr-0.5Mo)', densityGcm3: 7.86, specNote: 'High-Temp Cr-Mo Alloy', defaultRatePerKg: 165 },
  { key: 'F22', label: 'ASTM A182 F22 / WC9 (2.25Cr-1Mo)', densityGcm3: 7.86, specNote: 'High-Temp Steam Cr-Mo', defaultRatePerKg: 195 },
  { key: 'F51', label: 'ASTM A182 F51 / S31803 (Duplex 2205)', densityGcm3: 7.8, specNote: 'Duplex Stainless Steel', defaultRatePerKg: 460 },
  { key: 'MONEL', label: 'ASTM B564 N04400 (Monel 400)', densityGcm3: 8.8, specNote: 'Marine / Acid Nickel-Copper', defaultRatePerKg: 1450 },
  { key: 'BRONZE', label: 'ASTM B148 / Gunmetal (Bronze)', densityGcm3: 8.8, specNote: 'Marine / Non-Ferrous Trim', defaultRatePerKg: 780 },
  { key: 'BRASS', label: 'ASTM B124 / Brass Rod', densityGcm3: 8.49, specNote: 'Instrument / Low-Pressure Trim', defaultRatePerKg: 610 },
];

export const ENGINEERING_PRESSURE_CLASSES = [
  '150#', '300#', '600#', '800#', '900#', '1500#', '2500#',
  'PN10', 'PN16', 'PN25', 'PN40',
];

// Verified ASME B16.34 Standard Class CWP (bar at -29C to 38C)
export const MATERIAL_GROUPS: MaterialGroupSpec[] = [
  {
    key: 'GRP_1_1',
    label: 'Group 1.1 — A105 / WCB / LF2 (Carbon Steel)',
    shortLabel: 'Grp 1.1 (A105/WCB)',
    asmeTable: 'Table 2-1.1',
    cwpByClassBar: { '150#': 19.6, '300#': 51.1, '600#': 102.1, '800#': 136.2, '900#': 153.2, '1500#': 255.3, '2500#': 425.5 },
  },
  {
    key: 'GRP_1_9',
    label: 'Group 1.9 — F11 Cl.2 / WC6 (1.25Cr-0.5Mo)',
    shortLabel: 'Grp 1.9 (F11/WC6)',
    asmeTable: 'Table 2-1.9',
    cwpByClassBar: { '150#': 19.8, '300#': 51.7, '600#': 103.4, '800#': 137.9, '900#': 155.1, '1500#': 258.6, '2500#': 430.9 },
  },
  {
    key: 'GRP_1_10',
    label: 'Group 1.10 — F22 Cl.3 / WC9 (2.25Cr-1Mo)',
    shortLabel: 'Grp 1.10 (F22/WC9)',
    asmeTable: 'Table 2-1.10',
    cwpByClassBar: { '150#': 19.8, '300#': 51.7, '600#': 103.4, '800#': 137.9, '900#': 155.1, '1500#': 258.6, '2500#': 430.9 },
  },
  {
    key: 'GRP_2_1',
    label: 'Group 2.1 — F304 / CF8 (SS304)',
    shortLabel: 'Grp 2.1 (F304/CF8)',
    asmeTable: 'Table 2-2.1',
    cwpByClassBar: { '150#': 19.0, '300#': 49.6, '600#': 99.3, '800#': 132.4, '900#': 148.9, '1500#': 248.2, '2500#': 413.7 },
  },
  {
    key: 'GRP_2_2',
    label: 'Group 2.2 — F316 / CF8M (SS316)',
    shortLabel: 'Grp 2.2 (F316/CF8M)',
    asmeTable: 'Table 2-2.2',
    cwpByClassBar: { '150#': 19.0, '300#': 49.6, '600#': 99.3, '800#': 132.4, '900#': 148.9, '1500#': 248.2, '2500#': 413.7 },
  },
  {
    key: 'GRP_2_8',
    label: 'Group 2.8 — F51 / S31803 (Duplex 2205)',
    shortLabel: 'Grp 2.8 (F51 Duplex)',
    asmeTable: 'Table 2-2.8',
    cwpByClassBar: { '150#': 20.0, '300#': 51.7, '600#': 103.4, '800#': 137.9, '900#': 155.1, '1500#': 258.6, '2500#': 430.9 },
  },
];

export const PN_RATINGS_BAR: Record<string, number> = {
  PN10: 10.0,
  PN16: 16.0,
  PN25: 25.0,
  PN40: 40.0,
};

export const VALVE_NPS_SPECS: NpsSpec[] = [
  { nps: '1/2"', inches: 0.5, dn: 15 },
  { nps: '3/4"', inches: 0.75, dn: 20 },
  { nps: '1"', inches: 1.0, dn: 25 },
  { nps: '1-1/4"', inches: 1.25, dn: 32 },
  { nps: '1-1/2"', inches: 1.5, dn: 40 },
  { nps: '2"', inches: 2.0, dn: 50 },
  { nps: '2-1/2"', inches: 2.5, dn: 65 },
  { nps: '3"', inches: 3.0, dn: 80 },
  { nps: '4"', inches: 4.0, dn: 100 },
  { nps: '5"', inches: 5.0, dn: 125 },
  { nps: '6"', inches: 6.0, dn: 150 },
  { nps: '8"', inches: 8.0, dn: 200 },
  { nps: '10"', inches: 10.0, dn: 250 },
  { nps: '12"', inches: 12.0, dn: 300 },
  { nps: '14"', inches: 14.0, dn: 350 },
  { nps: '16"', inches: 16.0, dn: 400 },
  { nps: '18"', inches: 18.0, dn: 450 },
  { nps: '20"', inches: 20.0, dn: 500 },
  { nps: '24"', inches: 24.0, dn: 600 },
];

export const ASME_B16_5_FLANGES: FlangeDimension[] = [
  // Class 150
  { nps: '1/2"', dn: 15, pressureClass: '150#', odMm: 90, pcdMm: 60.3, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '3/4"', dn: 20, pressureClass: '150#', odMm: 100, pcdMm: 69.9, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '1"', dn: 25, pressureClass: '150#', odMm: 110, pcdMm: 79.4, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '1-1/4"', dn: 32, pressureClass: '150#', odMm: 115, pcdMm: 88.9, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '1-1/2"', dn: 40, pressureClass: '150#', odMm: 125, pcdMm: 98.4, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '2"', dn: 50, pressureClass: '150#', odMm: 150, pcdMm: 120.7, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '2-1/2"', dn: 65, pressureClass: '150#', odMm: 180, pcdMm: 139.7, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '3"', dn: 80, pressureClass: '150#', odMm: 190, pcdMm: 152.4, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '4"', dn: 100, pressureClass: '150#', odMm: 230, pcdMm: 190.5, boltCount: 8, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '5"', dn: 125, pressureClass: '150#', odMm: 255, pcdMm: 215.9, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '6"', dn: 150, pressureClass: '150#', odMm: 280, pcdMm: 241.3, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '8"', dn: 200, pressureClass: '150#', odMm: 345, pcdMm: 298.5, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '10"', dn: 250, pressureClass: '150#', odMm: 405, pcdMm: 362.0, boltCount: 12, holeDiaMm: 25.4, boltSizeIn: '7/8"', rfHeightMm: 1.6 },
  { nps: '12"', dn: 300, pressureClass: '150#', odMm: 485, pcdMm: 431.8, boltCount: 12, holeDiaMm: 25.4, boltSizeIn: '7/8"', rfHeightMm: 1.6 },
  // Class 300
  { nps: '1/2"', dn: 15, pressureClass: '300#', odMm: 95, pcdMm: 66.7, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 1.6 },
  { nps: '3/4"', dn: 20, pressureClass: '300#', odMm: 115, pcdMm: 82.6, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '1"', dn: 25, pressureClass: '300#', odMm: 125, pcdMm: 88.9, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '1-1/4"', dn: 32, pressureClass: '300#', odMm: 135, pcdMm: 98.4, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '1-1/2"', dn: 40, pressureClass: '300#', odMm: 155, pcdMm: 114.3, boltCount: 4, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '2"', dn: 50, pressureClass: '300#', odMm: 165, pcdMm: 127.0, boltCount: 8, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 1.6 },
  { nps: '2-1/2"', dn: 65, pressureClass: '300#', odMm: 190, pcdMm: 149.2, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '3"', dn: 80, pressureClass: '300#', odMm: 210, pcdMm: 168.3, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '4"', dn: 100, pressureClass: '300#', odMm: 255, pcdMm: 200.0, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '5"', dn: 125, pressureClass: '300#', odMm: 280, pcdMm: 235.0, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '6"', dn: 150, pressureClass: '300#', odMm: 320, pcdMm: 269.9, boltCount: 12, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 1.6 },
  { nps: '8"', dn: 200, pressureClass: '300#', odMm: 380, pcdMm: 330.2, boltCount: 12, holeDiaMm: 25.4, boltSizeIn: '7/8"', rfHeightMm: 1.6 },
  { nps: '10"', dn: 250, pressureClass: '300#', odMm: 445, pcdMm: 387.4, boltCount: 16, holeDiaMm: 28.6, boltSizeIn: '1"', rfHeightMm: 1.6 },
  { nps: '12"', dn: 300, pressureClass: '300#', odMm: 520, pcdMm: 450.8, boltCount: 16, holeDiaMm: 31.8, boltSizeIn: '1-1/8"', rfHeightMm: 1.6 },
  // Class 600
  { nps: '1/2"', dn: 15, pressureClass: '600#', odMm: 95, pcdMm: 66.7, boltCount: 4, holeDiaMm: 15.9, boltSizeIn: '1/2"', rfHeightMm: 6.4 },
  { nps: '3/4"', dn: 20, pressureClass: '600#', odMm: 115, pcdMm: 82.6, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 6.4 },
  { nps: '1"', dn: 25, pressureClass: '600#', odMm: 125, pcdMm: 88.9, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 6.4 },
  { nps: '1-1/4"', dn: 32, pressureClass: '600#', odMm: 135, pcdMm: 98.4, boltCount: 4, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 6.4 },
  { nps: '1-1/2"', dn: 40, pressureClass: '600#', odMm: 155, pcdMm: 114.3, boltCount: 4, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 6.4 },
  { nps: '2"', dn: 50, pressureClass: '600#', odMm: 165, pcdMm: 127.0, boltCount: 8, holeDiaMm: 19.1, boltSizeIn: '5/8"', rfHeightMm: 6.4 },
  { nps: '2-1/2"', dn: 65, pressureClass: '600#', odMm: 190, pcdMm: 149.2, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 6.4 },
  { nps: '3"', dn: 80, pressureClass: '600#', odMm: 210, pcdMm: 168.3, boltCount: 8, holeDiaMm: 22.2, boltSizeIn: '3/4"', rfHeightMm: 6.4 },
  { nps: '4"', dn: 100, pressureClass: '600#', odMm: 275, pcdMm: 215.9, boltCount: 8, holeDiaMm: 25.4, boltSizeIn: '7/8"', rfHeightMm: 6.4 },
  { nps: '5"', dn: 125, pressureClass: '600#', odMm: 330, pcdMm: 266.7, boltCount: 8, holeDiaMm: 28.6, boltSizeIn: '1"', rfHeightMm: 6.4 },
  { nps: '6"', dn: 150, pressureClass: '600#', odMm: 355, pcdMm: 292.1, boltCount: 12, holeDiaMm: 28.6, boltSizeIn: '1"', rfHeightMm: 6.4 },
  { nps: '8"', dn: 200, pressureClass: '600#', odMm: 420, pcdMm: 349.3, boltCount: 12, holeDiaMm: 31.8, boltSizeIn: '1-1/8"', rfHeightMm: 6.4 },
  { nps: '10"', dn: 250, pressureClass: '600#', odMm: 510, pcdMm: 431.8, boltCount: 16, holeDiaMm: 34.9, boltSizeIn: '1-1/4"', rfHeightMm: 6.4 },
  { nps: '12"', dn: 300, pressureClass: '600#', odMm: 560, pcdMm: 489.0, boltCount: 20, holeDiaMm: 34.9, boltSizeIn: '1-1/4"', rfHeightMm: 6.4 },
];

export { GVPL_VALVE_TYPES };

export const FLOW_UNIT_TO_GPM: Record<FlowUnit, number> = {
  GPM: 1.0,
  M3H: 4.4028675,
  LPM: 0.2641721,
};

export function convertFromBar(bar: number, unit: PressureUnit): number {
  switch (unit) {
    case 'PSI': return bar * BAR_TO_PSI;
    case 'KGCM2': return bar * BAR_TO_KGCM2;
    case 'MPA': return bar * BAR_TO_MPA;
    default: return bar;
  }
}

export function pressureUnitLabel(unit: PressureUnit): string {
  switch (unit) {
    case 'PSI': return 'psi';
    case 'KGCM2': return 'kg/cm2';
    case 'MPA': return 'MPa';
    default: return 'bar';
  }
}

export function calculateWeight(
  shape: WeightShape,
  densityGcm3: number,
  dimAMm: number,
  dimBMm: number,
  lengthOrThicknessMm: number,
  qty: number,
  ratePerKg: number,
  wastagePct: number
): WeightResult {
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!Number.isFinite(densityGcm3) || densityGcm3 <= 0) errors.push('Material density must be greater than 0 g/cm3.');
  if (!Number.isFinite(dimAMm) || dimAMm <= 0) errors.push('Primary dimension must be greater than 0 mm.');
  if (!Number.isFinite(lengthOrThicknessMm) || lengthOrThicknessMm <= 0) errors.push('Length / thickness must be greater than 0 mm.');
  if (!Number.isFinite(qty) || qty <= 0) errors.push('Quantity must be greater than 0.');
  if (!Number.isFinite(ratePerKg) || ratePerKg < 0) errors.push('Material rate cannot be negative.');
  if (!Number.isFinite(wastagePct) || wastagePct < 0 || wastagePct > 60) errors.push('Cutting wastage / saw kerf must be between 0% and 60%.');

  const needsDimB = shape === 'HOLLOW_PIPE' || shape === 'FLANGE_RING' || shape === 'PLATE_FLAT';
  if (needsDimB && (!Number.isFinite(dimBMm) || dimBMm < 0)) {
    errors.push('Secondary dimension cannot be negative.');
  }
  if ((shape === 'HOLLOW_PIPE' || shape === 'FLANGE_RING') && dimBMm >= dimAMm && dimAMm > 0) {
    errors.push(`Inner bore ID (${dimBMm.toFixed(1)} mm) must be strictly less than outer diameter OD (${dimAMm.toFixed(1)} mm).`);
  }
  if (shape === 'PLATE_FLAT' && dimBMm <= 0) {
    errors.push('Plate thickness must be greater than 0 mm.');
  }
  if (wastagePct > 25 && wastagePct <= 60) {
    warnings.push(`High cutting / forging wastage (${wastagePct.toFixed(1)}%). Verify saw kerf and end-bit allowance.`);
  }

  if (errors.length > 0) {
    return {
      valid: false, errors, warnings,
      unitNetKg: 0, unitGrossKg: 0, totalNetKg: 0, totalGrossKg: 0,
      totalMetricTons: 0, totalMaterialCost: 0, unitMaterialCost: 0, wastageKg: 0,
    };
  }

  let volumeMm3 = 0;
  switch (shape) {
    case 'ROUND_BAR': volumeMm3 = (Math.PI / 4) * dimAMm * dimAMm * lengthOrThicknessMm; break;
    case 'HOLLOW_PIPE':
    case 'FLANGE_RING': volumeMm3 = (Math.PI / 4) * (dimAMm * dimAMm - dimBMm * dimBMm) * lengthOrThicknessMm; break;
    case 'SQUARE_BAR': volumeMm3 = dimAMm * dimAMm * lengthOrThicknessMm; break;
    case 'HEX_BAR': volumeMm3 = 0.8660254037844386 * dimAMm * dimAMm * lengthOrThicknessMm; break;
    case 'PLATE_FLAT': volumeMm3 = dimAMm * dimBMm * lengthOrThicknessMm; break;
  }

  const unitNetKg = (volumeMm3 / 1_000_000) * densityGcm3;
  const unitGrossKg = unitNetKg * (1 + wastagePct / 100);
  const totalNetKg = unitNetKg * qty;
  const totalGrossKg = unitGrossKg * qty;
  const wastageKg = totalGrossKg - totalNetKg;

  return {
    valid: true,
    errors: [],
    warnings,
    unitNetKg,
    unitGrossKg,
    totalNetKg,
    totalGrossKg,
    totalMetricTons: totalGrossKg / 1000,
    unitMaterialCost: unitGrossKg * ratePerKg,
    totalMaterialCost: totalGrossKg * ratePerKg,
    wastageKg,
  };
}

export function calculateApi598(
  pressureClass: string,
  materialGroupKey: string,
  nps: string,
  valveCategory: ValveTestCategory,
  seatType: SeatType
): Api598Result {
  const group = MATERIAL_GROUPS.find((g) => g.key === materialGroupKey) || MATERIAL_GROUPS[0];
  const npsSpec = VALVE_NPS_SPECS.find((s) => s.nps === nps) || VALVE_NPS_SPECS.find((s) => s.nps === '2"')!;
  const isPn = Object.prototype.hasOwnProperty.call(PN_RATINGS_BAR, pressureClass);
  const cwpBar = isPn ? PN_RATINGS_BAR[pressureClass] : (group.cwpByClassBar[pressureClass] ?? group.cwpByClassBar['800#']);

  const shellHydroBar = cwpBar * 1.5;
  const seatHydroBar = cwpBar * 1.1;
  const backseatHydroBar = valveCategory === 'NON_CHECK' ? cwpBar * 1.1 : null;

  const sizeIn = npsSpec.inches;
  const shellDurationSec = sizeIn <= 2 ? 15 : sizeIn <= 6 ? 60 : sizeIn <= 12 ? 120 : 300;
  const backseatDurationSec = valveCategory === 'NON_CHECK' ? (sizeIn <= 2 ? 15 : 60) : null;
  const closureDurationSec =
    valveCategory === 'CHECK'
      ? (sizeIn <= 6 ? 60 : 120)
      : (sizeIn <= 2 ? 15 : sizeIn <= 6 ? 60 : 120);

  let drops = 0;
  let bubbles = 0;
  let summary = '';
  if (seatType === 'RESILIENT') {
    summary = '0 drops/min liquid | 0 bubbles/min gas (Bubble-tight)';
  } else if (valveCategory === 'CHECK') {
    const npsFactor = Math.max(1, Math.round(sizeIn));
    drops = sizeIn <= 2 ? 0 : npsFactor * 3;
    bubbles = sizeIn <= 2 ? 0 : npsFactor * 6;
    summary = drops === 0
      ? '0 drops/min (No visible leakage, Check <= NPS 2)'
      : `Max ${drops} drops/min (~${(drops / DROPS_PER_ML).toFixed(2)} mL/min) or ${bubbles} bubbles/min (Check, 3 drops/in)`;
  } else if (sizeIn <= 2) {
    summary = '0 drops/min liquid | 0 bubbles/min gas (Zero visible leakage)';
  } else if (sizeIn <= 6) {
    drops = 12; bubbles = 24;
    summary = `Max 12 drops/min (${(12 / DROPS_PER_ML).toFixed(2)} mL/min) | 24 bubbles/min`;
  } else if (sizeIn <= 12) {
    drops = 20; bubbles = 40;
    summary = `Max 20 drops/min (${(20 / DROPS_PER_ML).toFixed(2)} mL/min) | 40 bubbles/min`;
  } else {
    const npsInt = Math.round(sizeIn);
    drops = npsInt * 2; bubbles = npsInt * 4;
    summary = `Max ${drops} drops/min (${(drops / DROPS_PER_ML).toFixed(2)} mL/min) | ${bubbles} bubbles/min (2 drops/in NPS)`;
  }

  const notes: string[] = [];
  if (isPn) {
    notes.push(`PN series uses nominal rating ${cwpBar.toFixed(1)} bar (EN 12266-1 / API 598 test multipliers applied).`);
  } else {
    notes.push(`ASME B16.34 ${group.asmeTable} (-29 C to 38 C) baseline CWP = ${cwpBar.toFixed(1)} bar.`);
  }
  if (pressureClass === '800#') {
    notes.push('Class 800 is an intermediate forged-valve rating interpolated per API 602 / ASME B16.34.');
  }
  notes.push('1 mL liquid = 16 drops (API 598 Table 6 equivalence).');
  if (valveCategory === 'CHECK') {
    notes.push('Check valves do not undergo a backseat test.');
  }

  return {
    valid: true,
    standardLabel: isPn ? 'EN 12266-1 / API 598' : `API 598 / ASME B16.34 (${group.asmeTable})`,
    materialGroup: group,
    pressureClass,
    npsSpec,
    isPnSeries: isPn,
    cwpBar,
    shellHydroBar,
    seatHydroBar,
    backseatHydroBar,
    pneumaticLowBarMin: 5.5,
    pneumaticLowBarMax: 7.0,
    pneumaticLowBarNominal: 6.0,
    shellDurationSec,
    backseatDurationSec,
    closureDurationSec,
    shellLeakageRule: '0 visible leakage (No weeping, drops, or pressure drop)',
    closureLiquidLeakageDropsPerMin: drops,
    closureGasLeakageBubblesPerMin: bubbles,
    closureLiquidLeakageMlPerMin: drops / DROPS_PER_ML,
    closureLeakageSummary: summary,
    notes,
  };
}

export function calculateValveCosting(input: CostingInput): CostingResult {
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!Number.isFinite(input.rmCostPerUnit) || input.rmCostPerUnit < 0) errors.push('RM / forging cost cannot be negative.');
  if (!Number.isFinite(input.machiningCostPerUnit) || input.machiningCostPerUnit < 0) errors.push('Machining cost cannot be negative.');
  if (!Number.isFinite(input.trimTestingCostPerUnit) || input.trimTestingCostPerUnit < 0) errors.push('Trim & testing cost cannot be negative.');
  if (!Number.isFinite(input.overheadPct) || input.overheadPct < 0 || input.overheadPct > 200) errors.push('Overhead % must be between 0% and 200%.');
  if (!Number.isFinite(input.qty) || input.qty <= 0) errors.push('Order quantity must be greater than 0.');
  if (!Number.isFinite(input.gstPct) || input.gstPct < 0 || input.gstPct > 28) errors.push('GST % must be between 0% and 28%.');
  if (!Number.isFinite(input.pricingPct) || input.pricingPct < 0) {
    errors.push('Margin / Markup % cannot be negative.');
  } else if (input.pricingMode === 'MARGIN' && input.pricingPct >= 100) {
    errors.push('Gross Margin % must be strictly less than 100%.');
  } else if (input.pricingMode === 'MARKUP' && input.pricingPct > 500) {
    warnings.push(`Unusually high Markup % (${input.pricingPct.toFixed(1)}%). Verify pricing target.`);
  }

  const direct = input.rmCostPerUnit + input.machiningCostPerUnit + input.trimTestingCostPerUnit;
  if (direct <= 0 && errors.length === 0) {
    warnings.push('Total direct unit cost is zero. Enter RM, machining, or pull an ERP item/BOM cost.');
  }
  if (input.pricingMode === 'MARGIN' && input.pricingPct >= 80 && input.pricingPct < 100) {
    warnings.push(`Very high Gross Margin % (${input.pricingPct.toFixed(1)}%) sharply multiplies selling price.`);
  }

  if (errors.length > 0) {
    return {
      valid: false, errors, warnings,
      directUnitCost: 0, overheadUnitAmount: 0, mfgUnitCost: 0, sellUnitPrice: 0,
      unitProfit: 0, effectiveMarginPct: 0, effectiveMarkupPct: 0,
      batchSubTotal: 0, cgstAmount: 0, sgstAmount: 0, igstAmount: 0, totalGstAmount: 0, batchGrandTotal: 0,
    };
  }

  const overheadUnitAmount = direct * (input.overheadPct / 100);
  const mfgUnitCost = direct + overheadUnitAmount;
  const sellUnitPrice =
    input.pricingMode === 'MARGIN'
      ? mfgUnitCost / (1 - input.pricingPct / 100)
      : mfgUnitCost * (1 + input.pricingPct / 100);
  const unitProfit = sellUnitPrice - mfgUnitCost;
  const effectiveMarginPct = sellUnitPrice > 0 ? (unitProfit / sellUnitPrice) * 100 : 0;
  const effectiveMarkupPct = mfgUnitCost > 0 ? (unitProfit / mfgUnitCost) * 100 : 0;

  const batchSubTotal = sellUnitPrice * input.qty;
  const effGst = input.taxSplitMode === 'WITHOUT_GST' ? 0 : input.gstPct;
  const totalGstAmount = batchSubTotal * (effGst / 100);
  const cgstAmount = input.taxSplitMode === 'LOCAL' ? totalGstAmount / 2 : 0;
  const sgstAmount = input.taxSplitMode === 'LOCAL' ? totalGstAmount / 2 : 0;
  const igstAmount = input.taxSplitMode === 'INTERSTATE' ? totalGstAmount : 0;

  return {
    valid: true,
    errors: [],
    warnings,
    directUnitCost: direct,
    overheadUnitAmount,
    mfgUnitCost,
    sellUnitPrice,
    unitProfit,
    effectiveMarginPct,
    effectiveMarkupPct,
    batchSubTotal,
    cgstAmount,
    sgstAmount,
    igstAmount,
    totalGstAmount,
    batchGrandTotal: batchSubTotal + totalGstAmount,
  };
}

export function computeBomRollup(bom: BomDefinitionRecord, items: ItemRecord[]): BomCostRollup {
  const lines = parseBomLines(bom.bomLinesJson);
  let rmCost = 0;
  let total = 0;
  let resolvedFromMasterCount = 0;
  for (const ln of lines) {
    const match = items.find(
      (it) =>
        (ln.partCode && it.itemCode.toLowerCase() === ln.partCode.toLowerCase()) ||
        it.itemName.toLowerCase() === ln.partName.toLowerCase()
    );
    let rate = 0;
    if (ln.unitCost > 0) {
      rate = ln.unitCost;
    } else if (match && match.price > 0) {
      rate = match.price;
      resolvedFromMasterCount += 1;
    }
    const lineCost = rate * Math.max(0, ln.qtyPerValve);
    total += lineCost;
    const ct = (ln.componentType || '').toUpperCase();
    if (ct.includes('RAW') || ct.includes('RM') || ct.includes('FORG') || ct.includes('CAST')) {
      rmCost += lineCost;
    }
  }
  const finalTotal = total > 0 ? total : (Number(bom.totalEstCost) || 0);
  const finalRm = rmCost > 0 ? rmCost : finalTotal;
  return {
    bomId: bom.id,
    parentItemName: bom.parentItemName,
    parentItemCode: bom.parentItemCode,
    componentCount: lines.length,
    totalRmCost: finalRm,
    totalCost: finalTotal,
    resolvedFromMasterCount,
  };
}

export const cvToKv = (cv: number): number => cv * CV_TO_KV;
export const kvToCv = (kv: number): number => kv / CV_TO_KV;

export function calculateLiquidFlowSizing(
  flowValue: number,
  flowUnit: FlowUnit,
  specificGravity: number,
  dpValue: number,
  dpIsBar: boolean,
  nps: string,
  inletPressureBar = 6.0
): FlowSizingResult {
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!Number.isFinite(flowValue) || flowValue <= 0) errors.push('Flow rate must be greater than 0.');
  if (!Number.isFinite(specificGravity) || specificGravity <= 0) errors.push('Specific gravity (SG) must be greater than 0.');
  if (!Number.isFinite(dpValue) || dpValue <= 0) errors.push('Pressure drop (dP) must be greater than 0.');
  if (!Number.isFinite(inletPressureBar) || inletPressureBar < 0) errors.push('Inlet pressure cannot be negative.');

  if (errors.length > 0) {
    return {
      valid: false, errors, warnings,
      flowGpm: 0, flowM3h: 0, dpBar: 0, dpPsi: 0, requiredCv: 0, requiredKv: 0,
      estimatedVelocityMs: 0, gasQuickCv: 0, gasChokedRisk: false, sizingStatus: 'OPTIMAL',
    };
  }

  const flowGpm = flowValue * FLOW_UNIT_TO_GPM[flowUnit];
  const flowM3h = flowGpm / FLOW_UNIT_TO_GPM.M3H;
  const dpBar = dpIsBar ? dpValue : dpValue / BAR_TO_PSI;
  const dpPsi = dpBar * BAR_TO_PSI;

  const requiredCv = flowGpm * Math.sqrt(specificGravity / dpPsi);
  const requiredKv = cvToKv(requiredCv);

  const npsSpec = VALVE_NPS_SPECS.find((s) => s.nps === nps) || VALVE_NPS_SPECS.find((s) => s.nps === '2"')!;
  const boreM = Math.max(10, npsSpec.dn) / 1000;
  const area = (Math.PI / 4) * boreM * boreM;
  const velocityMs = area > 0 ? (flowM3h / 3600) / area : 0;

  const p1AbsBar = Math.max(1.013, inletPressureBar + 1.013);
  const choked = dpBar >= 0.5 * p1AbsBar;
  const effDpPsi = (choked ? 0.5 * p1AbsBar : dpBar) * BAR_TO_PSI;
  const gasQuickCv = flowGpm * Math.sqrt(1 / Math.max(0.01, effDpPsi * p1AbsBar * BAR_TO_PSI)) * 2.1;

  let sizingStatus: FlowSizingResult['sizingStatus'] = 'OPTIMAL';
  if (velocityMs > 5.0) {
    sizingStatus = 'HIGH_VELOCITY';
    warnings.push(`High liquid velocity (${velocityMs.toFixed(2)} m/s) for NPS ${npsSpec.nps}. Consider stepping up 1-2 valve sizes.`);
  } else if (velocityMs < 0.5) {
    sizingStatus = 'OVERSIZED';
    warnings.push(`Very low liquid velocity (${velocityMs.toFixed(2)} m/s) for NPS ${npsSpec.nps}. Valve may be oversized for control duty.`);
  }
  if (choked) {
    if (sizingStatus === 'OPTIMAL') sizingStatus = 'CHOKED_RISK';
    warnings.push('Pressure drop exceeds 50% of inlet absolute pressure. Check cavitation / flashing or choked gas flow.');
  }

  return {
    valid: true,
    errors: [],
    warnings,
    flowGpm,
    flowM3h,
    dpBar,
    dpPsi,
    requiredCv,
    requiredKv,
    estimatedVelocityMs: velocityMs,
    gasQuickCv,
    gasChokedRisk: choked,
    sizingStatus,
  };
}

export function convertUnitCategory(category: string, value: number): Array<{ label: string; value: string }> {
  const f3 = (n: number) => n.toFixed(3);
  const f2 = (n: number) => n.toFixed(2);
  switch (category) {
    case 'Pressure':
      return [
        { label: `${f3(value)} bar -> psi`, value: `${f3(value * BAR_TO_PSI)} psi` },
        { label: `${f3(value)} bar -> kg/cm2`, value: `${f3(value * BAR_TO_KGCM2)} kg/cm2` },
        { label: `${f3(value)} bar -> MPa`, value: `${f3(value * BAR_TO_MPA)} MPa` },
        { label: `${f3(value)} bar -> kPa`, value: `${f3(value * 100)} kPa` },
        { label: `${f3(value)} psi -> bar`, value: `${f3(value / BAR_TO_PSI)} bar` },
        { label: `${f3(value)} kg/cm2 -> bar`, value: `${f3(value / BAR_TO_KGCM2)} bar` },
      ];
    case 'Length / Bore':
      return [
        { label: `${f3(value)} mm -> inches`, value: `${f3(value / 25.4)} in` },
        { label: `${f3(value)} inches -> mm`, value: `${f3(value * 25.4)} mm` },
        { label: `${f3(value)} mm -> feet`, value: `${f3(value / 304.8)} ft` },
        { label: `${f3(value)} m -> feet`, value: `${f3(value * 3.28084)} ft` },
      ];
    case 'Weight':
      return [
        { label: `${f3(value)} kg -> pounds (lb)`, value: `${f3(value * 2.2046226)} lb` },
        { label: `${f3(value)} lb -> kg`, value: `${f3(value / 2.2046226)} kg` },
        { label: `${f3(value)} kg -> Metric Ton (MT)`, value: `${f3(value / 1000)} MT` },
        { label: `${f3(value)} MT -> kg`, value: `${f3(value * 1000)} kg` },
      ];
    case 'Temperature':
      return [
        { label: `${f2(value)} C -> F`, value: `${f2((value * 9) / 5 + 32)} F` },
        { label: `${f2(value)} C -> K`, value: `${f2(value + 273.15)} K` },
        { label: `${f2(value)} F -> C`, value: `${f2(((value - 32) * 5) / 9)} C` },
        { label: `${f2(value)} K -> C`, value: `${f2(value - 273.15)} C` },
      ];
    case 'Torque':
      return [
        { label: `${f3(value)} N-m -> ft-lb`, value: `${f3(value * 0.737562)} ft-lb` },
        { label: `${f3(value)} N-m -> in-lb`, value: `${f3(value * 8.850746)} in-lb` },
        { label: `${f3(value)} N-m -> kg-m`, value: `${f3(value * 0.101972)} kg-m` },
        { label: `${f3(value)} ft-lb -> N-m`, value: `${f3(value * 1.355818)} N-m` },
        { label: `${f3(value)} kg-m -> N-m`, value: `${f3(value * 9.80665)} N-m` },
      ];
    case 'Flow / Cv-Kv':
      return [
        { label: `${f3(value)} Cv -> Kv`, value: `${f3(cvToKv(value))} Kv` },
        { label: `${f3(value)} Kv -> Cv`, value: `${f3(kvToCv(value))} Cv` },
        { label: `${f3(value)} m3/h -> US GPM`, value: `${f3(value * FLOW_UNIT_TO_GPM.M3H)} GPM` },
        { label: `${f3(value)} US GPM -> m3/h`, value: `${f3(value / FLOW_UNIT_TO_GPM.M3H)} m3/h` },
        { label: `${f3(value)} m3/h -> LPM`, value: `${f3(value * (1000 / 60))} LPM` },
        { label: `${f3(value)} LPM -> US GPM`, value: `${f3(value * FLOW_UNIT_TO_GPM.LPM)} GPM` },
      ];
    default:
      return [];
  }
}

export function calculateGst(
  amount: number,
  gstPct: number,
  exclusive: boolean,
  taxSplitMode: TaxSplitMode
): GstResult {
  const errors: string[] = [];
  if (!Number.isFinite(amount) || amount < 0) errors.push('Amount cannot be negative.');
  if (!Number.isFinite(gstPct) || gstPct < 0 || gstPct > 28) errors.push('GST slab must be between 0% and 28%.');
  if (errors.length > 0) {
    return { valid: false, errors, taxableValue: 0, gstAmount: 0, cgstAmount: 0, sgstAmount: 0, igstAmount: 0, grandTotal: 0 };
  }
  const effRate = taxSplitMode === 'WITHOUT_GST' ? 0 : gstPct;
  const taxableValue = exclusive ? amount : amount / (1 + effRate / 100);
  const gstAmount = exclusive ? taxableValue * (effRate / 100) : amount - taxableValue;
  return {
    valid: true,
    errors: [],
    taxableValue,
    gstAmount,
    cgstAmount: taxSplitMode === 'LOCAL' ? gstAmount / 2 : 0,
    sgstAmount: taxSplitMode === 'LOCAL' ? gstAmount / 2 : 0,
    igstAmount: taxSplitMode === 'INTERSTATE' ? gstAmount : 0,
    grandTotal: taxableValue + gstAmount,
  };
}

function escHtml(s: string): string {
  return String(s || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

export function buildBrandedEngHtml(
  company: CompanyInfo | null | undefined,
  title: string,
  subtitle: string,
  rows: Array<[string, string]>,
  footerNote = 'Generated from GVPL Nexus ERP — Valve Engineering Tools'
): string {
  const name = company?.companyName || 'Ghanshyam Valves Private Limited';
  const address = company?.address || '';
  const gstin = company?.gstin || '';
  const phone = company?.phone || '';
  const body = rows
    .map(([k, v]) => `<tr><td class="k">${escHtml(k)}</td><td class="v">${escHtml(v)}</td></tr>`)
    .join('\n');
  return `<!DOCTYPE html><html><head><meta charset="utf-8" /><title>${escHtml(title)}</title><style>
    body{font-family:Arial,sans-serif;color:#0f172a;margin:24px;font-size:12px}
    .hdr{border-bottom:2px solid #1d4ed8;padding-bottom:10px;margin-bottom:16px;display:flex;justify-content:space-between;align-items:flex-end}
    .co{font-size:18px;font-weight:700}.meta{font-size:10px;color:#475569;margin-top:3px}
    .badge{background:#eff6ff;color:#1d4ed8;border:1px solid #bfdbfe;padding:4px 10px;border-radius:4px;font-size:10px;font-weight:700}
    h2{margin:0 0 4px 0;font-size:15px}.sub{color:#475569;font-size:11px;margin-bottom:14px}
    table{width:100%;border-collapse:collapse;margin-top:8px}
    td{border:1px solid #cbd5e1;padding:7px 10px}
    td.k{width:42%;background:#f8fafc;font-weight:600;color:#334155}
    td.v{width:58%;font-family:Consolas,monospace;color:#0f172a}
    .ftr{margin-top:20px;border-top:1px solid #cbd5e1;padding-top:8px;font-size:10px;color:#64748b;display:flex;justify-content:space-between}
  </style></head><body>
    <div class="hdr"><div><div class="co">${escHtml(name)}</div><div class="meta">${escHtml(address)}${gstin ? ` | GSTIN: ${escHtml(gstin)}` : ''}${phone ? ` | ${escHtml(phone)}` : ''}</div></div><div class="badge">ENGINEERING SUBMITTAL</div></div>
    <h2>${escHtml(title)}</h2><div class="sub">${escHtml(subtitle)}</div>
    <table>${body}</table>
    <div class="ftr"><span>${escHtml(footerNote)}</span><span>Authorized QA / Engineering Sign-Off</span></div>
  </body></html>`;
}

export function buildFlangeTableHtml(
  company: CompanyInfo | null | undefined,
  flanges: FlangeDimension[],
  filterClass: string
): string {
  const name = company?.companyName || 'Ghanshyam Valves Private Limited';
  const rows = flanges
    .map(
      (f) =>
        `<tr><td>${escHtml(f.nps)}</td><td>DN${f.dn}</td><td>${escHtml(f.pressureClass)}</td><td>${f.odMm.toFixed(1)}</td><td>${f.pcdMm.toFixed(1)}</td><td>${f.boltCount}</td><td>${f.holeDiaMm.toFixed(1)}</td><td>${escHtml(f.boltSizeIn)}</td><td>${f.rfHeightMm.toFixed(1)}</td></tr>`
    )
    .join('\n');
  return `<!DOCTYPE html><html><head><meta charset="utf-8" /><title>ASME B16.5 Flange Dimensions</title><style>
    body{font-family:Arial,sans-serif;color:#0f172a;margin:22px;font-size:11px}
    .hdr{border-bottom:2px solid #1d4ed8;padding-bottom:8px;margin-bottom:12px}
    .co{font-size:17px;font-weight:700}.meta{font-size:10px;color:#475569}
    table{width:100%;border-collapse:collapse;margin-top:10px}
    th{background:#1e293b;color:#fff;padding:6px;text-align:left;font-size:10px}
    td{border:1px solid #cbd5e1;padding:5px 6px;font-family:Consolas,monospace}
  </style></head><body>
    <div class="hdr"><div class="co">${escHtml(name)}</div><div class="meta">ASME B16.5 Flange Dimension Reference — Class: ${escHtml(filterClass)}</div></div>
    <table><thead><tr><th>NPS</th><th>DN</th><th>Class</th><th>OD (mm)</th><th>PCD (mm)</th><th>Bolts</th><th>Hole (mm)</th><th>Bolt Dia</th><th>RF (mm)</th></tr></thead><tbody>${rows}</tbody></table>
  </body></html>`;
}
