import type {
  CapaRecord,
  QaComplianceRecord,
  QcRecord,
  ValveSerialRecord,
} from '../types/erp';
import { effectiveQcModule, parseQualityDetails } from './qualityHelpers';

export const QUAL_EPS = 0.001;

export function roundQualQty(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.round(value * 1000) / 1000;
}

export function normQualKey(value?: string | null): string {
  return String(value || '').trim().toLowerCase();
}

export function todayIsoLocal(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

/**
 * Parses YYYY-MM-DD, DD-MM-YYYY, or DD/MM/YYYY strictly and normalizes to YYYY-MM-DD.
 * Returns null if missing or invalid calendar date (e.g., Feb 30).
 */
export function parseStrictQualDateIso(raw?: string | null): string | null {
  const clean = String(raw || '').trim();
  if (!clean) return null;
  let y = 0;
  let m = 0;
  let d = 0;
  const iso = clean.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/);
  const dmy = clean.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
  if (iso) {
    y = Number(iso[1]);
    m = Number(iso[2]);
    d = Number(iso[3]);
  } else if (dmy) {
    d = Number(dmy[1]);
    m = Number(dmy[2]);
    y = Number(dmy[3]);
  } else {
    return null;
  }
  if (y < 1970 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return null;
  const dt = new Date(y, m - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== m - 1 || dt.getDate() !== d) return null;
  return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

export interface QualityRbacCapabilities {
  isAdmin: boolean;
  canWriteQuality: boolean;
  canModifyQuality: boolean;
  canDeleteQuality: boolean;
  canOverrideCompletedQc: boolean;
  canLoadQualityDefaults: boolean;
}

export function buildQualityRbacCapabilities(params: {
  isAdmin: boolean;
  canWrite: boolean;
  canModify: boolean;
  canDelete: boolean;
}): QualityRbacCapabilities {
  const { isAdmin, canWrite, canModify, canDelete } = params;
  return {
    isAdmin,
    canWriteQuality: isAdmin || canWrite,
    canModifyQuality: isAdmin || canModify,
    canDeleteQuality: isAdmin || canDelete,
    canOverrideCompletedQc: isAdmin,
    canLoadQualityDefaults: isAdmin,
  };
}

export interface QualityValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
}

/**
 * Enforces exact accounting: all breakdown parts >= 0, sum > 0, expectedQty > 0,
 * and sum == expectedQty within floating-point EPS.
 */
export function validateExactQtyBreakdown(params: {
  parts: Array<{ label: string; value: number }>;
  expectedQty: number;
  expectedLabel?: string;
}): QualityValidationResult {
  const { parts, expectedQty, expectedLabel = 'Expected Qty' } = params;
  const errors: string[] = [];
  for (const part of parts) {
    if (!Number.isFinite(part.value) || part.value < 0) {
      errors.push(`${part.label} cannot be negative.`);
    }
  }
  const cap = roundQualQty(expectedQty);
  if (!Number.isFinite(expectedQty) || cap <= 0) {
    errors.push(`${expectedLabel} must be greater than 0.`);
  }
  const sum = roundQualQty(parts.reduce((acc, p) => acc + (Number.isFinite(p.value) ? p.value : 0), 0));
  if (sum <= 0) {
    errors.push(`Total quantity entered must be greater than 0.`);
  } else if (cap > 0 && Math.abs(sum - cap) > QUAL_EPS) {
    const formula = parts.map((p) => `${p.label} (${roundQualQty(p.value)})`).join(' + ');
    errors.push(
      `Quantity mismatch: ${formula} = ${sum}, which must equal ${expectedLabel} (${cap}).`
    );
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Evaluates whether at least 1 active calibrated gauge exists (non-overdue dueDate >= today)
 * before permitting Final Inspection (FIR) lot creation or completion.
 */
export interface CalibratedGaugeGateResult {
  allowed: boolean;
  validGaugeCount: number;
  overdueGaugeCount: number;
  reason: string | null;
}

export function evaluateFinalQcGaugeGate(
  qcRecords: QcRecord[],
  qaComplianceRecords: QaComplianceRecord[],
  todayIso = todayIsoLocal()
): CalibratedGaugeGateResult {
  const activeStockGauges = qcRecords.filter((g) => {
    if (effectiveQcModule(g) !== 'GAUGE_STOCK') return false;
    const st = String(g.subStatus || 'IN_STOCK').trim().toUpperCase();
    return st === 'IN_STOCK' || st === 'ISSUED';
  });
  const calCerts = qaComplianceRecords.filter((c) => c.recordType === 'CALIBRATION');

  let validGaugeCount = 0;
  let overdueGaugeCount = 0;

  for (const g of activeStockGauges) {
    const det = parseQualityDetails(g.detailsJson);
    const dueIso = parseStrictQualDateIso(det.dueDate);
    const calIso = parseStrictQualDateIso(det.calDate);
    if (!dueIso) {
      overdueGaugeCount += 1;
      continue;
    }
    if (calIso && dueIso < calIso) {
      overdueGaugeCount += 1;
      continue;
    }
    if (dueIso < todayIso) {
      overdueGaugeCount += 1;
    } else {
      validGaugeCount += 1;
    }
  }

  for (const c of calCerts) {
    const st = String(c.status || 'VALID').trim().toUpperCase();
    if (st === 'REJECTED' || st === 'OUT_FOR_CAL') continue;
    const dueIso = parseStrictQualDateIso(c.dueDate);
    const calIso = parseStrictQualDateIso(c.lastDate);
    if (!dueIso || st === 'OVERDUE' || dueIso < todayIso || (calIso && dueIso < calIso)) {
      overdueGaugeCount += 1;
    } else {
      validGaugeCount += 1;
    }
  }

  if (validGaugeCount === 0) {
    return {
      allowed: false,
      validGaugeCount: 0,
      overdueGaugeCount,
      reason:
        overdueGaugeCount > 0
          ? `Final QC Blocked: All ${overdueGaugeCount} active gauge(s)/calibration record(s) are overdue or missing a valid due date. Calibrate at least 1 gauge in Gauges Stock or NABL Calibration first.`
          : 'Final QC Blocked: No active calibrated gauge (In Stock / Issued or Valid NABL Calibration) with a non-overdue due date found. Add/calibrate a gauge first.',
    };
  }
  return { allowed: true, validGaugeCount, overdueGaugeCount, reason: null };
}

/**
 * Validates Gauges & Instruments Stock entry/edit.
 */
export function validateGaugeStockRecord(params: {
  gaugeCode: string;
  productName: string;
  subStatus: string;
  frequencyMonths: number;
  calDate?: string;
  dueDate?: string;
  existingGauges: QcRecord[];
  editingId?: string;
  todayIso?: string;
}): QualityValidationResult {
  const {
    gaugeCode,
    productName,
    subStatus,
    frequencyMonths,
    calDate,
    dueDate,
    existingGauges,
    editingId = '',
    todayIso = todayIsoLocal(),
  } = params;
  const errors: string[] = [];
  const warnings: string[] = [];

  const codeTrim = gaugeCode.trim();
  const nameTrim = productName.trim();
  const statusUpper = String(subStatus || 'IN_STOCK').trim().toUpperCase();

  if (!codeTrim) errors.push('Gauge Code is required.');
  if (!nameTrim) errors.push('Gauge / Instrument Name is required.');

  if (codeTrim) {
    const dup = existingGauges.find((g) => {
      if (g.id === editingId) return false;
      if (effectiveQcModule(g) !== 'GAUGE_STOCK') return false;
      const gCode = parseQualityDetails(g.detailsJson).gaugeCode || g.refDocNo;
      return normQualKey(gCode) === normQualKey(codeTrim);
    });
    if (dup) errors.push(`Duplicate Gauge Code "${codeTrim}" already exists.`);
  }

  if (!Number.isFinite(frequencyMonths) || frequencyMonths < 1 || frequencyMonths > 120) {
    errors.push('Calibration Frequency (Months) must be between 1 and 120.');
  }

  const calClean = String(calDate || '').trim();
  const dueClean = String(dueDate || '').trim();
  const calIso = calClean ? parseStrictQualDateIso(calClean) : null;
  const dueIso = dueClean ? parseStrictQualDateIso(dueClean) : null;

  if (calClean && !calIso) errors.push('Calibration Date must be valid (YYYY-MM-DD or DD-MM-YYYY).');
  if (dueClean && !dueIso) errors.push('Next Due Date must be valid (YYYY-MM-DD or DD-MM-YYYY).');
  if (calIso && dueIso && dueIso < calIso) {
    errors.push(`Calibration Due Date (${dueIso}) cannot be earlier than Calibration Date (${calIso}).`);
  }

  if (statusUpper === 'IN_STOCK' || statusUpper === 'ISSUED') {
    if (!dueClean) {
      errors.push(`Next Calibration Due Date is required for ${statusUpper} gauges.`);
    } else if (dueIso && dueIso < todayIso) {
      errors.push(`Overdue Calibration Date blocked (${dueIso} < ${todayIso}). Renew calibration or mark gauge IN_CALIBRATION / REJECTED / NON_USE.`);
    }
  } else if (dueIso && dueIso < todayIso) {
    warnings.push(`Gauge due date (${dueIso}) is currently overdue.`);
  }

  return { valid: errors.length === 0, errors, warnings };
}

/**
 * Validates QC Challan completion & returned calibration date / due date.
 */
export function validateCompleteQcChallan(params: {
  challanType: string;
  certNo: string;
  calDate: string;
  dueDate: string;
  todayIso?: string;
}): QualityValidationResult {
  const { challanType, certNo, calDate, dueDate, todayIso = todayIsoLocal() } = params;
  const errors: string[] = [];
  const calIso = parseStrictQualDateIso(calDate);
  const dueIso = parseStrictQualDateIso(dueDate);
  const isCal = String(challanType || '').toLowerCase().includes('calibrat');

  if (!calDate.trim() || !calIso) {
    errors.push('Calibration / Return Date must be a valid date.');
  }
  if (!dueDate.trim() || !dueIso) {
    errors.push('Next Due Date must be a valid date.');
  }
  if (isCal && !certNo.trim()) {
    errors.push('NABL Certificate Number is required to complete a Calibration QC Challan.');
  }
  if (calIso && dueIso && dueIso < calIso) {
    errors.push(`Next Due Date (${dueIso}) cannot be before Calibration Date (${calIso}).`);
  }
  if (dueIso && dueIso < todayIso) {
    errors.push(`Overdue Next Due Date blocked (${dueIso} < ${todayIso}). Enter a valid future due date.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates NABL Calibration, TPI Witness, and Controlled Doc Vault records.
 */
export function validateQaComplianceRecord(params: {
  recordType: QaComplianceRecord['recordType'];
  docNo: string;
  title: string;
  gaugeCode?: string;
  nablCertNo?: string;
  lastDate?: string;
  dueDate?: string;
  agencyName?: string;
  releaseNoteNo?: string;
  drawingRev?: string;
  effectiveDate?: string;
  status: QaComplianceRecord['status'];
  existingRecords: QaComplianceRecord[];
  editingId?: string;
  todayIso?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  const warnings: string[] = [];
  const todayIso = params.todayIso || todayIsoLocal();

  const docNoTrim = params.docNo.trim();
  const titleTrim = params.title.trim();
  if (!docNoTrim) errors.push('Document / Certificate No. is required.');
  if (!titleTrim) errors.push('Title / Instrument / Subject is required.');

  if (docNoTrim) {
    const dup = params.existingRecords.find(
      (r) =>
        r.id !== (params.editingId || '') &&
        r.recordType === params.recordType &&
        normQualKey(r.docNo) === normQualKey(docNoTrim)
    );
    if (dup) errors.push(`Duplicate Document No. "${docNoTrim}" already exists.`);
  }

  const st = String(params.status || '').trim().toUpperCase();

  if (params.recordType === 'CALIBRATION') {
    if (!String(params.gaugeCode || '').trim()) errors.push('Gauge Code is required.');
    if (!String(params.nablCertNo || '').trim()) errors.push('NABL Certificate No. is required.');
    const lastIso = parseStrictQualDateIso(params.lastDate);
    const dueIso = parseStrictQualDateIso(params.dueDate);
    if (!String(params.lastDate || '').trim() || !lastIso) {
      errors.push('Last Calibration Date must be a valid date.');
    }
    if (!String(params.dueDate || '').trim() || !dueIso) {
      errors.push('Calibration Due Date must be a valid date.');
    }
    if (lastIso && dueIso && dueIso < lastIso) {
      errors.push(`Due Date (${dueIso}) cannot be earlier than Last Calibration Date (${lastIso}).`);
    }
    if ((st === 'VALID' || st === 'DUE_SOON') && dueIso && dueIso < todayIso) {
      errors.push(`Overdue Calibration Due Date blocked (${dueIso} < ${todayIso}). Set status to OVERDUE or OUT_FOR_CAL, or renew Due Date.`);
    }
  } else if (params.recordType === 'TPI_INSPECTION') {
    if (!String(params.agencyName || '').trim()) {
      errors.push('TPI Agency Name is required.');
    }
    const lastClean = String(params.lastDate || '').trim();
    if (lastClean && !parseStrictQualDateIso(lastClean)) {
      errors.push('Inspection Date must be a valid date.');
    }
    if (st === 'RELEASED' && !String(params.releaseNoteNo || '').trim()) {
      errors.push('Release Note No. is required when marking TPI Witness as RELEASED.');
    }
  } else if (params.recordType === 'DOC_VAULT') {
    if (!String(params.drawingRev || '').trim()) {
      errors.push('Revision No. is required for controlled documents.');
    }
    const effClean = String(params.effectiveDate || '').trim();
    if (effClean && !parseStrictQualDateIso(effClean)) {
      errors.push('Effective Date must be a valid date.');
    }
  }

  return { valid: errors.length === 0, errors, warnings };
}

/**
 * Validates T.P. QC Lab report creation/edit.
 */
export function validateTpQcRecord(params: {
  reportNo: string;
  inspectionDate: string;
  productName: string;
  agencyName: string;
  challanNo: string;
  samplingQty: number;
  acceptedQty?: number;
  rejectedQty?: number;
  existingQcRecords: QcRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('Report No. is required.');
  if (!params.productName.trim()) errors.push('Product / Material Name is required.');
  if (!params.agencyName.trim()) errors.push('Testing Agency / Lab Name is required.');
  if (!params.challanNo.trim()) errors.push('Test Challan / Reference No. is required.');

  const dateIso = parseStrictQualDateIso(params.inspectionDate);
  if (!params.inspectionDate.trim() || !dateIso) {
    errors.push('Inspection Date must be a valid date.');
  }

  if (params.reportNo.trim()) {
    const dup = params.existingQcRecords.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        effectiveQcModule(q) === 'TP_QC' &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate T.P. QC Report No. "${params.reportNo.trim()}" already exists.`);
  }

  if (!Number.isFinite(params.samplingQty) || params.samplingQty <= 0) {
    errors.push('Sample Qty must be greater than 0.');
  }

  if (params.acceptedQty !== undefined || params.rejectedQty !== undefined) {
    const acc = params.acceptedQty ?? 0;
    const rej = params.rejectedQty ?? 0;
    if (acc > 0 || rej > 0) {
      const qtyCheck = validateExactQtyBreakdown({
        parts: [
          { label: 'Accepted Qty', value: acc },
          { label: 'Rejected Qty', value: rej },
        ],
        expectedQty: params.samplingQty,
        expectedLabel: 'Sample Qty',
      });
      if (!qtyCheck.valid) errors.push(...qtyCheck.errors);
    }
  }

  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates SAR / IPR inspection report.
 */
export function validateSarIprRecord(params: {
  reportNo: string;
  inspectionDate: string;
  productName: string;
  prcNo: string;
  processName: string;
  samplingQty: number;
  acceptedQty?: number;
  rejectedQty?: number;
  existingQcRecords: QcRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('Report No. is required.');
  if (!params.productName.trim()) errors.push('Product Name is required.');
  if (!params.prcNo.trim()) errors.push('PRC No. is required.');
  if (!params.processName.trim()) errors.push('Process / Stage Name is required.');
  if (!params.inspectionDate.trim() || !parseStrictQualDateIso(params.inspectionDate)) {
    errors.push('Inspection Date must be a valid date.');
  }
  if (!Number.isFinite(params.samplingQty) || params.samplingQty <= 0) {
    errors.push('Sampling Qty must be greater than 0.');
  }
  if (params.reportNo.trim()) {
    const dup = params.existingQcRecords.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        (effectiveQcModule(q) === 'SAR' || effectiveQcModule(q) === 'IPR') &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate SAR/IPR Report No. "${params.reportNo.trim()}" already exists.`);
  }
  if (params.acceptedQty !== undefined && params.rejectedQty !== undefined) {
    if (params.acceptedQty < 0 || params.rejectedQty < 0) {
      errors.push('Accepted and Rejected quantities cannot be negative.');
    }
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates Vendor Outsource QC Inspection.
 */
export function validateVendorInspectionRecord(params: {
  reportNo: string;
  inspectionDate: string;
  challanQty: number;
  samplingQty: number;
  acceptedQty: number;
  rejectedQty: number;
  existingQcRecords: QcRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('Report No. is required.');
  if (!params.inspectionDate.trim() || !parseStrictQualDateIso(params.inspectionDate)) {
    errors.push('Inspection Date must be a valid date.');
  }
  if (!Number.isFinite(params.samplingQty) || params.samplingQty <= 0) {
    errors.push('Sampling Qty must be greater than 0.');
  } else if (params.challanQty > 0 && params.samplingQty > params.challanQty + QUAL_EPS) {
    errors.push(`Sampling Qty (${roundQualQty(params.samplingQty)}) cannot exceed Challan Qty (${roundQualQty(params.challanQty)}).`);
  }
  if (params.reportNo.trim()) {
    const dup = params.existingQcRecords.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        effectiveQcModule(q) === 'VENDOR_INSPECTION' &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate Vendor QC Report No. "${params.reportNo.trim()}" already exists.`);
  }
  const qtyRes = validateExactQtyBreakdown({
    parts: [
      { label: 'Accepted Qty', value: params.acceptedQty },
      { label: 'Rejected Qty', value: params.rejectedQty },
    ],
    expectedQty: params.challanQty,
    expectedLabel: 'Challan Qty',
  });
  if (!qtyRes.valid) errors.push(...qtyRes.errors);
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates PDI (Pre-Dispatch Inspection) report.
 */
export function validatePdiRecord(params: {
  reportNo: string;
  inspectionDate: string;
  lotNo: string;
  inspectedQty: number;
  acceptedQty: number;
  rejectedQty: number;
  existingQcRecords: QcRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('PDI Report No. is required.');
  if (!params.lotNo.trim()) errors.push('Lot No. is required.');
  if (!params.inspectionDate.trim() || !parseStrictQualDateIso(params.inspectionDate)) {
    errors.push('Inspection Date must be a valid date.');
  }
  if (params.reportNo.trim()) {
    const dup = params.existingQcRecords.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        effectiveQcModule(q) === 'PDI' &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate PDI Report No. "${params.reportNo.trim()}" already exists.`);
  }
  const qtyRes = validateExactQtyBreakdown({
    parts: [
      { label: 'Cleared Qty', value: params.acceptedQty },
      { label: 'Rejected Qty', value: params.rejectedQty },
    ],
    expectedQty: params.inspectedQty,
    expectedLabel: 'Inspected Qty',
  });
  if (!qtyRes.valid) errors.push(...qtyRes.errors);
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates Hydro / NDT report.
 */
export function validateHydroNdtRecord(params: {
  reportNo: string;
  inspectionDate: string;
  productName: string;
  testCategory: string;
  shellPressureBar: number;
  seatPressureBar: number;
  pneumaticPressureBar: number;
  holdTimeSec: number;
  inspectedQty: number;
  acceptedQty: number;
  rejectedQty: number;
  existingQcRecords: QcRecord[];
  editingId?: string;
  prcQty?: number | null;
  alreadyAcceptedQty?: number;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('QC Report No. is required.');
  if (!params.productName.trim()) errors.push('Product Name is required.');
  if (!params.inspectionDate.trim() || !parseStrictQualDateIso(params.inspectionDate)) {
    errors.push('Inspection Date must be a valid date.');
  }
  if (params.shellPressureBar < 0 || params.seatPressureBar < 0 || params.pneumaticPressureBar < 0) {
    errors.push('Test pressures cannot be negative.');
  }
  if (params.holdTimeSec < 0) {
    errors.push('Hold time cannot be negative.');
  }
  if (params.testCategory === 'HYDRO_PNEUMATIC' && params.holdTimeSec <= 0) {
    errors.push('Hold Time (sec) must be greater than 0 for Hydrostatic / Pneumatic testing.');
  }
  if (params.reportNo.trim()) {
    const dup = params.existingQcRecords.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        effectiveQcModule(q) === 'HYDRO_NDT' &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate QC Report No. "${params.reportNo.trim()}" already exists.`);
  }
  const qtyRes = validateExactQtyBreakdown({
    parts: [
      { label: 'Accepted Qty', value: params.acceptedQty },
      { label: 'Rejected Qty', value: params.rejectedQty },
    ],
    expectedQty: params.inspectedQty,
    expectedLabel: 'Inspected Qty',
  });
  if (!qtyRes.valid) errors.push(...qtyRes.errors);
  if (typeof params.prcQty === 'number' && Number.isFinite(params.prcQty) && params.prcQty > 0) {
    const cleanPrcQty = roundQualQty(params.prcQty);
    if (params.inspectedQty > cleanPrcQty + QUAL_EPS) {
      errors.push(`Inspected Qty (${roundQualQty(params.inspectedQty)}) cannot exceed selected PRC Qty (${cleanPrcQty}).`);
    }
    if (params.acceptedQty > cleanPrcQty + QUAL_EPS) {
      errors.push(`Accepted Qty (${roundQualQty(params.acceptedQty)}) cannot exceed selected PRC Qty (${cleanPrcQty}).`);
    }
    if (params.rejectedQty > cleanPrcQty + QUAL_EPS) {
      errors.push(`Rejected Qty (${roundQualQty(params.rejectedQty)}) cannot exceed selected PRC Qty (${cleanPrcQty}).`);
    }
    const prevAcc = roundQualQty(Math.max(0, Number(params.alreadyAcceptedQty) || 0));
    if (params.acceptedQty > 0 && prevAcc + params.acceptedQty > cleanPrcQty + QUAL_EPS) {
      const remaining = roundQualQty(Math.max(0, cleanPrcQty - prevAcc));
      errors.push(
        `Cumulative Accepted Qty (${roundQualQty(prevAcc + params.acceptedQty)}) exceeds PRC Qty (${cleanPrcQty}) for ${params.testCategory.replace(/_/g, ' ')}. Already passed: ${prevAcc}, remaining: ${remaining}.`
      );
    }
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Computes how much quantity of a given rejection source (by sourceDocId or refDocNo fallback)
 * has already been reviewed in REJECTION_REVIEW records.
 */
export function computeReviewedQtyForSource(
  sourceDocId: string,
  sourceType: string,
  refDocNo: string,
  reviewedRecords: QcRecord[],
  excludeReviewId = ''
): number {
  let total = 0;
  for (const r of reviewedRecords) {
    if (excludeReviewId && r.id === excludeReviewId) continue;
    if (effectiveQcModule(r) !== 'REJECTION_REVIEW') continue;
    const det = parseQualityDetails(r.detailsJson);
    const sameDocId = sourceDocId && det.sourceDocId && det.sourceDocId === sourceDocId;
    const sameFallback =
      !det.sourceDocId &&
      normQualKey(det.sourceType || r.testMethod) === normQualKey(sourceType) &&
      normQualKey(r.refDocNo) === normQualKey(refDocNo);
    if (sameDocId || sameFallback) {
      total = roundQualQty(total + (Number(r.inspectedQty) || 0));
    }
  }
  return total;
}

/**
 * Validates Rejection Review submission (quantity bounds against remaining unreviewed qty, decision, and date).
 */
export function validateRejectionReview(params: {
  reportNo: string;
  reviewDate: string;
  productName: string;
  decision: string;
  reviewQty: number;
  maxAvailableQty: number;
  existingReviews: QcRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.reportNo.trim()) errors.push('Review Report No. is required.');
  if (!params.productName.trim()) errors.push('Product / Item Name is required.');
  if (!params.decision.trim()) errors.push('Disposition Decision is required.');
  if (!params.reviewDate.trim() || !parseStrictQualDateIso(params.reviewDate)) {
    errors.push('Review Date must be a valid date.');
  }
  if (!Number.isFinite(params.reviewQty) || params.reviewQty <= 0) {
    errors.push('Review Quantity must be greater than 0.');
  } else if (params.maxAvailableQty > 0 && params.reviewQty > params.maxAvailableQty + QUAL_EPS) {
    errors.push(
      `Review Quantity (${roundQualQty(params.reviewQty)}) exceeds remaining pending rejection qty (${roundQualQty(params.maxAvailableQty)}).`
    );
  }
  if (params.reportNo.trim()) {
    const dup = params.existingReviews.find(
      (q) =>
        q.id !== (params.editingId || '') &&
        effectiveQcModule(q) === 'REJECTION_REVIEW' &&
        normQualKey(q.reportNo) === normQualKey(params.reportNo)
    );
    if (dup) errors.push(`Duplicate Rejection Review No. "${params.reportNo.trim()}" already exists.`);
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates CAPA 8D record (blocks closing unless D4 Root Cause and D5 Corrective Action are provided).
 */
export function validateCapaRecord(params: {
  capaNo: string;
  customerName: string;
  productName: string;
  complaintDate: string;
  returnQty: number;
  status: CapaRecord['status'];
  rootCause5Why: string;
  correctiveAction: string;
  existingCapas: CapaRecord[];
  editingId?: string;
}): QualityValidationResult {
  const errors: string[] = [];
  if (!params.customerName.trim()) errors.push('Customer Name is required.');
  if (!params.productName.trim()) errors.push('Valve / Product Name is required.');
  if (params.complaintDate.trim() && !parseStrictQualDateIso(params.complaintDate)) {
    errors.push('Complaint Date must be a valid date.');
  }
  if (!Number.isFinite(params.returnQty) || params.returnQty < 0) {
    errors.push('Affected / Return Qty cannot be negative.');
  }
  if (params.capaNo.trim()) {
    const dup = params.existingCapas.find(
      (c) => c.id !== (params.editingId || '') && normQualKey(c.capaNo) === normQualKey(params.capaNo)
    );
    if (dup) errors.push(`Duplicate CAPA No. "${params.capaNo.trim()}" already exists.`);
  }
  if (params.status === 'CLOSED') {
    if (!params.rootCause5Why.trim()) {
      errors.push('D4 Root Cause (5-Why) is required before closing CAPA 8D.');
    }
    if (!params.correctiveAction.trim()) {
      errors.push('D5 Corrective Action is required before closing CAPA 8D.');
    }
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}

/**
 * Validates Valve Serial & EN 10204 3.1 MTC edit/save.
 */
export function validateValveSerialRecord(serial: Pick<
  ValveSerialRecord,
  'serialNo' | 'shellTestBar' | 'seatTestBar' | 'airTestBar' | 'holdTimeSec' | 'hydroResult' | 'ndtStatus' | 'finalResult'
>): QualityValidationResult {
  const errors: string[] = [];
  if (!serial.serialNo.trim()) errors.push('Valve Serial Number is required.');
  if (serial.shellTestBar < 0 || serial.seatTestBar < 0 || serial.airTestBar < 0 || serial.holdTimeSec < 0) {
    errors.push('API 598 test pressures and hold time cannot be negative.');
  }
  if (serial.finalResult === 'PASS') {
    if (serial.hydroResult !== 'PASS') {
      errors.push('Final Certified Result cannot be PASS until Hydro Result is PASS.');
    }
    if (serial.ndtStatus !== 'PASS' && serial.ndtStatus !== 'N/A') {
      errors.push('Final Certified Result cannot be PASS when NDT Status is PENDING or FAIL.');
    }
  }
  return { valid: errors.length === 0, errors, warnings: [] };
}
