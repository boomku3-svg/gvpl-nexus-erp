/**
 * Device-scoped secret sealing for Web/PWA browser contexts when Electron OS safeStorage
 * is unavailable. Prevents storing raw plaintext tokens (`nvapi-`, `ghp_`, `AIza`) inside
 * `localStorage` metadata JSON while keeping synchronous API compatibility for tests & React state.
 */

const WEB_SECRET_SEED_KEY = 'gvpl_web_sec_seed_v1';
const SEAL_PREFIX = 'enc_w1:';
const AES_SEAL_PREFIX = 'enc_aes1:';
const AES_DOMAIN_SEPARATOR = 'gvpl-nexus-web-vault-aes256-v1:';

function utf8ToBytes(str: string): Uint8Array {
  if (typeof TextEncoder !== 'undefined') {
    return new TextEncoder().encode(str);
  }
  const arr = new Uint8Array(str.length);
  for (let i = 0; i < str.length; i += 1) {
    arr[i] = str.charCodeAt(i) & 0xff;
  }
  return arr;
}

function bytesToUtf8(bytes: Uint8Array): string {
  if (typeof TextDecoder !== 'undefined') {
    return new TextDecoder().decode(bytes);
  }
  let out = '';
  for (let i = 0; i < bytes.length; i += 1) {
    out += String.fromCharCode(bytes[i]);
  }
  return out;
}

function bytesToBase64(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  if (typeof btoa === 'function') return btoa(bin);
  return Buffer.from(bytes).toString('base64');
}

function base64ToBytes(b64: string): Uint8Array {
  if (typeof atob === 'function') {
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i += 1) out[i] = bin.charCodeAt(i);
    return out;
  }
  return new Uint8Array(Buffer.from(b64, 'base64'));
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  return copy.buffer;
}

function randomBytes(len: number): Uint8Array {
  const out = new Uint8Array(len);
  if (typeof globalThis !== 'undefined' && globalThis.crypto?.getRandomValues) {
    globalThis.crypto.getRandomValues(out);
    return out;
  }
  throw new Error('Cryptographically secure random generator (crypto.getRandomValues) is unavailable.');
}

function deriveStreamByte(seed: Uint8Array, nonce: Uint8Array, idx: number): number {
  let h = 2166136261 ^ idx;
  for (let i = 0; i < seed.length; i += 1) {
    h ^= seed[i];
    h = Math.imul(h, 16777619);
  }
  for (let i = 0; i < nonce.length; i += 1) {
    h ^= nonce[i] ^ (idx & 0xff);
    h = Math.imul(h, 16777619);
  }
  return ((h >>> 24) ^ (h >>> 16) ^ (h >>> 8) ^ h) & 0xff;
}

function getOrCreateDeviceSeed(store: Storage): Uint8Array {
  try {
    const raw = store.getItem(WEB_SECRET_SEED_KEY);
    if (raw) {
      const decoded = base64ToBytes(raw);
      if (decoded.length >= 16) return decoded;
    }
  } catch {
    // regenerate below
  }
  const seed = randomBytes(32);
  try {
    store.setItem(WEB_SECRET_SEED_KEY, bytesToBase64(seed));
  } catch {
    // ignore storage quota errors
  }
  return seed;
}

async function deriveAesGcmKey(store: Storage): Promise<CryptoKey> {
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) {
    throw new Error('Web Crypto SubtleCrypto API is unavailable.');
  }
  const seed = getOrCreateDeviceSeed(store);
  const tagBytes = utf8ToBytes(AES_DOMAIN_SEPARATOR);
  const material = new Uint8Array(tagBytes.length + seed.length);
  material.set(tagBytes, 0);
  material.set(seed, tagBytes.length);
  const keyDigest = await subtle.digest('SHA-256', toArrayBuffer(material));
  return subtle.importKey('raw', keyDigest, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}

export function isAesGcmSealedSecret(val?: string | null): boolean {
  return typeof val === 'string' && val.startsWith(AES_SEAL_PREFIX);
}

export function isSealedBrowserSecret(val?: string | null): boolean {
  return typeof val === 'string' && (val.startsWith(AES_SEAL_PREFIX) || val.startsWith(SEAL_PREFIX));
}

export function sealBrowserSecret(secret: string, store: Storage): string {
  const clean = (secret || '').trim();
  if (!clean) return '';
  if (isSealedBrowserSecret(clean)) return clean;
  const seed = getOrCreateDeviceSeed(store);
  const nonce = randomBytes(12);
  const plain = utf8ToBytes(clean);
  const cipher = new Uint8Array(nonce.length + plain.length);
  cipher.set(nonce, 0);
  for (let i = 0; i < plain.length; i += 1) {
    cipher[nonce.length + i] = plain[i] ^ deriveStreamByte(seed, nonce, i);
  }
  return SEAL_PREFIX + bytesToBase64(cipher);
}

export function unsealBrowserSecret(stored: string | null | undefined, store: Storage): string {
  const raw = (stored || '').trim();
  if (!raw) return '';
  if (raw.startsWith(AES_SEAL_PREFIX)) {
    // AES-GCM envelopes require async unsealBrowserSecretAsync
    return '';
  }
  if (!raw.startsWith(SEAL_PREFIX)) {
    // Backward compatibility with legacy plaintext values
    return raw;
  }
  try {
    const seed = getOrCreateDeviceSeed(store);
    const all = base64ToBytes(raw.slice(SEAL_PREFIX.length));
    if (all.length <= 12) return '';
    const nonce = all.slice(0, 12);
    const cipher = all.slice(12);
    const plain = new Uint8Array(cipher.length);
    for (let i = 0; i < cipher.length; i += 1) {
      plain[i] = cipher[i] ^ deriveStreamByte(seed, nonce, i);
    }
    return bytesToUtf8(plain).trim();
  } catch {
    return '';
  }
}

export async function sealBrowserSecretAsync(secret: string, store: Storage): Promise<string> {
  const clean = (secret || '').trim();
  if (!clean) return '';
  if (clean.startsWith(AES_SEAL_PREFIX)) return clean;
  const plaintext = clean.startsWith(SEAL_PREFIX) ? unsealBrowserSecret(clean, store) : clean;
  if (!plaintext) return '';
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) {
    return sealBrowserSecret(plaintext, store);
  }
  const key = await deriveAesGcmKey(store);
  const iv = randomBytes(12);
  const ctBuf = await subtle.encrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv), tagLength: 128 },
    key,
    toArrayBuffer(utf8ToBytes(plaintext))
  );
  return `${AES_SEAL_PREFIX}${bytesToBase64(iv)}.${bytesToBase64(new Uint8Array(ctBuf))}`;
}

export async function unsealBrowserSecretAsync(
  stored: string | null | undefined,
  store: Storage
): Promise<string> {
  const raw = (stored || '').trim();
  if (!raw) return '';
  if (!raw.startsWith(AES_SEAL_PREFIX)) {
    return unsealBrowserSecret(raw, store);
  }
  try {
    const subtle = globalThis.crypto?.subtle;
    if (!subtle) return '';
    const body = raw.slice(AES_SEAL_PREFIX.length);
    const dotIdx = body.indexOf('.');
    if (dotIdx <= 0 || dotIdx >= body.length - 1) return '';
    const iv = base64ToBytes(body.slice(0, dotIdx));
    const ct = base64ToBytes(body.slice(dotIdx + 1));
    if (iv.length !== 12 || ct.length < 16) return '';
    const key = await deriveAesGcmKey(store);
    const plainBuf = await subtle.decrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), tagLength: 128 },
      key,
      toArrayBuffer(ct)
    );
    return bytesToUtf8(new Uint8Array(plainBuf)).trim();
  } catch {
    return '';
  }
}

export function saveWebVaultSecret(slotKey: string, secret: string, store: Storage): void {
  const clean = (secret || '').trim();
  try {
    if (!clean) {
      store.removeItem(slotKey);
    } else {
      store.setItem(slotKey, sealBrowserSecret(clean, store));
    }
  } catch {
    // ignore storage quota errors
  }
}

export function loadWebVaultSecret(slotKey: string, store: Storage): string {
  try {
    return unsealBrowserSecret(store.getItem(slotKey), store);
  } catch {
    return '';
  }
}

export async function saveWebVaultSecretAsync(slotKey: string, secret: string, store: Storage): Promise<void> {
  const clean = (secret || '').trim();
  try {
    if (!clean) {
      store.removeItem(slotKey);
    } else {
      const sealed = await sealBrowserSecretAsync(clean, store);
      store.setItem(slotKey, sealed);
    }
  } catch {
    // ignore storage quota errors
  }
}

export async function loadWebVaultSecretAsync(slotKey: string, store: Storage): Promise<string> {
  try {
    return await unsealBrowserSecretAsync(store.getItem(slotKey), store);
  } catch {
    return '';
  }
}
