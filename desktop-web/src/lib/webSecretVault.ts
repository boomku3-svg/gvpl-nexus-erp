/**
 * Device-scoped secret sealing for Web/PWA browser contexts when Electron OS safeStorage
 * is unavailable. Prevents storing raw plaintext tokens (`nvapi-`, `ghp_`, `AIza`) inside
 * `localStorage` metadata JSON while keeping synchronous API compatibility for tests & React state.
 */

const WEB_SECRET_SEED_KEY = 'gvpl_web_sec_seed_v1';
const SEAL_PREFIX = 'enc_w1:';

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

function randomBytes(len: number): Uint8Array {
  const out = new Uint8Array(len);
  if (typeof globalThis !== 'undefined' && globalThis.crypto?.getRandomValues) {
    globalThis.crypto.getRandomValues(out);
    return out;
  }
  for (let i = 0; i < len; i += 1) {
    out[i] = Math.floor(Math.random() * 256);
  }
  return out;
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

export function isSealedBrowserSecret(val?: string | null): boolean {
  return typeof val === 'string' && val.startsWith(SEAL_PREFIX);
}

export function sealBrowserSecret(secret: string, store: Storage): string {
  const clean = (secret || '').trim();
  if (!clean) return '';
  if (clean.startsWith(SEAL_PREFIX)) return clean;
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
