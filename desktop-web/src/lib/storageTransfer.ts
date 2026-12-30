import { deleteApp, getApps, initializeApp, type FirebaseApp } from 'firebase/app';
import { getAuth } from 'firebase/auth';
import {
  Timestamp,
  collection,
  doc,
  getDoc,
  getDocs,
  getFirestore,
  serverTimestamp,
  setDoc,
  terminate,
  writeBatch,
  type Firestore,
} from 'firebase/firestore';
import { ERP_CONSTANTS } from '../types/erp';
import type { FirebaseWebConfig } from './firebase';
import {
  WORKSPACE_COLLECTIONS,
  buildOfficialFirebaseUrls,
  extractRestoreEntries,
  formatStorageError,
  isTransientStorageError,
  retryWithBackoff,
  summarizeStorageFailures,
  type CollectionUsageStat,
  type StorageProfileMode,
  type StorageTransferProgress,
  type StorageUsageReport,
} from './storageTransferHelpers';

export {
  WORKSPACE_COLLECTIONS,
  buildOfficialFirebaseUrls,
  extractRestoreEntries,
  formatStorageError,
  isTransientStorageError,
  retryWithBackoff,
  summarizeStorageFailures,
  type CollectionUsageStat,
  type StorageProfileMode,
  type StorageTransferProgress,
  type StorageUsageReport,
};

const APPEND_ONLY_COLLECTIONS: ReadonlySet<string> = new Set(['audit_logs', 'team_messages']);
const OPTIONAL_RESTORE_COLLECTIONS: ReadonlyArray<{ key: string; label: string }> = [
  { key: 'system_counters', label: 'System Counters' },
  { key: 'erp_rollups', label: 'ERP Rollups' },
];

const BACKUP_CONFIG_KEY = 'gvpl_backup_firebase_config_v1';
const PRIMARY_SNAPSHOT_KEY = 'gvpl_primary_firebase_snapshot_v1';
const ACTIVE_PROFILE_KEY = 'gvpl_active_storage_profile_v1';
const LAST_TRANSFER_KEY = 'gvpl_last_storage_transfer_v1';
const LAST_BACKUP_KEY = 'gvpl_last_json_backup_v1';
const SECONDARY_APP_NAME = 'gvpl-secondary-storage';

let secondaryConfigCacheKey = '';
let secondaryDbCache: Firestore | null = null;
let secondaryInitMutex: Promise<Firestore> | null = null;

export function getSavedBackupFirebaseConfig(): FirebaseWebConfig {
  try {
    const raw = localStorage.getItem(BACKUP_CONFIG_KEY);
    if (raw) {
      const p = JSON.parse(raw) as Partial<FirebaseWebConfig>;
      return {
        apiKey: (p.apiKey || '').trim(),
        projectId: (p.projectId || '').trim(),
        authDomain: (p.authDomain || (p.projectId ? `${p.projectId}.firebaseapp.com` : '')).trim(),
        storageBucket: (p.storageBucket || '').trim(),
        messagingSenderId: (p.messagingSenderId || '').trim(),
        appId: (p.appId || '').trim(),
        databaseId: (p.databaseId || '(default)').trim(),
      };
    }
  } catch {
    // ignore storage read errors
  }
  return {
    apiKey: '',
    projectId: '',
    authDomain: '',
    storageBucket: '',
    messagingSenderId: '',
    appId: '',
    databaseId: '(default)',
  };
}

export function saveBackupFirebaseConfig(cfg: FirebaseWebConfig): void {
  localStorage.setItem(BACKUP_CONFIG_KEY, JSON.stringify(cfg));
}

export function getPrimarySnapshotConfig(): FirebaseWebConfig | null {
  try {
    const raw = localStorage.getItem(PRIMARY_SNAPSHOT_KEY);
    return raw ? (JSON.parse(raw) as FirebaseWebConfig) : null;
  } catch {
    return null;
  }
}

export function savePrimarySnapshotConfig(cfg: FirebaseWebConfig): void {
  if (!getPrimarySnapshotConfig()) {
    localStorage.setItem(PRIMARY_SNAPSHOT_KEY, JSON.stringify(cfg));
  }
}

export function getActiveStorageProfile(): StorageProfileMode {
  return localStorage.getItem(ACTIVE_PROFILE_KEY) === 'CUSTOM_BACKUP' ? 'CUSTOM_BACKUP' : 'PRIMARY';
}

export function setActiveStorageProfile(mode: StorageProfileMode): void {
  localStorage.setItem(ACTIVE_PROFILE_KEY, mode);
}

export function getLastTransferSummary(): string {
  return localStorage.getItem(LAST_TRANSFER_KEY) || '';
}

export function saveLastTransferSummary(text: string): void {
  localStorage.setItem(LAST_TRANSFER_KEY, text);
}

export function getLastJsonBackupTime(): string {
  return localStorage.getItem(LAST_BACKUP_KEY) || 'Never';
}

export function saveLastJsonBackupTime(text: string): void {
  localStorage.setItem(LAST_BACKUP_KEY, text);
}

export function openValidatedHttpsUrl(url: string): boolean {
  try {
    const parsed = new URL(url);
    if (parsed.protocol !== 'https:') return false;
    window.open(parsed.toString(), '_blank', 'noopener,noreferrer');
    return true;
  } catch {
    return false;
  }
}

function estimateValueBytes(v: unknown): number {
  if (v === null || v === undefined) return 1;
  if (typeof v === 'string') return new TextEncoder().encode(v).length + 1;
  if (typeof v === 'number' || typeof v === 'boolean') return 8;
  if (v instanceof Timestamp || v instanceof Date) return 8;
  if (Array.isArray(v)) return v.reduce((sum, item) => sum + estimateValueBytes(item), 8);
  if (typeof v === 'object') {
    return Object.entries(v as Record<string, unknown>).reduce(
      (sum, [k, mv]) => sum + k.length + 4 + estimateValueBytes(mv),
      8,
    );
  }
  return 16;
}

export async function measureLiveStorageUsage(db: Firestore): Promise<StorageUsageReport> {
  const wsRef = doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  const stats: CollectionUsageStat[] = [];
  const failedCollections: Record<string, string> = {};
  let totalDocs = 0;
  let estimatedBytes = 0;

  try {
    const wsSnap = await retryWithBackoff(() => getDoc(wsRef), 2);
    if (wsSnap.exists()) {
      totalDocs += 1;
      estimatedBytes += estimateValueBytes(wsSnap.data());
    }
  } catch (err) {
    failedCollections.workspaces = formatStorageError(err);
  }

  for (const col of WORKSPACE_COLLECTIONS) {
    try {
      const snap = await retryWithBackoff(() => getDocs(collection(wsRef, col.key)), 2);
      let colBytes = 0;
      snap.forEach((d) => {
        colBytes += 64 + d.id.length + estimateValueBytes(d.data());
      });
      totalDocs += snap.size;
      estimatedBytes += colBytes;
      stats.push({ key: col.key, label: col.label, docCount: snap.size, estimatedBytes: colBytes });
    } catch (err) {
      failedCollections[col.key] = formatStorageError(err);
      stats.push({ key: col.key, label: col.label, docCount: 0, estimatedBytes: 0 });
    }
  }

  if (Object.keys(failedCollections).length >= WORKSPACE_COLLECTIONS.length + 1) {
    throw new Error(`Storage scan failed across all collections. ${summarizeStorageFailures(failedCollections)}`);
  }

  stats.sort((a, b) => b.estimatedBytes - a.estimatedBytes);
  return {
    totalDocs,
    estimatedBytes,
    sparkQuotaBytes: 1024 * 1024 * 1024,
    stats,
    measuredAt: new Date().toLocaleTimeString(),
    failedCollections,
  };
}

export async function initSecondaryFirestore(cfg: FirebaseWebConfig): Promise<Firestore> {
  if (!cfg.apiKey.trim() || !cfg.projectId.trim()) {
    throw new Error('Custom Firebase Project ID and API Key are required.');
  }
  const desiredDbId = cfg.databaseId.trim() || '(default)';
  const desiredBucket = cfg.storageBucket.trim() || `${cfg.projectId.trim()}.firebasestorage.app`;
  const desiredAuthDomain = (cfg.authDomain || `${cfg.projectId.trim()}.firebaseapp.com`).trim();
  const desiredKey = [
    cfg.apiKey.trim(),
    cfg.projectId.trim(),
    desiredAuthDomain,
    desiredBucket,
    cfg.messagingSenderId.trim(),
    cfg.appId.trim(),
    desiredDbId,
  ].join('|');

  if (secondaryInitMutex) {
    await secondaryInitMutex.catch(() => {});
  }

  const runInit = async (): Promise<Firestore> => {
    const existing = getApps().find((a) => a.name === SECONDARY_APP_NAME);
    if (existing && secondaryConfigCacheKey === desiredKey && secondaryDbCache) {
      return secondaryDbCache;
    }

    if (existing) {
      try {
        if (secondaryDbCache) {
          await terminate(secondaryDbCache);
        }
      } catch {
        // ignore terminate failure when switching secondary DB
      }
      try {
        await deleteApp(existing);
      } catch {
        // ignore teardown errors
      }
      secondaryDbCache = null;
      secondaryConfigCacheKey = '';
    }

    const app: FirebaseApp = initializeApp(
      {
        apiKey: cfg.apiKey.trim(),
        authDomain: desiredAuthDomain,
        projectId: cfg.projectId.trim(),
        storageBucket: desiredBucket,
        messagingSenderId: cfg.messagingSenderId.trim() || undefined,
        appId: cfg.appId.trim() || undefined,
      },
      SECONDARY_APP_NAME,
    );
    const db = desiredDbId !== '(default)' ? getFirestore(app, desiredDbId) : getFirestore(app);
    secondaryConfigCacheKey = desiredKey;
    secondaryDbCache = db;
    return db;
  };

  secondaryInitMutex = runInit();
  try {
    return await secondaryInitMutex;
  } finally {
    secondaryInitMutex = null;
  }
}

export async function testSecondaryFirebaseConnection(cfg: FirebaseWebConfig): Promise<string> {
  const targetDb = await initSecondaryFirestore(cfg);
  const primaryUser = (() => {
    try {
      return getAuth().currentUser;
    } catch {
      return null;
    }
  })();
  const secondaryUser = (() => {
    try {
      return getAuth(targetDb.app).currentUser;
    } catch {
      return null;
    }
  })();
  try {
    const wsSnap = await retryWithBackoff(
      () => getDoc(doc(targetDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID)),
      2,
    );
    const dbLabel = cfg.databaseId.trim() || '(default)';
    const authNote = secondaryUser?.email
      ? ` (auth: ${secondaryUser.email})`
      : primaryUser?.email
        ? ' (secondary FirebaseAuth unsigned; ensure target Firestore rules allow writes or sign in)'
        : ' (no FirebaseAuth session active)';
    return wsSnap.exists()
      ? `Connected to ${cfg.projectId.trim()} (${dbLabel}) - existing GVPL workspace found${authNote}.`
      : `Connected to ${cfg.projectId.trim()} (${dbLabel}) - ready for Auto Data Transfer${authNote}.`;
  } catch (err) {
    const formatted = formatStorageError(err);
    if (formatted.startsWith('PERMISSION_DENIED') || formatted.startsWith('UNAUTHENTICATED')) {
      const identityNote = primaryUser?.email && !secondaryUser
        ? ` Primary user (${primaryUser.email}) is signed in, but secondary FirebaseApp '${SECONDARY_APP_NAME}' has no FirebaseAuth session.`
        : '';
      throw new Error(
        `Secondary project '${cfg.projectId.trim()}' rejected the connection: ${formatted}.${identityNote} Ensure matching Firebase Auth sign-in or Firestore security rules on the secondary project.`,
      );
    }
    throw new Error(formatted);
  }
}

export async function transferAllWorkspaceData(
  sourceDb: Firestore,
  targetCfg: FirebaseWebConfig,
  onProgress: (p: StorageTransferProgress) => void,
): Promise<number> {
  const targetDb = await initSecondaryFirestore(targetCfg);
  const srcWs = doc(sourceDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  const dstWs = doc(targetDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  let copiedDocs = 0;
  const failedCollections: Record<string, string> = {};

  const allTransferCollections = [...WORKSPACE_COLLECTIONS, ...OPTIONAL_RESTORE_COLLECTIONS];
  const totalCollectionsCount = allTransferCollections.length;

  onProgress({
    running: true,
    phase: 'Copying workspace root metadata...',
    collectionIndex: 0,
    totalCollections: totalCollectionsCount,
    copiedDocs: 0,
  });

  try {
    const wsSnap = await retryWithBackoff(() => getDoc(srcWs));
    if (wsSnap.exists()) {
      const wsData = wsSnap.data() as Record<string, unknown>;
      await retryWithBackoff(() =>
        setDoc(
          dstWs,
          wsData.updatedAt ? wsData : { ...wsData, updatedAt: serverTimestamp() },
          { merge: true },
        ),
      );
      copiedDocs += 1;
    }
  } catch (err) {
    failedCollections.workspaces = formatStorageError(err);
  }

  for (let i = 0; i < totalCollectionsCount; i++) {
    const col = allTransferCollections[i];
    onProgress({
      running: true,
      phase: `Transferring ${col.label} (${i + 1}/${totalCollectionsCount})...`,
      collectionIndex: i + 1,
      totalCollections: totalCollectionsCount,
      copiedDocs,
      failedCollections: { ...failedCollections },
    });
    try {
      const snap = await retryWithBackoff(() => getDocs(collection(srcWs, col.key)));
      let existingAppendOnlyIds: Set<string> | null = null;
      if (APPEND_ONLY_COLLECTIONS.has(col.key)) {
        try {
          const dstSnap = await retryWithBackoff(() => getDocs(collection(dstWs, col.key)), 2);
          existingAppendOnlyIds = new Set(dstSnap.docs.map((d) => d.id));
        } catch {
          existingAppendOnlyIds = new Set();
        }
      }
      const docs = existingAppendOnlyIds
        ? snap.docs.filter((d) => !existingAppendOnlyIds!.has(d.id))
        : snap.docs;

      for (let offset = 0; offset < docs.length; offset += 350) {
        const chunk = docs.slice(offset, offset + 350);
        await retryWithBackoff(async () => {
          const batch = writeBatch(targetDb);
          for (const d of chunk) {
            const raw = d.data() as Record<string, unknown>;
            const payload = raw.updatedAt ? raw : { ...raw, updatedAt: serverTimestamp() };
            if (APPEND_ONLY_COLLECTIONS.has(col.key)) {
              batch.set(doc(dstWs, col.key, d.id), payload);
            } else {
              batch.set(doc(dstWs, col.key, d.id), payload, { merge: true });
            }
          }
          await batch.commit();
        });
        copiedDocs += chunk.length;
      }
    } catch (err) {
      failedCollections[col.key] = formatStorageError(err);
      onProgress({
        running: true,
        phase: `Failed on ${col.label}: ${formatStorageError(err)}`,
        collectionIndex: i + 1,
        totalCollections: totalCollectionsCount,
        copiedDocs,
        error: summarizeStorageFailures(failedCollections),
        failedCollections: { ...failedCollections },
      });
    }
  }

  if (Object.keys(failedCollections).length > 0) {
    const failureMsg = `Transfer incomplete (${copiedDocs} docs copied). ${summarizeStorageFailures(failedCollections)}`;
    onProgress({
      running: false,
      phase: `Transfer failed on ${Object.keys(failedCollections).length} collection(s)`,
      collectionIndex: totalCollectionsCount,
      totalCollections: totalCollectionsCount,
      copiedDocs,
      error: failureMsg,
      failedCollections: { ...failedCollections },
    });
    throw new Error(failureMsg);
  }

  const summary = `Transferred ${copiedDocs} documents to ${targetCfg.projectId.trim()} (${new Date().toLocaleString()}).`;
  saveLastTransferSummary(summary);
  onProgress({
    running: false,
    phase: 'Transfer complete',
    collectionIndex: totalCollectionsCount,
    totalCollections: totalCollectionsCount,
    copiedDocs,
    summary,
  });
  return copiedDocs;
}

function serializeFirestoreValue(v: unknown): unknown {
  if (v === null || v === undefined) return null;
  if (v instanceof Timestamp) {
    return { __ts_sec: v.seconds, __ts_nano: v.nanoseconds };
  }
  if (v instanceof Date) {
    return { __ts_sec: Math.floor(v.getTime() / 1000), __ts_nano: (v.getTime() % 1000) * 1_000_000 };
  }
  if (Array.isArray(v)) return v.map(serializeFirestoreValue);
  if (typeof v === 'object') {
    const out: Record<string, unknown> = {};
    for (const [k, val] of Object.entries(v as Record<string, unknown>)) {
      out[k] = serializeFirestoreValue(val);
    }
    return out;
  }
  return v;
}

function deserializeFirestoreValue(v: unknown): unknown {
  if (v === null || v === undefined) return null;
  if (Array.isArray(v)) return v.map(deserializeFirestoreValue);
  if (typeof v === 'object') {
    const rec = v as Record<string, unknown>;
    if (typeof rec.__ts_sec === 'number') {
      return new Timestamp(rec.__ts_sec, typeof rec.__ts_nano === 'number' ? rec.__ts_nano : 0);
    }
    const out: Record<string, unknown> = {};
    for (const [k, val] of Object.entries(rec)) {
      out[k] = deserializeFirestoreValue(val);
    }
    return out;
  }
  return v;
}

export async function exportCompleteWorkspaceJson(db: Firestore, profile: StorageProfileMode): Promise<string> {
  const srcWs = doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  const collectionsOut: Record<string, Record<string, unknown>> = {};
  const failedCollections: Record<string, string> = {};
  let totalDocuments = 0;

  let workspaceMeta: unknown = null;
  try {
    const wsSnap = await retryWithBackoff(() => getDoc(srcWs));
    if (wsSnap.exists()) {
      workspaceMeta = serializeFirestoreValue(wsSnap.data());
    }
  } catch (err) {
    failedCollections.workspaces = formatStorageError(err);
  }

  const allExportCollections = [...WORKSPACE_COLLECTIONS, ...OPTIONAL_RESTORE_COLLECTIONS];
  for (const col of allExportCollections) {
    const colMap: Record<string, unknown> = {};
    try {
      const snap = await retryWithBackoff(() => getDocs(collection(srcWs, col.key)));
      snap.forEach((d) => {
        colMap[d.id] = serializeFirestoreValue(d.data());
        totalDocuments += 1;
      });
    } catch (err) {
      failedCollections[col.key] = formatStorageError(err);
    }
    collectionsOut[col.key] = colMap;
  }

  if (Object.keys(failedCollections).length > 0) {
    throw new Error(`Backup export aborted to prevent partial snapshot. ${summarizeStorageFailures(failedCollections)}`);
  }

  const payload = {
    app: 'GVPL Nexus ERP',
    schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
    workspaceId: ERP_CONSTANTS.WORKSPACE_ID,
    storageProfile: profile,
    exportedAt: new Date().toISOString(),
    totalDocuments,
    workspaceMeta,
    collections: collectionsOut,
  };
  saveLastJsonBackupTime(new Date().toLocaleString());
  return JSON.stringify(payload, null, 2);
}

export async function restoreCompleteWorkspaceJson(
  targetDb: Firestore,
  jsonText: string,
  onProgress: (p: StorageTransferProgress) => void,
): Promise<number> {
  const parsed = JSON.parse(jsonText) as {
    workspaceMeta?: Record<string, unknown>;
    collections?: Record<string, unknown>;
  };
  if (!parsed || typeof parsed.collections !== 'object' || !parsed.collections) {
    throw new Error('Invalid GVPL backup file: missing "collections" object.');
  }

  const dstWs = doc(targetDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  let restored = 0;
  const failedCollections: Record<string, string> = {};

  if (parsed.workspaceMeta) {
    try {
      const metaDoc = deserializeFirestoreValue(parsed.workspaceMeta) as Record<string, unknown>;
      await retryWithBackoff(() =>
        setDoc(
          dstWs,
          metaDoc.updatedAt ? metaDoc : { ...metaDoc, updatedAt: serverTimestamp() },
          { merge: true },
        ),
      );
      restored += 1;
    } catch (err) {
      failedCollections.workspaces = formatStorageError(err);
    }
  }

  const keys = [...WORKSPACE_COLLECTIONS, ...OPTIONAL_RESTORE_COLLECTIONS].filter(
    (c) => parsed.collections && Object.prototype.hasOwnProperty.call(parsed.collections, c.key),
  );
  for (let i = 0; i < keys.length; i++) {
    const col = keys[i];
    onProgress({
      running: true,
      phase: `Restoring ${col.label} (${i + 1}/${keys.length})...`,
      collectionIndex: i + 1,
      totalCollections: Math.max(1, keys.length),
      copiedDocs: restored,
      failedCollections: { ...failedCollections },
    });
    const entries = extractRestoreEntries(col.key, parsed.collections[col.key]);
    if (entries.length === 0) continue;

    try {
      let existingAppendOnlyIds: Set<string> | null = null;
      if (APPEND_ONLY_COLLECTIONS.has(col.key)) {
        try {
          const dstSnap = await retryWithBackoff(() => getDocs(collection(dstWs, col.key)), 2);
          existingAppendOnlyIds = new Set(dstSnap.docs.map((d) => d.id));
        } catch {
          existingAppendOnlyIds = new Set();
        }
      }
      const writeEntries = existingAppendOnlyIds
        ? entries.filter(([docId]) => !existingAppendOnlyIds!.has(docId))
        : entries;

      for (let offset = 0; offset < writeEntries.length; offset += 350) {
        const chunk = writeEntries.slice(offset, offset + 350);
        await retryWithBackoff(async () => {
          const batch = writeBatch(targetDb);
          for (const [docId, docData] of chunk) {
            const docPayload = deserializeFirestoreValue(docData) as Record<string, unknown>;
            const finalPayload = docPayload.updatedAt
              ? docPayload
              : { ...docPayload, updatedAt: serverTimestamp() };
            if (APPEND_ONLY_COLLECTIONS.has(col.key)) {
              batch.set(doc(dstWs, col.key, docId), finalPayload);
            } else {
              batch.set(doc(dstWs, col.key, docId), finalPayload, { merge: true });
            }
          }
          await batch.commit();
        });
        restored += chunk.length;
      }
    } catch (err) {
      failedCollections[col.key] = formatStorageError(err);
    }
  }

  if (Object.keys(failedCollections).length > 0) {
    const failureMsg = `Restore completed with ${Object.keys(failedCollections).length} failed collection(s) (${restored} docs restored). ${summarizeStorageFailures(failedCollections)}`;
    onProgress({
      running: false,
      phase: `Restore failed on ${Object.keys(failedCollections).length} collection(s)`,
      collectionIndex: keys.length,
      totalCollections: Math.max(1, keys.length),
      copiedDocs: restored,
      error: failureMsg,
      failedCollections: { ...failedCollections },
    });
    throw new Error(failureMsg);
  }

  onProgress({
    running: false,
    phase: 'Restore complete',
    collectionIndex: keys.length,
    totalCollections: Math.max(1, keys.length),
    copiedDocs: restored,
    summary: `Restored ${restored} documents from JSON backup.`,
  });
  return restored;
}
