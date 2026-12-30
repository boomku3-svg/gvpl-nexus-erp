import type { Auth } from 'firebase/auth';
import { resilientFetch } from './resilientFetch';
import {
  clearGoogleDriveToken,
  connectGoogleDrivePopup,
  DRIVE_FOLDER_STORAGE_KEY,
  getSavedGoogleDriveLink,
  getStoredGoogleDriveToken,
  saveGoogleDriveLink,
  type GoogleDriveTokenSession,
} from './firebase';
import {
  DEFAULT_ERP_ROOT_FOLDER,
  buildStorageFileName,
  folderSegmentsForTreePath,
  resolveErpTreeFolder,
  sanitizePathSegment,
} from './storagePathBuilder';
import { validateUploadFile } from './enterpriseSecurityGuards';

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
  const res = await resilientFetch(
    url,
    {
      ...init,
      headers: {
        Authorization: `Bearer ${accessToken}`,
        ...(init?.headers || {}),
      },
    },
    { timeoutMs: 20_000, maxRetries: 2, circuitKey: 'google_drive' }
  );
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

async function ensureChildDriveFolder(
  accessToken: string,
  parentId: string,
  folderName: string
): Promise<string> {
  const cleanName = sanitizePathSegment(folderName, 'General');
  const query = encodeURIComponent(
    `name='${cleanName.replace(/'/g, "\\'")}' and '${parentId}' in parents and mimeType='application/vnd.google-apps.folder' and trashed=false`
  );
  const searchRes = await driveJsonFetch<{ files?: Array<{ id: string }> }>(
    `${DRIVE_API_BASE}/files?q=${query}&fields=files(id)&pageSize=5`,
    accessToken
  );
  if (searchRes.files?.[0]?.id) {
    return searchRes.files[0].id;
  }
  const created = await driveJsonFetch<{ id: string }>(
    `${DRIVE_API_BASE}/files?fields=id`,
    accessToken,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: cleanName,
        mimeType: 'application/vnd.google-apps.folder',
        parents: [parentId],
      }),
    }
  );
  return created.id;
}

async function ensureTreeDriveFolder(
  accessToken: string,
  rootFolderId: string,
  categoryPrefix?: string,
  refNo?: string
): Promise<string> {
  const segments = folderSegmentsForTreePath(DEFAULT_ERP_ROOT_FOLDER, categoryPrefix, refNo);
  let current = rootFolderId;
  for (const segment of segments) {
    current = await ensureChildDriveFolder(accessToken, current, segment);
  }
  return current;
}

export async function uploadFileToGoogleDrive(
  accessToken: string,
  file: File,
  opts?: { categoryPrefix?: string; refNo?: string }
): Promise<DriveFileItem> {
  const rootFolder = await ensureGvplDriveFolder(accessToken);
  let targetParentId = rootFolder.id;
  try {
    targetParentId = await ensureTreeDriveFolder(accessToken, rootFolder.id, opts?.categoryPrefix, opts?.refNo);
  } catch {
    targetParentId = rootFolder.id;
  }
  const maxUploadBytes = 25 * 1024 * 1024;
  if (file.size > maxUploadBytes) {
    throw new Error('File exceeds max allowed size (25 MB).');
  }
  const headerSlice = new Uint8Array(await file.slice(0, 512).arrayBuffer());
  const uploadCheck = validateUploadFile({
    fileName: file.name,
    mimeType: file.type,
    bytes: headerSlice,
    allowedKinds: ['PDF', 'PNG', 'JPEG', 'WEBP', 'JSON'],
    maxBytes: maxUploadBytes,
  });
  if (!uploadCheck.valid) {
    throw new Error(uploadCheck.reason);
  }
  const finalName = buildStorageFileName(file.name, opts?.categoryPrefix, opts?.refNo);

  const metadata = {
    name: finalName,
    parents: [targetParentId],
    description: 'Uploaded from GVPL Nexus ERP',
  };

  const boundary = `gvpl_drive_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  const mimeType = file.type || (file.name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream');
  const metaPart = `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${JSON.stringify(metadata)}\r\n`;
  const fileHeader = `--${boundary}\r\nContent-Type: ${mimeType}\r\n\r\n`;
  const closing = `\r\n--${boundary}--`;
  const bodyBlob = new Blob([metaPart, fileHeader, file, closing]);

  const res = await resilientFetch(
    `${DRIVE_UPLOAD_BASE}/files?uploadType=multipart&fields=id,name,mimeType,size,webViewLink,modifiedTime`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': `multipart/related; boundary=${boundary}`,
      },
      body: bodyBlob,
    },
    { timeoutMs: 60_000, maxRetries: 1, circuitKey: 'google_drive' }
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
  const files: DriveFileItem[] = [];
  const queue: Array<{ id: string; label: string }> = [{ id: folder.id, label: '' }];
  let visitedFolders = 0;

  while (queue.length > 0 && files.length < 120 && visitedFolders < 40) {
    const current = queue.shift()!;
    visitedFolders += 1;
    const query = encodeURIComponent(`'${current.id}' in parents and trashed=false`);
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

    for (const f of data.files || []) {
      const mime = f.mimeType || 'application/pdf';
      if (mime === 'application/vnd.google-apps.folder') {
        const nextLabel = current.label ? `${current.label}/${f.name}` : f.name;
        queue.push({ id: f.id, label: nextLabel });
      } else if (files.length < 120) {
        files.push({
          id: f.id,
          name: current.label ? `[${current.label}] ${f.name}` : f.name,
          mimeType: mime,
          sizeBytes: Number(f.size || '0') || 0,
          webViewLink: f.webViewLink || `https://drive.google.com/file/d/${f.id}/view`,
          modifiedTime: f.modifiedTime || '',
        });
      }
    }
  }

  files.sort((a, b) => (b.modifiedTime || '').localeCompare(a.modifiedTime || ''));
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

// --- CENTRAL COMPANY 5 TB GOOGLE DRIVE RELAY (GOOGLE APPS SCRIPT) ---

export const MAX_RELAY_FILE_BYTES = 20 * 1024 * 1024; // 20 MB per file over Apps Script Web App relay

export function isValidDriveRelayUrl(url?: string | null): boolean {
  const trimmed = (url || '').trim();
  return /^https:\/\/script\.(google|googleusercontent)\.com\/.+/i.test(trimmed);
}

export function hasActiveDriveRelay(
  companyInfo?: { driveRelayUrl?: string; driveRelaySecret?: string } | null
): boolean {
  return Boolean(
    companyInfo &&
      isValidDriveRelayUrl(companyInfo.driveRelayUrl) &&
      (companyInfo.driveRelaySecret || '').trim().length > 0
  );
}

export function generateDriveRelaySecret(): string {
  const bytes = new Uint8Array(18);
  if (typeof globalThis !== 'undefined' && globalThis.crypto?.getRandomValues) {
    globalThis.crypto.getRandomValues(bytes);
  } else {
    for (let i = 0; i < bytes.length; i += 1) {
      bytes[i] = Math.floor(Math.random() * 256);
    }
  }
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return `gvpl_relay_${hex}`;
}

export function buildGvplAppsScriptTemplate(secret: string): string {
  const safeSecret = (secret || 'CHANGE_ME_GVPL_SECRET').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
  return `/**
 * GVPL Nexus ERP - Central 5 TB Google Drive Relay
 * Deploy as: Web App | Execute as: Me (Owner) | Who has access: Anyone
 */
const ROOT_FOLDER_NAME = '${GVPL_DRIVE_FOLDER_NAME}';
const RELAY_SECRET = '${safeSecret}';

function jsonOut_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function getOrCreateFolder_(name, parentFolder) {
  const cleanName = String(name || 'General').trim() || 'General';
  const queryParent = parentFolder || DriveApp;
  const it = queryParent.getFoldersByName(cleanName);
  if (it.hasNext()) {
    return it.next();
  }
  return parentFolder
    ? parentFolder.createFolder(cleanName)
    : DriveApp.createFolder(cleanName);
}

function resolveTreeSegments_(categoryPrefix, treeRelativePath) {
  const rawTree = String(treeRelativePath || '').trim().replace(/^\\/+|\\/+$/g, '');
  if (rawTree) {
    return ['GVPL_ERP'].concat(rawTree.split('/').filter(Boolean));
  }
  const p = String(categoryPrefix || '').toUpperCase();
  if (/(SNAPSHOT|BACKUP|JSON_EXPORT)/.test(p)) return ['GVPL_ERP', 'System_Backups', 'Database_JSON_Snapshots'];
  if (/(IBR|FORM_III|III_G)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'IBR_Form_III_G'];
  if (/(MTC|3_1|EN_10204|VALVE_SERIAL)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'MTC_EN_10204_3_1'];
  if (/(NDT|QC|NABL|TPI|CALIBRATION|PDI|FIR|CAPA|COMPLAINT|8D)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'NDT_Reports'];
  if (/(JOB_WORK|JOBWORK|OUTSOURCE)/.test(p)) return ['GVPL_ERP', 'Store', 'Job_Work'];
  if (/(REJECTION|SCRAP)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Rejection'];
  if (/(OUTWARD|ISSUE)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Outward'];
  if (/(INWARD|GRN)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Inward'];
  if (/(CASTING|FOUNDRY)/.test(p)) return ['GVPL_ERP', 'Production', 'Casting'];
  if (/(FORGING|FORGE)/.test(p)) return ['GVPL_ERP', 'Production', 'Forging'];
  if (/(TESTING|HYDRO|PNEUMATIC|ASSEMBLY)/.test(p)) return ['GVPL_ERP', 'Production', 'Testing'];
  if (/(PRODUCTION|PRC|MACHIN|VMC)/.test(p)) return ['GVPL_ERP', 'Production', 'Machining'];
  if (/(PURCHASE|PO|BILL|SALES|INVOICE|CHALLAN|DISPATCH|ENQUIRY|QUOTATION)/.test(p)) return ['GVPL_ERP', 'Dispatch', 'Invoices_and_POs'];
  return ['GVPL_ERP', 'Store', 'Main_Storage', 'Total_Stock'];
}

function ensureNestedFolder_(segments, rootFolder) {
  let current = rootFolder;
  for (let i = 0; i < segments.length; i++) {
    current = getOrCreateFolder_(segments[i], current);
  }
  return current;
}

function isDescendantOfRoot_(file, rootId) {
  const visited = {};
  const queue = [];
  const parents = file.getParents();
  while (parents.hasNext()) {
    queue.push(parents.next());
  }
  while (queue.length > 0) {
    const folder = queue.shift();
    const fid = folder.getId();
    if (fid === rootId) return true;
    if (visited[fid]) continue;
    visited[fid] = true;
    const up = folder.getParents();
    while (up.hasNext()) {
      queue.push(up.next());
    }
  }
  return false;
}

function collectFilesRecursive_(folder, folderLabel, out, maxItems) {
  const files = folder.getFiles();
  while (files.hasNext() && out.length < maxItems) {
    const f = files.next();
    if (f.isTrashed()) continue;
    out.push({
      id: f.getId(),
      name: folderLabel ? '[' + folderLabel + '] ' + f.getName() : f.getName(),
      mimeType: f.getMimeType() || 'application/pdf',
      sizeBytes: f.getSize() || 0,
      webViewLink: f.getUrl(),
      modifiedTime: f.getLastUpdated() ? f.getLastUpdated().toISOString() : '',
    });
  }
  const subs = folder.getFolders();
  while (subs.hasNext() && out.length < maxItems) {
    const sub = subs.next();
    if (!sub.isTrashed()) {
      const nextLabel = folderLabel ? folderLabel + '/' + sub.getName() : sub.getName();
      collectFilesRecursive_(sub, nextLabel, out, maxItems);
    }
  }
}

function doGet() {
  const root = getOrCreateFolder_(ROOT_FOLDER_NAME, null);
  return jsonOut_({
    ok: true,
    service: 'GVPL_5TB_DRIVE_RELAY',
    rootName: ROOT_FOLDER_NAME,
    folderId: root.getId(),
    folderUrl: root.getUrl(),
    ownerEmail: Session.getEffectiveUser().getEmail() || '',
  });
}

function doPost(e) {
  try {
    const raw = (e && e.postData && e.postData.contents) ? e.postData.contents : '{}';
    const req = JSON.parse(raw);
    if (!RELAY_SECRET || String(req.secret || '') !== RELAY_SECRET) {
      return jsonOut_({ ok: false, error: 'Invalid Drive Relay secret key.' });
    }

    const root = getOrCreateFolder_(ROOT_FOLDER_NAME, null);
    const ownerEmail = Session.getEffectiveUser().getEmail() || '';
    const action = String(req.action || 'ping');

    if (action === 'ping') {
      return jsonOut_({
        ok: true,
        rootName: ROOT_FOLDER_NAME,
        folderId: root.getId(),
        folderUrl: root.getUrl(),
        ownerEmail: ownerEmail,
      });
    }

    if (action === 'upload') {
      const segments = resolveTreeSegments_(req.categoryPrefix, req.treeRelativePath);
      const subName = segments.join('/');
      const targetFolder = ensureNestedFolder_(segments, root);
      const fileName = String(req.fileName || 'ERP_Document.pdf').slice(0, 180);
      const mimeType = String(req.mimeType || 'application/pdf');
      const bytes = Utilities.base64Decode(String(req.base64Data || ''));
      const blob = Utilities.newBlob(bytes, mimeType, fileName);
      const created = targetFolder.createFile(blob);
      try {
        created.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
      } catch (shareErr) {
        // Workspace policies may restrict public sharing; keep file saved in folder
      }
      return jsonOut_({
        ok: true,
        ownerEmail: ownerEmail,
        folderUrl: root.getUrl(),
        subfolder: subName,
        file: {
          id: created.getId(),
          name: created.getName(),
          mimeType: created.getMimeType() || mimeType,
          sizeBytes: created.getSize() || bytes.length,
          webViewLink: created.getUrl(),
          modifiedTime: created.getLastUpdated() ? created.getLastUpdated().toISOString() : new Date().toISOString(),
        },
      });
    }

    if (action === 'list') {
      const items = [];
      collectFilesRecursive_(root, '', items, 120);
      items.sort(function(a, b) {
        return String(b.modifiedTime || '').localeCompare(String(a.modifiedTime || ''));
      });
      return jsonOut_({
        ok: true,
        ownerEmail: ownerEmail,
        folderUrl: root.getUrl(),
        files: items,
      });
    }

    if (action === 'delete') {
      const fileId = String(req.fileId || '').trim();
      if (!fileId) {
        return jsonOut_({ ok: false, error: 'Missing fileId.' });
      }
      const target = DriveApp.getFileById(fileId);
      if (!isDescendantOfRoot_(target, root.getId())) {
        return jsonOut_({ ok: false, error: 'File does not belong to ' + ROOT_FOLDER_NAME + '.' });
      }
      target.setTrashed(true);
      return jsonOut_({ ok: true });
    }

    return jsonOut_({ ok: false, error: 'Unsupported relay action: ' + action });
  } catch (err) {
    return jsonOut_({ ok: false, error: err && err.message ? err.message : String(err) });
  }
}`;
}

interface RelayResponseBase {
  ok: boolean;
  error?: string;
}

async function postDriveRelay<T extends RelayResponseBase>(
  relayUrl: string,
  payload: Record<string, unknown>
): Promise<T> {
  const cleanUrl = relayUrl.trim();
  if (!isValidDriveRelayUrl(cleanUrl)) {
    throw new Error('Company 5 TB Drive Relay URL must start with https://script.google.com/ or https://script.googleusercontent.com/.');
  }
  const res = await resilientFetch(
    cleanUrl,
    {
      method: 'POST',
      // Keep CORS simple request so Google Apps Script accepts cross-origin POST without OPTIONS preflight
      headers: { 'Content-Type': 'text/plain;charset=utf-8' },
      body: JSON.stringify(payload),
    },
    { timeoutMs: 30_000, maxRetries: 1, circuitKey: 'google_drive_relay' }
  );
  const text = await res.text().catch(() => '');
  if (!res.ok) {
    throw new Error(`Company Drive Relay HTTP ${res.status}: ${text.slice(0, 180) || res.statusText}`);
  }
  let parsed: T;
  try {
    parsed = JSON.parse(text) as T;
  } catch {
    throw new Error('Company Drive Relay returned an invalid response. Ensure Web App "Who has access" is set to "Anyone".');
  }
  if (!parsed.ok) {
    throw new Error(parsed.error || 'Company 5 TB Drive Relay rejected the request.');
  }
  return parsed;
}

function readFileAsBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = typeof reader.result === 'string' ? reader.result : '';
      const commaIdx = result.indexOf(',');
      if (commaIdx < 0) {
        reject(new Error('Failed to encode file for Drive Relay upload.'));
        return;
      }
      resolve(result.slice(commaIdx + 1));
    };
    reader.onerror = () => reject(reader.error || new Error('Unable to read selected file.'));
    reader.readAsDataURL(file);
  });
}

export async function pingCompanyDriveRelay(
  relayUrl: string,
  secret: string
): Promise<{ ownerEmail: string; folderId: string; folderUrl: string; rootName: string }> {
  const cleanSecret = secret.trim();
  if (!cleanSecret) {
    throw new Error('Drive Relay secret key is required.');
  }
  return postDriveRelay<{
    ok: boolean;
    error?: string;
    ownerEmail: string;
    folderId: string;
    folderUrl: string;
    rootName: string;
  }>(relayUrl, { action: 'ping', secret: cleanSecret });
}

export async function uploadFileViaCompanyDriveRelay(
  relayUrl: string,
  secret: string,
  file: File,
  opts?: { categoryPrefix?: string; refNo?: string }
): Promise<DriveFileItem & { folderUrl?: string; ownerEmail?: string }> {
  const cleanSecret = secret.trim();
  if (!cleanSecret) {
    throw new Error('Drive Relay secret key is missing in Company Settings.');
  }
  if (file.size > MAX_RELAY_FILE_BYTES) {
    throw new Error(
      `File (${formatStorageBytes(file.size)}) exceeds the 20 MB Company Relay limit. Compress the file or ask Admin to upload via direct Drive.`
    );
  }
  const safePrefix = [opts?.categoryPrefix, opts?.refNo]
    .map((s) => (s || '').trim().replace(/[^a-zA-Z0-9._-]+/g, '_'))
    .filter(Boolean)
    .join('_');
  const finalName =
    safePrefix && !file.name.startsWith(safePrefix) ? `${safePrefix}_${file.name}` : file.name;
  const mimeType =
    file.type || (file.name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream');
  const base64Data = await readFileAsBase64(file);

  const res = await postDriveRelay<{
    ok: boolean;
    error?: string;
    ownerEmail?: string;
    folderUrl?: string;
    file: DriveFileItem;
  }>(relayUrl, {
    action: 'upload',
    secret: cleanSecret,
    fileName: finalName,
    mimeType,
    base64Data,
    categoryPrefix: opts?.categoryPrefix || '',
    refNo: opts?.refNo || '',
    treeRelativePath: resolveErpTreeFolder(opts?.categoryPrefix, opts?.refNo).relativePath,
  });
  return {
    ...res.file,
    folderUrl: res.folderUrl,
    ownerEmail: res.ownerEmail,
  };
}

export async function listCompanyDriveRelayFiles(
  relayUrl: string,
  secret: string
): Promise<{ ownerEmail: string; folderUrl: string; files: DriveFileItem[] }> {
  const cleanSecret = secret.trim();
  if (!cleanSecret) {
    throw new Error('Drive Relay secret key is missing.');
  }
  const res = await postDriveRelay<{
    ok: boolean;
    error?: string;
    ownerEmail?: string;
    folderUrl?: string;
    files?: DriveFileItem[];
  }>(relayUrl, { action: 'list', secret: cleanSecret });
  return {
    ownerEmail: res.ownerEmail || '',
    folderUrl: res.folderUrl || '',
    files: Array.isArray(res.files) ? res.files : [],
  };
}

export async function deleteCompanyDriveRelayFile(
  relayUrl: string,
  secret: string,
  fileId: string
): Promise<void> {
  const cleanSecret = secret.trim();
  if (!cleanSecret) {
    throw new Error('Drive Relay secret key is missing.');
  }
  await postDriveRelay<RelayResponseBase>(relayUrl, {
    action: 'delete',
    secret: cleanSecret,
    fileId,
  });
}
