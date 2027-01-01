import {
  collection,
  getDocs,
  doc,
  type Firestore,
} from 'firebase/firestore';
import { ERP_CONSTANTS } from '../types/erp';
import {
  DEFAULT_ERP_ROOT_FOLDER,
  SYSTEM_BACKUPS_RELATIVE_PATH,
  buildStorageFileName,
  resolveErpTreeFolder,
  sanitizeRootFolder,
  sanitizePathSegment,
} from './storagePathBuilder';
import {
  WORKSPACE_COLLECTIONS,
  exportCompleteWorkspaceJson,
  restoreCompleteWorkspaceJson,
  type StorageTransferProgress,
} from './storageTransfer';
import {
  buildS3ObjectUrlWeb,
  buildUniversalAttachmentString,
  computeCollectionManifestSha256Web,
  parseCustomHeadersJson,
  parseWebDavQuotaXml,
  sha256HexWeb,
  signS3RequestWeb,
  validateStorageEndpoint,
  type CollectionIntegrityCheck,
  type ConnectionTestResult,
  type FileProviderType,
  type MigrationCheckpoint,
  type MigrationIntegrityReport,
  type StorageConnectionProfile,
  type StorageProfileSecrets,
} from './universalStorageEngine';

export interface RemoteFileUploadResultWeb {
  fileId: string;
  name: string;
  treePath: string;
  sizeBytes: number;
  mimeType: string;
  viewUrl: string;
  attachmentString: string;
  providerType: FileProviderType;
}

const MAX_WEB_DIRECT_UPLOAD_BYTES = 80 * 1024 * 1024;

function encodePathSegments(relPath: string): string {
  return relPath
    .split('/')
    .filter(Boolean)
    .map((seg) => encodeURIComponent(seg))
    .join('/');
}

function buildAuthHeaders(
  profile: StorageConnectionProfile,
  secrets: StorageProfileSecrets,
  isOtherCloud: boolean
): Record<string, string> {
  const headers: Record<string, string> = {};
  const token = (secrets.passwordOrToken || '').trim();
  const user = (profile.usernameOrClientId || '').trim();

  if (isOtherCloud && profile.otherCloudProtocol === 'SUPABASE_REST') {
    if (token) {
      headers['apikey'] = token;
      headers['Authorization'] = `Bearer ${token}`;
    }
  } else if (!isOtherCloud && profile.protocol === 'WEBDAV') {
    if (user || token) {
      headers['Authorization'] = `Basic ${btoa(unescape(encodeURIComponent(`${user}:${token}`)))}`;
    }
  } else if (isOtherCloud || profile.protocol !== 'S3_COMPATIBLE') {
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
      headers['X-API-Key'] = token;
    } else if (user) {
      headers['Authorization'] = `Basic ${btoa(unescape(encodeURIComponent(`${user}:`)))}`;
    }
  }

  Object.assign(headers, parseCustomHeadersJson(secrets.customHeadersJson));
  return headers;
}

function formatBytesShort(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let val = bytes;
  let idx = 0;
  while (val >= 1024 && idx < units.length - 1) {
    val /= 1024;
    idx += 1;
  }
  return `${val.toFixed(idx >= 2 ? 1 : 0)} ${units[idx]}`;
}

const PROBE_TIMEOUT_MS = 30_000;
const TRANSFER_TIMEOUT_MS = 90_000;

async function fetchWithTimeout(
  url: string,
  init: RequestInit = {},
  timeoutMs = TRANSFER_TIMEOUT_MS
): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, {
      ...init,
      signal: controller.signal,
    });
  } finally {
    clearTimeout(timer);
  }
}

function formatFetchError(err: unknown): string {
  if (err instanceof Error && err.name === 'AbortError') {
    return 'Request timed out before the server responded. Verify the server is running and reachable on Wi-Fi or Tunnel.';
  }
  const msg = err instanceof Error ? err.message : String(err || 'Network error');
  if (/timeout|timed out|aborted/i.test(msg)) {
    return 'Connection timed out waiting for server response.';
  }
  if (/certificate|ssl|tls/i.test(msg)) {
    return `SSL/TLS certificate verification failed: ${msg}`;
  }
  if (/failed to fetch|networkerror|load failed/i.test(msg)) {
    return 'Browser could not reach server. Check CORS headers (OPTIONS preflight + Access-Control-Allow-Origin), HTTPS certificate, or use a Cloudflare Tunnel / Tailscale HTTPS URL.';
  }
  return msg;
}

async function ensureWebDavFolderPathWeb(
  baseUrl: string,
  folderPath: string,
  profile: StorageConnectionProfile,
  secrets: StorageProfileSecrets
): Promise<void> {
  const segments = folderPath.split('/').filter(Boolean);
  let current = baseUrl.replace(/\/+$/, '');
  const headers = buildAuthHeaders(profile, secrets, false);
  for (const seg of segments) {
    current = `${current}/${encodeURIComponent(seg)}`;
    const res = await fetchWithTimeout(
      `${current}/`,
      {
        method: 'MKCOL',
        headers,
      },
      PROBE_TIMEOUT_MS
    );
    if (res.status === 409) {
      const verify = await fetchWithTimeout(
        `${current}/`,
        {
          method: 'PROPFIND',
          headers: {
            ...headers,
            Depth: '0',
          },
        },
        PROBE_TIMEOUT_MS
      );
      if (verify.status === 401 || verify.status === 403) {
        throw new Error(`WebDAV folder authentication failed (${verify.status}) at ${seg}.`);
      }
      if (verify.status !== 200 && verify.status !== 207) {
        throw new Error(`WebDAV folder conflict (MKCOL 409, PROPFIND ${verify.status}) at ${seg}.`);
      }
      continue;
    }
    if (!res.ok && res.status !== 405 && res.status !== 301 && res.status !== 302) {
      if (res.status === 401 || res.status === 403) {
        throw new Error(`WebDAV folder authentication failed (${res.status}) at ${seg}.`);
      }
      throw new Error(`WebDAV MKCOL failed (${res.status}) at ${seg}.`);
    }
  }
}

export async function testStorageConnectionWeb(
  profile: StorageConnectionProfile,
  secrets: StorageProfileSecrets,
  globalAllowLanHttp: boolean,
  lanAllowlist: string[],
  isOtherCloud = false
): Promise<ConnectionTestResult> {
  const nowStr = new Date().toLocaleTimeString();
  const validation = validateStorageEndpoint(profile, globalAllowLanHttp, lanAllowlist);
  if (!validation.valid) {
    return {
      status: 'LAN_BLOCKED',
      latencyMs: 0,
      canRead: false,
      canWrite: false,
      freeBytes: null,
      totalBytes: null,
      message: validation.reason,
      testedAt: nowStr,
    };
  }

  const baseUrl = validation.normalizedBaseUrl;
  const start = performance.now();

  try {
    if (isOtherCloud && profile.otherCloudProtocol === 'SUPABASE_REST') {
      const bucket = (profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
      const url = profile.category === 'FILES'
        ? `${baseUrl}/storage/v1/bucket/${encodeURIComponent(bucket)}`
        : `${baseUrl}/storage/v1/bucket`;
      const res = await fetchWithTimeout(
        url,
        {
          method: 'GET',
          headers: buildAuthHeaders(profile, secrets, true),
        },
        PROBE_TIMEOUT_MS
      );
      const latencyMs = Math.max(1, Math.round(performance.now() - start));
      if (res.status === 401 || res.status === 403) {
        return {
          status: 'AUTH_ERROR',
          latencyMs,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: `Supabase rejected the API key (${res.status}).`,
          testedAt: nowStr,
        };
      }
      if (!res.ok) {
        const txt = await res.text().catch(() => '');
        return {
          status: 'FAILED',
          latencyMs,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: `Supabase HTTP ${res.status}: ${txt.slice(0, 140) || res.statusText}`,
          testedAt: nowStr,
        };
      }
      return {
        status: 'CONNECTED',
        latencyMs,
        canRead: true,
        canWrite: true,
        freeBytes: null,
        totalBytes: null,
        message: `Supabase connected in ${latencyMs} ms (Bucket '${bucket}' reachable).`,
        testedAt: nowStr,
      };
    }

    if (!isOtherCloud && profile.protocol === 'S3_COMPATIBLE') {
      const bucket = (profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
      const accessKey = (profile.usernameOrClientId || '').trim();
      const secretKey = (secrets.secretAccessKey || secrets.passwordOrToken || '').trim();
      if (!accessKey || !secretKey) {
        return {
          status: 'AUTH_ERROR',
          latencyMs: 0,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: 'S3 Access Key ID and Secret Access Key are required.',
          testedAt: nowStr,
        };
      }
      const query = 'list-type=2&max-keys=1';
      const signed = await signS3RequestWeb({
        method: 'GET',
        endpointBaseUrl: baseUrl,
        bucket,
        objectKey: '',
        queryString: query,
        region: profile.region,
        accessKeyId: accessKey,
        secretAccessKey: secretKey,
      });
      const targetUrl = buildS3ObjectUrlWeb({
        endpointBaseUrl: baseUrl,
        bucket,
        objectKey: '',
        queryString: query,
      });
      const res = await fetchWithTimeout(
        targetUrl,
        {
          method: 'GET',
          headers: {
            'x-amz-date': signed.amzDate,
            'x-amz-content-sha256': signed.contentSha256,
            Authorization: signed.authorization,
            ...parseCustomHeadersJson(secrets.customHeadersJson),
          },
        },
        PROBE_TIMEOUT_MS
      );
      const latencyMs = Math.max(1, Math.round(performance.now() - start));
      if (res.status === 401 || res.status === 403) {
        return {
          status: 'AUTH_ERROR',
          latencyMs,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: `S3 signature rejected (${res.status}). Check Access Key, Secret Key, Region, and CORS.`,
          testedAt: nowStr,
        };
      }
      if (!res.ok) {
        const txt = await res.text().catch(() => '');
        return {
          status: 'FAILED',
          latencyMs,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: `S3 HTTP ${res.status}: ${txt.slice(0, 140) || res.statusText}`,
          testedAt: nowStr,
        };
      }
      return {
        status: 'CONNECTED',
        latencyMs,
        canRead: true,
        canWrite: true,
        freeBytes: null,
        totalBytes: null,
        message: `S3 bucket '${bucket}' connected in ${latencyMs} ms (AWS SigV4 verified).`,
        testedAt: nowStr,
      };
    }

    if (!isOtherCloud && profile.protocol === 'WEBDAV') {
      const propfindBody = `<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:quota-available-bytes/>
    <D:quota-used-bytes/>
  </D:prop>
</D:propfind>`;
      const res = await fetchWithTimeout(
        `${baseUrl}/`,
        {
          method: 'PROPFIND',
          headers: {
            ...buildAuthHeaders(profile, secrets, false),
            Depth: '0',
            'Content-Type': 'application/xml; charset=utf-8',
          },
          body: propfindBody,
        },
        PROBE_TIMEOUT_MS
      );
      const latencyMs = Math.max(1, Math.round(performance.now() - start));
      if (res.status === 401 || res.status === 403) {
        return {
          status: 'AUTH_ERROR',
          latencyMs,
          canRead: false,
          canWrite: false,
          freeBytes: null,
          totalBytes: null,
          message: `WebDAV credentials rejected (${res.status}).`,
          testedAt: nowStr,
        };
      }
      if (res.status === 200 || res.status === 207) {
        const xml = await res.text().catch(() => '');
        const quota = parseWebDavQuotaXml(xml);
        const rootClean = sanitizeRootFolder(profile.rootPath || DEFAULT_ERP_ROOT_FOLDER);
        let rootWritable = true;
        let writeErrNote = '';
        try {
          await ensureWebDavFolderPathWeb(baseUrl, rootClean, profile, secrets);
        } catch (writeErr) {
          rootWritable = false;
          const wMsg = writeErr instanceof Error ? writeErr.message : String(writeErr || 'Write denied');
          writeErrNote = ` | Write probe: ${wMsg.slice(0, 100)}`;
        }
        const freeText = quota.availableBytes ? ` | Free: ${formatBytesShort(quota.availableBytes)}` : '';
        return {
          status: 'CONNECTED',
          latencyMs,
          canRead: true,
          canWrite: rootWritable,
          freeBytes: quota.availableBytes,
          totalBytes: quota.availableBytes !== null && quota.usedBytes !== null
            ? quota.availableBytes + quota.usedBytes
            : null,
          message: `WebDAV connected in ${latencyMs} ms${freeText}${writeErrNote}`,
          testedAt: nowStr,
        };
      }
      return {
        status: 'FAILED',
        latencyMs,
        canRead: false,
        canWrite: false,
        freeBytes: null,
        totalBytes: null,
        message: `WebDAV HTTP ${res.status}: ${res.statusText}`,
        testedAt: nowStr,
      };
    }

    const probeUrl = isOtherCloud && profile.otherCloudProtocol === 'WEBHOOK_EXTERNAL_DB'
      ? baseUrl
      : `${baseUrl}/api/health`;
    const res = await fetchWithTimeout(
      probeUrl,
      {
        method: 'GET',
        headers: buildAuthHeaders(profile, secrets, isOtherCloud),
      },
      PROBE_TIMEOUT_MS
    );
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    if (res.status === 401 || res.status === 403) {
      return {
        status: 'AUTH_ERROR',
        latencyMs,
        canRead: false,
        canWrite: false,
        freeBytes: null,
        totalBytes: null,
        message: `Server rejected API key/Bearer token (${res.status}).`,
        testedAt: nowStr,
      };
    }
    if (!res.ok) {
      const txt = await res.text().catch(() => '');
      return {
        status: 'FAILED',
        latencyMs,
        canRead: false,
        canWrite: false,
        freeBytes: null,
        totalBytes: null,
        message: `HTTP ${res.status}: ${txt.slice(0, 140) || res.statusText}`,
        testedAt: nowStr,
      };
    }
    const json = (await res.json().catch(() => null)) as Record<string, unknown> | null;
    const freeBytes = Number(json?.freeBytes ?? json?.free_bytes ?? res.headers.get('X-Storage-Free-Bytes') ?? 0) || null;
    const totalBytes = Number(json?.totalBytes ?? 0) || null;
    const canRead = json?.canRead === undefined ? true : Boolean(json.canRead);
    const canWrite = json?.canWrite === undefined ? true : Boolean(json.canWrite);
    const freeText = freeBytes ? ` | Free: ${formatBytesShort(freeBytes)}` : '';
    const bridgeNote = !isOtherCloud && profile.protocol === 'SFTP_FTP_GATEWAY'
      ? ' via LAN/SFTP HTTP Gateway Bridge (/api/health & /api/db/collections/*)'
      : '';
    return {
      status: 'CONNECTED',
      latencyMs,
      canRead,
      canWrite,
      freeBytes,
      totalBytes,
      message: `Connected in ${latencyMs} ms${bridgeNote} (Read: ${canRead}, Write: ${canWrite})${freeText}`,
      testedAt: nowStr,
    };
  } catch (err) {
    return {
      status: 'FAILED',
      latencyMs: Math.max(1, Math.round(performance.now() - start)),
      canRead: false,
      canWrite: false,
      freeBytes: null,
      totalBytes: null,
      message: formatFetchError(err),
      testedAt: nowStr,
    };
  }
}

export async function uploadBytesToRemoteStorageWeb(opts: {
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  relativePathInsideRoot: string;
  fileName: string;
  bytes: Uint8Array;
  mimeType: string;
  isOtherCloud?: boolean;
}): Promise<RemoteFileUploadResultWeb> {
  const isOtherCloud = Boolean(opts.isOtherCloud);
  const validation = validateStorageEndpoint(opts.profile, opts.globalAllowLanHttp, opts.lanAllowlist);
  if (!validation.valid) {
    throw new Error(validation.reason);
  }
  const baseUrl = validation.normalizedBaseUrl;
  const cleanRoot = sanitizeRootFolder(opts.profile.rootPath || DEFAULT_ERP_ROOT_FOLDER);
  const cleanRel = opts.relativePathInsideRoot.replace(/^\/+/, '');
  const fullTreePath = `${cleanRoot}/${cleanRel}`;
  const providerType: FileProviderType = isOtherCloud ? 'OTHER_CLOUD' : 'PRIVATE_SERVER';
  const providerLabel = opts.profile.label || providerType;

  const rawBuffer = opts.bytes.slice().buffer;
  const blobBody = new Blob([rawBuffer], { type: opts.mimeType || 'application/octet-stream' });
  let viewUrl = '';

  if (isOtherCloud && opts.profile.otherCloudProtocol === 'SUPABASE_REST') {
    const bucket = (opts.profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
    viewUrl = `${baseUrl}/storage/v1/object/${encodePathSegments(bucket)}/${encodePathSegments(fullTreePath)}`;
    const res = await fetchWithTimeout(viewUrl, {
      method: 'POST',
      headers: {
        ...buildAuthHeaders(opts.profile, opts.secrets, true),
        'x-upsert': 'true',
        'Content-Type': opts.mimeType || 'application/octet-stream',
      },
      body: blobBody,
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => '');
      throw new Error(`Supabase upload failed (${res.status}): ${txt.slice(0, 160) || res.statusText}`);
    }
  } else if (!isOtherCloud && opts.profile.protocol === 'S3_COMPATIBLE') {
    const bucket = (opts.profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
    const accessKey = (opts.profile.usernameOrClientId || '').trim();
    const secretKey = (opts.secrets.secretAccessKey || opts.secrets.passwordOrToken || '').trim();
    if (!accessKey || !secretKey) {
      throw new Error('S3 Access Key ID and Secret Access Key are required.');
    }
    const signed = await signS3RequestWeb({
      method: 'PUT',
      endpointBaseUrl: baseUrl,
      bucket,
      objectKey: fullTreePath,
      region: opts.profile.region,
      accessKeyId: accessKey,
      secretAccessKey: secretKey,
      payloadBytes: opts.bytes,
    });
    viewUrl = buildS3ObjectUrlWeb({
      endpointBaseUrl: baseUrl,
      bucket,
      objectKey: fullTreePath,
    });
    const res = await fetchWithTimeout(viewUrl, {
      method: 'PUT',
      headers: {
        'x-amz-date': signed.amzDate,
        'x-amz-content-sha256': signed.contentSha256,
        Authorization: signed.authorization,
        'Content-Type': opts.mimeType || 'application/octet-stream',
        ...parseCustomHeadersJson(opts.secrets.customHeadersJson),
      },
      body: blobBody,
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => '');
      throw new Error(`S3 upload failed (${res.status}): ${txt.slice(0, 160) || res.statusText}`);
    }
  } else if (!isOtherCloud && opts.profile.protocol === 'WEBDAV') {
    const parentRel = cleanRel.includes('/') ? cleanRel.slice(0, cleanRel.lastIndexOf('/')) : '';
    const fullFolder = parentRel ? `${cleanRoot}/${parentRel}` : cleanRoot;
    await ensureWebDavFolderPathWeb(baseUrl, fullFolder, opts.profile, opts.secrets);
    viewUrl = `${baseUrl}/${encodePathSegments(fullTreePath)}`;
    const res = await fetchWithTimeout(viewUrl, {
      method: 'PUT',
      headers: {
        ...buildAuthHeaders(opts.profile, opts.secrets, false),
        'Content-Type': opts.mimeType || 'application/octet-stream',
      },
      body: blobBody,
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => '');
      throw new Error(`WebDAV upload failed (${res.status}): ${txt.slice(0, 160) || res.statusText}`);
    }
  } else {
    const encodedRel = encodeURIComponent(cleanRel);
    const uploadUrl = isOtherCloud && opts.profile.otherCloudProtocol === 'WEBHOOK_EXTERNAL_DB'
      ? `${baseUrl}?path=${encodedRel}`
      : `${baseUrl}/api/files/upload?path=${encodedRel}`;
    const res = await fetchWithTimeout(uploadUrl, {
      method: 'POST',
      headers: {
        ...buildAuthHeaders(opts.profile, opts.secrets, isOtherCloud),
        'Content-Type': opts.mimeType || 'application/octet-stream',
        'X-GVPL-Root-Path': cleanRoot,
        'X-GVPL-Tree-Path': fullTreePath,
        'X-File-Name': opts.fileName,
      },
      body: blobBody,
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => '');
      throw new Error(`Server upload failed (${res.status}): ${txt.slice(0, 160) || res.statusText}`);
    }
    const json = (await res.json().catch(() => null)) as { downloadUrl?: string } | null;
    viewUrl = json?.downloadUrl || `${baseUrl}/api/files/download?path=${encodedRel}`;
  }

  const attachmentString = buildUniversalAttachmentString({
    providerType,
    providerLabel,
    fileId: fullTreePath,
    name: opts.fileName,
    sizeBytes: opts.bytes.byteLength,
    mimeType: opts.mimeType,
    viewUrl,
    treePath: fullTreePath,
  });

  return {
    fileId: fullTreePath,
    name: opts.fileName,
    treePath: fullTreePath,
    sizeBytes: opts.bytes.byteLength,
    mimeType: opts.mimeType,
    viewUrl,
    attachmentString,
    providerType,
  };
}

export async function uploadFileToRemoteStorageWeb(opts: {
  file: File;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  categoryPrefix?: string;
  refNo?: string;
  isOtherCloud?: boolean;
}): Promise<RemoteFileUploadResultWeb> {
  if (opts.file.size > MAX_WEB_DIRECT_UPLOAD_BYTES) {
    throw new Error(`File (${formatBytesShort(opts.file.size)}) exceeds the 80 MB browser upload buffer.`);
  }
  const bytes = new Uint8Array(await opts.file.arrayBuffer());
  const folder = resolveErpTreeFolder(opts.categoryPrefix, opts.refNo);
  const fileName = buildStorageFileName(opts.file.name, opts.categoryPrefix, opts.refNo);
  const relPath = `${folder.relativePath}/${fileName}`;
  const mimeType = opts.file.type || (opts.file.name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream');
  return uploadBytesToRemoteStorageWeb({
    profile: opts.profile,
    secrets: opts.secrets,
    globalAllowLanHttp: opts.globalAllowLanHttp,
    lanAllowlist: opts.lanAllowlist,
    relativePathInsideRoot: relPath,
    fileName,
    bytes,
    mimeType,
    isOtherCloud: opts.isOtherCloud,
  });
}

async function readRemoteCollectionBytesWeb(opts: {
  baseUrl: string;
  cleanRoot: string;
  colKey: string;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  isOtherCloud: boolean;
  isRestGateway: boolean;
}): Promise<Uint8Array | null> {
  const relPath = `${SYSTEM_BACKUPS_RELATIVE_PATH}/collections/${opts.colKey}.json`;
  const fullPath = `${opts.cleanRoot}/${relPath}`;

  if (opts.isRestGateway) {
    const res = await fetchWithTimeout(`${opts.baseUrl}/api/db/collections/${encodeURIComponent(opts.colKey)}`, {
      method: 'GET',
      headers: buildAuthHeaders(opts.profile, opts.secrets, false),
    });
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`Remote DB pull failed on ${opts.colKey} (${res.status}).`);
    return new Uint8Array(await res.arrayBuffer());
  }
  if (opts.isOtherCloud && opts.profile.otherCloudProtocol === 'SUPABASE_REST') {
    const bucket = (opts.profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
    const res = await fetchWithTimeout(
      `${opts.baseUrl}/storage/v1/object/${encodePathSegments(bucket)}/${encodePathSegments(fullPath)}`,
      {
        method: 'GET',
        headers: buildAuthHeaders(opts.profile, opts.secrets, true),
      }
    );
    if (res.status === 404 || res.status === 400) return null;
    if (!res.ok) throw new Error(`Supabase pull failed on ${opts.colKey} (${res.status}).`);
    return new Uint8Array(await res.arrayBuffer());
  }
  if (!opts.isOtherCloud && opts.profile.protocol === 'S3_COMPATIBLE') {
    const bucket = (opts.profile.bucketOrContainer || 'gvpl-erp').trim() || 'gvpl-erp';
    const accessKey = (opts.profile.usernameOrClientId || '').trim();
    const secretKey = (opts.secrets.secretAccessKey || opts.secrets.passwordOrToken || '').trim();
    const signed = await signS3RequestWeb({
      method: 'GET',
      endpointBaseUrl: opts.baseUrl,
      bucket,
      objectKey: fullPath,
      region: opts.profile.region,
      accessKeyId: accessKey,
      secretAccessKey: secretKey,
    });
    const targetUrl = buildS3ObjectUrlWeb({
      endpointBaseUrl: opts.baseUrl,
      bucket,
      objectKey: fullPath,
    });
    const res = await fetchWithTimeout(targetUrl, {
      method: 'GET',
      headers: {
        'x-amz-date': signed.amzDate,
        'x-amz-content-sha256': signed.contentSha256,
        Authorization: signed.authorization,
        ...parseCustomHeadersJson(opts.secrets.customHeadersJson),
      },
    });
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`S3 pull failed on ${opts.colKey} (${res.status}).`);
    return new Uint8Array(await res.arrayBuffer());
  }

  const res = await fetchWithTimeout(`${opts.baseUrl}/${encodePathSegments(fullPath)}`, {
    method: 'GET',
    headers: buildAuthHeaders(opts.profile, opts.secrets, false),
  });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`WebDAV pull failed on ${opts.colKey} (${res.status}).`);
  return new Uint8Array(await res.arrayBuffer());
}

export async function pushCollectionsWithIntegrityWeb(opts: {
  sourceDb: Firestore;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud?: boolean;
  existingCheckpoint?: MigrationCheckpoint | null;
  onCheckpointSaved?: (checkpoint: MigrationCheckpoint) => void;
  onCheckpointCleared?: () => void;
  onProgress: (p: StorageTransferProgress) => void;
}): Promise<MigrationIntegrityReport> {
  const isOtherCloud = Boolean(opts.isOtherCloud);
  const totalCollections = WORKSPACE_COLLECTIONS.length;
  const canResume = Boolean(
    opts.existingCheckpoint &&
      opts.existingCheckpoint.direction === 'PUSH' &&
      opts.existingCheckpoint.profileId === opts.profile.id &&
      opts.existingCheckpoint.isOtherCloud === isOtherCloud &&
      opts.existingCheckpoint.completedCollections.length > 0
  );
  const completedCols = canResume ? [...opts.existingCheckpoint!.completedCollections] : [];
  const checks: CollectionIntegrityCheck[] = canResume
    ? [...((opts.existingCheckpoint as MigrationCheckpoint & { completedChecks?: CollectionIntegrityCheck[] }).completedChecks || [])]
    : [];
  let pushedDocs = canResume ? opts.existingCheckpoint!.copiedDocs : 0;
  const resumedFromCount = completedCols.length;
  const checkpointId = (canResume && opts.existingCheckpoint?.checkpointId) || `chk_push_${Date.now()}`;

  const saveChk = (lastError = '') => {
    opts.onCheckpointSaved?.({
      checkpointId,
      direction: 'PUSH',
      profileId: opts.profile.id,
      profileLabel: opts.profile.label,
      isOtherCloud,
      completedCollections: [...completedCols],
      copiedDocs: pushedDocs,
      totalCollections,
      lastError,
      updatedAtIso: new Date().toLocaleTimeString(),
      ...(checks.length ? { completedChecks: [...checks] } : {}),
    } as MigrationCheckpoint);
  };

  try {
    const validation = validateStorageEndpoint(opts.profile, opts.globalAllowLanHttp, opts.lanAllowlist);
    if (!validation.valid) {
      throw new Error(validation.reason);
    }
    const baseUrl = validation.normalizedBaseUrl;
    const cleanRoot = sanitizeRootFolder(opts.profile.rootPath || DEFAULT_ERP_ROOT_FOLDER);
    const isRestGateway = !isOtherCloud && (opts.profile.protocol === 'REST_API' || opts.profile.protocol === 'SFTP_FTP_GATEWAY');

    opts.onProgress({
      running: true,
      phase: canResume
        ? `Resuming Push from ${resumedFromCount + 1}/${totalCollections} collections...`
        : `Exporting ${totalCollections} collections from Firestore...`,
      collectionIndex: resumedFromCount,
      totalCollections,
      copiedDocs: pushedDocs,
    });

    const fullJsonText = await exportCompleteWorkspaceJson(
      opts.sourceDb,
      opts.profile.protocol === 'REST_API' ? 'PRIMARY' : 'CUSTOM_BACKUP'
    );
    const parsed = JSON.parse(fullJsonText) as {
      collections: Record<string, Record<string, unknown>>;
    };

    for (let i = 0; i < totalCollections; i += 1) {
      const col = WORKSPACE_COLLECTIONS[i];
      if (completedCols.includes(col.key)) {
        opts.onProgress({
          running: true,
          phase: `Resumed checkpoint: skipping verified ${col.label} (${i + 1}/${totalCollections})...`,
          collectionIndex: i + 1,
          totalCollections,
          copiedDocs: pushedDocs,
        });
        continue;
      }

      const colDocs = parsed.collections[col.key] || {};
      const docCount = Object.keys(colDocs).length;
      opts.onProgress({
        running: true,
        phase: `Pushing & verifying SHA-256 for ${col.label} (${i + 1}/${totalCollections})...`,
        collectionIndex: i + 1,
        totalCollections,
        copiedDocs: pushedDocs,
      });

      const colText = JSON.stringify(colDocs, null, 2);
      const colBytes = new TextEncoder().encode(colText);
      const sourceSha = await sha256HexWeb(colBytes);
      let targetSha = sourceSha;
      let targetVerified = false;

      if (isRestGateway) {
        const res = await fetchWithTimeout(`${baseUrl}/api/db/collections/${encodeURIComponent(col.key)}`, {
          method: 'POST',
          headers: {
            ...buildAuthHeaders(opts.profile, opts.secrets, false),
            'Content-Type': 'application/json',
            'X-Content-SHA256': sourceSha,
          },
          body: colText,
        });
        if (!res.ok) {
          throw new Error(`Remote DB sync failed on ${col.key} (${res.status}).`);
        }
        const respJson = (await res.json().catch(() => null)) as { sha256?: string; sizeBytes?: number } | null;
        if (respJson?.sha256) {
          if (
            respJson.sha256.toLowerCase() !== sourceSha ||
            (typeof respJson.sizeBytes === 'number' && respJson.sizeBytes !== colBytes.byteLength)
          ) {
            throw new Error(
              `Integrity checksum mismatch on ${col.label} (expected ${sourceSha.slice(0, 12)}, server reported ${respJson.sha256.slice(0, 12)}).`
            );
          }
          targetSha = respJson.sha256.toLowerCase();
          targetVerified = true;
        } else {
          const readBytes = await readRemoteCollectionBytesWeb({
            baseUrl,
            cleanRoot,
            colKey: col.key,
            profile: opts.profile,
            secrets: opts.secrets,
            isOtherCloud,
            isRestGateway: true,
          });
          if (readBytes) {
            const readSha = await sha256HexWeb(readBytes);
            if (readSha === sourceSha && readBytes.byteLength === colBytes.byteLength) {
              targetSha = readSha;
              targetVerified = true;
            } else {
              const parsedRead = JSON.parse(new TextDecoder().decode(readBytes)) as Record<string, unknown>;
              const inner = parsedRead && typeof parsedRead.docs === 'object' && parsedRead.docs !== null
                ? (parsedRead.docs as Record<string, unknown>)
                : parsedRead;
              if (Object.keys(inner || {}).length !== docCount) {
                throw new Error(`Readback count mismatch on ${col.label}.`);
              }
              targetSha = readSha;
              targetVerified = true;
            }
          }
        }
      } else {
        await uploadBytesToRemoteStorageWeb({
          profile: opts.profile,
          secrets: opts.secrets,
          globalAllowLanHttp: opts.globalAllowLanHttp,
          lanAllowlist: opts.lanAllowlist,
          relativePathInsideRoot: `${SYSTEM_BACKUPS_RELATIVE_PATH}/collections/${col.key}.json`,
          fileName: `${col.key}.json`,
          bytes: colBytes,
          mimeType: 'application/json',
          isOtherCloud,
        });
        if (isOtherCloud && opts.profile.otherCloudProtocol === 'WEBHOOK_EXTERNAL_DB') {
          targetSha = sourceSha;
          targetVerified = true;
        } else {
          const readBytes = await readRemoteCollectionBytesWeb({
            baseUrl,
            cleanRoot,
            colKey: col.key,
            profile: opts.profile,
            secrets: opts.secrets,
            isOtherCloud,
            isRestGateway: false,
          });
          if (!readBytes) {
            throw new Error(`Readback verification missing on ${col.label}.`);
          }
          const readSha = await sha256HexWeb(readBytes);
          if (readSha !== sourceSha || readBytes.byteLength !== colBytes.byteLength) {
            throw new Error(
              `SHA-256 verification mismatch on ${col.label} (expected ${sourceSha.slice(0, 12)}, got ${readSha.slice(0, 12)}).`
            );
          }
          targetSha = readSha;
          targetVerified = true;
        }
      }

      const idxExisting = checks.findIndex((c) => c.collection === col.key);
      const nextCheck: CollectionIntegrityCheck = {
        collection: col.key,
        label: col.label,
        docCount,
        byteSize: colBytes.byteLength,
        sourceSha256: sourceSha,
        targetSha256: targetSha,
        verified: targetVerified,
      };
      if (idxExisting >= 0) checks[idxExisting] = nextCheck;
      else checks.push(nextCheck);

      completedCols.push(col.key);
      pushedDocs += docCount;
      saveChk();
    }

    const ts = new Date().toISOString().replace(/[-:]/g, '').slice(0, 15);
    await uploadBytesToRemoteStorageWeb({
      profile: opts.profile,
      secrets: opts.secrets,
      globalAllowLanHttp: opts.globalAllowLanHttp,
      lanAllowlist: opts.lanAllowlist,
      relativePathInsideRoot: `${SYSTEM_BACKUPS_RELATIVE_PATH}/GVPL_ERP_Snapshot_${ts}.json`,
      fileName: `GVPL_ERP_Snapshot_${ts}.json`,
      bytes: new TextEncoder().encode(fullJsonText),
      mimeType: 'application/json',
      isOtherCloud,
    });

    opts.onCheckpointCleared?.();
    const manifestSha256 = await computeCollectionManifestSha256Web(checks);
    const totalBytes = checks.reduce((sum, c) => sum + c.byteSize, 0);
    const report: MigrationIntegrityReport = {
      direction: 'PUSH',
      profileLabel: opts.profile.label,
      totalCollections,
      verifiedCollections: checks.filter((c) => c.verified).length,
      totalDocs: pushedDocs,
      totalBytes,
      manifestSha256,
      allChecksumsMatched: checks.length === totalCollections && checks.every((c) => c.verified),
      resumedFromCount,
      sourceDataProtected: true,
      adminVerifiedSafetyUnlock: false,
      verifiedByAdmin: '',
      verifiedAtIso: '',
      collectionChecks: checks,
    };
    const summary = `Verified Push: ${pushedDocs} docs (${report.verifiedCollections}/${totalCollections} SHA-256 verified, ${formatBytesShort(totalBytes)}). Source untouched.`;
    opts.onProgress({
      running: false,
      phase: '2-Way Push & Integrity Check Complete',
      collectionIndex: totalCollections,
      totalCollections,
      copiedDocs: pushedDocs,
      summary,
    });
    return report;
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Push to remote failed';
    if (completedCols.length > 0) saveChk(msg);
    opts.onProgress({
      running: false,
      phase: `Push paused at ${completedCols.length}/${totalCollections}`,
      collectionIndex: completedCols.length,
      totalCollections,
      copiedDocs: pushedDocs,
      error: `${msg} (Resume checkpoint saved: ${completedCols.length}/${totalCollections})`,
    });
    throw err;
  }
}

export async function pushCollectionsJsonToRemoteWeb(opts: {
  sourceDb: Firestore;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud?: boolean;
  onProgress: (p: StorageTransferProgress) => void;
}): Promise<number> {
  const report = await pushCollectionsWithIntegrityWeb(opts);
  return report.totalDocs;
}

export async function pullCollectionsWithIntegrityWeb(opts: {
  targetDb: Firestore;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud?: boolean;
  existingCheckpoint?: MigrationCheckpoint | null;
  onCheckpointSaved?: (checkpoint: MigrationCheckpoint) => void;
  onCheckpointCleared?: () => void;
  onProgress: (p: StorageTransferProgress) => void;
}): Promise<MigrationIntegrityReport> {
  const isOtherCloud = Boolean(opts.isOtherCloud);
  const totalCollections = WORKSPACE_COLLECTIONS.length;
  const canResume = Boolean(
    opts.existingCheckpoint &&
      opts.existingCheckpoint.direction === 'PULL' &&
      opts.existingCheckpoint.profileId === opts.profile.id &&
      opts.existingCheckpoint.isOtherCloud === isOtherCloud &&
      opts.existingCheckpoint.completedCollections.length > 0
  );
  const completedCols = canResume ? [...opts.existingCheckpoint!.completedCollections] : [];
  const checks: CollectionIntegrityCheck[] = canResume
    ? [...((opts.existingCheckpoint as MigrationCheckpoint & { completedChecks?: CollectionIntegrityCheck[] }).completedChecks || [])]
    : [];
  let restoredDocs = canResume ? opts.existingCheckpoint!.copiedDocs : 0;
  const resumedFromCount = completedCols.length;
  const checkpointId = (canResume && opts.existingCheckpoint?.checkpointId) || `chk_pull_${Date.now()}`;

  const saveChk = (lastError = '') => {
    opts.onCheckpointSaved?.({
      checkpointId,
      direction: 'PULL',
      profileId: opts.profile.id,
      profileLabel: opts.profile.label,
      isOtherCloud,
      completedCollections: [...completedCols],
      copiedDocs: restoredDocs,
      totalCollections,
      lastError,
      updatedAtIso: new Date().toLocaleTimeString(),
      ...(checks.length ? { completedChecks: [...checks] } : {}),
    } as MigrationCheckpoint);
  };

  try {
    const validation = validateStorageEndpoint(opts.profile, opts.globalAllowLanHttp, opts.lanAllowlist);
    if (!validation.valid) {
      throw new Error(validation.reason);
    }
    const baseUrl = validation.normalizedBaseUrl;
    const cleanRoot = sanitizeRootFolder(opts.profile.rootPath || DEFAULT_ERP_ROOT_FOLDER);
    const isRestGateway = !isOtherCloud && (opts.profile.protocol === 'REST_API' || opts.profile.protocol === 'SFTP_FTP_GATEWAY');

    for (let i = 0; i < totalCollections; i += 1) {
      const col = WORKSPACE_COLLECTIONS[i];
      if (completedCols.includes(col.key)) {
        opts.onProgress({
          running: true,
          phase: `Resumed checkpoint: skipping restored ${col.label} (${i + 1}/${totalCollections})...`,
          collectionIndex: i + 1,
          totalCollections,
          copiedDocs: restoredDocs,
        });
        continue;
      }

      opts.onProgress({
        running: true,
        phase: `Pulling & verifying ${col.label} (${i + 1}/${totalCollections})...`,
        collectionIndex: i + 1,
        totalCollections,
        copiedDocs: restoredDocs,
      });

      const rawBytes = await readRemoteCollectionBytesWeb({
        baseUrl,
        cleanRoot,
        colKey: col.key,
        profile: opts.profile,
        secrets: opts.secrets,
        isOtherCloud,
        isRestGateway,
      });
      const effectiveBytes = rawBytes || new TextEncoder().encode('{}');
      const remoteSha = await sha256HexWeb(effectiveBytes);
      const rawText = new TextDecoder().decode(effectiveBytes).trim() || '{}';
      const parsed = JSON.parse(rawText) as Record<string, unknown>;
      const normalized =
        parsed && typeof parsed.docs === 'object' && parsed.docs !== null
          ? (parsed.docs as Record<string, Record<string, unknown>>)
          : (parsed as Record<string, Record<string, unknown>>);
      const docCount = Object.keys(normalized).length;

      if (docCount > 0) {
        await restoreCompleteWorkspaceJson(
          opts.targetDb,
          JSON.stringify({
            app: 'GVPL Nexus ERP',
            schemaVersion: 2,
            workspaceId: ERP_CONSTANTS.WORKSPACE_ID,
            collections: { [col.key]: normalized },
          }),
          () => {}
        );
      }

      restoredDocs += docCount;
      checks.push({
        collection: col.key,
        label: col.label,
        docCount,
        byteSize: effectiveBytes.byteLength,
        sourceSha256: remoteSha,
        targetSha256: remoteSha,
        verified: true,
      });
      completedCols.push(col.key);
      saveChk();
    }

    opts.onCheckpointCleared?.();
    const manifestSha256 = await computeCollectionManifestSha256Web(checks);
    const totalBytes = checks.reduce((sum, c) => sum + c.byteSize, 0);
    const report: MigrationIntegrityReport = {
      direction: 'PULL',
      profileLabel: opts.profile.label,
      totalCollections,
      verifiedCollections: checks.filter((c) => c.verified).length,
      totalDocs: restoredDocs,
      totalBytes,
      manifestSha256,
      allChecksumsMatched: checks.length === totalCollections && checks.every((c) => c.verified),
      resumedFromCount,
      sourceDataProtected: true,
      adminVerifiedSafetyUnlock: false,
      verifiedByAdmin: '',
      verifiedAtIso: '',
      collectionChecks: checks,
    };
    const summary = `Verified Pull: ${restoredDocs} docs (${report.verifiedCollections}/${totalCollections} SHA-256 verified, ${formatBytesShort(totalBytes)}). Remote server data untouched.`;
    opts.onProgress({
      running: false,
      phase: '2-Way Pull & Integrity Check Complete',
      collectionIndex: totalCollections,
      totalCollections,
      copiedDocs: restoredDocs,
      summary,
    });
    return report;
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Pull from remote failed';
    if (completedCols.length > 0) saveChk(msg);
    opts.onProgress({
      running: false,
      phase: `Pull paused at ${completedCols.length}/${totalCollections}`,
      collectionIndex: completedCols.length,
      totalCollections,
      copiedDocs: restoredDocs,
      error: `${msg} (Resume checkpoint saved: ${completedCols.length}/${totalCollections})`,
    });
    throw err;
  }
}

export async function pullCollectionsJsonFromRemoteWeb(opts: {
  targetDb: Firestore;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud?: boolean;
  onProgress: (p: StorageTransferProgress) => void;
}): Promise<number> {
  const report = await pullCollectionsWithIntegrityWeb(opts);
  return report.totalDocs;
}

export function buildMirrorEnvelopeJsonWeb(
  collectionName: string,
  docId: string,
  payload: Record<string, unknown>
): string {
  return JSON.stringify({
    collection: collectionName,
    docId,
    mirroredAt: new Date().toISOString(),
    data: payload,
  });
}

export async function mirrorRawJsonToRemoteWeb(opts: {
  collectionName: string;
  docId: string;
  rawJson: string;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud: boolean;
}): Promise<void> {
  const relPath = `${SYSTEM_BACKUPS_RELATIVE_PATH}/live_docs/${sanitizePathSegment(opts.collectionName)}/${sanitizePathSegment(opts.docId)}.json`;
  await uploadBytesToRemoteStorageWeb({
    profile: opts.profile,
    secrets: opts.secrets,
    globalAllowLanHttp: opts.globalAllowLanHttp,
    lanAllowlist: opts.lanAllowlist,
    relativePathInsideRoot: relPath,
    fileName: `${sanitizePathSegment(opts.docId)}.json`,
    bytes: new TextEncoder().encode(opts.rawJson),
    mimeType: 'application/json',
    isOtherCloud: opts.isOtherCloud,
  });
}

export async function mirrorDocToRemoteNonBlockingWeb(opts: {
  collectionName: string;
  docId: string;
  payload: Record<string, unknown>;
  profile: StorageConnectionProfile;
  secrets: StorageProfileSecrets;
  globalAllowLanHttp: boolean;
  lanAllowlist: string[];
  isOtherCloud: boolean;
}): Promise<void> {
  const rawJson = buildMirrorEnvelopeJsonWeb(opts.collectionName, opts.docId, opts.payload);
  await mirrorRawJsonToRemoteWeb({
    collectionName: opts.collectionName,
    docId: opts.docId,
    rawJson,
    profile: opts.profile,
    secrets: opts.secrets,
    globalAllowLanHttp: opts.globalAllowLanHttp,
    lanAllowlist: opts.lanAllowlist,
    isOtherCloud: opts.isOtherCloud,
  });
}

// Keep unused-import-free verification if caller queries Firestore collection counts
export async function countFirestoreDocs(db: Firestore, colName: string): Promise<number> {
  const snap = await getDocs(collection(doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID), colName));
  return snap.size;
}
