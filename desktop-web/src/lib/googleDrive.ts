import type { Auth } from 'firebase/auth';
import {
  clearGoogleDriveToken,
  connectGoogleDrivePopup,
  DRIVE_FOLDER_STORAGE_KEY,
  getSavedGoogleDriveLink,
  getStoredGoogleDriveToken,
  saveGoogleDriveLink,
  type GoogleDriveTokenSession,
} from './firebase';

const DRIVE_API_BASE = 'https://www.googleapis.com/drive/v3';
const DRIVE_UPLOAD_BASE = 'https://www.googleapis.com/upload/drive/v3';
const FOLDER_STORAGE_KEY = DRIVE_FOLDER_STORAGE_KEY;
export const GVPL_DRIVE_FOLDER_NAME = 'GVPL_ERP_PDFs';

export interface DriveQuotaInfo {
  email: string;
  displayName: string;
  limitBytes: number;
  usageBytes: number;
  usageInDriveBytes: number;
}

export interface DriveFileItem {
  id: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
  webViewLink: string;
  modifiedTime: string;
}

export interface ParsedDriveAttachment {
  fileId: string;
  name: string;
  sizeBytes: number;
  mimeType: string;
  viewUrl: string;
}

export function formatStorageBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let val = bytes;
  let idx = 0;
  while (val >= 1024 && idx < units.length - 1) {
    val /= 1024;
    idx += 1;
  }
  const digits = idx >= 3 ? 2 : idx >= 1 ? 1 : 0;
  return `${val.toFixed(digits)} ${units[idx]}`;
}

export function buildDriveAttachmentUrl(file: DriveFileItem): string {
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

export function parseDriveAttachment(value?: string | null): ParsedDriveAttachment | null {
  const raw = (value || '').trim();
  if (!raw.startsWith('https://drive.google.com/')) return null;
  try {
    const parsed = new URL(raw);
    const idFromParam = parsed.searchParams.get('gvpl_id') || '';
    const pathMatch = parsed.pathname.match(/\/file\/d\/([^/]+)/);
    const fileId = idFromParam || (pathMatch ? pathMatch[1] : '');
    const name = parsed.searchParams.get('gvpl_name') || 'ERP_Document.pdf';
    const sizeBytes = Number(parsed.searchParams.get('gvpl_size') || '0') || 0;
    const mimeType = parsed.searchParams.get('gvpl_mime') || 'application/pdf';
    return {
      fileId,
      name,
      sizeBytes,
      mimeType,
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

export function isImageDataUrl(value?: string | null): boolean {
  return Boolean(value && value.startsWith('data:image/'));
}

export async function ensureDriveSession(
  auth: Auth | null,
  interactiveIfNeeded = true
): Promise<GoogleDriveTokenSession> {
  const cached = getStoredGoogleDriveToken();
  if (cached) return cached;
  if (!auth || !interactiveIfNeeded) {
    throw new Error('Google Drive is not connected yet. Click "Connect Google Drive (5 TB)" first.');
  }
  return connectGoogleDrivePopup(auth);
}

async function driveJsonFetch<T>(url: string, accessToken: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    ...init,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      ...(init?.headers || {}),
    },
  });
  if (res.status === 401) {
    clearGoogleDriveToken(true);
    throw new Error('Google Drive session expired. Click Reconnect Drive to refresh access.');
  }
  if (!res.ok) {
    const text = await res.text().catch(() => '');
    throw new Error(`Google Drive API error (${res.status}): ${text.slice(0, 220) || res.statusText}`);
  }
  if (res.status === 204) return undefined as T;
  return (await res.json()) as T;
}

export async function fetchDriveQuotaAndUser(accessToken: string): Promise<DriveQuotaInfo> {
  const data = await driveJsonFetch<{
    user?: { emailAddress?: string; displayName?: string };
    storageQuota?: { limit?: string; usage?: string; usageInDrive?: string };
  }>(
    `${DRIVE_API_BASE}/about?fields=user(emailAddress,displayName),storageQuota(limit,usage,usageInDrive)`,
    accessToken
  );
  return {
    email: data.user?.emailAddress || '',
    displayName: data.user?.displayName || 'Google Drive User',
    limitBytes: Number(data.storageQuota?.limit || '0') || 0,
    usageBytes: Number(data.storageQuota?.usage || '0') || 0,
    usageInDriveBytes: Number(data.storageQuota?.usageInDrive || '0') || 0,
  };
}

export async function ensureGvplDriveFolder(accessToken: string): Promise<{ id: string; webViewLink: string }> {
  try {
    const savedLink = getSavedGoogleDriveLink();
    const cachedId = localStorage.getItem(FOLDER_STORAGE_KEY) || savedLink?.folderId || '';
    if (cachedId) {
      const check = await driveJsonFetch<{ id: string; trashed?: boolean; webViewLink?: string }>(
        `${DRIVE_API_BASE}/files/${encodeURIComponent(cachedId)}?fields=id,trashed,webViewLink`,
        accessToken
      );
      if (check.id && !check.trashed) {
        const folderUrl = check.webViewLink || `https://drive.google.com/drive/folders/${check.id}`;
        saveGoogleDriveLink({ linked: true, folderId: check.id, folderUrl });
        return {
          id: check.id,
          webViewLink: folderUrl,
        };
      }
    }
  } catch {
    try {
      localStorage.removeItem(FOLDER_STORAGE_KEY);
    } catch {
      // ignore
    }
  }

  const query = encodeURIComponent(
    `name='${GVPL_DRIVE_FOLDER_NAME}' and mimeType='application/vnd.google-apps.folder' and trashed=false`
  );
  const listRes = await driveJsonFetch<{
    files?: Array<{ id: string; name: string; webViewLink?: string }>;
  }>(`${DRIVE_API_BASE}/files?q=${query}&fields=files(id,name,webViewLink)&pageSize=5`, accessToken);

  const existing = listRes.files?.[0];
  if (existing?.id) {
    const folderUrl = existing.webViewLink || `https://drive.google.com/drive/folders/${existing.id}`;
    try {
      localStorage.setItem(FOLDER_STORAGE_KEY, existing.id);
      saveGoogleDriveLink({ linked: true, folderId: existing.id, folderUrl });
    } catch {
      // ignore
    }
    return {
      id: existing.id,
      webViewLink: folderUrl,
    };
  }

  const created = await driveJsonFetch<{ id: string; webViewLink?: string }>(
    `${DRIVE_API_BASE}/files?fields=id,webViewLink`,
    accessToken,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: GVPL_DRIVE_FOLDER_NAME,
        mimeType: 'application/vnd.google-apps.folder',
      }),
    }
  );
  const createdUrl = created.webViewLink || `https://drive.google.com/drive/folders/${created.id}`;
  try {
    localStorage.setItem(FOLDER_STORAGE_KEY, created.id);
    saveGoogleDriveLink({ linked: true, folderId: created.id, folderUrl: createdUrl });
  } catch {
    // ignore
  }
  return {
    id: created.id,
    webViewLink: createdUrl,
  };
}

export async function uploadFileToGoogleDrive(
  accessToken: string,
  file: File,
  opts?: { categoryPrefix?: string; refNo?: string }
): Promise<DriveFileItem> {
  const folder = await ensureGvplDriveFolder(accessToken);
  const safePrefix = [opts?.categoryPrefix, opts?.refNo]
    .map((s) => (s || '').trim().replace(/[^a-zA-Z0-9._-]+/g, '_'))
    .filter(Boolean)
    .join('_');
  const finalName = safePrefix && !file.name.startsWith(safePrefix)
    ? `${safePrefix}_${file.name}`
    : file.name;

  const metadata = {
    name: finalName,
    parents: [folder.id],
    description: 'Uploaded from GVPL Nexus ERP',
  };

  const boundary = `gvpl_drive_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  const mimeType = file.type || (file.name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream');
  const metaPart = `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${JSON.stringify(metadata)}\r\n`;
  const fileHeader = `--${boundary}\r\nContent-Type: ${mimeType}\r\n\r\n`;
  const closing = `\r\n--${boundary}--`;
  const bodyBlob = new Blob([metaPart, fileHeader, file, closing]);

  const res = await fetch(
    `${DRIVE_UPLOAD_BASE}/files?uploadType=multipart&fields=id,name,mimeType,size,webViewLink,modifiedTime`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': `multipart/related; boundary=${boundary}`,
      },
      body: bodyBlob,
    }
  );

  if (res.status === 401) {
    clearGoogleDriveToken(true);
    throw new Error('Google Drive session expired. Click Reconnect Drive to refresh access.');
  }
  if (!res.ok) {
    const errText = await res.text().catch(() => '');
    throw new Error(`Upload to Google Drive failed (${res.status}): ${errText.slice(0, 220) || res.statusText}`);
  }

  const uploaded = (await res.json()) as {
    id: string;
    name: string;
    mimeType?: string;
    size?: string | number;
    webViewLink?: string;
    modifiedTime?: string;
  };
  return {
    id: uploaded.id,
    name: uploaded.name || finalName,
    mimeType: uploaded.mimeType || mimeType,
    sizeBytes: Number(uploaded.size ?? file.size) || file.size,
    webViewLink: uploaded.webViewLink || `https://drive.google.com/file/d/${uploaded.id}/view`,
    modifiedTime: uploaded.modifiedTime || new Date().toISOString(),
  };
}

export async function listGvplDriveFiles(accessToken: string): Promise<{ folderUrl: string; files: DriveFileItem[] }> {
  const folder = await ensureGvplDriveFolder(accessToken);
  const query = encodeURIComponent(`'${folder.id}' in parents and trashed=false`);
  const data = await driveJsonFetch<{
    files?: Array<{
      id: string;
      name: string;
      mimeType?: string;
      size?: string | number;
      webViewLink?: string;
      modifiedTime?: string;
    }>;
  }>(
    `${DRIVE_API_BASE}/files?q=${query}&orderBy=modifiedTime%20desc&pageSize=100&fields=files(id,name,mimeType,size,webViewLink,modifiedTime)`,
    accessToken
  );

  const files: DriveFileItem[] = (data.files || []).map((f) => ({
    id: f.id,
    name: f.name,
    mimeType: f.mimeType || 'application/pdf',
    sizeBytes: Number(f.size || '0') || 0,
    webViewLink: f.webViewLink || `https://drive.google.com/file/d/${f.id}/view`,
    modifiedTime: f.modifiedTime || '',
  }));

  return {
    folderUrl: folder.webViewLink,
    files,
  };
}

export async function deleteGvplDriveFile(accessToken: string, fileId: string): Promise<void> {
  await driveJsonFetch<void>(`${DRIVE_API_BASE}/files/${encodeURIComponent(fileId)}`, accessToken, {
    method: 'DELETE',
  });
}
