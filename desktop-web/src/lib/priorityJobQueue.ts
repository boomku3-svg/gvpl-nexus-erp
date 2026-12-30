/**
 * Client-side Priority Background Job Queue (Spark-Compatible, Zero Server Queues).
 * Runs heavy tasks (bulk CSV/JSON exports, MTC/IBR bundles, archive indexing)
 * cooperatively with HIGH > NORMAL > LOW scheduling, progress reporting,
 * cancellation tokens, and retry support so the UI never freezes.
 */

export type JobBulkheadLane = 'CRITICAL' | 'INTERACTIVE' | 'BACKGROUND';
export type JobPriority = 'HIGH' | 'NORMAL' | 'LOW';
export type BackgroundJobStatus = 'queued' | 'running' | 'completed' | 'failed' | 'cancelled';

export interface BackgroundJobContext {
  signal: { aborted: boolean };
  reportProgress: (pct: number, detail?: string) => void;
  yieldToUi: () => Promise<void>;
}

export interface BackgroundJobRecord {
  id: string;
  seq: number;
  title: string;
  category: string;
  priority: JobPriority;
  lane: JobBulkheadLane;
  status: BackgroundJobStatus;
  progressPct: number;
  detail: string;
  attempts: number;
  createdAtMs: number;
  startedAtMs?: number;
  completedAtMs?: number;
  queueLagMs?: number;
  error?: string;
}

export interface PriorityQueueSnapshot {
  jobs: BackgroundJobRecord[];
  activeCount: number;
  queuedCount: number;
  completedCount: number;
  failedCount: number;
  laneCounts: Record<JobBulkheadLane, number>;
  avgQueueLagMs: number;
  maxQueueLagMs: number;
}

type JobExecutor = (ctx: BackgroundJobContext) => Promise<void>;

const LANE_WEIGHT: Record<JobBulkheadLane, number> = {
  CRITICAL: 3,
  INTERACTIVE: 2,
  BACKGROUND: 1,
};

const PRIORITY_TO_LANE: Record<JobPriority, JobBulkheadLane> = {
  HIGH: 'CRITICAL',
  NORMAL: 'INTERACTIVE',
  LOW: 'BACKGROUND',
};

const PRIORITY_WEIGHT: Record<JobPriority, number> = {
  HIGH: 3,
  NORMAL: 2,
  LOW: 1,
};

const MAX_RETAINED_DONE = 25;

export function yieldToMainThread(): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, 0);
  });
}

export class PriorityBackgroundJobQueue {
  private readonly jobs = new Map<string, BackgroundJobRecord>();
  private readonly executors = new Map<string, JobExecutor>();
  private readonly abortFlags = new Map<string, { aborted: boolean }>();
  private readonly listeners = new Set<(snap: PriorityQueueSnapshot) => void>();
  private running = false;
  private seqCounter = 0;

  subscribe(listener: (snap: PriorityQueueSnapshot) => void): () => void {
    this.listeners.add(listener);
    listener(this.snapshot());
    return () => {
      this.listeners.delete(listener);
    };
  }

  private emit(): void {
    const snap = this.snapshot();
    for (const listener of this.listeners) {
      try {
        listener(snap);
      } catch {
        // ignore observer errors
      }
    }
  }

  snapshot(): PriorityQueueSnapshot {
    const list = Array.from(this.jobs.values()).sort((a, b) => {
      const aActive = a.status === 'running' ? 2 : a.status === 'queued' ? 1 : 0;
      const bActive = b.status === 'running' ? 2 : b.status === 'queued' ? 1 : 0;
      if (aActive !== bActive) return bActive - aActive;
      if (aActive === 1 && PRIORITY_WEIGHT[a.priority] !== PRIORITY_WEIGHT[b.priority]) {
        return PRIORITY_WEIGHT[b.priority] - PRIORITY_WEIGHT[a.priority];
      }
      return b.createdAtMs - a.createdAtMs || b.seq - a.seq;
    });
    const queued = list.filter((j) => j.status === 'queued');
    const lags = list.filter((j) => typeof j.queueLagMs === 'number').map((j) => j.queueLagMs ?? 0);
    return {
      jobs: list,
      activeCount: list.filter((j) => j.status === 'running').length,
      queuedCount: queued.length,
      completedCount: list.filter((j) => j.status === 'completed').length,
      failedCount: list.filter((j) => j.status === 'failed').length,
      laneCounts: {
        CRITICAL: queued.filter((j) => j.lane === 'CRITICAL').length,
        INTERACTIVE: queued.filter((j) => j.lane === 'INTERACTIVE').length,
        BACKGROUND: queued.filter((j) => j.lane === 'BACKGROUND').length,
      },
      avgQueueLagMs: lags.length ? Math.round(lags.reduce((a, b) => a + b, 0) / lags.length) : 0,
      maxQueueLagMs: lags.length ? Math.max(...lags) : 0,
    };
  }

  enqueue(
    params: {
      title: string;
      category?: string;
      priority?: JobPriority;
      lane?: JobBulkheadLane;
      initialDetail?: string;
      autoStart?: boolean;
    },
    executor: JobExecutor
  ): string {
    this.seqCounter += 1;
    const id = `job_${Date.now()}_${this.seqCounter}`;
    const priority: JobPriority = params.priority || 'NORMAL';
    const record: BackgroundJobRecord = {
      id,
      seq: this.seqCounter,
      title: params.title.trim() || 'Background Task',
      category: params.category?.trim() || 'EXPORT',
      priority,
      lane: params.lane || PRIORITY_TO_LANE[priority],
      status: 'queued',
      progressPct: 0,
      detail: params.initialDetail?.trim() || 'Queued',
      attempts: 0,
      createdAtMs: Date.now(),
    };
    this.jobs.set(id, record);
    this.executors.set(id, executor);
    this.pruneDone();
    this.emit();
    if (params.autoStart !== false) {
      void this.drain();
    }
    return id;
  }

  cancelJob(jobId: string): boolean {
    const job = this.jobs.get(jobId);
    if (!job) return false;
    if (job.status === 'queued') {
      this.jobs.set(jobId, {
        ...job,
        status: 'cancelled',
        detail: 'Cancelled before start',
        completedAtMs: Date.now(),
      });
      this.emit();
      return true;
    }
    if (job.status === 'running') {
      const flag = this.abortFlags.get(jobId);
      if (flag) flag.aborted = true;
      this.jobs.set(jobId, {
        ...job,
        detail: 'Cancelling...',
      });
      this.emit();
      return true;
    }
    return false;
  }

  retryJob(jobId: string, autoStart = true): boolean {
    const job = this.jobs.get(jobId);
    const exec = this.executors.get(jobId);
    if (!job || !exec) return false;
    if (job.status !== 'failed' && job.status !== 'cancelled') return false;
    this.jobs.set(jobId, {
      ...job,
      status: 'queued',
      progressPct: 0,
      detail: 'Re-queued for retry',
      error: undefined,
      completedAtMs: undefined,
    });
    this.emit();
    if (autoStart) {
      void this.drain();
    }
    return true;
  }

  clearFinished(): number {
    let removed = 0;
    for (const [id, job] of this.jobs.entries()) {
      if (job.status === 'completed' || job.status === 'failed' || job.status === 'cancelled') {
        this.jobs.delete(id);
        this.executors.delete(id);
        this.abortFlags.delete(id);
        removed += 1;
      }
    }
    if (removed > 0) this.emit();
    return removed;
  }

  private pickNextQueued(): BackgroundJobRecord | null {
    let best: BackgroundJobRecord | null = null;
    for (const job of this.jobs.values()) {
      if (job.status !== 'queued') continue;
      if (!best) {
        best = job;
        continue;
      }
      const lDiff = LANE_WEIGHT[job.lane] - LANE_WEIGHT[best.lane];
      const pDiff = PRIORITY_WEIGHT[job.priority] - PRIORITY_WEIGHT[best.priority];
      if (lDiff > 0 || (lDiff === 0 && pDiff > 0) || (lDiff === 0 && pDiff === 0 && job.seq < best.seq)) {
        best = job;
      }
    }
    return best;
  }

  private pruneDone(): void {
    const done = Array.from(this.jobs.values())
      .filter((j) => j.status === 'completed' || j.status === 'failed' || j.status === 'cancelled')
      .sort((a, b) => (a.completedAtMs || a.createdAtMs) - (b.completedAtMs || b.createdAtMs));
    if (done.length <= MAX_RETAINED_DONE) return;
    const excess = done.length - MAX_RETAINED_DONE;
    for (let i = 0; i < excess; i += 1) {
      this.jobs.delete(done[i].id);
      this.executors.delete(done[i].id);
      this.abortFlags.delete(done[i].id);
    }
  }

  /**
   * Executes queued jobs strictly in priority order (HIGH > NORMAL > LOW).
   * Public so callers and tests can await deterministic completion.
   */
  async drain(): Promise<void> {
    if (this.running) return;
    this.running = true;
    try {
      while (true) {
        const next = this.pickNextQueued();
        if (!next) break;
        const exec = this.executors.get(next.id);
        if (!exec) {
          this.jobs.delete(next.id);
          continue;
        }
        const flag = { aborted: false };
        this.abortFlags.set(next.id, flag);
        const startedAtMs = Date.now();
        this.jobs.set(next.id, {
          ...next,
          status: 'running',
          attempts: next.attempts + 1,
          startedAtMs,
          queueLagMs: Math.max(0, startedAtMs - next.createdAtMs),
          detail: 'Running...',
        });
        this.emit();

        try {
          await exec({
            signal: flag,
            reportProgress: (pct: number, detail?: string) => {
              const curr = this.jobs.get(next.id);
              if (!curr || curr.status !== 'running') return;
              this.jobs.set(next.id, {
                ...curr,
                progressPct: Math.max(0, Math.min(100, Math.round(pct))),
                detail: detail !== undefined ? detail : curr.detail,
              });
              this.emit();
            },
            yieldToUi: yieldToMainThread,
          });
          const latest = this.jobs.get(next.id);
          if (latest) {
            if (flag.aborted) {
              this.jobs.set(next.id, {
                ...latest,
                status: 'cancelled',
                detail: 'Cancelled by user',
                completedAtMs: Date.now(),
              });
            } else {
              this.jobs.set(next.id, {
                ...latest,
                status: 'completed',
                progressPct: 100,
                detail: latest.detail === 'Running...' ? 'Completed' : latest.detail,
                completedAtMs: Date.now(),
              });
            }
          }
        } catch (err) {
          const latest = this.jobs.get(next.id);
          if (latest) {
            const msg = err instanceof Error ? err.message : String(err || 'Job failed');
            this.jobs.set(next.id, {
              ...latest,
              status: flag.aborted ? 'cancelled' : 'failed',
              detail: flag.aborted ? 'Cancelled' : 'Failed',
              error: flag.aborted ? undefined : msg.slice(0, 160),
              completedAtMs: Date.now(),
            });
          }
        } finally {
          this.abortFlags.delete(next.id);
          this.pruneDone();
          this.emit();
        }
      }
    } finally {
      this.running = false;
    }
  }
}

export const sharedJobQueue = new PriorityBackgroundJobQueue();
