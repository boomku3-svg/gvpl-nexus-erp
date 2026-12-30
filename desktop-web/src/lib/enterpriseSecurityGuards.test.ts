import assert from 'node:assert/strict';
import test from 'node:test';
import {
  BridgeReplayGuard,
  resolveStepUpDecision,
  sanitizeAuthErrorMessage,
  scrubSensitiveSecrets,
  signBridgeEnvelope,
  validateOutboundUrl,
  validateUploadFile,
} from './enterpriseSecurityGuards.ts';
import { isPresenceSessionRevoked, listActiveDeviceSessions } from './presenceEngine.ts';
import { escapeCsvCell } from './csv.ts';

test('resolveStepUpDecision enforces sensitivity and admin privileges', () => {
  assert.equal(
    resolveStepUpDecision({ action: 'View', sensitivity: 'LOW', hasPinConfigured: false, isAdmin: false }).required,
    'NONE'
  );
  assert.equal(
    resolveStepUpDecision({ action: 'Change PIN', sensitivity: 'PIN_OR_REAUTH', hasPinConfigured: true, isAdmin: false }).required,
    'PIN'
  );
  assert.equal(
    resolveStepUpDecision({ action: 'Change PIN', sensitivity: 'PIN_OR_REAUTH', hasPinConfigured: false, isAdmin: false }).required,
    'GOOGLE_REAUTH'
  );
  assert.equal(
    resolveStepUpDecision({ action: 'Restore Backup', sensitivity: 'STRICT_ADMIN_REAUTH', hasPinConfigured: true, isAdmin: false }).required,
    'DENIED'
  );
  assert.equal(
    resolveStepUpDecision({ action: 'Restore Backup', sensitivity: 'STRICT_ADMIN_REAUTH', hasPinConfigured: true, isAdmin: true }).required,
    'PIN'
  );
  assert.equal(
    resolveStepUpDecision({ action: 'Restore Backup', sensitivity: 'STRICT_ADMIN_REAUTH', hasPinConfigured: false, isAdmin: true }).required,
    'GOOGLE_REAUTH'
  );
});

test('sanitizeAuthErrorMessage prevents account enumeration', () => {
  const a = sanitizeAuthErrorMessage('auth/user-not-found: no account for alice@gvpl.in');
  const b = sanitizeAuthErrorMessage('auth/wrong-password for admin@gvpl.in');
  assert.equal(a, b);
  assert.ok(!a.includes('alice@gvpl.in'));
  assert.ok(!a.includes('admin@gvpl.in'));
});

test('scrubSensitiveSecrets masks API keys, tokens, headers, and PINs', () => {
  const raw =
    'Err ghp_1234567890abcdef nvapi-1234567890abcdef AIzaSyD1234567890abcdef Bearer eyJhbGciOiJIUzI1NiJ9.token pin=294716 ?key=abcdef12345678';
  const out = scrubSensitiveSecrets(raw);
  assert.ok(!out.includes('ghp_123456'));
  assert.ok(!out.includes('nvapi-123456'));
  assert.ok(!out.includes('AIzaSyD'));
  assert.ok(!out.includes('eyJhbGciOi'));
  assert.ok(!out.includes('294716'));
  assert.ok(!out.includes('abcdef12345678'));
  assert.ok(out.includes('[REDACTED]'));
});

test('validateOutboundUrl blocks SSRF metadata, private hosts, creds, and unsafe schemes', () => {
  assert.equal(validateOutboundUrl('file:///etc/passwd').allowed, false);
  assert.equal(validateOutboundUrl('javascript:alert(1)').allowed, false);
  assert.equal(validateOutboundUrl('data:text/html,<script>').allowed, false);
  assert.equal(validateOutboundUrl('https://user:pass@api.github.com/repos').allowed, false);
  assert.equal(validateOutboundUrl('http://169.254.169.254/latest/meta-data', { allowLanBridge: true }).allowed, false);
  assert.equal(
    validateOutboundUrl('https://metadata.google.internal/computeMetadata/v1', { allowLanBridge: true }).allowed,
    false
  );
  assert.equal(validateOutboundUrl('http://192.168.1.50:8080/api', { allowLanBridge: false }).allowed, false);
  assert.equal(validateOutboundUrl('http://192.168.1.50:8080/api', { allowLanBridge: true }).allowed, true);
  assert.equal(validateOutboundUrl('https://evil.example.com/hook', { requireTrustedHost: true }).allowed, false);
  assert.equal(validateOutboundUrl('https://api.github.com/repos/gvpl/erp', { requireTrustedHost: true }).allowed, true);
});

test('validateUploadFile checks magic bytes and blocks spoofed HTML/SVG', () => {
  const enc = new TextEncoder();
  assert.equal(
    validateUploadFile({
      fileName: 'report.pdf',
      mimeType: 'application/pdf',
      bytes: enc.encode('<html><script>alert(1)</script></html>'),
    }).valid,
    false
  );
  const okPdf = validateUploadFile({
    fileName: 'tc.pdf',
    mimeType: 'application/pdf',
    bytes: enc.encode('%PDF-1.7\n1 0 obj\n'),
  });
  assert.equal(okPdf.valid, true);
  assert.equal(okPdf.detectedKind, 'PDF');

  assert.equal(
    validateUploadFile({
      fileName: 'logo.svg',
      mimeType: 'image/svg+xml',
      bytes: enc.encode('<svg onload=alert(1)></svg>'),
    }).valid,
    false
  );
  assert.equal(
    validateUploadFile({
      fileName: 'backup.json',
      mimeType: 'application/json',
      bytes: enc.encode('{"schemaVersion":"2.0","collections":{}}'),
      allowedKinds: ['JSON'],
    }).valid,
    true
  );
});

test('BridgeReplayGuard accepts fresh signed envelopes and rejects replay/tamper/expiry', async () => {
  let now = 1_700_000_000_000;
  const guard = new BridgeReplayGuard(120_000, 100, () => now);
  const secret = 'gvpl-bridge-secret-key';

  const valid = await signBridgeEnvelope('{"cmd":"ping"}', secret, now, 'nonce_0001_fresh');
  assert.equal((await guard.verifyEnvelope(valid, secret)).accepted, true);
  assert.equal((await guard.verifyEnvelope(valid, secret)).accepted, false);

  const tampered = { ...valid, nonce: 'nonce_0002_tamper', payloadJson: '{"cmd":"drop"}' };
  assert.equal((await guard.verifyEnvelope(tampered, secret)).accepted, false);

  const expired = await signBridgeEnvelope('{"cmd":"ping"}', secret, now - 300_000, 'nonce_0003_old');
  assert.equal((await guard.verifyEnvelope(expired, secret)).accepted, false);
});

test('escapeCsvCell neutralizes formula injection while preserving numbers', () => {
  assert.equal(escapeCsvCell("=CMD|' /C calc'!A0"), "'=CMD|' /C calc'!A0");
  assert.equal(escapeCsvCell('+1+2'), "'+1+2");
  assert.equal(escapeCsvCell(-42.5), '-42.5');
});

test('revoked presence sessions are detected and excluded from active device list', () => {
  const now = 1_700_000_000_000;
  const current = {
    id: 'u1_d1_s1',
    uid: 'u1',
    deviceId: 'd1',
    sessionId: 's1',
    platform: 'web' as const,
    status: 'online' as const,
    displayName: 'Admin One',
    role: 'admin',
    appVersion: '2.6',
    clientHeartbeatMs: now - 10_000,
    lastSeenMillis: now - 10_000,
    memberUids: ['u1'],
    createdBy: 'u1',
  };
  const remote = { ...current, id: 'u2_d2_s2', uid: 'u2', deviceId: 'd2', sessionId: 's2', platform: 'android' as const };
  const revoked = { ...current, id: 'u3_d3_s3', uid: 'u3', deviceId: 'd3', sessionId: 's3', status: 'revoked' as const };

  assert.equal(isPresenceSessionRevoked(revoked), true);
  assert.equal(isPresenceSessionRevoked(current), false);

  const list = listActiveDeviceSessions([revoked, remote, current], 'u1_d1_s1', 's1', now);
  assert.equal(list.length, 2);
  assert.equal(list[0].sessionId, 's1');
  assert.equal(list[0].isCurrentDevice, true);
  assert.equal(list.some((s) => s.sessionId === 's3'), false);
});
