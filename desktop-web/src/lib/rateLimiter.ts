/**
 * Client-side sliding-window & minimum-interval rate limiter to protect
 * chat messages, audit logs, and external API probes from accidental floods.
 */
export class ActionRateLimiter {
  private readonly buckets = new Map<string, { lastAt: number; timestamps: number[] }>();
  private readonly now: () => number;

  constructor(nowProvider: () => number = () => Date.now()) {
    this.now = nowProvider;
  }

  tryAcquire(
    key: string,
    opts?: { minIntervalMs?: number; maxPerWindow?: number; windowMs?: number }
  ): boolean {
    const minIntervalMs = opts?.minIntervalMs ?? 400;
    const maxPerWindow = opts?.maxPerWindow ?? 20;
    const windowMs = opts?.windowMs ?? 60_000;
    const now = this.now();

    let bucket = this.buckets.get(key);
    if (!bucket) {
      bucket = { lastAt: 0, timestamps: [] };
      this.buckets.set(key, bucket);
    }

    if (minIntervalMs > 0 && bucket.lastAt > 0 && now - bucket.lastAt < minIntervalMs) {
      return false;
    }

    while (bucket.timestamps.length > 0 && now - bucket.timestamps[0] > windowMs) {
      bucket.timestamps.shift();
    }

    if (bucket.timestamps.length >= maxPerWindow) {
      return false;
    }

    bucket.lastAt = now;
    bucket.timestamps.push(now);
    return true;
  }

  reset(key?: string): void {
    if (key) {
      this.buckets.delete(key);
    } else {
      this.buckets.clear();
    }
  }
}

export const sharedWebRateLimiter = new ActionRateLimiter();
