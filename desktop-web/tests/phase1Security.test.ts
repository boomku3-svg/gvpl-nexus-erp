import test from 'node:test';
import assert from 'node:assert/strict';
import {
  EMPTY_PIN_LOCKOUT,
  PIN_LOCKOUT_FREE_ATTEMPTS,
  computePinLockoutCooldownMs,
  constantTimeEquals,
  formatLockoutRemaining,
  getPinLockoutRemainingMs,
  hashPinHardenedWeb,
  hashPinWeb,
  isValidPinDigits,
  isWeakPin,
  recordPinFailure,
  recordPinSuccess,
  verifyPinHashWeb,
} from '../src/lib/appSettingsEngine';
import {
  isAesGcmSealedSecret,
  isSealedBrowserSecret,
  loadWebVaultSecretAsync,
  saveWebVaultSecretAsync,
  sealBrowserSecret,
  sealBrowserSecretAsync,
  unsealBrowserSecret,
  unsealBrowserSecretAsync,
} from '../src/lib/webSecretVault';
import { scrubObservabilityText } from '../src/lib/observability';

function makeMemoryStorage(): Storage {
  const map = new Map<string, string>();
  return {
    get length() {
      return map.size;
    },
    clear() {
      map.clear();
    },
    getItem(key: string) {
      return map.has(key) ? (map.get(key) as string) : null;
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

test('isValidPinDigits allows 4 to 6 numeric digits only', () => {
  assert.equal(isValidPinDigits('4829'), true);
  assert.equal(isValidPinDigits('48291'), true);
  assert.equal(isValidPinDigits('294716'), true);
  assert.equal(isValidPinDigits('123'), false);
  assert.equal(isValidPinDigits('1234567'), false);
  assert.equal(isValidPinDigits('12a4'), false);
  assert.equal(isValidPinDigits(''), false);
});

test('isWeakPin blocks common, repeated, and sequential PINs', () => {
  for (const weak of ['0000', '1111', '1234', '4321', '111111', '123456', '654321', '121212', '23456', '9876']) {
    assert.equal(isWeakPin(weak), true, `Expected weak PIN rejected: ${weak}`);
  }
  for (const strong of ['294716', '4829', '73915', '840291']) {
    assert.equal(isWeakPin(strong), false, `Expected strong PIN accepted: ${strong}`);
  }
});

test('constantTimeEquals handles matches, mismatches, and differing lengths', () => {
  assert.equal(constantTimeEquals('abc123', 'abc123'), true);
  assert.equal(constantTimeEquals('abc123', 'abc124'), false);
  assert.equal(constantTimeEquals('abc', 'abcd'), false);
  assert.equal(constantTimeEquals('', ''), true);
});

test('hashPinHardenedWeb produces unique salted PBKDF2-SHA256 digests and verifies safely', async () => {
  const h1 = await hashPinHardenedWeb('294716');
  const h2 = await hashPinHardenedWeb('294716');
  assert.ok(h1.startsWith('v3_pbkdf2:'));
  assert.ok(h2.startsWith('v3_pbkdf2:'));
  assert.notEqual(h1, h2, 'Random salt must produce distinct hashes');

  assert.equal(await verifyPinHashWeb('294716', h1), true);
  assert.equal(await verifyPinHashWeb('294715', h1), false);
  assert.equal(await verifyPinHashWeb('', h1), false);

  // Tampered hash & malformed salt/iteration rejected cleanly
  const tampered = h1.slice(0, -1) + (h1.endsWith('0') ? '1' : '0');
  assert.equal(await verifyPinHashWeb('294716', tampered), false);
  assert.equal(await verifyPinHashWeb('294716', 'v3_pbkdf2:zzzz:120000:' + 'a'.repeat(64)), false);
  assert.equal(await verifyPinHashWeb('294716', 'v3_pbkdf2:' + 'ab'.repeat(16) + ':999999999:' + 'a'.repeat(64)), false);

  // Deterministic cross-platform vector parity check
  const fixedSalt = '0102030405060708090a0b0c0d0e0f10';
  const det1 = await hashPinHardenedWeb('294716', fixedSalt, 120_000);
  const det2 = await hashPinHardenedWeb('294716', fixedSalt, 120_000);
  assert.equal(det1, det2);
});

test('verifyPinHashWeb preserves backward compatibility with legacy v2 SHA-256 PIN hashes', async () => {
  const legacyHash = await hashPinWeb('4829');
  assert.equal(legacyHash.startsWith('v3_pbkdf2:'), false);
  assert.equal(await verifyPinHashWeb('4829', legacyHash), true);
  assert.equal(await verifyPinHashWeb('9999', legacyHash), false);
});

test('PIN exponential lockout schedules cooldowns and resets on success', () => {
  assert.equal(computePinLockoutCooldownMs(0), 0);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS - 1), 0);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS), 30_000);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS + 1), 60_000);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS + 2), 120_000);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS + 3), 300_000);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS + 4), 600_000);
  assert.equal(computePinLockoutCooldownMs(PIN_LOCKOUT_FREE_ATTEMPTS + 20), 600_000);

  let state = EMPTY_PIN_LOCKOUT;
  const t0 = 1_000_000;
  for (let i = 0; i < PIN_LOCKOUT_FREE_ATTEMPTS - 1; i += 1) {
    state = recordPinFailure(state, t0);
    assert.equal(getPinLockoutRemainingMs(state, t0), 0);
  }
  state = recordPinFailure(state, t0);
  assert.equal(state.failedAttempts, PIN_LOCKOUT_FREE_ATTEMPTS);
  assert.equal(getPinLockoutRemainingMs(state, t0), 30_000);
  assert.equal(getPinLockoutRemainingMs(state, t0 + 15_000), 15_000);
  assert.equal(getPinLockoutRemainingMs(state, t0 + 30_000), 0);
  assert.equal(formatLockoutRemaining(65_000), '1m 5s');
  assert.equal(formatLockoutRemaining(120_000), '2m');
  assert.equal(formatLockoutRemaining(9_200), '10s');

  const cleared = recordPinSuccess();
  assert.equal(cleared.failedAttempts, 0);
  assert.equal(cleared.lockoutUntilMs, 0);
});

test('webSecretVault AES-GCM-256 seals, unseals, rejects tampering, and keeps legacy compatibility', async () => {
  const store = makeMemoryStorage();
  const secret = 'nvapi-example-test-token-1234567890';

  const aesSealed1 = await sealBrowserSecretAsync(secret, store);
  const aesSealed2 = await sealBrowserSecretAsync(secret, store);
  assert.equal(isAesGcmSealedSecret(aesSealed1), true);
  assert.equal(isSealedBrowserSecret(aesSealed1), true);
  assert.notEqual(aesSealed1, aesSealed2, 'Unique random IV per seal');
  assert.equal(aesSealed1.includes(secret), false);
  assert.equal(await unsealBrowserSecretAsync(aesSealed1, store), secret);
  assert.equal(unsealBrowserSecret(aesSealed1, store), '', 'Sync unseal must not leak AES-GCM envelope');

  // Tampering with ciphertext fails GCM authentication cleanly
  const lastChar = aesSealed1.slice(-1);
  const tampered = aesSealed1.slice(0, -1) + (lastChar === 'A' ? 'B' : 'A');
  assert.equal(await unsealBrowserSecretAsync(tampered, store), '');

  // Legacy enc_w1: compatibility and upgrade path
  const legacySealed = sealBrowserSecret(secret, store);
  assert.equal(legacySealed.startsWith('enc_w1:'), true);
  assert.equal(isAesGcmSealedSecret(legacySealed), false);
  assert.equal(isSealedBrowserSecret(legacySealed), true);
  assert.equal(await unsealBrowserSecretAsync(legacySealed, store), secret);
  const upgraded = await sealBrowserSecretAsync(legacySealed, store);
  assert.equal(isAesGcmSealedSecret(upgraded), true);
  assert.equal(await unsealBrowserSecretAsync(upgraded, store), secret);

  // Legacy plaintext compatibility
  assert.equal(await unsealBrowserSecretAsync(secret, store), secret);

  // Vault storage round-trip & clear
  await saveWebVaultSecretAsync('test_slot', secret, store);
  assert.equal(isAesGcmSealedSecret(store.getItem('test_slot')), true);
  assert.equal(await loadWebVaultSecretAsync('test_slot', store), secret);
  await saveWebVaultSecretAsync('test_slot', '', store);
  assert.equal(store.getItem('test_slot'), null);
});

test('scrubObservabilityText redacts OpenRouter, NVIDIA, Gemini, GitHub keys and Bearer tokens', () => {
  const dirty = [
    'key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz123456',
    'nv=nvapi-1234567890abcdef123456',
    'or=sk-or-v1-1234567890abcdef',
    'gh=ghp_1234567890abcdefghij',
    'Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9',
  ].join(' | ');
  const cleaned = scrubObservabilityText(dirty);
  assert.equal(cleaned.includes('AIzaSy'), false);
  assert.equal(cleaned.includes('nvapi-'), false);
  assert.equal(cleaned.includes('sk-or-v1-'), false);
  assert.equal(cleaned.includes('ghp_'), false);
  assert.equal(cleaned.includes('eyJhbGci'), false);
  assert.ok(cleaned.includes('[REDACTED]'));
});
