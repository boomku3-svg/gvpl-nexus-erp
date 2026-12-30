import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowRightLeft,
  Bot,
  CheckCircle2,
  Cloud,
  Copy,
  Database,
  Download,
  ExternalLink,
  Eye,
  EyeOff,
  FileText,
  FolderOpen,
  KeyRound,
  RefreshCw,
  ShieldCheck,
  Trash2,
  Unplug,
  Upload,
  X,
  HardDrive,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { StatusBadge } from '../components/UiPrimitives';
import { UniversalStorageManagerPanel } from '../components/UniversalStorageManagerPanel';
import { ERP_CONSTANTS } from '../types/erp';
import type { FirebaseWebConfig } from '../lib/firebase';
import {
  buildGvplAppsScriptTemplate,
  deleteCompanyDriveRelayFile,
  deleteGvplDriveFile,
  fetchDriveQuotaAndUser,
  formatStorageBytes,
  generateDriveRelaySecret,
  hasActiveDriveRelay,
  isValidDriveRelayUrl,
  listCompanyDriveRelayFiles,
  listGvplDriveFiles,
  pingCompanyDriveRelay,
  uploadFileToGoogleDrive,
  uploadFileViaCompanyDriveRelay,
  type DriveFileItem,
  type DriveQuotaInfo,
} from '../lib/googleDrive';
import {
  WORKSPACE_COLLECTIONS,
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
  summarizeStorageFailures,
  testSecondaryFirebaseConnection,
  transferAllWorkspaceData,
  type StorageProfileMode,
  type StorageTransferProgress,
  type StorageUsageReport,
} from '../lib/storageTransfer';
import { verifyBackupBundleIntegrity } from '../lib/appSettingsEngine';

export const StorageHubSection: React.FC = () => {
  const {
    activeDb,
    companyInfo,
    saveDriveRelayConfig,
    driveSession,
    driveLink,
    connectGoogleDrive,
    disconnectGoogleDrive,
    firebaseConfig,
    configureFirebase,
    isAdmin,
    confirmAction,
    notify,
    resolvedAiKey,
    resyncAll,
    universalStorageConfig,
    uploadFileToActiveStorage,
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

  const relayActive = hasActiveDriveRelay(companyInfo);
  const [relayOwnerEmailInput, setRelayOwnerEmailInput] = useState(companyInfo?.driveRelayOwnerEmail || '');
  const [relayUrlInput, setRelayUrlInput] = useState(companyInfo?.driveRelayUrl || '');
  const [relaySecretInput, setRelaySecretInput] = useState(
    () => companyInfo?.driveRelaySecret || generateDriveRelaySecret()
  );
  const [showRelaySecret, setShowRelaySecret] = useState(false);
  const [showRelayGuide, setShowRelayGuide] = useState(false);
  const [relayTesting, setRelayTesting] = useState(false);
  const [relayStatusMsg, setRelayStatusMsg] = useState('');
  const [relayOwnerResolved, setRelayOwnerResolved] = useState('');

  useEffect(() => {
    if (companyInfo) {
      setRelayOwnerEmailInput(companyInfo.driveRelayOwnerEmail || '');
      setRelayUrlInput(companyInfo.driveRelayUrl || '');
      if (companyInfo.driveRelaySecret) {
        setRelaySecretInput(companyInfo.driveRelaySecret);
      }
    }
  }, [companyInfo?.driveRelayUrl, companyInfo?.driveRelaySecret, companyInfo?.driveRelayOwnerEmail]);

  const [backupCfg, setBackupCfg] = useState<FirebaseWebConfig>(() => getSavedBackupFirebaseConfig());
  const [testStatus, setTestStatus] = useState<string>('');
  const [testing, setTesting] = useState(false);
  const [switching, setSwitching] = useState(false);
  const [progress, setProgress] = useState<StorageTransferProgress>({
    running: false,
    phase: '',
    collectionIndex: 0,
    totalCollections: WORKSPACE_COLLECTIONS.length,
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
      const failedCount = report.failedCollections ? Object.keys(report.failedCollections).length : 0;
      if (failedCount > 0) {
        notify(`Storage scan skipped ${failedCount} collection(s) due to read errors. Check permissions or network.`, 'error');
      }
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

  const loadRelayVault = async () => {
    if (!relayActive || !companyInfo?.driveRelayUrl || !companyInfo?.driveRelaySecret) return;
    setDriveLoading(true);
    try {
      const listInfo = await listCompanyDriveRelayFiles(companyInfo.driveRelayUrl, companyInfo.driveRelaySecret);
      setDriveFolderUrl(listInfo.folderUrl || '');
      setDriveFiles(listInfo.files);
      if (listInfo.ownerEmail) setRelayOwnerResolved(listInfo.ownerEmail);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to reach Company 5 TB Drive Relay.';
      setRelayStatusMsg(msg);
    } finally {
      setDriveLoading(false);
    }
  };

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
    if (relayActive) {
      void loadRelayVault();
    } else if (driveSession?.accessToken) {
      void loadDriveVault(driveSession.accessToken);
    } else {
      setDriveQuota(null);
      setDriveFiles([]);
      setDriveFolderUrl(driveLink?.folderUrl || '');
    }
  }, [relayActive, companyInfo?.driveRelayUrl, companyInfo?.driveRelaySecret, driveSession?.accessToken, driveLink?.folderUrl]);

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
      if (universalStorageConfig.activeFileProvider !== 'GOOGLE_DRIVE') {
        await uploadFileToActiveStorage(file, { categoryPrefix: driveCategory });
        return;
      }
      if (relayActive && companyInfo?.driveRelayUrl && companyInfo?.driveRelaySecret) {
        const uploaded = await uploadFileViaCompanyDriveRelay(
          companyInfo.driveRelayUrl,
          companyInfo.driveRelaySecret,
          file,
          { categoryPrefix: driveCategory }
        );
        setDriveFiles((prev) => [uploaded, ...prev.filter((f) => f.id !== uploaded.id)]);
        if (uploaded.folderUrl) setDriveFolderUrl(uploaded.folderUrl);
        notify(`Uploaded ${uploaded.name} (${formatStorageBytes(uploaded.sizeBytes)}) to Company 5 TB Drive.`, 'success');
        await loadRelayVault();
      } else {
        const session = driveSession?.accessToken ? driveSession : await connectGoogleDrive();
        const uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
          categoryPrefix: driveCategory,
        });
        setDriveFiles((prev) => [uploaded, ...prev.filter((f) => f.id !== uploaded.id)]);
        notify(`Uploaded ${uploaded.name} (${formatStorageBytes(uploaded.sizeBytes)}) to Google Drive.`, 'success');
        await loadDriveVault(session.accessToken);
      }
    } catch (err) {
      notify(err instanceof Error ? err.message : 'File upload failed.', 'error');
    } finally {
      setDriveUploading(false);
    }
  };

  const handleDeleteDriveFile = async (file: DriveFileItem) => {
    const ok = await confirmAction({
      title: 'Delete Drive File?',
      message: `Are you sure you want to delete "${file.name}" from Google Drive GVPL_ERP_PDFs?`,
      confirmLabel: 'Yes, Delete',
      cancelLabel: 'No, Cancel',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      if (relayActive && isAdmin && companyInfo?.driveRelayUrl && companyInfo?.driveRelaySecret) {
        await deleteCompanyDriveRelayFile(companyInfo.driveRelayUrl, companyInfo.driveRelaySecret, file.id);
        setDriveFiles((prev) => prev.filter((f) => f.id !== file.id));
        notify(`Removed ${file.name} from Company 5 TB Drive.`, 'info');
        return;
      }
      if (!driveSession?.accessToken) return;
      await deleteGvplDriveFile(driveSession.accessToken, file.id);
      setDriveFiles((prev) => prev.filter((f) => f.id !== file.id));
      notify(`Deleted ${file.name} from Google Drive.`, 'info');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Delete failed.', 'error');
    }
  };

  const handleCopyAppsScript = async () => {
    const cleanSecret = relaySecretInput.trim() || generateDriveRelaySecret();
    if (!relaySecretInput.trim()) setRelaySecretInput(cleanSecret);
    const scriptText = buildGvplAppsScriptTemplate(cleanSecret);
    try {
      await navigator.clipboard.writeText(scriptText);
      notify('Google Apps Script copied to clipboard with your Secret Key embedded.', 'success');
    } catch {
      setShowRelayGuide(true);
      notify('Expand the script preview below to copy manually.', 'info');
    }
  };

  const handleSaveAndTestRelay = async () => {
    if (!isAdmin) {
      notify('Only Workspace Admin can update Company 5 TB Drive Relay.', 'error');
      return;
    }
    const cleanUrl = relayUrlInput.trim();
    const cleanSecret = relaySecretInput.trim();
    if (!isValidDriveRelayUrl(cleanUrl)) {
      const msg = 'Relay URL must start with https://script.google.com/ or https://script.googleusercontent.com/.';
      setRelayStatusMsg(msg);
      notify(msg, 'error');
      return;
    }
    if (!cleanSecret) {
      const msg = 'Enter or generate a Secret Key before saving.';
      setRelayStatusMsg(msg);
      notify(msg, 'error');
      return;
    }
    setRelayTesting(true);
    setRelayStatusMsg('Testing connection to Company 5 TB Drive Relay...');
    try {
      const ping = await pingCompanyDriveRelay(cleanUrl, cleanSecret);
      const resolvedOwner = relayOwnerEmailInput.trim() || ping.ownerEmail || '';
      await saveDriveRelayConfig({
        driveRelayUrl: cleanUrl,
        driveRelaySecret: cleanSecret,
        driveRelayOwnerEmail: resolvedOwner,
      });
      setRelayOwnerEmailInput(resolvedOwner);
      setRelayOwnerResolved(ping.ownerEmail || resolvedOwner);
      setDriveFolderUrl(ping.folderUrl || '');
      const okMsg = `Verified and saved Company 5 TB Drive Relay (${ping.ownerEmail || resolvedOwner || 'GVPL_ERP_PDFs'}). All staff uploads now route here automatically.`;
      setRelayStatusMsg(okMsg);
      notify(okMsg, 'success');
      await loadRelayVault();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Drive Relay verification failed.';
      setRelayStatusMsg(msg);
      notify(msg, 'error');
    } finally {
      setRelayTesting(false);
    }
  };

  const handleClearRelay = async () => {
    if (!isAdmin) return;
    const ok = await confirmAction({
      title: 'Disable Drive Relay?',
      message: 'Are you sure you want to disable Company 5 TB Drive Relay for staff?',
      confirmLabel: 'Yes, Disable',
      cancelLabel: 'No, Cancel',
      tone: 'danger',
    });
    if (!ok) return;
    setRelayTesting(true);
    try {
      await saveDriveRelayConfig({ driveRelayUrl: '', driveRelaySecret: '', driveRelayOwnerEmail: '' });
      setRelayUrlInput('');
      setRelayOwnerEmailInput('');
      setRelayOwnerResolved('');
      setRelayStatusMsg('Company 5 TB Drive Relay cleared.');
      notify('Company 5 TB Drive Relay cleared.', 'info');
    } finally {
      setRelayTesting(false);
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
      notify('Exported full 36-collection GVPL ERP JSON backup.', 'success');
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
      const integrity = verifyBackupBundleIntegrity(text);
      if (!integrity.valid) {
        const reason = integrity.errors[0] || 'Backup file failed integrity verification.';
        setProgress((prev) => ({ ...prev, running: false, phase: 'Restore blocked', error: reason }));
        notify(`JSON restore blocked: ${reason}`, 'error');
        return;
      }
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
              className={`h-full transition-all ${usagePct > 80 || (usage?.failedCollections && Object.keys(usage.failedCollections).length > 0) ? 'bg-rose-500' : 'bg-[var(--gvpl-accent)]'}`}
              style={{ width: `${usagePct}%` }}
            />
          </div>
          {usage?.failedCollections && Object.keys(usage.failedCollections).length > 0 && (
            <div className="mt-2 p-2.5 rounded border border-amber-500/50 bg-amber-500/10 text-xs text-amber-800 dark:text-amber-300">
              Partial scan warning: {summarizeStorageFailures(usage.failedCollections)}
            </div>
          )}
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

      {/* 1A. Universal Multi-Storage & Private Server Manager */}
      <UniversalStorageManagerPanel />

      {/* 1B. Google Drive (5 TB) PDF & Engineering Vault */}
      <div className="rounded-lg border border-emerald-500/40 bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <FolderOpen className="w-4 h-4 text-emerald-600" />
              Google Drive (5 TB) PDF &amp; Engineering Vault
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
              All heavy PDFs and photos (GA Drawings, Vendor MTCs, Purchase Bills, Tax Invoices, NABL Certs, TPI Reports) save directly inside{' '}
              <span className="font-mono font-semibold">GVPL_ERP_PDFs</span> on Google Drive. Firestore stores only lightweight links.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge
              label={
                relayActive
                  ? 'COMPANY 5TB RELAY ACTIVE'
                  : driveSession
                    ? 'DRIVE CONNECTED'
                    : driveLink?.linked
                      ? 'LINK REMEMBERED'
                      : 'NOT CONNECTED'
              }
            />
            {relayActive ? (
              <>
                <button
                  type="button"
                  onClick={() => void loadRelayVault()}
                  disabled={driveLoading}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-emerald-500"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${driveLoading ? 'animate-spin' : ''}`} />
                  Refresh 5TB Vault
                </button>
                {driveFolderUrl && (
                  <button
                    type="button"
                    onClick={() => openValidatedHttpsUrl(driveFolderUrl)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-emerald-500/50 text-xs font-semibold text-emerald-700 dark:text-emerald-300"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    Open GVPL Folder
                  </button>
                )}
              </>
            ) : driveSession ? (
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
                {isAdmin && (
                  <button
                    type="button"
                    onClick={() => void handleConnectDrive(true)}
                    disabled={driveLoading}
                    data-testid="storage_switch_connected_drive_btn"
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-emerald-500 disabled:opacity-60"
                  >
                    Switch Account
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
                {isAdmin && (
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
                        ? `Reconnect Personal Drive${driveLink.email ? ` (${driveLink.email})` : ''}`
                        : 'Connect Personal Drive (Admin)'}
                  </button>
                )}
                {isAdmin && driveLink?.linked && (
                  <button
                    type="button"
                    onClick={() => void handleConnectDrive(true)}
                    disabled={driveLoading}
                    data-testid="storage_switch_drive_account_btn"
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-emerald-500 disabled:opacity-60"
                  >
                    Switch Account
                  </button>
                )}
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

        {relayActive && (
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
            <div className="p-3 rounded-md bg-emerald-500/10 border border-emerald-500/30">
              <div className="text-[10px] uppercase tracking-wider text-emerald-700 dark:text-emerald-300">Central Drive Owner</div>
              <div className="font-semibold text-[var(--gvpl-text)] mt-1 truncate">
                {companyInfo?.driveRelayOwnerEmail || relayOwnerResolved || 'Company 5 TB Drive'}
              </div>
              <div className="text-[11px] text-emerald-700 dark:text-emerald-300 mt-0.5 font-semibold">
                Zero OAuth login required for staff
              </div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Folder Organization</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">GVPL_ERP_PDFs</div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
                Auto-sorted subfolders + Link-viewable sharing
              </div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)]">Company Vault Files</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">{driveFiles.length} files</div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
                0 MB used in 1 GB Firestore for PDFs &amp; photos
              </div>
            </div>
          </div>
        )}

        {!relayActive && driveQuota && (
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

        {(relayActive || isAdmin || Boolean(driveSession)) && (
          <div className="flex flex-wrap items-center gap-2 p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-xs">
            <select
              value={driveCategory}
              onChange={(e) => setDriveCategory(e.target.value)}
              className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-semibold"
            >
              <option value="PDF_VAULT">General ERP PDF</option>
              <option value="GA_DRAWING">GA Drawing / WPS (Item_Master)</option>
              <option value="VENDOR_MTC">Vendor MTC / Lab Report (Quality_MTC)</option>
              <option value="PURCHASE_BILL">Purchase Bill / PO PDF (Purchase)</option>
              <option value="SALES_INVOICE">Sales Invoice / Challan (Sales)</option>
              <option value="PRODUCTION_PRC">PRC / Outsource (Production)</option>
              <option value="CALIBRATION_TPI">NABL Cal / TPI Certificate (Quality_MTC)</option>
            </select>
            <button
              type="button"
              disabled={driveUploading}
              onClick={() => driveUploadInputRef.current?.click()}
              data-testid="storage_drive_upload_pdf_btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95 disabled:opacity-50"
            >
              <Upload className="w-3.5 h-3.5" />
              {driveUploading
                ? 'Uploading to 5 TB Drive...'
                : relayActive
                  ? 'Upload PDF / Photo to Company 5 TB Drive'
                  : 'Upload PDF / Image to Google Drive'}
            </button>
            <input
              ref={driveUploadInputRef}
              type="file"
              accept="application/pdf,image/*,.pdf"
              className="hidden"
              onChange={(e) => void handleDriveVaultUpload(e)}
            />
            <span className="text-[11px] text-[var(--gvpl-text-sec)]">
              {relayActive
                ? 'Uploads directly to Company 5 TB Drive (max 20 MB per file via Relay).'
                : 'Supports large PDFs directly to Google Drive.'}
            </span>
          </div>
        )}

        {!relayActive && !isAdmin && (
          <div className="p-3 rounded-md border border-amber-500/40 bg-amber-500/10 text-xs text-amber-800 dark:text-amber-200">
            Company 5 TB Drive Relay is not configured yet. Ask your Workspace Administrator to set up the Central 5 TB Drive Relay here so all staff can upload without Google OAuth errors.
          </div>
        )}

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
                  {(!relayActive || isAdmin) && (
                    <button
                      type="button"
                      onClick={() => void handleDeleteDriveFile(file)}
                      className="p-1.5 rounded text-rose-600 hover:bg-rose-500/10"
                      title="Delete from Google Drive"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}

        {/* Admin-ONLY Central Company 5TB Drive Relay Configuration */}
        {isAdmin && (
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3 text-xs">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <h4 className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
                  <KeyRound className="w-3.5 h-3.5 text-emerald-600" />
                  Admin Setup: Company 5 TB Shared Drive Relay (For All Staff)
                </h4>
                <p className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">
                  Deploy this Google Apps Script once from your 5 TB Drive account so every employee uploads into your <span className="font-mono">GVPL_ERP_PDFs</span> folder with zero Error 403 or OAuth prompts.
                </p>
              </div>
              <StatusBadge label={relayActive ? 'CONFIGURED' : 'SETUP NEEDED'} />
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
              <label className="space-y-1">
                <span className="font-medium text-[var(--gvpl-text-sec)]">5 TB Drive Owner Email (Display Label)</span>
                <input
                  type="email"
                  value={relayOwnerEmailInput}
                  onChange={(e) => setRelayOwnerEmailInput(e.target.value)}
                  placeholder="boomku3@gmail.com"
                  data-testid="storage_relay_owner_input"
                  className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] text-xs"
                />
              </label>

              <label className="space-y-1">
                <span className="font-medium text-[var(--gvpl-text-sec)]">Relay Secret Key (Admin Only)</span>
                <div className="flex items-center gap-1.5">
                  <input
                    type={showRelaySecret ? 'text' : 'password'}
                    value={relaySecretInput}
                    onChange={(e) => setRelaySecretInput(e.target.value)}
                    placeholder="gvpl_relay_..."
                    data-testid="storage_relay_secret_input"
                    className="flex-1 px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono text-xs"
                  />
                  <button
                    type="button"
                    onClick={() => setShowRelaySecret((v) => !v)}
                    aria-label={showRelaySecret ? 'Hide relay secret' : 'Show relay secret'}
                    className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]"
                  >
                    {showRelaySecret ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      const next = generateDriveRelaySecret();
                      setRelaySecretInput(next);
                      notify('Generated a new Relay Secret Key. Copy the updated Apps Script and deploy.', 'info');
                    }}
                    className="px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    Generate
                  </button>
                </div>
              </label>

              <label className="space-y-1 md:col-span-2">
                <span className="font-medium text-[var(--gvpl-text-sec)]">Google Apps Script Web App URL (/exec)</span>
                <input
                  type="url"
                  value={relayUrlInput}
                  onChange={(e) => setRelayUrlInput(e.target.value)}
                  placeholder="https://script.google.com/macros/s/AKfycb.../exec"
                  data-testid="storage_relay_url_input"
                  className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono text-xs"
                />
              </label>
            </div>

            {relayStatusMsg && (
              <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs text-[var(--gvpl-text)]">
                {relayStatusMsg}
              </div>
            )}

            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => void handleCopyAppsScript()}
                data-testid="storage_copy_apps_script_btn"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-emerald-500/50 bg-[var(--gvpl-card)] font-semibold text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10"
              >
                <Copy className="w-3.5 h-3.5" />
                Copy Google Apps Script
              </button>
              <button
                type="button"
                onClick={() => setShowRelayGuide((v) => !v)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)]"
              >
                {showRelayGuide ? 'Hide Setup Guide & Script' : 'View 4-Step Setup Guide & Script'}
              </button>
              <button
                type="button"
                disabled={relayTesting}
                onClick={() => void handleSaveAndTestRelay()}
                data-testid="storage_save_test_relay_btn"
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-emerald-600 text-white font-semibold hover:bg-emerald-700 disabled:opacity-60"
              >
                <ShieldCheck className="w-3.5 h-3.5" />
                {relayTesting ? 'Testing & Saving...' : 'Save & Test 5 TB Relay'}
              </button>
              {relayActive && (
                <button
                  type="button"
                  disabled={relayTesting}
                  onClick={() => void handleClearRelay()}
                  className="px-3 py-1.5 rounded-md border border-rose-500/40 text-rose-600 font-semibold hover:bg-rose-500/10"
                >
                  Clear Relay
                </button>
              )}
            </div>

            {showRelayGuide && (
              <div className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2.5">
                <div className="font-bold text-[var(--gvpl-text)]">One-Time 2-Minute Setup (Admin Account Only):</div>
                <ol className="list-decimal list-inside space-y-1 text-[11px] text-[var(--gvpl-text-sec)]">
                  <li>
                    Sign in to <span className="font-mono font-semibold text-[var(--gvpl-text)]">https://script.google.com</span> using your 5 TB Google account (e.g. boomku3@gmail.com) and click <span className="font-semibold">New Project</span>.
                  </li>
                  <li>
                    Delete the starter code, click <span className="font-semibold">Copy Google Apps Script</span> above, paste it into <span className="font-mono">Code.gs</span>, and Save.
                  </li>
                  <li>
                    Click <span className="font-semibold">Deploy &rarr; New deployment &rarr; Web app</span>. Set <span className="font-semibold">Execute as: Me</span> and <span className="font-semibold">Who has access: Anyone</span>, then Authorize Drive access once.
                  </li>
                  <li>
                    Copy the generated Web App <span className="font-mono">/exec</span> URL, paste it in the field above, and click <span className="font-semibold">Save &amp; Test 5 TB Relay</span>.
                  </li>
                </ol>
                <pre className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono text-[10px] text-[var(--gvpl-text)] max-h-48 overflow-auto whitespace-pre-wrap">
                  {buildGvplAppsScriptTemplate(relaySecretInput)}
                </pre>
              </div>
            )}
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
            Enter your own secondary Firebase project API credentials to automatically copy all 36 ERP collections and switch active storage directly from Settings.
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

          {(progress.running ||
            progress.summary ||
            progress.error ||
            (progress.failedCollections && Object.keys(progress.failedCollections).length > 0)) && (
            <div
              className={`p-3 rounded border bg-[var(--gvpl-bg)] space-y-2 text-xs ${
                progress.error || (progress.failedCollections && Object.keys(progress.failedCollections).length > 0)
                  ? 'border-rose-500/60'
                  : 'border-[var(--gvpl-accent)]'
              }`}
            >
              <div
                className={`font-semibold ${
                  progress.error || (progress.failedCollections && Object.keys(progress.failedCollections).length > 0)
                    ? 'text-rose-600 dark:text-rose-400'
                    : 'text-[var(--gvpl-text)]'
                }`}
              >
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
              {progress.failedCollections && Object.keys(progress.failedCollections).length > 0 && (
                <div className="space-y-1 border-t border-[var(--gvpl-border)] pt-2">
                  <div className="text-[11px] font-semibold text-rose-600 dark:text-rose-400">
                    Per-Collection Failure Breakdown ({Object.keys(progress.failedCollections).length})
                  </div>
                  {Object.entries(progress.failedCollections)
                    .slice(0, 6)
                    .map(([colKey, errMsg]) => (
                      <div key={colKey} className="font-mono text-[11px] text-[var(--gvpl-text-sec)] truncate">
                        {colKey}: {errMsg}
                      </div>
                    ))}
                  {Object.keys(progress.failedCollections).length > 6 && (
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                      ...and {Object.keys(progress.failedCollections).length - 6} more failed collection(s)
                    </div>
                  )}
                </div>
              )}
              {!progress.running &&
                isAdmin &&
                backupReady &&
                (Boolean(progress.error) ||
                  (progress.failedCollections && Object.keys(progress.failedCollections).length > 0)) && (
                  <button
                    type="button"
                    onClick={() => void handleAutoTransfer()}
                    data-testid="storage_retry_transfer_btn"
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-rose-500/60 text-xs font-semibold text-rose-700 dark:text-rose-300 hover:bg-rose-500/10"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    Retry Transfer
                  </button>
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
              {progress.running ? 'Transferring...' : 'Auto-Transfer All 36 Collections'}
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
              Disaster Recovery: Full 36-Collection JSON Backup &amp; Restore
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
                    Connect your own secondary Firebase project in Settings for 1-click Auto Data Transfer and failover continuity across all 36 collections.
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
