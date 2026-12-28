import test from 'node:test';
import assert from 'node:assert/strict';
import {
  PRESENCE_TTL_MS,
  aggregateOnlineUsers,
  isPresenceSessionOnline,
} from '../src/lib/presenceEngine';
import {
  formatValveSerial,
  generateSequentialSerials,
  normalizeSerialMode,
  parseSerialListText,
  planLineSerialReservation,
  formatSerialRangeSummary,
  planExistingSoSerialDelta,
  isValveSerialVoided,
} from '../src/lib/valveSerialCounterEngine';
import {
  computeWeightedCompletion,
  computeSalesOrderShortages,
} from '../src/lib/orderTracking360Engine';
import {
  computeV2vCarriedMaterialValue,
  buildV2vChildChallanPayload,
  isVendorChallanOverdue,
  daysOverdueForChallan,
} from '../src/lib/v2vTransferEngine';
import { planReverseTransition } from '../src/lib/reverseWorkflowEngine';
import { computeSmartAlerts } from '../src/lib/smartAlertsEngine';
import {
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type OutsourceChallanRecord,
  type PrcRecord,
  type PresenceSessionRecord,
  type SalesDocRecord,
  type ValveSerialRecord,
  type WorkspaceMember,
} from '../src/types/erp';

test('presence 135s TTL drops stale ghost sessions and deduplicates multi-device users', () => {
  const now = 1_700_000_000_000;
  assert.equal(PRESENCE_TTL_MS, 135_000);
  const pcAlive = {
    id: 'u1__pc1__s1',
    uid: 'u1',
    displayName: 'Admin',
    deviceId: 'pc1',
    sessionId: 's1',
    platform: 'web' as const,
    status: 'online' as const,
    clientHeartbeatMs: now - 10_000,
    memberUids: ['u1'],
    createdBy: 'u1',
  } as PresenceSessionRecord;
  const androidAlive = {
    id: 'u1__mob1__s2',
    uid: 'u1',
    displayName: 'Admin',
    deviceId: 'mob1',
    sessionId: 's2',
    platform: 'android' as const,
    status: 'online' as const,
    clientHeartbeatMs: now - 5_000,
    memberUids: ['u1'],
    createdBy: 'u1',
  } as PresenceSessionRecord;
  const staleGhost = {
    id: 'u2__pc2__s3',
    uid: 'u2',
    displayName: 'Ghost Staff',
    deviceId: 'pc2',
    sessionId: 's3',
    platform: 'web' as const,
    status: 'online' as const,
    clientHeartbeatMs: now - 150_000,
    memberUids: ['u2'],
    createdBy: 'u2',
  } as PresenceSessionRecord;

  assert.equal(isPresenceSessionOnline(pcAlive, now), true);
  assert.equal(isPresenceSessionOnline(staleGhost, now), false);

  const members = [
    { id: 'u1', uid: 'u1', displayName: 'Admin', email: 'a@gvpl.in', role: 'admin', active: true } as WorkspaceMember,
    { id: 'u2', uid: 'u2', displayName: 'Ghost', email: 'g@gvpl.in', role: 'staff', active: true } as WorkspaceMember,
  ];
  const deduped = aggregateOnlineUsers([pcAlive, androidAlive, staleGhost], members, now);
  assert.equal(deduped.length, 1);
  assert.equal(deduped[0].uid, 'u1');
  assert.deepEqual([...deduped[0].platforms].sort(), ['android', 'web']);
});

test('valve serial formatting and AUTO vs CUSTOM vs NONE planning', () => {
  assert.equal(formatValveSerial('G26', 1, 4), 'G260001');
  assert.equal(formatValveSerial('G26', 42, 5), 'G2600042');
  assert.deepEqual(generateSequentialSerials('G26', 10, 3, 4), ['G260010', 'G260011', 'G260012']);
  assert.deepEqual(parseSerialListText('C-1, C-2\nC-1  C-3'), ['C-1', 'C-2', 'C-3']);
  assert.equal(normalizeSerialMode('AUTO'), 'AUTO');
  assert.equal(normalizeSerialMode('custom'), 'CUSTOM');
  assert.equal(normalizeSerialMode('unknown'), 'NONE');

  const cfg = { prefix: 'G26', padLength: 4, lastSeq: 10, lastReservedRange: '', updatedByName: '', overrideAuditReason: '' };
  const autoPlan = planLineSerialReservation({ serialMode: 'AUTO', qty: 3, customSerialsText: '', config: cfg });
  assert.deepEqual(autoPlan.serials, ['G260011', 'G260012', 'G260013']);
  assert.equal(autoPlan.endSeq, 13);
  assert.equal(autoPlan.consumesCounter, true);

  const customPlan = planLineSerialReservation({ serialMode: 'CUSTOM', qty: 2, customSerialsText: 'CUST-01, CUST-02', config: cfg });
  assert.deepEqual(customPlan.serials, ['CUST-01', 'CUST-02']);
  assert.equal(customPlan.endSeq, 10);
  assert.equal(customPlan.consumesCounter, false);

  const nonePlan = planLineSerialReservation({ serialMode: 'NONE', qty: 5, customSerialsText: 'IGNORED-1', config: cfg });
  assert.equal(nonePlan.serials.length, 0);
  assert.equal(nonePlan.endSeq, 10);
  assert.equal(nonePlan.consumesCounter, false);

  assert.equal(formatSerialRangeSummary(['G260001', 'G260002', 'G260003']), 'G260001 - G260003 (3)');
});

test('360 weighted completion matches 15% RM + 45% Shop + 20% QC + 20% Dispatch', () => {
  const full = computeWeightedCompletion(1, 1, 1, 1);
  assert.equal(full.weightedPct, 100);
  const partial = computeWeightedCompletion(1, 0.5, 0, 0);
  assert.equal(partial.weightedPct, 38);
  const onlyRmAndQc = computeWeightedCompletion(1, 0, 1, 0);
  assert.equal(onlyRmAndQc.weightedPct, 35);
});

test('V2V carry-forward material value and overdue SLA helpers', () => {
  const parent: OutsourceChallanRecord = {
    id: 'vc1',
    memberUids: [],
    createdBy: 'u1',
    challanNo: 'VC/26-27/001',
    challanDate: '2026-12-01',
    deliveryDate: '2026-12-10',
    expectedReturnDate: '2026-12-10',
    vendorName: 'Vendor A Machining',
    prcNo: 'PRC/26-27/001',
    productName: 'Gate Valve Body 4"',
    processName: 'CNC Turning',
    batchNo: 'B1',
    hsnCode: '73261990',
    materialGrade: 'WCB',
    descriptionOfGoods: 'Gate Valve Body 4"',
    challanQty: 10,
    okQty: 0,
    rejQty: 0,
    wpReturnQty: 0,
    pendingQty: 10,
    rate: 150,
    approxRate: 150,
    materialWeight: 12,
    materialPrice: 200,
    preProcessCost: 0,
    materialValue: 20000,
    nextProcess: '',
    nextProcessQty: 0,
    netWeightBefore: 120,
    scrapWeight: 0,
    processLost: 0,
    netWeightAfter: 118,
    transportName: '',
    vehicleNo: '',
    status: 'PENDING',
    remark: '',
  };

  const calc = computeV2vCarriedMaterialValue({ parentChallan: parent, transferQty: 10 });
  assert.equal(calc.incomingMaterialValue, 20000);
  assert.equal(calc.jobWorkCost, 1500);
  assert.equal(calc.carriedMaterialValue, 21500);

  const child = buildV2vChildChallanPayload({
    parentChallan: parent,
    newChallanNo: 'VC/26-27/002',
    transferDate: '2026-12-12',
    toVendorName: 'Vendor B Coating',
    nextProcessName: 'Shot Blasting',
    transferQty: 10,
    expectedReturnDate: '2026-12-20',
    nextRate: 80,
  });
  assert.equal(child.transferType, 'V2V_TRANSFER');
  assert.equal(child.sourceChallanId, 'vc1');
  assert.equal(child.fromVendorName, 'Vendor A Machining');
  assert.equal(child.carriedMaterialValue, 21500);

  assert.equal(isVendorChallanOverdue(parent, '2026-12-15'), true);
  assert.equal(daysOverdueForChallan(parent, '2026-12-15'), 5);
  assert.equal(isVendorChallanOverdue(parent, '2026-12-08'), false);
});

test('smart alerts emit Overdue Vendor SLA and SO Short by X pcs alerts', () => {
  const so: SalesDocRecord = {
    id: 'so1',
    memberUids: [],
    createdBy: 'u1',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/001',
    docDate: '2026-12-01',
    customerName: 'Apex Energy',
    deliveryDate: '2026-12-31',
    itemsJson: JSON.stringify([{ itemName: 'Ball Valve 2"', qty: 20, rate: 5000, uom: 'NOS' }]),
    status: 'APPROVED',
  } as SalesDocRecord;

  const prc: PrcRecord = {
    id: 'prc1',
    memberUids: [],
    createdBy: 'u1',
    prcNo: 'PRC/26-27/001',
    soNo: 'SO/26-27/001',
    productName: 'Ball Valve 2"',
    qty: 8,
    rejectedQty: 0,
    status: 'IN_PROGRESS',
  } as PrcRecord;

  const shortages = computeSalesOrderShortages({
    salesDocs: [so],
    prcs: [prc],
    dispatches: [] as DispatchRecord[],
    fgStockByItem: new Map([['BALL VALVE 2"', 5]]),
  });
  assert.equal(shortages.length, 1);
  assert.equal(shortages[0].shortageQty, 7);

  const overdueChallan = {
    id: 'vc1',
    challanNo: 'VC/26-27/099',
    vendorName: 'Vendor X',
    processName: 'Painting',
    status: 'PENDING',
    pendingQty: 5,
    expectedReturnDate: '2020-01-01',
    deliveryDate: '2020-01-01',
  } as OutsourceChallanRecord;

  const alerts = computeSmartAlerts({
    items: [{ id: 'i1', itemName: 'Ball Valve 2"', stockQty: 5, minStockQty: 0 } as any],
    prcs: [prc],
    qcRecords: [],
    configMasters: [],
    outsourceChallans: [overdueChallan],
    dispatches: [],
    machineDowntime: [],
    members: [],
    salesDocs: [so],
    purchaseDocs: [],
    qaComplianceRecords: [],
    gateAndAuditRecords: [],
    toolingAssets: [],
    bankingComplianceRecords: [],
    isAdmin: false,
  });
  assert.ok(alerts.some((a) => a.title.includes('Overdue Vendor SLA') && a.severity === 'CRITICAL'));
  assert.ok(alerts.some((a) => a.title.includes('SO Short by 7 pcs')));
});

test('planReverseTransition blocks rollback when linked downstream entries exist', () => {
  const so = { id: 'so1', docType: 'SALES_ORDER', docNo: 'SO/26-27/001', status: 'APPROVED' } as SalesDocRecord;
  const prc = { id: 'p1', prcNo: 'PRC/26-27/001', soNo: 'SO/26-27/001', status: 'IN_PROGRESS' } as PrcRecord;
  const plan = planReverseTransition(FIRESTORE_COLLECTIONS.SALES_DOCS, 'so1', {
    salesDocs: [so],
    purchaseDocs: [],
    storeTxns: [],
    prcOrders: [prc],
    processLogs: [],
    outsourceChallans: [],
    qcRecords: [],
    dispatchRecords: [],
    financeVouchers: [],
    gateAndAuditRecords: [],
    items: [],
    bomDefinitions: [],
  });
  assert.equal(plan.allowed, false);
  assert.ok(plan.links.length > 0);
});

test('partial V2V transfer pro-rates carried material value and sets chain-of-custody remark', () => {
  const parent = {
    id: 'vc_p',
    memberUids: [],
    createdBy: 'u1',
    challanNo: 'VC/26-27/100',
    challanDate: '2026-12-01',
    vendorName: 'Vendor A',
    prcNo: 'PRC/26-27/100',
    productName: 'Valve Body',
    processName: 'Machining',
    challanQty: 10,
    pendingQty: 10,
    rate: 100,
    approxRate: 100,
    materialValue: 20000,
    status: 'PENDING',
  } as OutsourceChallanRecord;
  const partialCalc = computeV2vCarriedMaterialValue({ parentChallan: parent, transferQty: 4 });
  assert.equal(partialCalc.incomingMaterialValue, 8000);
  assert.equal(partialCalc.jobWorkCost, 400);
  assert.equal(partialCalc.carriedMaterialValue, 8400);
  const child = buildV2vChildChallanPayload({
    parentChallan: parent,
    newChallanNo: 'VC/26-27/101',
    transferDate: '2026-12-05',
    toVendorName: 'Vendor B',
    nextProcessName: 'Coating',
    transferQty: 4,
  });
  assert.ok(child.remark.includes('Vendor A -> Vendor B on A/c of Ghanshyam Valves Pvt. Ltd.'));
});

test('server lastSeen takes precedence over fast client clock in presence check', () => {
  const now = 1_700_000_000_000;
  const staleServerFastClient = {
    id: 'u1__pc__s1',
    uid: 'u1',
    displayName: 'Admin',
    deviceId: 'pc',
    sessionId: 's1',
    platform: 'web' as const,
    status: 'online' as const,
    lastSeen: now - 150_000,
    clientHeartbeatMs: now - 1_000,
    memberUids: ['u1'],
    createdBy: 'u1',
  } as unknown as PresenceSessionRecord;
  assert.equal(isPresenceSessionOnline(staleServerFastClient, now), false);
});

test('existing AUTO SO qty increase reserves only delta serials without touching originals', () => {
  const existingSerials: ValveSerialRecord[] = Array.from({ length: 10 }, (_, idx) => ({
    id: `vs-${idx + 1}`,
    serialNo: `G26${String(idx + 1).padStart(4, '0')}`,
    soNo: 'SO/26-27/010',
    soLineKey: 'SO/26-27/010#L1',
    prcNo: 'SO/26-27/010',
    productName: 'Gate Valve 2"',
    hydroResult: 'PENDING',
    ndtStatus: 'PENDING',
    finalResult: 'PENDING',
    serialMode: 'AUTO',
    remark: 'Reserved on SO/26-27/010',
    memberUids: ['u1'],
    createdBy: 'u1',
  })) as ValveSerialRecord[];

  const plan = planExistingSoSerialDelta({
    soNo: 'SO/26-27/010',
    lines: [{ itemName: 'Gate Valve 2"', qty: 12, serialMode: 'AUTO' }],
    existingSerials,
  });

  assert.equal(plan.additionalAutoQty, 2);
  assert.equal(plan.autoLineDeltas.length, 1);
  assert.equal(plan.autoLineDeltas[0].deltaQty, 2);
  assert.equal(plan.keptActiveSerials.length, 10);
  assert.equal(plan.serialsToVoid.length, 0);
  assert.equal(plan.blockedSerials.length, 0);
});

test('existing AUTO SO qty decrease voids trailing unused serials and blocks linked downstream serials', () => {
  const existingSerials: ValveSerialRecord[] = Array.from({ length: 10 }, (_, idx) => ({
    id: `vs-${idx + 1}`,
    serialNo: `G26${String(idx + 1).padStart(4, '0')}`,
    soNo: 'SO/26-27/010',
    soLineKey: 'SO/26-27/010#L1',
    prcNo: 'SO/26-27/010',
    productName: 'Gate Valve 2"',
    hydroResult: 'PENDING',
    ndtStatus: 'PENDING',
    finalResult: 'PENDING',
    serialMode: 'AUTO',
    remark: 'Reserved on SO/26-27/010',
    memberUids: ['u1'],
    createdBy: 'u1',
  })) as ValveSerialRecord[];

  const decPlan = planExistingSoSerialDelta({
    soNo: 'SO/26-27/010',
    lines: [{ itemName: 'Gate Valve 2"', qty: 8, serialMode: 'AUTO' }],
    existingSerials,
    statusTag: 'VOID',
    reason: 'Qty reduced 10 -> 8',
  });
  assert.equal(decPlan.additionalAutoQty, 0);
  assert.equal(decPlan.keptActiveSerials.length, 8);
  assert.deepEqual(
    decPlan.serialsToVoid.map((v) => v.serialNo).sort(),
    ['G260009', 'G260010']
  );
  assert.ok(decPlan.serialsToVoid[0].nextRemark.includes('[VOID: Qty reduced 10 -> 8]'));
  assert.equal(isValveSerialVoided({ remark: decPlan.serialsToVoid[0].nextRemark }), true);

  // Linked downstream serial (#10 shipped via DC) must block voiding
  const linkedSerials = existingSerials.map((s) =>
    s.serialNo === 'G260010' ? { ...s, dcNo: 'DC/26-27/001' } : s
  );
  const blockedPlan = planExistingSoSerialDelta({
    soNo: 'SO/26-27/010',
    lines: [{ itemName: 'Gate Valve 2"', qty: 8, serialMode: 'AUTO' }],
    existingSerials: linkedSerials,
  });
  assert.equal(blockedPlan.blockedSerials.length, 1);
  assert.equal(blockedPlan.blockedSerials[0].serialNo, 'G260010');
});

test('SO cancel and reverse void all unused serials and block if any serial is linked downstream', () => {
  const unusedSerials: ValveSerialRecord[] = [
    {
      id: 'vs-1',
      serialNo: 'G260001',
      soNo: 'SO/26-27/020',
      soLineKey: 'SO/26-27/020#L1',
      prcNo: 'SO/26-27/020',
      productName: 'Ball Valve 1"',
      hydroResult: 'PENDING',
      ndtStatus: 'PENDING',
      finalResult: 'PENDING',
      serialMode: 'AUTO',
      remark: 'Reserved on SO/26-27/020',
    } as ValveSerialRecord,
    {
      id: 'vs-2',
      serialNo: 'G260002',
      soNo: 'SO/26-27/020',
      soLineKey: 'SO/26-27/020#L1',
      prcNo: 'SO/26-27/020',
      productName: 'Ball Valve 1"',
      hydroResult: 'PENDING',
      ndtStatus: 'PENDING',
      finalResult: 'PENDING',
      serialMode: 'AUTO',
      remark: 'Reserved on SO/26-27/020',
    } as ValveSerialRecord,
  ];

  const cancelPlan = planExistingSoSerialDelta({
    soNo: 'SO/26-27/020',
    lines: [],
    existingSerials: unusedSerials,
    isCancellingOrReversing: true,
    statusTag: 'CANCELLED',
    reason: 'Customer cancelled SO',
  });
  assert.equal(cancelPlan.serialsToVoid.length, 2);
  assert.equal(cancelPlan.blockedSerials.length, 0);
  assert.ok(cancelPlan.serialsToVoid[0].nextRemark.includes('[CANCELLED: Customer cancelled SO]'));

  const reverseBlockedPlan = planExistingSoSerialDelta({
    soNo: 'SO/26-27/020',
    lines: [],
    existingSerials: [unusedSerials[0], { ...unusedSerials[1], prcNo: 'PRC/26-27/099' }],
    isCancellingOrReversing: true,
    statusTag: 'VOID',
    reason: 'SO reversed to PENDING',
  });
  assert.equal(reverseBlockedPlan.blockedSerials.length, 1);
  assert.equal(reverseBlockedPlan.blockedSerials[0].serialNo, 'G260002');
});


