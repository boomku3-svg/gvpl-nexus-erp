import React, { useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  Download,
  Play,
  RefreshCw,
  ShieldCheck,
  XCircle,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { sharedWriteIdempotency } from '../lib/idempotencyGuard';
import { sharedWebObservability } from '../lib/observability';
import { downloadTextFile } from '../lib/phase4Engines';
import {
  buildScrubbedReadinessReport,
  runPreLaunchSmokeChecks,
  type ReadinessReportSnapshot,
  type SmokeCheckResult,
} from '../lib/preLaunchSmokeChecks';
import { sharedJobQueue, type PriorityQueueSnapshot } from '../lib/priorityJobQueue';
import { runSyntheticHealthProbes } from '../lib/crossSystemReconciliation';
import { SAGA_TYPE_LABELS, sharedSagaRecovery } from '../lib/sagaRecoveryEngine';
import { sharedCircuitBreaker } from '../lib/resilientFetch';
import { APP_VERSION } from '../lib/updater';

/**
 * Admin-only Live Reliability Diagnostics & Read-Only End-to-End Smoke Check Panel.
 * Displays p50/p95 latencies, circuit-breaker state, persistent idempotency metrics,
 * background queue stats, and exports a secret-scrubbed JSON readiness report.
 */
export const AdminDiagnosticsPanel: React.FC = () => {
  const {
    isAdmin,
    valveSerials,
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    allSalesDocs,
    pendingSyncCount,
    fromCacheCount,
    webAppSettings,
    syncErrors,
    notify,
  } = useErp();

  const [runningChecks, setRunningChecks] = useState(false);
  const [checks, setChecks] = useState<SmokeCheckResult[]>([]);
  const [lastRunAt, setLastRunAt] = useState<string>('');
  const [queueSnap, setQueueSnap] = useState<PriorityQueueSnapshot>(() => sharedJobQueue.snapshot());
  const [tick, setTick] = useState(0);

  useEffect(() => sharedJobQueue.subscribe(setQueueSnap), []);

  if (!isAdmin) {
    return (
      <div
        className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 text-xs text-[var(--gvpl-text-sec)]"
        data-testid="admin-diagnostics-gated"
      >
        Live Reliability Diagnostics and Pre-Launch Smoke Checks are restricted to verified Plant Admin accounts.
      </div>
    );
  }

  const obsSnap = sharedWebObservability.snapshot(sharedCircuitBreaker.listOpenOrHalfOpen());
  const idemSummary = sharedWriteIdempotency.getSummary();
  const sagaSummary = sharedSagaRecovery.summary();
  const parkedSagas = sharedSagaRecovery.listParkedSagas();
  const probes = runSyntheticHealthProbes({
    obsSnapshot: obsSnap,
    sagaSummary,
    syncErrorCount: Object.keys(syncErrors).length,
    pendingSyncCount,
  });

  const handleRunSmokeChecks = async () => {
    setRunningChecks(true);
    try {
      const results = await runPreLaunchSmokeChecks({
        valveSerials,
        prcOrders: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        salesDocs: allSalesDocs,
        pendingSyncCount,
        fromCacheCount,
        pinLockEnabled: Boolean(webAppSettings.pinLockEnabled && webAppSettings.pinHash),
        syncErrors,
      });
      setChecks(results);
      setLastRunAt(new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' }));
      setTick((t) => t + 1);
      const failCount = results.filter((r) => r.status === 'FAIL').length;
      const warnCount = results.filter((r) => r.status === 'WARN').length;
      if (failCount > 0) {
        notify(`Smoke checks found ${failCount} failure(s) and ${warnCount} warning(s).`, 'error');
      } else {
        notify(`All ${results.length} smoke checks completed (${warnCount} warnings).`, 'success');
      }
    } finally {
      setRunningChecks(false);
    }
  };

  const handleExportReadiness = async () => {
    const activeChecks =
      checks.length > 0
        ? checks
        : await runPreLaunchSmokeChecks({
            valveSerials,
            prcOrders: allPrcOrders,
            outsourceChallans: allOutsourceChallans,
            qcRecords: allQcRecords,
            salesDocs: allSalesDocs,
            pendingSyncCount,
            fromCacheCount,
            pinLockEnabled: Boolean(webAppSettings.pinLockEnabled && webAppSettings.pinHash),
            syncErrors,
          });
    if (checks.length === 0) setChecks(activeChecks);

    sharedJobQueue.enqueue(
      {
        title: 'Export Pre-Launch Readiness Report',
        category: 'DIAGNOSTICS',
        priority: 'HIGH',
        initialDetail: 'Scrubbing telemetry & invariants...',
      },
      async (ctx) => {
        ctx.reportProgress(40, 'Compiling readiness metrics...');
        await ctx.yieldToUi();
        const report: ReadinessReportSnapshot = buildScrubbedReadinessReport({
          appVersion: APP_VERSION,
          observability: sharedWebObservability.snapshot(sharedCircuitBreaker.listOpenOrHalfOpen()),
          idempotencySummary: sharedWriteIdempotency.getSummary(),
          pendingSyncCount,
          fromCacheCount,
          checks: activeChecks,
        });
        ctx.reportProgress(85, 'Writing JSON report...');
        await ctx.yieldToUi();
        downloadTextFile(
          `gvpl-readiness-report-${new Date().toISOString().slice(0, 10)}.json`,
          JSON.stringify(report, null, 2),
          'application/json'
        );
        ctx.reportProgress(100, 'Readiness report exported');
        notify('Secret-scrubbed pre-launch readiness report downloaded.', 'success');
      }
    );
  };

  const statusPill = (st: SmokeCheckResult['status']) => {
    if (st === 'PASS') {
      return (
        <span className="inline-flex items-center gap-1 rounded bg-emerald-100 dark:bg-emerald-950/60 px-2 py-0.5 font-mono text-[10px] font-extrabold text-emerald-800 dark:text-emerald-200">
          <CheckCircle2 className="h-3 w-3" /> PASS
        </span>
      );
    }
    if (st === 'WARN') {
      return (
        <span className="inline-flex items-center gap-1 rounded bg-amber-100 dark:bg-amber-950/60 px-2 py-0.5 font-mono text-[10px] font-extrabold text-amber-800 dark:text-amber-200">
          <AlertTriangle className="h-3 w-3" /> WARN
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded bg-rose-100 dark:bg-rose-950/60 px-2 py-0.5 font-mono text-[10px] font-extrabold text-rose-800 dark:text-rose-200">
        <XCircle className="h-3 w-3" /> FAIL
      </span>
    );
  };

  return (
    <div
      className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4"
      data-testid="admin-diagnostics-panel"
      data-refresh-tick={tick}
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
            <Activity className="h-4 w-4" />
          </div>
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              Live Reliability Diagnostics &amp; Pre-Launch Smoke Checks (Admin)
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Real-time latency, idempotency deduplication, queue health, and non-destructive factory invariant verification.
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            disabled={runningChecks}
            onClick={() => void handleRunSmokeChecks()}
            data-testid="run-smoke-checks-btn"
            className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold hover:opacity-95 disabled:opacity-50"
          >
            {runningChecks ? <RefreshCw className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
            {runningChecks ? 'Running Checks...' : 'Run Smoke Checks'}
          </button>
          <button
            type="button"
            onClick={() => void handleExportReadiness()}
            data-testid="export-readiness-report-btn"
            className="inline-flex items-center gap-1.5 min-h-[38px] px-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <Download className="w-3.5 h-3.5" /> Export Readiness JSON
          </button>
        </div>
      </div>

      {/* Live Health Metrics Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5 text-xs">
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Latency p50 / p95 / p99
          </div>
          <div className="mt-1 font-mono text-sm font-bold tabular-nums text-[var(--gvpl-text)]">
            {obsSnap.p50Ms} / {obsSnap.p95Ms} / {obsSnap.p99Ms} ms
          </div>
          <div className="text-[10px] text-[var(--gvpl-text-sec)]">
            {obsSnap.totalOps} ops | {obsSnap.recentSpans.length} spans | {obsSnap.errorOps} err
          </div>
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Idempotency Shield
          </div>
          <div className="mt-1 font-mono text-sm font-bold tabular-nums text-[var(--gvpl-accent)]">
            {idemSummary.dedupedHits} Duplicates Blocked
          </div>
          <div className="text-[10px] text-[var(--gvpl-text-sec)]">
            {idemSummary.totalTracked} tracked | {idemSummary.failedCount} failed
          </div>
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Bulkhead Queue &amp; Lag
          </div>
          <div className="mt-1 font-mono text-sm font-bold tabular-nums text-[var(--gvpl-text)]">
            {queueSnap.activeCount} Run / {queueSnap.queuedCount} Q ({queueSnap.maxQueueLagMs}ms)
          </div>
          <div className="text-[10px] text-[var(--gvpl-text-sec)]">
            C:{queueSnap.laneCounts.CRITICAL} I:{queueSnap.laneCounts.INTERACTIVE} B:{queueSnap.laneCounts.BACKGROUND}
          </div>
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Circuits &amp; Sync
          </div>
          <div
            className={`mt-1 font-mono text-sm font-bold tabular-nums ${
              obsSnap.openCircuits.length > 0 || Object.keys(syncErrors).length > 0
                ? 'text-amber-600 dark:text-amber-400'
                : 'text-emerald-700 dark:text-emerald-300'
            }`}
          >
            {obsSnap.openCircuits.length === 0 && Object.keys(syncErrors).length === 0
              ? 'All Nominal'
              : `${obsSnap.openCircuits.length} Open / ${Object.keys(syncErrors).length} Sync Err`}
          </div>
          <div className="text-[10px] text-[var(--gvpl-text-sec)]">
            Pending writes: {pendingSyncCount} | Cached: {fromCacheCount}
          </div>
        </div>
      </div>

      {/* Synthetic Health Probes & Saga Recovery Queue */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-3 text-xs">
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-1.5">
          <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Synthetic Health Probes ({obsSnap.listenerHealth.activeListeners} active / {obsSnap.listenerHealth.staleListeners} stale listeners)
          </div>
          {probes.map((probe) => (
            <div key={probe.id} className="flex items-center justify-between gap-2 py-0.5">
              <span className="font-medium text-[var(--gvpl-text)] truncate">{probe.name}</span>
              <span
                className={`font-mono text-[10px] font-bold shrink-0 ${
                  probe.status === 'FAIL'
                    ? 'text-rose-600 dark:text-rose-400'
                    : probe.status === 'WARN'
                      ? 'text-amber-600 dark:text-amber-400'
                      : 'text-emerald-700 dark:text-emerald-300'
                }`}
              >
                {probe.status} &middot; {probe.detail}
              </span>
            </div>
          ))}
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-1.5">
          <div className="flex items-center justify-between">
            <span className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
              Saga Recovery Queue ({sagaSummary.totalParked} parked)
            </span>
            <span className="font-mono text-[10px] text-[var(--gvpl-text-sec)]">
              {sagaSummary.needsManualCompensation} manual / {sagaSummary.resolvedCount} resolved
            </span>
          </div>
          {parkedSagas.length === 0 ? (
            <div className="text-[11px] text-[var(--gvpl-text-sec)] py-1">
              No compensated or failed multi-step sagas parked.
            </div>
          ) : (
            <div className="space-y-1 max-h-28 overflow-y-auto">
              {parkedSagas.map((s) => (
                <div key={s.sagaId} className="flex items-center justify-between gap-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1.5">
                  <div className="min-w-0">
                    <div className="font-semibold text-[var(--gvpl-text)] truncate">
                      {SAGA_TYPE_LABELS[s.type]} &middot; {s.referenceId}
                    </div>
                    <div className="text-[10px] text-[var(--gvpl-text-sec)] truncate">{s.errorSummary}</div>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      sharedSagaRecovery.markResolved(s.sagaId);
                      setTick((t) => t + 1);
                      notify(`Marked saga ${s.referenceId} resolved.`, 'success');
                    }}
                    className="shrink-0 px-2 py-1 rounded border border-[var(--gvpl-border)] text-[10px] font-semibold hover:border-[var(--gvpl-accent)]"
                  >
                    Resolve
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Smoke Check Results */}
      {checks.length === 0 ? (
        <div className="rounded-lg border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 text-center text-xs text-[var(--gvpl-text-sec)] flex flex-col items-center gap-1.5">
          <ShieldCheck className="h-5 w-5 text-[var(--gvpl-accent)]" />
          <div>Click &ldquo;Run Smoke Checks&rdquo; to execute all 6 non-destructive pre-launch checks.</div>
        </div>
      ) : (
        <div className="space-y-2">
          <div className="flex items-center justify-between text-[11px] text-[var(--gvpl-text-meta)]">
            <span className="font-bold uppercase tracking-wider">Smoke-Check Suite Results ({checks.length})</span>
            {lastRunAt && <span className="font-mono">Last verified: {lastRunAt}</span>}
          </div>
          <div className="divide-y divide-[var(--gvpl-border)] rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            {checks.map((c) => (
              <div key={c.id} className="flex flex-wrap items-start justify-between gap-2 px-3.5 py-2.5 text-xs">
                <div className="min-w-0 flex-1 space-y-0.5">
                  <div className="flex flex-wrap items-center gap-2">
                    {statusPill(c.status)}
                    <span className="font-bold text-[var(--gvpl-text)]">{c.name}</span>
                    <span className="font-mono text-[10px] text-[var(--gvpl-text-meta)]">
                      [{c.category}] {c.durationMs}ms
                    </span>
                  </div>
                  <div className="text-[var(--gvpl-text-sec)]">{c.summary}</div>
                  {c.status !== 'PASS' && (
                    <div className="text-[11px] font-medium text-amber-700 dark:text-amber-300">
                      Action: {c.remediation}
                    </div>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
