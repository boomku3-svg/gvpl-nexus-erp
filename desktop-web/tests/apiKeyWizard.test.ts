import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_NVIDIA_CONFIG,
  getScopedProviderStorageKey,
  loadAiProviderSettingsForUser,
  migrateLegacyAiProviderSettingsOnce,
  normalizeUserScopeKey,
  saveAiProviderSettingsForUser,
} from '../src/lib/aiProviderConfig';
import {
  classifyGeminiHttpError,
  detectApiKeyProvider,
  maskWizardApiKey,
  parseGeminiModelsResponse,
  sanitizePastedApiKey,
} from '../src/lib/apiKeyWizardEngine';

function createMemoryStorage(initial: Record<string, string> = {}): Storage {
  const map = new Map<string, string>(Object.entries(initial));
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

test('normalizeUserScopeKey prefers uid and sanitizes email fallback', () => {
  assert.equal(normalizeUserScopeKey('uid-123', 'user@gvpl.in'), 'uid-123');
  assert.equal(normalizeUserScopeKey('', 'Boom.User@GVPL.in'), 'boom_user_gvpl_in');
  assert.equal(normalizeUserScopeKey('', ''), '');
  assert.equal(normalizeUserScopeKey(null, undefined), '');
});

test('per-user provider storage isolates keys between User A and User B', () => {
  const store = createMemoryStorage();
  saveAiProviderSettingsForUser(
    {
      activeProvider: 'NVIDIA_NEMOTRON',
      nvidia: { ...DEFAULT_NVIDIA_CONFIG, apiKey: 'nvapi-userA-1234567890abcdef' },
    },
    'userA',
    store
  );
  saveAiProviderSettingsForUser(
    {
      activeProvider: 'DEFAULT',
      nvidia: { ...DEFAULT_NVIDIA_CONFIG, apiKey: 'nvapi-userB-fedcba0987654321' },
    },
    'userB',
    store
  );

  const a = loadAiProviderSettingsForUser('userA', store);
  const b = loadAiProviderSettingsForUser('userB', store);
  const c = loadAiProviderSettingsForUser('userC', store);

  assert.equal(a.activeProvider, 'NVIDIA_NEMOTRON');
  assert.equal(a.nvidia.apiKey, 'nvapi-userA-1234567890abcdef');
  assert.equal(b.activeProvider, 'DEFAULT');
  assert.equal(b.nvidia.apiKey, 'nvapi-userB-fedcba0987654321');
  assert.equal(c.nvidia.apiKey, '');
  assert.notEqual(getScopedProviderStorageKey('userA'), getScopedProviderStorageKey('userB'));
});

test('one-time legacy migration moves unscoped key to first user and clears legacy slot', () => {
  const legacyPayload = JSON.stringify({
    activeProvider: 'NVIDIA_NEMOTRON',
    nvidia: { ...DEFAULT_NVIDIA_CONFIG, apiKey: 'nvapi-legacy-1234567890zzzz' },
  });
  const store = createMemoryStorage({ gvpl_ai_provider_settings_v1: legacyPayload });

  assert.equal(migrateLegacyAiProviderSettingsOnce('first_user', store), true);
  assert.equal(store.getItem('gvpl_ai_provider_settings_v1'), null);

  const first = loadAiProviderSettingsForUser('first_user', store);
  const second = loadAiProviderSettingsForUser('second_user', store);
  assert.equal(first.nvidia.apiKey, 'nvapi-legacy-1234567890zzzz');
  assert.equal(first.activeProvider, 'NVIDIA_NEMOTRON');
  assert.equal(second.nvidia.apiKey, '');
  assert.equal(migrateLegacyAiProviderSettingsOnce('second_user', store), false);
});

test('sanitizePastedApiKey strips quotes, whitespace, newlines, and Bearer prefix', () => {
  assert.equal(sanitizePastedApiKey('  "nvapi-1234567890abcdef"\n'), 'nvapi-1234567890abcdef');
  assert.equal(sanitizePastedApiKey("Bearer 'AIzaSy1234567890abcdef'"), 'AIzaSy1234567890abcdef');
  assert.equal(sanitizePastedApiKey('   '), '');
});

test('detectApiKeyProvider identifies Gemini, NVIDIA, incomplete, and invalid strings', () => {
  const g = detectApiKeyProvider('AIzaSyABCDEF123456789012345');
  assert.equal(g.provider, 'GEMINI');
  assert.equal(g.isComplete, true);

  const n = detectApiKeyProvider('nvapi-W6W7abcdef1234567890LMcr');
  assert.equal(n.provider, 'NVIDIA_NEMOTRON');
  assert.equal(n.isComplete, true);

  const orKey = detectApiKeyProvider('sk-or-v1-1234567890abcdef9876');
  assert.equal(orKey.provider, 'OPENROUTER');
  assert.equal(orKey.isComplete, true);

  const shortOr = detectApiKeyProvider('sk-or-short');
  assert.equal(shortOr.provider, 'OPENROUTER');
  assert.equal(shortOr.isComplete, false);

  const shortG = detectApiKeyProvider('AIzaShort');
  assert.equal(shortG.provider, 'GEMINI');
  assert.equal(shortG.isComplete, false);

  const bad = detectApiKeyProvider('sk-something-else-1234567890');
  assert.equal(bad.provider, 'UNKNOWN');
  assert.equal(bad.isComplete, false);

  const ws = detectApiKeyProvider('nvapi-has space 1234567890');
  assert.equal(ws.provider, 'UNKNOWN');
  assert.equal(ws.isComplete, false);
});

test('maskWizardApiKey formats clean previews without leaking full keys', () => {
  assert.equal(maskWizardApiKey('nvapi-W6W7abcdef1234567890LMcr'), 'nvapi-W6W7••••LMcr');
  assert.equal(maskWizardApiKey('sk-or-v1-1234567890abcdef9876'), 'sk-or-v1-••••9876');
  assert.equal(maskWizardApiKey('AIzaSyABCDEF123456789012345'), 'AIzaSy••••2345');
  assert.equal(maskWizardApiKey(''), 'Not set');
  assert.equal(maskWizardApiKey('short'), '••••');
});

test('parseGeminiModelsResponse filters generateContent models and recommends best match', () => {
  const sample = JSON.stringify({
    models: [
      { name: 'models/text-embedding-004', supportedGenerationMethods: ['embedContent'] },
      { name: 'models/gemini-2.5-flash', supportedGenerationMethods: ['generateContent'] },
      { name: 'models/gemini-2.0-flash', supportedGenerationMethods: ['generateContent'] },
    ],
  });
  const parsed = parseGeminiModelsResponse(sample, ['gemini-4-hydrogen', 'gemini-3.5-flash-lite']);
  assert.equal(parsed.recommendedModel, 'gemini-2.5-flash');
  assert.ok(parsed.availableModels.includes('gemini-2.5-flash'));
  assert.ok(!parsed.availableModels.includes('text-embedding-004'));
  assert.ok(parsed.fallbackNote && parsed.fallbackNote.includes('gemini-2.5-flash'));
});

test('classifyGeminiHttpError handles invalid key 400/401, 403, 429 and redacts secret key', () => {
  const badKey = 'AIzaSySECRETKEY1234567890';
  const c400 = classifyGeminiHttpError(
    400,
    JSON.stringify({ error: { message: `API key not valid: ${badKey}` } }),
    badKey
  );
  assert.equal(c400.errorCode, 'INVALID_KEY');
  assert.ok(!c400.message.includes(badKey));

  const c403 = classifyGeminiHttpError(403, JSON.stringify({ error: { message: 'Forbidden' } }));
  assert.equal(c403.statusLabel, '403 Forbidden');

  const c429 = classifyGeminiHttpError(429, JSON.stringify({ error: { message: 'Quota exceeded' } }));
  assert.equal(c429.statusLabel, '429 Rate Limit');
});
