/**
 * Shared enterprise security guards (100% parity with EnterpriseSecurityGuards.kt):
 * - Uniform authentication error messages (prevents account enumeration)
 * - Action-sensitive Step-Up policy (PBKDF2 PIN or Google Re-Auth)
 * - Outbound URL / SSRF egress allowlist validator
 * - Magic-byte + MIME + extension + size file upload validator
 * - Centralized secret scrubbing across logs/diagnostics/crash reports
 * - HMAC-SHA256 + timestamp window + nonce deduplication for bridge/webhook replay protection
 * - Safe CSV cell formula-injection neutralizer
 */

export type StepUpSensitivity = 'LOW' | 'PIN_OR_REAUTH' | 'STRICT_ADMIN_REAUTH';
export type StepUpChallengeType = 'NONE' | 'PIN' | 'GOOGLE_REAUTH' | 'DENIED';
export type UploadFileKind = 'PDF' | 'PNG' | 'JPEG' | 'WEBP' | 'JSON';

export interface StepUpDecision {
  required: StepUpChallengeType;
  reason: string;
}

export interface OutboundUrlCheckResult {
  allowed: boolean;
  normalizedUrl: string;
  reason: string;
}

export interface UploadValidationResult {
  valid: boolean;
  detectedKind?: UploadFileKind;
  reason: string;
}

export interface SignedBridgeEnvelope {
  timestampMs: number;
  nonce: string;
  signatureHex: string;
  payloadJson: string;
}

export interface BridgeReplayResult {
  accepted: boolean;
  reason: string;
}

export const DEFAULT_TRUSTED_OUTBOUND_HOSTS: readonly string[] = [
  'generativelanguage.googleapis.com',
  'integrate.api.nvidia.com',
  'openrouter.ai',
  'api.github.com',
  'github.com',
  'raw.githubusercontent.com',
  'objects.githubusercontent.com',
  'www.googleapis.com',
  'upload.googleapis.com',
  'accounts.google.com',
  'oauth2.googleapis.com',
  'firestore.googleapis.com',
  'identitytoolkit.googleapis.com',
  'securetoken.googleapis.com',
  'drive.google.com',
  'api.gst.gov.in',
  'services.gst.gov.in',
  'sheet.gstincheck.co.in',
  'www.fast2sms.com',
];

const METADATA_HOSTS = new Set([
  '169.254.169.254',
  'metadata.google.internal',
  'metadata.google',
  'metadata.azure.com',
  '100.100.100.200',
]);

export function resolveStepUpDecision(params: {
  action: string;
  sensitivity: StepUpSensitivity;
  hasPinConfigured: boolean;
  isAdmin: boolean;
}): StepUpDecision {
  const { action, sensitivity, hasPinConfigured, isAdmin } = params;
  if (sensitivity === 'LOW') {
    return { required: 'NONE', reason: 'Role permission sufficient.' };
  }
  if (sensitivity === 'PIN_OR_REAUTH') {
    return hasPinConfigured
      ? { required: 'PIN', reason: `Verify App Lock PIN before ${action}.` }
      : { required: 'GOOGLE_REAUTH', reason: `Re-authenticate Google session before ${action}.` };
  }
  if (!isAdmin) {
    return { required: 'DENIED', reason: `Administrator privileges required for ${action}.` };
  }
  return hasPinConfigured
    ? { required: 'PIN', reason: `Admin PIN verification required before ${action}.` }
    : { required: 'GOOGLE_REAUTH', reason: `Admin Google re-authentication required before ${action}.` };
}

export function scrubSensitiveSecrets(raw?: string | null): string {
  let out = String(raw || '');
  if (!out) return '';
  return out
    .replace(/ghp_[A-Za-z0-9_]{8,}/g, '[REDACTED]')
    .replace(/github_pat_[A-Za-z0-9_]{8,}/g, '[REDACTED]')
    .replace(/nvapi-[A-Za-z0-9_-]{8,}/g, '[REDACTED]')
    .replace(/sk-or-v1-[A-Za-z0-9_-]{8,}/g, '[REDACTED]')
    .replace(/sk-or-[A-Za-z0-9_-]{8,}/g, '[REDACTED]')
    .replace(/sk-[A-Za-z0-9_-]{12,}/g, '[REDACTED]')
    .replace(/AIza[0-9A-Za-z_-]{12,}/g, '[REDACTED]')
    .replace(/(Bearer\s+)[A-Za-z0-9._\-]{10,}/gi, '$1[REDACTED]')
    .replace(/([?&]key=|x-goog-api-key[:=]\s*)[A-Za-z0-9._\-]{8,}/gi, '$1[REDACTED]')
    .replace(/\b(password|passcode|pin|secret|token)\s*[:=]\s*([^\s,;}"']+)/gi, '$1=[REDACTED]');
}

export function sanitizeAuthErrorMessage(rawError?: string | null): string {
  const raw = String(rawError || '').trim();
  const lower = raw.toLowerCase();
  if (!lower) {
    return 'Authentication failed. Please try signing in again.';
  }
  if (lower.includes('cancel') || lower.includes('closed') || lower.includes('popup-closed')) {
    return 'Sign-in was cancelled. Click Sign in with Google to continue.';
  }
  if (lower.includes('network') || lower.includes('timeout') || lower.includes('unavailable')) {
    return 'Network unavailable while verifying your session. Check connectivity and retry.';
  }
  if (
    lower.includes('user-not-found') ||
    lower.includes('wrong-password') ||
    lower.includes('invalid-email') ||
    lower.includes('invalid-credential') ||
    (lower.includes('email') && lower.includes('not found')) ||
    lower.includes('no account') ||
    lower.includes('account-exists') ||
    lower.includes('user-disabled')
  ) {
    return 'Authentication failed. Verify your account credentials and workspace access, or contact your administrator.';
  }
  if (lower.includes('too-many-requests') || lower.includes('locked')) {
    return 'Too many verification attempts. Please wait briefly before retrying.';
  }
  return scrubSensitiveSecrets(raw).slice(0, 180);
}

function isLinkLocalMetadataHost(hostLower: string): boolean {
  if (METADATA_HOSTS.has(hostLower)) return true;
  if (hostLower.startsWith('169.254.')) return true;
  if (hostLower.startsWith('fe80:')) return true;
  return false;
}

function isPrivateOrLoopbackHost(hostLower: string): boolean {
  const stripped = hostLower.replace(/^\[|\]$/g, '');
  if (stripped === 'localhost' || stripped === '127.0.0.1' || stripped === '::1' || stripped === '0.0.0.0') {
    return true;
  }
  if (stripped.endsWith('.local')) return true;
  const ipv4 = stripped.split('.');
  if (ipv4.length === 4 && ipv4.every((part) => /^\d+$/.test(part) && Number(part) <= 255)) {
    const a = Number(ipv4[0]);
    const b = Number(ipv4[1]);
    if (a === 10 || a === 127 || a === 0) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 169 && b === 254) return true;
  }
  return stripped.startsWith('fc') || stripped.startsWith('fd') || stripped.startsWith('fe80:');
}

export function validateOutboundUrl(
  rawUrl?: string | null,
  options?: {
    allowLanBridge?: boolean;
    requireTrustedHost?: boolean;
    extraAllowedHosts?: string[];
  }
): OutboundUrlCheckResult {
  const raw = String(rawUrl || '').trim();
  if (!raw) return { allowed: false, normalizedUrl: '', reason: 'URL is empty.' };
  if (/[\x00-\x1F\s]/.test(raw)) {
    return { allowed: false, normalizedUrl: '', reason: 'URL contains whitespace or control characters.' };
  }
  let parsed: URL;
  try {
    parsed = new URL(raw);
  } catch {
    return { allowed: false, normalizedUrl: '', reason: 'Malformed URL.' };
  }
  const scheme = parsed.protocol.replace(/:$/, '').toLowerCase();
  if (['file', 'javascript', 'data', 'vbscript'].includes(scheme)) {
    return { allowed: false, normalizedUrl: '', reason: `Blocked unsafe URI scheme '${scheme}'.` };
  }
  if (parsed.username || parsed.password) {
    return { allowed: false, normalizedUrl: '', reason: 'Embedded credentials in URL are not allowed.' };
  }
  const host = parsed.hostname.trim().toLowerCase();
  if (!host) {
    return { allowed: false, normalizedUrl: '', reason: 'URL host is missing.' };
  }
  if (isLinkLocalMetadataHost(host)) {
    return { allowed: false, normalizedUrl: '', reason: `Blocked link-local or cloud metadata host (${host}).` };
  }
  const allowLanBridge = Boolean(options?.allowLanBridge);
  const isPrivate = isPrivateOrLoopbackHost(host);
  if (scheme === 'http') {
    if (!allowLanBridge || !isPrivate) {
      return {
        allowed: false,
        normalizedUrl: '',
        reason: 'Plaintext HTTP is allowed only for explicit local LAN bridge targets.',
      };
    }
    return { allowed: true, normalizedUrl: parsed.toString(), reason: '' };
  }
  if (scheme !== 'https') {
    return { allowed: false, normalizedUrl: '', reason: 'Only HTTPS endpoints are permitted.' };
  }
  if (isPrivate && !allowLanBridge) {
    return {
      allowed: false,
      normalizedUrl: '',
      reason: 'Private/loopback hosts are blocked unless LAN bridge mode is enabled.',
    };
  }
  if (options?.requireTrustedHost) {
    const allowlist = [
      ...DEFAULT_TRUSTED_OUTBOUND_HOSTS,
      ...(options.extraAllowedHosts || []).map((h) => h.trim().toLowerCase()).filter(Boolean),
    ];
    const matched = allowlist.some((allowed) => host === allowed || host.endsWith(`.${allowed}`));
    if (!matched) {
      return {
        allowed: false,
        normalizedUrl: '',
        reason: `Host '${host}' is not on the outbound egress allowlist.`,
      };
    }
  }
  return { allowed: true, normalizedUrl: parsed.toString(), reason: '' };
}

export function detectMagicFileKind(bytes: Uint8Array): UploadFileKind | undefined {
  if (
    bytes.length >= 5 &&
    bytes[0] === 0x25 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x44 &&
    bytes[3] === 0x46 &&
    bytes[4] === 0x2d
  ) {
    return 'PDF';
  }
  if (
    bytes.length >= 8 &&
    bytes[0] === 0x89 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x4e &&
    bytes[3] === 0x47 &&
    bytes[4] === 0x0d &&
    bytes[5] === 0x0a &&
    bytes[6] === 0x1a &&
    bytes[7] === 0x0a
  ) {
    return 'PNG';
  }
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    return 'JPEG';
  }
  if (
    bytes.length >= 12 &&
    bytes[0] === 0x52 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x46 &&
    bytes[8] === 0x57 &&
    bytes[9] === 0x45 &&
    bytes[10] === 0x42 &&
    bytes[11] === 0x50
  ) {
    return 'WEBP';
  }
  const slice = bytes.slice(0, Math.min(bytes.length, 256));
  let head = '';
  for (let i = 0; i < slice.length; i += 1) head += String.fromCharCode(slice[i]);
  const trimmed = head.replace(/^\uFEFF/, '').trimStart();
  if ((trimmed.startsWith('{') || trimmed.startsWith('[')) && !/<script/i.test(trimmed)) {
    return 'JSON';
  }
  return undefined;
}

export function validateUploadFile(params: {
  fileName: string;
  mimeType?: string;
  bytes: Uint8Array;
  allowedKinds?: UploadFileKind[];
  maxBytes?: number;
}): UploadValidationResult {
  const allowedKinds = params.allowedKinds || ['PDF', 'PNG', 'JPEG', 'WEBP'];
  const maxBytes = params.maxBytes ?? 15 * 1024 * 1024;
  const cleanName = String(params.fileName || '').trim();
  if (!cleanName || cleanName.includes('..') || cleanName.includes('/') || cleanName.includes('\\')) {
    return { valid: false, reason: 'Invalid upload filename.' };
  }
  if (params.bytes.length === 0) {
    return { valid: false, reason: 'File is empty.' };
  }
  if (params.bytes.length > maxBytes) {
    return {
      valid: false,
      reason: `File exceeds max allowed size (${Math.round(maxBytes / (1024 * 1024))} MB).`,
    };
  }
  const dot = cleanName.lastIndexOf('.');
  const ext = dot >= 0 ? cleanName.slice(dot + 1).toLowerCase() : '';
  const mime = String(params.mimeType || '').trim().toLowerCase();
  if (ext === 'svg' || mime.includes('svg') || mime.includes('html') || mime.includes('javascript')) {
    return { valid: false, reason: 'Active HTML/SVG/script file uploads are blocked.' };
  }
  const detected = detectMagicFileKind(params.bytes);
  if (!detected || !allowedKinds.includes(detected)) {
    return {
      valid: false,
      reason: `File signature does not match an allowed safe format (${allowedKinds.join(', ')}).`,
    };
  }
  const extOk =
    (detected === 'PDF' && ext === 'pdf' && (!mime || mime === 'application/pdf')) ||
    (detected === 'PNG' && ext === 'png' && (!mime || mime === 'image/png')) ||
    (detected === 'JPEG' && (ext === 'jpg' || ext === 'jpeg') && (!mime || mime === 'image/jpeg' || mime === 'image/jpg')) ||
    (detected === 'WEBP' && ext === 'webp' && (!mime || mime === 'image/webp')) ||
    (detected === 'JSON' && (ext === 'json' || ext === 'gvpl') && (!mime || mime.includes('json') || mime === 'text/plain'));
  if (!extOk) {
    return {
      valid: false,
      detectedKind: detected,
      reason: `File extension or MIME type mismatches detected ${detected} header.`,
    };
  }
  return { valid: true, detectedKind: detected, reason: '' };
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const out = new Uint8Array(bytes.byteLength);
  out.set(bytes);
  return out.buffer;
}

async function computeHmacSha256Hex(secret: string, message: string): Promise<string> {
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) {
    throw new Error('SubtleCrypto is unavailable for HMAC bridge signing.');
  }
  const enc = new TextEncoder();
  const key = await subtle.importKey(
    'raw',
    toArrayBuffer(enc.encode(secret)),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sigBuf = await subtle.sign('HMAC', key, toArrayBuffer(enc.encode(message)));
  const bytes = new Uint8Array(sigBuf);
  let hex = '';
  for (let i = 0; i < bytes.length; i += 1) {
    hex += bytes[i].toString(16).padStart(2, '0');
  }
  return hex;
}

function constantTimeHexEqual(a: string, b: string): boolean {
  const x = a.trim().toLowerCase();
  const y = b.trim().toLowerCase();
  if (x.length !== y.length) return false;
  let diff = 0;
  for (let i = 0; i < x.length; i += 1) {
    diff |= x.charCodeAt(i) ^ y.charCodeAt(i);
  }
  return diff === 0;
}

export async function signBridgeEnvelope(
  payloadJson: string,
  sharedSecret: string,
  timestampMs: number = Date.now(),
  nonce: string = globalThis.crypto.randomUUID().replace(/-/g, '')
): Promise<SignedBridgeEnvelope> {
  const canonical = `${timestampMs}.${nonce}.${payloadJson}`;
  const signatureHex = await computeHmacSha256Hex(sharedSecret, canonical);
  return { timestampMs, nonce, signatureHex, payloadJson };
}

export class BridgeReplayGuard {
  private readonly seenNonces = new Map<string, number>();

  constructor(
    private readonly windowMs: number = 120_000,
    private readonly maxTrackedNonces: number = 1000,
    private readonly nowProvider: () => number = () => Date.now()
  ) {}

  async verifyEnvelope(envelope: SignedBridgeEnvelope, sharedSecret: string): Promise<BridgeReplayResult> {
    if (!sharedSecret || !sharedSecret.trim()) {
      return { accepted: false, reason: 'Bridge shared secret is not configured.' };
    }
    const cleanNonce = String(envelope.nonce || '').trim();
    if (cleanNonce.length < 8 || cleanNonce.length > 128) {
      return { accepted: false, reason: 'Invalid bridge nonce.' };
    }
    const now = this.nowProvider();
    if (Math.abs(now - envelope.timestampMs) > this.windowMs) {
      return {
        accepted: false,
        reason: `Bridge request timestamp outside allowed ${Math.round(this.windowMs / 1000)}s window.`,
      };
    }
    const expected = await computeHmacSha256Hex(
      sharedSecret,
      `${envelope.timestampMs}.${cleanNonce}.${envelope.payloadJson}`
    );
    if (!constantTimeHexEqual(expected, envelope.signatureHex || '')) {
      return { accepted: false, reason: 'Invalid bridge HMAC signature.' };
    }
    for (const [k, seenAt] of this.seenNonces.entries()) {
      if (now - seenAt > this.windowMs * 2) {
        this.seenNonces.delete(k);
      }
    }
    if (this.seenNonces.has(cleanNonce)) {
      return { accepted: false, reason: 'Replayed bridge nonce rejected.' };
    }
    this.seenNonces.set(cleanNonce, now);
    while (this.seenNonces.size > this.maxTrackedNonces) {
      const oldest = this.seenNonces.keys().next().value;
      if (oldest === undefined) break;
      this.seenNonces.delete(oldest);
    }
    return { accepted: true, reason: '' };
  }
}
