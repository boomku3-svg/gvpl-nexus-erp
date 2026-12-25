import { deleteApp, getApps, initializeApp } from 'firebase/app';
import {
  Timestamp,
  collection,
  doc,
  getDoc,
  getDocs,
  getFirestore,
  serverTimestamp,
  setDoc,
  writeBatch,
  type Firestore,
} from 'firebase/firestore';
import { ERP_CONSTANTS } from '../types/erp';
import type { FirebaseWebConfig } from './firebase';

export const WORKSPACE_COLLECTIONS: Array<{ key: string; label: string }> = [
  { key: 'company_info', label: 'Company Info' },
  { key: 'config_masters', label: 'Config Masters' },
  { key: 'employees', label: 'Employees' },
  { key: 'members', label: 'Cloud Members' },
  { key: 'parties', label: 'Accounts & Parties' },
  { key: 'items', label: 'Item Master' },
  { key: 'purchase_orders', label: 'Purchase Docs' },
  { key: 'store_transactions', label: 'Store Ledger' },
  { key: 'prcs', label: 'Production PRCs' },
  { key: 'process_logs', label: 'Stage Process Logs' },
  { key: 'outsource_challans', label: 'Outsource Challans' },
  { key: 'qc_records', label: 'QC & NDT Reports' },
  { key: 'sales_docs', label: 'Sales Docs' },
  { key: 'dispatches', label: 'Packing & Dispatch' },
  { key: 'shift_attendance', label: 'Shift Attendance' },
  { key: 'machine_downtime', label: 'Machine Downtime' },
  { key: 'audit_logs', label: 'Audit Logs' },
  { key: 'team_messages', label: 'Team Messages' },
  { key: 'finance_vouchers', label: 'Finance Vouchers' },
  { key: 'valve_serials', label: 'Valve Serials' },
  { key: 'bom_definitions', label: 'BOM Definitions' },
  { key: 'capa_records', label: 'CAPA Records' },
  { key: 'vendor_rates', label: 'Vendor Rates' },
  { key: 'factory_expenses', label: 'Factory Expenses' },
  { key: 'payroll_records', label: 'Payroll Records' },
  { key: 'gate_and_audit_records', label: 'Gate & Stock Audits' },
  { key: 'tooling_assets', label: 'Tooling & Dies' },
  { key: 'qa_compliance_records', label: 'QA Compliance' },
  { key: 'crm_and_service_records', label: 'CRM & Warranty' },
  { key: 'banking_compliance_records', label: 'Banking & TDS' },
  { key: 'ibr_mtcs', label: 'IBR MTC Vault' },
  { key: 'ibr_logs', label: 'IBR Usage Logs' },
  { key: 'ibr_moves', label: 'IBR Custody Moves' },
  { key: 'ibr_orders', label: 'IBR Manual Orders' },
  { key: 'ai_learning_memory', label: 'AI Learning Memory' },
  { key: 'ai_config', label: 'AI & Workspace Config' },
];

export type StorageProfileMode = 'PRIMARY' | 'CUSTOM_BACKUP';

export interface CollectionUsageStat {
  key: string;
  label: string;
  docCount: number;
  estimatedBytes: number;
}

export interface StorageUsageReport {
  totalDocs: number;
  estimatedBytes: number;
  sparkQuotaBytes: number;
  stats: CollectionUsageStat[];
  measuredAt: string;
}

export interface StorageTransferProgress {
  running: boolean;
  phase: string;
  collectionIndex: number;
  totalCollections: number;
  copiedDocs: number;
  summary?: string;
  error?: string;
}

const BACKUP_CONFIG_KEY = 'gvpl_backup_firebase_config_v1';
const PRIMARY_SNAPSHOT_KEY = 'gvpl_primary_firebase_snapshot_v1';
const ACTIVE_PROFILE_KEY = 'gvpl_active_storage_profile_v1';
const LAST_TRANSFER_KEY = 'gvpl_last_storage_transfer_v1';
const LAST_BACKUP_KEY = 'gvpl_last_json_backup_v1';
const SECONDARY_APP_NAME = 'gvpl-secondary-storage';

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

export function buildOfficialFirebaseUrls(projectId: string): Record<string, string> {
  const safeId = (projectId || ERP_CONSTANTS.DEFAULT_PROJECT_ID)
    .trim()
    .replace(/[^a-zA-Z0-9-]/g, '') || ERP_CONSTANTS.DEFAULT_PROJECT_ID;
  return {
    BILLING: `https://console.firebase.google.com/project/${safeId}/usage/details`,
    FIRESTORE: `https://console.firebase.google.com/project/${safeId}/firestore`,
    STORAGE: `https://console.firebase.google.com/project/${safeId}/storage`,
    GCP_BILLING: `https://console.cloud.google.com/billing?project=${safeId}`,
    AI_STUDIO: 'https://aistudio.google.com/app/apikey',
  };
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
  let totalDocs = 0;
  let estimatedBytes = 0;

  try {
    const wsSnap = await getDoc(wsRef);
    if (wsSnap.exists()) {
      totalDocs += 1;
      estimatedBytes += estimateValueBytes(wsSnap.data());
    }
  } catch {
    // ignore workspace meta read issue
  }

  for (const col of WORKSPACE_COLLECTIONS) {
    try {
      const snap = await getDocs(collection(wsRef, col.key));
      let colBytes = 0;
      snap.forEach((d) => {
        colBytes += 64 + d.id.length + estimateValueBytes(d.data());
      });
      totalDocs += snap.size;
      estimatedBytes += colBytes;
      stats.push({ key: col.key, label: col.label, docCount: snap.size, estimatedBytes: colBytes });
    } catch {
      stats.push({ key: col.key, label: col.label, docCount: 0, estimatedBytes: 0 });
    }
  }

  stats.sort((a, b) => b.estimatedBytes - a.estimatedBytes);
  return {
    totalDocs,
    estimatedBytes,
    sparkQuotaBytes: 1024 * 1024 * 1024,
    stats,
    measuredAt: new Date().toLocaleTimeString(),
  };
}

export async function initSecondaryFirestore(cfg: FirebaseWebConfig): Promise<Firestore> {
  if (!cfg.apiKey.trim() || !cfg.projectId.trim()) {
    throw new Error('Custom Firebase Project ID and API Key are required.');
  }
  const existing = getApps().find((a) => a.name === SECONDARY_APP_NAME);
  if (existing) {
    try {
      await deleteApp(existing);
    } catch {
      // ignore teardown errors
    }
  }
  const app = initializeApp(
    {
      apiKey: cfg.apiKey.trim(),
      authDomain: (cfg.authDomain || `${cfg.projectId.trim()}.firebaseapp.com`).trim(),
      projectId: cfg.projectId.trim(),
      storageBucket: cfg.storageBucket.trim() || `${cfg.projectId.trim()}.firebasestorage.app`,
      messagingSenderId: cfg.messagingSenderId.trim() || undefined,
      appId: cfg.appId.trim() || undefined,
    },
    SECONDARY_APP_NAME,
  );
  const dbId = cfg.databaseId.trim();
  return dbId && dbId !== '(default)' ? getFirestore(app, dbId) : getFirestore(app);
}

export async function testSecondaryFirebaseConnection(cfg: FirebaseWebConfig): Promise<string> {
  const targetDb = await initSecondaryFirestore(cfg);
  const wsSnap = await getDoc(doc(targetDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID));
  const dbLabel = cfg.databaseId.trim() || '(default)';
  return wsSnap.exists()
    ? `Connected to ${cfg.projectId.trim()} (${dbLabel}) - existing GVPL workspace found.`
    : `Connected to ${cfg.projectId.trim()} (${dbLabel}) - ready for Auto Data Transfer.`;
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

  onProgress({
    running: true,
    phase: 'Copying workspace root metadata...',
    collectionIndex: 0,
    totalCollections: WORKSPACE_COLLECTIONS.length,
    copiedDocs: 0,
  });

  const wsSnap = await getDoc(srcWs);
  if (wsSnap.exists()) {
    const wsData = wsSnap.data() as Record<string, unknown>;
    await setDoc(
      dstWs,
      wsData.updatedAt ? wsData : { ...wsData, updatedAt: serverTimestamp() },
      { merge: true },
    );
    copiedDocs += 1;
  }

  for (let i = 0; i < WORKSPACE_COLLECTIONS.length; i++) {
    const col = WORKSPACE_COLLECTIONS[i];
    onProgress({
      running: true,
      phase: `Transferring ${col.label} (${i + 1}/${WORKSPACE_COLLECTIONS.length})...`,
      collectionIndex: i + 1,
      totalCollections: WORKSPACE_COLLECTIONS.length,
      copiedDocs,
    });
    const snap = await getDocs(collection(srcWs, col.key));
    const docs = snap.docs;
    for (let offset = 0; offset < docs.length; offset += 350) {
      const chunk = docs.slice(offset, offset + 350);
      const batch = writeBatch(targetDb);
      for (const d of chunk) {
        const raw = d.data() as Record<string, unknown>;
        batch.set(
          doc(dstWs, col.key, d.id),
          raw.updatedAt ? raw : { ...raw, updatedAt: serverTimestamp() },
          { merge: true },
        );
      }
      await batch.commit();
      copiedDocs += chunk.length;
    }
  }

  const summary = `Transferred ${copiedDocs} documents to ${targetCfg.projectId.trim()} (${new Date().toLocaleString()}).`;
  saveLastTransferSummary(summary);
  onProgress({
    running: false,
    phase: 'Transfer complete',
    collectionIndex: WORKSPACE_COLLECTIONS.length,
    totalCollections: WORKSPACE_COLLECTIONS.length,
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
  let totalDocuments = 0;

  let workspaceMeta: unknown = null;
  try {
    const wsSnap = await getDoc(srcWs);
    if (wsSnap.exists()) {
      workspaceMeta = serializeFirestoreValue(wsSnap.data());
    }
  } catch {
    // ignore
  }

  for (const col of WORKSPACE_COLLECTIONS) {
    const colMap: Record<string, unknown> = {};
    try {
      const snap = await getDocs(collection(srcWs, col.key));
      snap.forEach((d) => {
        colMap[d.id] = serializeFirestoreValue(d.data());
        totalDocuments += 1;
      });
    } catch {
      // keep empty collection entry
    }
    collectionsOut[col.key] = colMap;
  }

  const payload = {
    app: 'GVPL Nexus ERP',
    schemaVersion: 2,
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
    collections?: Record<string, Record<string, Record<string, unknown>>>;
  };
  if (!parsed || typeof parsed.collections !== 'object' || !parsed.collections) {
    throw new Error('Invalid GVPL backup file: missing "collections" object.');
  }

  const dstWs = doc(targetDb, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  let restored = 0;

  if (parsed.workspaceMeta) {
    const metaDoc = deserializeFirestoreValue(parsed.workspaceMeta) as Record<string, unknown>;
    await setDoc(
      dstWs,
      metaDoc.updatedAt ? metaDoc : { ...metaDoc, updatedAt: serverTimestamp() },
      { merge: true },
    );
    restored += 1;
  }

  const keys = WORKSPACE_COLLECTIONS.filter((c) => parsed.collections && parsed.collections[c.key]);
  for (let i = 0; i < keys.length; i++) {
    const col = keys[i];
    onProgress({
      running: true,
      phase: `Restoring ${col.label} (${i + 1}/${keys.length})...`,
      collectionIndex: i + 1,
      totalCollections: Math.max(1, keys.length),
      copiedDocs: restored,
    });
    const entries = Object.entries(parsed.collections[col.key] || {});
    for (let offset = 0; offset < entries.length; offset += 350) {
      const chunk = entries.slice(offset, offset + 350);
      const batch = writeBatch(targetDb);
      for (const [docId, docData] of chunk) {
        const docPayload = deserializeFirestoreValue(docData) as Record<string, unknown>;
        batch.set(
          doc(dstWs, col.key, docId),
          docPayload.updatedAt ? docPayload : { ...docPayload, updatedAt: serverTimestamp() },
          { merge: true },
        );
      }
      await batch.commit();
      restored += chunk.length;
    }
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
