import test from 'node:test';
import assert from 'node:assert/strict';

import {
  isSealedBrowserSecret,
  loadWebVaultSecret,
  saveWebVaultSecret,
  sealBrowserSecret,
  unsealBrowserSecret,
} from '../src/lib/webSecretVault';
import { CircuitBreakerOpenError, CircuitBreakerRegistry } from '../src/lib/resilientFetch';
import { WriteIdempotencyGuard, buildWriteFingerprint } from '../src/lib/idempotencyGuard';
import { ActionRateLimiter } from '../src/lib/rateLimiter';
import { sanitizeImageDataUrl } from '../src/lib/printSanitizer';
import { clampDebounceDelay } from '../src/lib/useDebouncedValue';
import {
  ObservabilityTracker,
  computePercentile,
  scrubObservabilityText,
} from '../src/lib/observability';
import { verifyBackupBundleIntegrity } from '../src/lib/appSettingsEngine';

function createMemoryStorage(): Storage {
  const map = new Map<string, string>();
  return {
    get length() {
      return map.size;
    },
    clear() {
      map.clear();
    },
    getItem(key: string) {
      return map.has(key) ? map.get(key)! : null;
    },
    key(index: number) {
      return Array.from(map.keys())[index] ?? null;
    },
    removeItem(key: string) {
      map.delete(key);
    },
    setItem(key: string, value: string) {
      map.set(key, String(value));
    },
  };
}

test('webSecretVault seals secrets, hides plaintext, and preserves legacy plaintext reads', () => {
  const store = createMemoryStorage();
  const rawToken = 'nvapi-secret-test-1234567890abcdef';
  const sealed = sealBrowserSecret(rawToken, store);

  assert.equal(isSealedBrowserSecret(sealed), true);
  assert.notEqual(sealed, rawToken);
  assert.equal(sealed.includes('nvapi-secret'), false);
  assert.equal(unsealBrowserSecret(sealed, store), rawToken);

  saveWebVaultSecret('slot_github', 'ghp_TestToken9876543210', store);
  assert.equal(isSealedBrowserSecret(store.getItem('slot_github')), true);
  assert.equal(loadWebVaultSecret('slot_github', store), 'ghp_TestToken9876543210');

  // Legacy plaintext compatibility
  assert.equal(unsealBrowserSecret('AIzaLegacyPlaintextKey12345', store), 'AIzaLegacyPlaintextKey12345');
  assert.equal(sealBrowserSecret('   ', store), '');
});

test('CircuitBreakerRegistry transitions CLOSED -> OPEN -> HALF_OPEN -> CLOSED deterministically', () => {
  let now = 1_000;
  const breaker = new CircuitBreakerRegistry(() => now);

  assert.equal(breaker.getState('gdrive', 30_000), 'CLOSED');
  breaker.recordFailure('gdrive', 'HTTP 503', 3);
  breaker.recordFailure('gdrive', 'HTTP 503', 3);
  assert.equal(breaker.getState('gdrive', 30_000), 'CLOSED');

  breaker.recordFailure('gdrive', 'HTTP 503', 3);
  assert.equal(breaker.getState('gdrive', 30_000), 'OPEN');
  assert.throws(() => breaker.assertCanRequest('gdrive', 30_000), CircuitBreakerOpenError);
  assert.equal(breaker.listOpenOrHalfOpen(30_000).length, 1);

  now += 31_000;
  assert.equal(breaker.getState('gdrive', 30_000), 'HALF_OPEN');
  breaker.recordSuccess('gdrive');
  assert.equal(breaker.getState('gdrive', 30_000), 'CLOSED');
  assert.equal(breaker.listOpenOrHalfOpen(30_000).length, 0);
});

test('WriteIdempotencyGuard deduplicates parallel and rapid repeat writes while ignoring timestamp fields', async () => {
  let now = 10_000;
  const guard = new WriteIdempotencyGuard(() => now);
  let executions = 0;

  const fp1 = buildWriteFingerprint('store_transactions', undefined, {
    docNo: 'GRN-001',
    qty: 50,
    updatedAt: 1,
    memberUids: ['u1'],
  });
  const fp2 = buildWriteFingerprint('store_transactions', undefined, {
    docNo: 'GRN-001',
    qty: 50,
    updatedAt: 999,
    memberUids: ['u1', 'u2'],
  });
  assert.equal(fp1, fp2);

  const [first, second] = await Promise.all([
    guard.runDeduped(fp1, 1500, async () => {
      executions += 1;
      await new Promise((r) => setTimeout(r, 10));
      return 'doc-created-1';
    }),
    guard.runDeduped(fp1, 1500, async () => {
      executions += 1;
      return 'doc-should-not-run';
    }),
  ]);
  assert.equal(executions, 1);
  assert.equal(first.targetId, 'doc-created-1');
  assert.equal(first.deduplicated, false);
  assert.equal(second.targetId, 'doc-created-1');
  assert.equal(second.deduplicated, true);

  // Within cooldown window
  now += 500;
  const withinWindow = await guard.runDeduped(fp1, 1500, async () => {
    executions += 1;
    return 'doc-should-not-run';
  });
  assert.equal(executions, 1);
  assert.equal(withinWindow.deduplicated, true);

  // After cooldown window expires
  now += 2000;
  const expired = await guard.runDeduped(fp1, 1500, async () => {
    executions += 1;
    return 'doc-created-2';
  });
  assert.equal(executions, 2);
  assert.equal(expired.targetId, 'doc-created-2');
  assert.equal(expired.deduplicated, false);
});

test('ActionRateLimiter blocks rapid bursts and sliding window overflows cleanly', () => {
  let now = 5_000;
  const limiter = new ActionRateLimiter(() => now);
  const opts = { minIntervalMs: 400, maxPerWindow: 3, windowMs: 10_000 };

  assert.equal(limiter.tryAcquire('chat:u1', opts), true);
  // Rapid retry within minIntervalMs
  now += 100;
  assert.equal(limiter.tryAcquire('chat:u1', opts), false);

  now += 400;
  assert.equal(limiter.tryAcquire('chat:u1', opts), true);
  now += 500;
  assert.equal(limiter.tryAcquire('chat:u1', opts), true);
  // 4th message within window blocked even past minIntervalMs
  now += 500;
  assert.equal(limiter.tryAcquire('chat:u1', opts), false);

  // Window expires
  now += 10_500;
  assert.equal(limiter.tryAcquire('chat:u1', opts), true);
});

test('sanitizeImageDataUrl permits safe raster data URLs/HTTPS and blocks SVG/XSS vectors', () => {
  assert.equal(sanitizeImageDataUrl('data:image/png;base64,iVBORw0KGgo='), 'data:image/png;base64,iVBORw0KGgo=');
  assert.equal(sanitizeImageDataUrl('data:image/webp;base64,UklGRh4='), 'data:image/webp;base64,UklGRh4=');
  assert.equal(sanitizeImageDataUrl('https://cdn.example.com/stamp.png'), 'https://cdn.example.com/stamp.png');

  assert.equal(sanitizeImageDataUrl('data:image/svg+xml;base64,PHN2Zz4='), '');
  assert.equal(sanitizeImageDataUrl('javascript:alert(1)'), '');
  assert.equal(sanitizeImageDataUrl('data:image/png;base64,AAA" onerror="alert(1)'), '');
});

test('clampDebounceDelay clamps delay safely across valid and invalid inputs', () => {
  assert.equal(clampDebounceDelay(-50), 0);
  assert.equal(clampDebounceDelay(Number.NaN), 0);
  assert.equal(clampDebounceDelay(280), 280);
  assert.equal(clampDebounceDelay(9000), 2000);
});

test('ObservabilityTracker computes p50/p95 latencies, slow-op counts, and redacts secrets', () => {
  const tracker = new ObservabilityTracker(800);
  [50, 100, 150, 200, 250, 300, 350, 400, 900, 1200].forEach((ms, i) => {
    tracker.recordOperation(
      'firestore:save:items',
      ms,
      i !== 9,
      i === 9 ? 'Bearer supersecretjwt.token.here AIzaSyTestKey123456789012345' : ''
    );
  });

  assert.equal(computePercentile([10, 20, 30, 40, 50], 50), 30);
  assert.equal(computePercentile([], 95), 0);

  const snap = tracker.snapshot(['github:OPEN']);
  assert.equal(snap.totalOps, 10);
  assert.equal(snap.errorOps, 1);
  assert.equal(snap.slowOps, 2); // 900ms & 1200ms >= 800ms
  assert.equal(snap.p50Ms, 250);
  assert.equal(snap.p95Ms, 1200);
  assert.deepEqual(snap.openCircuits, ['github:OPEN']);
  assert.equal(snap.recentEvents.length, 2);
  assert.equal(scrubObservabilityText('AIzaSyTestKey123456789012345'), '[REDACTED]');
  assert.equal(snap.recentEvents[0].detail.includes('AIzaSy'), false);
  assert.equal(snap.recentEvents[0].detail.includes('supersecretjwt'), false);
});

test('verifyBackupBundleIntegrity validates clean backups and flags malformed rows', () => {
  const validJson = JSON.stringify({
    app: 'GVPL Nexus ERP',
    schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
    collections: {
      items: [{ _id: 'itm-1', itemCode: 'GV-01', itemName: 'Ball Valve' }],
      prcs: [{ _id: 'prc-1', prcNo: 'PRC-001' }],
    },
  });
  const okReport = verifyBackupBundleIntegrity(validJson);
  assert.equal(okReport.valid, true);
  assert.equal(okReport.malformedDocs, 0);
  assert.equal(okReport.totalDocuments, 2);
  assert.equal(okReport.verifiedCollections, 2);

  const corruptJson = JSON.stringify({
    app: 'GVPL Nexus ERP',
    schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
    collections: {
      items: [{ _id: 'itm-1' }, 'corrupted-string-entry', ['nested-array']],
    },
  });
  const badReport = verifyBackupBundleIntegrity(corruptJson);
  assert.equal(badReport.valid, false);
  assert.equal(badReport.malformedDocs, 2);
  assert.ok(badReport.errors.length >= 2);
});
