import type { ConfigMasterRecord, ItemRecord, MachineDowntimeRecord } from '../types/erp';

export const MAINTENANCE_FREQUENCIES = [
  'Daily',
  'Weekly',
  'Monthly',
  'Quarterly',
  'Half Yearly',
  'Yearly',
] as const;

export const BREAKDOWN_CATEGORIES: MachineDowntimeRecord['category'][] = [
  'MECHANICAL',
  'ELECTRICAL',
  'TOOLING',
  'POWER',
  'PREVENTIVE',
];

export const DEFAULT_IDLE_REASONS = [
  'Spindle Bearing / Noise',
  'Hydraulic Pressure Drop',
  'Tool Turret / Chuck Jam',
  'Power / Drive Fault',
  'Coolant Pump Failure',
  'CNC Controller Alarm',
  'Lubrication System Fault',
];

export type PmDueStatus = 'OVERDUE' | 'DUE_TODAY' | 'UPCOMING';

export interface MaintenanceSpareItem {
  itemName: string;
  itemCode?: string;
  qty: number;
  uom: string;
  source: 'STORE_ISSUE' | 'PURCHASE_INDENT' | 'EXISTING';
  unitCost?: number;
  synced?: boolean;
  syncedDocNo?: string;
}

export interface ComputedDuePmRow {
  id: string;
  existingRecordId: string;
  existingLogNo: string;
  machineName: string;
  machineCode: string;
  activityName: string;
  frequency: string;
  lastMaintenanceDate: string;
  dueDate: string;
  scheduleDate: string;
  workflowStage: string;
  assignedTo: string;
  remark: string;
  isOverdue: boolean;
  isDueToday: boolean;
  dueStatus: PmDueStatus;
}

export interface MachineReportSummary {
  id: string;
  machineCode: string;
  machineName: string;
  processStage: string;
  pmRequired: boolean;
  openBreakdowns: number;
  totalBreakdowns: number;
  totalDowntimeMinutes: number;
  completedPmCount: number;
  duePmCount: number;
  nextDueDate: string;
}

export function effectiveRecordType(r: MachineDowntimeRecord): 'BREAKDOWN' | 'PM_PLAN' {
  const raw = (r.recordType || '').trim().toUpperCase();
  if (raw === 'PM_PLAN' || raw === 'BREAKDOWN') return raw;
  if (r.activityName || r.workflowStage) return 'PM_PLAN';
  return 'BREAKDOWN';
}

export function effectiveWorkflowStage(
  r: MachineDowntimeRecord
): 'DUE' | 'PLANNED' | 'PLAN_REQUEST' | 'HANDOVER' | 'ACCEPTANCE' | 'COMPLETED' {
  const raw = (r.workflowStage || '').trim().toUpperCase();
  if (
    raw === 'DUE' ||
    raw === 'PLANNED' ||
    raw === 'PLAN_REQUEST' ||
    raw === 'HANDOVER' ||
    raw === 'ACCEPTANCE' ||
    raw === 'COMPLETED'
  ) {
    return raw;
  }
  if (r.status === 'RESOLVED') return 'COMPLETED';
  return r.scheduleDate ? 'PLANNED' : 'DUE';
}

export function parseActivityFrequencies(act: ConfigMasterRecord): string[] {
  const raw = act.subtitle || act.category || '';
  const list = raw
    .split(/[,|/]/)
    .map((s) => s.trim())
    .filter(Boolean);
  return list.length ? Array.from(new Set(list)) : ['Monthly'];
}

export function parseMaintenanceSpares(raw?: string): MaintenanceSpareItem[] {
  if (!raw || !raw.trim()) return [];
  try {
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .map((x) => {
        const unitCostRaw = Number(x?.unitCost ?? x?.rate ?? 0);
        const qtyRaw = Number(x?.qty);
        const syncedDocNo = String(x?.syncedDocNo || '').trim();
        return {
          itemName: String(x?.itemName || '').trim(),
          itemCode: String(x?.itemCode || '').trim(),
          qty: Number.isFinite(qtyRaw) && qtyRaw > 0 ? qtyRaw : 1,
          uom: String(x?.uom || 'NOS').trim() || 'NOS',
          source: (['STORE_ISSUE', 'PURCHASE_INDENT', 'EXISTING'].includes(String(x?.source))
            ? x.source
            : 'STORE_ISSUE') as MaintenanceSpareItem['source'],
          unitCost: Number.isFinite(unitCostRaw) && unitCostRaw >= 0 ? unitCostRaw : 0,
          synced: Boolean(x?.synced) || syncedDocNo.length > 0,
          syncedDocNo,
        };
      })
      .filter((x) => Boolean(x.itemName));
  } catch {
    return [];
  }
}

export function serializeMaintenanceSpares(spares: MaintenanceSpareItem[]): string {
  const clean = spares
    .filter((s) => s.itemName.trim().length > 0)
    .map((s) => ({
      itemName: s.itemName.trim(),
      itemCode: (s.itemCode || '').trim(),
      qty: s.qty,
      uom: (s.uom || 'NOS').trim() || 'NOS',
      source: s.source,
      ...(Number(s.unitCost || 0) > 0 ? { unitCost: Number(s.unitCost) } : {}),
      ...(s.synced || s.syncedDocNo ? { synced: true } : {}),
      ...(s.syncedDocNo ? { syncedDocNo: s.syncedDocNo.trim() } : {}),
    }));
  if (!clean.length) return '';
  return JSON.stringify(clean).slice(0, 7900);
}

export function computeSparesTotalCost(
  spares: MaintenanceSpareItem[],
  items: Pick<ItemRecord, 'itemName' | 'price'>[]
): number {
  let total = 0;
  for (const sp of spares) {
    const qty = Number(sp.qty || 0);
    if (!Number.isFinite(qty) || qty <= 0) continue;
    const explicitCost = Number(sp.unitCost || 0);
    const rate =
      Number.isFinite(explicitCost) && explicitCost > 0
        ? explicitCost
        : Number(
            items.find((i) => i.itemName.trim().toLowerCase() === sp.itemName.trim().toLowerCase())?.price || 0
          );
    if (Number.isFinite(rate) && rate > 0) {
      total += qty * rate;
    }
  }
  return Math.round(total * 100) / 100;
}

export function todayDmy(): string {
  const d = new Date();
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  return `${dd}-${mm}-${d.getFullYear()}`;
}

export function nowDisplayDateTime(): string {
  const d = new Date();
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const yyyy = d.getFullYear();
  let hours = d.getHours();
  const ampm = hours >= 12 ? 'PM' : 'AM';
  hours = hours % 12 || 12;
  const hh = String(hours).padStart(2, '0');
  const min = String(d.getMinutes()).padStart(2, '0');
  const sec = String(d.getSeconds()).padStart(2, '0');
  return `${dd}-${mm}-${yyyy} ${hh}:${min}:${sec} ${ampm}`;
}

function buildStrictLocalDate(year: number, month: number, day: number): Date | null {
  if (year < 1970 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) return null;
  const dt = new Date(year, month - 1, day);
  if (dt.getFullYear() !== year || dt.getMonth() !== month - 1 || dt.getDate() !== day) return null;
  return dt;
}

export function parseFlexibleDate(raw?: string): Date | null {
  if (!raw || !raw.trim()) return null;
  const token = raw.trim().split(' ')[0];
  const dmy = token.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (dmy) {
    return buildStrictLocalDate(Number(dmy[3]), Number(dmy[2]), Number(dmy[1]));
  }
  const iso = token.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (iso) {
    return buildStrictLocalDate(Number(iso[1]), Number(iso[2]), Number(iso[3]));
  }
  return null;
}

export function formatDateToDmy(d: Date): string {
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  return `${dd}-${mm}-${d.getFullYear()}`;
}

export function isoToDmy(iso: string): string {
  const parsed = parseFlexibleDate(iso);
  return parsed ? formatDateToDmy(parsed) : iso;
}

export function dmyToIso(dmy: string): string {
  const parsed = parseFlexibleDate(dmy);
  if (!parsed) return '';
  const mm = String(parsed.getMonth() + 1).padStart(2, '0');
  const dd = String(parsed.getDate()).padStart(2, '0');
  return `${parsed.getFullYear()}-${mm}-${dd}`;
}

export function computeNextDueDate(lastDateStr: string, frequency: string): string {
  const base = parseFlexibleDate(lastDateStr) || new Date();
  const next = new Date(base.getTime());
  const f = (frequency || '').trim().toLowerCase();
  if (f === 'daily') next.setDate(next.getDate() + 1);
  else if (f === 'weekly') next.setDate(next.getDate() + 7);
  else if (f === 'monthly') next.setMonth(next.getMonth() + 1);
  else if (f === 'quarterly') next.setMonth(next.getMonth() + 3);
  else if (f === 'half yearly' || f === 'half-yearly') next.setMonth(next.getMonth() + 6);
  else if (f === 'yearly' || f === 'annual') next.setFullYear(next.getFullYear() + 1);
  else next.setMonth(next.getMonth() + 1);
  return formatDateToDmy(next);
}

export function getPmDueStatus(dueDateStr: string, referenceDate?: Date): PmDueStatus {
  const due = parseFlexibleDate(dueDateStr);
  if (!due) return 'UPCOMING';
  const today = referenceDate ? new Date(referenceDate.getTime()) : new Date();
  today.setHours(0, 0, 0, 0);
  if (due.getTime() < today.getTime()) return 'OVERDUE';
  if (due.getTime() === today.getTime()) return 'DUE_TODAY';
  return 'UPCOMING';
}

export function isDateOverdue(dueDateStr: string, referenceDate?: Date): boolean {
  return getPmDueStatus(dueDateStr, referenceDate) === 'OVERDUE';
}

export function isDateDueToday(dueDateStr: string, referenceDate?: Date): boolean {
  return getPmDueStatus(dueDateStr, referenceDate) === 'DUE_TODAY';
}

export interface ParsedMaintenanceTimestamp {
  epochMs: number;
  hasDate: boolean;
}

export function parseMaintenanceDateTime(raw?: string): ParsedMaintenanceTimestamp | null {
  const trimmed = (raw || '').trim();
  if (!trimmed) return null;

  // dd-MM-yyyy hh:mm(:ss)? AM/PM or dd/MM/yyyy HH:mm(:ss)?
  const dmyFull = trimmed.match(
    /^(\d{2})[-/](\d{2})[-/](\d{4})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*(AM|PM))?$/i
  );
  if (dmyFull) {
    const day = Number(dmyFull[1]);
    const month = Number(dmyFull[2]);
    const year = Number(dmyFull[3]);
    const dt = buildStrictLocalDate(year, month, day);
    if (!dt) return null;
    let hr = Number(dmyFull[4]);
    const min = Number(dmyFull[5]);
    const sec = Number(dmyFull[6] || 0);
    const ap = (dmyFull[7] || '').toUpperCase();
    if (min < 0 || min > 59 || sec < 0 || sec > 59) return null;
    if (ap) {
      if (hr < 1 || hr > 12) return null;
      if (ap === 'PM' && hr < 12) hr += 12;
      if (ap === 'AM' && hr === 12) hr = 0;
    } else if (hr < 0 || hr > 23) {
      return null;
    }
    return {
      epochMs: new Date(year, month - 1, day, hr, min, sec).getTime(),
      hasDate: true,
    };
  }

  // yyyy-MM-dd HH:mm(:ss)? or yyyy-MM-ddTHH:mm(:ss)?
  const isoFull = trimmed.match(
    /^(\d{4})-(\d{2})-(\d{2})[T\s](\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*(AM|PM))?$/i
  );
  if (isoFull) {
    const year = Number(isoFull[1]);
    const month = Number(isoFull[2]);
    const day = Number(isoFull[3]);
    const dt = buildStrictLocalDate(year, month, day);
    if (!dt) return null;
    let hr = Number(isoFull[4]);
    const min = Number(isoFull[5]);
    const sec = Number(isoFull[6] || 0);
    const ap = (isoFull[7] || '').toUpperCase();
    if (min < 0 || min > 59 || sec < 0 || sec > 59) return null;
    if (ap) {
      if (hr < 1 || hr > 12) return null;
      if (ap === 'PM' && hr < 12) hr += 12;
      if (ap === 'AM' && hr === 12) hr = 0;
    } else if (hr < 0 || hr > 23) {
      return null;
    }
    return {
      epochMs: new Date(year, month - 1, day, hr, min, sec).getTime(),
      hasDate: true,
    };
  }

  // Time-only HH:mm(:ss)? or hh:mm(:ss)? AM/PM
  const hm = trimmed.match(/^(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*(AM|PM))?$/i);
  if (hm) {
    let hr = Number(hm[1]);
    const min = Number(hm[2]);
    const sec = Number(hm[3] || 0);
    const ap = (hm[4] || '').toUpperCase();
    if (min < 0 || min > 59 || sec < 0 || sec > 59) return null;
    if (ap) {
      if (hr < 1 || hr > 12) return null;
      if (ap === 'PM' && hr < 12) hr += 12;
      if (ap === 'AM' && hr === 12) hr = 0;
    } else if (hr < 0 || hr > 23) {
      return null;
    }
    return {
      epochMs: hr * 3600000 + min * 60000 + sec * 1000,
      hasDate: false,
    };
  }

  return null;
}

export function computeSignedDowntimeMinutes(startStr: string, endStr: string): number | null {
  const s = parseMaintenanceDateTime(startStr);
  const e = parseMaintenanceDateTime(endStr);
  if (!s || !e) return null;
  if (s.hasDate !== e.hasDate) return null;
  return Math.round((e.epochMs - s.epochMs) / 60000);
}

export function computeDowntimeMinutes(startStr: string, endStr: string): number {
  const signed = computeSignedDowntimeMinutes(startStr, endStr);
  if (signed === null || signed <= 0) return 0;
  return signed;
}

export function extractMachineInstallDate(mc: ConfigMasterRecord): string {
  const m = (mc.details || '').match(/\b(\d{2}-\d{2}-\d{4}|\d{4}-\d{2}-\d{2})\b/);
  if (m) {
    const parsed = parseFlexibleDate(m[1]);
    if (parsed) return formatDateToDmy(parsed);
  }
  return todayDmy();
}

export function nextMaintenanceDocNo(
  prefix: 'BD' | 'PM',
  financialYear: string,
  records: MachineDowntimeRecord[]
): string {
  const head = `${prefix}/${financialYear}/`;
  let max = 0;
  records.forEach((r) => {
    if (r.logNo && r.logNo.toUpperCase().startsWith(head.toUpperCase())) {
      const n = parseInt(r.logNo.slice(head.length), 10);
      if (Number.isFinite(n) && n > max) max = n;
    }
  });
  return `${head}${String(max + 1).padStart(3, '0')}`;
}

export function computeAutoDuePmRows(
  machines: ConfigMasterRecord[],
  activities: ConfigMasterRecord[],
  allRecords: MachineDowntimeRecord[],
  frequencyFilter = 'All Frequency',
  referenceDate?: Date
): ComputedDuePmRow[] {
  const pmRecords = allRecords.filter((r) => effectiveRecordType(r) === 'PM_PLAN');
  const out: ComputedDuePmRow[] = [];
  const covered = new Set<string>();

  pmRecords.forEach((rec) => {
    const stage = effectiveWorkflowStage(rec);
    const key = `${(rec.machineName || '').trim().toLowerCase()}|${(rec.activityName || '').trim().toLowerCase()}|${(rec.frequency || '').trim().toLowerCase()}`;
    if (['DUE', 'PLANNED', 'PLAN_REQUEST', 'HANDOVER', 'ACCEPTANCE'].includes(stage)) {
      covered.add(key);
    }
    if (stage === 'DUE') {
      const due = rec.dueDate || computeNextDueDate(rec.lastMaintenanceDate || rec.logDate, rec.frequency || 'Monthly');
      const mc = machines.find((m) => m.name.toLowerCase() === (rec.machineName || '').toLowerCase());
      const dueStatus = getPmDueStatus(due, referenceDate);
      out.push({
        id: `rec_${rec.id}`,
        existingRecordId: rec.id,
        existingLogNo: rec.logNo,
        machineName: rec.machineName,
        machineCode: mc?.code || '',
        activityName: rec.activityName || 'General PM',
        frequency: rec.frequency || 'Monthly',
        lastMaintenanceDate: rec.lastMaintenanceDate || rec.logDate,
        dueDate: due,
        scheduleDate: rec.scheduleDate || '',
        workflowStage: 'DUE',
        assignedTo: rec.assignedTo || '',
        remark: rec.remark || '',
        isOverdue: dueStatus === 'OVERDUE',
        isDueToday: dueStatus === 'DUE_TODAY',
        dueStatus,
      });
    }
  });

  const pmMachines = machines.filter((m) => m.status !== 'INACTIVE' && m.flagA);
  const activeActs = activities.filter((a) => a.status !== 'INACTIVE');

  pmMachines.forEach((mc) => {
    const installDate = extractMachineInstallDate(mc);
    activeActs.forEach((act) => {
      parseActivityFrequencies(act).forEach((freq) => {
        const key = `${mc.name.trim().toLowerCase()}|${act.name.trim().toLowerCase()}|${freq.trim().toLowerCase()}`;
        if (covered.has(key)) return;
        const completedMatches = pmRecords
          .filter(
            (r) =>
              effectiveWorkflowStage(r) === 'COMPLETED' &&
              (r.machineName || '').trim().toLowerCase() === mc.name.trim().toLowerCase() &&
              (r.activityName || '').trim().toLowerCase() === act.name.trim().toLowerCase() &&
              (r.frequency || '').trim().toLowerCase() === freq.trim().toLowerCase()
          )
          .sort(
            (a, b) =>
              (parseFlexibleDate(b.lastMaintenanceDate || b.logDate)?.getTime() || 0) -
              (parseFlexibleDate(a.lastMaintenanceDate || a.logDate)?.getTime() || 0)
          );
        const lastDate =
          completedMatches[0]?.lastMaintenanceDate || completedMatches[0]?.logDate || installDate;
        const dueDate = computeNextDueDate(lastDate, freq);
        const dueStatus = getPmDueStatus(dueDate, referenceDate);
        out.push({
          id: `auto_${key}`,
          existingRecordId: '',
          existingLogNo: '',
          machineName: mc.name,
          machineCode: mc.code || '',
          activityName: act.name,
          frequency: freq,
          lastMaintenanceDate: lastDate,
          dueDate,
          scheduleDate: '',
          workflowStage: 'DUE',
          assignedTo: '',
          remark: '',
          isOverdue: dueStatus === 'OVERDUE',
          isDueToday: dueStatus === 'DUE_TODAY',
          dueStatus,
        });
      });
    });
  });

  const rank = (s: PmDueStatus) => (s === 'OVERDUE' ? 2 : s === 'DUE_TODAY' ? 1 : 0);
  return out
    .filter((r) => frequencyFilter === 'All Frequency' || r.frequency.toLowerCase() === frequencyFilter.toLowerCase())
    .sort((a, b) => rank(b.dueStatus) - rank(a.dueStatus) || a.machineName.localeCompare(b.machineName));
}

export function buildMachineReportSummaries(
  machines: ConfigMasterRecord[],
  activities: ConfigMasterRecord[],
  allRecords: MachineDowntimeRecord[],
  dateFrom = '',
  dateTo = ''
): MachineReportSummary[] {
  const fromDt = dateFrom ? parseFlexibleDate(dateFrom) : null;
  const toDt = dateTo ? parseFlexibleDate(dateTo) : null;
  const inWin = (raw?: string): boolean => {
    if (!fromDt && !toDt) return true;
    const d = parseFlexibleDate(raw);
    if (!d) return false;
    const t = d.getTime();
    if (fromDt && t < fromDt.getTime()) return false;
    if (toDt && t > toDt.getTime() + 86_399_999) return false;
    return true;
  };
  const dueRows = computeAutoDuePmRows(machines, activities, allRecords);
  const breakdowns = allRecords.filter((r) => effectiveRecordType(r) === 'BREAKDOWN' && inWin(r.logDate));
  const donePms = allRecords.filter(
    (r) =>
      effectiveRecordType(r) === 'PM_PLAN' &&
      effectiveWorkflowStage(r) === 'COMPLETED' &&
      inWin(r.lastMaintenanceDate || r.scheduleDate || r.logDate)
  );
  return machines
    .map((mc) => {
      const mcBds = breakdowns.filter((b) => b.machineName.toLowerCase() === mc.name.toLowerCase());
      const mcDue = dueRows.filter((d) => d.machineName.toLowerCase() === mc.name.toLowerCase());
      const mcDone = donePms.filter((p) => p.machineName.toLowerCase() === mc.name.toLowerCase()).length;
      const nextDue =
        mcDue
          .slice()
          .sort(
            (a, b) =>
              (parseFlexibleDate(a.dueDate)?.getTime() || Number.MAX_SAFE_INTEGER) -
              (parseFlexibleDate(b.dueDate)?.getTime() || Number.MAX_SAFE_INTEGER)
          )[0]?.dueDate || '-';
      return {
        id: mc.id || mc.name,
        machineCode: mc.code || '-',
        machineName: mc.name,
        processStage: mc.refCode || mc.category || 'Shop Floor',
        pmRequired: Boolean(mc.flagA),
        openBreakdowns: mcBds.filter((b) => b.status !== 'RESOLVED').length,
        totalBreakdowns: mcBds.length,
        totalDowntimeMinutes: mcBds.reduce((s, b) => s + (Number(b.downtimeMinutes) || 0), 0),
        completedPmCount: mcDone,
        duePmCount: mcDue.length,
        nextDueDate: nextDue,
      };
    })
    .sort((a, b) => b.openBreakdowns * 10000 + b.totalDowntimeMinutes - (a.openBreakdowns * 10000 + a.totalDowntimeMinutes));
}
