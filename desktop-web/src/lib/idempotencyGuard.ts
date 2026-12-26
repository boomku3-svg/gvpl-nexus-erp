/**
 * Idempotency guard preventing double-clicks, rapid re-submits, or retried saves
 * from creating duplicate documents in Firestore (e.g., GRNs, Stock Issues, Challans, Invoices).
 */

export class WriteIdempotencyGuard {
  private readonly inFlight = new Map<string, Promise<string>>();
  private readonly recentCompleted = new Map<string, { targetId: string; completedAtMs: number }>();
  private readonly now: () => number;

  constructor(nowProvider: () => number = () => Date.now()) {
    this.now = nowProvider;
  }

  private prune(windowMs: number): void {
    const cutoff = this.now() - windowMs;
    for (const [k, v] of this.recentCompleted.entries()) {
      if (v.completedAtMs < cutoff) {
        this.recentCompleted.delete(k);
      }
    }
  }

  async runDeduped(
    key: string,
    windowMs: number,
    fn: () => Promise<string>
  ): Promise<{ targetId: string; deduplicated: boolean }> {
    const existingFlight = this.inFlight.get(key);
    if (existingFlight) {
      const targetId = await existingFlight;
      return { targetId, deduplicated: true };
    }

    this.prune(windowMs);
    const recent = this.recentCompleted.get(key);
    if (recent && this.now() - recent.completedAtMs <= windowMs) {
      return { targetId: recent.targetId, deduplicated: true };
    }

    const promise = fn();
    this.inFlight.set(key, promise);
    try {
      const targetId = await promise;
      this.recentCompleted.set(key, { targetId, completedAtMs: this.now() });
      return { targetId, deduplicated: false };
    } finally {
      this.inFlight.delete(key);
    }
  }

  clear(): void {
    this.inFlight.clear();
    this.recentCompleted.clear();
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
