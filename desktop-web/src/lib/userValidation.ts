import type { ConfigMasterRecord, EmployeeRecord, WorkspaceMember } from '../types/erp';
import {
  computeShiftMetrics,
  countGrantedPermissions,
  parsePermFlags,
  serializePermFlags,
  type ShiftMetrics,
} from '../data/userMasterCatalog';

export const HR_MASTER_TYPES = new Set(['USER_CATEGORY', 'DEPARTMENT', 'DESIGNATION', 'SHIFT']);

export interface UserValidationResult {
  normalized: Omit<EmployeeRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface HrConfigValidationResult {
  normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface PermissionDriftInfo {
  hasDrift: boolean;
  roleMismatch: boolean;
  activeMismatch: boolean;
  permsMismatch: boolean;
  summary: string;
  details: string[];
}

export interface ShiftWindowCheck {
  metrics: ShiftMetrics;
  hardError: string | null;
  softWarnings: string[];
  isValid: boolean;
}

const EMAIL_REGEX = /^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$/;
const ISO_DATE_REGEX = /^\d{4}-\d{2}-\d{2}$/;

export function isHrMasterType(masterType: string | undefined | null): boolean {
  return HR_MASTER_TYPES.has(String(masterType || '').trim().toUpperCase());
}

export function normalizePhoneDigits(raw: string | undefined | null): string {
  return String(raw || '').replace(/\D+/g, '');
}

export function isValidPhone(raw: string | undefined | null): boolean {
  const digits = normalizePhoneDigits(raw);
  return digits.length >= 10 && digits.length <= 15;
}

export function isValidEmail(raw: string | undefined | null): boolean {
  return EMAIL_REGEX.test(String(raw || '').trim());
}

export function isValidIsoDate(raw: string | undefined | null): boolean {
  const s = String(raw || '').trim();
  if (!ISO_DATE_REGEX.test(s)) return false;
  const [yStr, mStr, dStr] = s.split('-');
  const y = Number.parseInt(yStr, 10);
  const m = Number.parseInt(mStr, 10);
  const d = Number.parseInt(dStr, 10);
  if (y < 1950 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return false;
  const isLeap = (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0;
  const maxDay = m === 2 ? (isLeap ? 29 : 28) : [4, 6, 9, 11].includes(m) ? 30 : 31;
  return d <= maxDay;
}

export function nextEmpCode(existingCodes: string[], prefix = 'EMP', startAt = 1): string {
  const cleanPrefix = prefix.trim().toUpperCase();
  const escaped = cleanPrefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pattern = new RegExp(`^${escaped}-(\\d+)$`, 'i');
  let maxNum = startAt - 1;
  for (const c of existingCodes) {
    const m = pattern.exec(String(c || '').trim());
    if (!m) continue;
    const n = Number.parseInt(m[1], 10);
    if (Number.isFinite(n) && n > maxNum) maxNum = n;
  }
  return `${cleanPrefix}-${String(maxNum + 1).padStart(3, '0')}`;
}

export function nextHrConfigCode(masterType: string, existingCodes: string[]): string {
  const t = String(masterType || '').trim().toUpperCase();
  const prefix =
    t === 'USER_CATEGORY'
      ? 'CAT'
      : t === 'DEPARTMENT'
        ? 'DEPT'
        : t === 'DESIGNATION'
          ? 'DES'
          : t === 'SHIFT'
            ? 'SHIFT'
            : 'HR';
  const escaped = prefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pattern = new RegExp(`^${escaped}-(\\d+)$`, 'i');
  let maxNum = 0;
  for (const c of existingCodes) {
    const m = pattern.exec(String(c || '').trim());
    if (!m) continue;
    const n = Number.parseInt(m[1], 10);
    if (Number.isFinite(n) && n > maxNum) maxNum = n;
  }
  return `${prefix}-${String(maxNum + 1).padStart(2, '0')}`;
}

export function deterministicHrDefaultId(masterType: string, code: string): string {
  const normType = String(masterType || '').trim().toUpperCase();
  const cleanCode = String(code || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '');
  if (normType === 'USER_CATEGORY') return `usr_cat_${cleanCode.replace(/^cat_/, '')}`;
  if (normType === 'DEPARTMENT') return `usr_dept_${cleanCode.replace(/^dept_/, '')}`;
  if (normType === 'DESIGNATION') {
    const numPart = cleanCode.replace(/^des_/, '').replace(/^0+/, '') || '0';
    return `usr_des_${numPart}`;
  }
  if (normType === 'SHIFT') return `usr_shift_${cleanCode.replace(/^shift_/, '')}`;
  return `usr_cfg_${cleanCode}`;
}

export function findLinkedMember(
  emp: Pick<EmployeeRecord, 'linkedUid' | 'email'>,
  members: WorkspaceMember[]
): WorkspaceMember | null {
  const uid = String(emp.linkedUid || '').trim();
  if (uid) {
    const byUid = members.find((m) => m.uid === uid || m.id === uid);
    if (byUid) return byUid;
  }
  const email = String(emp.email || '').trim().toLowerCase();
  if (email) {
    const byEmail = members.find((m) => String(m.email || '').trim().toLowerCase() === email);
    if (byEmail) return byEmail;
  }
  return null;
}

export function findLinkedEmployee(
  member: Pick<WorkspaceMember, 'uid' | 'id' | 'email'>,
  employees: EmployeeRecord[]
): EmployeeRecord | null {
  const targetUid = String(member.uid || '').trim();
  const targetId = String(member.id || '').trim();
  const byUid = employees.find(
    (e) =>
      e.linkedUid &&
      ((targetUid && e.linkedUid === targetUid) || (targetId && e.linkedUid === targetId))
  );
  if (byUid) return byUid;
  const email = String(member.email || '').trim().toLowerCase();
  if (email) {
    const byEmail = employees.find((e) => String(e.email || '').trim().toLowerCase() === email);
    if (byEmail) return byEmail;
  }
  return null;
}

export function permissionFingerprint(perms?: Record<string, string> | null): string {
  if (!perms) return '';
  return Object.entries(perms)
    .filter(([k, v]) => !k.startsWith('_') && String(v || '').trim().length > 0)
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([k, v]) => `${k}=${serializePermFlags(parsePermFlags(v))}`)
    .join('|');
}

export function hasMeaningfulPermissions(perms?: Record<string, string> | null): boolean {
  if (!perms) return false;
  return Object.entries(perms).some(
    ([k, v]) => !k.startsWith('_') && parsePermFlags(v).size > 0
  );
}

export function evaluateSyncDrift(params: {
  emp: EmployeeRecord | null;
  member: WorkspaceMember | null;
  overrideEmpRole?: string;
  overrideEmpActive?: boolean;
  overrideEmpPerms?: Record<string, string>;
}): PermissionDriftInfo {
  const { emp, member, overrideEmpRole, overrideEmpActive, overrideEmpPerms } = params;
  if (!emp || !member) {
    return {
      hasDrift: false,
      roleMismatch: false,
      activeMismatch: false,
      permsMismatch: false,
      summary: '',
      details: [],
    };
  }
  const empRole = String(overrideEmpRole ?? emp.role ?? 'staff').trim().toLowerCase() || 'staff';
  const memRole = String(member.role || 'pending').trim().toLowerCase() || 'pending';
  const empActive = overrideEmpActive ?? emp.active !== false;
  const memActive = Boolean(member.active);
  const empPerms = overrideEmpPerms ?? emp.permissions ?? {};
  const memPerms = member.permissions ?? {};

  const roleMismatch = empRole !== memRole;
  const activeMismatch = empActive !== memActive;
  const empFp = permissionFingerprint(empPerms);
  const memFp = permissionFingerprint(memPerms);
  const permsMismatch =
    empFp !== memFp &&
    (empFp.length > 0 || memFp.length > 0 || empPerms['_mode'] !== memPerms['_mode']);

  const details: string[] = [];
  if (roleMismatch) {
    details.push(`Role differs: Employee=${empRole.toUpperCase()} vs Cloud=${memRole.toUpperCase()}`);
  }
  if (activeMismatch) {
    details.push(
      `Status differs: Employee=${empActive ? 'ACTIVE' : 'INACTIVE'} vs Cloud=${memActive ? 'ACTIVE' : 'INACTIVE'}`
    );
  }
  if (permsMismatch) {
    const ec = countGrantedPermissions(empPerms);
    const mc = countGrantedPermissions(memPerms);
    details.push(`Permissions differ: Employee (${ec.general}P/${ec.reports}R) vs Cloud (${mc.general}P/${mc.reports}R)`);
  }
  return {
    hasDrift: details.length > 0,
    roleMismatch,
    activeMismatch,
    permsMismatch,
    summary: details.join(' • '),
    details,
  };
}

function parseHHMM(raw: string): number | null {
  const m = String(raw || '').trim().match(/^(\d{1,2}):(\d{2})$/);
  if (!m) return null;
  const h = Number.parseInt(m[1], 10);
  const min = Number.parseInt(m[2], 10);
  if (h < 0 || h > 23 || min < 0 || min > 59) return null;
  return h * 60 + min;
}

export function validateShiftWindow(
  startTime: string,
  endTime: string,
  lunchStart: string,
  lunchEnd: string
): ShiftWindowCheck {
  const softWarnings: string[] = [];
  const s = parseHHMM(startTime);
  const e = parseHHMM(endTime);
  const lsRaw = String(lunchStart || '').trim();
  const leRaw = String(lunchEnd || '').trim();
  const metrics = computeShiftMetrics(startTime, endTime, lsRaw, leRaw);

  if (s === null || e === null) {
    return {
      metrics,
      hardError: metrics.error || 'Enter valid 24-hour Start and End times (HH:mm).',
      softWarnings,
      isValid: false,
    };
  }
  if (!lsRaw && !leRaw) {
    softWarnings.push('No lunch break configured (00:00).');
  } else if (!lsRaw || !leRaw) {
    return {
      metrics: { ...metrics, isValid: false },
      hardError: 'Enter both Lunch Start and Lunch End times, or leave both blank.',
      softWarnings,
      isValid: false,
    };
  } else {
    const ls = parseHHMM(lsRaw);
    const le = parseHHMM(leRaw);
    if (ls === null || le === null) {
      return {
        metrics: { ...metrics, isValid: false },
        hardError: 'Enter valid 24-hour Lunch Start and End times (HH:mm).',
        softWarnings,
        isValid: false,
      };
    }
    if (ls === le) {
      softWarnings.push('Lunch Start equals Lunch End (00:00 lunch duration).');
    } else {
      const offsetStart = (ls - s + 1440) % 1440;
      const offsetEnd = (le - s + 1440) % 1440;
      const lunchDur = (le - ls + 1440) % 1440;
      if (lunchDur >= metrics.shiftMinutes) {
        return {
          metrics: { ...metrics, isValid: false },
          hardError: 'Lunch duration must be shorter than total shift duration.',
          softWarnings,
          isValid: false,
        };
      }
      if (offsetStart >= metrics.shiftMinutes || offsetEnd > metrics.shiftMinutes || offsetEnd <= offsetStart) {
        return {
          metrics: { ...metrics, isValid: false },
          hardError: `Lunch break (${lsRaw}–${leRaw}) must fall inside shift window (${startTime}–${endTime}).`,
          softWarnings,
          isValid: false,
        };
      }
    }
  }
  if (!metrics.isValid) {
    return {
      metrics,
      hardError: metrics.error || 'Invalid shift configuration.',
      softWarnings,
      isValid: false,
    };
  }
  return { metrics, hardError: null, softWarnings, isValid: true };
}

export function validateAndNormalizeEmployee(params: {
  raw: Omit<EmployeeRecord, 'id' | 'memberUids' | 'createdBy'>;
  editingId?: string | null;
  existingEmployees: EmployeeRecord[];
  members?: WorkspaceMember[];
}): UserValidationResult {
  const { raw, editingId, existingEmployees, members = [] } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const selfId = String(editingId || '').trim();

  const cleanCode = String(raw.empCode || '').trim().toUpperCase();
  const cleanName = String(raw.name || '').trim();
  const cleanCat = String(raw.category || '').trim();
  const cleanDept = String(raw.department || '').trim();
  const cleanDesig = String(raw.designation || '').trim();
  const cleanShift = String(raw.shift || '').trim();
  const cleanPhone = String(raw.phone || '').trim();
  const cleanEmergency = String(raw.emergencyContact || '').trim();
  const cleanEmail = String(raw.email || '').trim().toLowerCase();
  const cleanJoinDate = String(raw.joiningDate || '').trim();
  const cleanGender = String(raw.gender || '').trim() || 'Male';
  const cleanAddress = String(raw.address || '').trim();
  const rawRole = String(raw.role || 'staff').trim().toLowerCase();
  const validRoles = ['admin', 'manager', 'staff', 'operator', 'qc', 'viewer', 'pending'];
  const normalizedRole = validRoles.includes(rawRole) ? rawRole : 'staff';

  if (!cleanCode) hardErrors.push('Emp. Code is required.');
  if (cleanName.length < 2) hardErrors.push('Employee Name is required (at least 2 characters).');
  if (!cleanDept) hardErrors.push('Department is required.');
  if (!cleanDesig) hardErrors.push('Designation is required.');
  if (!cleanPhone) {
    hardErrors.push('Phone No. (Login ID) is required.');
  } else if (!isValidPhone(cleanPhone)) {
    hardErrors.push('Phone No. must contain 10 to 15 digits.');
  }
  if (cleanEmergency && !isValidPhone(cleanEmergency)) {
    hardErrors.push('Emergency Contact must contain 10 to 15 digits.');
  }
  if (cleanEmail && !isValidEmail(cleanEmail)) {
    hardErrors.push('Email ID format is invalid.');
  }
  if (cleanJoinDate && !isValidIsoDate(cleanJoinDate)) {
    hardErrors.push('Joining Date must be a valid YYYY-MM-DD date.');
  }

  const others = existingEmployees.filter((e) => e.id !== selfId);
  if (cleanCode) {
    const dupCode = others.find((e) => String(e.empCode || '').trim().toUpperCase() === cleanCode);
    if (dupCode) {
      hardErrors.push(`Duplicate Emp. Code "${cleanCode}" is already used by ${dupCode.name}.`);
    }
  }
  if (cleanPhone && isValidPhone(cleanPhone)) {
    const digits = normalizePhoneDigits(cleanPhone);
    const canon = digits.length >= 10 ? digits.slice(-10) : digits;
    const dupPhone = others.find((e) => {
      const ed = normalizePhoneDigits(e.phone);
      return (ed.length >= 10 ? ed.slice(-10) : ed) === canon;
    });
    if (dupPhone) {
      hardErrors.push(`Duplicate Phone No. is already used by ${dupPhone.name} (${dupPhone.empCode}).`);
    }
  }
  if (cleanEmail && isValidEmail(cleanEmail)) {
    const dupEmail = others.find((e) => String(e.email || '').trim().toLowerCase() === cleanEmail);
    if (dupEmail) {
      hardErrors.push(`Duplicate Email ID "${cleanEmail}" is already assigned to ${dupEmail.name}.`);
    }
  }

  const resolvedLinkedUid =
    String(raw.linkedUid || '').trim() ||
    (cleanEmail
      ? members.find((m) => String(m.email || '').trim().toLowerCase() === cleanEmail)?.uid || ''
      : '');
  if (resolvedLinkedUid) {
    const dupUid = others.find((e) => String(e.linkedUid || '').trim() === resolvedLinkedUid);
    if (dupUid) {
      hardErrors.push(
        `This Google Cloud account is already linked to ${dupUid.name} (${dupUid.empCode}).`
      );
    }
  }

  if (!cleanCat) softWarnings.push('Emp Category is blank.');
  if (!cleanShift) softWarnings.push('Shift is blank.');
  if (!cleanEmergency) softWarnings.push('Emergency Contact is blank.');
  if (!cleanEmail) softWarnings.push('Email ID is blank (cannot match Google Sign-In automatically).');
  if (!cleanAddress) softWarnings.push('Address is blank.');
  if (!cleanJoinDate) softWarnings.push('Joining Date is blank.');
  if (!resolvedLinkedUid) softWarnings.push('Not linked to a Google Sign-In account yet.');

  return {
    normalized: {
      ...raw,
      empCode: cleanCode,
      name: cleanName,
      category: cleanCat,
      department: cleanDept,
      designation: cleanDesig,
      shift: cleanShift,
      phone: cleanPhone,
      emergencyContact: cleanEmergency,
      email: cleanEmail,
      joiningDate: cleanJoinDate,
      gender: cleanGender,
      address: cleanAddress,
      linkedUid: resolvedLinkedUid,
      role: normalizedRole,
      active: raw.active !== false,
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}

export function validateHrConfigMaster(params: {
  raw: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;
  editingId?: string | null;
  existingConfigs: ConfigMasterRecord[];
  lunchStart?: string;
  lunchEnd?: string;
}): HrConfigValidationResult {
  const { raw, editingId, existingConfigs, lunchStart, lunchEnd } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];
  const selfId = String(editingId || '').trim();
  const masterType = String(raw.masterType || '').trim().toUpperCase();
  const cleanName = String(raw.name || '').trim();
  const cleanCode = String(raw.code || '').trim().toUpperCase();
  const label =
    masterType === 'USER_CATEGORY'
      ? 'User Category'
      : masterType === 'DEPARTMENT'
        ? 'Department'
        : masterType === 'DESIGNATION'
          ? 'Designation'
          : masterType === 'SHIFT'
            ? 'Shift'
            : 'HR Master';

  if (cleanName.length < 2) hardErrors.push(`${label} Name is required (at least 2 characters).`);

  const sameType = existingConfigs.filter(
    (c) => c.id !== selfId && String(c.masterType || '').trim().toUpperCase() === masterType
  );
  if (cleanName) {
    const dupName = sameType.find((c) => c.name.trim().toLowerCase() === cleanName.toLowerCase());
    if (dupName) hardErrors.push(`Duplicate ${label}: "${dupName.name}" already exists.`);
  }
  if (cleanCode) {
    const dupCode = sameType.find((c) => String(c.code || '').trim().toUpperCase() === cleanCode);
    if (dupCode) hardErrors.push(`Duplicate code "${cleanCode}" is already used by "${dupCode.name}".`);
  }

  let normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'> = {
    ...raw,
    masterType,
    name: cleanName,
    code: cleanCode,
    status: raw.status || 'ACTIVE',
  };

  if (masterType === 'SHIFT') {
    const ls = String(lunchStart ?? raw.calcOn ?? '').trim();
    const le = String(lunchEnd ?? raw.amountEffect ?? '').trim();
    const check = validateShiftWindow(raw.entryType, raw.calcType, ls, le);
    if (check.hardError) hardErrors.push(check.hardError);
    softWarnings.push(...check.softWarnings);
    if (check.isValid) {
      normalized = {
        ...normalized,
        subtitle: check.metrics.shiftHourText,
        refCode: check.metrics.productionTimeText,
        ledgerName: check.metrics.lunchTimeText,
        numericA: check.metrics.shiftMinutes,
        numericB: check.metrics.lunchMinutes,
        numericC: check.metrics.productionMinutes,
        entryType: String(raw.entryType || '').trim(),
        calcType: String(raw.calcType || '').trim(),
        calcOn: ls,
        amountEffect: le,
        details:
          ls && le
            ? `${String(raw.entryType || '').trim()} to ${String(raw.calcType || '').trim()} (Lunch ${ls}-${le})`
            : `${String(raw.entryType || '').trim()} to ${String(raw.calcType || '').trim()} (No lunch break)`,
      };
    }
  } else if (masterType === 'USER_CATEGORY') {
    normalized = {
      ...normalized,
      details: `Overtime: ${raw.flagA ? 'Yes' : 'No'}`,
    };
  } else {
    const cleanRemark = String(raw.details || '').trim();
    normalized = { ...normalized, details: cleanRemark };
    if (!cleanRemark) softWarnings.push('Remark / description is blank.');
  }

  return {
    normalized,
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}
