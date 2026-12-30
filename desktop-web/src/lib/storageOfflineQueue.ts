import {
  normalizeAdminStorageSecrets,
  normalizePublicStorageConfig,
  type MigrationCheckpoint,
  type OfflineStorageQueueItem,
  type StorageActivityEntry,
  type UniversalStorageAdminSecrets,
  type UniversalStoragePublicConfig,
} from './universalStorageEngine';

const QUEUE_STORAGE_KEY = 'gvpl_offline_storage_queue_enc_v1';
const QUEUE_KEY_SEED = 'gvpl_offline_queue_seed_v1';
const CHECKPOINT_KEY = 'gvpl_migration_checkpoint_v1';
const ACTIVITY_RING_KEY = 'gvpl_storage_activity_ring_v1';
const MIRROR_FAIL_STREAK_KEY = 'gvpl_mirror_fail_streak_v1';
const CACHE_CONFIG_KEY = 'gvpl_storage_config_cache_enc_v1';
const CACHE_SECRETS_KEY = 'gvpl_storage_secrets_cache_enc_v1';
const MAX_QUEUE_ITEMS = 60;
const MAX_QUEUE_TOTAL_CHARS = 18 * 1024 * 1024;
const MAX_ACTIVITY_ENTRIES = 50;

function safeGetLocalStorage(key: string): string | null {
  try {
    return typeof localStorage !== 'undefined' ? localStorage.getItem(key) : null;
  } catch {
    return null;
  }
}

function safeSetLocalStorage(key: string, value: string): void {
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(key, value);
    }
  } catch {
    // ignore storage quota errors
  }
}

function safeRemoveLocalStorage(key: string): void {
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.removeItem(key);
    }
  } catch {
    // ignore
  }
}

function bytesToB64(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function b64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

async function getLocalQueueCryptoKey(): Promise<CryptoKey | null> {
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) return null;
  let seedB64 = safeGetLocalStorage(QUEUE_KEY_SEED);
  if (!seedB64) {
    const raw = globalThis.crypto.getRandomValues(new Uint8Array(32));
    seedB64 = bytesToB64(raw);
    safeSetLocalStorage(QUEUE_KEY_SEED, seedB64);
  }
  const keyBytes = b64ToBytes(seedB64);
  const copy = new Uint8Array(keyBytes.byteLength);
  copy.set(keyBytes);
  return subtle.importKey('raw', copy.buffer, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}

async function encryptQueueJsonWeb(plainText: string): Promise<string> {
  const key = await getLocalQueueCryptoKey();
  if (!key) {
    return JSON.stringify({ v: 0, plain: plainText });
  }
  const iv = globalThis.crypto.getRandomValues(new Uint8Array(12));
  const ivCopy = new Uint8Array(iv.byteLength);
  ivCopy.set(iv);
  const plainRaw = new TextEncoder().encode(plainText);
  const plainBytes = new Uint8Array(plainRaw.byteLength);
  plainBytes.set(plainRaw);
  const ctBuf = await globalThis.crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: ivCopy.buffer, tagLength: 128 },
    key,
    plainBytes.buffer
  );
  return JSON.stringify({
    v: 1,
    ivB64: bytesToB64(iv),
    ctB64: bytesToB64(new Uint8Array(ctBuf)),
  });
}

async function decryptQueueJsonWeb(rawEnvelope: string): Promise<string | null> {
  try {
    const env = JSON.parse(rawEnvelope) as { v?: number; plain?: string; ivB64?: string; ctB64?: string };
    if (env.v === 0 && typeof env.plain === 'string') return env.plain;
    const key = await getLocalQueueCryptoKey();
    if (!key || !env.ivB64 || !env.ctB64) return null;
    const iv = b64ToBytes(env.ivB64);
    const ct = b64ToBytes(env.ctB64);
    const ivBuf = new Uint8Array(iv.byteLength);
    ivBuf.set(iv);
    const ctBuf = new Uint8Array(ct.byteLength);
    ctBuf.set(ct);
    const plainBuf = await globalThis.crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: ivBuf.buffer, tagLength: 128 },
      key,
      ctBuf.buffer
    );
    return new TextDecoder().decode(plainBuf);
  } catch {
    return null;
  }
}

export async function getOfflineQueueItemsWeb(): Promise<OfflineStorageQueueItem[]> {
  const raw = safeGetLocalStorage(QUEUE_STORAGE_KEY);
  if (!raw) return [];
  const plain = await decryptQueueJsonWeb(raw);
  if (!plain) return [];
  try {
    const parsed = JSON.parse(plain) as OfflineStorageQueueItem[];
    return Array.isArray(parsed) ? parsed.filter((x) => Boolean(x && x.id)) : [];
  } catch {
    return [];
  }
}

async function saveOfflineQueueItemsWeb(items: OfflineStorageQueueItem[]): Promise<void> {
  if (!items.length) {
    safeRemoveLocalStorage(QUEUE_STORAGE_KEY);
    return;
  }
  const encrypted = await encryptQueueJsonWeb(JSON.stringify(items));
  safeSetLocalStorage(QUEUE_STORAGE_KEY, encrypted);
}

export function computeOutboxIdempotencyKeyWeb(item: OfflineStorageQueueItem): string {
  const payloadHash = (() => {
    const src = item.sha256Hex?.trim() || item.payloadJson || '';
    let h = 2166136261;
    for (let i = 0; i < src.length; i += 1) {
      h ^= src.charCodeAt(i);
      h = Math.imul(h, 16777619);
    }
    return (h >>> 0).toString(16).padStart(8, '0');
  })();
  const base = [
    item.kind,
    (item.profileId || '').trim(),
    (item.collectionName || '').trim(),
    (item.docId || '').trim(),
    (item.relativeTreePath || '').trim(),
    (item.fileName || '').trim(),
    payloadHash,
  ].join('|');
  // Deterministic 24-hex dual FNV-1a digest for browser/Node zero-dep parity
  let h1 = 2166136261;
  let h2 = 0x9e3779b1;
  let h3 = 0x85ebca6b;
  for (let i = 0; i < base.length; i += 1) {
    const c = base.charCodeAt(i);
    h1 = Math.imul(h1 ^ c, 16777619);
    h2 = Math.imul(h2 ^ (c + i), 2246822519);
    h3 = Math.imul(h3 ^ (c ^ (i * 31)), 3266489917);
  }
  return (
    (h1 >>> 0).toString(16).padStart(8, '0') +
    (h2 >>> 0).toString(16).padStart(8, '0') +
    (h3 >>> 0).toString(16).padStart(8, '0')
  );
}

export function sortOutboxCausallyWeb(items: readonly OfflineStorageQueueItem[]): OfflineStorageQueueItem[] {
  return [...items].sort((a, b) => {
    const ta = a.createdAtIso || '9999-12-31T23:59:59Z';
    const tb = b.createdAtIso || '9999-12-31T23:59:59Z';
    if (ta !== tb) return ta.localeCompare(tb);
    const ka = a.kind === 'MIRROR_DOC' ? 0 : 1;
    const kb = b.kind === 'MIRROR_DOC' ? 0 : 1;
    if (ka !== kb) return ka - kb;
    return a.id.localeCompare(b.id);
  });
}

export async function getOrderedOutboxItemsWeb(): Promise<OfflineStorageQueueItem[]> {
  return sortOutboxCausallyWeb(await getOfflineQueueItemsWeb());
}

export async function enqueueOfflineQueueItemWeb(item: OfflineStorageQueueItem): Promise<OfflineStorageQueueItem[]> {
  const existingAll = await getOfflineQueueItemsWeb();
  const incomingKey = computeOutboxIdempotencyKeyWeb(item);
  if (
    item.kind !== 'MIRROR_DOC' &&
    existingAll.some((existing) => computeOutboxIdempotencyKeyWeb(existing) === incomingKey)
  ) {
    return sortOutboxCausallyWeb(existingAll);
  }
  const current = existingAll.filter((existing) =>
    item.kind === 'MIRROR_DOC'
      ? !(existing.kind === 'MIRROR_DOC' && existing.collectionName === item.collectionName && existing.docId === item.docId)
      : true
  );
  current.push(item);
  while (current.length > MAX_QUEUE_ITEMS) {
    current.shift();
  }
  while (
    current.length > 1 &&
    current.reduce((acc, x) => acc + (x.payloadJson?.length || 0), 0) > MAX_QUEUE_TOTAL_CHARS
  ) {
    current.shift();
  }
  const ordered = sortOutboxCausallyWeb(current);
  await saveOfflineQueueItemsWeb(ordered);
  return ordered;
}

export async function removeOfflineQueueItemWeb(id: string): Promise<OfflineStorageQueueItem[]> {
  const next = (await getOfflineQueueItemsWeb()).filter((x) => x.id !== id);
  await saveOfflineQueueItemsWeb(next);
  return next;
}

export async function markOfflineQueueRetryFailedWeb(id: string, errMsg: string): Promise<OfflineStorageQueueItem[]> {
  const next = (await getOfflineQueueItemsWeb()).map((x) =>
    x.id === id ? { ...x, retryCount: x.retryCount + 1, lastError: (errMsg || '').slice(0, 220) } : x
  );
  await saveOfflineQueueItemsWeb(next);
  return next;
}

export async function clearOfflineQueueWeb(): Promise<OfflineStorageQueueItem[]> {
  await saveOfflineQueueItemsWeb([]);
  return [];
}

export function saveMigrationCheckpointWeb(checkpoint: MigrationCheckpoint): void {
  safeSetLocalStorage(CHECKPOINT_KEY, JSON.stringify(checkpoint));
}

export function getMigrationCheckpointWeb(): MigrationCheckpoint | null {
  const raw = safeGetLocalStorage(CHECKPOINT_KEY);
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as MigrationCheckpoint;
    return parsed && parsed.checkpointId ? parsed : null;
  } catch {
    return null;
  }
}

export function clearMigrationCheckpointWeb(): void {
  safeRemoveLocalStorage(CHECKPOINT_KEY);
}

export function isMirrorInFailureStateWeb(): boolean {
  return safeGetLocalStorage(MIRROR_FAIL_STREAK_KEY) === '1';
}

export function setMirrorInFailureStateWeb(failing: boolean): void {
  safeSetLocalStorage(MIRROR_FAIL_STREAK_KEY, failing ? '1' : '0');
}

export function getLocalStorageActivitiesWeb(): StorageActivityEntry[] {
  const raw = safeGetLocalStorage(ACTIVITY_RING_KEY);
  if (!raw) return [];
  try {
    const arr = JSON.parse(raw) as StorageActivityEntry[];
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
}

export function appendLocalStorageActivityWeb(entry: StorageActivityEntry): StorageActivityEntry[] {
  const next = [entry, ...getLocalStorageActivitiesWeb()].slice(0, MAX_ACTIVITY_ENTRIES);
  safeSetLocalStorage(ACTIVITY_RING_KEY, JSON.stringify(next));
  return next;
}

export function uint8ArrayToBase64Web(bytes: Uint8Array): string {
  return bytesToB64(bytes);
}

export function base64ToUint8ArrayWeb(b64: string): Uint8Array {
  return b64ToBytes(b64);
}

export async function saveCachedStorageConfigWeb(config: UniversalStoragePublicConfig): Promise<void> {
  const encrypted = await encryptQueueJsonWeb(JSON.stringify(normalizePublicStorageConfig(config)));
  safeSetLocalStorage(CACHE_CONFIG_KEY, encrypted);
}

export async function loadCachedStorageConfigWeb(): Promise<UniversalStoragePublicConfig | null> {
  const raw = safeGetLocalStorage(CACHE_CONFIG_KEY);
  if (!raw) return null;
  const plain = await decryptQueueJsonWeb(raw);
  if (!plain) return null;
  try {
    return normalizePublicStorageConfig(JSON.parse(plain) as Partial<UniversalStoragePublicConfig>);
  } catch {
    return null;
  }
}

export async function saveCachedStorageSecretsWeb(secrets: UniversalStorageAdminSecrets): Promise<void> {
  const encrypted = await encryptQueueJsonWeb(JSON.stringify(normalizeAdminStorageSecrets(secrets)));
  safeSetLocalStorage(CACHE_SECRETS_KEY, encrypted);
}

export async function loadCachedStorageSecretsWeb(): Promise<UniversalStorageAdminSecrets | null> {
  const raw = safeGetLocalStorage(CACHE_SECRETS_KEY);
  if (!raw) return null;
  const plain = await decryptQueueJsonWeb(raw);
  if (!plain) return null;
  try {
    return normalizeAdminStorageSecrets(JSON.parse(plain) as Partial<UniversalStorageAdminSecrets>);
  } catch {
    return null;
  }
}

export function clearCachedStorageSecretsWeb(): void {
  safeRemoveLocalStorage(CACHE_SECRETS_KEY);
}
