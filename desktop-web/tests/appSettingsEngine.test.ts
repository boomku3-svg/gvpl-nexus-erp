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
  verifyChecksum,
} from '../src/lib/appSettingsEngine.ts';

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
