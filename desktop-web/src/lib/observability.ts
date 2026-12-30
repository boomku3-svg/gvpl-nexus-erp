/**
 * Structured client-side telemetry & latency tracker for GVPL Nexus ERP (Web/Desktop).
 * Computes rolling p50 / p95 latencies, flags slow operations (>= 800ms),
 * redacts secrets from event logs, and reports open circuit breakers cleanly.
 */

export const SLOW_OP_THRESHOLD_MS = 800;
const MAX_SAMPLES = 80;
const MAX_EVENTS = 40;

export interface ObservabilityEvent {
  timestamp: string;
  operation: string;
  durationMs: number;
  ok: boolean;
  slow: boolean;
  detail: string;
}

export interface OperationLatencySummary {
  operation: string;
  count: number;
  errors: number;
  slowCount: number;
  p50Ms: number;
  p95Ms: number;
  maxMs: number;
}

export interface ObservabilitySnapshot {
  totalOps: number;
  errorOps: number;
  slowOps: number;
  p50Ms: number;
  p95Ms: number;
  slowThresholdMs: number;
  operations: OperationLatencySummary[];
  recentEvents: ObservabilityEvent[];
  openCircuits: string[];
}

export function scrubObservabilityText(raw: string): string {
  return String(raw || '')
    .replace(/AIza[0-9A-Za-z\-_]{20,}/g, '[REDACTED]')
    .replace(/nvapi-[0-9A-Za-z\-_]{16,}/g, '[REDACTED]')
    .replace(/github_pat_[0-9A-Za-z_]{16,}/g, '[REDACTED]')
    .replace(/ghp_[0-9A-Za-z]{16,}/g, '[REDACTED]')
    .replace(/sk-or-v1-[0-9A-Za-z\-_]{8,}/g, '[REDACTED]')
    .replace(/sk-or-[0-9A-Za-z\-_]{8,}/g, '[REDACTED]')
    .replace(/sk-[0-9A-Za-z\-_]{16,}/g, '[REDACTED]')
    .replace(/(Bearer\s+)[A-Za-z0-9._\-]{12,}/gi, '$1[REDACTED]')
    .slice(0, 180);
}

export function computePercentile(samples: readonly number[], percentile: number): number {
  if (samples.length === 0) return 0;
  const sorted = [...samples].filter((n) => Number.isFinite(n) && n >= 0).sort((a, b) => a - b);
  if (sorted.length === 0) return 0;
  const clampedPct = Math.max(0, Math.min(100, percentile));
  if (clampedPct === 0) return Math.round(sorted[0]);
  const rank = Math.max(1, Math.ceil((clampedPct / 100) * sorted.length));
  return Math.round(sorted[Math.min(sorted.length - 1, rank - 1)]);
}

interface MetricBucket {
  count: number;
  errors: number;
  slowCount: number;
  maxMs: number;
  samples: number[];
}

export class ObservabilityTracker {
  private readonly buckets = new Map<string, MetricBucket>();
  private readonly globalSamples: number[] = [];
  private readonly events: ObservabilityEvent[] = [];
  private totalOps = 0;
  private errorOps = 0;
  private slowOps = 0;
  private readonly slowThresholdMs: number;

  constructor(slowThresholdMs: number = SLOW_OP_THRESHOLD_MS) {
    this.slowThresholdMs = Math.max(50, slowThresholdMs);
  }

  recordOperation(operation: string, durationMs: number, ok: boolean, detail = ''): void {
    const cleanOp = (operation || 'unknown').trim().slice(0, 64) || 'unknown';
    const dur = Math.max(0, Math.round(Number.isFinite(durationMs) ? durationMs : 0));
    const isSlow = dur >= this.slowThresholdMs;

    this.totalOps += 1;
    if (!ok) this.errorOps += 1;
    if (isSlow) this.slowOps += 1;

    this.globalSamples.push(dur);
    if (this.globalSamples.length > MAX_SAMPLES) {
      this.globalSamples.shift();
    }

    let bucket = this.buckets.get(cleanOp);
    if (!bucket) {
      bucket = { count: 0, errors: 0, slowCount: 0, maxMs: 0, samples: [] };
      this.buckets.set(cleanOp, bucket);
    }
    bucket.count += 1;
    if (!ok) bucket.errors += 1;
    if (isSlow) bucket.slowCount += 1;
    if (dur > bucket.maxMs) bucket.maxMs = dur;
    bucket.samples.push(dur);
    if (bucket.samples.length > MAX_SAMPLES) {
      bucket.samples.shift();
    }

    if (!ok || isSlow) {
      this.events.unshift({
        timestamp: new Date().toISOString().slice(11, 19),
        operation: cleanOp,
        durationMs: dur,
        ok,
        slow: isSlow,
        detail: scrubObservabilityText(detail),
      });
      if (this.events.length > MAX_EVENTS) {
        this.events.pop();
      }
    }
  }

  snapshot(openCircuits: string[] = []): ObservabilitySnapshot {
    const operations: OperationLatencySummary[] = Array.from(this.buckets.entries())
      .map(([operation, b]) => ({
        operation,
        count: b.count,
        errors: b.errors,
        slowCount: b.slowCount,
        p50Ms: computePercentile(b.samples, 50),
        p95Ms: computePercentile(b.samples, 95),
        maxMs: b.maxMs,
      }))
      .sort((a, b) => b.p95Ms - a.p95Ms);

    return {
      totalOps: this.totalOps,
      errorOps: this.errorOps,
      slowOps: this.slowOps,
      p50Ms: computePercentile(this.globalSamples, 50),
      p95Ms: computePercentile(this.globalSamples, 95),
      slowThresholdMs: this.slowThresholdMs,
      operations,
      recentEvents: [...this.events],
      openCircuits: [...openCircuits],
    };
  }

  reset(): void {
    this.buckets.clear();
    this.globalSamples.length = 0;
    this.events.length = 0;
    this.totalOps = 0;
    this.errorOps = 0;
    this.slowOps = 0;
  }
}

export const sharedWebObservability = new ObservabilityTracker();
