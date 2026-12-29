import React, { useEffect, useState } from 'react';
import { Layers, RefreshCw, RotateCcw, Trash2, X } from 'lucide-react';
import {
  sharedJobQueue,
  type BackgroundJobRecord,
  type PriorityQueueSnapshot,
} from '../lib/priorityJobQueue';

/**
 * Compact header button + slide-over queue panel showing background exports,
 * MTC bundle generation, and bulk jobs with priority badges, live progress bars,
 * cancel buttons, and retry controls.
 */
export const BackgroundJobsControl: React.FC = () => {
  const [snap, setSnap] = useState<PriorityQueueSnapshot>(() => sharedJobQueue.snapshot());
  const [open, setOpen] = useState(false);

  useEffect(() => sharedJobQueue.subscribe(setSnap), []);

  const totalPending = snap.activeCount + snap.queuedCount;

  const badgeClass = (job: BackgroundJobRecord) => {
    switch (job.status) {
      case 'running':
        return 'bg-blue-100 text-blue-800 dark:bg-blue-950/60 dark:text-blue-200';
      case 'queued':
        return 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300';
      case 'completed':
        return 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-200';
      case 'failed':
        return 'bg-rose-100 text-rose-800 dark:bg-rose-950/60 dark:text-rose-200';
      case 'cancelled':
        return 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-200';
    }
  };

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        title="Priority Background Job Queue"
        data-testid="background-jobs-btn"
        className={`relative inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-semibold transition-colors ${
          totalPending > 0
            ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]'
        }`}
      >
        {totalPending > 0 ? (
          <RefreshCw className="w-3.5 h-3.5 animate-spin" />
        ) : (
          <Layers className="w-3.5 h-3.5 text-[var(--gvpl-text-sec)]" />
        )}
        <span className="hidden xl:inline">Jobs</span>
        {totalPending > 0 && (
          <span className="rounded-full bg-[var(--gvpl-accent)] px-1.5 py-0 text-[10px] font-bold text-white">
            {totalPending}
          </span>
        )}
      </button>

      {open && (
        <div
          className="fixed inset-0 z-[85] flex items-start justify-end bg-slate-950/50 p-4 pt-16"
          role="dialog"
          aria-modal="true"
          aria-label="Priority Background Job Queue"
          data-testid="background-jobs-drawer"
          onClick={() => setOpen(false)}
        >
          <div
            className="flex max-h-[80vh] w-full max-w-md flex-col overflow-hidden rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-4 py-3">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
                  Priority Background Job Queue
                </h3>
                <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                  {snap.activeCount} running | {snap.queuedCount} queued | {snap.completedCount} completed
                </p>
              </div>
              <div className="flex items-center gap-1.5">
                {snap.jobs.some((j) => j.status === 'completed' || j.status === 'failed' || j.status === 'cancelled') && (
                  <button
                    type="button"
                    onClick={() => sharedJobQueue.clearFinished()}
                    title="Clear finished jobs"
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
                  >
                    <Trash2 className="h-3 w-3" /> Clear
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setOpen(false)}
                  aria-label="Close job queue"
                  className="rounded-lg p-1 text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)]"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto p-3 space-y-2">
              {snap.jobs.length === 0 ? (
                <div className="rounded-lg border border-dashed border-[var(--gvpl-border)] p-6 text-center text-xs text-[var(--gvpl-text-sec)]">
                  No background exports or bundle jobs queued. Bulk CSV exports and readiness reports run here without freezing your screen.
                </div>
              ) : (
                snap.jobs.map((job) => (
                  <div
                    key={job.id}
                    className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2 text-xs"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-0 font-mono text-[9px] font-bold text-[var(--gvpl-text-sec)]">
                            {job.priority}
                          </span>
                          <span className={`rounded px-1.5 py-0 font-mono text-[9px] font-extrabold uppercase ${badgeClass(job)}`}>
                            {job.status}
                          </span>
                          <span className="truncate font-bold text-[var(--gvpl-text)]">{job.title}</span>
                        </div>
                        <div className="mt-0.5 text-[11px] text-[var(--gvpl-text-sec)]">
                          {job.detail}
                        </div>
                        {job.error && (
                          <div className="mt-0.5 text-[11px] text-rose-600 dark:text-rose-400">
                            {job.error}
                          </div>
                        )}
                      </div>

                      <div className="flex shrink-0 items-center gap-1">
                        {(job.status === 'queued' || job.status === 'running') && (
                          <button
                            type="button"
                            onClick={() => sharedJobQueue.cancelJob(job.id)}
                            className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-semibold text-rose-600 dark:text-rose-400 hover:border-rose-400"
                          >
                            Cancel
                          </button>
                        )}
                        {(job.status === 'failed' || job.status === 'cancelled') && (
                          <button
                            type="button"
                            onClick={() => sharedJobQueue.retryJob(job.id)}
                            className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-accent)]"
                          >
                            <RotateCcw className="h-3 w-3" /> Retry
                          </button>
                        )}
                      </div>
                    </div>

                    <div className="space-y-1">
                      <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-slate-800">
                        <div
                          className={`h-full transition-[width] duration-150 ${
                            job.status === 'failed'
                              ? 'bg-rose-500'
                              : job.status === 'completed'
                                ? 'bg-emerald-500'
                                : job.status === 'cancelled'
                                  ? 'bg-amber-500'
                                  : 'bg-[var(--gvpl-accent)]'
                          }`}
                          style={{ width: `${job.progressPct}%` }}
                        />
                      </div>
                      <div className="flex justify-between font-mono text-[10px] tabular-nums text-[var(--gvpl-text-meta)]">
                        <span>{job.category} | Attempt {job.attempts || 0}</span>
                        <span>{job.progressPct}%</span>
                      </div>
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}
    </>
  );
};
