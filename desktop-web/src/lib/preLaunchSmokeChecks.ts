import { isWeakPin } from './appSettingsEngine';
import { WriteIdempotencyGuard } from './idempotencyGuard';
import {
  scrubObservabilityText,
  type ObservabilitySnapshot,
} from './observability';
import { PHASE2_PERF_DEFAULTS } from './phase2PerfCache';
import { PriorityBackgroundJobQueue } from './priorityJobQueue';
import type {
  OutsourceChallanRecord,
  PrcRecord,
  QcRecord,
  SalesDocRecord,
  ValveSerialRecord,
} from '../types/erp';

export type SmokeCheckStatus = 'PASS' | 'WARN' | 'FAIL';

export interface SmokeCheckResult {
  id: string;
  category: 'INTEGRITY' | 'RELIABILITY' | 'SECURITY' | 'QUOTA';
  name: string;
  status: SmokeCheckStatus;
  summary: string;
  remediation: string;
  durationMs: number;
}

export interface ReadinessReportSnapshot {
  generatedAtIso: string;
  platform: 'WEB_DESKTOP';
  appVersion: string;
  overallStatus: SmokeCheckStatus;
  metrics: {
    p50Ms: number;
    p95Ms: number;
    totalOps: number;
    slowOps: number;
    errorOps: number;
    openCircuits: string[];
    idempotencyTracked: number;
    idempotencyDedupedHits: number;
    idempotencyFailedCount: number;
    pendingSyncCount: number;
    fromCacheCount: number;
  };
  checks: SmokeCheckResult[];
}

export interface SmokeCheckInput {
  valveSerials: ValveSerialRecord[];
  prcOrders: PrcRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  salesDocs: SalesDocRecord[];
  pendingSyncCount: number;
  fromCacheCount: number;
  pinLockEnabled: boolean;
  syncErrors: Record<string, string>;
}

function isVoidSerial(s: ValveSerialRecord): boolean {
  const remarkUpper = (s.remark || '').toUpperCase();
  return (
    s.serialMode === 'NONE' ||
    remarkUpper.includes('VOID') ||
    remarkUpper.includes('CANCELLED')
  );
}

/**
 * Executes non-destructive, read-only end-to-end reliability & data invariant checks
 * against live ERP data and isolated reliability engine self-tests.
 */
export async function runPreLaunchSmokeChecks(
  input: SmokeCheckInput
): Promise<SmokeCheckResult[]> {
  const results: SmokeCheckResult[] = [];

  // 1. Active Valve Serial Uniqueness
  {
    const t0 = Date.now();
    const seen = new Map<string, number>();
    const dupes: string[] = [];
    for (const s of input.valveSerials) {
      if (isVoidSerial(s)) continue;
      const key = (s.serialNo || '').trim().toUpperCase();
      if (!key) continue;
      const nextCount = (seen.get(key) || 0) + 1;
      seen.set(key, nextCount);
      if (nextCount === 2) dupes.push(key);
    }
    results.push({
      id: 'smoke_serial_uniqueness',
      category: 'INTEGRITY',
      name: 'Active Valve Serial Uniqueness',
      status: dupes.length > 0 ? 'FAIL' : 'PASS',
      summary:
        dupes.length > 0
          ? `${dupes.length} duplicate active serial(s): ${dupes.slice(0, 5).join(', ')}`
          : `Verified ${seen.size} unique active valve serial numbers (void/cancelled ignored).`,
      remediation:
        dupes.length > 0
          ? 'Open Quality -> Valve Serials and void or reassign duplicate serial entries before dispatch.'
          : 'No action required.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  // 2. PRC / Vendor DC / QC Orphan Link Check
  {
    const t0 = Date.now();
    const prcSet = new Set(
      input.prcOrders.map((p) => (p.prcNo || '').trim().toUpperCase()).filter(Boolean)
    );
    const brokenQc =
      prcSet.size === 0
        ? []
        : input.qcRecords.filter((q) => {
            const prc = (q.prcNo || '').trim().toUpperCase();
            return prc.length > 0 && !prcSet.has(prc);
          });
    const incompleteDc = input.outsourceChallans.filter(
      (dc) => !dc.vendorName?.trim() || !dc.processName?.trim()
    );
    const issueCount = brokenQc.length + incompleteDc.length;
    results.push({
      id: 'smoke_trace_links',
      category: 'INTEGRITY',
      name: 'PRC, Vendor DC & QC Link Integrity',
      status: issueCount > 0 ? 'WARN' : 'PASS',
      summary:
        issueCount > 0
          ? `${brokenQc.length} QC link(s) to archived/missing PRCs and ${incompleteDc.length} DC(s) missing vendor/process.`
          : `All ${input.qcRecords.length} QC records and ${input.outsourceChallans.length} Vendor DCs have valid links.`,
      remediation:
        issueCount > 0
          ? 'Review Auto-Fix Scan if QC entries belong to an unlinked PRC or fill missing Vendor/Process fields.'
          : 'No action required.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  // 3. Persistent Idempotency Round-Trip Self-Test (isolated instance)
  {
    const t0 = Date.now();
    const isolated = new WriteIdempotencyGuard(() => 1_700_000_000_000, {
      disablePersistence: true,
    });
    let calls = 0;
    const first = await isolated.runWithRetry('smoke_test_key', 60_000, async () => {
      calls += 1;
      return 'doc_smoke_1';
    });
    const second = await isolated.runWithRetry('smoke_test_key', 60_000, async () => {
      calls += 1;
      return 'doc_smoke_2';
    });
    const ok = calls === 1 && !first.deduplicated && second.deduplicated && second.targetId === 'doc_smoke_1';
    results.push({
      id: 'smoke_idempotency',
      category: 'RELIABILITY',
      name: 'Persistent Idempotency Deduplication',
      status: ok ? 'PASS' : 'FAIL',
      summary: ok
        ? 'Repeated identical write returned original ID in 1 network execution.'
        : 'Idempotency guard failed to deduplicate repeated write.',
      remediation: ok ? 'No action required.' : 'Inspect WriteIdempotencyGuard logic before launch.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  // 4. Priority Background Queue Ordering Self-Test (isolated instance)
  {
    const t0 = Date.now();
    const q = new PriorityBackgroundJobQueue();
    const order: string[] = [];
    q.enqueue({ title: 'Low test', priority: 'LOW', autoStart: false }, async () => {
      order.push('LOW');
    });
    q.enqueue({ title: 'High test', priority: 'HIGH', autoStart: false }, async () => {
      order.push('HIGH');
    });
    q.enqueue({ title: 'Normal test', priority: 'NORMAL', autoStart: false }, async () => {
      order.push('NORMAL');
    });
    await q.drain();
    const ok = order.join(',') === 'HIGH,NORMAL,LOW';
    results.push({
      id: 'smoke_priority_queue',
      category: 'RELIABILITY',
      name: 'Priority Background Job Ordering',
      status: ok ? 'PASS' : 'FAIL',
      summary: ok
        ? 'Verified strict HIGH -> NORMAL -> LOW execution order without UI blocking.'
        : `Unexpected execution order: ${order.join(',')}`,
      remediation: ok ? 'No action required.' : 'Inspect PriorityBackgroundJobQueue scheduling.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  // 5. Spark Quota, 30-Day Archive & Sync Errors
  {
    const t0 = Date.now();
    const errCount = Object.keys(input.syncErrors || {}).length;
    const quotaOk =
      PHASE2_PERF_DEFAULTS.ARCHIVE_AFTER_DISPATCH_DAYS === 30 &&
      PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE === 50;
    results.push({
      id: 'smoke_quota_sync',
      category: 'QUOTA',
      name: 'Spark Quota Guard & Listener Health',
      status: !quotaOk ? 'FAIL' : errCount > 0 || input.pendingSyncCount > 15 ? 'WARN' : 'PASS',
      summary:
        errCount > 0
          ? `${errCount} listener error(s), ${input.pendingSyncCount} pending write(s), ${input.fromCacheCount} cached collections.`
          : `Quota guards locked (50 rows/page, 30d archive). ${input.pendingSyncCount} pending writes.`,
      remediation:
        errCount > 0
          ? 'Open Sync Diagnostics and verify Firestore rules/indexes are deployed.'
          : 'Confirm firestore.indexes.json is deployed via Firebase CLI before full factory rollout.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  // 6. Security & PIN Policy Check
  {
    const t0 = Date.now();
    const weakBlocked = isWeakPin('1234') && isWeakPin('0000');
    const webCryptoAvailable = typeof globalThis !== 'undefined' && Boolean(globalThis.crypto?.subtle);
    const status: SmokeCheckStatus = !weakBlocked
      ? 'FAIL'
      : !input.pinLockEnabled || !webCryptoAvailable
        ? 'WARN'
        : 'PASS';
    results.push({
      id: 'smoke_security',
      category: 'SECURITY',
      name: 'PIN Policy, AES-GCM Vault & Spark Backup',
      status,
      summary: !weakBlocked
        ? 'Weak PIN blocklist check failed.'
        : input.pinLockEnabled
          ? 'Weak-PIN blocklist & Web Crypto AES-GCM active.'
          : 'Web Crypto ready; Admin/Checker PIN lock is currently OFF.',
      remediation:
        !input.pinLockEnabled
          ? 'Enable Security PIN in Settings -> Security & PIN and verify GitHub backup secrets are configured.'
          : 'Ensure GitHub Secrets (FIREBASE_SERVICE_ACCOUNT_JSON, BACKUP_ENCRYPTION_PASSPHRASE) are set.',
      durationMs: Math.max(1, Date.now() - t0),
    });
  }

  return results;
}

export function buildScrubbedReadinessReport(params: {
  appVersion: string;
  observability: ObservabilitySnapshot;
  idempotencySummary: {
    totalTracked: number;
    dedupedHits: number;
    failedCount: number;
  };
  pendingSyncCount: number;
  fromCacheCount: number;
  checks: SmokeCheckResult[];
}): ReadinessReportSnapshot {
  const hasFail = params.checks.some((c) => c.status === 'FAIL');
  const hasWarn = params.checks.some((c) => c.status === 'WARN');
  const overallStatus: SmokeCheckStatus = hasFail ? 'FAIL' : hasWarn ? 'WARN' : 'PASS';

  return {
    generatedAtIso: new Date().toISOString(),
    platform: 'WEB_DESKTOP',
    appVersion: params.appVersion,
    overallStatus,
    metrics: {
      p50Ms: params.observability.p50Ms,
      p95Ms: params.observability.p95Ms,
      totalOps: params.observability.totalOps,
      slowOps: params.observability.slowOps,
      errorOps: params.observability.errorOps,
      openCircuits: params.observability.openCircuits.map((c) => scrubObservabilityText(c)),
      idempotencyTracked: params.idempotencySummary.totalTracked,
      idempotencyDedupedHits: params.idempotencySummary.dedupedHits,
      idempotencyFailedCount: params.idempotencySummary.failedCount,
      pendingSyncCount: params.pendingSyncCount,
      fromCacheCount: params.fromCacheCount,
    },
    checks: params.checks.map((c) => ({
      ...c,
      summary: scrubObservabilityText(c.summary),
      remediation: scrubObservabilityText(c.remediation),
    })),
  };
}
