import assert from 'node:assert/strict';
import test from 'node:test';
import {
  AI_MODEL_FALLBACK_CHAIN,
  buildModelFallbackChain,
  buildRulesExportJson,
  evaluateAiSettingsStatus,
  findDuplicateRule,
  maskApiKey,
  parseRulesImportJson,
  resolveEffectiveAiCredentials,
  sampleVoicePhrase,
  validateApiKeyFormat,
} from '../src/lib/aiSettingsEngine';
import type { AiLearningRuleRecord, SharedAiConfig } from '../src/types/erp';

const VALID_KEY = 'AIzaSyTestKeyValueForUnitTests1234567890';
const WS_KEY = 'AIzaSyWorkspaceSharedKeyValue1234567890';

test('maskApiKey obscures middle characters and handles blank/short values', () => {
  assert.equal(maskApiKey(''), 'Not set');
  assert.equal(maskApiKey('   '), 'Not set');
  assert.equal(maskApiKey('12345678'), '****');
  assert.equal(maskApiKey(VALID_KEY), 'AIza...7890');
});

test('validateApiKeyFormat rejects spaces, short keys, and warns on non-AIza prefix', () => {
  assert.equal(validateApiKeyFormat('  ').isBlank, true);
  assert.equal(validateApiKeyFormat('  ').isValid, true);
  assert.equal(validateApiKeyFormat('AIzaSy 12345678901234567890').isValid, false);
  assert.equal(validateApiKeyFormat('AIzaShort').isValid, false);
  assert.equal(validateApiKeyFormat('AIza' + 'x'.repeat(260)).isValid, false);

  const nonAiza = validateApiKeyFormat('sk-12345678901234567890123456');
  assert.equal(nonAiza.isValid, true);
  assert.equal(nonAiza.isWarningOnly, true);

  const ok = validateApiKeyFormat(VALID_KEY);
  assert.equal(ok.isValid, true);
  assert.ok(!ok.isWarningOnly);
});

test('buildModelFallbackChain keeps preferred model first and deduplicates chain', () => {
  const chain = buildModelFallbackChain('gemini-2.5-flash');
  assert.equal(chain[0], 'gemini-2.5-flash');
  assert.ok(chain.includes(AI_MODEL_FALLBACK_CHAIN[0]));
  assert.equal(new Set(chain).size, chain.length);
});

test('resolveEffectiveAiCredentials and evaluateAiSettingsStatus respect split Admin vault', () => {
  const sharedPublic: SharedAiConfig = {
    id: 'main',
    sharedApiKey: '',
    defaultModel: 'gemini-3.5-flash-lite',
    workspaceKeyEnabled: true,
    aiAgentEnabled: true,
  };

  // Non-admin with no personal key gets NONE (Admin key vault protected)
  const staffAuto = resolveEffectiveAiCredentials({
    personalKey: '',
    personalModel: 'gemini-4-hydrogen',
    preference: 'AUTO',
    sharedPublic,
    adminSharedKey: '',
  });
  assert.equal(staffAuto.source, 'NONE');
  assert.equal(staffAuto.apiKey, '');

  // Admin with no personal key receives vault key
  const adminAuto = resolveEffectiveAiCredentials({
    personalKey: '',
    personalModel: 'gemini-4-hydrogen',
    preference: 'AUTO',
    sharedPublic,
    adminSharedKey: WS_KEY,
  });
  assert.equal(adminAuto.source, 'WORKSPACE');
  assert.equal(adminAuto.apiKey, WS_KEY);

  // Explicit WORKSPACE for non-admin emits Admin-only vault warning
  const staffStatus = evaluateAiSettingsStatus({
    personalKey: '',
    personalModel: 'gemini-4-hydrogen',
    preference: 'WORKSPACE',
    sharedPublic,
    adminSharedKey: '',
    isAdmin: false,
  });
  assert.equal(staffStatus.readiness, 'NEEDS_KEY');
  assert.ok(staffStatus.warnings.some((w) => w.includes('Admin-only vault')));
});

test('sampleVoicePhrase returns non-empty phrases across all languages', () => {
  const langs = ['AUTO', 'ENGLISH', 'HINDI', 'HINGLISH', 'GUJARATI', 'MARATHI', 'TAMIL'] as const;
  for (const lang of langs) {
    assert.ok(sampleVoicePhrase(lang).trim().length > 10);
  }
});

test('Train My AI duplicate detection and JSON export/import round-trip', () => {
  const existing: AiLearningRuleRecord[] = [
    {
      id: 'r1',
      recordType: 'RULE',
      category: 'SOP_RULE',
      title: 'IBR MTC Heat Check',
      instruction: 'Verify Heat Number against IBR MTC before dispatch.',
      moduleScope: 'QUALITY_NDT',
      enabled: true,
      helpfulCount: 0,
      unhelpfulCount: 0,
      memberUids: [],
      createdBy: 'u1',
    },
    {
      id: 'fb1',
      recordType: 'FEEDBACK',
      category: 'CORRECTION',
      title: 'Feedback: Hydro check',
      instruction: 'User flagged response.',
      moduleScope: 'QUALITY_NDT',
      enabled: true,
      helpfulCount: 0,
      unhelpfulCount: 1,
      memberUids: [],
      createdBy: 'u1',
    },
  ];

  assert.ok(findDuplicateRule(existing, '  ibr mtc   heat check ', 'quality_ndt'));
  assert.equal(findDuplicateRule(existing, 'IBR MTC Heat Check', 'QUALITY_NDT', 'r1'), undefined);
  assert.equal(findDuplicateRule(existing, 'IBR MTC Heat Check', 'STORE'), undefined);

  const exported = buildRulesExportJson(existing, '2026-12-22T00:00:00Z');
  assert.equal(exported.includes('Feedback: Hydro check'), false);

  const roundTrip = parseRulesImportJson(exported, existing);
  assert.equal(roundTrip.ok, true);
  assert.equal(roundTrip.duplicateCount, 1);
  assert.equal(roundTrip.newCount, 0);
  assert.equal(roundTrip.candidates[0]?.existingId, 'r1');

  const mixed = parseRulesImportJson(
    JSON.stringify({
      version: 1,
      rules: [
        { category: 'BAD_CAT', title: 'Quote Followup', instruction: 'Follow up in 3 days.', moduleScope: 'sales' },
        { category: 'SOP_RULE', title: 'IBR MTC Heat Check', instruction: 'Updated SOP.', moduleScope: 'QUALITY_NDT' },
        { category: 'SOP_RULE', title: '', instruction: 'Invalid missing title' },
      ],
    }),
    existing
  );
  assert.equal(mixed.ok, true);
  assert.equal(mixed.newCount, 1);
  assert.equal(mixed.duplicateCount, 1);
  assert.equal(mixed.invalidCount, 1);
  const newItem = mixed.candidates.find((c) => !c.isDuplicate);
  assert.equal(newItem?.record.category, 'SOP_RULE');
  assert.equal(newItem?.record.moduleScope, 'SALES');

  assert.equal(parseRulesImportJson('{invalid json', existing).ok, false);
});

test('Admin with invalid active WORKSPACE key produces WARNING readiness', () => {
  const sharedPublic: SharedAiConfig = {
    id: 'main',
    sharedApiKey: '',
    defaultModel: 'gemini-3.5-flash-lite',
    workspaceKeyEnabled: true,
    aiAgentEnabled: true,
  };
  const status = evaluateAiSettingsStatus({
    personalKey: '',
    personalModel: 'gemini-3.5-flash-lite',
    preference: 'WORKSPACE',
    sharedPublic,
    adminSharedKey: 'bad short',
    isAdmin: true,
  });
  assert.equal(status.readiness, 'WARNING');
  assert.ok(status.warnings.some((w) => /Workspace Key:/i.test(w)));
});
