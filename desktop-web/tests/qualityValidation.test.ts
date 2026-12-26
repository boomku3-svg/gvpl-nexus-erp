import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildQualityRbacCapabilities,
  computeReviewedQtyForSource,
  evaluateFinalQcGaugeGate,
  validateCapaRecord,
  validateCompleteQcChallan,
  validateExactQtyBreakdown,
  validateGaugeStockRecord,
  validateHydroNdtRecord,
  validatePdiRecord,
  validateQaComplianceRecord,
  validateRejectionReview,
  validateSarIprRecord,
  validateTpQcRecord,
  validateValveSerialRecord,
  validateVendorInspectionRecord,
} from '../src/lib/qualityValidation';
import { computeNextDueDate, serializeQualityDetails } from '../src/lib/qualityHelpers';
import { todayIsoDate } from '../src/lib/csv';
import { collectionToModuleKey } from '../src/data/userMasterCatalog';
import type { CapaRecord, QaComplianceRecord, QcRecord } from '../src/types/erp';

function makeQc(overrides: Partial<QcRecord> = {}): QcRecord {
  return {
    id: 'qc_1',
    reportNo: 'QC/26-27/001',
    inspectionDate: '15-06-2026',
    prcNo: 'PRC/26-27/001',
    batchNo: 'B-01',
    heatNo: 'HT-01',
    productName: '15MM GATE VALVE A-105',
    customerName: 'HAWA ENGINEERS',
    testCategory: 'HYDRO_PNEUMATIC',
    testMethod: 'HYDROSTATIC_SHELL',
    standardSpec: 'API 598',
    shellPressureBar: 38,
    seatPressureBar: 28,
    pneumaticPressureBar: 6,
    holdTimeSec: 60,
    inspectedQty: 10,
    acceptedQty: 10,
    rejectedQty: 0,
    inspectorName: 'QA Engineer',
    result: 'PASS',
    remarks: '',
    photoProofDataUrl: '',
    qcModule: 'HYDRO_NDT',
    subStatus: 'COMPLETED',
    partyName: '',
    refDocNo: '',
    samplingQty: 10,
    detailsJson: '{}',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeQaCompliance(overrides: Partial<QaComplianceRecord> = {}): QaComplianceRecord {
  return {
    id: 'qa_1',
    recordType: 'CALIBRATION',
    docNo: 'CAL/26-27/001',
    title: 'Master Hydro Pressure Gauge 0-100 Bar',
    category: 'Pressure Gauge',
    gaugeCode: 'PG-01',
    nablCertNo: 'NABL/2026/099',
    agencyName: 'Metrology NABL Lab',
    lastDate: '2026-06-01',
    dueDate: '2027-05-31',
    prcNo: '',
    soNo: '',
    customerName: '',
    valveSerialNo: '',
    qapStage: '',
    releaseNoteNo: '',
    drawingRev: 'R0',
    docCategory: '',
    effectiveDate: '',
    ownerName: 'QA Head',
    photoProofDataUrl: '',
    status: 'VALID',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeCapa(overrides: Partial<CapaRecord> = {}): CapaRecord {
  return {
    id: 'capa_1',
    capaNo: 'CAPA/26-27/001',
    recordType: 'COMPLAINT',
    complaintDate: '15-06-2026',
    customerName: 'TATA PROJECTS',
    valveSerialNo: 'GVPL/26-27/001-001',
    prcNo: 'PRC/26-27/001',
    heatNo: 'HT-01',
    productName: '25MM GLOBE VALVE',
    returnQty: 2,
    defectCategory: 'Seat Leakage',
    severity: 'MAJOR',
    containmentAction: '100% quarantine batch',
    rootCause5Why: 'Lapping roughness out of tolerance',
    correctiveAction: 'Added final lapping gauge check',
    preventiveAction: 'Updated SOP-QA-04',
    ownerName: 'QA Head',
    targetDate: '30-06-2026',
    closedDate: '',
    status: 'OPEN',
    photoProofDataUrl: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('validateExactQtyBreakdown enforces exact match and blocks zero or negative quantities', () => {
  const exact = validateExactQtyBreakdown({
    parts: [
      { label: 'Ok Qty', value: 18 },
      { label: 'Reject Qty', value: 1.5 },
      { label: 'Short Qty', value: 0.5 },
    ],
    expectedQty: 20,
    expectedLabel: 'GRN Qty',
  });
  assert.equal(exact.valid, true);

  const mismatch = validateExactQtyBreakdown({
    parts: [
      { label: 'Ok Qty', value: 15 },
      { label: 'Reject Qty', value: 2 },
      { label: 'Short Qty', value: 0 },
    ],
    expectedQty: 20,
    expectedLabel: 'GRN Qty',
  });
  assert.equal(mismatch.valid, false);
  assert.match(mismatch.errors[0], /Quantity mismatch/i);

  const zeroTotal = validateExactQtyBreakdown({
    parts: [
      { label: 'Accepted Qty', value: 0 },
      { label: 'Rejected Qty', value: 0 },
    ],
    expectedQty: 10,
    expectedLabel: 'Challan Qty',
  });
  assert.equal(zeroTotal.valid, false);

  const negPart = validateExactQtyBreakdown({
    parts: [
      { label: 'Accepted Qty', value: 12 },
      { label: 'Rejected Qty', value: -2 },
    ],
    expectedQty: 10,
    expectedLabel: 'Challan Qty',
  });
  assert.equal(negPart.valid, false);
});

test('evaluateFinalQcGaugeGate blocks when no gauges or only overdue gauges exist, allows calibrated stock or NABL cert', () => {
  const today = '2026-06-15';
  const emptyGate = evaluateFinalQcGaugeGate([], [], today);
  assert.equal(emptyGate.allowed, false);
  assert.match(emptyGate.reason || '', /Final QC Blocked/i);

  const overdueGauge = makeQc({
    id: 'g1',
    qcModule: 'GAUGE_STOCK',
    subStatus: 'IN_STOCK',
    detailsJson: serializeQualityDetails({ gaugeCode: 'PG-01', calDate: '2025-06-01', dueDate: '2026-06-01' }),
  });
  const overdueGate = evaluateFinalQcGaugeGate([overdueGauge], [], today);
  assert.equal(overdueGate.allowed, false);
  assert.equal(overdueGate.overdueGaugeCount, 1);

  const nonUseGauge = makeQc({
    id: 'g2',
    qcModule: 'GAUGE_STOCK',
    subStatus: 'NON_USE',
    detailsJson: serializeQualityDetails({ gaugeCode: 'PG-02', calDate: '2026-06-01', dueDate: '2027-06-01' }),
  });
  assert.equal(evaluateFinalQcGaugeGate([nonUseGauge], [], today).allowed, false);

  const validGauge = makeQc({
    id: 'g3',
    qcModule: 'GAUGE_STOCK',
    subStatus: 'ISSUED',
    detailsJson: serializeQualityDetails({ gaugeCode: 'PG-03', calDate: '2026-06-01', dueDate: '2026-12-31' }),
  });
  const allowedByStock = evaluateFinalQcGaugeGate([overdueGauge, validGauge], [], today);
  assert.equal(allowedByStock.allowed, true);
  assert.equal(allowedByStock.validGaugeCount, 1);
  assert.equal(allowedByStock.overdueGaugeCount, 1);

  const validCert = makeQaCompliance({ dueDate: '2026-08-01', status: 'VALID' });
  const allowedByCert = evaluateFinalQcGaugeGate([], [validCert], today);
  assert.equal(allowedByCert.allowed, true);
});

test('validateGaugeStockRecord and validateCompleteQcChallan block overdue due dates, inverted dates, and duplicate codes', () => {
  const today = '2026-06-15';
  const existing = makeQc({
    id: 'g1',
    qcModule: 'GAUGE_STOCK',
    refDocNo: 'PG-01',
    detailsJson: serializeQualityDetails({ gaugeCode: 'PG-01', dueDate: '2027-01-01' }),
  });

  const dupRes = validateGaugeStockRecord({
    gaugeCode: 'pg-01',
    productName: 'Vernier',
    subStatus: 'IN_STOCK',
    frequencyMonths: 12,
    calDate: '2026-06-01',
    dueDate: '2027-06-01',
    existingGauges: [existing],
    todayIso: today,
  });
  assert.equal(dupRes.valid, false);
  assert.match(dupRes.errors[0], /Duplicate Gauge Code/i);

  const overdueActive = validateGaugeStockRecord({
    gaugeCode: 'PG-02',
    productName: 'Pressure Gauge',
    subStatus: 'IN_STOCK',
    frequencyMonths: 12,
    calDate: '2025-06-01',
    dueDate: '2026-05-01',
    existingGauges: [existing],
    todayIso: today,
  });
  assert.equal(overdueActive.valid, false);
  assert.match(overdueActive.errors[0], /Overdue Calibration Date blocked/i);

  const invertedDates = validateGaugeStockRecord({
    gaugeCode: 'PG-03',
    productName: 'Micrometer',
    subStatus: 'IN_STOCK',
    frequencyMonths: 12,
    calDate: '2026-07-01',
    dueDate: '2026-06-20',
    existingGauges: [],
    todayIso: today,
  });
  assert.equal(invertedDates.valid, false);

  const missingCertChallan = validateCompleteQcChallan({
    challanType: 'Calibration',
    certNo: '',
    calDate: '2026-06-15',
    dueDate: '2027-06-15',
    todayIso: today,
  });
  assert.equal(missingCertChallan.valid, false);

  const overdueChallan = validateCompleteQcChallan({
    challanType: 'Calibration',
    certNo: 'NABL-777',
    calDate: '2025-06-10',
    dueDate: '2026-06-10',
    todayIso: today,
  });
  assert.equal(overdueChallan.valid, false);

  const validChallan = validateCompleteQcChallan({
    challanType: 'Calibration',
    certNo: 'NABL-777',
    calDate: '2026-06-15',
    dueDate: '2027-06-15',
    todayIso: today,
  });
  assert.equal(validChallan.valid, true);
});

test('validateQaComplianceRecord validates CALIBRATION overdue, TPI release note, and DOC_VAULT revision', () => {
  const today = '2026-06-15';
  const overdueCal = validateQaComplianceRecord({
    recordType: 'CALIBRATION',
    docNo: 'CAL/26-27/002',
    title: 'Hydro Gauge 0-160',
    gaugeCode: 'PG-02',
    nablCertNo: 'NABL-12',
    lastDate: '2025-06-01',
    dueDate: '2026-06-01',
    status: 'VALID',
    existingRecords: [],
    todayIso: today,
  });
  assert.equal(overdueCal.valid, false);

  const tpiNoReleaseNote = validateQaComplianceRecord({
    recordType: 'TPI_INSPECTION',
    docNo: 'TPI/26-27/001',
    title: 'IBR Steam Valve Witness',
    agencyName: 'TUV India',
    lastDate: '2026-06-15',
    releaseNoteNo: '',
    status: 'RELEASED',
    existingRecords: [],
    todayIso: today,
  });
  assert.equal(tpiNoReleaseNote.valid, false);
  assert.match(tpiNoReleaseNote.errors[0], /Release Note No/i);

  const docNoRev = validateQaComplianceRecord({
    recordType: 'DOC_VAULT',
    docNo: 'DOC/26-27/001',
    title: 'GA Drawing Gate Valve',
    drawingRev: '',
    effectiveDate: '2026-06-15',
    status: 'ACTIVE',
    existingRecords: [],
    todayIso: today,
  });
  assert.equal(docNoRev.valid, false);
});

test('Rejection Review computes cumulative reviewed qty and blocks over-disposition', () => {
  const review1 = makeQc({
    id: 'rr_1',
    qcModule: 'REJECTION_REVIEW',
    reportNo: 'RR/26-27/001',
    refDocNo: 'GRN/26-27/009',
    testMethod: 'GRN',
    inspectedQty: 4,
    detailsJson: serializeQualityDetails({ sourceType: 'GRN', sourceDocId: 'grn_9' }),
  });
  const reviewLegacy = makeQc({
    id: 'rr_2',
    qcModule: 'REJECTION_REVIEW',
    reportNo: 'RR/26-27/002',
    refDocNo: 'GRN/26-27/009',
    testMethod: 'GRN',
    inspectedQty: 2,
    detailsJson: serializeQualityDetails({ sourceType: 'GRN' }),
  });

  const reviewed = computeReviewedQtyForSource('grn_9', 'GRN', 'GRN/26-27/009', [review1, reviewLegacy]);
  assert.equal(reviewed, 6);

  const overReview = validateRejectionReview({
    reportNo: 'RR/26-27/003',
    reviewDate: '15-06-2026',
    productName: 'A105 Bonnet',
    decision: 'SCRAP',
    reviewQty: 5,
    maxAvailableQty: 4,
    existingReviews: [review1, reviewLegacy],
  });
  assert.equal(overReview.valid, false);
  assert.match(overReview.errors[0], /exceeds remaining pending/i);

  const validReview = validateRejectionReview({
    reportNo: 'RR/26-27/003',
    reviewDate: '15-06-2026',
    productName: 'A105 Bonnet',
    decision: 'REWORK',
    reviewQty: 4,
    maxAvailableQty: 4,
    existingReviews: [review1, reviewLegacy],
  });
  assert.equal(validReview.valid, true);
});

test('validateTpQcRecord, validateSarIprRecord, validateVendorInspectionRecord, validatePdiRecord, validateHydroNdtRecord', () => {
  assert.equal(
    validateTpQcRecord({
      reportNo: 'TP/01',
      inspectionDate: '15-06-2026',
      productName: 'Body',
      agencyName: 'SGS',
      challanNo: 'CH-1',
      samplingQty: 5,
      acceptedQty: 4,
      rejectedQty: 1,
      existingQcRecords: [],
    }).valid,
    true
  );

  assert.equal(
    validateSarIprRecord({
      reportNo: 'IPR/01',
      inspectionDate: '15-06-2026',
      productName: 'Body',
      prcNo: 'PRC/01',
      processName: 'CNC Turning',
      samplingQty: 0,
      existingQcRecords: [],
    }).valid,
    false
  );

  assert.equal(
    validateVendorInspectionRecord({
      reportNo: 'VQC/01',
      inspectionDate: '15-06-2026',
      challanQty: 20,
      samplingQty: 25,
      acceptedQty: 20,
      rejectedQty: 0,
      existingQcRecords: [],
    }).valid,
    false
  );

  assert.equal(
    validatePdiRecord({
      reportNo: 'PDI/01',
      inspectionDate: '15-06-2026',
      lotNo: 'LOT-1',
      inspectedQty: 15,
      acceptedQty: 15,
      rejectedQty: 0,
      existingQcRecords: [],
    }).valid,
    true
  );

  const hydroBadHold = validateHydroNdtRecord({
    reportNo: 'QC/01',
    inspectionDate: '15-06-2026',
    productName: 'Gate Valve',
    testCategory: 'HYDRO_PNEUMATIC',
    shellPressureBar: 38,
    seatPressureBar: 28,
    pneumaticPressureBar: 6,
    holdTimeSec: 0,
    inspectedQty: 10,
    acceptedQty: 10,
    rejectedQty: 0,
    existingQcRecords: [],
  });
  assert.equal(hydroBadHold.valid, false);
});

test('validateCapaRecord requires D4 and D5 before closing and blocks duplicate capaNo', () => {
  const existing = makeCapa({ id: 'c1', capaNo: 'CAPA/26-27/001' });
  const closeMissingD4 = validateCapaRecord({
    capaNo: 'CAPA/26-27/002',
    customerName: 'L&T',
    productName: 'Ball Valve',
    complaintDate: '15-06-2026',
    returnQty: 1,
    status: 'CLOSED',
    rootCause5Why: '',
    correctiveAction: 'Retrain',
    existingCapas: [existing],
  });
  assert.equal(closeMissingD4.valid, false);
  assert.match(closeMissingD4.errors[0], /D4 Root Cause/i);

  const dupCapa = validateCapaRecord({
    capaNo: 'capa/26-27/001',
    customerName: 'L&T',
    productName: 'Ball Valve',
    complaintDate: '15-06-2026',
    returnQty: 1,
    status: 'OPEN',
    rootCause5Why: '',
    correctiveAction: '',
    existingCapas: [existing],
  });
  assert.equal(dupCapa.valid, false);
});

test('validateValveSerialRecord enforces Hydro PASS and NDT PASS/N/A before Final PASS', () => {
  const blocked = validateValveSerialRecord({
    serialNo: 'GVPL/26-27/001-001',
    shellTestBar: 38,
    seatTestBar: 28,
    airTestBar: 6,
    holdTimeSec: 60,
    hydroResult: 'PENDING',
    ndtStatus: 'PASS',
    finalResult: 'PASS',
  });
  assert.equal(blocked.valid, false);

  const allowedNa = validateValveSerialRecord({
    serialNo: 'GVPL/26-27/001-001',
    shellTestBar: 38,
    seatTestBar: 28,
    airTestBar: 6,
    holdTimeSec: 60,
    hydroResult: 'PASS',
    ndtStatus: 'N/A',
    finalResult: 'PASS',
  });
  assert.equal(allowedNa.valid, true);
});

test('buildQualityRbacCapabilities and collectionToModuleKey map Quality & NDT permissions properly', () => {
  const operator = buildQualityRbacCapabilities({
    isAdmin: false,
    canWrite: true,
    canModify: true,
    canDelete: false,
  });
  assert.equal(operator.canWriteQuality, true);
  assert.equal(operator.canModifyQuality, true);
  assert.equal(operator.canDeleteQuality, false);
  assert.equal(operator.canOverrideCompletedQc, false);
  assert.equal(operator.canLoadQualityDefaults, false);

  const admin = buildQualityRbacCapabilities({
    isAdmin: true,
    canWrite: false,
    canModify: false,
    canDelete: false,
  });
  assert.equal(admin.canOverrideCompletedQc, true);
  assert.equal(admin.canLoadQualityDefaults, true);
  assert.equal(admin.canDeleteQuality, true);

  assert.equal(collectionToModuleKey('qa_compliance_records'), 'Quality & NDT');
  assert.equal(collectionToModuleKey('capa_records'), 'Quality & NDT');
  assert.equal(collectionToModuleKey('valve_serials'), 'Quality & NDT');
  assert.equal(collectionToModuleKey('qc_records'), 'Quality & NDT');
});

test('computeNextDueDate and todayIsoDate use local calendar dates without UTC off-by-one shift', () => {
  assert.equal(computeNextDueDate('2026-06-15', 6), '2026-12-15');
  assert.equal(computeNextDueDate('2026-01-31', 1), '2026-03-03');
  assert.equal(computeNextDueDate('15-06-2026', 12), '2027-06-15');

  const now = new Date();
  const expectedLocal = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
  assert.equal(todayIsoDate(), expectedLocal);
});
