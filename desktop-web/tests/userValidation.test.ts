import test from 'node:test';
import assert from 'node:assert/strict';
import {
  deterministicHrDefaultId,
  evaluateSyncDrift,
  hasMeaningfulPermissions,
  isHrMasterType,
  isValidEmail,
  isValidIsoDate,
  isValidPhone,
  nextEmpCode,
  nextHrConfigCode,
  validateAndNormalizeEmployee,
  validateHrConfigMaster,
  validateShiftWindow,
} from '../src/lib/userValidation';
import {
  buildRolePermissionPreset,
  collectionToModuleKey,
  countGrantedPermissions,
  effectiveAccessMode,
  GENERAL_PERMISSION_MODULES,
  REPORT_PERMISSION_MODULES,
  TOTAL_GENERAL_PAGES,
  TOTAL_REPORT_PAGES,
} from '../src/data/userMasterCatalog';
import type { ConfigMasterRecord, EmployeeRecord, WorkspaceMember } from '../src/types/erp';

function makeEmployee(overrides: Partial<EmployeeRecord> = {}): EmployeeRecord {
  return {
    id: 'emp_1',
    empCode: 'EMP-001',
    name: 'Ramesh Patel',
    category: 'Office Staff',
    department: 'Production',
    designation: 'Production Supervisor',
    shift: 'Day Shift',
    phone: '9876543210',
    emergencyContact: '9876543211',
    email: 'ramesh@gvpl.in',
    joiningDate: '2024-02-29',
    gender: 'Male',
    address: 'Rajkot, Gujarat',
    active: true,
    linkedUid: '',
    role: 'staff',
    permissions: {},
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeMember(overrides: Partial<WorkspaceMember> = {}): WorkspaceMember {
  return {
    id: 'uid_1',
    uid: 'uid_1',
    displayName: 'Ramesh Patel',
    email: 'ramesh@gvpl.in',
    empCode: 'EMP-001',
    department: 'Production',
    designation: 'Production Supervisor',
    role: 'staff',
    active: true,
    online: true,
    permissions: {},
    ...overrides,
  };
}

function makeHrConfig(overrides: Partial<ConfigMasterRecord> = {}): ConfigMasterRecord {
  return {
    id: 'cfg_1',
    masterType: 'SHIFT',
    code: 'SHIFT-01',
    name: 'Morning Shift',
    subtitle: '',
    status: 'ACTIVE',
    numericA: 0,
    numericB: 0,
    numericC: 0,
    flagA: false,
    refCode: '',
    ledgerName: '',
    entryType: '08:00',
    calcType: '20:00',
    calcOn: '13:00',
    amountEffect: '14:00',
    details: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('isHrMasterType recognizes all 4 HR config masters', () => {
  assert.equal(isHrMasterType('USER_CATEGORY'), true);
  assert.equal(isHrMasterType('department'), true);
  assert.equal(isHrMasterType('DESIGNATION'), true);
  assert.equal(isHrMasterType('shift'), true);
  assert.equal(isHrMasterType('HSN_MASTER'), false);
  assert.equal(isHrMasterType(''), false);
});

test('phone, email, and leap-year ISO date validation', () => {
  assert.equal(isValidPhone('+91 98765-43210'), true);
  assert.equal(isValidPhone('12345'), false);
  assert.equal(isValidPhone('1234567890123456'), false);

  assert.equal(isValidEmail('qc@gevalves.in'), true);
  assert.equal(isValidEmail('bad-email@'), false);
  assert.equal(isValidEmail('no-at.com'), false);

  assert.equal(isValidIsoDate('2024-02-29'), true);
  assert.equal(isValidIsoDate('2023-02-29'), false);
  assert.equal(isValidIsoDate('2025-13-01'), false);
  assert.equal(isValidIsoDate('29-02-2024'), false);
});

test('nextEmpCode and nextHrConfigCode handle gaps safely', () => {
  assert.equal(nextEmpCode([]), 'EMP-001');
  assert.equal(nextEmpCode(['EMP-001', 'EMP-005', 'EMP-003']), 'EMP-006');
  assert.equal(nextHrConfigCode('USER_CATEGORY', ['CAT-01', 'CAT-04']), 'CAT-05');
  assert.equal(nextHrConfigCode('DEPARTMENT', ['DEPT-02']), 'DEPT-03');
  assert.equal(nextHrConfigCode('DESIGNATION', ['DES-09', 'DES-17']), 'DES-18');
  assert.equal(nextHrConfigCode('SHIFT', []), 'SHIFT-01');
});

test('deterministicHrDefaultId mirrors Android catalog IDs', () => {
  assert.equal(deterministicHrDefaultId('USER_CATEGORY', 'CAT-OFFICE'), 'usr_cat_office');
  assert.equal(deterministicHrDefaultId('DEPARTMENT', 'DEPT-ADM'), 'usr_dept_adm');
  assert.equal(deterministicHrDefaultId('DESIGNATION', 'DES-01'), 'usr_des_1');
  assert.equal(deterministicHrDefaultId('DESIGNATION', 'DES-17'), 'usr_des_17');
  assert.equal(deterministicHrDefaultId('SHIFT', 'SHIFT-DAY'), 'usr_shift_day');
});

test('validateShiftWindow enforces 24h shift and lunch-inside-shift window', () => {
  const day = validateShiftWindow('08:00', '20:00', '13:00', '14:00');
  assert.equal(day.isValid, true);
  assert.equal(day.metrics.shiftHourText, '12:00');
  assert.equal(day.metrics.lunchTimeText, '01:00');
  assert.equal(day.metrics.productionTimeText, '11:00');

  const night = validateShiftWindow('20:00', '08:00', '01:00', '02:00');
  assert.equal(night.isValid, true);
  assert.equal(night.metrics.productionTimeText, '11:00');

  const noLunch = validateShiftWindow('09:00', '17:00', '', '');
  assert.equal(noLunch.isValid, true);
  assert.equal(noLunch.softWarnings.length, 1);

  const halfLunch = validateShiftWindow('09:00', '17:00', '13:00', '');
  assert.equal(halfLunch.isValid, false);
  assert.match(String(halfLunch.hardError), /both Lunch Start and Lunch End/i);

  const outsideLunch = validateShiftWindow('08:00', '16:00', '17:00', '18:00');
  assert.equal(outsideLunch.isValid, false);
  assert.match(String(outsideLunch.hardError), /must fall inside shift window/i);

  const tooLongLunch = validateShiftWindow('08:00', '10:00', '08:00', '10:30');
  assert.equal(tooLongLunch.isValid, false);
  assert.match(String(tooLongLunch.hardError), /shorter than total shift/i);
});

test('validateAndNormalizeEmployee validates formats, duplicates, self-edit, and soft blanks', () => {
  const existing = [
    makeEmployee({ id: 'emp_1', empCode: 'EMP-001', phone: '9876543210', email: 'ramesh@gvpl.in', linkedUid: 'uid_1' }),
  ];

  // Self edit ignores own duplicates
  const selfEdit = validateAndNormalizeEmployee({
    raw: makeEmployee({ empCode: 'emp-001', phone: '9876543210', email: 'RAMESH@GVPL.IN', linkedUid: 'uid_1' }),
    editingId: 'emp_1',
    existingEmployees: existing,
    members: [makeMember({ uid: 'uid_1', email: 'ramesh@gvpl.in' })],
  });
  assert.equal(selfEdit.isValid, true);
  assert.equal(selfEdit.normalized.empCode, 'EMP-001');
  assert.equal(selfEdit.normalized.email, 'ramesh@gvpl.in');

  // New employee duplicating code, phone, email, and linkedUid is blocked
  const dup = validateAndNormalizeEmployee({
    raw: makeEmployee({ id: '', empCode: 'EMP-001', phone: '+91 9876543210', email: 'ramesh@gvpl.in', linkedUid: 'uid_1' }),
    editingId: null,
    existingEmployees: existing,
  });
  assert.equal(dup.isValid, false);
  assert.ok(dup.hardErrors.some((e) => e.includes('Duplicate Emp. Code')));
  assert.ok(dup.hardErrors.some((e) => e.includes('Duplicate Phone No.')));
  assert.ok(dup.hardErrors.some((e) => e.includes('Duplicate Email ID')));
  assert.ok(dup.hardErrors.some((e) => e.includes('already linked')));

  // Bad format checks + optional blanks warnings
  const bad = validateAndNormalizeEmployee({
    raw: makeEmployee({
      empCode: 'EMP-002',
      phone: '123',
      emergencyContact: '999',
      email: 'not-an-email',
      joiningDate: '2023-02-29',
      category: '',
      shift: '',
      address: '',
    }),
    editingId: null,
    existingEmployees: existing,
  });
  assert.equal(bad.isValid, false);
  assert.ok(bad.hardErrors.some((e) => e.includes('Phone No. must contain')));
  assert.ok(bad.hardErrors.some((e) => e.includes('Emergency Contact must contain')));
  assert.ok(bad.hardErrors.some((e) => e.includes('Email ID format')));
  assert.ok(bad.hardErrors.some((e) => e.includes('Joining Date')));
  assert.ok(bad.softWarnings.some((w) => w.includes('Emp Category')));
  assert.ok(bad.softWarnings.some((w) => w.includes('Shift is blank')));
});

test('validateHrConfigMaster checks duplicates, shift window, and overtime details', () => {
  const existing = [
    makeHrConfig({ id: 's1', masterType: 'SHIFT', code: 'SHIFT-01', name: 'Day Shift' }),
  ];

  const dup = validateHrConfigMaster({
    raw: makeHrConfig({ code: 'SHIFT-01', name: 'day shift' }),
    editingId: null,
    existingConfigs: existing,
  });
  assert.equal(dup.isValid, false);
  assert.ok(dup.hardErrors.some((e) => e.includes('Duplicate Shift')));
  assert.ok(dup.hardErrors.some((e) => e.includes('Duplicate code')));

  const badShift = validateHrConfigMaster({
    raw: makeHrConfig({ code: 'SHIFT-02', name: 'Late Shift', entryType: '08:00', calcType: '16:00', calcOn: '18:00', amountEffect: '19:00' }),
    editingId: null,
    existingConfigs: existing,
  });
  assert.equal(badShift.isValid, false);
  assert.ok(badShift.hardErrors.some((e) => e.includes('inside shift window')));

  const cat = validateHrConfigMaster({
    raw: makeHrConfig({ masterType: 'USER_CATEGORY', code: 'CAT-01', name: 'Worker', flagA: true }),
    editingId: null,
    existingConfigs: existing,
  });
  assert.equal(cat.isValid, true);
  assert.equal(cat.normalized.details, 'Overtime: Yes');
});

test('evaluateSyncDrift detects role, status, and permission differences cleanly', () => {
  const basePerms = { 'gen:quality:inward_qc': 'R', _granular: '1', _mode: 'READ_ONLY' };
  const emp = makeEmployee({ role: 'staff', active: true, permissions: basePerms });
  const mem = makeMember({ role: 'staff', active: true, permissions: basePerms });

  assert.equal(evaluateSyncDrift({ emp, member: null }).hasDrift, false);
  assert.equal(evaluateSyncDrift({ emp: null, member: mem }).hasDrift, false);
  assert.equal(evaluateSyncDrift({ emp, member: mem }).hasDrift, false);

  const drifted = evaluateSyncDrift({
    emp,
    member: makeMember({ role: 'qc', active: false, permissions: { 'gen:quality:inward_qc': 'RWMD', _granular: '1', _mode: 'CUSTOM' } }),
  });
  assert.equal(drifted.hasDrift, true);
  assert.equal(drifted.roleMismatch, true);
  assert.equal(drifted.activeMismatch, true);
  assert.equal(drifted.permsMismatch, true);
});

test('permission catalog parity matches Android (77 General, 30 Reports, aligned presets)', () => {
  assert.equal(TOTAL_GENERAL_PAGES, 77);
  assert.equal(TOTAL_REPORT_PAGES, 30);

  const qualityMod = GENERAL_PERMISSION_MODULES.find((m) => m.id === 'quality');
  assert.ok(qualityMod?.pages.some((p) => p.key === 'gen:quality:ibr'));
  assert.ok(REPORT_PERMISSION_MODULES.some((m) => m.id === 'accounts' && m.reports.some((r) => r.key === 'rpt:accounts:gst_aging_register')));
  assert.ok(REPORT_PERMISSION_MODULES.some((m) => m.id === 'npd' && m.reports.some((r) => r.key === 'rpt:npd:feasibility_pipeline')));
  assert.ok(REPORT_PERMISSION_MODULES.some((m) => m.id === 'sales' && m.reports.some((r) => r.key === 'rpt:sales:dispatch_pod_register')));

  const cleared = buildRolePermissionPreset('clear');
  assert.equal(cleared._mode, 'NONE');
  assert.equal(cleared._granular, '1');
  assert.equal(effectiveAccessMode(cleared, 'staff'), 'NO ACCESS');
  assert.equal(hasMeaningfulPermissions(cleared), false);

  const staff = buildRolePermissionPreset('staff');
  assert.equal(staff['gen:npd:npd_enquiry'], undefined);
  assert.equal(staff['gen:maintenance:machine_breakdown'], undefined);
  assert.equal(countGrantedPermissions(staff).general > 0, true);
  assert.equal(hasMeaningfulPermissions(staff), true);

  const qc = buildRolePermissionPreset('qc');
  assert.equal(qc['gen:quality:ibr'], 'RWMD');
  assert.equal(qc['gen:npd:npd_enquiry'], undefined);

  const operator = buildRolePermissionPreset('operator');
  assert.equal(operator['gen:production:production_log'], 'RW');
  assert.equal(operator['gen:maintenance:machine_breakdown'], 'RW');
  assert.equal(operator['gen:npd:npd_enquiry'], undefined);
});

test('collectionToModuleKey maps gate_and_audit_records to Store and tooling_assets to Production', () => {
  assert.equal(collectionToModuleKey('gate_and_audit_records'), 'Store');
  assert.equal(collectionToModuleKey('tooling_assets'), 'Production');
});

