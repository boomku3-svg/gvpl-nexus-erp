import type {
  AuditLogRecord,
  ConfigMasterRecord,
  EmployeeRecord,
  MachineDowntimeRecord,
  PayrollRecord,
  ShiftAttendanceRecord,
} from '../types/erp';
import { parseFlexibleDate, formatDateToDmy, dmyToIso, effectiveRecordType } from './maintenanceHelpers';
import { formatMinutesHHMM, parseTimeToMinutes } from '../data/userMasterCatalog';

export interface ShiftScheduleInfo {
  shiftName: string;
  startTime: string;
  endTime: string;
  lunchStart: string;
  lunchEnd: string;
  shiftMinutes: number;
  lunchMinutes: number;
  productionMinutes: number;
}

export interface AttendanceHoursResult {
  valid: boolean;
  workedMinutes: number;
  workedHours: number;
  suggestedOtHours: number;
  error?: string;
}

export interface AttendanceValidationResult {
  valid: boolean;
  errors: string[];
}

export interface BulkRosterRow {
  empCode: string;
  employeeName: string;
  department: string;
  assignedShift: string;
  status: ShiftAttendanceRecord['status'];
  checkInTime: string;
  checkOutTime: string;
  overtimeHours: number;
  machineName: string;
  remark: string;
  selected: boolean;
  alreadyLogged: boolean;
}

export interface AuditKpiSummary {
  total: number;
  creates: number;
  updates: number;
  deletesAndApprovals: number;
}

function norm(v?: string | null): string {
  return String(v || '').trim().toLowerCase();
}

export function normalizeErpDateToIso(raw?: string | null): string {
  const parsed = parseFlexibleDate(raw || '');
  if (!parsed) return '';
  return dmyToIso(formatDateToDmy(parsed));
}

export function normalizeErpDateToDmy(raw?: string | null): string {
  const parsed = parseFlexibleDate(raw || '');
  if (!parsed) return '';
  return formatDateToDmy(parsed);
}

export function resolveShiftSchedule(
  shiftName: string,
  configMasters: ConfigMasterRecord[]
): ShiftScheduleInfo {
  const cleanName = shiftName.trim();
  const matched = configMasters.find(
    (c) =>
      c.masterType === 'SHIFT' &&
      c.status !== 'INACTIVE' &&
      norm(c.name) === norm(cleanName)
  );
  if (matched) {
    const start = matched.entryType?.trim() || '08:00';
    const end = matched.calcType?.trim() || '17:00';
    const lunchStart = matched.calcOn?.trim() || '';
    const lunchEnd = matched.amountEffect?.trim() || '';
    const sMin = parseTimeToMinutes(start);
    const eMin = parseTimeToMinutes(end);
    const lsMin = lunchStart ? parseTimeToMinutes(lunchStart) : null;
    const leMin = lunchEnd ? parseTimeToMinutes(lunchEnd) : null;

    const shiftMinutes =
      Number(matched.numericA || 0) > 0
        ? Math.round(Number(matched.numericA))
        : sMin !== null && eMin !== null
          ? (eMin - sMin + 1440) % 1440 || 1440
          : 540;
    const lunchMinutes =
      Number(matched.numericB || 0) > 0
        ? Math.round(Number(matched.numericB))
        : lsMin !== null && leMin !== null && lsMin !== leMin
          ? (leMin - lsMin + 1440) % 1440
          : 0;
    const productionMinutes =
      Number(matched.numericC || 0) > 0
        ? Math.round(Number(matched.numericC))
        : Math.max(60, shiftMinutes - lunchMinutes);

    return {
      shiftName: matched.name,
      startTime: start,
      endTime: end,
      lunchStart,
      lunchEnd,
      shiftMinutes,
      lunchMinutes,
      productionMinutes,
    };
  }

  const isNight = /night|shift\s*c|shift\s*b/i.test(cleanName);
  const startTime = isNight ? '20:00' : '08:00';
  const endTime = isNight ? '08:00' : '17:00';
  const lunchStart = isNight ? '01:00' : '13:00';
  const lunchEnd = isNight ? '01:45' : '13:45';
  const shiftMinutes = isNight ? 720 : 540;
  const lunchMinutes = 45;
  return {
    shiftName: cleanName || 'Day Shift',
    startTime,
    endTime,
    lunchStart,
    lunchEnd,
    shiftMinutes,
    lunchMinutes,
    productionMinutes: shiftMinutes - lunchMinutes,
  };
}

function intervalContainsLunch(inMin: number, workedMins: number, lunchStartMin: number, lunchDurMin: number): boolean {
  if (lunchDurMin <= 0 || workedMins <= lunchDurMin + 60) return false;
  const shiftedLunch = (lunchStartMin - inMin + 1440) % 1440;
  return shiftedLunch > 0 && shiftedLunch + lunchDurMin <= workedMins;
}

export function computeAttendanceHours(params: {
  checkInTime: string;
  checkOutTime: string;
  shiftName: string;
  status: string;
  configMasters: ConfigMasterRecord[];
}): AttendanceHoursResult {
  const { checkInTime, checkOutTime, shiftName, status, configMasters } = params;
  const statusUpper = status.trim().toUpperCase();
  if (statusUpper === 'ABSENT') {
    return { valid: true, workedMinutes: 0, workedHours: 0, suggestedOtHours: 0 };
  }

  const inMin = parseTimeToMinutes(checkInTime);
  const outMin = parseTimeToMinutes(checkOutTime);
  if (inMin === null || outMin === null) {
    return {
      valid: false,
      workedMinutes: 0,
      workedHours: 0,
      suggestedOtHours: 0,
      error: 'Enter valid 24-hour Check-In and Check-Out times (HH:mm).',
    };
  }
  if (inMin === outMin) {
    return {
      valid: false,
      workedMinutes: 0,
      workedHours: 0,
      suggestedOtHours: 0,
      error: 'Check-Out time must differ from Check-In time for non-absent attendance.',
    };
  }

  const grossMins = (outMin - inMin + 1440) % 1440;
  const schedule = resolveShiftSchedule(shiftName, configMasters);
  const lsMin = schedule.lunchStart ? parseTimeToMinutes(schedule.lunchStart) : null;
  const lunchDed =
    statusUpper !== 'HALF_DAY' &&
    lsMin !== null &&
    schedule.lunchMinutes > 0 &&
    intervalContainsLunch(inMin, grossMins, lsMin, schedule.lunchMinutes)
      ? schedule.lunchMinutes
      : 0;

  const netMins = Math.max(0, grossMins - lunchDed);
  const workedHours = Math.round((netMins / 60) * 100) / 100;

  let suggestedOtHours = 0;
  if (statusUpper !== 'HALF_DAY' && netMins > schedule.productionMinutes) {
    suggestedOtHours = Math.round(((netMins - schedule.productionMinutes) / 60) * 100) / 100;
  }

  return {
    valid: true,
    workedMinutes: netMins,
    workedHours,
    suggestedOtHours,
  };
}

export function validateShiftAttendance(params: {
  record: Pick<
    ShiftAttendanceRecord,
    'id' | 'attendanceDate' | 'empCode' | 'employeeName' | 'shift' | 'checkInTime' | 'checkOutTime' | 'overtimeHours' | 'status'
  >;
  existingRecords: ShiftAttendanceRecord[];
  editingId?: string | null;
  configMasters?: ConfigMasterRecord[];
}): AttendanceValidationResult {
  const { record, existingRecords, editingId, configMasters = [] } = params;
  const errors: string[] = [];
  const empName = (record.employeeName || '').trim();
  const empCode = (record.empCode || '').trim();
  const dateIso = normalizeErpDateToIso(record.attendanceDate);
  const shift = (record.shift || '').trim();
  const statusUpper = (record.status || '').trim().toUpperCase();
  const ot = Number(record.overtimeHours || 0);
  const editKey = (editingId ?? record.id ?? '').trim();

  if (!empName) {
    errors.push('Employee name is required.');
  }
  if (!dateIso) {
    errors.push('Valid Attendance Date is required (dd-MM-yyyy or yyyy-MM-dd).');
  }
  if (!shift) {
    errors.push('Shift is required.');
  }
  if (!Number.isFinite(ot) || ot < 0) {
    errors.push('Overtime hours cannot be negative.');
  } else if (ot > 16) {
    errors.push('Overtime hours cannot exceed 16 hours in a single shift.');
  }

  if (statusUpper === 'ABSENT') {
    if (ot > 0) {
      errors.push('Absent employees cannot have Overtime hours.');
    }
  } else {
    const hrs = computeAttendanceHours({
      checkInTime: record.checkInTime || '',
      checkOutTime: record.checkOutTime || '',
      shiftName: shift,
      status: statusUpper,
      configMasters,
    });
    if (!hrs.valid && hrs.error) {
      errors.push(hrs.error);
    }
  }

  if (empName && dateIso && shift) {
    const dup = existingRecords.find((existing) => {
      if (existing.id === editKey) return false;
      if (normalizeErpDateToIso(existing.attendanceDate) !== dateIso) return false;
      if (norm(existing.shift) !== norm(shift)) return false;
      const sameCode = Boolean(empCode) && Boolean(existing.empCode?.trim()) && norm(existing.empCode) === norm(empCode);
      const sameName = norm(existing.employeeName) === norm(empName);
      return sameCode || sameName;
    });
    if (dup) {
      errors.push(
        `Attendance already logged for ${empName} on ${formatDateToDmy(parseFlexibleDate(dateIso)!) || dateIso} (${shift}). Edit the existing entry instead.`
      );
    }
  }

  return { valid: errors.length === 0, errors };
}

export function buildBulkRosterRows(params: {
  attendanceDate: string;
  shiftName: string;
  departmentFilter?: string;
  employees: EmployeeRecord[];
  existingAttendance: ShiftAttendanceRecord[];
  configMasters: ConfigMasterRecord[];
}): BulkRosterRow[] {
  const {
    attendanceDate,
    shiftName,
    departmentFilter = 'ALL',
    employees,
    existingAttendance,
    configMasters,
  } = params;
  const targetIso = normalizeErpDateToIso(attendanceDate);
  const schedule = resolveShiftSchedule(shiftName, configMasters);
  const deptKey = norm(departmentFilter);

  return employees
    .filter((e) => e.active)
    .filter((e) => !deptKey || deptKey === 'all' || norm(e.department) === deptKey)
    .sort((a, b) => a.name.localeCompare(b.name))
    .map((emp) => {
      const alreadyLogged = existingAttendance.some((ex) => {
        if (normalizeErpDateToIso(ex.attendanceDate) !== targetIso) return false;
        if (norm(ex.shift) !== norm(shiftName)) return false;
        const sameCode = Boolean(emp.empCode?.trim()) && Boolean(ex.empCode?.trim()) && norm(emp.empCode) === norm(ex.empCode);
        return sameCode || norm(ex.employeeName) === norm(emp.name);
      });
      const empShift = (emp.shift || '').trim();
      const matchesShift = !empShift || norm(empShift) === norm(shiftName);
      return {
        empCode: emp.empCode || '',
        employeeName: emp.name,
        department: emp.department || 'Production',
        assignedShift: empShift || shiftName,
        status: 'PRESENT',
        checkInTime: schedule.startTime,
        checkOutTime: schedule.endTime,
        overtimeHours: 0,
        machineName: '',
        remark: '',
        selected: !alreadyLogged && matchesShift,
        alreadyLogged,
      };
    });
}

export function filterBreakdownsOnly(records: MachineDowntimeRecord[]): MachineDowntimeRecord[] {
  return records.filter((r) => effectiveRecordType(r) === 'BREAKDOWN');
}

export function nextPayrollDocNo(
  prefix: 'SAL' | 'UPD' | 'LV' | 'HOL',
  monthKey: string,
  existingRecords: PayrollRecord[]
): string {
  const head = `${prefix}/${monthKey}/`;
  let maxSeq = 0;
  existingRecords.forEach((rec) => {
    if ((rec.docNo || '').toUpperCase().startsWith(head.toUpperCase())) {
      const tail = rec.docNo.slice(head.length);
      const n = parseInt(tail, 10);
      if (Number.isFinite(n) && n > maxSeq) maxSeq = n;
    }
  });
  return `${head}${String(maxSeq + 1).padStart(3, '0')}`;
}

export function parseAuditLogTimestampMs(log: Pick<AuditLogRecord, 'logTime'> & { createdAt?: unknown }): number {
  const raw = String(log.logTime || '').trim();
  const dmyTime = raw.match(/^(\d{2})[-/](\d{2})[-/](\d{4})(?:\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*(AM|PM))?)?/i);
  if (dmyTime) {
    const day = Number(dmyTime[1]);
    const mon = Number(dmyTime[2]);
    const yr = Number(dmyTime[3]);
    let hr = Number(dmyTime[4] || 0);
    const min = Number(dmyTime[5] || 0);
    const sec = Number(dmyTime[6] || 0);
    const ap = (dmyTime[7] || '').toUpperCase();
    if (ap === 'PM' && hr < 12) hr += 12;
    if (ap === 'AM' && hr === 12) hr = 0;
    const ms = new Date(yr, mon - 1, day, hr, min, sec).getTime();
    if (!Number.isNaN(ms)) return ms;
  }
  const isoTime = raw.match(/^(\d{4})-(\d{2})-(\d{2})(?:[T\s](\d{1,2}):(\d{2})(?::(\d{2}))?)?/);
  if (isoTime) {
    const yr = Number(isoTime[1]);
    const mon = Number(isoTime[2]);
    const day = Number(isoTime[3]);
    const hr = Number(isoTime[4] || 0);
    const min = Number(isoTime[5] || 0);
    const sec = Number(isoTime[6] || 0);
    const ms = new Date(yr, mon - 1, day, hr, min, sec).getTime();
    if (!Number.isNaN(ms)) return ms;
  }
  const createdAt = log.createdAt as { toMillis?: () => number; seconds?: number } | undefined;
  if (createdAt && typeof createdAt.toMillis === 'function') return createdAt.toMillis();
  if (createdAt && typeof createdAt.seconds === 'number') return createdAt.seconds * 1000;
  return 0;
}

export function sortAuditLogsNewestFirst(logs: AuditLogRecord[]): AuditLogRecord[] {
  return [...logs].sort((a, b) => parseAuditLogTimestampMs(b) - parseAuditLogTimestampMs(a));
}

export function filterAuditLogs(params: {
  logs: AuditLogRecord[];
  query?: string;
  moduleFilter?: string;
  actionFilter?: string;
  actorFilter?: string;
  fromDate?: string;
  toDate?: string;
}): AuditLogRecord[] {
  const {
    logs,
    query = '',
    moduleFilter = 'ALL',
    actionFilter = 'ALL',
    actorFilter = 'ALL',
    fromDate = '',
    toDate = '',
  } = params;
  const q = norm(query);
  const modKey = norm(moduleFilter);
  const actKey = norm(actionFilter);
  const usrKey = norm(actorFilter);
  const fromIso = fromDate ? normalizeErpDateToIso(fromDate) : '';
  const toIso = toDate ? normalizeErpDateToIso(toDate) : '';

  return logs.filter((log) => {
    if (modKey && modKey !== 'all' && norm(log.module) !== modKey) return false;
    if (actKey && actKey !== 'all' && norm(log.action) !== actKey) return false;
    if (usrKey && usrKey !== 'all') {
      const actorDisplay = norm(log.actorName || log.actorEmail);
      if (actorDisplay !== usrKey && norm(log.actorEmail) !== usrKey) return false;
    }
    if (fromIso || toIso) {
      const logIso = normalizeErpDateToIso(log.logTime);
      if (!logIso) return false;
      if (fromIso && logIso < fromIso) return false;
      if (toIso && logIso > toIso) return false;
    }
    if (q) {
      const hay = `${log.logTime} ${log.actorName} ${log.actorEmail} ${log.module} ${log.action} ${log.docRef} ${log.summary}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });
}

export function computeAuditKpis(logs: AuditLogRecord[]): AuditKpiSummary {
  let creates = 0;
  let updates = 0;
  let deletesAndApprovals = 0;
  logs.forEach((l) => {
    const act = (l.action || '').trim().toUpperCase();
    if (act === 'CREATE') creates++;
    else if (act === 'UPDATE' || act === 'SETTINGS') updates++;
    else if (['DELETE', 'CANCEL', 'APPROVE', 'REJECT', 'REOPEN', 'PURGE'].includes(act)) deletesAndApprovals++;
  });
  return {
    total: logs.length,
    creates,
    updates,
    deletesAndApprovals,
  };
}

export function formatShiftLabelWithHours(shiftName: string, configMasters: ConfigMasterRecord[]): string {
  const sched = resolveShiftSchedule(shiftName, configMasters);
  return `${sched.shiftName} (${sched.startTime}-${sched.endTime}, Net ${formatMinutesHHMM(sched.productionMinutes)})`;
}
