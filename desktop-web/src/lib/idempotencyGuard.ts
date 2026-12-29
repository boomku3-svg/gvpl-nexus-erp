/**
 * Persistent Idempotency Guard with Retry Status Tracking.
 * Prevents double-clicks, flaky Wi-Fi retries, and post-refresh re-submits from
 * creating duplicate GRNs, Valve Serials, Vendor DCs, or Dispatches.
 */

export type IdempotencyStatus =
  | 'pending'
  | 'retrying'
  | 'succeeded'
  | 'deduplicated'
  | 'failed';

export interface IdempotencyLedgerEntry {
  key: string;
  targetId: string;
  status: IdempotencyStatus;
  attempts: number;
  updatedAtMs: number;
  lastError?: string;
}

export interface IdempotencySummary {
  totalTracked: number;
  inFlightCount: number;
  succeededCount: number;
  failedCount: number;
  dedupedHits: number;
  recentEntries: IdempotencyLedgerEntry[];
}

export interface PersistentIdempotencyOptions {
  storageKey?: string;
  maxEntries?: number;
  ttlMs?: number;
  disablePersistence?: boolean;
}

const DEFAULT_STORAGE_KEY = 'gvpl_idempotency_ledger_v1';
const DEFAULT_MAX_ENTRIES = 200;
const DEFAULT_TTL_MS = 24 * 60 * 60 * 1000;

export class WriteIdempotencyGuard {
  private readonly inFlight = new Map<string, Promise<string>>();
  private readonly entries = new Map<string, IdempotencyLedgerEntry>();
  private readonly now: () => number;
  private readonly storageKey: string;
  private readonly maxEntries: number;
  private readonly ttlMs: number;
  private readonly persistEnabled: boolean;
  private dedupedHits = 0;

  constructor(
    nowProvider: () => number = () => Date.now(),
    options: PersistentIdempotencyOptions = {}
  ) {
    this.now = nowProvider;
    this.storageKey = options.storageKey || DEFAULT_STORAGE_KEY;
    this.maxEntries = Math.max(10, options.maxEntries ?? DEFAULT_MAX_ENTRIES);
    this.ttlMs = Math.max(1000, options.ttlMs ?? DEFAULT_TTL_MS);
    this.persistEnabled = !options.disablePersistence && typeof localStorage !== 'undefined';
    this.hydrate();
  }

  private hydrate(): void {
    if (!this.persistEnabled) return;
    try {
      const raw = localStorage.getItem(this.storageKey);
      if (!raw) return;
      const parsed = JSON.parse(raw) as IdempotencyLedgerEntry[];
      if (!Array.isArray(parsed)) return;
      const now = this.now();
      for (const entry of parsed) {
        if (
          entry &&
          typeof entry.key === 'string' &&
          typeof entry.updatedAtMs === 'number' &&
          now - entry.updatedAtMs <= this.ttlMs
        ) {
          // Anything left as pending/retrying across a hard page crash becomes failed so operator can explicitly retry safely.
          const normalizedStatus: IdempotencyStatus =
            entry.status === 'pending' || entry.status === 'retrying'
              ? 'failed'
              : entry.status;
          this.entries.set(entry.key, {
            ...entry,
            status: normalizedStatus,
            lastError:
              normalizedStatus === 'failed' && !entry.lastError
                ? 'Interrupted before confirmation'
                : entry.lastError,
          });
        }
      }
      this.enforceCap();
    } catch {
      // ignore corrupted or unavailable localStorage
    }
  }

  private persist(): void {
    if (!this.persistEnabled) return;
    try {
      const list = Array.from(this.entries.values())
        .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
        .slice(0, this.maxEntries);
      localStorage.setItem(this.storageKey, JSON.stringify(list));
    } catch {
      // degrade gracefully when browser quota is full
    }
  }

  private enforceCap(): void {
    const cutoff = this.now() - this.ttlMs;
    for (const [k, v] of this.entries.entries()) {
      if (v.updatedAtMs < cutoff) {
        this.entries.delete(k);
      }
    }
    if (this.entries.size <= this.maxEntries) return;
    const sorted = Array.from(this.entries.values()).sort(
      (a, b) => a.updatedAtMs - b.updatedAtMs
    );
    const excess = this.entries.size - this.maxEntries;
    for (let i = 0; i < excess; i += 1) {
      this.entries.delete(sorted[i].key);
    }
  }

  private pruneSucceededWindow(windowMs: number): void {
    const cutoff = this.now() - Math.max(windowMs, this.ttlMs);
    for (const [k, v] of this.entries.entries()) {
      if (v.updatedAtMs < cutoff) {
        this.entries.delete(k);
      }
    }
  }

  async runDeduped(
    key: string,
    windowMs: number,
    fn: () => Promise<string>
  ): Promise<{ targetId: string; deduplicated: boolean }> {
    const res = await this.runWithRetry(key, windowMs, fn, { maxRetries: 0 });
    return { targetId: res.targetId, deduplicated: res.deduplicated };
  }

  async runWithRetry(
    key: string,
    windowMs: number,
    fn: () => Promise<string>,
    options: {
      maxRetries?: number;
      onStatusChange?: (status: IdempotencyStatus, attempt: number) => void;
    } = {}
  ): Promise<{
    targetId: string;
    deduplicated: boolean;
    status: IdempotencyStatus;
    attempts: number;
  }> {
    const existingFlight = this.inFlight.get(key);
    if (existingFlight) {
      this.dedupedHits += 1;
      options.onStatusChange?.('deduplicated', 1);
      const targetId = await existingFlight;
      return { targetId, deduplicated: true, status: 'deduplicated', attempts: 1 };
    }

    this.pruneSucceededWindow(windowMs);
    const existing = this.entries.get(key);
    if (
      existing &&
      (existing.status === 'succeeded' || existing.status === 'deduplicated') &&
      existing.targetId &&
      this.now() - existing.updatedAtMs <= windowMs
    ) {
      this.dedupedHits += 1;
      const updated: IdempotencyLedgerEntry = {
        ...existing,
        status: 'deduplicated',
        updatedAtMs: this.now(),
      };
      this.entries.set(key, updated);
      this.persist();
      options.onStatusChange?.('deduplicated', existing.attempts);
      return {
        targetId: existing.targetId,
        deduplicated: true,
        status: 'deduplicated',
        attempts: existing.attempts,
      };
    }

    const maxRetries = Math.max(0, Math.min(3, options.maxRetries ?? 0));
    let attempts = 0;

    const workPromise = (async () => {
      let lastErr: unknown = null;
      while (attempts <= maxRetries) {
        attempts += 1;
        const stepStatus: IdempotencyStatus = attempts === 1 ? 'pending' : 'retrying';
        this.entries.set(key, {
          key,
          targetId: '',
          status: stepStatus,
          attempts,
          updatedAtMs: this.now(),
        });
        this.persist();
        options.onStatusChange?.(stepStatus, attempts);
        try {
          const targetId = await fn();
          this.entries.set(key, {
            key,
            targetId,
            status: 'succeeded',
            attempts,
            updatedAtMs: this.now(),
          });
          this.enforceCap();
          this.persist();
          options.onStatusChange?.('succeeded', attempts);
          return targetId;
        } catch (err) {
          lastErr = err;
          if (attempts > maxRetries) {
            const msg = err instanceof Error ? err.message : String(err || 'Write failed');
            this.entries.set(key, {
              key,
              targetId: '',
              status: 'failed',
              attempts,
              updatedAtMs: this.now(),
              lastError: msg.slice(0, 140),
            });
            this.enforceCap();
            this.persist();
            options.onStatusChange?.('failed', attempts);
            throw err;
          }
        }
      }
      throw lastErr;
    })();

    this.inFlight.set(key, workPromise);
    try {
      const targetId = await workPromise;
      return { targetId, deduplicated: false, status: 'succeeded', attempts };
    } finally {
      this.inFlight.delete(key);
    }
  }

  getEntry(key: string): IdempotencyLedgerEntry | null {
    return this.entries.get(key) ?? null;
  }

  clearFailed(key: string): void {
    const existing = this.entries.get(key);
    if (existing && existing.status === 'failed') {
      this.entries.delete(key);
      this.persist();
    }
  }

  getSummary(): IdempotencySummary {
    const recent = Array.from(this.entries.values())
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
    return {
      totalTracked: recent.length,
      inFlightCount: this.inFlight.size,
      succeededCount: recent.filter((e) => e.status === 'succeeded' || e.status === 'deduplicated').length,
      failedCount: recent.filter((e) => e.status === 'failed').length,
      dedupedHits: this.dedupedHits,
      recentEntries: recent.slice(0, 15),
    };
  }

  clear(): void {
    this.inFlight.clear();
    this.entries.clear();
    this.dedupedHits = 0;
    if (this.persistEnabled) {
      try {
        localStorage.removeItem(this.storageKey);
      } catch {
        // ignore
      }
    }
  }
}

export function buildWriteFingerprint(collectionName: string, id: string | undefined, payload: Record<string, unknown>): string {
  const keys = Object.keys(payload).sort();
  const parts: string[] = [collectionName, id || 'NEW'];
  for (let i = 0; i < keys.length; i += 1) {
    const k = keys[i];
    if (k === 'updatedAt' || k === 'createdAt' || k === 'memberUids') continue;
    const v = payload[k];
    const strVal = typeof v === 'string' ? v.slice(0, 120) : JSON.stringify(v);
    parts.push(`${k}=${strVal ?? ''}`);
  }
  const joined = parts.join('|');
  let hash = 2166136261;
  for (let i = 0; i < joined.length; i += 1) {
    hash ^= joined.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return `${collectionName}:${id || 'NEW'}:${(hash >>> 0).toString(16)}`;
}

export const sharedWriteIdempotency = new WriteIdempotencyGuard();
