/**
 * Phase 2 Performance, Caching, Pagination, Media Scaling & 30-Day Archive Policy Helpers.
 * Zero external dependencies — safe for Web, Electron, Web Workers, and Node unit tests.
 */

export const PHASE2_PERF_DEFAULTS = {
  TABLE_PAGE_SIZE: 50,
  SEARCH_DEBOUNCE_MS: 300,
  ARCHIVE_AFTER_DISPATCH_DAYS: 30,
  WEBP_MAX_DIMENSION_PX: 1280,
  WEBP_DEFAULT_QUALITY: 0.78,
  CACHE_DEFAULT_TTL_MS: 60_000,
  CACHE_STALE_FALLBACK_MS: 300_000,
  CACHE_MAX_ENTRIES: 200,
} as const;

export interface CacheStats {
  hits: number;
  misses: number;
  coalesced: number;
  staleFallbacks: number;
  evictions: number;
  size: number;
  hitRatePercent: number;
}

interface CacheEntry<T> {
  value: T;
  expiresAtMs: number;
  storedAtMs: number;
}

/**
 * Bounded LRU TTL cache with single-flight in-flight request deduplication (stampede protection).
 * Concurrent callers requesting the same key share one underlying fetch promise.
 */
export class SingleFlightTtlCache<T = unknown> {
  private readonly entries = new Map<string, CacheEntry<T>>();
  private readonly inFlight = new Map<string, Promise<T>>();
  private readonly defaultTtlMs: number;
  private readonly staleWhileErrorMs: number;
  private readonly maxEntries: number;
  private hits = 0;
  private misses = 0;
  private coalesced = 0;
  private staleFallbacks = 0;
  private evictions = 0;

  constructor(options?: {
    defaultTtlMs?: number;
    staleWhileErrorMs?: number;
    maxEntries?: number;
  }) {
    this.defaultTtlMs = Math.max(0, options?.defaultTtlMs ?? PHASE2_PERF_DEFAULTS.CACHE_DEFAULT_TTL_MS);
    this.staleWhileErrorMs = Math.max(0, options?.staleWhileErrorMs ?? PHASE2_PERF_DEFAULTS.CACHE_STALE_FALLBACK_MS);
    this.maxEntries = Math.max(1, Math.floor(options?.maxEntries ?? PHASE2_PERF_DEFAULTS.CACHE_MAX_ENTRIES));
  }

  getFresh(key: string, nowMs: number = Date.now()): T | undefined {
    const entry = this.entries.get(key);
    if (!entry) return undefined;
    if (nowMs >= entry.expiresAtMs) return undefined;
    // Touch LRU order
    this.entries.delete(key);
    this.entries.set(key, entry);
    return entry.value;
  }

  set(key: string, value: T, ttlMs: number = this.defaultTtlMs, nowMs: number = Date.now()): void {
    if (this.entries.has(key)) {
      this.entries.delete(key);
    }
    this.entries.set(key, {
      value,
      storedAtMs: nowMs,
      expiresAtMs: nowMs + Math.max(0, ttlMs),
    });
    while (this.entries.size > this.maxEntries) {
      const oldestKey = this.entries.keys().next().value;
      if (oldestKey === undefined) break;
      this.entries.delete(oldestKey);
      this.evictions += 1;
    }
  }

  async getOrLoad(
    key: string,
    loader: () => Promise<T>,
    options?: { ttlMs?: number; nowMs?: number }
  ): Promise<T> {
    const nowMs = options?.nowMs ?? Date.now();
    const fresh = this.getFresh(key, nowMs);
    if (fresh !== undefined) {
      this.hits += 1;
      return fresh;
    }

    const existingPromise = this.inFlight.get(key);
    if (existingPromise) {
      this.coalesced += 1;
      return existingPromise;
    }

    this.misses += 1;
    const ttlMs = options?.ttlMs ?? this.defaultTtlMs;
    const pending = Promise.resolve()
      .then(() => loader())
      .then((value) => {
        this.set(key, value, ttlMs, options?.nowMs ?? Date.now());
        return value;
      })
      .catch((err) => {
        const stale = this.entries.get(key);
        const checkMs = options?.nowMs ?? Date.now();
        if (stale && checkMs - stale.storedAtMs <= this.staleWhileErrorMs) {
          this.staleFallbacks += 1;
          return stale.value;
        }
        throw err;
      })
      .finally(() => {
        this.inFlight.delete(key);
      });

    this.inFlight.set(key, pending);
    return pending;
  }

  invalidate(key: string): void {
    this.entries.delete(key);
  }

  invalidatePrefix(prefix: string): number {
    let removed = 0;
    for (const key of Array.from(this.entries.keys())) {
      if (key.startsWith(prefix)) {
        this.entries.delete(key);
        removed += 1;
      }
    }
    return removed;
  }

  clear(): void {
    this.entries.clear();
    this.inFlight.clear();
  }

  getStats(): CacheStats {
    const total = this.hits + this.misses + this.coalesced;
    const hitRate = total > 0 ? Math.round(((this.hits + this.coalesced) / total) * 1000) / 10 : 0;
    return {
      hits: this.hits,
      misses: this.misses,
      coalesced: this.coalesced,
      staleFallbacks: this.staleFallbacks,
      evictions: this.evictions,
      size: this.entries.size,
      hitRatePercent: hitRate,
    };
  }
}

export const sharedErpPerfCache = new SingleFlightTtlCache<unknown>();

const MS_PER_DAY = 86_400_000;

/**
 * Parses YYYY-MM-DD (or ISO datetime prefix) or dd-MM-yyyy into UTC midnight epoch ms.
 * Returns null if the input is blank or invalid.
 */
export function parseDateToUtcDayMs(raw?: string | null): number | null {
  const s = String(raw || '').trim();
  if (!s) return null;

  const isoMatch = /^(\d{4})-(\d{2})-(\d{2})/.exec(s);
  if (isoMatch) {
    const y = Number(isoMatch[1]);
    const m = Number(isoMatch[2]);
    const d = Number(isoMatch[3]);
    if (m < 1 || m > 12 || d < 1 || d > 31) return null;
    const ms = Date.UTC(y, m - 1, d);
    const dt = new Date(ms);
    if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== m - 1 || dt.getUTCDate() !== d) return null;
    return ms;
  }

  const dmyMatch = /^(\d{2})[-/](\d{2})[-/](\d{4})$/.exec(s);
  if (dmyMatch) {
    const d = Number(dmyMatch[1]);
    const m = Number(dmyMatch[2]);
    const y = Number(dmyMatch[3]);
    if (m < 1 || m > 12 || d < 1 || d > 31) return null;
    const ms = Date.UTC(y, m - 1, d);
    const dt = new Date(ms);
    if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== m - 1 || dt.getUTCDate() !== d) return null;
    return ms;
  }

  return null;
}

export type OrderArchiveBucket = 'ACTIVE' | 'COMPLETED_RECENT' | 'ARCHIVED';

export interface OrderArchiveEvaluation {
  bucket: OrderArchiveBucket;
  isArchived: boolean;
  lastDispatchDate: string;
  daysSinceLastDispatch: number | null;
  daysUntilArchive: number | null;
}

/**
 * Evaluates whether a Sales Order should remain active, stay in recent completed orders,
 * or be automatically classified into the 30-day post-dispatch Completed Archive.
 * Non-destructive: never deletes or mutates order records.
 */
export function evaluateOrderArchiveStatus(params: {
  isFullyCompleted: boolean;
  dispatchDates: Array<string | null | undefined>;
  nowMs?: number;
  archiveAfterDays?: number;
}): OrderArchiveEvaluation {
  const archiveDays = Math.max(1, Math.floor(params.archiveAfterDays ?? PHASE2_PERF_DEFAULTS.ARCHIVE_AFTER_DISPATCH_DAYS));
  const nowMs = params.nowMs ?? Date.now();
  const nowDate = new Date(nowMs);
  const todayUtcMs = Date.UTC(nowDate.getUTCFullYear(), nowDate.getUTCMonth(), nowDate.getUTCDate());

  let latestMs: number | null = null;
  let latestLabel = '';
  for (let i = 0; i < params.dispatchDates.length; i += 1) {
    const candidate = String(params.dispatchDates[i] || '').trim();
    const parsed = parseDateToUtcDayMs(candidate);
    if (parsed !== null && (latestMs === null || parsed > latestMs)) {
      latestMs = parsed;
      const dt = new Date(parsed);
      latestLabel = `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, '0')}-${String(dt.getUTCDate()).padStart(2, '0')}`;
    }
  }

  if (!params.isFullyCompleted) {
    return {
      bucket: 'ACTIVE',
      isArchived: false,
      lastDispatchDate: latestLabel,
      daysSinceLastDispatch: latestMs === null ? null : Math.max(0, Math.floor((todayUtcMs - latestMs) / MS_PER_DAY)),
      daysUntilArchive: null,
    };
  }

  if (latestMs === null) {
    return {
      bucket: 'COMPLETED_RECENT',
      isArchived: false,
      lastDispatchDate: '',
      daysSinceLastDispatch: null,
      daysUntilArchive: archiveDays,
    };
  }

  const daysSince = Math.max(0, Math.floor((todayUtcMs - latestMs) / MS_PER_DAY));
  if (daysSince >= archiveDays) {
    return {
      bucket: 'ARCHIVED',
      isArchived: true,
      lastDispatchDate: latestLabel,
      daysSinceLastDispatch: daysSince,
      daysUntilArchive: 0,
    };
  }

  return {
    bucket: 'COMPLETED_RECENT',
    isArchived: false,
    lastDispatchDate: latestLabel,
    daysSinceLastDispatch: daysSince,
    daysUntilArchive: archiveDays - daysSince,
  };
}

export interface PaginationSlice {
  page: number;
  pageSize: number;
  totalItems: number;
  totalPages: number;
  startIndex: number;
  endIndex: number;
  displayStart: number;
  displayEnd: number;
}

export function computePaginationSlice(
  totalItems: number,
  requestedPage: number,
  pageSize: number = PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE
): PaginationSlice {
  const safeTotal = Math.max(0, Math.floor(totalItems));
  const safePageSize = Math.max(1, Math.floor(pageSize));
  const totalPages = Math.max(1, Math.ceil(safeTotal / safePageSize));
  const page = Math.max(1, Math.min(totalPages, Math.floor(requestedPage || 1)));
  const startIndex = (page - 1) * safePageSize;
  const endIndex = Math.min(startIndex + safePageSize, safeTotal);
  return {
    page,
    pageSize: safePageSize,
    totalItems: safeTotal,
    totalPages,
    startIndex,
    endIndex,
    displayStart: safeTotal === 0 ? 0 : startIndex + 1,
    displayEnd: endIndex,
  };
}

export interface ScaledDimensions {
  width: number;
  height: number;
  scaled: boolean;
}

export function computeScaledImageDimensions(
  width: number,
  height: number,
  maxDimensionPx: number = PHASE2_PERF_DEFAULTS.WEBP_MAX_DIMENSION_PX
): ScaledDimensions {
  const w = Math.max(1, Math.round(width || 1));
  const h = Math.max(1, Math.round(height || 1));
  const cap = Math.max(64, Math.round(maxDimensionPx || PHASE2_PERF_DEFAULTS.WEBP_MAX_DIMENSION_PX));
  const longest = Math.max(w, h);
  if (longest <= cap) {
    return { width: w, height: h, scaled: false };
  }
  const ratio = cap / longest;
  return {
    width: Math.max(1, Math.round(w * ratio)),
    height: Math.max(1, Math.round(h * ratio)),
    scaled: true,
  };
}
