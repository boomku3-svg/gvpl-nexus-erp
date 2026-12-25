import test from 'node:test';
import assert from 'node:assert/strict';

import {
  HYPERSCALE_LIMITS,
  buildCsvAsync,
  buildNormalizedLookup,
  effectiveTotalCount,
  escapeCsvCell,
  filterProjectedRows,
  formatCompactScaleCount,
  liveWindowLimitFor,
  mergeBoundedWindow,
  supportsSingleFieldOrderByUpdatedAt,
} from '../src/lib/hyperScaleEngine';

test('mergeBoundedWindow enforces strict LRU RAM ceiling and deduplicates across 50,000+ synthetic items', () => {
  const liveTail = Array.from({ length: 300 }, (_, i) => ({ id: `row-${i}`, seq: i }));
  const pagedHistory = Array.from({ length: 50_000 }, (_, i) => ({ id: `row-${i + 250}`, seq: i + 250 }));

  const started = performance.now();
  const { rows, memoryCapped } = mergeBoundedWindow(liveTail, pagedHistory, (r) => r.id);
  const elapsedMs = performance.now() - started;

  assert.equal(memoryCapped, true);
  assert.equal(rows.length, HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION);
  assert.equal(rows[0].id, 'row-0');
  assert.equal(rows[299].id, 'row-299');
  // Overlap rows 250..299 deduplicated cleanly
  assert.equal(rows[300].id, 'row-300');
  assert.ok(elapsedMs < 250, `Expected <250ms merge time, took ${elapsedMs.toFixed(1)}ms`);
});

test('formatCompactScaleCount handles millions, billions, 10+ trillions, and quadrillions without overflow', () => {
  assert.equal(formatCompactScaleCount(0), '0');
  assert.equal(formatCompactScaleCount(950), '950');
  assert.equal(formatCompactScaleCount(14_500), '14.5K');
  assert.equal(formatCompactScaleCount(2_340_000), '2.34M');
  assert.equal(formatCompactScaleCount(9_870_000_000), '9.87B');
  assert.equal(formatCompactScaleCount(10_500_000_000_000), '10.50T');
  assert.equal(formatCompactScaleCount(1_250_000_000_000_000), '1.25Q');
  assert.equal(formatCompactScaleCount(10_000_000_000_000n), '10.00T');
});

test('effectiveTotalCount resolves 10+ trillion server rollup counters over small RAM window', () => {
  const count = effectiveTotalCount(
    'audit_logs',
    250,
    {
      id: 'global_counters',
      rollupScope: 'GLOBAL',
      counts: { audit_logs: 10_400_000_000_000 },
      sums: {},
    },
    10_400_000_000_000
  );
  assert.equal(count, 10_400_000_000_000);
  assert.equal(formatCompactScaleCount(count), '10.40T');
});

test('filterProjectedRows filters 25,000 rows rapidly for Web Worker zero-lag table search', () => {
  const projected = Array.from({ length: 25_000 }, (_, i) => {
    const party = i % 2 === 0 ? 'bhel' : 'thermax';
    const doc = `po/26-27/${i}`;
    return {
      id: `doc-${i}`,
      searchBlob: `${doc} ${party} a105 valve`,
      colValues: {
        docNo: doc,
        party,
        status: i % 5 === 0 ? 'approved' : 'pending',
      },
    };
  });

  const t0 = performance.now();
  const matches = filterProjectedRows(projected, 'thermax', { status: 'approved' });
  const elapsedMs = performance.now() - t0;

  assert.equal(matches.length, 2_500);
  assert.ok(elapsedMs < 200, `Expected fast worker filter (<200ms), got ${elapsedMs.toFixed(1)}ms`);
});

test('buildCsvAsync preserves numeric values, prevents formula injection, and yields across chunks', async () => {
  assert.equal(escapeCsvCell(125.5), '125.5');
  assert.equal(escapeCsvCell(-40), '-40');
  assert.equal(escapeCsvCell('=CMD|calc'), "'=CMD|calc");
  assert.equal(escapeCsvCell('GVPL, "15mm" Valve'), '"GVPL, ""15mm"" Valve"');

  const rows = Array.from({ length: 1_200 }, (_, i) => [`PO-${i}`, i * 10, '=HYPERLINK("bad")']);
  let lastPct = 0;
  const csv = await buildCsvAsync(['Doc No', 'Qty', 'Note'], rows, 400, (pct) => {
    lastPct = pct;
  });

  assert.equal(lastPct, 100);
  const lines = csv.split('\r\n');
  assert.equal(lines.length, 1_201);
  assert.equal(lines[1], 'PO-0,0,"\'=HYPERLINK(""bad"")"');
});

test('buildNormalizedLookup builds O(N) lookup across 50,000 items in a single pass', () => {
  const items = Array.from({ length: 50_000 }, (_, i) => ({
    id: `it-${i}`,
    itemCode: `CODE-${i}`,
    itemName: `Valve Size ${i}mm`,
  }));

  const t0 = performance.now();
  const map = buildNormalizedLookup(items, (x) => x.itemName, (x) => x.itemCode);
  const elapsedMs = performance.now() - t0;

  assert.equal(map.get('valve size 49999mm')?.id, 'it-49999');
  assert.equal(map.get('code-12345')?.id, 'it-12345');
  assert.ok(elapsedMs < 350, `Expected <350ms O(N) lookup build, took ${elapsedMs.toFixed(1)}ms`);
});

test('liveWindowLimitFor and supportsSingleFieldOrderByUpdatedAt guard Firestore composite index constraints', () => {
  assert.equal(liveWindowLimitFor('audit_logs'), HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS);
  assert.equal(liveWindowLimitFor('purchase_orders'), HYPERSCALE_LIMITS.LIVE_WINDOW_TXNS);
  assert.equal(liveWindowLimitFor('items'), HYPERSCALE_LIMITS.LIVE_WINDOW_MASTERS);
  assert.equal(liveWindowLimitFor('config_masters'), HYPERSCALE_LIMITS.LIVE_WINDOW_CONFIG);

  assert.equal(supportsSingleFieldOrderByUpdatedAt('audit_logs', false), true);
  assert.equal(supportsSingleFieldOrderByUpdatedAt('team_messages', true), false);
  assert.equal(supportsSingleFieldOrderByUpdatedAt('company_info', false), false);
});
