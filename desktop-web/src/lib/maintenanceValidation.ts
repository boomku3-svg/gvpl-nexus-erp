import type {
  ConfigMasterRecord,
  ItemRecord,
  MachineDowntimeRecord,
  PurchaseDocRecord,
  StoreTxnRecord,
} from '../types/erp';
import {
  MAINTENANCE_FREQUENCIES,
  computeSignedDowntimeMinutes,
  effectiveRecordType,
  effectiveWorkflowStage,
  parseFlexibleDate,
  parseMaintenanceDateTime,
  type ComputedDuePmRow,
  type MaintenanceSpareItem,
} from './maintenanceHelpers';

export const MAINT_EPS = 0.001;

export function normMaintKey(v?: string | null): string {
  return String(v || '').trim().toLowerCase();
}

export function roundMaintCost(v: number): number {
  if (!Number.isFinite(v)) return 0;
  return Math.round(v * 100) / 100;
}

export interface MaintenanceRbacCapabilities {
  isAdmin: boolean;
  canWriteMaintenance: boolean;
  canModifyMaintenance: boolean;
  canDeleteMaintenance: boolean;
  canLoadMaintenanceDefaults: boolean;
}

export function buildMaintenanceRbacCapabilities(params: {
  isAdmin: boolean;
  canWrite: boolean;
  canModify: boolean;
  canDelete: boolean;
}): MaintenanceRbacCapabilities {
  const { isAdmin, canWrite, canModify, canDelete } = params;
  return {
    isAdmin,
    canWriteMaintenance: isAdmin || canWrite,
    canModifyMaintenance: isAdmin || canModify,
    canDeleteMaintenance: isAdmin || canDelete,
    canLoadMaintenanceDefaults: isAdmin,
  };
}

export interface MaintenanceValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
}

function okResult(warnings: string[] = []): MaintenanceValidationResult {
  return { valid: true, errors: [], warnings };
}

function failResult(errors: string[], warnings: string[] = []): MaintenanceValidationResult {
  return { valid: false, errors, warnings };
}

export function isOpenPmStage(stage: string): boolean {
  return ['DUE', 'PLANNED', 'PLAN_REQUEST', 'HANDOVER', 'ACCEPTANCE'].includes(stage.toUpperCase());
}

export function buildPmPlanKey(machineName?: string | null, activityName?: string | null, frequency?: string | null): string {
  return `${normMaintKey(machineName)}|${normMaintKey(activityName)}|${normMaintKey(frequency)}`;
}

export function validateBreakdownSave(params: {
  record: Pick<
    MachineDowntimeRecord,
    'id' | 'logNo' | 'machineName' | 'startTime' | 'endTime' | 'downtimeMinutes' | 'idleReason' | 'category' | 'status'
  >;
  existingRecords: MachineDowntimeRecord[];
  editingId?: string | null;
}): MaintenanceValidationResult {
  const { record, existingRecords, editingId } = params;
  const errors: string[] = [];

  const machine = (record.machineName || '').trim();
  const startStr = (record.startTime || '').trim();
  const reason = (record.idleReason || '').trim();
  const category = (record.category || '').trim();
  const logNo = (record.logNo || '').trim();
  const editKey = (editingId ?? record.id ?? '').trim();

  if (!machine) {
    errors.push('Machine is required.');
  }
  if (!startStr) {
    errors.push('Breakdown Start Time is required.');
  } else if (!parseMaintenanceDateTime(startStr)) {
    errors.push('Breakdown Start Time must be a valid timestamp (e.g. dd-mm-yyyy hh:mm:ss AM/PM or HH:mm).');
  }
  if (!reason && !category) {
    errors.push('Idle Reason or Breakdown Category is required.');
  }

  if (logNo) {
    const dupNo = existingRecords.find(
      (r) => r.id !== editKey && normMaintKey(r.logNo) === normMaintKey(logNo)
    );
    if (dupNo) {
      errors.push(`Duplicate breakdown reference number "${logNo}".`);
    }
  }

  // Block duplicate open/unresolved breakdown on the same machine & same idle reason (or category when reason omitted)
  if (machine && record.status !== 'RESOLVED') {
    const targetReasonKey = normMaintKey(reason || category);
    const dupOpen = existingRecords.find((r) => {
      if (r.id === editKey) return false;
      if (effectiveRecordType(r) !== 'BREAKDOWN') return false;
      if (r.status === 'RESOLVED') return false;
      if (normMaintKey(r.machineName) !== normMaintKey(machine)) return false;
      const existingReasonKey = normMaintKey(r.idleReason || r.category);
      return existingReasonKey === targetReasonKey;
    });
    if (dupOpen) {
      errors.push(
        `An active breakdown (${dupOpen.logNo || 'OPEN'}) already exists for "${machine}" with reason "${reason || category}".`
      );
    }
  }

  const endStr = (record.endTime || '').trim();
  if (endStr || record.status === 'RESOLVED') {
    if (!endStr) {
      errors.push('End Time is required for a completed breakdown.');
    } else if (!parseMaintenanceDateTime(endStr)) {
      errors.push('End Time must be a valid timestamp (e.g. dd-mm-yyyy hh:mm:ss AM/PM or HH:mm).');
    } else if (startStr && parseMaintenanceDateTime(startStr)) {
      const signed = computeSignedDowntimeMinutes(startStr, endStr);
      if (signed === null) {
        errors.push('Start Time and End Time formats must both include dates or both be time-of-day.');
      } else if (signed < 0) {
        errors.push('End Time cannot be earlier than Breakdown Start Time.');
      } else if (record.status === 'RESOLVED' && Number(record.downtimeMinutes || 0) <= 0) {
        errors.push('Downtime duration must be greater than 0 minutes to close a breakdown.');
      }
    }
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validateResolveBreakdown(params: {
  startTime: string;
  endTime: string;
  downtimeMinutes: number;
  actionTaken: string;
  spares?: MaintenanceSpareItem[];
  items?: ItemRecord[];
  canWriteStore?: boolean;
  canWritePurchase?: boolean;
  existingStoreTxns?: StoreTxnRecord[];
  existingPurchaseDocs?: PurchaseDocRecord[];
  refDocNo?: string;
}): MaintenanceValidationResult {
  const {
    startTime,
    endTime,
    downtimeMinutes,
    actionTaken,
    spares = [],
    items = [],
    canWriteStore = true,
    canWritePurchase = true,
    existingStoreTxns = [],
    existingPurchaseDocs = [],
    refDocNo = '',
  } = params;
  const errors: string[] = [];

  if (!startTime.trim()) {
    errors.push('Original breakdown start time is missing.');
  } else if (!parseMaintenanceDateTime(startTime)) {
    errors.push('Breakdown start time is invalid.');
  }

  if (!endTime.trim()) {
    errors.push('End Time is required.');
  } else if (!parseMaintenanceDateTime(endTime)) {
    errors.push('End Time must be a valid timestamp (e.g. dd-mm-yyyy hh:mm:ss AM/PM).');
  } else if (startTime.trim() && parseMaintenanceDateTime(startTime)) {
    const signed = computeSignedDowntimeMinutes(startTime, endTime);
    if (signed === null) {
      errors.push('Start Time and End Time must use matching date/time formats.');
    } else if (signed < 0) {
      errors.push('End Time cannot be earlier than Breakdown Start Time.');
    } else if (signed === 0 && (!Number.isFinite(downtimeMinutes) || downtimeMinutes <= 0)) {
      errors.push('End Time must be after Start Time (downtime must be greater than 0 minutes).');
    }
  }

  if (!Number.isFinite(downtimeMinutes) || Math.round(downtimeMinutes) <= 0) {
    errors.push('Downtime duration must be greater than 0 minutes.');
  }

  if (!actionTaken.trim()) {
    errors.push('Corrective Action Taken is required.');
  }

  if (spares.length > 0) {
    const spCheck = validateMaintenanceSparesBatch({
      spares,
      items,
      canWriteStore,
      canWritePurchase,
      existingStoreTxns,
      existingPurchaseDocs,
      refDocNo,
    });
    errors.push(...spCheck.errors);
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validatePreventiveActivity(params: {
  name: string;
  frequencies: string[];
  existingActivities: ConfigMasterRecord[];
  editingId?: string | null;
}): MaintenanceValidationResult {
  const { name, frequencies, existingActivities, editingId } = params;
  const errors: string[] = [];
  const cleanName = name.trim();
  const allowedFreqs = new Set(MAINTENANCE_FREQUENCIES.map((f) => f.toLowerCase()));

  if (!cleanName) {
    errors.push('Activity name is required.');
  } else {
    const dup = existingActivities.find(
      (a) =>
        a.masterType === 'MAINTENANCE_ACTIVITY' &&
        a.id !== (editingId || '') &&
        normMaintKey(a.name) === normMaintKey(cleanName)
    );
    if (dup) {
      errors.push(`Preventive activity "${cleanName}" already exists.`);
    }
  }

  if (!frequencies.length) {
    errors.push('Select at least one maintenance frequency.');
  } else {
    const invalidFreqs = frequencies.filter((f) => !allowedFreqs.has(f.trim().toLowerCase()));
    if (invalidFreqs.length > 0) {
      errors.push(`Unsupported frequency: ${invalidFreqs.join(', ')}.`);
    }
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validateManualPmPlan(params: {
  machineName: string;
  activityName: string;
  frequency: string;
  lastMaintenanceDate: string;
  dueDate: string;
  existingRecords: MachineDowntimeRecord[];
  editingId?: string | null;
}): MaintenanceValidationResult {
  const { machineName, activityName, frequency, lastMaintenanceDate, dueDate, existingRecords, editingId } = params;
  const errors: string[] = [];

  if (!machineName.trim()) {
    errors.push('Machine is required.');
  }
  if (!activityName.trim()) {
    errors.push('Preventive Activity is required.');
  }
  const freqValid = MAINTENANCE_FREQUENCIES.some((f) => f.toLowerCase() === frequency.trim().toLowerCase());
  if (!freqValid) {
    errors.push('Select a valid PM frequency (Daily, Weekly, Monthly, Quarterly, Half Yearly, Yearly).');
  }

  const lastParsed = lastMaintenanceDate.trim() ? parseFlexibleDate(lastMaintenanceDate) : null;
  if (lastMaintenanceDate.trim() && !lastParsed) {
    errors.push('Last Maintenance Date must be a valid calendar date (dd-mm-yyyy).');
  }
  const dueParsed = parseFlexibleDate(dueDate);
  if (!dueDate.trim() || !dueParsed) {
    errors.push('Due Date is required and must be a valid calendar date (dd-mm-yyyy).');
  }
  if (lastParsed && dueParsed && dueParsed.getTime() < lastParsed.getTime()) {
    errors.push('Due Date cannot be earlier than Last Maintenance Date.');
  }

  if (machineName.trim() && activityName.trim() && freqValid) {
    const targetKey = buildPmPlanKey(machineName, activityName, frequency);
    const dup = existingRecords.find((r) => {
      if (r.id === (editingId || '')) return false;
      if (effectiveRecordType(r) !== 'PM_PLAN') return false;
      if (!isOpenPmStage(effectiveWorkflowStage(r))) return false;
      return buildPmPlanKey(r.machineName, r.activityName, r.frequency) === targetKey;
    });
    if (dup) {
      errors.push(
        `An active PM plan (${dup.logNo || effectiveWorkflowStage(dup)}) already exists for ${machineName.trim()} — ${activityName.trim()} (${frequency}).`
      );
    }
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validateSchedulePmRows(params: {
  rows: ComputedDuePmRow[];
  scheduleDate: string;
  existingRecords: MachineDowntimeRecord[];
}): MaintenanceValidationResult {
  const { rows, scheduleDate, existingRecords } = params;
  const errors: string[] = [];

  if (!rows.length) {
    errors.push('Select at least one due PM task to schedule.');
  }
  if (!scheduleDate.trim() || !parseFlexibleDate(scheduleDate)) {
    errors.push('Schedule Date is required and must be a valid calendar date (dd-mm-yyyy).');
  }

  const batchKeys = new Set<string>();
  for (const row of rows) {
    const key = buildPmPlanKey(row.machineName, row.activityName, row.frequency);
    if (batchKeys.has(key)) {
      errors.push(`Duplicate task selected in batch: ${row.machineName} — ${row.activityName} (${row.frequency}).`);
      continue;
    }
    batchKeys.add(key);

    const conflict = existingRecords.find((r) => {
      if (row.existingRecordId && r.id === row.existingRecordId) return false;
      if (effectiveRecordType(r) !== 'PM_PLAN') return false;
      const st = effectiveWorkflowStage(r);
      if (st === 'COMPLETED') return false;
      if (st === 'DUE' && !row.existingRecordId) {
        return buildPmPlanKey(r.machineName, r.activityName, r.frequency) === key;
      }
      if (['PLANNED', 'PLAN_REQUEST', 'HANDOVER', 'ACCEPTANCE'].includes(st)) {
        return buildPmPlanKey(r.machineName, r.activityName, r.frequency) === key;
      }
      return false;
    });
    if (conflict) {
      errors.push(
        `${row.machineName} — ${row.activityName} (${row.frequency}) already has an active plan (${conflict.logNo || effectiveWorkflowStage(conflict)}).`
      );
    }
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validateHandoverComplete(params: {
  record: MachineDowntimeRecord;
  actionTaken: string;
  durationMinutes: number;
  spares?: MaintenanceSpareItem[];
  items?: ItemRecord[];
  canWriteStore?: boolean;
  canWritePurchase?: boolean;
  existingStoreTxns?: StoreTxnRecord[];
  existingPurchaseDocs?: PurchaseDocRecord[];
}): MaintenanceValidationResult {
  const {
    record,
    actionTaken,
    durationMinutes,
    spares = [],
    items = [],
    canWriteStore = true,
    canWritePurchase = true,
    existingStoreTxns = [],
    existingPurchaseDocs = [],
  } = params;
  const errors: string[] = [];

  const curStage = effectiveWorkflowStage(record);
  if (curStage !== 'HANDOVER') {
    errors.push(`PM task must be in HANDOVER stage before work completion (current stage: ${curStage}).`);
  }
  if (!actionTaken.trim()) {
    errors.push('Checklist & Work Completed notes are required.');
  }
  if (!Number.isFinite(durationMinutes) || Math.round(durationMinutes) <= 0) {
    errors.push('Duration must be greater than 0 minutes.');
  }

  if (spares.length > 0) {
    const spCheck = validateMaintenanceSparesBatch({
      spares,
      items,
      canWriteStore,
      canWritePurchase,
      existingStoreTxns,
      existingPurchaseDocs,
      refDocNo: record.logNo,
    });
    errors.push(...spCheck.errors);
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validatePmStageTransition(
  record: MachineDowntimeRecord,
  targetStage: 'HANDOVER' | 'ACCEPTANCE' | 'COMPLETED'
): MaintenanceValidationResult {
  const current = effectiveWorkflowStage(record);
  const errors: string[] = [];

  if (effectiveRecordType(record) !== 'PM_PLAN') {
    errors.push('Workflow transitions only apply to Preventive Maintenance plans.');
    return failResult(errors);
  }

  if (targetStage === 'HANDOVER') {
    if (!['DUE', 'PLANNED', 'PLAN_REQUEST'].includes(current)) {
      errors.push(`Cannot handover task from stage "${current}".`);
    }
  } else if (targetStage === 'ACCEPTANCE') {
    if (current !== 'HANDOVER') {
      errors.push(`Cannot submit for acceptance from stage "${current}".`);
    }
    if (!(record.actionTaken || '').trim()) {
      errors.push('Work completed notes are required before Production Acceptance.');
    }
    if (!Number.isFinite(record.downtimeMinutes) || Number(record.downtimeMinutes) <= 0) {
      errors.push('Duration must be greater than 0 minutes before Production Acceptance.');
    }
  } else if (targetStage === 'COMPLETED') {
    if (current !== 'ACCEPTANCE') {
      errors.push(`Machine must complete PM work and reach ACCEPTANCE stage before closing (current: ${current}).`);
    }
    if (!(record.actionTaken || '').trim()) {
      errors.push('Cannot close PM task without completed checklist/work notes.');
    }
  }

  return errors.length ? failResult(errors) : okResult();
}

export function validateMaintenanceSparesBatch(params: {
  spares: MaintenanceSpareItem[];
  items: ItemRecord[];
  canWriteStore: boolean;
  canWritePurchase: boolean;
  existingStoreTxns?: StoreTxnRecord[];
  existingPurchaseDocs?: PurchaseDocRecord[];
  refDocNo?: string;
}): MaintenanceValidationResult {
  const {
    spares,
    items,
    canWriteStore,
    canWritePurchase,
    existingStoreTxns = [],
    existingPurchaseDocs = [],
    refDocNo = '',
  } = params;
  const errors: string[] = [];
  const requestedByItemKey = new Map<string, { displayName: string; totalQty: number; item: ItemRecord }>();

  for (const sp of spares) {
    // Already synced historical lines are preserved read-only and never re-deducted
    if (sp.synced || (sp.syncedDocNo && sp.syncedDocNo.trim().length > 0)) {
      continue;
    }

    const name = sp.itemName.trim();
    const qty = Number(sp.qty);
    if (!name) {
      errors.push('Spare item name is required.');
      continue;
    }
    if (!Number.isFinite(qty) || qty <= 0) {
      errors.push(`Spare quantity for "${name}" must be greater than 0.`);
      continue;
    }

    if (sp.source === 'STORE_ISSUE') {
      if (!canWriteStore) {
        errors.push(`Access Denied: Store Write permission is required to issue "${name}" from Store.`);
        continue;
      }
      const matched = items.find((i) => normMaintKey(i.itemName) === normMaintKey(name));
      if (!matched) {
        errors.push(`Spare "${name}" was not found in Store Item Master. Create the item or select Raise Purchase Indent.`);
        continue;
      }

      if (refDocNo.trim()) {
        const alreadyInLedger = existingStoreTxns.some(
          (t) =>
            t.txnType === 'TOOL_ISSUE' &&
            normMaintKey(t.prcNo) === normMaintKey(refDocNo) &&
            normMaintKey(t.itemName) === normMaintKey(name) &&
            Math.abs(Number(t.qty || 0) - qty) <= MAINT_EPS
        );
        if (alreadyInLedger) {
          errors.push(`Duplicate Store Issue blocked: "${name}" (${qty}) is already issued against ${refDocNo}.`);
          continue;
        }
      }

      const key = normMaintKey(matched.itemName);
      const cur = requestedByItemKey.get(key);
      requestedByItemKey.set(key, {
        displayName: matched.itemName,
        totalQty: (cur?.totalQty || 0) + qty,
        item: matched,
      });
    } else if (sp.source === 'PURCHASE_INDENT') {
      if (!canWritePurchase) {
        errors.push(`Access Denied: Purchase Write permission is required to raise an indent for "${name}".`);
        continue;
      }
      if (refDocNo.trim()) {
        const alreadyIndented = existingPurchaseDocs.some(
          (p) =>
            p.docType === 'INDENT' &&
            normMaintKey(p.refNo) === normMaintKey(refDocNo) &&
            normMaintKey(p.itemName) === normMaintKey(name) &&
            Math.abs(Number(p.orderQty || 0) - qty) <= MAINT_EPS
        );
        if (alreadyIndented) {
          errors.push(`Duplicate Purchase Indent blocked: "${name}" (${qty}) is already indented for ${refDocNo}.`);
        }
      }
    }
  }

  requestedByItemKey.forEach(({ displayName, totalQty, item }) => {
    const avail = Number(item.stockQty || 0);
    if (totalQty > avail + MAINT_EPS) {
      errors.push(
        `Insufficient Store stock for "${displayName}": requested ${totalQty} ${item.uom || 'NOS'}, available ${avail} ${item.uom || 'NOS'}. Switch source to Raise Purchase Indent or reduce qty.`
      );
    }
  });

  return errors.length ? failResult(errors) : okResult();
}

export function validateQuickIssueSpare(params: {
  record: MachineDowntimeRecord | null;
  item: ItemRecord | null;
  qty: number;
  canModifyMaintenance: boolean;
  canWriteStore: boolean;
}): MaintenanceValidationResult {
  const { record, item, qty, canModifyMaintenance, canWriteStore } = params;
  const errors: string[] = [];

  if (!canModifyMaintenance) {
    errors.push('Access Denied: Maintenance Modify permission is required to issue spares.');
  }
  if (!canWriteStore) {
    errors.push('Access Denied: Store Write permission is required to deduct Store stock.');
  }
  if (!record || !record.id) {
    errors.push('Select a saved breakdown or PM record.');
  }
  if (!item) {
    errors.push('Select a valid Store item.');
  }
  if (!Number.isFinite(qty) || qty <= 0) {
    errors.push('Enter a valid positive issue quantity.');
  }
  if (item && Number.isFinite(qty) && qty > 0 && qty > Number(item.stockQty || 0) + MAINT_EPS) {
    errors.push(
      `Insufficient Store stock for "${item.itemName}": available ${Number(item.stockQty || 0)} ${item.uom || 'NOS'}, requested ${qty}.`
    );
  }

  return errors.length ? failResult(errors) : okResult();
}
