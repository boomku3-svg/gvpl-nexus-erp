import test from 'node:test';
import assert from 'node:assert/strict';

import {
  evaluateServerResyncResults,
  firestoreDbArg,
  formatDeleteVerificationMessage,
  isPrimaryGvplDatabase,
  normalizeFirestoreDatabaseId,
} from '../src/lib/cloudSyncParity';
import { ERP_CONSTANTS } from '../src/types/erp';

test('normalizeFirestoreDatabaseId and firestoreDbArg handle blank, default, and named DBs', () => {
  assert.equal(normalizeFirestoreDatabaseId(undefined), ERP_CONSTANTS.DEFAULT_DATABASE_ID);
  assert.equal(normalizeFirestoreDatabaseId(''), ERP_CONSTANTS.DEFAULT_DATABASE_ID);
  assert.equal(normalizeFirestoreDatabaseId('   '), ERP_CONSTANTS.DEFAULT_DATABASE_ID);
  assert.equal(normalizeFirestoreDatabaseId('default'), '(default)');
  assert.equal(normalizeFirestoreDatabaseId('(default)'), '(default)');
  assert.equal(normalizeFirestoreDatabaseId('  custom-db  '), 'custom-db');

  assert.equal(firestoreDbArg('(default)'), undefined);
  assert.equal(firestoreDbArg('default'), undefined);
  assert.equal(firestoreDbArg(ERP_CONSTANTS.DEFAULT_DATABASE_ID), ERP_CONSTANTS.DEFAULT_DATABASE_ID);
  assert.equal(firestoreDbArg('backup-db'), 'backup-db');
});

test('isPrimaryGvplDatabase validates both projectId and databaseId', () => {
  assert.equal(
    isPrimaryGvplDatabase(ERP_CONSTANTS.DEFAULT_PROJECT_ID, ERP_CONSTANTS.DEFAULT_DATABASE_ID),
    true
  );
  assert.equal(
    isPrimaryGvplDatabase(`  ${ERP_CONSTANTS.DEFAULT_PROJECT_ID}  `, ''),
    true
  );
  assert.equal(
    isPrimaryGvplDatabase('wrong-project', ERP_CONSTANTS.DEFAULT_DATABASE_ID),
    false
  );
  assert.equal(
    isPrimaryGvplDatabase(ERP_CONSTANTS.DEFAULT_PROJECT_ID, '(default)'),
    false
  );
});

test('formatDeleteVerificationMessage reports accurate tone and copy for every status', () => {
  const ok = formatDeleteVerificationMessage('GRN-101', 'VERIFIED_DELETED');
  assert.equal(ok.tone, 'success');
  assert.match(ok.text, /verified on Firebase Cloud Server/i);

  const forced = formatDeleteVerificationMessage('PO-55', 'VERIFIED_DELETED', true);
  assert.equal(forced.tone, 'success');
  assert.match(forced.text, /^Admin Force Deleted PO-55/);

  const pending = formatDeleteVerificationMessage('GRN-101', 'STILL_PENDING');
  assert.equal(pending.tone, 'error');
  assert.match(pending.text, /locally ONLY/i);

  const exists = formatDeleteVerificationMessage('GRN-101', 'STILL_EXISTS');
  assert.equal(exists.tone, 'error');
  assert.match(exists.text, /still exists/i);

  const offline = formatDeleteVerificationMessage('GRN-101', 'UNVERIFIED_OFFLINE');
  assert.equal(offline.tone, 'error');
  assert.match(offline.text, /timed out/i);
});

test('evaluateServerResyncResults aggregates succeeded docs and rejected collections', () => {
  const clean = evaluateServerResyncResults(
    ['items', 'prcs'],
    [
      { status: 'fulfilled', value: { size: 12 } },
      { status: 'fulfilled', value: { size: 8 } },
    ]
  );
  assert.equal(clean.totalDocs, 20);
  assert.equal(clean.succeededCount, 2);
  assert.equal(clean.hasErrors, false);
  assert.equal(clean.allFailed, false);

  const partial = evaluateServerResyncResults(
    ['items', 'payroll_records', 'store_transactions'],
    [
      { status: 'fulfilled', value: { size: 5 } },
      { status: 'rejected', reason: new Error('PERMISSION_DENIED') },
      { status: 'fulfilled', value: { size: 10 } },
    ]
  );
  assert.equal(partial.totalDocs, 15);
  assert.equal(partial.succeededCount, 2);
  assert.equal(partial.hasErrors, true);
  assert.equal(partial.allFailed, false);
  assert.equal(partial.failedCollections.payroll_records, 'PERMISSION_DENIED');

  const allFail = evaluateServerResyncResults(
    ['items', 'prcs'],
    [
      { status: 'rejected', reason: { message: 'UNAVAILABLE' } },
      { status: 'rejected', reason: 'OFFLINE' },
    ]
  );
  assert.equal(allFail.totalDocs, 0);
  assert.equal(allFail.succeededCount, 0);
  assert.equal(allFail.hasErrors, true);
  assert.equal(allFail.allFailed, true);
  assert.equal(allFail.failedCollections.items, 'UNAVAILABLE');
  assert.equal(allFail.failedCollections.prcs, 'OFFLINE');
});
