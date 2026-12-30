/**
 * Structured client-side telemetry & latency tracker for GVPL Nexus ERP (Web/Desktop).
 * Computes rolling p50 / p95 latencies, flags slow operations (>= 800ms),
 * redacts secrets from event logs, and reports open circuit breakers cleanly.
 */
import { scrubSensitiveSecrets } from './enterpriseSecurityGuards';

export const SLOW_OP_THRESHOLD_MS = 800;
const MAX_SAMPLES = 80;
const MAX_EVENTS = 40;

export interface TraceSpanRecord {
  traceId: string;
  spanName: string;
  durationMs: number;
  ok: boolean;
  timestamp: string;
  attributes: Record<string, string>;
}

export interface ListenerHealthSummary {
  activeListeners: number;
  staleListeners: number;
  staleNames: string[];
}

export interface ObservabilityEvent {
  timestamp: string;
  operation: string;
  durationMs: number;
  ok: boolean;
  slow: boolean;
  detail: string;
  traceId?: string;
}

export interface OperationLatencySummary {
  operation: string;
  count: number;
  errors: number;
  slowCount: number;
  p50Ms: number;
  p95Ms: number;
  p99Ms: number;
  maxMs: number;
}

export interface ObservabilitySnapshot {
  totalOps: number;
  errorOps: number;
  slowOps: number;
  p50Ms: number;
  p95Ms: number;
  p99Ms: number;
  slowThresholdMs: number;
  operations: OperationLatencySummary[];
  recentEvents: ObservabilityEvent[];
  recentSpans: TraceSpanRecord[];
  openCircuits: string[];
  listenerHealth: ListenerHealthSummary;
}

export function scrubObservabilityText(raw: string): string {
  return scrubSensitiveSecrets(raw).slice(0, 180);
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
  private readonly spans: TraceSpanRecord[] = [];
  private readonly listenerHeartbeats = new Map<string, number>();
  private spanCounter = 0;
  private totalOps = 0;
  private errorOps = 0;
  private slowOps = 0;
  private readonly slowThresholdMs: number;

  constructor(slowThresholdMs: number = SLOW_OP_THRESHOLD_MS) {
    this.slowThresholdMs = Math.max(50, slowThresholdMs);
  }

  recordListenerHeartbeat(listenerName: string, nowMs: number = Date.now()): void {
    const clean = (listenerName || '').trim().slice(0, 64);
    if (!clean) return;
    this.listenerHeartbeats.set(clean, nowMs);
  }

  recordSpan(params: {
    spanName: string;
    durationMs: number;
    ok: boolean;
    traceId?: string;
    attributes?: Record<string, string>;
    detail?: string;
  }): TraceSpanRecord {
    this.spanCounter += 1;
    const cleanTrace =
      (params.traceId || '').trim() ||
      `gvpl-${Date.now().toString(16)}-${this.spanCounter.toString(16).padStart(4, '0')}`;
    const cleanSpan = (params.spanName || 'erp.op').trim().slice(0, 64) || 'erp.op';
    const dur = Math.max(0, Math.round(Number.isFinite(params.durationMs) ? params.durationMs : 0));
    const scrubbedAttrs: Record<string, string> = {};
    for (const [k, v] of Object.entries(params.attributes || {}).slice(0, 8)) {
      scrubbedAttrs[k.slice(0, 32)] = scrubObservabilityText(v).slice(0, 80);
    }
    const rec: TraceSpanRecord = {
      traceId: cleanTrace,
      spanName: cleanSpan,
      durationMs: dur,
      ok: params.ok,
      timestamp: new Date().toISOString().slice(11, 19),
      attributes: scrubbedAttrs,
    };
    this.spans.unshift(rec);
    if (this.spans.length > MAX_EVENTS) {
      this.spans.pop();
    }
    this.recordOperation(cleanSpan, dur, params.ok, params.detail || '', cleanTrace);
    return rec;
  }

  recordOperation(operation: string, durationMs: number, ok: boolean, detail = '', traceId = ''): void {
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
        traceId: traceId || undefined,
      });
      if (this.events.length > MAX_EVENTS) {
        this.events.pop();
      }
    }
  }

  snapshot(
    openCircuits: string[] = [],
    nowMs: number = Date.now(),
    staleListenerThresholdMs = 120_000
  ): ObservabilitySnapshot {
    const operations: OperationLatencySummary[] = Array.from(this.buckets.entries())
      .map(([operation, b]) => ({
        operation,
        count: b.count,
        errors: b.errors,
        slowCount: b.slowCount,
        p50Ms: computePercentile(b.samples, 50),
        p95Ms: computePercentile(b.samples, 95),
        p99Ms: computePercentile(b.samples, 99),
        maxMs: b.maxMs,
      }))
      .sort((a, b) => b.p95Ms - a.p95Ms);

    const staleNames = Array.from(this.listenerHeartbeats.entries())
      .filter(([, lastMs]) => nowMs - lastMs > staleListenerThresholdMs)
      .map(([name]) => name)
      .sort();

    return {
      totalOps: this.totalOps,
      errorOps: this.errorOps,
      slowOps: this.slowOps,
      p50Ms: computePercentile(this.globalSamples, 50),
      p95Ms: computePercentile(this.globalSamples, 95),
      p99Ms: computePercentile(this.globalSamples, 99),
      slowThresholdMs: this.slowThresholdMs,
      operations,
      recentEvents: [...this.events],
      recentSpans: [...this.spans],
      openCircuits: [...openCircuits],
      listenerHealth: {
        activeListeners: this.listenerHeartbeats.size,
        staleListeners: staleNames.length,
        staleNames,
      },
    };
  }

  reset(): void {
    this.buckets.clear();
    this.globalSamples.length = 0;
    this.events.length = 0;
    this.spans.length = 0;
    this.listenerHeartbeats.clear();
    this.totalOps = 0;
    this.errorOps = 0;
    this.slowOps = 0;
  }
}

export const sharedWebObservability = new ObservabilityTracker();
