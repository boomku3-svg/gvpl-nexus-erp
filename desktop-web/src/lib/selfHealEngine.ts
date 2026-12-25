import { canApplyDiagnosticIssue, collectionToModuleKey, sanitizePatchFields } from './erpDiagnostics';
import type {
  DiagnosticIssue,
  DiagnosticPatch,
  SelfHealActivityEntry,
  SelfHealTrigger,
} from '../types/erp';

export interface QueuedLegacySchemaPatch {
  key: string;
  collectionName: string;
  docId: string;
  docRef: string;
  fields: Record<string, unknown>;
  previousFields: Record<string, unknown>;
  needsUpdatedAt: boolean;
  reason: string;
}

const SKIP_LEGACY_REPAIR_KEYS = new Set([
  'id',
  'createdAt',
  'createdAtMillis',
  'updatedAt',
  'updatedAtMillis',
  'createdBy',
]);

const JSON_ARRAY_KEYS = new Set([
  'itemsJson',
  'batchDetailsJson',
  'remarksJson',
  'docsJson',
  'bomLinesJson',
  'sparesJson',
  'packingCratesJson',
]);

const IMMUTABLE_COLLECTIONS = new Set([
  'audit_logs',
  'team_messages',
  'erp_rollups',
]);

export function extractLegacySchemaPatch(
  collectionName: string,
  docId: string,
  rawData: Record<string, unknown>,
  sanitizedDoc: Record<string, unknown>,
  hadFixes: boolean,
  supportsUpdatedAtOrder: boolean
): QueuedLegacySchemaPatch | null {
  const normalizedCol = (collectionName || '').trim().toLowerCase();
  if (!docId || !normalizedCol || IMMUTABLE_COLLECTIONS.has(normalizedCol) || !collectionToModuleKey(normalizedCol)) {
    return null;
  }

  const fields: Record<string, unknown> = {};
  const previousFields: Record<string, unknown> = {};
  const reasons: string[] = [];

  if (hadFixes) {
    for (const [key, nextVal] of Object.entries(sanitizedDoc)) {
      if (SKIP_LEGACY_REPAIR_KEYS.has(key)) continue;
      const rawVal = rawData[key];
      if (rawVal === undefined && !JSON_ARRAY_KEYS.has(key)) {
        // Only write back missing fields when raw had a malformed value, not for optional unpopulated fields
        continue;
      }
      if (typeof nextVal === 'number' && Number.isFinite(nextVal)) {
        if (typeof rawVal !== 'number' || !Number.isFinite(rawVal) || rawVal !== nextVal) {
          fields[key] = nextVal;
          previousFields[key] = rawVal ?? null;
          reasons.push(`${key} normalized to number`);
        }
      } else if (typeof nextVal === 'boolean') {
        if (typeof rawVal !== 'boolean' || rawVal !== nextVal) {
          fields[key] = nextVal;
          previousFields[key] = rawVal ?? null;
          reasons.push(`${key} normalized to boolean`);
        }
      } else if (typeof nextVal === 'string') {
        if (
          rawVal !== undefined &&
          rawVal !== null &&
          (typeof rawVal !== 'string' || (JSON_ARRAY_KEYS.has(key) && rawVal !== nextVal))
        ) {
          fields[key] = nextVal;
          previousFields[key] = Array.isArray(rawVal) ? JSON.stringify(rawVal) : String(rawVal);
          reasons.push(`${key} normalized to string`);
        }
      }
    }
  }

  const missingUpdatedAt =
    supportsUpdatedAtOrder && (rawData.updatedAt === undefined || rawData.updatedAt === null);
  if (missingUpdatedAt) {
    reasons.push('backfilled updatedAt timestamp');
  }

  if (Object.keys(fields).length === 0 && !missingUpdatedAt) {
    return null;
  }

  const docRefCandidate =
    sanitizedDoc.docNo ||
    sanitizedDoc.prcNo ||
    sanitizedDoc.dispatchNo ||
    sanitizedDoc.reportNo ||
    sanitizedDoc.txnNo ||
    sanitizedDoc.voucherNo ||
    sanitizedDoc.itemName ||
    sanitizedDoc.companyName ||
    docId;

  return {
    key: `${collectionName}:${docId}`,
    collectionName,
    docId,
    docRef: String(docRefCandidate || docId),
    fields: sanitizePatchFields(fields),
    previousFields: sanitizePatchFields(previousFields),
    needsUpdatedAt: missingUpdatedAt,
    reason: reasons.slice(0, 3).join(', ') || 'Legacy schema normalization',
  };
}

export function buildLegacyDiagnosticIssues(
  legacyPatches: QueuedLegacySchemaPatch[],
  maxIssues = 60
): DiagnosticIssue[] {
  return legacyPatches.slice(0, maxIssues).map((patch) => {
    const patchEntry: DiagnosticPatch = {
      collectionName: patch.collectionName,
      docId: patch.docId,
      docRef: patch.docRef,
      fields: patch.fields,
      previousFields: patch.previousFields,
    };
    return {
      id: `legacy-${patch.collectionName}-${patch.docId}`,
      severity: 'INFO',
      category: 'LEGACY_SCHEMA',
      title: `Normalize legacy schema on ${patch.collectionName}/${patch.docRef}`,
      description: `Safely upgrades legacy field types or missing sync timestamp (${patch.reason}) without altering createdAt/createdBy.`,
      beforeSummary: patch.reason,
      afterSummary: 'Canonical GVPL schema + updatedAt synced',
      autoFixable: true,
      safeAutoApply: true,
      source: 'LEGACY_SCHEMA',
      patches: [patchEntry],
    };
  });
}

export function selectSafeAutoHealIssues(
  issues: DiagnosticIssue[],
  isAdmin: boolean,
  canWrite: boolean,
  canWriteModule: (moduleKey: string) => boolean,
  canModifyModule?: (moduleKey: string) => boolean
): DiagnosticIssue[] {
  const seenDocs = new Set<string>();
  const selected: DiagnosticIssue[] = [];

  for (const issue of issues) {
    if (!issue.autoFixable || issue.patches.length === 0) continue;
    if (issue.safeAutoApply === false) continue;
    if (!canApplyDiagnosticIssue(issue, isAdmin, canWrite, canWriteModule, canModifyModule)) continue;

    let overlaps = false;
    for (const patch of issue.patches) {
      const key = `${patch.collectionName}:${patch.docId}`;
      if (seenDocs.has(key)) {
        overlaps = true;
        break;
      }
    }
    if (overlaps) continue;

    for (const patch of issue.patches) {
      seenDocs.add(`${patch.collectionName}:${patch.docId}`);
    }
    selected.push(issue);
  }
  return selected;
}

export function canRunAutonomousHealSweep(params: {
  nowMs: number;
  lastSweepAtMs: number;
  cooldownMs: number;
  inFlight: boolean;
  isDeviceOffline: boolean;
  canWrite: boolean;
  safeIssueCount: number;
  erroredCollectionsCount: number;
}): boolean {
  if (params.inFlight) return false;
  if (params.isDeviceOffline) return false;
  if (params.lastSweepAtMs > 0 && params.nowMs - params.lastSweepAtMs < params.cooldownMs) return false;
  const hasWritableFixes = params.canWrite && params.safeIssueCount > 0;
  const hasRetryableListeners = params.erroredCollectionsCount > 0;
  return hasWritableFixes || hasRetryableListeners;
}

export function createSelfHealActivityEntry(params: {
  timestamp: string;
  trigger: SelfHealTrigger;
  fixedIssues: number;
  repairedLegacyDocs: number;
  retriedCollections: number;
  summary: string;
  canUndo: boolean;
  status: SelfHealActivityEntry['status'];
}): SelfHealActivityEntry {
  return {
    id: `heal-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
    ...params,
  };
}

export function appendSelfHealLog(
  existing: SelfHealActivityEntry[],
  entry: SelfHealActivityEntry,
  maxItems = 30
): SelfHealActivityEntry[] {
  return [entry, ...existing].slice(0, maxItems);
}
