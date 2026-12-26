import type { QcRecord } from '../types/erp';

export type QualitySectionKey =
  | 'INWARD_QC'
  | 'REJECTION_REVIEW'
  | 'SAR_IPR'
  | 'VENDOR_INSPECTION'
  | 'PDI'
  | 'FINAL_INSPECTION'
  | 'GAUGES_STOCK'
  | 'QC_CHALLAN'
  | 'HYDRO_NDT'
  | 'SERIALS_MTC'
  | 'CAPA_8D'
  | 'CALIBRATION'
  | 'TPI_INSPECTION'
  | 'DOC_VAULT'
  | 'IBR';

export interface QcParameterRow {
  parameter: string;
  specification: string;
  tolMin: string;
  tolMax: string;
  usl: string;
  lsl: string;
  instrument: string;
  size: string;
  frequency: string;
  reading: string;
  s1: string;
  s2: string;
  s3: string;
  s4: string;
  s5: string;
  result: string;
  remark: string;
}

export interface QualityDetails {
  grnId?: string;
  grnType?: string;
  poNo?: string;
  challanNo?: string;
  challanDate?: string;
  location?: string;
  uom?: string;
  price?: number;
  shortQty?: number;
  agencyName?: string;
  testType?: string;
  valSinceMin?: string;
  sourceType?: 'MANUFACTURING' | 'GRN' | 'MANUAL';
  sourceDocId?: string;
  rejFound?: string;
  rejBelongsTo?: string;
  soNo?: string;
  soDate?: string;
  revNo?: string;
  lotNo?: string;
  processFrom?: string;
  movementQty?: number;
  gaugeCode?: string;
  category?: string;
  make?: string;
  leastCount?: string;
  permissibleError?: string;
  mfgSrNo?: string;
  required?: string;
  frequencyMonths?: number;
  certNo?: string;
  calDate?: string;
  dueDate?: string;
  planDate?: string;
  rejectDate?: string;
  rejectReason?: string;
  challanType?: string;
  handoverTo?: string;
  issueTo?: string;
  linkedGaugeRecordId?: string;
  parameters?: QcParameterRow[];
  // Stage 2: Raw Material / Foundry / MTC / Chem-Mech / IBR
  componentRole?: string;
  foundryName?: string;
  materialGrade?: string;
  mtcType?: string;
  mtcVerified?: boolean;
  chemSpec?: string;
  tensileMpa?: string;
  yieldMpa?: string;
  elongationPct?: string;
  hardnessBhn?: string;
  charpyJoules?: string;
  ibrFormRef?: string;
  ibrStampVerified?: boolean;
  // Stage 3: NDT Inspection Checklist
  ndtVtMssSp55?: string;
  ndtRtFilmId?: string;
  ndtUtResult?: string;
  ndtMpiResult?: string;
  ndtLpiResult?: string;
  ndtPmiPre?: string;
  ndtPmiPost?: string;
  // Stage 4: Machining & Special Processes
  machiningChecks?: string;
  specialProcesses?: string;
  faceToFaceMm?: string;
  flangeDimOk?: boolean;
  utWallThicknessMm?: string;
  // Stage 6: API 598 / EN 12266 Pressure, Leakage, Chloride & Special Valve Tests
  backseatBar?: number;
  closureDirection?: string;
  testMedium?: string;
  waterChloridePpm?: number;
  leakageRate?: string;
  safetySetBar?: number;
  safetyBlowdownPct?: number;
  safetyReseatBar?: number;
  controlCv?: string;
  controlStrokeOk?: boolean;
  heliumLeakRate?: string;
  cryoTempC?: number;
  fireSafeRef?: string;
  fugitiveRef?: string;
  openingTorqueNm?: number;
  closingTorqueNm?: number;
  trunnionBearingOk?: boolean;
  // Calibration, Surface Prep & Serial Link
  calibrationGaugeId?: string;
  calibrationValidTill?: string;
  blastingStandard?: string;
  paintDftMicrons?: number;
  serialNo?: string;
  // Governance
  inspectionAgency?: string;
  adminOverrideReason?: string;
}

export const REJECTION_DECISIONS = [
  'Rework',
  'Scrap',
  'Accept Under Deviation (Ok)',
  'Return to Vendor',
];

export const REJECTION_BELONGS_TO = [
  'Inhouse',
  'Vendor',
  'Raw Material',
  'Machine Fault',
  'Operator Error',
];

export const TP_TEST_TYPES = [
  'Chemical & Mechanical (PMI/UTS)',
  'Radiography Testing (RT)',
  'Ultrasonic Testing (UT)',
  'Magnetic Particle Inspection (MPI)',
  'Dye Penetrant Test (DP)',
  'Hardness & Microstructure',
  'Hydrostatic Third-Party Witness (IBR/EIL)',
];

export const QC_CHALLAN_TYPES = [
  'Calibration',
  'Third-Party Testing',
  'Gauge Issue',
  'Returnable QC',
];

export const GAUGE_TABS = [
  { key: 'IN_STOCK', label: 'In Stock' },
  { key: 'NEW_INWARD', label: 'New Inward' },
  { key: 'ISSUED', label: 'Issued' },
  { key: 'IN_CALIBRATION', label: 'In Calibration' },
  { key: 'REJECTED', label: 'Rejected' },
  { key: 'NON_USE', label: 'Non Use Gauge' },
  { key: 'DUE_CALIBRATION', label: 'Due For Calibration' },
] as const;

export function effectiveQcModule(qc: QcRecord): string {
  const m = (qc.qcModule || '').trim().toUpperCase();
  const cat = (qc.testCategory || '').trim().toUpperCase();
  if (!m || m === 'HYDRO_NDT' || m === 'LINE_QC' || m === 'LINE_INSPECTION') {
    if (cat === 'FINAL_INSPECTION') return 'FINAL_INSPECTION';
    if (
      cat === 'HYDRO_PNEUMATIC' ||
      cat === 'HYDROSTATIC_TEST' ||
      cat === 'HYDRO' ||
      cat === 'NDT'
    ) {
      return 'HYDRO_NDT';
    }
    if (
      [
        'INWARD_QC',
        'TP_QC',
        'REJECTION_REVIEW',
        'SAR',
        'IPR',
        'VENDOR_INSPECTION',
        'PDI',
        'GAUGE_STOCK',
        'QC_CHALLAN',
      ].includes(cat)
    ) {
      return cat;
    }
    if (!m) return 'HYDRO_NDT';
  }
  return m;
}

export function parseQualityDetails(raw?: string): QualityDetails {
  const trimmed = (raw || '').trim();
  if (!trimmed || !trimmed.startsWith('{')) return {};
  try {
    const parsed = JSON.parse(trimmed) as QualityDetails;
    return parsed && typeof parsed === 'object' ? parsed : {};
  } catch {
    return {};
  }
}

export function serializeQualityDetails(d: QualityDetails): string {
  const clean: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(d)) {
    if (v === undefined || v === null || v === '') continue;
    if (Array.isArray(v) && v.length === 0) continue;
    clean[k] = v;
  }
  return JSON.stringify(clean);
}

export function emptyQcParameterRow(): QcParameterRow {
  return {
    parameter: '',
    specification: '',
    tolMin: '',
    tolMax: '',
    usl: '',
    lsl: '',
    instrument: '',
    size: '',
    frequency: '100%',
    reading: '',
    s1: '',
    s2: '',
    s3: '',
    s4: '',
    s5: '',
    result: 'OK',
    remark: '',
  };
}

export function emptyManualQcParameterRow(): QcParameterRow {
  return {
    ...emptyQcParameterRow(),
    result: '',
  };
}

export function formatQty3(n: number | string | undefined): string {
  const num = Number(n ?? 0);
  return Number.isFinite(num) ? num.toFixed(3) : '0.000';
}

export function isGaugeDueForCalibration(dueDateStr?: string, withinDays = 30): boolean {
  if (!dueDateStr?.trim()) return false;
  const d = parseFlexDate(dueDateStr);
  if (!d) return false;
  const diffDays = (d.getTime() - Date.now()) / (1000 * 60 * 60 * 24);
  return diffDays <= withinDays;
}

export function computeNextDueDate(calDateStr: string, freqMonths: number): string {
  const base = parseFlexDate(calDateStr) || new Date();
  const safeMonths = Math.max(1, Math.min(120, Math.round(freqMonths || 12)));
  const next = new Date(base.getTime());
  next.setMonth(next.getMonth() + safeMonths);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${next.getFullYear()}-${pad(next.getMonth() + 1)}-${pad(next.getDate())}`;
}

function parseFlexDate(raw: string): Date | null {
  const s = raw.trim();
  if (!s) return null;
  if (/^\d{4}-\d{2}-\d{2}/.test(s)) {
    const d = new Date(s.slice(0, 10) + 'T00:00:00');
    return Number.isNaN(d.getTime()) ? null : d;
  }
  const m = s.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (m) {
    const d = new Date(`${m[3]}-${m[2]}-${m[1]}T00:00:00`);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  return null;
}
