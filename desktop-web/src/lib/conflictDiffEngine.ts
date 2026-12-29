/**
 * Pure optimistic conflict-detection and field-by-field merge engine.
 * Works identically offline or online with zero extra Firestore reads.
 * Compares Baseline (when the edit session opened) vs. Mine (local form state)
 * vs. Server (latest synced record in memory) to prevent silent overwrites
 * during simultaneous Store, QC, Production, or Dispatch edits.
 */

export type FieldDiffKind = 'same' | 'local_only' | 'server_only' | 'conflict';
export type FieldResolutionChoice = 'mine' | 'server';

export interface FieldDiffSpec {
  key: string;
  label: string;
  category?: string;
}

export interface ConflictBaselineSnapshot<T extends Record<string, unknown> = Record<string, unknown>> {
  entityType: string;
  entityId: string;
  label: string;
  baseFields: T;
  baseUpdatedAtMs: number;
  capturedAtMs: number;
}

export interface FieldDiffItem {
  key: string;
  label: string;
  category: string;
  baseValue: string;
  localValue: string;
  serverValue: string;
  rawLocalValue: unknown;
  rawServerValue: unknown;
  kind: FieldDiffKind;
  resolution: FieldResolutionChoice;
}

export interface ConflictAnalysisResult {
  entityType: string;
  entityId: string;
  label: string;
  hasConflict: boolean;
  hasServerChanges: boolean;
  conflictCount: number;
  autoMergedCount: number;
  localOnlyCount: number;
  serverOnlyCount: number;
  serverUpdatedAtMs: number;
  baseUpdatedAtMs: number;
  items: FieldDiffItem[];
  /** Fields where only one side changed or both sides chose the exact same value. */
  nonConflictingPreview: Record<string, unknown>;
}

function normalizeForCompare(value: unknown): string {
  if (value === null || value === undefined) return '';
  if (typeof value === 'boolean') return value ? 'true' : 'false';
  if (typeof value === 'number') return Number.isFinite(value) ? String(value) : '';
  if (typeof value === 'string') return value.trim();
  try {
    return JSON.stringify(value);
  } catch {
    return String(value);
  }
}

export function formatDiffValue(value: unknown): string {
  if (value === null || value === undefined) return '(empty)';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) return '(empty)';
    return String(value);
  }
  if (typeof value === 'string') {
    const trimmed = value.trim();
    return trimmed.length === 0 ? '(empty)' : trimmed;
  }
  try {
    const json = JSON.stringify(value);
    return json.length > 140 ? `${json.slice(0, 137)}...` : json;
  } catch {
    return String(value);
  }
}

function cloneSafe<T>(value: T): T {
  try {
    return JSON.parse(JSON.stringify(value)) as T;
  } catch {
    return value;
  }
}

/**
 * Captures an immutable baseline snapshot when an operator opens an edit form.
 * Loading a local draft must NOT overwrite this baseline, otherwise stale drafts
 * would mask updates made by another department while the draft sat on disk.
 */
export function createConflictBaseline<T extends Record<string, unknown>>(params: {
  entityType: string;
  entityId: string;
  label: string;
  record: T;
  updatedAtMs?: number;
  nowMs?: number;
}): ConflictBaselineSnapshot<T> {
  const safeUpdated =
    typeof params.updatedAtMs === 'number' && Number.isFinite(params.updatedAtMs)
      ? params.updatedAtMs
      : 0;
  return {
    entityType: params.entityType,
    entityId: params.entityId,
    label: params.label,
    baseFields: cloneSafe(params.record),
    baseUpdatedAtMs: safeUpdated,
    capturedAtMs: params.nowMs ?? Date.now(),
  };
}

/**
 * Three-way field diff between Baseline, Mine (local edit), and Server (latest synced copy).
 */
export function analyzeEditConflict<T extends Record<string, unknown>>(params: {
  baseline: ConflictBaselineSnapshot<T>;
  localRecord: T;
  serverRecord: T;
  fieldSpecs: FieldDiffSpec[];
  serverUpdatedAtMs?: number;
}): ConflictAnalysisResult {
  const { baseline, localRecord, serverRecord, fieldSpecs } = params;
  const serverUpdatedAtMs =
    typeof params.serverUpdatedAtMs === 'number' && Number.isFinite(params.serverUpdatedAtMs)
      ? params.serverUpdatedAtMs
      : 0;

  const items: FieldDiffItem[] = [];
  const nonConflictingPreview: Record<string, unknown> = cloneSafe(serverRecord);

  let conflictCount = 0;
  let localOnlyCount = 0;
  let serverOnlyCount = 0;

  for (const spec of fieldSpecs) {
    const rawBase = baseline.baseFields[spec.key];
    const rawLocal = localRecord[spec.key];
    const rawServer = serverRecord[spec.key];

    const nBase = normalizeForCompare(rawBase);
    const nLocal = normalizeForCompare(rawLocal);
    const nServer = normalizeForCompare(rawServer);

    const localChanged = nLocal !== nBase;
    const serverChanged = nServer !== nBase;
    const sameNow = nLocal === nServer;

    let kind: FieldDiffKind = 'same';
    let resolution: FieldResolutionChoice = 'mine';

    if (sameNow) {
      kind = 'same';
      resolution = 'mine';
      nonConflictingPreview[spec.key] = rawLocal;
    } else if (localChanged && !serverChanged) {
      kind = 'local_only';
      resolution = 'mine';
      localOnlyCount += 1;
      nonConflictingPreview[spec.key] = rawLocal;
    } else if (!localChanged && serverChanged) {
      kind = 'server_only';
      resolution = 'server';
      serverOnlyCount += 1;
      nonConflictingPreview[spec.key] = rawServer;
    } else {
      kind = 'conflict';
      resolution = 'mine';
      conflictCount += 1;
    }

    items.push({
      key: spec.key,
      label: spec.label,
      category: spec.category || 'General',
      baseValue: formatDiffValue(rawBase),
      localValue: formatDiffValue(rawLocal),
      serverValue: formatDiffValue(rawServer),
      rawLocalValue: rawLocal,
      rawServerValue: rawServer,
      kind,
      resolution,
    });
  }

  return {
    entityType: baseline.entityType,
    entityId: baseline.entityId,
    label: baseline.label,
    hasConflict: conflictCount > 0,
    hasServerChanges: serverOnlyCount > 0 || conflictCount > 0,
    conflictCount,
    autoMergedCount: localOnlyCount + serverOnlyCount,
    localOnlyCount,
    serverOnlyCount,
    serverUpdatedAtMs,
    baseUpdatedAtMs: baseline.baseUpdatedAtMs,
    items,
    nonConflictingPreview,
  };
}

/**
 * Updates resolution choices across all items or a single field.
 */
export function setBulkResolution(
  items: FieldDiffItem[],
  choice: FieldResolutionChoice
): FieldDiffItem[] {
  return items.map((item) =>
    item.kind === 'same' ? item : { ...item, resolution: choice }
  );
}

export function setFieldResolution(
  items: FieldDiffItem[],
  key: string,
  choice: FieldResolutionChoice
): FieldDiffItem[] {
  return items.map((item) => (item.key === key ? { ...item, resolution: choice } : item));
}

/**
 * Produces the final merged record based on the operator's Keep/Use/Merge selections.
 * Preserves untouched metadata fields from the server record so unrelated attributes
 * (like createdBy, id, memberUids, or fields outside fieldSpecs) are never lost.
 */
export function applyConflictResolutions<T extends Record<string, unknown>>(
  serverRecord: T,
  items: FieldDiffItem[],
  extraLocalFields?: Partial<T>
): T {
  const merged = cloneSafe(serverRecord) as Record<string, unknown>;
  if (extraLocalFields) {
    for (const [k, v] of Object.entries(extraLocalFields)) {
      if (v !== undefined) merged[k] = v;
    }
  }
  for (const item of items) {
    if (item.kind === 'same') continue;
    merged[item.key] = item.resolution === 'mine' ? item.rawLocalValue : item.rawServerValue;
  }
  return merged as T;
}

/** Common editable field specs for quick reuse across Store, QC, PRC, and Sales forms. */
export const SALES_ORDER_DIFF_FIELDS: FieldDiffSpec[] = [
  { key: 'customerName', label: 'Customer Name', category: 'Party' },
  { key: 'refNo', label: 'Customer PO / Ref No.', category: 'Reference' },
  { key: 'docDate', label: 'Document Date', category: 'Reference' },
  { key: 'dueDate', label: 'Delivery Due Date', category: 'Schedule' },
  { key: 'status', label: 'Order Status', category: 'Workflow' },
  { key: 'netAmount', label: 'Net Amount (INR)', category: 'Commercials' },
  { key: 'paymentTerms', label: 'Payment Terms', category: 'Commercials' },
  { key: 'remark', label: 'Remarks / Dispatch Note', category: 'Notes' },
];

export const PRC_ORDER_DIFF_FIELDS: FieldDiffSpec[] = [
  { key: 'productName', label: 'Product / Valve', category: 'Specification' },
  { key: 'heatNo', label: 'Heat / Cast No.', category: 'Traceability' },
  { key: 'batchNo', label: 'Batch No.', category: 'Traceability' },
  { key: 'qty', label: 'Order Qty', category: 'Quantities' },
  { key: 'completedQty', label: 'Completed Qty', category: 'Quantities' },
  { key: 'rejectedQty', label: 'Rejected Qty', category: 'Quantities' },
  { key: 'currentStage', label: 'Current Stage', category: 'Workflow' },
  { key: 'status', label: 'PRC Status', category: 'Workflow' },
  { key: 'dueDate', label: 'Target Date', category: 'Schedule' },
  { key: 'remark', label: 'Production Remark', category: 'Notes' },
];

export const QC_RECORD_DIFF_FIELDS: FieldDiffSpec[] = [
  { key: 'heatNo', label: 'Heat No.', category: 'Traceability' },
  { key: 'testMethod', label: 'Test Method / Std', category: 'Inspection' },
  { key: 'shellPressureBar', label: 'Shell Pressure (bar)', category: 'Pressure Test' },
  { key: 'seatPressureBar', label: 'Seat Pressure (bar)', category: 'Pressure Test' },
  { key: 'holdTimeSec', label: 'Hold Time (sec)', category: 'Pressure Test' },
  { key: 'result', label: 'Inspection Result', category: 'Sign-off' },
  { key: 'inspectorName', label: 'Inspector', category: 'Sign-off' },
  { key: 'remark', label: 'QC Observations', category: 'Notes' },
];

export const OUTSOURCE_CHALLAN_DIFF_FIELDS: FieldDiffSpec[] = [
  { key: 'vendorName', label: 'Subcontract Vendor', category: 'Vendor' },
  { key: 'processName', label: 'Operation / Process', category: 'Vendor' },
  { key: 'challanQty', label: 'Challan Qty', category: 'Quantities' },
  { key: 'okQty', label: 'OK Return Qty', category: 'Quantities' },
  { key: 'rejQty', label: 'Rejected Qty', category: 'Quantities' },
  { key: 'pendingQty', label: 'Pending Qty', category: 'Quantities' },
  { key: 'transportName', label: 'Transporter', category: 'Transport' },
  { key: 'vehicleNo', label: 'Vehicle No.', category: 'Transport' },
  { key: 'status', label: 'DC Status', category: 'Workflow' },
  { key: 'remark', label: 'DC Remark', category: 'Notes' },
];
