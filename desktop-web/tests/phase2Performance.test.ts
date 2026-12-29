import test from 'node:test';
import assert from 'node:assert/strict';
import {
  PHASE2_PERF_DEFAULTS,
  SingleFlightTtlCache,
  computePaginationSlice,
  computeScaledImageDimensions,
  evaluateOrderArchiveStatus,
  parseDateToUtcDayMs,
} from '../src/lib/phase2PerfCache';
import { DEFAULT_SEARCH_DEBOUNCE_MS } from '../src/lib/useDebouncedValue';
import { HYPERSCALE_LIMITS } from '../src/lib/hyperScaleEngine';

test('Phase 2 defaults align to 50 rows/page, 300ms debounce, 30-day archive, and 1280px WebP', () => {
  assert.equal(PHASE2_PERF_DEFAULTS.TABLE_PAGE_SIZE, 50);
  assert.equal(HYPERSCALE_LIMITS.PAGE_SIZE, 50);
  assert.equal(HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS, 100);
  assert.equal(DEFAULT_SEARCH_DEBOUNCE_MS, 300);
  assert.equal(PHASE2_PERF_DEFAULTS.ARCHIVE_AFTER_DISPATCH_DAYS, 30);
  assert.equal(PHASE2_PERF_DEFAULTS.WEBP_MAX_DIMENSION_PX, 1280);
});

test('SingleFlightTtlCache coalesces concurrent requests, serves fresh TTL, falls back to stale on error, and evicts LRU', async () => {
  const cache = new SingleFlightTtlCache<string>({
    defaultTtlMs: 1_000,
    staleWhileErrorMs: 5_000,
    maxEntries: 2,
  });

  let loadCalls = 0;
  const loader = async () => {
    loadCalls += 1;
    await new Promise((resolve) => setTimeout(resolve, 20));
    return `value-${loadCalls}`;
  };

  // 5 concurrent callers share 1 underlying loader call (stampede protection)
  const results = await Promise.all([
    cache.getOrLoad('rollups:global', loader, { nowMs: 1000 }),
    cache.getOrLoad('rollups:global', loader, { nowMs: 1000 }),
    cache.getOrLoad('rollups:global', loader, { nowMs: 1000 }),
    cache.getOrLoad('rollups:global', loader, { nowMs: 1000 }),
    cache.getOrLoad('rollups:global', loader, { nowMs: 1000 }),
  ]);
  assert.equal(loadCalls, 1);
  assert.deepEqual(results, ['value-1', 'value-1', 'value-1', 'value-1', 'value-1']);

  // Fresh TTL hit does not reload
  const freshHit = await cache.getOrLoad('rollups:global', loader, { nowMs: 1500 });
  assert.equal(freshHit, 'value-1');
  assert.equal(loadCalls, 1);

  // Expired TTL + failing loader falls back to stale value inside staleWhileErrorMs
  const staleRes = await cache.getOrLoad(
    'rollups:global',
    async () => {
      throw new Error('network drop');
    },
    { nowMs: 3000 }
  );
  assert.equal(staleRes, 'value-1');

  // Expired beyond staleWhileErrorMs rethrows cleanly
  await assert.rejects(() =>
    cache.getOrLoad(
      'rollups:global',
      async () => {
        throw new Error('offline');
      },
      { nowMs: 9000 }
    )
  );

  // LRU eviction caps size at maxEntries=2
  cache.set('k1', 'v1', 10_000, 1000);
  cache.set('k2', 'v2', 10_000, 1000);
  assert.equal(cache.getFresh('k1', 1000), 'v1'); // touches k1 -> k2 becomes oldest
  cache.set('k3', 'v3', 10_000, 1000);
  assert.equal(cache.getFresh('k2', 1000), undefined);
  assert.equal(cache.getFresh('k1', 1000), 'v1');
  assert.equal(cache.getFresh('k3', 1000), 'v3');
  assert.equal(cache.invalidatePrefix('k'), 2);
});

test('evaluateOrderArchiveStatus enforces exact 30-day post-dispatch archive rule and edge cases', () => {
  const nowMs = Date.UTC(2026, 11, 28, 12, 0, 0); // 2026-12-28

  assert.equal(parseDateToUtcDayMs('2026-11-28'), Date.UTC(2026, 10, 28));
  assert.equal(parseDateToUtcDayMs('28-11-2026'), Date.UTC(2026, 10, 28));
  assert.equal(parseDateToUtcDayMs('2026-02-30'), null);
  assert.equal(parseDateToUtcDayMs(''), null);

  // Active order stays ACTIVE even with old partial dispatch
  const active = evaluateOrderArchiveStatus({
    isFullyCompleted: false,
    dispatchDates: ['2026-01-01'],
    nowMs,
  });
  assert.equal(active.bucket, 'ACTIVE');
  assert.equal(active.isArchived, false);

  // Completed with no dispatch date stays COMPLETED_RECENT safely
  const noDisp = evaluateOrderArchiveStatus({
    isFullyCompleted: true,
    dispatchDates: [],
    nowMs,
  });
  assert.equal(noDisp.bucket, 'COMPLETED_RECENT');
  assert.equal(noDisp.isArchived, false);

  // Day 29 post-dispatch -> COMPLETED_RECENT (1 day remaining)
  const day29 = evaluateOrderArchiveStatus({
    isFullyCompleted: true,
    dispatchDates: ['2026-11-29'],
    nowMs,
  });
  assert.equal(day29.bucket, 'COMPLETED_RECENT');
  assert.equal(day29.isArchived, false);
  assert.equal(day29.daysSinceLastDispatch, 29);
  assert.equal(day29.daysUntilArchive, 1);

  // Day 30 post-dispatch -> ARCHIVED
  const day30 = evaluateOrderArchiveStatus({
    isFullyCompleted: true,
    dispatchDates: ['28-11-2026'],
    nowMs,
  });
  assert.equal(day30.bucket, 'ARCHIVED');
  assert.equal(day30.isArchived, true);
  assert.equal(day30.daysSinceLastDispatch, 30);
  assert.equal(day30.daysUntilArchive, 0);

  // Multiple dispatches use the latest dispatch date
  const multi = evaluateOrderArchiveStatus({
    isFullyCompleted: true,
    dispatchDates: ['2026-09-01', '2026-12-20', '2026-10-15'],
    nowMs,
  });
  assert.equal(multi.lastDispatchDate, '2026-12-20');
  assert.equal(multi.isArchived, false);
  assert.equal(multi.daysSinceLastDispatch, 8);
});

test('computePaginationSlice and computeScaledImageDimensions handle bounds accurately', () => {
  const empty = computePaginationSlice(0, 1);
  assert.equal(empty.totalPages, 1);
  assert.equal(empty.displayStart, 0);
  assert.equal(empty.displayEnd, 0);

  const clamped = computePaginationSlice(125, 99);
  assert.equal(clamped.page, 3);
  assert.equal(clamped.totalPages, 3);
  assert.equal(clamped.startIndex, 100);
  assert.equal(clamped.endIndex, 125);
  assert.equal(clamped.displayStart, 101);
  assert.equal(clamped.displayEnd, 125);

  assert.deepEqual(computeScaledImageDimensions(800, 600), { width: 800, height: 600, scaled: false });
  assert.deepEqual(computeScaledImageDimensions(2560, 1280), { width: 1280, height: 640, scaled: true });
  assert.deepEqual(computeScaledImageDimensions(1920, 3840), { width: 640, height: 1280, scaled: true });
});
