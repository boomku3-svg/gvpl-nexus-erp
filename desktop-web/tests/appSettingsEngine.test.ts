import assert from 'node:assert/strict';
import test from 'node:test';
import {
  DEFAULT_GITHUB_OWNER,
  DEFAULT_WEB_APP_SETTINGS,
  formatCurrencySetting,
  formatExportFilename,
  isQuietHoursActive,
  parseBackupPreview,
  resetWebSettingsCategory,
  shouldAutoLockOnResume,
  validateGithubRepo,
  verifyBackupBundleIntegrity,
  verifyChecksum,
} from '../src/lib/appSettingsEngine.ts';
import {
  extractRestoreEntries,
  isTransientStorageError,
  retryWithBackoff,
  summarizeStorageFailures,
} from '../src/lib/storageTransferHelpers.ts';
import {
  buildMirrorDownloadUrls,
  extractFilenameFromUrl,
  formatTransferBytes,
  getAssetSecurityMeta,
} from '../src/lib/updater.ts';
import {
  DRAFT_STORAGE_PREFIX,
  hasUnsavedFormDrafts,
  listActiveFormDraftKeys,
  setupDraftSafeSwUpdates,
} from '../src/lib/swUpdateGuard.ts';

test('validateGithubRepo accepts valid owner/repo and rejects invalid inputs', () => {
  const ok = validateGithubRepo('boomku3-svg', 'gvpl-nexus-erp');
  assert.equal(ok.ok, true);
  assert.equal(ok.owner, 'boomku3-svg');
  assert.equal(ok.repo, 'gvpl-nexus-erp');

  assert.equal(validateGithubRepo('', 'repo').ok, false);
  assert.equal(validateGithubRepo('a/b', 'repo').ok, false);
  assert.equal(validateGithubRepo('bad owner', 'repo').ok, false);
});

test('verifyChecksum handles skipped, match, and mismatch', () => {
  const h = 'a94a8fe5ccb19ba61c4c0873d391e987982fbbd3';
  assert.equal(verifyChecksum('', h), 'SKIPPED_NO_MANIFEST_HASH');
  assert.equal(verifyChecksum(h.toUpperCase(), h), 'MATCH');
  assert.equal(verifyChecksum(h, '0'.repeat(40)), 'MISMATCH');
  assert.equal(verifyChecksum('short', h), 'MISMATCH');
});

test('isQuietHoursActive handles same-day and overnight windows', () => {
  assert.equal(isQuietHoursActive(true, '22:00', '07:00', 23 * 60), true);
  assert.equal(isQuietHoursActive(true, '22:00', '07:00', 6 * 60), true);
  assert.equal(isQuietHoursActive(true, '22:00', '07:00', 12 * 60), false);
  assert.equal(isQuietHoursActive(true, '09:00', '17:00', 10 * 60), true);
  assert.equal(isQuietHoursActive(true, '09:00', '17:00', 18 * 60), false);
  assert.equal(isQuietHoursActive(false, '22:00', '07:00', 23 * 60), false);
});

test('shouldAutoLockOnResume enforces timeout and PIN state', () => {
  assert.equal(shouldAutoLockOnResume(false, 'h', 0, 5000), false);
  assert.equal(shouldAutoLockOnResume(true, '', 0, 5000), false);
  assert.equal(shouldAutoLockOnResume(true, 'h', 0, 100), true);
  assert.equal(shouldAutoLockOnResume(true, 'h', 5, 4 * 60_000), false);
  assert.equal(shouldAutoLockOnResume(true, 'h', 5, 5 * 60_000), true);
});

test('parseBackupPreview validates schemas and counts', () => {
  const valid = parseBackupPreview(
    JSON.stringify({
      schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
      exportedAt: '2026-12-22',
      collections: {
        items: [{ id: '1' }, { id: '2' }],
        unknown_col: [{ id: 'u' }],
      },
    })
  );
  assert.equal(valid.ok, true);
  assert.equal(valid.totalDocuments, 2);
  assert.equal(valid.warnings.length, 1);

  assert.equal(parseBackupPreview('').ok, false);
  assert.equal(parseBackupPreview('{bad').ok, false);
  assert.equal(parseBackupPreview('{"collections":{"unknown":[{}]}}').ok, false);

  const canonical = parseBackupPreview(
    JSON.stringify({
      schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
      collections: {
        ai_learning_memory: [{ id: 'm1' }],
        ai_config: [{ id: 'main' }],
        audit_logs: [{ id: 'a1' }],
        members: [{ id: 'u1' }],
        ai_learning_rules: [{ id: 'stale' }],
      },
    })
  );
  assert.equal(canonical.ok, true);
  assert.equal(canonical.totalDocuments, 4);
  assert.equal(canonical.warnings.length, 1);
  assert.match(canonical.warnings[0], /ai_learning_rules/);
});

test('resetWebSettingsCategory ALL_SAFE preserves active PIN lock state', () => {
  const custom = {
    ...DEFAULT_WEB_APP_SETTINGS,
    uiScale: 1.15,
    githubRepoOwner: 'other-org',
    pinLockEnabled: true,
    pinHash: 'hash123',
    requirePinForDelete: true,
    requirePinForExport: true,
  };
  const reset = resetWebSettingsCategory(custom, 'ALL_SAFE');
  assert.equal(reset.uiScale, 1.0);
  assert.equal(reset.githubRepoOwner, DEFAULT_GITHUB_OWNER);
  assert.equal(reset.pinLockEnabled, true);
  assert.equal(reset.pinHash, 'hash123');
  assert.equal(reset.requirePinForDelete, true);
  assert.equal(reset.requirePinForExport, true);
});

test('formatExportFilename and formatCurrencySetting respect settings', () => {
  assert.equal(formatExportFilename('GVPL Report', 'csv', true, '2026-12-22'), 'GVPL_Report_2026-12-22.csv');
  assert.equal(formatExportFilename('GVPL Report', 'csv', false, '2026-12-22'), 'GVPL_Report.csv');
  assert.equal(formatCurrencySetting(425000, DEFAULT_WEB_APP_SETTINGS), 'INR 4.25 L');
  assert.equal(
    formatCurrencySetting(425000, { ...DEFAULT_WEB_APP_SETTINGS, maskFinancialValues: true }),
    'INR ****'
  );
});

test('updater helpers build mirrors, extract filenames, lookup checksums, and format bytes', () => {
  const setupUrl = 'https://github.com/boomku3-svg/gvpl-nexus-erp/releases/download/desktop-latest/GVPL-Nexus-ERP-Setup-win-x64.exe?t=123';
  assert.equal(extractFilenameFromUrl(setupUrl), 'GVPL-Nexus-ERP-Setup-win-x64.exe');

  const mirrors = buildMirrorDownloadUrls('https://github.com/boomku3-svg/gvpl-nexus-erp/releases/download/desktop-latest/GVPL-Nexus-ERP-Setup-win-x64.exe');
  assert.equal(mirrors.length, 2);
  assert.ok(mirrors[0].url.startsWith('https://ghfast.top/https://github.com/'));
  assert.equal(buildMirrorDownloadUrls('https://evil.example.com/app.exe').length, 0);

  const manifest = {
    version: '3.0.77',
    buildCode: 3077,
    publishedAt: '2026-12-27',
    releaseNotes: 'Test',
    releasePageUrl: 'https://github.com/boomku3-svg/gvpl-nexus-erp/releases/tag/desktop-latest',
    assetChecksums: {
      'GVPL-Nexus-ERP-Setup-win-x64.exe': {
        sha256: '5e1f282ae57e1f57b3178cf2e4f77a0000000000000000000000000000000000',
        sizeBytes: 102348800,
      },
    },
  };
  const meta = getAssetSecurityMeta(manifest, setupUrl);
  assert.equal(meta?.sizeBytes, 102348800);
  assert.equal(formatTransferBytes(102348800), '97.6 MB');
});

test('parseBackupPreview, verifyBackupBundleIntegrity, and extractRestoreEntries support object-map and array schemas', async () => {
  const mixedBundle = JSON.stringify({
    app: 'GVPL Nexus ERP',
    schemaVersion: 2,
    workspaceId: 'gvpl_main',
    exportedAt: '2026-12-30T00:00:00Z',
    collections: {
      items: {
        item_1: { _id: 'item_1', itemCode: 'GV-100', itemName: 'Gate Valve' },
        item_2: { itemCode: 'GV-200', itemName: 'Globe Valve' },
      },
      parties: [
        { _id: 'p_1', companyName: 'Alpha Valves' },
        { id: 'p_2', companyName: 'Beta Castings' },
      ],
    },
  });

  const preview = parseBackupPreview(mixedBundle);
  assert.equal(preview.ok, true);
  assert.equal(preview.totalDocuments, 4);

  const integrity = verifyBackupBundleIntegrity(mixedBundle);
  assert.equal(integrity.valid, true);
  assert.equal(integrity.verifiedCollections, 2);
  assert.equal(integrity.malformedDocs, 0);

  const malformed = verifyBackupBundleIntegrity(
    JSON.stringify({
      collections: {
        items: { bad_doc: 'not-an-object' },
      },
    })
  );
  assert.equal(malformed.valid, false);
  assert.equal(malformed.malformedDocs, 1);

  const parsedCols = JSON.parse(mixedBundle).collections as Record<string, unknown>;
  const itemEntries = extractRestoreEntries('items', parsedCols.items);
  assert.equal(itemEntries.length, 2);
  assert.equal(itemEntries[0][0], 'item_1');
  assert.equal('_id' in itemEntries[0][1], false);

  const partyEntries = extractRestoreEntries('parties', parsedCols.parties);
  assert.equal(partyEntries.length, 2);
  assert.equal(partyEntries[0][0], 'p_1');
  assert.equal(partyEntries[1][0], 'p_2');

  assert.equal(isTransientStorageError({ code: 'permission-denied', message: 'Missing permissions' }), false);
  assert.equal(isTransientStorageError({ code: 'unavailable', message: 'Backend unavailable' }), true);

  let transientAttempts = 0;
  const okAfterRetry = await retryWithBackoff(
    async () => {
      transientAttempts += 1;
      if (transientAttempts < 2) {
        const err = new Error('temporary network timeout') as Error & { code?: string };
        err.code = 'unavailable';
        throw err;
      }
      return 'synced';
    },
    3,
    5
  );
  assert.equal(okAfterRetry, 'synced');
  assert.equal(transientAttempts, 2);

  let permAttempts = 0;
  await assert.rejects(async () => {
    await retryWithBackoff(
      async () => {
        permAttempts += 1;
        const err = new Error('permission denied') as Error & { code?: string };
        err.code = 'permission-denied';
        throw err;
      },
      3,
      5
    );
  });
  assert.equal(permAttempts, 1);

  const summary = summarizeStorageFailures({
    items: 'PERMISSION_DENIED',
    parties: 'UNAVAILABLE',
    prcs: 'DEADLINE_EXCEEDED',
    sales_docs: 'TIMEOUT',
    qc_records: 'RESOURCE_EXHAUSTED',
  });
  assert.match(summary, /Failed collections \(5\)/);
  assert.match(summary, /\(\+1 more\)/);

  const v4Optional = JSON.stringify({
    app: 'GVPL Nexus ERP',
    schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
    collections: {
      system_counters: { valve_serial_counter: { prefix: 'GVPL-', lastSeq: 42 } },
      erp_rollups: { fy_26_27: { totalSales: 150000 } },
    },
  });
  const optPreview = parseBackupPreview(v4Optional);
  assert.equal(optPreview.ok, true);
  assert.equal(optPreview.warnings.length, 0);
  assert.equal(verifyBackupBundleIntegrity(v4Optional).valid, true);
});

test('Service worker update guard defers auto-refresh while unsaved drafts exist and promotes when cleared', async () => {
  const storeMap = new Map<string, string>([
    [`${DRAFT_STORAGE_PREFIX}sales:new`, JSON.stringify({ updatedAt: Date.now(), data: { qty: 5 } })],
  ]);
  const mockStorage = {
    get length() {
      return storeMap.size;
    },
    key(index: number) {
      return Array.from(storeMap.keys())[index] ?? null;
    },
    getItem(k: string) {
      return storeMap.get(k) ?? null;
    },
  };

  assert.equal(hasUnsavedFormDrafts(mockStorage), true);
  assert.deepEqual(listActiveFormDraftKeys(mockStorage), [`${DRAFT_STORAGE_PREFIX}sales:new`]);

  const postedMessages: unknown[] = [];
  const waitingWorker = {
    postMessage: (msg: unknown) => {
      postedMessages.push(msg);
    },
  } as unknown as ServiceWorker;

  const containerListeners = new Map<string, Set<() => void>>();
  const mockSwContainer = {
    controller: {} as ServiceWorker,
    register: async () =>
      ({
        waiting: waitingWorker,
        installing: null,
        addEventListener: () => {},
        removeEventListener: () => {},
      }) as unknown as ServiceWorkerRegistration,
    addEventListener: (ev: string, cb: () => void) => {
      if (!containerListeners.has(ev)) containerListeners.set(ev, new Set());
      containerListeners.get(ev)!.add(cb);
    },
    removeEventListener: (ev: string, cb: () => void) => {
      containerListeners.get(ev)?.delete(cb);
    },
  };

  let deferredCount = 0;
  let reloadCount = 0;
  const dispose = await setupDraftSafeSwUpdates({
    storage: mockStorage,
    serviceWorker: mockSwContainer,
    onDeferredUpdate: () => {
      deferredCount += 1;
    },
    onReload: () => {
      reloadCount += 1;
    },
  });

  // With active draft present: must NOT skip waiting and must NOT reload on controllerchange
  assert.equal(deferredCount, 1);
  assert.equal(postedMessages.length, 0);
  containerListeners.get('controllerchange')?.forEach((fn) => fn());
  assert.equal(reloadCount, 0);
  dispose();

  // With zero drafts: waiting SW is promoted immediately and controllerchange triggers reload once
  storeMap.clear();
  assert.equal(hasUnsavedFormDrafts(mockStorage), false);
  const disposeClean = await setupDraftSafeSwUpdates({
    storage: mockStorage,
    serviceWorker: mockSwContainer,
    onReload: () => {
      reloadCount += 1;
    },
  });
  assert.deepEqual(postedMessages, [{ type: 'SKIP_WAITING' }]);
  containerListeners.get('controllerchange')?.forEach((fn) => fn());
  assert.equal(reloadCount, 1);
  disposeClean();
});
