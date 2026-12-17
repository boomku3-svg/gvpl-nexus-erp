import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowRightLeft,
  Bot,
  CheckCircle2,
  Cloud,
  Database,
  Download,
  ExternalLink,
  FileText,
  FolderOpen,
  HardDrive,
  RefreshCw,
  ShieldCheck,
  Trash2,
  Unplug,
  Upload,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { StatusBadge } from '../components/UiPrimitives';
import { ERP_CONSTANTS } from '../types/erp';
import type { FirebaseWebConfig } from '../lib/firebase';
import {
  deleteGvplDriveFile,
  fetchDriveQuotaAndUser,
  formatStorageBytes,
  listGvplDriveFiles,
  uploadFileToGoogleDrive,
  type DriveFileItem,
  type DriveQuotaInfo,
} from '../lib/googleDrive';
import {
  buildOfficialFirebaseUrls,
  exportCompleteWorkspaceJson,
  getActiveStorageProfile,
  getLastJsonBackupTime,
  getLastTransferSummary,
  getPrimarySnapshotConfig,
  getSavedBackupFirebaseConfig,
  measureLiveStorageUsage,
  openValidatedHttpsUrl,
  restoreCompleteWorkspaceJson,
  saveBackupFirebaseConfig,
  savePrimarySnapshotConfig,
  setActiveStorageProfile,
  testSecondaryFirebaseConnection,
  transferAllWorkspaceData,
  type StorageProfileMode,
  type StorageTransferProgress,
  type StorageUsageReport,
} from '../lib/storageTransfer';

export const StorageHubSection: React.FC = () => {
  const {
    activeDb,
    driveSession,
    driveLink,
    connectGoogleDrive,
    disconnectGoogleDrive,
    firebaseConfig,
    configureFirebase,
    isAdmin,
    notify,
    resolvedAiKey,
    resyncAll,
  } = useErp();

  const [profileMode, setProfileMode] = useState<StorageProfileMode>(() => getActiveStorageProfile());
  const [usage, setUsage] = useState<StorageUsageReport | null>(null);
  const [usageLoading, setUsageLoading] = useState(false);
  const [showPlansModal, setShowPlansModal] = useState(false);

  const [driveQuota, setDriveQuota] = useState<DriveQuotaInfo | null>(null);
  const [driveFiles, setDriveFiles] = useState<DriveFileItem[]>([]);
  const [driveFolderUrl, setDriveFolderUrl] = useState('');
  const [driveLoading, setDriveLoading] = useState(false);
  const [driveUploading, setDriveUploading] = useState(false);
  const [driveCategory, setDriveCategory] = useState('PDF_VAULT');
  const driveUploadInputRef = useRef<HTMLInputElement | null>(null);

  const [backupCfg, setBackupCfg] = useState<FirebaseWebConfig>(() => getSavedBackupFirebaseConfig());
  const [testStatus, setTestStatus] = useState<string>('');
  const [testing, setTesting] = useState(false);
  const [switching, setSwitching] = useState(false);
  const [progress, setProgress] = useState<StorageTransferProgress>({
    running: false,
    phase: '',
    collectionIndex: 0,
    totalCollections: 18,
    copiedDocs: 0,
  });
  const [lastTransfer, setLastTransfer] = useState<string>(() => getLastTransferSummary());
  const [lastBackup, setLastBackup] = useState<string>(() => getLastJsonBackupTime());
  const restoreInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (firebaseConfig && profileMode === 'PRIMARY') {
      savePrimarySnapshotConfig(firebaseConfig);
    }
  }, [firebaseConfig, profileMode]);

  const refreshUsage = async () => {
    if (!activeDb) return;
    setUsageLoading(true);
    try {
      const report = await measureLiveStorageUsage(activeDb);
      setUsage(report);
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Unable to scan storage usage', 'error');
    } finally {
      setUsageLoading(false);
    }
  };

  useEffect(() => {
    if (activeDb && !usage) {
      void refreshUsage();
    }
  }, [activeDb]);

  const loadDriveVault = async (token: string) => {
    setDriveLoading(true);
    try {
      const [quotaInfo, listInfo] = await Promise.all([
        fetchDriveQuotaAndUser(token),
        listGvplDriveFiles(token),
      ]);
      setDriveQuota(quotaInfo);
      setDriveFolderUrl(listInfo.folderUrl);
      setDriveFiles(listInfo.files);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to fetch Google Drive quota/files.';
      if (!msg.toLowerCase().includes('expired')) {
        notify(msg, 'error');
      }
    } finally {
      setDriveLoading(false);
    }
  };

  useEffect(() => {
    if (driveSession?.accessToken) {
      void loadDriveVault(driveSession.accessToken);
    } else {
      setDriveQuota(null);
      setDriveFiles([]);
      setDriveFolderUrl(driveLink?.folderUrl || '');
    }
  }, [driveSession?.accessToken, driveLink?.folderUrl]);

  const handleConnectDrive = async (forceConsent = false) => {
    setDriveLoading(true);
    try {
      const session = await connectGoogleDrive(forceConsent);
      await loadDriveVault(session.accessToken);
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Google Drive connection failed.', 'error');
    } finally {
      setDriveLoading(false);
    }
  };

  const handleDriveVaultUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setDriveUploading(true);
    try {
      const session = driveSession?.accessToken ? driveSession : await connectGoogleDrive();
      const uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
        categoryPrefix: driveCategory,
      });
      setDriveFiles((prev) => [uploaded, ...prev.filter((f) => f.id !== uploaded.id)]);
      notify(`Uploaded ${uploaded.name} (${formatStorageBytes(uploaded.sizeBytes)}) to Google Drive.`, 'success');
      await loadDriveVault(session.accessToken);
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Google Drive upload failed.', 'error');
    } finally {
      setDriveUploading(false);
    }
  };

  const handleDeleteDriveFile = async (file: DriveFileItem) => {
    if (!driveSession?.accessToken) return;
    if (!window.confirm(`Delete "${file.name}" from Google Drive GVPL_ERP_PDFs?`)) return;
    try {
      await deleteGvplDriveFile(driveSession.accessToken, file.id);
      setDriveFiles((prev) => prev.filter((f) => f.id !== file.id));
      notify(`Deleted ${file.name} from Google Drive.`, 'info');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Delete failed.', 'error');
    }
  };

  const activeProjectId = firebaseConfig?.projectId || ERP_CONSTANTS.DEFAULT_PROJECT_ID;
  const usageMb = usage ? usage.estimatedBytes / (1024 * 1024) : 0;
  const usagePct = usage ? Math.min(100, Math.max(1.5, (usage.estimatedBytes / usage.sparkQuotaBytes) * 100)) : 2;
  const backupReady = Boolean(backupCfg.projectId.trim() && backupCfg.apiKey.trim());

  const handleSaveAndTest = async () => {
    if (!isAdmin) {
      notify('Admin access is required to configure custom Firebase storage.', 'error');
      return;
    }
    const normalized: FirebaseWebConfig = {
      ...backupCfg,
      projectId: backupCfg.projectId.trim(),
      apiKey: backupCfg.apiKey.trim(),
      appId: backupCfg.appId.trim(),
      authDomain: (backupCfg.authDomain || `${backupCfg.projectId.trim()}.firebaseapp.com`).trim(),
      storageBucket: (backupCfg.storageBucket || `${backupCfg.projectId.trim()}.firebasestorage.app`).trim(),
      databaseId: backupCfg.databaseId.trim() || '(default)',
    };
    setBackupCfg(normalized);
    saveBackupFirebaseConfig(normalized);
    setTesting(true);
    setTestStatus(`Testing connection to ${normalized.projectId}...`);
    try {
      const msg = await testSecondaryFirebaseConnection(normalized);
      setTestStatus(msg);
      notify(msg, 'success');
    } catch (e) {
      const msg = `Connection failed: ${e instanceof Error ? e.message : 'Check credentials & Firestore rules'}`;
      setTestStatus(msg);
      notify(msg, 'error');
    } finally {
      setTesting(false);
    }
  };

  const handleAutoTransfer = async () => {
    if (!isAdmin || !activeDb) {
      notify('Admin access and active cloud connection required for Auto Data Transfer.', 'error');
      return;
    }
    if (!backupReady) {
      notify('Enter Custom Firebase Project ID and API Key first.', 'error');
      return;
    }
    saveBackupFirebaseConfig(backupCfg);
    try {
      const copied = await transferAllWorkspaceData(activeDb, backupCfg, setProgress);
      const summary = getLastTransferSummary();
      setLastTransfer(summary);
      notify(`Auto Data Transfer completed: ${copied} documents synced to ${backupCfg.projectId}.`, 'success');
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Data transfer failed';
      setProgress((prev) => ({ ...prev, running: false, phase: 'Transfer failed', error: msg }));
      notify(`Auto Data Transfer failed: ${msg}`, 'error');
    }
  };

  const handleSwitchProfile = async (target: StorageProfileMode) => {
    if (!isAdmin) {
      notify('Admin permission required to switch active cloud storage.', 'error');
      return;
    }
    setSwitching(true);
    try {
      if (target === 'CUSTOM_BACKUP') {
        if (!backupReady) {
          notify('Configure and test Custom Firebase credentials before switching.', 'error');
          return;
        }
        if (firebaseConfig && profileMode === 'PRIMARY') {
          savePrimarySnapshotConfig(firebaseConfig);
        }
        await testSecondaryFirebaseConnection(backupCfg);
        saveBackupFirebaseConfig(backupCfg);
        setActiveStorageProfile('CUSTOM_BACKUP');
        setProfileMode('CUSTOM_BACKUP');
        await configureFirebase({
          ...backupCfg,
          authDomain: (backupCfg.authDomain || `${backupCfg.projectId.trim()}.firebaseapp.com`).trim(),
          storageBucket: (backupCfg.storageBucket || `${backupCfg.projectId.trim()}.firebasestorage.app`).trim(),
          databaseId: backupCfg.databaseId.trim() || '(default)',
        });
        notify(`Switched active database to Custom Backup Firebase (${backupCfg.projectId}). Gemini AI remains active.`, 'success');
      } else {
        const primarySnap = getPrimarySnapshotConfig();
        if (!primarySnap) {
          notify('Primary Firebase configuration snapshot not found. Use Reset Local Firebase Config if needed.', 'error');
          return;
        }
        setActiveStorageProfile('PRIMARY');
        setProfileMode('PRIMARY');
        await configureFirebase(primarySnap);
        notify(`Switched back to Primary GVPL Firebase (${primarySnap.projectId}). Gemini AI remains active.`, 'success');
      }
    } catch (e) {
      notify(`Storage switch blocked: ${e instanceof Error ? e.message : 'Target database unreachable'}`, 'error');
    } finally {
      setSwitching(false);
    }
  };

  const handleExportJson = async () => {
    if (!activeDb) {
      notify('Active Firestore connection required to export full JSON backup.', 'error');
      return;
    }
    try {
      const jsonText = await exportCompleteWorkspaceJson(activeDb, profileMode);
      const blob = new Blob([jsonText], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `GVPL_ERP_Full_Backup_${new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-')}.json`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      setLastBackup(getLastJsonBackupTime());
      notify('Exported full 18-collection GVPL ERP JSON backup.', 'success');
    } catch (e) {
      notify(`JSON export failed: ${e instanceof Error ? e.message : 'Unknown error'}`, 'error');
    }
  };

  const handleRestoreFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !activeDb || !isAdmin) return;
    try {
      const text = await file.text();
      const restored = await restoreCompleteWorkspaceJson(activeDb, text, setProgress);
      await resyncAll();
      await refreshUsage();
      notify(`Restored ${restored} documents into active cloud storage.`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Restore failed';
      setProgress((prev) => ({ ...prev, running: false, phase: 'Restore failed', error: msg }));
      notify(`JSON restore failed: ${msg}`, 'error');
    }
  };

  const urls = buildOfficialFirebaseUrls(activeProjectId);

  return (
    <div className="space-y-4">
      {/* 1. Unified Firebase + Gemini Cloud Hub */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Cloud className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Unified Firebase + Gemini Cloud Storage Hub
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
              Firebase Firestore and Gemini AI run merged side-by-side with live quota telemetry, storage upgrades, and instant failover.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <StatusBadge label={profileMode === 'PRIMARY' ? 'PRIMARY CLOUD' : 'CUSTOM BACKUP'} />
            <button
              type="button"
              onClick={() => void refreshUsage()}
              disabled={usageLoading}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${usageLoading ? 'animate-spin' : ''}`} />
              Scan Usage
            </button>
            <button
              type="button"
              onClick={() => setShowPlansModal(true)}
              data-testid="storage_open_plans_btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
            >
              <HardDrive className="w-3.5 h-3.5" />
              Storage Plans &amp; Purchase
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
          <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Active Firebase Project</div>
            <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1 truncate">{activeProjectId}</div>
            <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5 truncate">
              DB: {firebaseConfig?.databaseId || '(default)'}
            </div>
          </div>
          <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Merged Gemini AI Engine</div>
            <div className="font-semibold text-[var(--gvpl-text)] mt-1 flex items-center gap-1.5">
              <Bot className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
              {resolvedAiKey.model}
            </div>
            <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
              Source: {resolvedAiKey.source} (Kept active during storage switch)
            </div>
          </div>
          <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Live Storage Footprint</div>
            <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">
              {usage ? `${usage.totalDocs} docs • ${usageMb.toFixed(2)} MB` : 'Scanning...'}
            </div>
            <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
              Spark Free Quota: 1,024 MB ({usagePct.toFixed(2)}% used)
            </div>
          </div>
        </div>

        <div>
          <div className="w-full h-2.5 rounded-full bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] overflow-hidden">
            <div
              className={`h-full transition-all ${usagePct > 80 ? 'bg-rose-500' : 'bg-[var(--gvpl-accent)]'}`}
              style={{ width: `${usagePct}%` }}
            />
          </div>
          {usage && usage.stats.filter((s) => s.docCount > 0).length > 0 && (
            <div className="mt-2.5 grid grid-cols-2 md:grid-cols-4 gap-2 text-[11px]">
              {usage.stats
                .filter((s) => s.docCount > 0)
                .slice(0, 8)
                .map((s) => (
                  <div
                    key={s.key}
                    className="flex items-center justify-between px-2.5 py-1.5 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]"
                  >
                    <span className="truncate text-[var(--gvpl-text-sec)]">{s.label}</span>
                    <span className="font-mono font-semibold text-[var(--gvpl-text)] ml-2">
                      {s.docCount} ({(s.estimatedBytes / 1024).toFixed(1)}KB)
                    </span>
                  </div>
                ))}
            </div>
          )}
        </div>
      </div>

      {/* 1B. Google Drive (5 TB) PDF & Engineering Vault */}
      <div className="rounded-lg border border-emerald-500/40 bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <FolderOpen className="w-4 h-4 text-emerald-600" />
              Google Drive (5 TB) PDF &amp; Engineering Vault
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
              All heavy PDFs (GA Drawings, Vendor MTCs, Purchase Bills, Tax Invoices, NABL Certs, TPI Reports) save directly to your{' '}
              <span className="font-mono font-semibold">GVPL_ERP_PDFs</span> folder on Google Drive. Firestore stores only lightweight links so 1 GB stays free.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge
              label={
                driveSession
                  ? 'DRIVE CONNECTED'
                  : driveLink?.linked
                    ? 'LINK REMEMBERED'
                    : 'NOT CONNECTED'
              }
            />
            {driveSession ? (
              <>
                <button
                  type="button"
                  onClick={() => void loadDriveVault(driveSession.accessToken)}
                  disabled={driveLoading}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-emerald-500"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${driveLoading ? 'animate-spin' : ''}`} />
                  Refresh Drive
                </button>
                {driveFolderUrl && (
                  <button
                    type="button"
                    onClick={() => openValidatedHttpsUrl(driveFolderUrl)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-emerald-500/50 text-xs font-semibold text-emerald-700 dark:text-emerald-300"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    Open Folder
                  </button>
                )}
                <button
                  type="button"
                  onClick={disconnectGoogleDrive}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-rose-600"
                >
                  <Unplug className="w-3.5 h-3.5" />
                  Disconnect
                </button>
              </>
            ) : (
              <>
                {driveLink?.folderUrl && (
                  <button
                    type="button"
                    onClick={() => openValidatedHttpsUrl(driveLink.folderUrl)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-emerald-500/50 text-xs font-semibold text-emerald-700 dark:text-emerald-300"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    Open Linked Folder
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => void handleConnectDrive(false)}
                  disabled={driveLoading}
                  data-testid="storage_connect_drive_btn"
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-700 disabled:opacity-60"
                >
                  <Cloud className="w-3.5 h-3.5" />
                  {driveLoading
                    ? 'Connecting...'
                    : driveLink?.linked
                      ? `Reconnect Drive${driveLink.email ? ` (${driveLink.email})` : ''}`
                      : 'Connect Google Drive (5 TB)'}
                </button>
                {driveLink?.linked && (
                  <button
                    type="button"
                    onClick={disconnectGoogleDrive}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-rose-600"
                  >
                    <Unplug className="w-3.5 h-3.5" />
                    Unlink
                  </button>
                )}
              </>
            )}
          </div>
        </div>

        {driveQuota && (
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Drive Account</div>
              <div className="font-semibold text-[var(--gvpl-text)] mt-1 truncate">{driveQuota.email || driveQuota.displayName}</div>
              <div className="text-[11px] text-emerald-600 mt-0.5 font-semibold">Folder: GVPL_ERP_PDFs</div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Live Drive Storage Plan</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">
                {formatStorageBytes(driveQuota.usageBytes)} / {driveQuota.limitBytes > 0 ? formatStorageBytes(driveQuota.limitBytes) : 'Unlimited'}
              </div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
                {driveQuota.limitBytes > 0
                  ? `${((driveQuota.usageBytes / driveQuota.limitBytes) * 100).toFixed(2)}% used • In Drive: ${formatStorageBytes(driveQuota.usageInDriveBytes)}`
                  : 'Google Workspace / Unlimited Quota'}
              </div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">ERP PDFs Saved</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">{driveFiles.length} files</div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
                0 MB used in 1 GB Firestore for PDF files
              </div>
            </div>
          </div>
        )}

        <div className="flex flex-wrap items-center gap-2 p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-xs">
          <select
            value={driveCategory}
            onChange={(e) => setDriveCategory(e.target.value)}
            className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-semibold"
          >
            <option value="PDF_VAULT">General ERP PDF</option>
            <option value="GA_DRAWING">GA Drawing / WPS</option>
            <option value="VENDOR_MTC">Vendor MTC / Lab Report</option>
            <option value="PURCHASE_BILL">Purchase Bill / PO PDF</option>
            <option value="SALES_INVOICE">Sales Invoice / Challan</option>
            <option value="CALIBRATION_TPI">NABL Cal / TPI Certificate</option>
          </select>
          <button
            type="button"
            disabled={driveUploading}
            onClick={() => driveUploadInputRef.current?.click()}
            data-testid="storage_drive_upload_pdf_btn"
            className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95 disabled:opacity-50"
          >
            <Upload className="w-3.5 h-3.5" />
            {driveUploading ? 'Uploading to 5 TB Drive...' : 'Upload PDF / Image to Google Drive'}
          </button>
          <input
            ref={driveUploadInputRef}
            type="file"
            accept="application/pdf,image/*,.pdf"
            className="hidden"
            onChange={(e) => void handleDriveVaultUpload(e)}
          />
          <span className="text-[11px] text-[var(--gvpl-text-sec)]">
            Supports large PDFs (10 MB - 500 MB+) directly to your 5 TB Drive.
          </span>
        </div>

        {driveFiles.length > 0 && (
          <div className="rounded-md border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] max-h-60 overflow-y-auto">
            {driveFiles.map((file) => (
              <div key={file.id} className="flex items-center justify-between gap-2 px-3 py-2 text-xs hover:bg-[var(--gvpl-bg)]/60">
                <div className="flex items-center gap-2 min-w-0">
                  <FileText className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                  <div className="min-w-0">
                    <div className="font-semibold text-[var(--gvpl-text)] truncate">{file.name}</div>
                    <div className="text-[10px] font-mono text-[var(--gvpl-text-sec)]">
                      {formatStorageBytes(file.sizeBytes)} • {file.mimeType}
                    </div>
                  </div>
                </div>
                <div className="flex items-center gap-1.5 shrink-0">
                  <button
                    type="button"
                    onClick={() => openValidatedHttpsUrl(file.webViewLink)}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-border)] font-semibold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                  >
                    <ExternalLink className="w-3 h-3" /> Open
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleDeleteDriveFile(file)}
                    className="p-1.5 rounded text-rose-600 hover:bg-rose-500/10"
                    title="Delete from Google Drive"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* 2. Custom Firebase Storage API, Auto Data Transfer & Failover Switch */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Database className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Custom Storage API &amp; Auto Data Transfer
            </h3>
            <StatusBadge label={isAdmin ? 'ADMIN' : 'READ ONLY'} />
          </div>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Enter your own secondary Firebase project API credentials to automatically copy all 18 ERP collections and switch active storage directly from Settings.
          </p>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-xs">
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Project ID</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={backupCfg.projectId}
                onChange={(e) => setBackupCfg((c) => ({ ...c, projectId: e.target.value }))}
                placeholder="e.g. gvpl-erp-backup-prod"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Firebase API Key</span>
              <input
                type="password"
                disabled={!isAdmin}
                value={backupCfg.apiKey}
                onChange={(e) => setBackupCfg((c) => ({ ...c, apiKey: e.target.value }))}
                placeholder="AIzaSy..."
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Auth Domain</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={backupCfg.authDomain}
                onChange={(e) => setBackupCfg((c) => ({ ...c, authDomain: e.target.value }))}
                placeholder="project-id.firebaseapp.com"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Web App ID</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={backupCfg.appId}
                onChange={(e) => setBackupCfg((c) => ({ ...c, appId: e.target.value }))}
                placeholder="1:123456:web:abcdef"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Firestore Database ID</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={backupCfg.databaseId}
                onChange={(e) => setBackupCfg((c) => ({ ...c, databaseId: e.target.value }))}
                placeholder="(default)"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Storage Bucket (Optional)</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={backupCfg.storageBucket}
                onChange={(e) => setBackupCfg((c) => ({ ...c, storageBucket: e.target.value }))}
                placeholder="project.firebasestorage.app"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono text-xs"
              />
            </label>
          </div>

          {testStatus && (
            <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs text-[var(--gvpl-text)]">
              {testStatus}
            </div>
          )}

          {(progress.running || progress.summary || progress.error) && (
            <div className="p-3 rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-bg)] space-y-1.5 text-xs">
              <div className="font-semibold text-[var(--gvpl-text)]">
                {progress.error || progress.phase || progress.summary}
              </div>
              {progress.running && (
                <>
                  <div className="w-full h-2 rounded-full bg-[var(--gvpl-card)] overflow-hidden">
                    <div
                      className="h-full bg-[var(--gvpl-accent)] transition-all"
                      style={{ width: `${Math.round((progress.collectionIndex / Math.max(1, progress.totalCollections)) * 100)}%` }}
                    />
                  </div>
                  <div className="font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                    Copied {progress.copiedDocs} documents...
                  </div>
                </>
              )}
            </div>
          )}

          {lastTransfer && (
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              Last Transfer: <span className="font-mono text-[var(--gvpl-text)]">{lastTransfer}</span>
            </div>
          )}

          <div className="flex flex-wrap gap-2 pt-1">
            <button
              type="button"
              disabled={!isAdmin || testing || progress.running}
              onClick={() => void handleSaveAndTest()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-50"
            >
              <ShieldCheck className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
              {testing ? 'Testing...' : 'Save & Test API'}
            </button>
            <button
              type="button"
              disabled={!isAdmin || !backupReady || progress.running}
              onClick={() => void handleAutoTransfer()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50"
            >
              <ArrowRightLeft className="w-3.5 h-3.5" />
              {progress.running ? 'Transferring...' : 'Auto-Transfer All 18 Collections'}
            </button>
          </div>
        </div>

        {/* 3. Active Storage Failover Switch & Full JSON Backup/Restore */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
          <div className="space-y-2">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Active Storage Failover Switch (Zero Downtime)
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Keep Primary and Backup databases synchronized. If one hits quota or stops responding, switch active ERP storage immediately from Settings.
            </p>
            <div className="grid grid-cols-2 gap-2 pt-1">
              <button
                type="button"
                disabled={!isAdmin || switching || profileMode === 'PRIMARY'}
                onClick={() => void handleSwitchProfile('PRIMARY')}
                className={`px-3 py-2.5 rounded-md text-xs font-semibold border ${
                  profileMode === 'PRIMARY'
                    ? 'bg-emerald-600 text-white border-emerald-600'
                    : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
                }`}
              >
                {profileMode === 'PRIMARY' ? 'Primary Cloud Active' : 'Switch to Primary'}
              </button>
              <button
                type="button"
                disabled={!isAdmin || switching || !backupReady || profileMode === 'CUSTOM_BACKUP'}
                onClick={() => void handleSwitchProfile('CUSTOM_BACKUP')}
                className={`px-3 py-2.5 rounded-md text-xs font-semibold border ${
                  profileMode === 'CUSTOM_BACKUP'
                    ? 'bg-amber-600 text-white border-amber-600'
                    : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] disabled:opacity-50'
                }`}
              >
                {profileMode === 'CUSTOM_BACKUP' ? 'Custom Backup Active' : 'Switch to Backup'}
              </button>
            </div>
          </div>

          <div className="pt-4 border-t border-[var(--gvpl-border)] space-y-2.5">
            <h4 className="text-sm font-bold text-[var(--gvpl-text)]">
              Disaster Recovery: Full 18-Collection JSON Backup &amp; Restore
            </h4>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Download a portable JSON snapshot of every GVPL collection (Items, Accounts, PRCs, QC, Store, Purchase, Users, Permissions) or restore it into any active Firebase database.
            </p>
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              Last JSON Export: <span className="font-mono text-[var(--gvpl-text)]">{lastBackup}</span>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => void handleExportJson()}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
              >
                <Download className="w-3.5 h-3.5" />
                Export Full JSON Backup
              </button>
              <button
                type="button"
                disabled={!isAdmin || progress.running}
                onClick={() => restoreInputRef.current?.click()}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] text-xs font-semibold hover:opacity-90 disabled:opacity-50"
              >
                <Upload className="w-3.5 h-3.5" />
                Restore JSON Backup
              </button>
              <input
                ref={restoreInputRef}
                type="file"
                accept="application/json,.json"
                className="hidden"
                onChange={(e) => void handleRestoreFile(e)}
              />
            </div>
          </div>
        </div>
      </div>

      {/* Storage Plans & Purchase Modal */}
      {showPlansModal && (
        <div className="fixed inset-0 z-50 bg-black/50 flex items-center justify-center p-4">
          <div className="w-full max-w-3xl max-h-[90vh] overflow-y-auto rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4 shadow-xl">
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-base font-bold text-[var(--gvpl-text)]">
                  Firebase &amp; Gemini Storage Plans
                </h3>
                <p className="text-xs text-[var(--gvpl-text-sec)]">
                  Active Project: <span className="font-mono">{activeProjectId}</span> • Current Usage: {usage ? `${usage.totalDocs} docs (${usageMb.toFixed(2)} MB)` : 'Live'}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setShowPlansModal(false)}
                aria-label="Close storage plans modal"
                className="p-1.5 rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex flex-col justify-between space-y-3">
                <div className="space-y-1.5">
                  <StatusBadge label="SPARK FREE" />
                  <div className="text-sm font-bold text-[var(--gvpl-text)]">Spark Plan</div>
                  <div className="font-mono text-xs text-[var(--gvpl-accent)]">Rs. 0 / month</div>
                  <p className="text-xs text-[var(--gvpl-text-sec)]">
                    1 GiB Firestore storage, 50K reads/day, 20K writes/day, Google Auth &amp; starter Gemini AI Logic quota.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => openValidatedHttpsUrl(urls.BILLING)}
                  className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  View Spark Usage
                </button>
              </div>

              <div className="p-4 rounded-lg border-2 border-[var(--gvpl-accent)] bg-[var(--gvpl-bg)] flex flex-col justify-between space-y-3">
                <div className="space-y-1.5">
                  <StatusBadge label="RECOMMENDED" />
                  <div className="text-sm font-bold text-[var(--gvpl-text)]">Blaze Pay-As-You-Go</div>
                  <div className="font-mono text-xs text-[var(--gvpl-accent)]">~$0.18 / GiB / month</div>
                  <p className="text-xs text-[var(--gvpl-text-sec)]">
                    Auto-scaling Firestore &amp; Cloud Storage buckets (~$0.026/GB), no daily quota lockouts, high-volume Gemini AI Logic.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => openValidatedHttpsUrl(urls.BILLING)}
                  className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  Upgrade on Firebase Billing
                </button>
              </div>

              <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex flex-col justify-between space-y-3">
                <div className="space-y-1.5">
                  <StatusBadge label="FAILOVER READY" />
                  <div className="text-sm font-bold text-[var(--gvpl-text)]">Custom Backup Project</div>
                  <div className="font-mono text-xs text-[var(--gvpl-accent)]">Dedicated Cloud</div>
                  <p className="text-xs text-[var(--gvpl-text-sec)]">
                    Connect your own secondary Firebase project in Settings for 1-click Auto Data Transfer and failover continuity.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => openValidatedHttpsUrl(urls.GCP_BILLING)}
                  className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  Google Cloud Billing
                </button>
              </div>
            </div>

            <div className="pt-3 border-t border-[var(--gvpl-border)] flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => openValidatedHttpsUrl(urls.FIRESTORE)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                Firestore Database Console
              </button>
              <button
                type="button"
                onClick={() => openValidatedHttpsUrl(urls.STORAGE)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                Firebase Storage Buckets
              </button>
              <button
                type="button"
                onClick={() => openValidatedHttpsUrl(urls.AI_STUDIO)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                Gemini AI Studio Quota
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
