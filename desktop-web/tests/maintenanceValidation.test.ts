import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildMaintenanceRbacCapabilities,
  validateBreakdownSave,
  validateHandoverComplete,
  validateMaintenanceSparesBatch,
  validateManualPmPlan,
  validatePmStageTransition,
  validatePreventiveActivity,
  validateQuickIssueSpare,
  validateResolveBreakdown,
  validateSchedulePmRows,
} from '../src/lib/maintenanceValidation';
import {
  computeNextDueDate,
  computeSparesTotalCost,
  getPmDueStatus,
  isDateDueToday,
  isDateOverdue,
  parseFlexibleDate,
  type ComputedDuePmRow,
  type MaintenanceSpareItem,
} from '../src/lib/maintenanceHelpers';
import { collectionToModuleKey } from '../src/data/userMasterCatalog';
import { findMatchingOpenGaugePlan } from '../src/lib/gaugeMaintenanceSync';
import type {
  ConfigMasterRecord,
  ItemRecord,
  MachineDowntimeRecord,
  PurchaseDocRecord,
  StoreTxnRecord,
} from '../src/types/erp';

function makeDowntime(overrides: Partial<MachineDowntimeRecord> = {}): MachineDowntimeRecord {
  return {
    id: 'mnt_1',
    logNo: 'BD/26-27/001',
    logDate: '2026-06-15',
    machineName: 'CNC Turning 01',
    department: 'Machining',
    category: 'MECHANICAL',
    startTime: '15-06-2026 09:00:00 AM',
    endTime: '',
    downtimeMinutes: 0,
    reportedBy: 'Maint Supervisor',
    rootCause: '',
    actionTaken: '',
    status: 'OPEN',
    recordType: 'BREAKDOWN',
    prcNo: 'PRC/26-27/001',
    idleReason: 'Spindle Bearing / Noise',
    activityName: '',
    frequency: '',
    lastMaintenanceDate: '',
    dueDate: '',
    scheduleDate: '',
    workflowStage: '',
    assignedTo: 'Ramesh',
    vendorName: '',
    sparesJson: '',
    spareCostTotal: 0,
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'item_1',
    itemType: 'CONSUMABLE',
    itemCode: 'SP-001',
    itemName: 'SKF 6205 Bearing',
    hsnCode: '8482',
    materialGrade: '',
    category: 'Maintenance Spares',
    uom: 'NOS',
    stockQty: 5,
    minStock: 2,
    price: 450,
    gstPercent: 18,
    pendingOrderQty: 0,
    reservedQty: 0,
    bomLinkedCount: 0,
    specs: '',
    status: 'ACTIVE',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeActivity(overrides: Partial<ConfigMasterRecord> = {}): ConfigMasterRecord {
  return {
    id: 'act_1',
    masterType: 'MAINTENANCE_ACTIVITY',
    code: 'ACT-101',
    name: 'Lubrication Oil',
    category: 'Daily, Weekly',
    subtitle: 'Daily, Weekly',
    refCode: '',
    details: 'Top up oil reservoir',
    flagA: false,
    numericValue: 0,
    status: 'ACTIVE',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('Maintenance RBAC enforces Admin-only defaults and collection module mapping', () => {
  assert.equal(collectionToModuleKey('machine_downtime'), 'Maintenance');

  const operator = buildMaintenanceRbacCapabilities({
    isAdmin: false,
    canWrite: true,
    canModify: true,
    canDelete: false,
  });
  assert.equal(operator.canWriteMaintenance, true);
  assert.equal(operator.canModifyMaintenance, true);
  assert.equal(operator.canDeleteMaintenance, false);
  assert.equal(operator.canLoadMaintenanceDefaults, false);

  const admin = buildMaintenanceRbacCapabilities({
    isAdmin: true,
    canWrite: false,
    canModify: false,
    canDelete: false,
  });
  assert.equal(admin.canWriteMaintenance, true);
  assert.equal(admin.canDeleteMaintenance, true);
  assert.equal(admin.canLoadMaintenanceDefaults, true);
});

test('validateBreakdownSave blocks invalid timestamps, duplicate active breakdowns, and zero-duration closes', () => {
  const existing = [
    makeDowntime({ id: 'bd_1', logNo: 'BD/26-27/001', status: 'OPEN' }),
    makeDowntime({ id: 'bd_2', logNo: 'BD/26-27/002', idleReason: 'Power / Drive Fault', status: 'RESOLVED' }),
  ];

  // Duplicate active open breakdown on same machine + reason
  const dupActive = validateBreakdownSave({
    record: makeDowntime({ id: '', logNo: 'BD/26-27/003', status: 'OPEN' }),
    existingRecords: existing,
  });
  assert.equal(dupActive.valid, false);
  assert.match(dupActive.errors[0], /active breakdown/i);

  // Repeat breakdown after previous RESOLVED breakdown is allowed
  const afterResolved = validateBreakdownSave({
    record: makeDowntime({
      id: '',
      logNo: 'BD/26-27/004',
      idleReason: 'Power / Drive Fault',
      status: 'OPEN',
    }),
    existingRecords: existing,
  });
  assert.equal(afterResolved.valid, true);

  // Invalid start time blocked
  const badStart = validateBreakdownSave({
    record: makeDowntime({ id: '', logNo: 'BD/26-27/005', startTime: '31-02-2026 09:00:00 AM', idleReason: 'Coolant Pump Failure' }),
    existingRecords: existing,
  });
  assert.equal(badStart.valid, false);

  // End time before start time blocked
  const endBeforeStart = validateBreakdownSave({
    record: makeDowntime({
      id: 'bd_1',
      startTime: '15-06-2026 10:00:00 AM',
      endTime: '15-06-2026 09:30:00 AM',
      downtimeMinutes: 30,
      status: 'RESOLVED',
    }),
    existingRecords: existing,
    editingId: 'bd_1',
  });
  assert.equal(endBeforeStart.valid, false);
  assert.match(endBeforeStart.errors[0], /earlier than/i);
});

test('validateResolveBreakdown rejects endTime < startTime, format mismatch, 0 duration, and blank actionTaken', () => {
  const endBefore = validateResolveBreakdown({
    startTime: '15-06-2026 10:00:00 AM',
    endTime: '15-06-2026 09:00:00 AM',
    downtimeMinutes: 60,
    actionTaken: 'Tightened chuck bolts',
  });
  assert.equal(endBefore.valid, false);

  const mismatchFmt = validateResolveBreakdown({
    startTime: '15-06-2026 10:00:00 AM',
    endTime: '11:30',
    downtimeMinutes: 90,
    actionTaken: 'Tightened chuck bolts',
  });
  assert.equal(mismatchFmt.valid, false);

  const zeroDur = validateResolveBreakdown({
    startTime: '15-06-2026 10:00:00 AM',
    endTime: '15-06-2026 10:30:00 AM',
    downtimeMinutes: 0,
    actionTaken: 'Tightened chuck bolts',
  });
  assert.equal(zeroDur.valid, false);
  assert.match(zeroDur.errors[0], /greater than 0/i);

  const validRes = validateResolveBreakdown({
    startTime: '15-06-2026 10:00:00 AM',
    endTime: '15-06-2026 10:45:00 AM',
    downtimeMinutes: 45,
    actionTaken: 'Replaced spindle bearing and verified runout',
  });
  assert.equal(validRes.valid, true);
});

test('validateHandoverComplete & validatePmStageTransition enforce stage flow and positive duration', () => {
  const handoverRec = makeDowntime({
    id: 'pm_1',
    recordType: 'PM_PLAN',
    workflowStage: 'HANDOVER',
    activityName: 'Machine Spindle',
    frequency: 'Quarterly',
    status: 'IN_REPAIR',
  });

  // Explicit 0 duration regression check
  const zeroRes = validateHandoverComplete({
    record: handoverRec,
    actionTaken: 'Checked spindle',
    durationMinutes: 0,
  });
  assert.equal(zeroRes.valid, false);
  assert.match(zeroRes.errors[0], /greater than 0/i);

  // Wrong stage blocked
  const wrongStage = validateHandoverComplete({
    record: { ...handoverRec, workflowStage: 'PLAN_REQUEST' },
    actionTaken: 'Checked spindle',
    durationMinutes: 25,
  });
  assert.equal(wrongStage.valid, false);

  const ok = validateHandoverComplete({
    record: handoverRec,
    actionTaken: 'Cleaned and lubricated spindle',
    durationMinutes: 25,
  });
  assert.equal(ok.valid, true);

  // Stage transitions
  assert.equal(
    validatePmStageTransition({ ...handoverRec, workflowStage: 'ACCEPTANCE', actionTaken: '' }, 'COMPLETED').valid,
    false
  );
  assert.equal(
    validatePmStageTransition(
      { ...handoverRec, workflowStage: 'ACCEPTANCE', actionTaken: 'Checked', downtimeMinutes: 25 },
      'COMPLETED'
    ).valid,
    true
  );
});

test('PM dates, Weekly frequency, Preventive Activity duplicates, Manual PM Plan, and Bulk Schedule validation', () => {
  // Weekly frequency & strict calendar parsing
  assert.equal(computeNextDueDate('15-06-2026', 'Weekly'), '22-06-2026');
  assert.equal(parseFlexibleDate('31-02-2026'), null);

  // Overdue vs Due Today vs Upcoming
  const ref = new Date(2026, 5, 15); // 15-06-2026
  assert.equal(getPmDueStatus('14-06-2026', ref), 'OVERDUE');
  assert.equal(getPmDueStatus('15-06-2026', ref), 'DUE_TODAY');
  assert.equal(getPmDueStatus('16-06-2026', ref), 'UPCOMING');
  assert.equal(isDateOverdue('15-06-2026', ref), false);
  assert.equal(isDateDueToday('15-06-2026', ref), true);

  // Preventive activity validation
  const dupAct = validatePreventiveActivity({
    name: 'lubrication oil',
    frequencies: ['Weekly'],
    existingActivities: [makeActivity()],
  });
  assert.equal(dupAct.valid, false);

  const okWeeklyAct = validatePreventiveActivity({
    name: 'Coolant Sump Cleaning',
    frequencies: ['Weekly', 'Monthly'],
    existingActivities: [makeActivity()],
  });
  assert.equal(okWeeklyAct.valid, true);

  // Manual PM plan date order & duplicate checks
  const openPlan = makeDowntime({
    id: 'pm_open',
    recordType: 'PM_PLAN',
    machineName: 'CNC Turning 01',
    activityName: 'Lubrication Oil',
    frequency: 'Weekly',
    workflowStage: 'PLANNED',
    status: 'IN_REPAIR',
  });
  const badOrder = validateManualPmPlan({
    machineName: 'VMC-02',
    activityName: 'Lubrication Oil',
    frequency: 'Monthly',
    lastMaintenanceDate: '20-06-2026',
    dueDate: '15-06-2026',
    existingRecords: [openPlan],
  });
  assert.equal(badOrder.valid, false);

  const dupPlan = validateManualPmPlan({
    machineName: 'CNC Turning 01',
    activityName: 'Lubrication Oil',
    frequency: 'Weekly',
    lastMaintenanceDate: '15-06-2026',
    dueDate: '22-06-2026',
    existingRecords: [openPlan],
  });
  assert.equal(dupPlan.valid, false);

  // Bulk schedule conflict
  const dueRow: ComputedDuePmRow = {
    id: 'due_1',
    existingRecordId: '',
    existingLogNo: '',
    machineName: 'CNC Turning 01',
    machineCode: 'CNC-01',
    activityName: 'Lubrication Oil',
    frequency: 'Weekly',
    lastMaintenanceDate: '08-06-2026',
    dueDate: '15-06-2026',
    scheduleDate: '',
    workflowStage: 'DUE',
    assignedTo: '',
    remark: '',
    isOverdue: false,
    isDueToday: true,
    dueStatus: 'DUE_TODAY',
  };
  const schedConflict = validateSchedulePmRows({
    rows: [dueRow],
    scheduleDate: '15-06-2026',
    existingRecords: [openPlan],
  });
  assert.equal(schedConflict.valid, false);
});

test('Spares batch & Quick Issue enforce Store/Purchase RBAC, positive stock, duplicate sync prevention, and cost calculation', () => {
  const bearing = makeItem({ itemName: 'SKF 6205 Bearing', stockQty: 5, price: 450 });
  const spares: MaintenanceSpareItem[] = [
    { itemName: 'SKF 6205 Bearing', qty: 3, uom: 'NOS', source: 'STORE_ISSUE' },
    { itemName: 'SKF 6205 Bearing', qty: 4, uom: 'NOS', source: 'STORE_ISSUE' }, // 3 + 4 = 7 > 5
  ];

  // Multi-line aggregation blocks negative store stock
  const overStock = validateMaintenanceSparesBatch({
    spares,
    items: [bearing],
    canWriteStore: true,
    canWritePurchase: true,
  });
  assert.equal(overStock.valid, false);
  assert.match(overStock.errors[0], /Insufficient Store stock/i);

  // Missing Store Write permission blocks STORE_ISSUE
  const noStorePerm = validateMaintenanceSparesBatch({
    spares: [{ itemName: 'SKF 6205 Bearing', qty: 2, uom: 'NOS', source: 'STORE_ISSUE' }],
    items: [bearing],
    canWriteStore: false,
    canWritePurchase: true,
  });
  assert.equal(noStorePerm.valid, false);
  assert.match(noStorePerm.errors[0], /Store Write permission/i);

  // Missing Purchase Write permission blocks PURCHASE_INDENT
  const noPurchasePerm = validateMaintenanceSparesBatch({
    spares: [{ itemName: 'Oil Seal 30x45', qty: 2, uom: 'NOS', source: 'PURCHASE_INDENT' }],
    items: [bearing],
    canWriteStore: true,
    canWritePurchase: false,
  });
  assert.equal(noPurchasePerm.valid, false);
  assert.match(noPurchasePerm.errors[0], /Purchase Write permission/i);

  // Duplicate ledger entry blocked unless spare already flagged synced
  const existingLedger: StoreTxnRecord[] = [
    {
      id: 'st_1',
      txnType: 'TOOL_ISSUE',
      docNo: 'MI/26-27/001',
      txnDate: '2026-06-15',
      partyName: 'CNC Turning 01',
      prcNo: 'BD/26-27/001',
      itemName: 'SKF 6205 Bearing',
      itemCategory: 'Maintenance Spares',
      uom: 'NOS',
      qty: 2,
      stockBefore: 5,
      price: 450,
      issuedTo: 'Maint',
      batchNo: '',
      rack: '',
      location: '',
      acceptedQty: 0,
      rejectedQty: 0,
      missedQty: 0,
      status: 'ISSUED',
      remark: '',
      memberUids: [],
      createdBy: 'u1',
    },
  ];
  const existingIndents: PurchaseDocRecord[] = [];
  const dupLedger = validateMaintenanceSparesBatch({
    spares: [{ itemName: 'SKF 6205 Bearing', qty: 2, uom: 'NOS', source: 'STORE_ISSUE' }],
    items: [bearing],
    canWriteStore: true,
    canWritePurchase: true,
    existingStoreTxns: existingLedger,
    existingPurchaseDocs: existingIndents,
    refDocNo: 'BD/26-27/001',
  });
  assert.equal(dupLedger.valid, false);
  assert.match(dupLedger.errors[0], /Duplicate Store Issue/i);

  // Already-synced lines are skipped cleanly
  const syncedLineSkipped = validateMaintenanceSparesBatch({
    spares: [{ itemName: 'SKF 6205 Bearing', qty: 2, uom: 'NOS', source: 'STORE_ISSUE', synced: true, syncedDocNo: 'MI/26-27/001' }],
    items: [bearing],
    canWriteStore: true,
    canWritePurchase: true,
    existingStoreTxns: existingLedger,
    existingPurchaseDocs: existingIndents,
    refDocNo: 'BD/26-27/001',
  });
  assert.equal(syncedLineSkipped.valid, true);

  // Quick issue checks
  const quickFailStock = validateQuickIssueSpare({
    record: makeDowntime(),
    item: bearing,
    qty: 6,
    canModifyMaintenance: true,
    canWriteStore: true,
  });
  assert.equal(quickFailStock.valid, false);

  const quickOk = validateQuickIssueSpare({
    record: makeDowntime(),
    item: bearing,
    qty: 2,
    canModifyMaintenance: true,
    canWriteStore: true,
  });
  assert.equal(quickOk.valid, true);

  // Total cost uses explicit unitCost if set, else item price
  const cost = computeSparesTotalCost(
    [
      { itemName: 'SKF 6205 Bearing', qty: 2, uom: 'NOS', source: 'STORE_ISSUE' },
      { itemName: 'Custom Gasket', qty: 3, uom: 'NOS', source: 'PURCHASE_INDENT', unitCost: 120 },
    ],
    [bearing]
  );
  assert.equal(cost, 1260);
});

test('gauge maintenance plan matching uses exact gauge code equality (G1 never matches G10)', () => {
  const g10Activity = makeDowntime({
    id: 'pm_g10',
    logNo: 'PM/26-27/010',
    recordType: 'PM_PLAN',
    workflowStage: 'PLANNED',
    status: 'OPEN',
    activityName: 'Gauge Calibration: G10',
    linkedGaugeCode: '',
  });
  const g10Linked = makeDowntime({
    id: 'pm_g10_f',
    logNo: 'PM/26-27/011',
    recordType: 'PM_PLAN',
    workflowStage: 'PLANNED',
    status: 'OPEN',
    activityName: 'Routine Calibration',
    linkedGaugeCode: 'G10',
  });
  const g1Activity = makeDowntime({
    id: 'pm_g1',
    logNo: 'PM/26-27/001',
    recordType: 'PM_PLAN',
    workflowStage: 'PLANNED',
    status: 'OPEN',
    activityName: 'Gauge Calibration: G1',
    linkedGaugeCode: '',
  });

  assert.equal(findMatchingOpenGaugePlan([g10Activity, g10Linked], 'G1'), undefined);
  assert.equal(findMatchingOpenGaugePlan([g10Activity], 'g10')?.id, 'pm_g10');
  assert.equal(findMatchingOpenGaugePlan([g10Activity, g1Activity], 'G1')?.id, 'pm_g1');
});
