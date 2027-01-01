import {
  DEFAULT_ERP_ROOT_FOLDER,
  buildStorageFilePath,
  sanitizeRootFolder,
} from './storagePathBuilder.ts';
import { validateOutboundUrl } from './enterpriseSecurityGuards.ts';

function buildDriveAttachmentUrlPure(file: {
  id: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
  webViewLink: string;
}): string {
  const base = file.webViewLink && file.webViewLink.startsWith('https://')
    ? file.webViewLink
    : `https://drive.google.com/file/d/${encodeURIComponent(file.id)}/view?usp=drivesdk`;
  const sep = base.includes('?') ? '&' : '?';
  const params = new URLSearchParams({
    gvpl_id: file.id,
    gvpl_name: file.name.slice(0, 120),
    gvpl_size: String(Math.max(0, Math.round(file.sizeBytes || 0))),
    gvpl_mime: (file.mimeType || 'application/pdf').slice(0, 80),
  });
  return `${base}${sep}${params.toString()}`;
}

function parseDriveAttachmentPure(value?: string | null): {
  fileId: string;
  name: string;
  sizeBytes: number;
  mimeType: string;
  viewUrl: string;
} | null {
  const raw = (value || '').trim();
  if (!raw.startsWith('https://drive.google.com/')) return null;
  try {
    const parsed = new URL(raw);
    const idFromParam = parsed.searchParams.get('gvpl_id') || '';
    const pathMatch = parsed.pathname.match(/\/file\/d\/([^/]+)/);
    const fileId = idFromParam || (pathMatch ? pathMatch[1] : '');
    return {
      fileId,
      name: parsed.searchParams.get('gvpl_name') || 'ERP_Document.pdf',
      sizeBytes: Number(parsed.searchParams.get('gvpl_size') || '0') || 0,
      mimeType: parsed.searchParams.get('gvpl_mime') || 'application/pdf',
      viewUrl: raw,
    };
  } catch {
    return {
      fileId: '',
      name: 'Google Drive File',
      sizeBytes: 0,
      mimeType: 'application/pdf',
      viewUrl: raw,
    };
  }
}

export type StorageDomainCategory = 'DATABASE' | 'FILES';
export type DatabaseProviderType = 'FIREBASE_PRIMARY' | 'FIREBASE_CUSTOM' | 'PRIVATE_SERVER' | 'OTHER_CLOUD';
export type FileProviderType = 'GOOGLE_DRIVE' | 'PRIVATE_SERVER' | 'OTHER_CLOUD';
export type PrivateServerProtocol = 'REST_API' | 'WEBDAV' | 'S3_COMPATIBLE' | 'SFTP_FTP_GATEWAY';
export type OtherCloudProtocol = 'SUPABASE_REST' | 'WEBHOOK_EXTERNAL_DB';
export type StorageSyncMode = 'ACTIVE_PRIMARY' | 'LIVE_MIRROR' | 'STANDBY';
export type ConnectionProbeStatus = 'IDLE' | 'CONNECTED' | 'AUTH_ERROR' | 'LAN_BLOCKED' | 'FAILED';

export interface ConnectionTestResult {
  status: ConnectionProbeStatus;
  latencyMs: number;
  canRead: boolean;
  canWrite: boolean;
  freeBytes: number | null;
  totalBytes: number | null;
  message: string;
  testedAt: string;
}

export interface StorageConnectionProfile {
  id: string;
  category: StorageDomainCategory;
  label: string;
  protocol: PrivateServerProtocol;
  otherCloudProtocol: OtherCloudProtocol;
  hostUrl: string;
  port: string;
  rootPath: string;
  usernameOrClientId: string;
  bucketOrContainer: string;
  region: string;
  useTls: boolean;
  allowLanHttp: boolean;
  syncMode: StorageSyncMode;
}

export interface StorageProfileSecrets {
  passwordOrToken: string;
  secretAccessKey: string;
  customHeadersJson: string;
}

export interface UniversalStoragePublicConfig {
  activeDatabaseProvider: DatabaseProviderType;
  activeFileProvider: FileProviderType;
  databaseSyncMode: StorageSyncMode;
  fileSyncMode: StorageSyncMode;
  liveMirrorTarget: 'NONE' | 'PRIVATE_SERVER' | 'OTHER_CLOUD';
  allowLanHttp: boolean;
  lanAllowlistHosts: string[];
  privateDatabaseProfile: StorageConnectionProfile;
  privateFilesProfile: StorageConnectionProfile;
  otherCloudDatabaseProfile: StorageConnectionProfile;
  otherCloudFilesProfile: StorageConnectionProfile;
  updatedByName?: string;
}

export interface UniversalStorageAdminSecrets {
  privateDatabaseSecrets: StorageProfileSecrets;
  privateFilesSecrets: StorageProfileSecrets;
  otherCloudDatabaseSecrets: StorageProfileSecrets;
  otherCloudFilesSecrets: StorageProfileSecrets;
  updatedByName?: string;
}

export interface LiveMirrorStatus {
  pendingCount: number;
  lastMirrorAt: string;
  lastMirrorOk: boolean;
  lastMessage: string;
}

export interface ParsedUniversalAttachment {
  providerType: FileProviderType;
  providerLabel: string;
  fileId: string;
  name: string;
  sizeBytes: number;
  mimeType: string;
  viewUrl: string;
  treePath: string;
}

export interface EndpointValidationResult {
  valid: boolean;
  normalizedBaseUrl: string;
  isLanHost: boolean;
  usesCleartextHttp: boolean;
  reason: string;
}

export interface WebDavQuotaInfo {
  availableBytes: number | null;
  usedBytes: number | null;
}

export interface SignedAwsHeaders {
  authorization: string;
  amzDate: string;
  contentSha256: string;
  host: string;
}

export interface DecryptedStorageBundle {
  config: UniversalStoragePublicConfig;
  secrets: UniversalStorageAdminSecrets;
  exportedAt: string;
  exportedBy: string;
}

export type OfflineQueueKind = 'MIRROR_DOC' | 'FILE_UPLOAD';

export interface OfflineStorageQueueItem {
  id: string;
  kind: OfflineQueueKind;
  profileId: string;
  isOtherCloud: boolean;
  collectionName: string;
  docId: string;
  payloadJson: string; // Full JSON for MIRROR_DOC or base64 payload for FILE_UPLOAD
  relativeTreePath: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  sha256Hex: string;
  createdAtIso: string;
  retryCount: number;
  lastError: string;
}

export interface CollectionIntegrityCheck {
  collection: string;
  label: string;
  docCount: number;
  byteSize: number;
  sourceSha256: string;
  targetSha256: string;
  verified: boolean;
}

export interface MigrationCheckpoint {
  checkpointId: string;
  direction: 'PUSH' | 'PULL';
  profileId: string;
  profileLabel: string;
  isOtherCloud: boolean;
  completedCollections: string[];
  copiedDocs: number;
  totalCollections: number;
  lastError: string;
  updatedAtIso: string;
}

export interface MigrationIntegrityReport {
  direction: 'PUSH' | 'PULL';
  profileLabel: string;
  totalCollections: number;
  verifiedCollections: number;
  totalDocs: number;
  totalBytes: number;
  manifestSha256: string;
  allChecksumsMatched: boolean;
  resumedFromCount: number;
  sourceDataProtected: boolean;
  adminVerifiedSafetyUnlock: boolean;
  verifiedByAdmin: string;
  verifiedAtIso: string;
  collectionChecks: CollectionIntegrityCheck[];
}

export type StorageActivityTone = 'INFO' | 'SUCCESS' | 'WARNING' | 'DANGER';

export interface StorageActivityEntry {
  id: string;
  timestamp: string;
  actorName: string;
  action: string;
  targetLabel: string;
  summary: string;
  tone: StorageActivityTone;
}

export type StorageDiagnosticCategory =
  | 'FIRESTORE_PERMISSION'
  | 'CORS_BLOCKED'
  | 'TIMEOUT'
  | 'AUTH_REJECTED'
  | 'LAN_POLICY_BLOCKED'
  | 'SSL_CERTIFICATE'
  | 'NETWORK_UNREACHABLE'
  | 'VALIDATION'
  | 'SERVER_ERROR';

export interface StorageDiagnosticError {
  category: StorageDiagnosticCategory;
  title: string;
  detail: string;
  suggestedFix: string;
  operationLabel: string;
  timestamp: string;
}

export const STORAGE_CONFIG_COLLECTION = 'storage_config';
export const STORAGE_CONFIG_PUBLIC_DOC = 'main';
export const STORAGE_CONFIG_SECRETS_DOC = 'admin_secrets';
export const CONFIG_ENC_FORMAT = 'GVPL_STORAGE_CONFIG_ENC_V1';
export const CONFIG_PBKDF2_ITERATIONS = 120000;
export const EMPTY_SHA256_HEX = 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855';
export const SECRET_MASK = '********';
export const DEFAULT_LAN_ALLOWLIST_HOSTS = ['127.0.0.1', 'localhost'];

export function createDefaultProfile(
  id: string,
  category: StorageDomainCategory,
  label: string,
  protocol: PrivateServerProtocol = 'REST_API',
  otherCloudProtocol: OtherCloudProtocol = 'SUPABASE_REST'
): StorageConnectionProfile {
  return {
    id,
    category,
    label,
    protocol,
    otherCloudProtocol,
    hostUrl: '',
    port: '',
    rootPath: DEFAULT_ERP_ROOT_FOLDER,
    usernameOrClientId: '',
    bucketOrContainer: 'gvpl-erp',
    region: 'us-east-1',
    useTls: true,
    allowLanHttp: false,
    syncMode: 'STANDBY',
  };
}

export function createDefaultPublicStorageConfig(): UniversalStoragePublicConfig {
  return {
    activeDatabaseProvider: 'FIREBASE_PRIMARY',
    activeFileProvider: 'GOOGLE_DRIVE',
    databaseSyncMode: 'ACTIVE_PRIMARY',
    fileSyncMode: 'ACTIVE_PRIMARY',
    liveMirrorTarget: 'NONE',
    allowLanHttp: false,
    lanAllowlistHosts: [...DEFAULT_LAN_ALLOWLIST_HOSTS],
    privateDatabaseProfile: createDefaultProfile('private_db', 'DATABASE', 'Private Server Database', 'REST_API'),
    privateFilesProfile: createDefaultProfile('private_files', 'FILES', 'Private Server Files', 'WEBDAV'),
    otherCloudDatabaseProfile: createDefaultProfile('other_cloud_db', 'DATABASE', 'Other Cloud Database', 'REST_API', 'SUPABASE_REST'),
    otherCloudFilesProfile: createDefaultProfile('other_cloud_files', 'FILES', 'Other Cloud Files', 'REST_API', 'SUPABASE_REST'),
    updatedByName: '',
  };
}

export function createDefaultAdminStorageSecrets(): UniversalStorageAdminSecrets {
  const emptySec = (): StorageProfileSecrets => ({
    passwordOrToken: '',
    secretAccessKey: '',
    customHeadersJson: '{}',
  });
  return {
    privateDatabaseSecrets: emptySec(),
    privateFilesSecrets: emptySec(),
    otherCloudDatabaseSecrets: emptySec(),
    otherCloudFilesSecrets: emptySec(),
    updatedByName: '',
  };
}

const IPV4_REGEX = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/;

export function isPrivateLanHost(rawHost: string): boolean {
  const host = (rawHost || '').trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!host) return false;
  if (host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '10.0.2.2') return true;
  if (host.endsWith('.local') || host.endsWith('.lan') || host.endsWith('.internal') || host.endsWith('.ts.net')) {
    return true;
  }
  const m = host.match(IPV4_REGEX);
  if (!m) return false;
  const octets = m.slice(1).map((n) => Number(n));
  if (octets.length !== 4 || octets.some((n) => !Number.isInteger(n) || n < 0 || n > 255)) return false;
  const [a, b] = octets;
  return (
    a === 10 ||
    a === 127 ||
    (a === 192 && b === 168) ||
    (a === 172 && b >= 16 && b <= 31) ||
    (a === 100 && b >= 64 && b <= 127)
  );
}

export function normalizeAllowlistHost(raw: string): string {
  let s = (raw || '')
    .trim()
    .toLowerCase()
    .replace(/^https?:\/\//i, '')
    .split('/')[0]
    .split('?')[0]
    .split('#')[0]
    .trim();
  if (s.startsWith('[')) {
    return s.slice(1).split(']')[0].trim();
  }
  const colonCount = (s.match(/:/g) || []).length;
  if (colonCount === 1) {
    s = s.split(':')[0].trim();
  }
  return s;
}

export function mergePreservingMaskedSecretsWeb(
  incoming: UniversalStorageAdminSecrets,
  existing: UniversalStorageAdminSecrets,
  preserveBlankFromExisting = false
): UniversalStorageAdminSecrets {
  const mergeSlot = (inc: StorageProfileSecrets, cur: StorageProfileSecrets): StorageProfileSecrets => {
    const incToken = (inc.passwordOrToken || '').trim();
    const incS3 = (inc.secretAccessKey || '').trim();
    const incHeaders = (inc.customHeadersJson || '').trim();
    return {
      passwordOrToken:
        incToken === SECRET_MASK
          ? cur.passwordOrToken
          : preserveBlankFromExisting && !incToken
            ? cur.passwordOrToken
            : inc.passwordOrToken,
      secretAccessKey:
        incS3 === SECRET_MASK
          ? cur.secretAccessKey
          : preserveBlankFromExisting && !incS3
            ? cur.secretAccessKey
            : inc.secretAccessKey,
      customHeadersJson:
        incHeaders === SECRET_MASK
          ? cur.customHeadersJson
          : preserveBlankFromExisting &&
              (!incHeaders || incHeaders === '{}') &&
              cur.customHeadersJson.trim() &&
              cur.customHeadersJson.trim() !== '{}'
            ? cur.customHeadersJson
            : inc.customHeadersJson || '{}',
    };
  };
  return {
    privateDatabaseSecrets: mergeSlot(incoming.privateDatabaseSecrets, existing.privateDatabaseSecrets),
    privateFilesSecrets: mergeSlot(incoming.privateFilesSecrets, existing.privateFilesSecrets),
    otherCloudDatabaseSecrets: mergeSlot(incoming.otherCloudDatabaseSecrets, existing.otherCloudDatabaseSecrets),
    otherCloudFilesSecrets: mergeSlot(incoming.otherCloudFilesSecrets, existing.otherCloudFilesSecrets),
    updatedByName: incoming.updatedByName || existing.updatedByName || '',
  };
}

export function classifyStorageErrorWeb(
  operationLabel: string,
  rawError: string,
  timestamp?: string
): StorageDiagnosticError {
  const detail = (rawError || '').trim() || 'Unknown storage error.';
  const lower = detail.toLowerCase();
  const ts = timestamp || new Date().toLocaleTimeString();

  if (
    lower.includes('permission_denied') ||
    lower.includes('missing or insufficient permissions') ||
    lower.includes('permission denied on')
  ) {
    return {
      category: 'FIRESTORE_PERMISSION',
      title: 'Firestore Permission Error',
      detail,
      suggestedFix:
        'Confirm your Google account is an active Workspace Admin in User Master, ensure Firestore rules are deployed, and retry. Your form inputs remain intact.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (lower.includes('cors') || lower.includes('access-control-allow') || lower.includes('preflight')) {
    return {
      category: 'CORS_BLOCKED',
      title: 'CORS Blocked',
      detail,
      suggestedFix:
        'Ensure your Private Server responds 204 to OPTIONS preflight BEFORE token authentication and allows GVPL, WebDAV, and S3 headers.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (lower.includes('timeout') || lower.includes('timed out') || lower.includes('aborted')) {
    return {
      category: 'TIMEOUT',
      title: 'Timeout',
      detail,
      suggestedFix:
        'Check that the Private Server is running, reachable on your LAN or Cloudflare/Tailscale tunnel, and not blocked by a firewall.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (
    lower.includes('401') ||
    lower.includes('403') ||
    lower.includes('auth') ||
    lower.includes('unauthorized') ||
    lower.includes('rejected') ||
    lower.includes('signature')
  ) {
    return {
      category: 'AUTH_REJECTED',
      title: 'Auth 401/403',
      detail,
      suggestedFix:
        'Verify your Username, Bearer Token / Password, S3 Access Key & Secret Key, or custom headers in the Admin Vault.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (
    lower.includes('allowlist') ||
    lower.includes('lan http') ||
    lower.includes('public internet servers must use https') ||
    lower.includes('cleartext')
  ) {
    return {
      category: 'LAN_POLICY_BLOCKED',
      title: 'LAN Policy Blocked',
      detail,
      suggestedFix:
        "Enable 'Allow Local LAN HTTP (Office Wi-Fi)' and verify the host is in your LAN HTTP Allowlist, or switch to an HTTPS tunnel.",
      operationLabel,
      timestamp: ts,
    };
  }
  if (
    lower.includes('ssl') ||
    lower.includes('certificate') ||
    lower.includes('pkix') ||
    lower.includes('handshake')
  ) {
    return {
      category: 'SSL_CERTIFICATE',
      title: 'SSL Certificate Error',
      detail,
      suggestedFix:
        'Use a valid TLS certificate (Cloudflare Tunnel, Tailscale HTTPS, or Let’s Encrypt) for HTTPS connections.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (
    lower.includes('enter a valid') ||
    lower.includes('malformed') ||
    lower.includes('required') ||
    lower.includes('configure ')
  ) {
    return {
      category: 'VALIDATION',
      title: 'Invalid Configuration',
      detail,
      suggestedFix: 'Check Host URL, Port, Bucket/Region, and required credentials in the form above.',
      operationLabel,
      timestamp: ts,
    };
  }
  if (
    lower.includes('unreachable') ||
    lower.includes('failed to fetch') ||
    lower.includes('networkerror') ||
    lower.includes('econnrefused') ||
    lower.includes('load failed')
  ) {
    return {
      category: 'NETWORK_UNREACHABLE',
      title: 'Server Unreachable / CORS',
      detail,
      suggestedFix:
        'Verify the server is running and CORS headers / HTTPS tunnel are configured cleanly, then click Retry.',
      operationLabel,
      timestamp: ts,
    };
  }
  return {
    category: 'SERVER_ERROR',
    title: 'Server / API Error',
    detail,
    suggestedFix: 'Inspect server logs or HTTP status response and retry.',
    operationLabel,
    timestamp: ts,
  };
}

export function buildNormalizedBaseUrl(
  rawHostUrl: string,
  port = '',
  useTls = true,
  allowLanHttp = false
): string {
  const trimmed = (rawHostUrl || '').trim().replace(/^['"]+|['"]+$/g, '').trim();
  if (!trimmed) return '';
  const cleanPort = Number((port || '').trim());
  const validManualPort = Number.isInteger(cleanPort) && cleanPort >= 1 && cleanPort <= 65535 ? cleanPort : null;
  let withScheme = trimmed;
  if (!/^https?:\/\//i.test(trimmed)) {
    let inferHttpForLocal = false;
    if (allowLanHttp) {
      try {
        const probe = new URL(`https://${trimmed}`);
        const probePort = probe.port ? Number(probe.port) : validManualPort;
        if (isPrivateLanHost(probe.hostname) && probePort !== null && probePort !== 443) {
          inferHttpForLocal = true;
        }
      } catch {
        // ignore probe error; regular URL parse below will validate
      }
    }
    const scheme = !useTls || inferHttpForLocal ? 'http' : 'https';
    withScheme = `${scheme}://${trimmed}`;
  }
  try {
    const parsed = new URL(withScheme);
    const scheme = parsed.protocol.replace(':', '').toLowerCase();
    const host = parsed.hostname;
    if (!host) return '';
    const urlPort = parsed.port ? Number(parsed.port) : null;
    const finalPort = urlPort || validManualPort;
    const portSuffix =
      !finalPort || (scheme === 'https' && finalPort === 443) || (scheme === 'http' && finalPort === 80)
        ? ''
        : `:${finalPort}`;
    const basePath = parsed.pathname.replace(/\/+$/g, '');
    return `${scheme}://${host}${portSuffix}${basePath}`;
  } catch {
    return '';
  }
}

export function validateStorageEndpoint(
  profile: Pick<StorageConnectionProfile, 'hostUrl' | 'port' | 'useTls' | 'allowLanHttp'> & {
    protocol?: PrivateServerProtocol;
  },
  globalAllowLanHttp: boolean,
  allowlistHosts: string[] = []
): EndpointValidationResult {
  const rawHost = (profile.hostUrl || '').trim().replace(/^['"]+|['"]+$/g, '').trim();
  if (/^(?:sftp|ftp|ftps):\/\//i.test(rawHost)) {
    return {
      valid: false,
      normalizedBaseUrl: '',
      isLanHost: false,
      usesCleartextHttp: false,
      reason:
        'Raw sftp:// or ftp:// sockets cannot run directly in browser/mobile clients. Start the HTTP/HTTPS LAN Gateway Bridge (port 8787 exposing /api/health, /api/files/*, and /api/db/collections/*) and enter its http:// or https:// URL.',
    };
  }
  const allowLan = Boolean(globalAllowLanHttp || profile.allowLanHttp);
  const normalizedBaseUrl = buildNormalizedBaseUrl(profile.hostUrl, profile.port, profile.useTls, allowLan);
  if (!normalizedBaseUrl) {
    return {
      valid: false,
      normalizedBaseUrl: '',
      isLanHost: false,
      usesCleartextHttp: false,
      reason: 'Enter a valid server host or URL (for example https://nas.gvpl.in or http://raspberrypi.local:8080).',
    };
  }
  const parsed = new URL(normalizedBaseUrl);
  const scheme = parsed.protocol.replace(':', '').toLowerCase();
  const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
  if (scheme !== 'https' && scheme !== 'http') {
    return {
      valid: false,
      normalizedBaseUrl: '',
      isLanHost: false,
      usesCleartextHttp: false,
      reason: 'Only HTTP or HTTPS endpoints are supported.',
    };
  }
  const ssrfCheck = validateOutboundUrl(normalizedBaseUrl, { allowLanBridge: true });
  if (
    !ssrfCheck.allowed &&
    /metadata|Embedded credentials|unsafe URI scheme|whitespace|Malformed/i.test(ssrfCheck.reason)
  ) {
    return {
      valid: false,
      normalizedBaseUrl,
      isLanHost: false,
      usesCleartextHttp: scheme === 'http',
      reason: ssrfCheck.reason,
    };
  }
  const effectivePort = parsed.port || (profile.port || '').trim();
  if (profile.protocol === 'SFTP_FTP_GATEWAY' && (effectivePort === '22' || effectivePort === '21' || effectivePort === '990')) {
    return {
      valid: false,
      normalizedBaseUrl: '',
      isLanHost: false,
      usesCleartextHttp: false,
      reason: `Port ${effectivePort} is raw SFTP/FTP, not the HTTP gateway port. Use the LAN HTTP Gateway Bridge port (default 8787) exposing /api/health, /api/files/upload, and /api/db/collections/:name.`,
    };
  }
  const isLanHost = isPrivateLanHost(host);
  const usesCleartextHttp = scheme === 'http';
  if (usesCleartextHttp) {
    if (!isLanHost) {
      return {
        valid: false,
        normalizedBaseUrl,
        isLanHost: false,
        usesCleartextHttp: true,
        reason: "Public internet servers must use HTTPS (TLS). Use Cloudflare Tunnel or Let's Encrypt for https://.",
      };
    }
    if (!allowLan) {
      return {
        valid: false,
        normalizedBaseUrl,
        isLanHost: true,
        usesCleartextHttp: true,
        reason: "Enable 'Allow LAN HTTP (Local Server)' to connect over unencrypted local HTTP.",
      };
    }
    const cleanAllowlist = allowlistHosts.map(normalizeAllowlistHost).filter(Boolean);
    if (cleanAllowlist.length > 0 && !cleanAllowlist.some((h) => h === host)) {
      return {
        valid: false,
        normalizedBaseUrl,
        isLanHost: true,
        usesCleartextHttp: true,
        reason: `Host '${host}' is not in your Admin LAN HTTP Allowlist.`,
      };
    }
  }
  return {
    valid: true,
    normalizedBaseUrl,
    isLanHost,
    usesCleartextHttp,
    reason: 'Valid endpoint',
  };
}

export function parseCustomHeadersJson(rawJson?: string | null): Record<string, string> {
  const text = (rawJson || '').trim();
  if (!text || text === '{}') return {};
  try {
    const parsed = JSON.parse(text) as Record<string, unknown>;
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {};
    const out: Record<string, string> = {};
    for (const [k, v] of Object.entries(parsed)) {
      const cleanKey = k.trim();
      if (!cleanKey || /[\r\n]/.test(cleanKey)) continue;
      if (v === null || v === undefined) continue;
      out[cleanKey] = String(v).replace(/[\r\n]/g, '');
    }
    return out;
  } catch {
    return {};
  }
}

function getSubtleCrypto(): SubtleCrypto {
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) {
    throw new Error('Web Crypto API (crypto.subtle) is required for S3 Signature v4.');
  }
  return subtle;
}

function toHex(buf: ArrayBuffer | Uint8Array): string {
  const bytes = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export async function sha256HexWeb(data: Uint8Array | string): Promise<string> {
  const subtle = getSubtleCrypto();
  const bytes = typeof data === 'string' ? new TextEncoder().encode(data) : data;
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const digest = await subtle.digest('SHA-256', copy.buffer);
  return toHex(digest);
}

async function hmacSha256Raw(key: Uint8Array | string, data: string): Promise<Uint8Array> {
  const subtle = getSubtleCrypto();
  const rawKey = typeof key === 'string' ? new TextEncoder().encode(key) : key;
  const keyCopy = new Uint8Array(rawKey.byteLength);
  keyCopy.set(rawKey);
  const cryptoKey = await subtle.importKey('raw', keyCopy.buffer, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const msgBytes = new TextEncoder().encode(data);
  const msgCopy = new Uint8Array(msgBytes.byteLength);
  msgCopy.set(msgBytes);
  const sig = await subtle.sign('HMAC', cryptoKey, msgCopy.buffer);
  return new Uint8Array(sig);
}

function encodeRfc3986(str: string): string {
  return encodeURIComponent(str).replace(/[!'()*]/g, (c) => '%' + c.charCodeAt(0).toString(16).toUpperCase());
}

function canonicalizeQueryString(qs: string): string {
  const clean = (qs || '').trim().replace(/^\?/, '');
  if (!clean) return '';
  return clean
    .split('&')
    .filter(Boolean)
    .map((part) => {
      const idx = part.indexOf('=');
      if (idx >= 0) {
        return [encodeRfc3986(part.slice(0, idx)), encodeRfc3986(part.slice(idx + 1))] as const;
      }
      return [encodeRfc3986(part), ''] as const;
    })
    .sort((a, b) => (a[0] === b[0] ? a[1].localeCompare(b[1]) : a[0].localeCompare(b[0])))
    .map(([k, v]) => `${k}=${v}`)
    .join('&');
}

export function isVirtualHostedS3Url(endpointBaseUrl: string, bucket: String | string): boolean {
  const cleanBucket = String(bucket || '').trim().replace(/^\/+|\/+$/g, '').toLowerCase();
  if (!cleanBucket) return false;
  try {
    const host = new URL(endpointBaseUrl.replace(/\/+$/, '')).hostname.toLowerCase();
    if (!host) return false;
    if (
      host === `${cleanBucket}.s3.amazonaws.com` ||
      host.startsWith(`${cleanBucket}.s3.`) ||
      host.startsWith(`${cleanBucket}.s3-`)
    ) {
      return true;
    }
    return (
      host.startsWith(`${cleanBucket}.`) &&
      (host.endsWith('.amazonaws.com') ||
        host.endsWith('.r2.cloudflarestorage.com') ||
        host.endsWith('.digitaloceanspaces.com') ||
        host.endsWith('.backblazeb2.com') ||
        host.endsWith('.wasabisys.com'))
    );
  } catch {
    return false;
  }
}

export function buildS3ObjectUrlWeb(opts: {
  endpointBaseUrl: string;
  bucket: string;
  objectKey?: string;
  queryString?: string;
}): string {
  const base = opts.endpointBaseUrl.replace(/\/+$/, '');
  const cleanBucket = opts.bucket.trim().replace(/^\/+|\/+$/g, '');
  const cleanKey = (opts.objectKey || '').trim().replace(/^\/+/, '');
  const virtualHosted = isVirtualHostedS3Url(base, cleanBucket);
  const rawSegs = virtualHosted
    ? cleanKey.split('/').filter(Boolean)
    : [cleanBucket, ...cleanKey.split('/')].filter(Boolean);
  const pathPart = rawSegs.length ? '/' + rawSegs.map((s) => encodeRfc3986(s)).join('/') : '';
  const cleanQuery = (opts.queryString || '').trim().replace(/^\?/, '');
  return cleanQuery ? `${base}${pathPart}?${cleanQuery}` : `${base}${pathPart}`;
}

export async function signS3RequestWeb(opts: {
  method: string;
  endpointBaseUrl: string;
  bucket: string;
  objectKey: string;
  queryString?: string;
  region?: string;
  accessKeyId: string;
  secretAccessKey: string;
  payloadBytes?: Uint8Array;
  timestampUtc?: Date;
}): Promise<SignedAwsHeaders> {
  const parsed = new URL(opts.endpointBaseUrl.replace(/\/+$/, ''));
  const port = parsed.port ? Number(parsed.port) : null;
  const scheme = parsed.protocol.replace(':', '').toLowerCase();
  const portSuffix =
    !port || (scheme === 'https' && port === 443) || (scheme === 'http' && port === 80) ? '' : `:${port}`;
  const hostHeader = `${parsed.hostname}${portSuffix}`;

  const d = opts.timestampUtc || new Date();
  const iso = d.toISOString().replace(/[-:]/g, '');
  const dateStamp = iso.slice(0, 8);
  const amzDate = `${iso.slice(0, 15)}Z`;
  const cleanRegion = (opts.region || 'us-east-1').trim() || 'us-east-1';
  const payload = opts.payloadBytes || new Uint8Array(0);
  const payloadHash = payload.byteLength === 0 ? EMPTY_SHA256_HEX : await sha256HexWeb(payload);

  const basePath = parsed.pathname.replace(/\/+$/g, '');
  const cleanBucket = opts.bucket.trim().replace(/^\/+|\/+$/g, '');
  const cleanKey = opts.objectKey.trim().replace(/^\/+/, '');
  const virtualHosted = isVirtualHostedS3Url(opts.endpointBaseUrl, cleanBucket);
  const rawSegs = virtualHosted
    ? [basePath, ...cleanKey.split('/')].filter(Boolean)
    : [basePath, cleanBucket, ...cleanKey.split('/')].filter(Boolean);
  const canonicalUri = '/' + rawSegs.map((s) => encodeRfc3986(s)).join('/');
  const canonicalQuery = canonicalizeQueryString(opts.queryString || '');
  const canonicalHeaders = `host:${hostHeader}\nx-amz-content-sha256:${payloadHash}\nx-amz-date:${amzDate}\n`;
  const signedHeaders = 'host;x-amz-content-sha256;x-amz-date';
  const canonicalRequest = [
    opts.method.toUpperCase(),
    canonicalUri,
    canonicalQuery,
    canonicalHeaders,
    signedHeaders,
    payloadHash,
  ].join('\n');

  const credentialScope = `${dateStamp}/${cleanRegion}/s3/aws4_request`;
  const stringToSign = [
    'AWS4-HMAC-SHA256',
    amzDate,
    credentialScope,
    await sha256HexWeb(canonicalRequest),
  ].join('\n');

  const kDate = await hmacSha256Raw(`AWS4${opts.secretAccessKey.trim()}`, dateStamp);
  const kRegion = await hmacSha256Raw(kDate, cleanRegion);
  const kService = await hmacSha256Raw(kRegion, 's3');
  const kSigning = await hmacSha256Raw(kService, 'aws4_request');
  const sig = toHex(await hmacSha256Raw(kSigning, stringToSign));

  return {
    authorization: `AWS4-HMAC-SHA256 Credential=${opts.accessKeyId.trim()}/${credentialScope}, SignedHeaders=${signedHeaders}, Signature=${sig}`,
    amzDate,
    contentSha256: payloadHash,
    host: hostHeader,
  };
}

export function parseWebDavQuotaXml(xmlBody: string): WebDavQuotaInfo {
  const availMatch = xmlBody.match(
    /<(?:[a-zA-Z0-9_-]+:)?quota-available-bytes>\s*(\d+)\s*<\/(?:[a-zA-Z0-9_-]+:)?quota-available-bytes>/i
  );
  const usedMatch = xmlBody.match(
    /<(?:[a-zA-Z0-9_-]+:)?quota-used-bytes>\s*(\d+)\s*<\/(?:[a-zA-Z0-9_-]+:)?quota-used-bytes>/i
  );
  return {
    availableBytes: availMatch ? Number(availMatch[1]) : null,
    usedBytes: usedMatch ? Number(usedMatch[1]) : null,
  };
}

export function buildUniversalAttachmentString(opts: {
  providerType: FileProviderType;
  providerLabel: string;
  fileId: string;
  name: string;
  sizeBytes: number;
  mimeType: string;
  viewUrl: string;
  treePath: string;
}): string {
  if (opts.providerType === 'GOOGLE_DRIVE' && opts.viewUrl.startsWith('https://drive.google.com/')) {
    return buildDriveAttachmentUrlPure({
      id: opts.fileId,
      name: opts.name,
      mimeType: opts.mimeType,
      sizeBytes: opts.sizeBytes,
      webViewLink: opts.viewUrl,
    });
  }
  const params = new URLSearchParams({
    name: opts.name.slice(0, 140),
    size: String(Math.max(0, Math.round(opts.sizeBytes || 0))),
    mime: (opts.mimeType || 'application/pdf').slice(0, 80),
    provider: opts.providerType,
    label: (opts.providerLabel || opts.providerType).slice(0, 60),
    path: (opts.treePath || '').slice(0, 260),
    url: (opts.viewUrl || '').slice(0, 500),
  });
  const safeId = encodeURIComponent((opts.fileId || opts.name).slice(0, 140));
  return `gvpl-storage://${opts.providerType.toLowerCase()}/${safeId}?${params.toString()}`;
}

export function parseUniversalAttachment(rawValue?: string | null): ParsedUniversalAttachment | null {
  const raw = (rawValue || '').trim();
  if (!raw || raw.startsWith('data:image/')) return null;

  const legacyDrive = parseDriveAttachmentPure(raw);
  if (legacyDrive) {
    return {
      providerType: 'GOOGLE_DRIVE',
      providerLabel: '5 TB Google Drive',
      fileId: legacyDrive.fileId,
      name: legacyDrive.name,
      sizeBytes: legacyDrive.sizeBytes,
      mimeType: legacyDrive.mimeType,
      viewUrl: legacyDrive.viewUrl,
      treePath: buildStorageFilePath({ originalFileName: legacyDrive.name }),
    };
  }

  if (raw.startsWith('gvpl-storage://')) {
    try {
      const normalizedForUrl = raw.replace(/^gvpl-storage:\/\//i, 'https://');
      const parsed = new URL(normalizedForUrl);
      const pTypeRaw = parsed.searchParams.get('provider') || 'PRIVATE_SERVER';
      const providerType: FileProviderType =
        pTypeRaw === 'GOOGLE_DRIVE' || pTypeRaw === 'OTHER_CLOUD' ? pTypeRaw : 'PRIVATE_SERVER';
      const fileId = decodeURIComponent(parsed.pathname.replace(/^\/+/, '')) || 'file';
      return {
        providerType,
        providerLabel: parsed.searchParams.get('label') || providerType,
        fileId,
        name: parsed.searchParams.get('name') || 'ERP_Document.pdf',
        sizeBytes: Number(parsed.searchParams.get('size') || '0') || 0,
        mimeType: parsed.searchParams.get('mime') || 'application/pdf',
        viewUrl: parsed.searchParams.get('url') || '',
        treePath: parsed.searchParams.get('path') || '',
      };
    } catch {
      return null;
    }
  }

  if (raw.startsWith('https://') || raw.startsWith('http://')) {
    try {
      const u = new URL(raw);
      const name = u.pathname.split('/').filter(Boolean).pop() || 'ERP_Document';
      return {
        providerType: 'PRIVATE_SERVER',
        providerLabel: 'External Server',
        fileId: name,
        name,
        sizeBytes: 0,
        mimeType: name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream',
        viewUrl: raw,
        treePath: name,
      };
    } catch {
      return null;
    }
  }
  return null;
}

export function normalizePublicStorageConfig(raw?: Partial<UniversalStoragePublicConfig> | null): UniversalStoragePublicConfig {
  const def = createDefaultPublicStorageConfig();
  if (!raw || typeof raw !== 'object') return def;
  const mergeProf = (
    p: Partial<StorageConnectionProfile> | undefined,
    fb: StorageConnectionProfile
  ): StorageConnectionProfile => ({
    ...fb,
    ...(p || {}),
    rootPath: sanitizeRootFolder(p?.rootPath || fb.rootPath),
    region: (p?.region || fb.region || 'us-east-1').trim(),
    useTls: p?.useTls ?? fb.useTls,
    allowLanHttp: Boolean(p?.allowLanHttp ?? fb.allowLanHttp),
  });
  const mirror = raw.liveMirrorTarget === 'PRIVATE_SERVER' || raw.liveMirrorTarget === 'OTHER_CLOUD'
    ? raw.liveMirrorTarget
    : 'NONE';
  return {
    activeDatabaseProvider: raw.activeDatabaseProvider || def.activeDatabaseProvider,
    activeFileProvider: raw.activeFileProvider || def.activeFileProvider,
    databaseSyncMode: raw.databaseSyncMode || def.databaseSyncMode,
    fileSyncMode: raw.fileSyncMode || def.fileSyncMode,
    liveMirrorTarget: mirror,
    allowLanHttp: Boolean(raw.allowLanHttp),
    lanAllowlistHosts: Array.isArray(raw.lanAllowlistHosts)
      ? Array.from(new Set(raw.lanAllowlistHosts.map((x) => String(x).trim()).filter(Boolean)))
      : [...def.lanAllowlistHosts],
    privateDatabaseProfile: mergeProf(raw.privateDatabaseProfile, def.privateDatabaseProfile),
    privateFilesProfile: mergeProf(raw.privateFilesProfile, def.privateFilesProfile),
    otherCloudDatabaseProfile: mergeProf(raw.otherCloudDatabaseProfile, def.otherCloudDatabaseProfile),
    otherCloudFilesProfile: mergeProf(raw.otherCloudFilesProfile, def.otherCloudFilesProfile),
    updatedByName: raw.updatedByName || '',
  };
}

export function normalizeAdminStorageSecrets(raw?: Partial<UniversalStorageAdminSecrets> | null): UniversalStorageAdminSecrets {
  const def = createDefaultAdminStorageSecrets();
  if (!raw || typeof raw !== 'object') return def;
  const mergeSec = (s?: Partial<StorageProfileSecrets>): StorageProfileSecrets => ({
    passwordOrToken: String(s?.passwordOrToken || ''),
    secretAccessKey: String(s?.secretAccessKey || ''),
    customHeadersJson: String(s?.customHeadersJson || '{}') || '{}',
  });
  return {
    privateDatabaseSecrets: mergeSec(raw.privateDatabaseSecrets),
    privateFilesSecrets: mergeSec(raw.privateFilesSecrets),
    otherCloudDatabaseSecrets: mergeSec(raw.otherCloudDatabaseSecrets),
    otherCloudFilesSecrets: mergeSec(raw.otherCloudFilesSecrets),
    updatedByName: raw.updatedByName || '',
  };
}

function bytesToBase64(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function base64ToBytes(b64: string): Uint8Array {
  const clean = (b64 || '').replace(/\s+/g, '');
  const bin = atob(clean);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

export async function deriveAesGcmKeyFromPassphrase(
  passphrase: string,
  salt: Uint8Array,
  iterations = CONFIG_PBKDF2_ITERATIONS,
  usages: KeyUsage[] = ['encrypt', 'decrypt']
): Promise<CryptoKey> {
  const subtle = getSubtleCrypto();
  const passRaw = new TextEncoder().encode(passphrase);
  const passBuf = new Uint8Array(passRaw.byteLength);
  passBuf.set(passRaw);
  const baseKey = await subtle.importKey('raw', passBuf.buffer, 'PBKDF2', false, ['deriveKey']);
  const saltBuf = new Uint8Array(salt.byteLength);
  saltBuf.set(salt);
  return subtle.deriveKey(
    {
      name: 'PBKDF2',
      salt: saltBuf.buffer,
      iterations,
      hash: 'SHA-256',
    },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    usages
  );
}

export async function encryptStorageConfigBundleWeb(opts: {
  config: UniversalStoragePublicConfig;
  secrets: UniversalStorageAdminSecrets;
  passphrase: string;
  exportedBy?: string;
}): Promise<string> {
  const cleanPass = (opts.passphrase || '').trim();
  if (cleanPass.length < 6) {
    throw new Error('Use an export password of at least 6 characters.');
  }
  const salt = globalThis.crypto.getRandomValues(new Uint8Array(16));
  const iv = globalThis.crypto.getRandomValues(new Uint8Array(12));
  const aesKey = await deriveAesGcmKeyFromPassphrase(cleanPass, salt, CONFIG_PBKDF2_ITERATIONS, ['encrypt']);
  const plainJson = JSON.stringify({
    publicConfig: normalizePublicStorageConfig(opts.config),
    adminSecrets: normalizeAdminStorageSecrets(opts.secrets),
  });
  const plainRaw = new TextEncoder().encode(plainJson);
  const plainBuf = new Uint8Array(plainRaw.byteLength);
  plainBuf.set(plainRaw);
  const ivBuf = new Uint8Array(iv.byteLength);
  ivBuf.set(iv);
  const cipherBuf = await getSubtleCrypto().encrypt(
    { name: 'AES-GCM', iv: ivBuf.buffer, tagLength: 128 },
    aesKey,
    plainBuf.buffer
  );
  return JSON.stringify(
    {
      format: CONFIG_ENC_FORMAT,
      version: 1,
      kdf: 'PBKDF2-HMAC-SHA256',
      iterations: CONFIG_PBKDF2_ITERATIONS,
      cipher: 'AES-256-GCM',
      exportedAt: new Date().toISOString(),
      exportedBy: (opts.exportedBy || 'GVPL Admin').trim() || 'GVPL Admin',
      saltB64: bytesToBase64(salt),
      ivB64: bytesToBase64(iv),
      ciphertextB64: bytesToBase64(new Uint8Array(cipherBuf)),
    },
    null,
    2
  );
}

export async function decryptStorageConfigBundleWeb(
  encryptedJsonText: string,
  passphrase: string
): Promise<DecryptedStorageBundle> {
  const cleanPass = (passphrase || '').trim();
  if (!cleanPass) {
    throw new Error('Enter the password used to encrypt this config file.');
  }
  let envelope: Record<string, unknown>;
  try {
    envelope = JSON.parse((encryptedJsonText || '').trim()) as Record<string, unknown>;
  } catch {
    throw new Error('Invalid JSON in configuration file.');
  }
  if (envelope?.format !== CONFIG_ENC_FORMAT) {
    throw new Error('Unsupported config format. Expected a GVPL encrypted storage config (.gvplcfg.json).');
  }
  const iterations = Math.min(1_000_000, Math.max(10_000, Number(envelope.iterations) || CONFIG_PBKDF2_ITERATIONS));
  const salt = base64ToBytes(String(envelope.saltB64 || ''));
  const iv = base64ToBytes(String(envelope.ivB64 || ''));
  const ciphertext = base64ToBytes(String(envelope.ciphertextB64 || ''));
  const aesKey = await deriveAesGcmKeyFromPassphrase(cleanPass, salt, iterations, ['decrypt']);

  let plainBuf: ArrayBuffer;
  try {
    const ivBuf = new Uint8Array(iv.byteLength);
    ivBuf.set(iv);
    const ctBuf = new Uint8Array(ciphertext.byteLength);
    ctBuf.set(ciphertext);
    plainBuf = await getSubtleCrypto().decrypt(
      { name: 'AES-GCM', iv: ivBuf.buffer, tagLength: 128 },
      aesKey,
      ctBuf.buffer
    );
  } catch {
    throw new Error('Incorrect passphrase or corrupted encrypted configuration file.');
  }

  const parsed = JSON.parse(new TextDecoder().decode(plainBuf)) as {
    publicConfig?: Partial<UniversalStoragePublicConfig>;
    adminSecrets?: Partial<UniversalStorageAdminSecrets>;
  };
  return {
    config: normalizePublicStorageConfig(parsed.publicConfig),
    secrets: normalizeAdminStorageSecrets(parsed.adminSecrets),
    exportedAt: String(envelope.exportedAt || ''),
    exportedBy: String(envelope.exportedBy || ''),
  };
}

export async function computeCollectionManifestSha256Web(checks: CollectionIntegrityCheck[]): Promise<string> {
  const canonical = [...checks]
    .sort((a, b) => a.collection.localeCompare(b.collection))
    .map((c) => `${c.collection}:${c.docCount}:${c.byteSize}:${c.sourceSha256}:${c.targetSha256}:${c.verified}`)
    .join('\n');
  return sha256HexWeb(canonical);
}

export function buildSelfHostedGatewayStarterKit(rootFolder = DEFAULT_ERP_ROOT_FOLDER): string {
  const cleanRoot = sanitizeRootFolder(rootFolder);
  return `# ==============================================================================
# GVPL NEXUS ERP — SELF-HOSTED PRIVATE SERVER & LAN/SFTP HTTP GATEWAY STARTER KIT
# Works on Raspberry Pi 5 + 1 TB NVMe SSD, Office PC/NAS, Docker, or Termux
# Protocol Note: In GVPL ERP select "LAN HTTP Gateway Bridge (SFTP/FTP/NAS)" and connect
# to this HTTP/HTTPS gateway URL (default port 8787 exposing /api/health, /api/files/*,
# and /api/db/collections/:name). Never enter raw sftp:// URLs or SSH port 22 in ERP settings;
# this bridge forwards files to your local disk or SFTP NAS (ssh2-sftp-client) cleanly.
# ==============================================================================

# 1) Node.js Express Gateway (server.js) — supports REST DB + Tree File Vault + SHA-256 Integrity
# Run: mkdir gvpl-server && cd gvpl-server && npm init -y && npm i express cors ssh2-sftp-client
# Env: GVPL_TOKEN=change_me_strong_token GVPL_DATA_DIR=/mnt/nvme/${cleanRoot} PORT=8787

const express = require('express');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const cors = require('cors');
const { execFileSync } = require('child_process');

const app = express();
const PORT = Number(process.env.PORT || 8787);
const TOKEN = process.env.GVPL_TOKEN || 'change_me_strong_token';
const DATA_DIR = path.resolve(process.env.GVPL_DATA_DIR || './${cleanRoot}');
fs.mkdirSync(DATA_DIR, { recursive: true });

const corsOptions = {
  origin: true,
  credentials: true,
  methods: ['GET', 'POST', 'PUT', 'DELETE', 'OPTIONS', 'PROPFIND', 'MKCOL', 'HEAD'],
  allowedHeaders: [
    'Authorization',
    'Content-Type',
    'X-API-Key',
    'apikey',
    'Depth',
    'X-GVPL-Root-Path',
    'X-GVPL-Tree-Path',
    'X-File-Name',
    'X-Content-SHA256',
    'x-amz-date',
    'x-amz-content-sha256',
  ],
  exposedHeaders: ['X-Storage-Free-Bytes', 'ETag'],
};
app.use(cors(corsOptions));
app.options('*', cors(corsOptions));
app.use(express.json({ limit: '50mb' }));
app.use((req, res, next) => {
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  const auth = (req.headers.authorization || '').replace(/^Bearer\\s+/i, '').trim();
  const apiKey = String(req.headers['x-api-key'] || '').trim();
  if (auth !== TOKEN && apiKey !== TOKEN) return res.status(401).json({ ok: false, error: 'Unauthorized' });
  next();
});

function safeJoin(rel) {
  const clean = String(rel || '').replace(/\\\\/g, '/').replace(/^\\/+/, '');
  const target = path.resolve(DATA_DIR, clean);
  if (!target.startsWith(DATA_DIR)) throw new Error('Path traversal rejected');
  return target;
}

function sha256(buf) {
  return crypto.createHash('sha256').update(buf).digest('hex');
}

app.get('/api/health', (req, res) => {
  let freeBytes = null;
  try {
    const out = execFileSync('df', ['-B1', DATA_DIR]).toString().trim().split('\\n')[1].split(/\\s+/);
    freeBytes = Number(out[3]) || null;
  } catch (_) {}
  if (freeBytes) res.setHeader('X-Storage-Free-Bytes', String(freeBytes));
  res.json({ ok: true, service: 'GVPL_PRIVATE_SERVER', canRead: true, canWrite: true, freeBytes });
});

app.post('/api/files/upload', express.raw({ type: '*/*', limit: '100mb' }), (req, res) => {
  const treePath = String(req.query.path || 'Store/Main_Storage/Total_Stock/file.bin');
  const dest = safeJoin(treePath);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  const buf = Buffer.isBuffer(req.body) ? req.body : Buffer.from(JSON.stringify(req.body || {}));
  fs.writeFileSync(dest, buf);
  res.json({ ok: true, path: treePath, sizeBytes: buf.length, sha256: sha256(buf) });
});

app.get('/api/files/download', (req, res) => {
  const target = safeJoin(String(req.query.path || ''));
  if (!fs.existsSync(target)) return res.status(404).json({ ok: false, error: 'Not found' });
  res.sendFile(target);
});

app.post('/api/db/collections/:name', express.raw({ type: '*/*', limit: '50mb' }), (req, res) => {
  const colFile = safeJoin('System_Backups/Database_JSON_Snapshots/collections/' + req.params.name + '.json');
  fs.mkdirSync(path.dirname(colFile), { recursive: true });
  const buf = Buffer.isBuffer(req.body) ? req.body : Buffer.from(JSON.stringify(req.body || {}, null, 2));
  fs.writeFileSync(colFile, buf);
  res.json({ ok: true, collection: req.params.name, sizeBytes: buf.length, sha256: sha256(buf) });
});

app.get('/api/db/collections/:name', (req, res) => {
  const colFile = safeJoin('System_Backups/Database_JSON_Snapshots/collections/' + req.params.name + '.json');
  if (!fs.existsSync(colFile)) return res.json({ ok: true, docs: {} });
  res.type('application/json').send(fs.readFileSync(colFile, 'utf8'));
});

app.listen(PORT, '0.0.0.0', () => console.log('GVPL Private Gateway listening on :' + PORT));

# 2) Recommended Public HTTPS Without Port Forwarding (Raspberry Pi / Office PC):
#    cloudflared tunnel --url http://localhost:8787
#    OR tailscale serve https / http://localhost:8787`;
}
