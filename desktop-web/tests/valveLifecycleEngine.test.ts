import test from 'node:test';
import assert from 'node:assert/strict';

import {
  EMPTY_STAGE8_META,
  VALVE_LIFECYCLE_CATALOG,
  calculateValveTestPressures,
  evaluateDispatchComplianceGate,
  evaluateInwardMtcGate,
  evaluateQapGadGate,
  findValveLifecycleSpec,
  mergeSalesQapMeta,
  mergeSerialAssemblyMeta,
  mergeStage8DispatchMeta,
  mergeTpiWitnessMeta,
  parseSalesQapMeta,
  parseSerialAssemblyMeta,
  parseStage8DispatchMeta,
  parseTpiWitnessMeta,
  resolveDynamicProcessSteps,
  stripSalesQapMeta,
  stripSerialAssemblyMeta,
  stripStage8DispatchMeta,
  stripTpiWitnessMeta,
} from '../src/lib/valveLifecycleEngine';
import {
  EMPTY_LOGISTICS_META,
  parseLogisticsMeta,
  serializeBoxDetailsWithLogistics,
  stripLogisticsMeta,
} from '../src/lib/packingDispatchEngine';
import type { ConfigMasterRecord, QaComplianceRecord, SalesDocRecord, ValveSerialRecord } from '../src/types/erp';

test('Valve lifecycle catalog has 85 types and resolves longest match accurately', () => {
  assert.equal(VALVE_LIFECYCLE_CATALOG.length, 85);
  const trunnion = findValveLifecycleSpec('TRUNNION MOUNTED BALL VALVE 150#');
  assert.ok(trunnion);
  assert.equal(trunnion.code, 'TRBV');
  assert.ok(trunnion.specialTests.includes('TRUNNION_BEARING'));

  const bellow = findValveLifecycleSpec('BELLOW SEAL GLOBE VALVE');
  assert.ok(bellow);
  assert.equal(bellow.code, 'BSGL');
  assert.ok(bellow.specialTests.includes('BELLOW_HELIUM'));

  const safety = findValveLifecycleSpec('SAFETY VALVE');
  assert.ok(safety);
  assert.ok(safety.specialTests.includes('SAFETY_POP'));
});

test('Process Master dynamic routing merges custom PROCESS_STAGE rows in sequence order', () => {
  const customStages = [
    {
      masterType: 'PROCESS_STAGE',
      status: 'ACTIVE',
      category: 'Gate',
      numericA: 2,
      name: 'Cryo Conditioning',
      refCode: '',
    },
    {
      masterType: 'PROCESS_STAGE',
      status: 'ACTIVE',
      category: 'Gate',
      numericA: 1,
      name: 'Weld Overlay Stellite',
      refCode: '',
    },
    {
      masterType: 'PROCESS_STAGE',
      status: 'ACTIVE',
      category: 'Butterfly',
      numericA: 1,
      name: 'Vulcanized Liner Cure',
      refCode: '',
    },
  ] as unknown as ConfigMasterRecord[];

  const steps = resolveDynamicProcessSteps('GATE VALVE', customStages);
  assert.equal(steps[0], 'Weld Overlay Stellite');
  assert.equal(steps[1], 'Cryo Conditioning');
  assert.ok(!steps.includes('Vulcanized Liner Cure'));
});

test('API 598 pressure calculator covers CS, SS chloride limit, and Alloy classes', () => {
  const cs = calculateValveTestPressures({
    pressureClass: '150#',
    materialGrade: 'WCB',
    valveTypeName: 'GATE VALVE',
    sizeMm: 100,
  });
  assert.equal(cs.cwpBar, 19.6);
  assert.equal(cs.shellHydroBar, 29.4);
  assert.equal(cs.seatHydroBar, 21.6);
  assert.equal(cs.backseatApplicable, true);
  assert.equal(cs.backseatHydroBar, 21.6);
  assert.equal(cs.chlorideLimitPpm, null);
  assert.equal(cs.minHoldTimeSec, 120);

  const ss = calculateValveTestPressures({
    pressureClass: '300#',
    materialGrade: 'CF8M',
    valveTypeName: 'BALL VALVE',
    sizeMm: 50,
  });
  assert.equal(ss.cwpBar, 49.6);
  assert.equal(ss.chlorideLimitPpm, 30);
  assert.equal(ss.backseatApplicable, false);
  assert.equal(ss.backseatHydroBar, 0);
  assert.equal(ss.minHoldTimeSec, 60);

  const alloy = calculateValveTestPressures({
    pressureClass: '600#',
    materialGrade: 'WC6',
    valveTypeName: 'GLOBE VALVE',
    sizeMm: 200,
  });
  assert.equal(alloy.cwpBar, 103.4);
  assert.equal(alloy.minHoldTimeSec, 180);
});

test('Metadata codecs round-trip cleanly and truncate plain text before JSON tags', () => {
  const longPlain = 'A'.repeat(700);

  const qapPacked = mergeSalesQapMeta(longPlain, {
    designStandard: 'API 600',
    pressureClass: '300#',
    sizeNbDn: '150NB',
    endConnection: 'Flanged RF',
    inspectionAgency: 'IBR (Indian Boiler Regulations)',
    qapStatus: 'APPROVED',
    qapDocRef: 'QAP-101',
    gadStatus: 'APPROVED',
    gadDocRef: 'GAD-101',
  });
  assert.ok(qapPacked.length <= 600);
  const qapParsed = parseSalesQapMeta(qapPacked);
  assert.equal(qapParsed.designStandard, 'API 600');
  assert.equal(qapParsed.qapStatus, 'APPROVED');
  assert.equal(qapParsed.gadDocRef, 'GAD-101');
  assert.ok(!stripSalesQapMeta(qapPacked).includes('@QAP::'));

  const asmPacked = mergeSerialAssemblyMeta('B'.repeat(600), {
    stemHeatNo: 'SH-901',
    seatMaterial: 'PTFE',
    gasketSpec: 'Spiral Wound',
    glandPacking: 'Graphite',
    boltingSpec: 'B7/2H',
    actuatorMake: 'Rotork',
    actuatorModel: 'IQ3',
    gearRatio: '40:1',
    limitSwitch: 'APL-210',
  });
  assert.ok(asmPacked.length <= 500);
  assert.equal(parseSerialAssemblyMeta(asmPacked).stemHeatNo, 'SH-901');
  assert.equal(parseSerialAssemblyMeta(asmPacked).actuatorMake, 'Rotork');
  assert.ok(!stripSerialAssemblyMeta(asmPacked).includes('@ASM::'));

  const tpiPacked = mergeTpiWitnessMeta('C'.repeat(700), {
    holdPoints: ['CLEARED', 'CLEARED', 'PENDING', 'PENDING'],
    callLetterNo: 'CL-009',
    callDate: '2026-12-26',
    ibrForm3cSigned: true,
    ibrHardPunchVerified: false,
  });
  assert.ok(tpiPacked.length <= 600);
  const tpiParsed = parseTpiWitnessMeta(tpiPacked);
  assert.equal(tpiParsed.callLetterNo, 'CL-009');
  assert.equal(tpiParsed.ibrForm3cSigned, true);
  assert.equal(tpiParsed.ibrHardPunchVerified, false);
  assert.ok(!stripTpiWitnessMeta(tpiPacked).includes('@TPI::'));

  const s8Packed = mergeStage8DispatchMeta('D'.repeat(1600), {
    ...EMPTY_STAGE8_META,
    dftMicrons: 185,
    ralCode: 'RAL 5015',
    nameplateVerified: true,
    flowArrowVerified: true,
  });
  assert.ok(s8Packed.length <= 1500);
  const s8Parsed = parseStage8DispatchMeta(s8Packed);
  assert.equal(s8Parsed.dftMicrons, 185);
  assert.equal(s8Parsed.ralCode, 'RAL 5015');
  assert.equal(s8Parsed.nameplateVerified, true);

  // Coexistence with PackingDispatchEngine [LOGISTICS_JSON] trailer
  const combined = serializeBoxDetailsWithLogistics(
    mergeStage8DispatchMeta('Wooden Box x 2', {
      ...EMPTY_STAGE8_META,
      dftMicrons: 160,
      ralCode: 'RAL 7035',
      nameplateVerified: true,
    }),
    { ...EMPTY_LOGISTICS_META, packingNo: 'PP/26-27/001', ewayBillNo: '123456789012' }
  );
  assert.equal(parseLogisticsMeta(combined).packingNo, 'PP/26-27/001');
  assert.equal(parseStage8DispatchMeta(combined).dftMicrons, 160);
  assert.equal(stripStage8DispatchMeta(stripLogisticsMeta(combined)), 'Wooden Box x 2');
});

test('Compliance gates block normal users for missing QAP/GAD, MTC, TPI/IRN, and Stage 8 checks', () => {
  const soPending = {
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/101',
    remark: mergeSalesQapMeta('Urgent', {
      designStandard: 'API 600',
      pressureClass: '150#',
      sizeNbDn: '100NB',
      endConnection: 'Flanged RF',
      inspectionAgency: 'IBR (Indian Boiler Regulations)',
      qapStatus: 'PENDING',
      qapDocRef: '',
      gadStatus: 'PENDING',
      gadDocRef: '',
    }),
  } as SalesDocRecord;

  const qapBlocked = evaluateQapGadGate(soPending);
  assert.equal(qapBlocked.allowed, false);
  assert.equal(qapBlocked.requiresAdminOverride, true);
  assert.equal(qapBlocked.blockers.length, 2);

  const mtcBlocked = evaluateInwardMtcGate({
    result: 'PASS',
    mtcVerified: false,
    inspectionAgency: 'IBR (Indian Boiler Regulations)',
    ibrFormRef: '',
    ibrStampVerified: false,
  });
  assert.equal(mtcBlocked.allowed, false);
  assert.equal(mtcBlocked.blockers.length, 3);

  const dispatchBlocked = evaluateDispatchComplianceGate({
    soNo: 'SO/26-27/101',
    prcNo: 'PRC-101',
    salesDocs: [soPending],
    qcRecords: [],
    qaRecords: [] as QaComplianceRecord[],
    valveSerials: [{ prcNo: 'PRC-101', mtcNo: '' } as ValveSerialRecord],
    stage8: { ...EMPTY_STAGE8_META, dftMicrons: 0, nameplateVerified: false },
    requireStage8Checks: true,
  });
  assert.equal(dispatchBlocked.allowed, false);
  assert.ok(dispatchBlocked.blockers.length >= 4);

  const tpiReleased = {
    recordType: 'TPI_INSPECTION',
    docNo: 'TPI-001',
    soNo: 'SO/26-27/101',
    prcNo: 'PRC-101',
    status: 'RELEASED',
    releaseNoteNo: 'IRN-999',
    remark: mergeTpiWitnessMeta('', {
      holdPoints: ['CLEARED', 'CLEARED', 'CLEARED', 'CLEARED'],
      callLetterNo: 'CL-1',
      callDate: '2026-12-26',
      ibrForm3cSigned: true,
      ibrHardPunchVerified: true,
    }),
  } as QaComplianceRecord;

  const dispatchPass = evaluateDispatchComplianceGate({
    soNo: 'SO/26-27/101',
    prcNo: 'PRC-101',
    salesDocs: [soPending],
    qcRecords: [],
    qaRecords: [tpiReleased],
    valveSerials: [{ prcNo: 'PRC-101', mtcNo: 'MTC-101' } as ValveSerialRecord],
    stage8: {
      ...EMPTY_STAGE8_META,
      dftMicrons: 180,
      nameplateVerified: true,
      flowArrowVerified: true,
    },
    requireStage8Checks: true,
  });
  assert.equal(dispatchPass.allowed, true);
  assert.equal(dispatchPass.blockers.length, 0);
});
