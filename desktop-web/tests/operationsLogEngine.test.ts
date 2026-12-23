import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildBulkRosterRows,
  computeAttendanceHours,
  computeAuditKpis,
  filterAuditLogs,
  filterBreakdownsOnly,
  nextPayrollDocNo,
  normalizeErpDateToDmy,
  normalizeErpDateToIso,
  parseAuditLogTimestampMs,
  resolveShiftSchedule,
  sortAuditLogsNewestFirst,
  validateShiftAttendance,
} from '../src/lib/operationsLogEngine';
import { calculateMonthlyPayrollBatch } from '../src/lib/phase4Engines';
import { collectionToModuleKey } from '../src/data/userMasterCatalog';
import type {
  AuditLogRecord,
  ConfigMasterRecord,
  EmployeeRecord,
  MachineDowntimeRecord,
  PayrollRecord,
  ShiftAttendanceRecord,
} from '../src/types/erp';

function makeShiftConfig(overrides: Partial<ConfigMasterRecord> = {}): ConfigMasterRecord {
  return {
    id: 'sh-1',
    masterType: 'SHIFT',
    code: 'SH-DAY',
    name: 'General Shift',
    subtitle: '',
    category: '',
    status: 'ACTIVE',
    numericA: 540,
    numericB: 45,
    numericC: 495,
    flagA: false,
    flagB: false,
    colorCode: '',
    refCode: '',
    details: '',
    entryType: '08:00',
    calcType: '17:00',
    calcOn: '13:00',
    amountEffect: '13:45',
    position: '',
    ledgerName: '',
    parentGroup: '',
    openingBalance: 0,
    dcType: 'DR',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeEmp(overrides: Partial<EmployeeRecord> = {}): EmployeeRecord {
  return {
    id: 'emp-1',
    empCode: 'GVPL-101',
    name: 'Ramesh Patel',
    category: 'WORKER',
    department: 'Machining',
    designation: 'CNC Operator',
    shift: 'Day Shift',
    phone: '',
    emergencyContact: '',
    email: '',
    joiningDate: '',
    gender: 'MALE',
    address: '',
    active: true,
    linkedUid: '',
    role: 'operator',
    permissions: {},
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeAtt(overrides: Partial<ShiftAttendanceRecord> = {}): ShiftAttendanceRecord {
  return {
    id: 'att-1',
    attendanceDate: '15-06-2026',
    empCode: 'GVPL-101',
    employeeName: 'Ramesh Patel',
    department: 'Machining',
    shift: 'Day Shift',
    checkInTime: '08:00',
    checkOutTime: '17:00',
    overtimeHours: 0,
    machineName: 'CNC-01',
    status: 'PRESENT',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeAudit(overrides: Partial<AuditLogRecord> = {}): AuditLogRecord {
  return {
    id: 'aud-1',
    logTime: '15-06-2026 10:00:00',
    actorEmail: 'admin@gvpl.in',
    actorName: 'Admin',
    module: 'Shift Attendance',
    action: 'CREATE',
    docRef: 'GVPL-101',
    summary: 'Marked present',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('date normalization supports dd-MM-yyyy, dd/MM/yyyy, and yyyy-MM-dd', () => {
  assert.equal(normalizeErpDateToIso('15-06-2026'), '2026-06-15');
  assert.equal(normalizeErpDateToIso('15/06/2026'), '2026-06-15');
  assert.equal(normalizeErpDateToIso('2026-06-15'), '2026-06-15');
  assert.equal(normalizeErpDateToDmy('2026-06-15'), '15-06-2026');
  assert.equal(normalizeErpDateToIso('31-02-2026'), '');
});

test('shift schedule resolution, lunch deduction, overnight shift, and OT suggestion', () => {
  const configs = [
    makeShiftConfig({
      name: 'General Shift',
      entryType: '08:00',
      calcType: '17:00',
      calcOn: '13:00',
      amountEffect: '13:45',
      numericA: 540,
      numericB: 45,
      numericC: 495,
    }),
  ];
  const sched = resolveShiftSchedule('General Shift', configs);
  assert.equal(sched.shiftMinutes, 540);
  assert.equal(sched.lunchMinutes, 45);
  assert.equal(sched.productionMinutes, 495);

  const regular = computeAttendanceHours({
    checkInTime: '08:00',
    checkOutTime: '17:00',
    shiftName: 'General Shift',
    status: 'PRESENT',
    configMasters: configs,
  });
  assert.equal(regular.valid, true);
  assert.equal(regular.workedMinutes, 495);
  assert.equal(regular.suggestedOtHours, 0);

  const withOt = computeAttendanceHours({
    checkInTime: '08:00',
    checkOutTime: '19:00',
    shiftName: 'General Shift',
    status: 'OVERTIME',
    configMasters: configs,
  });
  assert.equal(withOt.valid, true);
  assert.equal(withOt.suggestedOtHours, 2);

  const night = computeAttendanceHours({
    checkInTime: '20:00',
    checkOutTime: '09:00',
    shiftName: 'Night Shift',
    status: 'OVERTIME',
    configMasters: [],
  });
  assert.equal(night.valid, true);
  assert.equal(night.suggestedOtHours, 1);

  const absent = computeAttendanceHours({
    checkInTime: '08:00',
    checkOutTime: '17:00',
    shiftName: 'General Shift',
    status: 'ABSENT',
    configMasters: configs,
  });
  assert.equal(absent.valid, true);
  assert.equal(absent.workedHours, 0);
  assert.equal(absent.suggestedOtHours, 0);
});

test('validateShiftAttendance blocks duplicate (emp, normalized date, shift), absent OT, and >16h OT', () => {
  const existing = [makeAtt({ id: 'att-1', attendanceDate: '2026-06-15', empCode: 'GVPL-101', shift: 'Day Shift' })];

  const dup = validateShiftAttendance({
    record: {
      id: '',
      attendanceDate: '15-06-2026',
      empCode: 'GVPL-101',
      employeeName: 'Ramesh Patel',
      shift: 'Day Shift',
      checkInTime: '08:00',
      checkOutTime: '17:00',
      overtimeHours: 0,
      status: 'PRESENT',
    },
    existingRecords: existing,
  });
  assert.equal(dup.valid, false);
  assert.match(dup.errors[0], /already logged/i);

  const selfEdit = validateShiftAttendance({
    record: {
      id: 'att-1',
      attendanceDate: '15-06-2026',
      empCode: 'GVPL-101',
      employeeName: 'Ramesh Patel',
      shift: 'Day Shift',
      checkInTime: '08:00',
      checkOutTime: '18:00',
      overtimeHours: 1,
      status: 'OVERTIME',
    },
    existingRecords: existing,
    editingId: 'att-1',
  });
  assert.equal(selfEdit.valid, true);

  const absentOt = validateShiftAttendance({
    record: {
      id: '',
      attendanceDate: '16-06-2026',
      empCode: 'GVPL-102',
      employeeName: 'Suresh',
      shift: 'Day Shift',
      checkInTime: '',
      checkOutTime: '',
      overtimeHours: 2,
      status: 'ABSENT',
    },
    existingRecords: existing,
  });
  assert.equal(absentOt.valid, false);
  assert.match(absentOt.errors[0], /absent/i);

  const hugeOt = validateShiftAttendance({
    record: {
      id: '',
      attendanceDate: '16-06-2026',
      empCode: 'GVPL-102',
      employeeName: 'Suresh',
      shift: 'Day Shift',
      checkInTime: '08:00',
      checkOutTime: '17:00',
      overtimeHours: 18,
      status: 'OVERTIME',
    },
    existingRecords: existing,
  });
  assert.equal(hugeOt.valid, false);
});

test('buildBulkRosterRows flags already-logged employees across date formats and filters dept', () => {
  const emps = [
    makeEmp({ id: 'e1', empCode: 'GVPL-101', name: 'Ramesh', department: 'Machining', shift: 'Day Shift' }),
    makeEmp({ id: 'e2', empCode: 'GVPL-102', name: 'Mahesh', department: 'Machining', shift: 'Day Shift' }),
    makeEmp({ id: 'e3', empCode: 'GVPL-103', name: 'Kiran', department: 'Forging', shift: 'Day Shift' }),
    makeEmp({ id: 'e4', empCode: 'GVPL-104', name: 'Old', department: 'Machining', active: false }),
  ];
  const existing = [makeAtt({ attendanceDate: '2026-06-15', empCode: 'GVPL-101', employeeName: 'Ramesh', shift: 'Day Shift' })];

  const rows = buildBulkRosterRows({
    attendanceDate: '15-06-2026',
    shiftName: 'Day Shift',
    departmentFilter: 'Machining',
    employees: emps,
    existingAttendance: existing,
    configMasters: [],
  });
  assert.equal(rows.length, 2);
  const ramesh = rows.find((r) => r.empCode === 'GVPL-101')!;
  const mahesh = rows.find((r) => r.empCode === 'GVPL-102')!;
  assert.equal(ramesh.alreadyLogged, true);
  assert.equal(ramesh.selected, false);
  assert.equal(mahesh.alreadyLogged, false);
  assert.equal(mahesh.selected, true);
});

test('filterBreakdownsOnly excludes PM_PLAN records and payroll RBAC maps to Account Master', () => {
  assert.equal(collectionToModuleKey('payroll_records'), 'Account Master');

  const records: MachineDowntimeRecord[] = [
    {
      id: 'bd-1',
      logNo: 'BD/26-27/001',
      logDate: '15-06-2026',
      machineName: 'CNC-01',
      department: 'Machining',
      category: 'MECHANICAL',
      startTime: '09:00',
      endTime: '09:30',
      downtimeMinutes: 30,
      reportedBy: 'Sup',
      rootCause: 'Noise',
      actionTaken: '',
      status: 'OPEN',
      recordType: 'BREAKDOWN',
      memberUids: [],
      createdBy: 'u1',
    },
    {
      id: 'pm-1',
      logNo: 'PM/26-27/001',
      logDate: '15-06-2026',
      machineName: 'CNC-01',
      department: 'Machining',
      category: 'PREVENTIVE',
      startTime: '',
      endTime: '',
      downtimeMinutes: 0,
      reportedBy: 'Sup',
      rootCause: '',
      actionTaken: '',
      status: 'OPEN',
      recordType: 'PM_PLAN',
      activityName: 'Lubrication Oil',
      memberUids: [],
      createdBy: 'u1',
    },
  ];
  const filtered = filterBreakdownsOnly(records);
  assert.equal(filtered.length, 1);
  assert.equal(filtered[0].logNo, 'BD/26-27/001');
});

test('nextPayrollDocNo and calculateMonthlyPayrollBatch avoid collisions and match mixed attendance dates', () => {
  const existingSlips: PayrollRecord[] = [
    {
      id: 'p-1',
      recordType: 'PAYROLL_SLIP',
      docNo: 'SAL/2026-06/002',
      monthKey: '2026-06',
      recordDate: '30-06-2026',
      empCode: 'GVPL-999',
      employeeName: 'Existing',
      department: 'Production',
      presentDays: 20,
      absentDays: 0,
      leaveDays: 0,
      otHours: 0,
      basicSalary: 15000,
      otAmount: 0,
      allowances: 0,
      grossSalary: 15000,
      advanceAmount: 0,
      advanceDeducted: 0,
      pfAmount: 0,
      esicAmount: 0,
      ptAmount: 0,
      otherDeductions: 0,
      netPayable: 15000,
      paymentMode: 'BANK',
      paymentRef: '',
      leaveType: '',
      fromDate: '',
      toDate: '',
      status: 'GENERATED',
      remark: '',
      memberUids: [],
      createdBy: 'u1',
    },
  ];
  assert.equal(nextPayrollDocNo('SAL', '2026-06', existingSlips), 'SAL/2026-06/003');

  const emps = [makeEmp({ empCode: 'GVPL-101', name: 'Ramesh' })];
  const mixedAtt = [
    makeAtt({ id: 'a1', attendanceDate: '01-06-2026', overtimeHours: 1 }),
    makeAtt({ id: 'a2', attendanceDate: '02/06/2026', overtimeHours: 2 }),
    makeAtt({ id: 'a3', attendanceDate: '2026-06-03', overtimeHours: 0 }),
  ];
  const batch = calculateMonthlyPayrollBatch('2026-06', emps, mixedAtt, existingSlips);
  assert.equal(batch.length, 1);
  assert.equal(batch[0].docNo, 'SAL/2026-06/003');
  assert.equal(batch[0].presentDays, 3);
  assert.equal(batch[0].otHours, 3);
});

test('audit trail chronological sorting, multi-facet filtering, and KPI computation', () => {
  const logs: AuditLogRecord[] = [
    makeAudit({ id: 'z-old', logTime: '10-06-2026 09:00:00', module: 'Shift Attendance', action: 'CREATE', actorName: 'Ramesh' }),
    makeAudit({ id: 'a-new', logTime: '15-06-2026 14:30:00', module: 'Maintenance', action: 'UPDATE', actorName: 'Vikram', docRef: 'BD/26-27/001' }),
    makeAudit({ id: 'm-mid', logTime: '12-06-2026 11:00:00', module: 'HR & Payroll', action: 'DELETE', actorName: 'Admin', summary: 'Removed slip' }),
  ];
  assert.ok(parseAuditLogTimestampMs(logs[1]) > parseAuditLogTimestampMs(logs[2]));
  const sorted = sortAuditLogsNewestFirst(logs);
  assert.deepEqual(
    sorted.map((l) => l.id),
    ['a-new', 'm-mid', 'z-old']
  );

  const byMod = filterAuditLogs({ logs: sorted, moduleFilter: 'Maintenance' });
  assert.equal(byMod.length, 1);
  assert.equal(byMod[0].id, 'a-new');

  const byDate = filterAuditLogs({ logs: sorted, fromDate: '12-06-2026', toDate: '15-06-2026' });
  assert.deepEqual(
    byDate.map((l) => l.id),
    ['a-new', 'm-mid']
  );

  const byQuery = filterAuditLogs({ logs: sorted, query: 'removed slip' });
  assert.equal(byQuery.length, 1);
  assert.equal(byQuery[0].id, 'm-mid');

  const kpis = computeAuditKpis(sorted);
  assert.deepEqual(kpis, { total: 3, creates: 1, updates: 1, deletesAndApprovals: 1 });
});
