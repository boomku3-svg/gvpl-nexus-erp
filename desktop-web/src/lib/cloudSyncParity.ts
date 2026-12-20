import { ERP_CONSTANTS } from '../types/erp';

export function normalizeFirestoreDatabaseId(raw?: string | null): string {
  const trimmed = (raw || '').trim();
  if (!trimmed) return ERP_CONSTANTS.DEFAULT_DATABASE_ID;
  if (trimmed.toLowerCase() === 'default' || trimmed === '(default)') return '(default)';
  return trimmed;
}

export function firestoreDbArg(raw?: string | null): string | undefined {
  const normalized = normalizeFirestoreDatabaseId(raw);
  return normalized === '(default)' ? undefined : normalized;
}

export function isPrimaryGvplDatabase(projectId?: string | null, databaseId?: string | null): boolean {
  const proj = (projectId || '').trim();
  const dbId = normalizeFirestoreDatabaseId(databaseId);
  return proj === ERP_CONSTANTS.DEFAULT_PROJECT_ID && dbId === ERP_CONSTANTS.DEFAULT_DATABASE_ID;
}

export type ServerDeleteStatus =
  | 'VERIFIED_DELETED'
  | 'STILL_PENDING'
  | 'STILL_EXISTS'
  | 'UNVERIFIED_OFFLINE';

export function formatDeleteVerificationMessage(
  label: string,
  status: ServerDeleteStatus,
  isAdminForceOverride = false
): { text: string; tone: 'info' | 'success' | 'error' } {
  const prefix = isAdminForceOverride ? `Admin Force Deleted ${label}` : `${label} deleted`;
  switch (status) {
    case 'VERIFIED_DELETED':
      return {
        text: `${prefix} & verified on Firebase Cloud Server.`,
        tone: 'success',
      };
    case 'STILL_PENDING':
      return {
        text: `${label} is queued locally ONLY (not yet confirmed on Firebase Server). Check internet & click Force Sync so Phone receives this delete.`,
        tone: 'error',
      };
    case 'STILL_EXISTS':
      return {
        text: `Warning: ${label} still exists on Firebase Server after delete. Check permissions/App Check or click Force Sync.`,
        tone: 'error',
      };
    case 'UNVERIFIED_OFFLINE':
      return {
        text: `${prefix} locally, but server verification timed out. Verify internet & click Force Sync.`,
        tone: 'error',
      };
  }
}

export function evaluateServerResyncResults(
  collectionNames: string[],
  outcomes: Array<{ status: 'fulfilled'; value: { size: number } } | { status: 'rejected'; reason: unknown }>
): {
  totalDocs: number;
  succeededCount: number;
  failedCollections: Record<string, string>;
  hasErrors: boolean;
  allFailed: boolean;
} {
  let totalDocs = 0;
  let succeededCount = 0;
  const failedCollections: Record<string, string> = {};

  collectionNames.forEach((col, idx) => {
    const res = outcomes[idx];
    if (!res) return;
    if (res.status === 'fulfilled') {
      succeededCount += 1;
      totalDocs += Math.max(0, Number(res.value?.size || 0));
    } else {
      const reason = res.reason;
      const msg =
        reason instanceof Error
          ? reason.message
          : typeof reason === 'object' && reason !== null && 'message' in reason
            ? String((reason as { message?: unknown }).message || 'Server fetch failed')
            : String(reason || 'Server fetch failed');
      failedCollections[col] = msg;
    }
  });

  const failedCount = Object.keys(failedCollections).length;
  return {
    totalDocs,
    succeededCount,
    failedCollections,
    hasErrors: failedCount > 0,
    allFailed: collectionNames.length > 0 && succeededCount === 0 && failedCount > 0,
  };
}
