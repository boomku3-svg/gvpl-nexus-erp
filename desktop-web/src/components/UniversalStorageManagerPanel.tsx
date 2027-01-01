import React, { useEffect, useRef, useState } from 'react';
import {
  Activity,
  ArrowRightLeft,
  CheckCircle2,
  Clock,
  Cloud,
  Copy,
  Database,
  Download,
  Eye,
  EyeOff,
  FolderTree,
  HardDrive,
  History,
  KeyRound,
  Lock,
  RefreshCw,
  RotateCcw,
  Server,
  ShieldAlert,
  ShieldCheck,
  Terminal,
  Trash2,
  Upload,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { InlineFormError, Modal, StatusBadge } from './UiPrimitives';
import { formatStorageBytes } from '../lib/googleDrive';
import { getSavedBackupFirebaseConfig } from '../lib/storageTransfer';
import {
  CANONICAL_ERP_TREE_FOLDERS,
  sanitizeRootFolder,
} from '../lib/storagePathBuilder';
import {
  buildSelfHostedGatewayStarterKit,
  type DatabaseProviderType,
  type DecryptedStorageBundle,
  type FileProviderType,
  type OtherCloudProtocol,
  type PrivateServerProtocol,
  type StorageConnectionProfile,
  type StorageProfileSecrets,
  type StorageSyncMode,
  type UniversalStorageAdminSecrets,
  type UniversalStoragePublicConfig,
} from '../lib/universalStorageEngine';

const DATABASE_PROVIDERS: Array<{ id: DatabaseProviderType; label: string; sub: string }> = [
  { id: 'FIREBASE_PRIMARY', label: 'Firebase Primary', sub: 'Default 1 GB Cloud' },
  { id: 'FIREBASE_CUSTOM', label: 'Custom Backup Firebase', sub: 'Secondary Project' },
  { id: 'PRIVATE_SERVER', label: 'Private Server', sub: 'Pi 5 / PC / NAS' },
  { id: 'OTHER_CLOUD', label: 'Other Cloud', sub: 'Supabase / Webhook' },
];

const FILE_PROVIDERS: Array<{ id: FileProviderType; label: string; sub: string }> = [
  { id: 'GOOGLE_DRIVE', label: 'Google Drive (5 TB)', sub: 'Default PDF Vault' },
  { id: 'PRIVATE_SERVER', label: 'Private Server', sub: 'WebDAV / S3 / REST / SFTP' },
  { id: 'OTHER_CLOUD', label: 'Other Cloud', sub: 'Supabase / Bucket' },
];

const PRIVATE_PROTOCOLS: Array<{ id: PrivateServerProtocol; label: string }> = [
  { id: 'REST_API', label: 'REST API / Custom Backend' },
  { id: 'WEBDAV', label: 'WebDAV / Nextcloud / OwnCloud' },
  { id: 'S3_COMPATIBLE', label: 'S3-Compatible (MinIO / R2 / AWS / B2)' },
  { id: 'SFTP_FTP_GATEWAY', label: 'LAN HTTP Gateway Bridge (SFTP/FTP/NAS)' },
];

const OTHER_PROTOCOLS: Array<{ id: OtherCloudProtocol; label: string }> = [
  { id: 'SUPABASE_REST', label: 'Supabase REST / Storage' },
  { id: 'WEBHOOK_EXTERNAL_DB', label: 'Generic Cloud Webhook / External DB' },
];

const SYNC_MODES: Array<{ id: StorageSyncMode; label: string }> = [
  { id: 'ACTIVE_PRIMARY', label: 'Active Primary' },
  { id: 'LIVE_MIRROR', label: 'Live Mirror / Backup' },
  { id: 'STANDBY', label: 'Standby' },
];

export const UniversalStorageManagerPanel: React.FC = () => {
  const {
    isAdmin,
    notify,
    universalStorageConfig,
    universalStorageSecrets,
    storageConnectionResults,
    testingStorageProfileId,
    switchingStorageProvider,
    storageLastDiagnostic,
    liveMirrorStatus,
    universalTransferProgress,
    offlineQueueItems,
    offlineQueueSyncing,
    migrationCheckpoint,
    migrationIntegrityReport,
    storageActivityFeed,
    clearStorageDiagnostic,
    retryLastStorageOperation,
    saveUniversalStorageSettings,
    testUniversalStorageConnection,
    activateDatabaseProvider,
    activateFileProvider,
    runTwoWayStorageSync,
    discardMigrationCheckpoint,
    confirmMigrationIntegritySafetyLock,
    flushOfflineStorageQueue,
    exportEncryptedStorageConfig,
    previewEncryptedStorageConfig,
    applyImportedStorageConfigBundle,
  } = useErp();

  const [draftConfig, setDraftConfig] = useState<UniversalStoragePublicConfig>(universalStorageConfig);
  const [draftSecrets, setDraftSecrets] = useState<UniversalStorageAdminSecrets>(universalStorageSecrets);
  const [allowlistText, setAllowlistText] = useState(universalStorageConfig.lanAllowlistHosts.join(', '));

  const [activeTab, setActiveTab] = useState<'DATABASE' | 'FILES'>('DATABASE');
  const [editingTarget, setEditingTarget] = useState<'PRIVATE_SERVER' | 'OTHER_CLOUD'>('PRIVATE_SERVER');
  const [showTokenSecret, setShowTokenSecret] = useState(false);
  const [showS3Secret, setShowS3Secret] = useState(false);
  const [showTreePreview, setShowTreePreview] = useState(false);
  const [showStarterKit, setShowStarterKit] = useState(false);
  const [showIntegrityDetails, setShowIntegrityDetails] = useState(false);
  const [expandActivityLog, setExpandActivityLog] = useState(false);
  const [saving, setSaving] = useState(false);

  // Encrypted Vault Export / Import state
  const importFileInputRef = useRef<HTMLInputElement | null>(null);
  const [exportModalOpen, setExportModalOpen] = useState(false);
  const [exportPassphrase, setExportPassphrase] = useState('');
  const [exportConfirmPassphrase, setExportConfirmPassphrase] = useState('');
  const [exportError, setExportError] = useState<string | null>(null);
  const [exportingVault, setExportingVault] = useState(false);

  const [pendingImportJson, setPendingImportJson] = useState<string | null>(null);
  const [pendingImportFileName, setPendingImportFileName] = useState('');
  const [importPassphrase, setImportPassphrase] = useState('');
  const [importError, setImportError] = useState<string | null>(null);
  const [decryptingVault, setDecryptingVault] = useState(false);
  const [previewedBundle, setPreviewedBundle] = useState<DecryptedStorageBundle | null>(null);
  const [applyingImport, setApplyingImport] = useState(false);

  const hasDirtyConfigRef = useRef(false);
  const hasDirtySecretsRef = useRef(false);

  useEffect(() => {
    if (!hasDirtyConfigRef.current) {
      setDraftConfig(universalStorageConfig);
      setAllowlistText(universalStorageConfig.lanAllowlistHosts.join(', '));
    }
  }, [universalStorageConfig]);

  useEffect(() => {
    if (!hasDirtySecretsRef.current) {
      setDraftSecrets(universalStorageSecrets);
    }
  }, [universalStorageSecrets]);

  const isDbTab = activeTab === 'DATABASE';
  const isOtherCloud = editingTarget === 'OTHER_CLOUD';

  const currentProfile: StorageConnectionProfile = isDbTab
    ? isOtherCloud
      ? draftConfig.otherCloudDatabaseProfile
      : draftConfig.privateDatabaseProfile
    : isOtherCloud
      ? draftConfig.otherCloudFilesProfile
      : draftConfig.privateFilesProfile;

  const currentSecrets: StorageProfileSecrets = isDbTab
    ? isOtherCloud
      ? draftSecrets.otherCloudDatabaseSecrets
      : draftSecrets.privateDatabaseSecrets
    : isOtherCloud
      ? draftSecrets.otherCloudFilesSecrets
      : draftSecrets.privateFilesSecrets;

  const updateCurrentProfile = (updater: (p: StorageConnectionProfile) => StorageConnectionProfile) => {
    hasDirtyConfigRef.current = true;
    setDraftConfig((prev) => {
      if (isDbTab && !isOtherCloud) {
        return { ...prev, privateDatabaseProfile: updater(prev.privateDatabaseProfile) };
      }
      if (isDbTab && isOtherCloud) {
        return { ...prev, otherCloudDatabaseProfile: updater(prev.otherCloudDatabaseProfile) };
      }
      if (!isDbTab && !isOtherCloud) {
        return { ...prev, privateFilesProfile: updater(prev.privateFilesProfile) };
      }
      return { ...prev, otherCloudFilesProfile: updater(prev.otherCloudFilesProfile) };
    });
  };

  const updateCurrentSecrets = (updater: (s: StorageProfileSecrets) => StorageProfileSecrets) => {
    hasDirtySecretsRef.current = true;
    setDraftSecrets((prev) => {
      if (isDbTab && !isOtherCloud) {
        return { ...prev, privateDatabaseSecrets: updater(prev.privateDatabaseSecrets) };
      }
      if (isDbTab && isOtherCloud) {
        return { ...prev, otherCloudDatabaseSecrets: updater(prev.otherCloudDatabaseSecrets) };
      }
      if (!isDbTab && !isOtherCloud) {
        return { ...prev, privateFilesSecrets: updater(prev.privateFilesSecrets) };
      }
      return { ...prev, otherCloudFilesSecrets: updater(prev.otherCloudFilesSecrets) };
    });
  };

  const parseAllowlist = (): string[] =>
    Array.from(
      new Set(
        allowlistText
          .split(/[,;\n]+/)
          .map((s) => s.trim())
          .filter(Boolean)
      )
    );

  const probeResult = storageConnectionResults[currentProfile.id];
  const isTestingThis = testingStorageProfileId === currentProfile.id;
  const cleanRoot = sanitizeRootFolder(currentProfile.rootPath);
  const starterKitText = buildSelfHostedGatewayStarterKit(currentProfile.rootPath);

  const handleSaveProfile = async (): Promise<boolean> => {
    const finalCfg: UniversalStoragePublicConfig = {
      ...draftConfig,
      lanAllowlistHosts: parseAllowlist(),
    };
    setDraftConfig(finalCfg);
    setSaving(true);
    try {
      await saveUniversalStorageSettings(finalCfg, isAdmin ? draftSecrets : undefined);
      hasDirtyConfigRef.current = false;
      hasDirtySecretsRef.current = false;
      return true;
    } catch {
      // Error toast is already displayed by saveUniversalStorageSettings; keep draft inputs intact.
      return false;
    } finally {
      setSaving(false);
    }
  };

  const handleCopyStarterKit = async () => {
    try {
      await navigator.clipboard.writeText(starterKitText);
      notify('Self-Hosted Private Server & SFTP/LAN Gateway Starter Kit copied to clipboard.', 'success');
    } catch {
      setShowStarterKit(true);
      notify('Expand the Starter Kit box below to copy manually.', 'info');
    }
  };

  return (
    <div className="rounded-lg border border-indigo-500/40 bg-[var(--gvpl-card)] p-5 space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
            <Server className="w-4 h-4 text-indigo-500" />
            Universal Multi-Storage &amp; Private Server Manager (Zero-Recode)
          </h3>
          <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
            Pre-built adapters for your own Private Server (Raspberry Pi 5 + SSD, PC, NAS, or Phone), WebDAV, S3, SFTP/LAN Gateway, Supabase, Firebase, and 5 TB Drive with instant zero-restart switching.
          </p>
        </div>
        <StatusBadge label={isAdmin ? 'HOT-SWAP READY' : 'READ ONLY'} />
      </div>

      {/* Active Architecture Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2.5 text-xs">
        <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
          <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <Database className="w-3 h-3" /> Active Database (JSON)
          </div>
          <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">
            {universalStorageConfig.activeDatabaseProvider}
          </div>
        </div>
        <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
          <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <HardDrive className="w-3 h-3" /> Active File Vault (PDFs)
          </div>
          <div className="font-mono font-bold text-[var(--gvpl-text)] mt-1">
            {universalStorageConfig.activeFileProvider}
          </div>
        </div>
        <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
          <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <Activity className="w-3 h-3" /> Live Mirror / Backup
          </div>
          <div className="font-semibold text-[var(--gvpl-text)] mt-1 truncate">
            {universalStorageConfig.liveMirrorTarget === 'NONE'
              ? 'Off (Standby)'
              : `${universalStorageConfig.liveMirrorTarget}${liveMirrorStatus.pendingCount > 0 ? ` (${liveMirrorStatus.pendingCount} syncing)` : ''}`}
          </div>
          <div className="text-[10px] text-[var(--gvpl-text-sec)] truncate">{liveMirrorStatus.lastMessage}</div>
        </div>
        <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
          <div className="text-[10px] uppercase tracking-wider text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <ShieldCheck className="w-3 h-3 text-emerald-500" /> Auth &amp; Gemini AI Continuity
          </div>
          <div className="font-semibold text-emerald-600 dark:text-emerald-400 mt-1">
            Google Sign-In &amp; AI Always Active
          </div>
        </div>
      </div>

      {/* Encrypted Local Offline Queue & Auto-Sync Bar */}
      <div
        className={`p-3 rounded-md border text-xs flex flex-wrap items-center justify-between gap-3 ${
          offlineQueueItems.length > 0
            ? 'border-amber-500/50 bg-amber-500/10'
            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]'
        }`}
      >
        <div className="min-w-0 flex-1 space-y-0.5">
          <div className="flex flex-wrap items-center gap-2 font-bold text-[var(--gvpl-text)]">
            <Clock className={`w-3.5 h-3.5 ${offlineQueueItems.length > 0 ? 'text-amber-500' : 'text-emerald-500'}`} />
            <span>Encrypted Offline Queue &amp; Auto-Sync</span>
            <StatusBadge
              label={
                offlineQueueSyncing
                  ? 'SYNCING'
                  : offlineQueueItems.length === 0
                    ? 'OK'
                    : `${offlineQueueItems.length} PENDING`
              }
            />
          </div>
          {offlineQueueItems.length === 0 ? (
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              Unreachable Private Server writes &amp; PDFs automatically queue in AES-256 local storage and auto-sync when connectivity recovers.
            </div>
          ) : (
            <div className="text-[11px] text-[var(--gvpl-text)]">
              {offlineQueueItems.length} queued entry/file(s) • Latest:{' '}
              <span className="font-mono">
                {offlineQueueItems[offlineQueueItems.length - 1].fileName ||
                  `${offlineQueueItems[offlineQueueItems.length - 1].collectionName}/${offlineQueueItems[offlineQueueItems.length - 1].docId}`}
              </span>
              {offlineQueueItems[offlineQueueItems.length - 1].lastError && (
                <span className="text-amber-600 dark:text-amber-300">
                  {' '}
                  — {offlineQueueItems[offlineQueueItems.length - 1].lastError}
                </span>
              )}
            </div>
          )}
        </div>
        <button
          type="button"
          disabled={offlineQueueSyncing}
          onClick={() => void flushOfflineStorageQueue(true)}
          data-testid="universal_sync_queue_btn"
          className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-50"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${offlineQueueSyncing ? 'animate-spin' : ''}`} />
          {offlineQueueSyncing ? 'Syncing Queue...' : 'Sync Queue Now'}
        </button>
      </div>

      {/* Mode Tabs */}
      <div className="flex flex-wrap items-center gap-2 border-b border-[var(--gvpl-border)] pb-3">
        <button
          type="button"
          onClick={() => setActiveTab('DATABASE')}
          data-testid="universal_tab_database"
          className={`px-3.5 py-2 rounded-md text-xs font-semibold border transition-colors ${
            isDbTab
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
          }`}
        >
          (A) Database / JSON Data
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('FILES')}
          data-testid="universal_tab_files"
          className={`px-3.5 py-2 rounded-md text-xs font-semibold border transition-colors ${
            !isDbTab
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
          }`}
        >
          (B) Files / PDFs / MTC Documents
        </button>
      </div>

      {/* Hot-Swap Provider Switcher */}
      <div className="space-y-2">
        <div className="text-xs font-bold text-[var(--gvpl-text)]">
          {isDbTab ? 'Instant Hot-Swap Active Database Provider' : 'Instant Hot-Swap Active File Vault Provider'}
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2">
          {isDbTab
            ? DATABASE_PROVIDERS.map((p) => {
                const active = universalStorageConfig.activeDatabaseProvider === p.id;
                return (
                  <button
                    key={p.id}
                    type="button"
                    disabled={!isAdmin || switchingStorageProvider || Boolean(universalTransferProgress?.running)}
                    data-testid={`hotswap_db_${p.id.toLowerCase()}`}
                    onClick={() => {
                      if (p.id === 'PRIVATE_SERVER') setEditingTarget('PRIVATE_SERVER');
                      if (p.id === 'OTHER_CLOUD') setEditingTarget('OTHER_CLOUD');
                      const customCfg = p.id === 'FIREBASE_CUSTOM' ? getSavedBackupFirebaseConfig() : undefined;
                      const draftOverride =
                        hasDirtyConfigRef.current || hasDirtySecretsRef.current
                          ? {
                              config: { ...draftConfig, lanAllowlistHosts: parseAllowlist() },
                              secrets: isAdmin ? draftSecrets : undefined,
                            }
                          : undefined;
                      void activateDatabaseProvider(p.id, customCfg, draftOverride);
                    }}
                    className={`p-2.5 rounded-md border text-left transition-colors ${
                      active
                        ? 'border-emerald-500 bg-emerald-500/10'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)]'
                    } disabled:opacity-60`}
                  >
                    <div className="flex items-center justify-between gap-1 text-xs font-bold text-[var(--gvpl-text)]">
                      <span>{p.label}</span>
                      {active && <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500 shrink-0" />}
                    </div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">{p.sub}</div>
                  </button>
                );
              })
            : FILE_PROVIDERS.map((p) => {
                const active = universalStorageConfig.activeFileProvider === p.id;
                return (
                  <button
                    key={p.id}
                    type="button"
                    disabled={!isAdmin || switchingStorageProvider || Boolean(universalTransferProgress?.running)}
                    data-testid={`hotswap_files_${p.id.toLowerCase()}`}
                    onClick={() => {
                      if (p.id === 'PRIVATE_SERVER') setEditingTarget('PRIVATE_SERVER');
                      if (p.id === 'OTHER_CLOUD') setEditingTarget('OTHER_CLOUD');
                      const draftOverride =
                        hasDirtyConfigRef.current || hasDirtySecretsRef.current
                          ? {
                              config: { ...draftConfig, lanAllowlistHosts: parseAllowlist() },
                              secrets: isAdmin ? draftSecrets : undefined,
                            }
                          : undefined;
                      void activateFileProvider(p.id, draftOverride);
                    }}
                    className={`p-2.5 rounded-md border text-left transition-colors ${
                      active
                        ? 'border-emerald-500 bg-emerald-500/10'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)]'
                    } disabled:opacity-60`}
                  >
                    <div className="flex items-center justify-between gap-1 text-xs font-bold text-[var(--gvpl-text)]">
                      <span>{p.label}</span>
                      {active && <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500 shrink-0" />}
                    </div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">{p.sub}</div>
                  </button>
                );
              })}
        </div>
      </div>

      {/* Connector Form */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3 text-xs">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
            <Cloud className="w-3.5 h-3.5 text-indigo-500" />
            {isDbTab ? 'Configure Database Connector Profile' : 'Configure File Vault Connector Profile'}
          </div>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => setEditingTarget('PRIVATE_SERVER')}
              className={`px-2.5 py-1 rounded border font-semibold ${
                !isOtherCloud
                  ? 'bg-indigo-600 text-white border-indigo-600'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
              }`}
            >
              Private Server
            </button>
            <button
              type="button"
              onClick={() => setEditingTarget('OTHER_CLOUD')}
              className={`px-2.5 py-1 rounded border font-semibold ${
                isOtherCloud
                  ? 'bg-indigo-600 text-white border-indigo-600'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
              }`}
            >
              Other Cloud
            </button>
          </div>
        </div>

        {/* Protocol Chips */}
        <div className="flex flex-wrap gap-1.5">
          {!isOtherCloud
            ? PRIVATE_PROTOCOLS.map((proto) => (
                <button
                  key={proto.id}
                  type="button"
                  disabled={!isAdmin}
                  onClick={() => updateCurrentProfile((p) => ({ ...p, protocol: proto.id }))}
                  className={`px-2.5 py-1.5 rounded border text-[11px] font-semibold ${
                    currentProfile.protocol === proto.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {proto.label}
                </button>
              ))
            : OTHER_PROTOCOLS.map((proto) => (
                <button
                  key={proto.id}
                  type="button"
                  disabled={!isAdmin}
                  onClick={() => updateCurrentProfile((p) => ({ ...p, otherCloudProtocol: proto.id }))}
                  className={`px-2.5 py-1.5 rounded border text-[11px] font-semibold ${
                    currentProfile.otherCloudProtocol === proto.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {proto.label}
                </button>
              ))}
        </div>

        {!isOtherCloud && currentProfile.protocol === 'SFTP_FTP_GATEWAY' && (
          <div className="p-2.5 rounded border border-blue-500/40 bg-blue-500/10 text-[11px] text-[var(--gvpl-text)]">
            <span className="font-bold">LAN HTTP Gateway Bridge Mode:</span> Browser/Desktop connects via HTTP/HTTPS to
            the Node.js Gateway Bridge (default port <span className="font-mono font-semibold">8787</span>) exposing{' '}
            <span className="font-mono">GET /api/health</span>, <span className="font-mono">POST /api/files/upload</span>, and{' '}
            <span className="font-mono">POST /api/db/collections/:name</span>. Do not enter raw{' '}
            <span className="font-mono">sftp://</span> URLs or SSH port <span className="font-mono">22</span>.
          </div>
        )}

        {/* Fields */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-2.5">
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Server Label</span>
            <input
              type="text"
              disabled={!isAdmin}
              value={currentProfile.label}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, label: e.target.value }))}
              placeholder="Raspberry Pi 5 / Office NAS"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
            />
          </label>
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Host URL / IP / Domain</span>
            <input
              type="text"
              disabled={!isAdmin}
              value={currentProfile.hostUrl}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, hostUrl: e.target.value }))}
              placeholder="https://nas.gvpl.in or http://raspberrypi.local"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
            />
          </label>
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Port</span>
            <input
              type="text"
              disabled={!isAdmin}
              value={currentProfile.port}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, port: e.target.value }))}
              placeholder="8787 / 443"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
            />
          </label>
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">
              {!isOtherCloud && currentProfile.protocol === 'S3_COMPATIBLE' ? 'S3 Access Key ID' : 'Username / Client ID'}
            </span>
            <input
              type="text"
              disabled={!isAdmin}
              value={currentProfile.usernameOrClientId}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, usernameOrClientId: e.target.value }))}
              placeholder="gvpl_admin"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
            />
          </label>
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Root Tree Folder</span>
            <input
              type="text"
              disabled={!isAdmin}
              value={currentProfile.rootPath}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, rootPath: e.target.value }))}
              placeholder="GVPL_ERP"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
            />
          </label>
          <label className="space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Sync Mode</span>
            <select
              disabled={!isAdmin}
              value={currentProfile.syncMode}
              onChange={(e) => {
                const mode = e.target.value as StorageSyncMode;
                hasDirtyConfigRef.current = true;
                updateCurrentProfile((p) => ({ ...p, syncMode: mode }));
                setDraftConfig((prev) => ({
                  ...prev,
                  liveMirrorTarget:
                    mode === 'LIVE_MIRROR'
                      ? isOtherCloud
                        ? 'OTHER_CLOUD'
                        : 'PRIVATE_SERVER'
                      : prev.liveMirrorTarget === (isOtherCloud ? 'OTHER_CLOUD' : 'PRIVATE_SERVER')
                        ? 'NONE'
                        : prev.liveMirrorTarget,
                }));
              }}
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-semibold"
            >
              {SYNC_MODES.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.label}
                </option>
              ))}
            </select>
          </label>
        </div>

        {((!isOtherCloud && currentProfile.protocol === 'S3_COMPATIBLE') ||
          (isOtherCloud && currentProfile.otherCloudProtocol === 'SUPABASE_REST')) && (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Bucket / Container Name</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={currentProfile.bucketOrContainer}
                onChange={(e) => updateCurrentProfile((p) => ({ ...p, bucketOrContainer: e.target.value }))}
                placeholder="gvpl-erp"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Region</span>
              <input
                type="text"
                disabled={!isAdmin}
                value={currentProfile.region}
                onChange={(e) => updateCurrentProfile((p) => ({ ...p, region: e.target.value }))}
                placeholder="us-east-1"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
              />
            </label>
          </div>
        )}

        {/* Admin Secrets Vault Fields */}
        {isAdmin ? (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)] flex items-center gap-1">
                <Lock className="w-3 h-3" />{' '}
                {currentSecrets.passwordOrToken.trim()
                  ? 'Password / API Token (Saved in Vault)'
                  : 'Password / Bearer Token / API Key (Admin Vault)'}
              </span>
              <div className="flex items-center gap-1.5">
                <input
                  type={showTokenSecret ? 'text' : 'password'}
                  value={currentSecrets.passwordOrToken}
                  onChange={(e) => updateCurrentSecrets((s) => ({ ...s, passwordOrToken: e.target.value }))}
                  placeholder="Bearer token / App password / Supabase key"
                  className="flex-1 px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
                />
                <button
                  type="button"
                  onClick={() => setShowTokenSecret((v) => !v)}
                  aria-label={showTokenSecret ? 'Hide token' : 'Show token'}
                  className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]"
                >
                  {showTokenSecret ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                </button>
              </div>
            </label>

            {!isOtherCloud && currentProfile.protocol === 'S3_COMPATIBLE' ? (
              <label className="space-y-1">
                <span className="font-medium text-[var(--gvpl-text-sec)]">S3 Secret Access Key (Admin Vault)</span>
                <div className="flex items-center gap-1.5">
                  <input
                    type={showS3Secret ? 'text' : 'password'}
                    value={currentSecrets.secretAccessKey}
                    onChange={(e) => updateCurrentSecrets((s) => ({ ...s, secretAccessKey: e.target.value }))}
                    placeholder="S3 Secret Key"
                    className="flex-1 px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
                  />
                  <button
                    type="button"
                    onClick={() => setShowS3Secret((v) => !v)}
                    aria-label={showS3Secret ? 'Hide S3 secret key' : 'Show S3 secret key'}
                    className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]"
                  >
                    {showS3Secret ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                </div>
              </label>
            ) : (
              <label className="space-y-1">
                <span className="font-medium text-[var(--gvpl-text-sec)]">Custom Headers JSON (Optional)</span>
                <input
                  type="text"
                  value={currentSecrets.customHeadersJson}
                  onChange={(e) => updateCurrentSecrets((s) => ({ ...s, customHeadersJson: e.target.value }))}
                  placeholder='{"X-CF-Access-Token":"..."}'
                  className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
                />
              </label>
            )}
          </div>
        ) : (
          <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[11px] text-[var(--gvpl-text-sec)]">
            Private Server credentials and tokens are stored in the Admin-Only Secrets Vault. Only Workspace Admins can view or edit them.
          </div>
        )}

        {/* TLS + LAN HTTP Allowlist */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5 pt-1">
          <label className="flex items-center gap-2 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] cursor-pointer">
            <input
              type="checkbox"
              disabled={!isAdmin}
              checked={currentProfile.useTls}
              onChange={(e) => updateCurrentProfile((p) => ({ ...p, useTls: e.target.checked }))}
            />
            <div>
              <div className="font-semibold text-[var(--gvpl-text)]">Enforce SSL / TLS (HTTPS)</div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)]">Required for public internet / Cloudflare Tunnel / Tailscale.</div>
            </div>
          </label>
          <label className="flex items-center gap-2 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] cursor-pointer">
            <input
              type="checkbox"
              disabled={!isAdmin}
              checked={draftConfig.allowLanHttp || currentProfile.allowLanHttp}
              onChange={(e) => {
                const checked = e.target.checked;
                hasDirtyConfigRef.current = true;
                setDraftConfig((prev) => ({ ...prev, allowLanHttp: checked }));
                updateCurrentProfile((p) => ({ ...p, allowLanHttp: checked }));
              }}
            />
            <div>
              <div className="font-semibold text-[var(--gvpl-text)]">Allow Local LAN HTTP (Office Wi-Fi)</div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)]">Allows http:// only on private LAN IPs &amp; *.local hosts.</div>
            </div>
          </label>
        </div>

        {(draftConfig.allowLanHttp || currentProfile.allowLanHttp) && (
          <label className="block space-y-1">
            <span className="font-medium text-[var(--gvpl-text-sec)]">LAN HTTP Host Allowlist (comma-separated, leave blank for any private LAN IP)</span>
            <input
              type="text"
              disabled={!isAdmin}
              value={allowlistText}
              onChange={(e) => {
                hasDirtyConfigRef.current = true;
                setAllowlistText(e.target.value);
              }}
              placeholder="127.0.0.1, localhost, 192.168.1.50, raspberrypi.local"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-mono"
            />
          </label>
        )}

        {/* Probe Status */}
        {probeResult && (
          <div
            className={`p-3 rounded border text-xs space-y-1 ${
              probeResult.status === 'CONNECTED'
                ? 'border-emerald-500/50 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200'
                : 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
            }`}
          >
            <div className="flex items-center justify-between font-bold">
              <span>Live Probe: {probeResult.status}</span>
              <span className="font-mono">{probeResult.latencyMs} ms</span>
            </div>
            <div>{probeResult.message}</div>
            <div className="font-mono text-[11px] opacity-90">
              Read: {String(probeResult.canRead)} • Write: {String(probeResult.canWrite)}
              {probeResult.freeBytes ? ` • Free: ${formatStorageBytes(probeResult.freeBytes)}` : ''}
            </div>
          </div>
        )}

        {/* Sync Progress */}
        {universalTransferProgress &&
          (universalTransferProgress.running ||
            universalTransferProgress.summary ||
            universalTransferProgress.error) && (
            <div className="p-3 rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-card)] space-y-1.5">
              <div className="font-semibold text-[var(--gvpl-text)]">
                {universalTransferProgress.error || universalTransferProgress.phase || universalTransferProgress.summary}
              </div>
              {universalTransferProgress.running && (
                <div className="w-full h-2 rounded-full bg-[var(--gvpl-bg)] overflow-hidden">
                  <div
                    className="h-full bg-[var(--gvpl-accent)] transition-all"
                    style={{
                      width: `${Math.round(
                        (universalTransferProgress.collectionIndex /
                          Math.max(1, universalTransferProgress.totalCollections)) *
                          100
                      )}%`,
                    }}
                  />
                </div>
              )}
            </div>
          )}

        {/* Categorized Diagnostic Card */}
        {storageLastDiagnostic && (
          <div
            data-testid="universal_diagnostic_card"
            className="p-3 rounded-md border border-rose-500/50 bg-rose-500/10 space-y-2 text-xs"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <StatusBadge label={storageLastDiagnostic.title.toUpperCase()} />
              <span className="font-mono text-[10px] text-[var(--gvpl-text-sec)]">
                {storageLastDiagnostic.operationLabel} • {storageLastDiagnostic.timestamp}
              </span>
            </div>
            <div className="font-medium text-rose-700 dark:text-rose-200">{storageLastDiagnostic.detail}</div>
            <div className="text-[11px] text-[var(--gvpl-text)]">
              <span className="font-semibold">Fix:</span> {storageLastDiagnostic.suggestedFix}
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                disabled={!isAdmin || saving || switchingStorageProvider || Boolean(universalTransferProgress?.running)}
                onClick={retryLastStorageOperation}
                data-testid="universal_diagnostic_retry_btn"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95 disabled:opacity-50"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                Retry
              </button>
              <button
                type="button"
                onClick={clearStorageDiagnostic}
                data-testid="universal_diagnostic_dismiss_btn"
                className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)]"
              >
                Dismiss
              </button>
            </div>
          </div>
        )}

        {/* Action Buttons */}
        <div className="flex flex-wrap items-center gap-2 pt-1">
          <button
            type="button"
            disabled={!isAdmin || isTestingThis || switchingStorageProvider}
            onClick={() =>
              void testUniversalStorageConnection(
                currentProfile,
                currentSecrets,
                draftConfig.allowLanHttp,
                parseAllowlist(),
                isOtherCloud
              )
            }
            data-testid="universal_test_connection_btn"
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isTestingThis ? 'animate-spin' : ''}`} />
            {isTestingThis ? 'Testing Live Connection...' : 'Test Live Connection'}
          </button>

          <button
            type="button"
            disabled={!isAdmin || saving || switchingStorageProvider}
            onClick={() => void handleSaveProfile()}
            data-testid="universal_save_profile_btn"
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95 disabled:opacity-50"
          >
            <ShieldCheck className="w-3.5 h-3.5" />
            {saving ? 'Saving...' : 'Save Server Profile'}
          </button>

          <button
            type="button"
            disabled={!isAdmin || saving || switchingStorageProvider || Boolean(universalTransferProgress?.running)}
            onClick={() => {
              void handleSaveProfile().then((ok) => {
                if (ok) void runTwoWayStorageSync('PUSH', isOtherCloud, false);
              });
            }}
            data-testid="universal_push_sync_btn"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-indigo-500/40 bg-[var(--gvpl-card)] font-semibold text-indigo-600 dark:text-indigo-300 hover:bg-indigo-500/10 disabled:opacity-50"
          >
            <ArrowRightLeft className="w-3.5 h-3.5" />
            Push 36 Cols -&gt; Server
          </button>

          <button
            type="button"
            disabled={!isAdmin || saving || switchingStorageProvider || Boolean(universalTransferProgress?.running)}
            onClick={() => {
              void handleSaveProfile().then((ok) => {
                if (ok) void runTwoWayStorageSync('PULL', isOtherCloud, false);
              });
            }}
            data-testid="universal_pull_sync_btn"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-amber-500/40 bg-[var(--gvpl-card)] font-semibold text-amber-700 dark:text-amber-300 hover:bg-amber-500/10 disabled:opacity-50"
          >
            <ArrowRightLeft className="w-3.5 h-3.5" />
            Pull Server -&gt; Cloud
          </button>
        </div>

        {/* Resumable Migration Checkpoint Banner */}
        {migrationCheckpoint && !universalTransferProgress?.running && (
          <div className="p-3 rounded-md border border-amber-500/50 bg-amber-500/10 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="font-bold text-amber-700 dark:text-amber-300 flex items-center gap-1.5">
                <RotateCcw className="w-3.5 h-3.5" />
                Incomplete {migrationCheckpoint.direction} Migration Paused ({migrationCheckpoint.completedCollections.length}/
                {migrationCheckpoint.totalCollections} Collections)
              </div>
              <StatusBadge label="RESUME READY" />
            </div>
            <div className="text-[11px] text-[var(--gvpl-text)]">
              {migrationCheckpoint.copiedDocs} docs already transferred to {migrationCheckpoint.profileLabel}. Resume from the remaining collections without starting over.
            </div>
            {migrationCheckpoint.lastError && (
              <div className="font-mono text-[10px] text-rose-600 dark:text-rose-300">{migrationCheckpoint.lastError}</div>
            )}
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                disabled={!isAdmin}
                onClick={() =>
                  void runTwoWayStorageSync(
                    migrationCheckpoint.direction,
                    migrationCheckpoint.isOtherCloud,
                    true
                  )
                }
                data-testid="universal_resume_sync_btn"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95 disabled:opacity-50"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                Resume ({migrationCheckpoint.completedCollections.length}/{migrationCheckpoint.totalCollections})
              </button>
              <button
                type="button"
                disabled={!isAdmin}
                onClick={discardMigrationCheckpoint}
                data-testid="universal_discard_checkpoint_btn"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)]"
              >
                <Trash2 className="w-3.5 h-3.5" />
                Discard Checkpoint
              </button>
            </div>
          </div>
        )}

        {/* Migration Integrity Check & Source Safety Lock */}
        {migrationIntegrityReport && (
          <div className="p-3 rounded-md border border-emerald-500/40 bg-[var(--gvpl-card)] space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
                <ShieldCheck className="w-4 h-4 text-emerald-500" />
                Migration SHA-256 Integrity &amp; Source Safety Lock ({migrationIntegrityReport.direction})
              </div>
              <StatusBadge label={migrationIntegrityReport.allChecksumsMatched ? 'APPROVED' : 'PARTIAL'} />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 text-[11px]">
              <div className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                <div className="text-[var(--gvpl-text-meta)]">Verified Collections</div>
                <div className="font-mono font-bold text-[var(--gvpl-text)]">
                  {migrationIntegrityReport.verifiedCollections}/{migrationIntegrityReport.totalCollections} ({migrationIntegrityReport.totalDocs} docs)
                </div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                <div className="text-[var(--gvpl-text-meta)]">Payload Volume</div>
                <div className="font-mono font-bold text-[var(--gvpl-text)]">
                  {formatStorageBytes(migrationIntegrityReport.totalBytes)}
                </div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                <div className="text-[var(--gvpl-text-meta)]">Manifest SHA-256</div>
                <div className="font-mono font-bold text-[var(--gvpl-text)] truncate">
                  {migrationIntegrityReport.manifestSha256}
                </div>
              </div>
            </div>

            <div
              className={`p-2.5 rounded border flex flex-wrap items-center justify-between gap-2 ${
                migrationIntegrityReport.adminVerifiedSafetyUnlock
                  ? 'border-emerald-500/40 bg-emerald-500/10'
                  : 'border-amber-500/40 bg-amber-500/10'
              }`}
            >
              <div className="space-y-0.5">
                <div className="font-bold flex items-center gap-1.5 text-[var(--gvpl-text)]">
                  <ShieldAlert
                    className={`w-3.5 h-3.5 ${
                      migrationIntegrityReport.adminVerifiedSafetyUnlock ? 'text-emerald-500' : 'text-amber-500'
                    }`}
                  />
                  {migrationIntegrityReport.adminVerifiedSafetyUnlock
                    ? `INTEGRITY CONFIRMED BY ${migrationIntegrityReport.verifiedByAdmin.toUpperCase()} (${migrationIntegrityReport.verifiedAtIso})`
                    : 'SOURCE DATA PROTECTED (SAFETY LOCK ACTIVE)'}
                </div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Source data is NEVER auto-deleted after migration. Admin verification records your explicit integrity audit.
                </div>
              </div>
              {isAdmin && !migrationIntegrityReport.adminVerifiedSafetyUnlock && (
                <button
                  type="button"
                  onClick={() => void confirmMigrationIntegritySafetyLock()}
                  data-testid="universal_confirm_integrity_btn"
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95"
                >
                  <CheckCircle2 className="w-3.5 h-3.5" />
                  Confirm Integrity Verified
                </button>
              )}
            </div>

            <button
              type="button"
              onClick={() => setShowIntegrityDetails((v) => !v)}
              data-testid="universal_toggle_integrity_details_btn"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-semibold text-[var(--gvpl-text)]"
            >
              {showIntegrityDetails
                ? 'Hide 36-Collection Checksums'
                : `View 36-Collection SHA-256 Verification (${migrationIntegrityReport.collectionChecks.length})`}
            </button>

            {showIntegrityDetails && (
              <div className="max-h-52 overflow-auto rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 space-y-1 font-mono text-[10px]">
                {migrationIntegrityReport.collectionChecks.map((chk) => (
                  <div key={chk.collection} className="flex items-center justify-between gap-2">
                    <span className="truncate text-[var(--gvpl-text)]">
                      {chk.collection} ({chk.docCount} docs • {formatStorageBytes(chk.byteSize)})
                    </span>
                    <span className={chk.verified ? 'text-emerald-600 dark:text-emerald-400' : 'text-amber-600 dark:text-amber-400'}>
                      {(chk.targetSha256 || chk.sourceSha256).slice(0, 12)} • {chk.verified ? 'VERIFIED' : 'CHECK'}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* Admin-Only Encrypted Config Export / Import (.gvplcfg.json) */}
        {isAdmin && (
          <div className="flex flex-wrap items-center gap-2 pt-1 border-t border-[var(--gvpl-border)]">
            <button
              type="button"
              onClick={() => {
                setExportPassphrase('');
                setExportConfirmPassphrase('');
                setExportError(null);
                setExportModalOpen(true);
              }}
              data-testid="universal_export_config_btn"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-indigo-500/40 bg-[var(--gvpl-card)] font-semibold text-indigo-600 dark:text-indigo-300 hover:bg-indigo-500/10"
            >
              <Download className="w-3.5 h-3.5" />
              Export Encrypted Vault (.gvplcfg.json)
            </button>
            <button
              type="button"
              onClick={() => importFileInputRef.current?.click()}
              data-testid="universal_import_config_btn"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-indigo-500/40 bg-[var(--gvpl-card)] font-semibold text-indigo-600 dark:text-indigo-300 hover:bg-indigo-500/10"
            >
              <Upload className="w-3.5 h-3.5" />
              Import Encrypted Vault
            </button>
            <input
              ref={importFileInputRef}
              type="file"
              accept=".json,.gvplcfg.json,application/json"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                e.target.value = '';
                if (!file) return;
                void file.text().then((txt) => {
                  setPendingImportFileName(file.name);
                  setPendingImportJson(txt);
                  setImportPassphrase('');
                  setImportError(null);
                  setPreviewedBundle(null);
                });
              }}
            />
          </div>
        )}

        {/* Tree Preview & Starter Kit toggles */}
        <div className="flex flex-wrap items-center gap-2 pt-1 border-t border-[var(--gvpl-border)]">
          <button
            type="button"
            onClick={() => setShowTreePreview((v) => !v)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)]"
          >
            <FolderTree className="w-3.5 h-3.5 text-emerald-500" />
            {showTreePreview ? 'Hide GVPL_ERP/ Tree Folders' : 'Preview GVPL_ERP/ Tree Structure (14 Folders)'}
          </button>
          <button
            type="button"
            onClick={() => setShowStarterKit((v) => !v)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold text-[var(--gvpl-text)]"
          >
            <Terminal className="w-3.5 h-3.5 text-indigo-500" />
            {showStarterKit ? 'Hide Self-Hosted Server Kit' : 'View Self-Hosted Server & SFTP/LAN Kit'}
          </button>
          <button
            type="button"
            onClick={() => void handleCopyStarterKit()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-indigo-500/40 bg-[var(--gvpl-card)] font-semibold text-indigo-600 dark:text-indigo-300"
          >
            <Copy className="w-3.5 h-3.5" />
            Copy Server Script
          </button>
        </div>

        {showTreePreview && (
          <div className="p-3 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-1">
            <div className="font-bold text-[var(--gvpl-text)] mb-1">
              Canonical Tree Folder Structure ({cleanRoot}/)
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-1 font-mono text-[11px] text-[var(--gvpl-text-sec)]">
              {CANONICAL_ERP_TREE_FOLDERS.map((f) => (
                <div key={f.id}>
                  {cleanRoot}/{f.relativePath}/
                </div>
              ))}
            </div>
          </div>
        )}

        {showStarterKit && (
          <div className="p-3 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2">
            <div className="font-bold text-[var(--gvpl-text)]">
              Self-Hosted Node.js Express + SFTP/LAN Gateway Starter Kit (Pi 5 / Office PC / NAS / Termux)
            </div>
            <pre className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono text-[10px] text-[var(--gvpl-text)] max-h-60 overflow-auto whitespace-pre-wrap">
              {starterKitText}
            </pre>
          </div>
        )}

        {/* Compact Read-Only Storage Activity / Audit Log */}
        <div className="p-3 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
              <History className="w-3.5 h-3.5 text-indigo-500" />
              Storage Activity &amp; Failover Audit Log (Read-Only)
            </div>
            <StatusBadge label={`${storageActivityFeed.length} EVENTS`} />
          </div>
          {storageActivityFeed.length === 0 ? (
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              No provider switches, Live Mirror failovers, or migrations recorded yet.
            </div>
          ) : (
            <div className="space-y-1.5">
              {storageActivityFeed.slice(0, expandActivityLog ? 20 : 6).map((entry) => (
                <div
                  key={entry.id}
                  className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex flex-col gap-0.5"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <StatusBadge label={entry.action} />
                    <span className="font-mono text-[10px] text-[var(--gvpl-text-meta)]">
                      {entry.timestamp} • {entry.actorName}
                    </span>
                  </div>
                  <div className="text-[11px] text-[var(--gvpl-text)]">
                    <span className="font-semibold">{entry.targetLabel}:</span> {entry.summary}
                  </div>
                </div>
              ))}
              {storageActivityFeed.length > 6 && (
                <button
                  type="button"
                  onClick={() => setExpandActivityLog((v) => !v)}
                  data-testid="universal_toggle_activity_log_btn"
                  className="px-3 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-semibold text-[var(--gvpl-text)]"
                >
                  {expandActivityLog
                    ? 'Show Compact (Latest 6)'
                    : `Show More (${Math.min(20, storageActivityFeed.length)} Events)`}
                </button>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Export Encrypted Vault Modal */}
      <Modal
        open={exportModalOpen}
        title="Export Encrypted Storage Vault (.gvplcfg.json)"
        subtitle="PBKDF2-HMAC-SHA256 (120k) + AES-256-GCM cross-platform backup"
        onClose={() => setExportModalOpen(false)}
        footer={
          <>
            <button
              type="button"
              onClick={() => setExportModalOpen(false)}
              className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={exportingVault}
              onClick={() => {
                const clean = exportPassphrase.trim();
                if (clean.length < 6) {
                  setExportError('Use an encryption password of at least 6 characters.');
                  return;
                }
                if (clean !== exportConfirmPassphrase.trim()) {
                  setExportError('Passwords do not match.');
                  return;
                }
                setExportError(null);
                setExportingVault(true);
                const finalCfg: UniversalStoragePublicConfig = {
                  ...draftConfig,
                  lanAllowlistHosts: parseAllowlist(),
                };
                void exportEncryptedStorageConfig(finalCfg, draftSecrets, clean)
                  .then((jsonText) => {
                    const blob = new Blob([jsonText], { type: 'application/json' });
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
                    a.download = `gvpl_storage_vault_${stamp}.gvplcfg.json`;
                    document.body.appendChild(a);
                    a.click();
                    a.remove();
                    URL.revokeObjectURL(url);
                    setExportModalOpen(false);
                  })
                  .catch((err) => {
                    setExportError(err instanceof Error ? err.message : 'Export failed');
                  })
                  .finally(() => setExportingVault(false));
              }}
              data-testid="universal_confirm_export_btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded bg-[var(--gvpl-accent)] text-white text-xs font-semibold disabled:opacity-50"
            >
              <KeyRound className="w-3.5 h-3.5" />
              {exportingVault ? 'Encrypting...' : 'Encrypt & Download'}
            </button>
          </>
        }
      >
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          Exports all Private Server / Other Cloud host URLs, LAN allowlists, and Admin-Only tokens/S3 secret keys into a password-protected <span className="font-mono">.gvplcfg.json</span> file usable on any Android phone or Desktop PC.
        </p>
        <InlineFormError message={exportError} />
        <label className="block space-y-1 text-xs">
          <span className="font-medium text-[var(--gvpl-text-sec)]">Encryption Password (min 6 chars)</span>
          <input
            type="password"
            value={exportPassphrase}
            onChange={(e) => setExportPassphrase(e.target.value)}
            className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
          />
        </label>
        <label className="block space-y-1 text-xs">
          <span className="font-medium text-[var(--gvpl-text-sec)]">Confirm Encryption Password</span>
          <input
            type="password"
            value={exportConfirmPassphrase}
            onChange={(e) => setExportConfirmPassphrase(e.target.value)}
            className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
          />
        </label>
      </Modal>

      {/* Import Encrypted Vault Modal */}
      <Modal
        open={Boolean(pendingImportJson)}
        title={previewedBundle ? 'Confirm Decrypted Storage Vault' : 'Decrypt Storage Vault (.gvplcfg.json)'}
        subtitle={pendingImportFileName || 'Encrypted GVPL Storage Configuration'}
        onClose={() => {
          setPendingImportJson(null);
          setPreviewedBundle(null);
          setImportPassphrase('');
          setImportError(null);
        }}
        footer={
          <>
            <button
              type="button"
              onClick={() => {
                setPendingImportJson(null);
                setPreviewedBundle(null);
                setImportPassphrase('');
                setImportError(null);
              }}
              className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
            >
              Cancel
            </button>
            {!previewedBundle ? (
              <button
                type="button"
                disabled={decryptingVault}
                onClick={() => {
                  if (!pendingImportJson) return;
                  setDecryptingVault(true);
                  setImportError(null);
                  void previewEncryptedStorageConfig(pendingImportJson, importPassphrase)
                    .then((bundle) => setPreviewedBundle(bundle))
                    .catch((err) => setImportError(err instanceof Error ? err.message : 'Decryption failed'))
                    .finally(() => setDecryptingVault(false));
                }}
                data-testid="universal_decrypt_import_btn"
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded bg-[var(--gvpl-accent)] text-white text-xs font-semibold disabled:opacity-50"
              >
                <KeyRound className="w-3.5 h-3.5" />
                {decryptingVault ? 'Decrypting...' : 'Decrypt & Preview'}
              </button>
            ) : (
              <button
                type="button"
                disabled={applyingImport}
                onClick={() => {
                  if (!previewedBundle) return;
                  setApplyingImport(true);
                  void applyImportedStorageConfigBundle(previewedBundle)
                    .then(() => {
                      hasDirtyConfigRef.current = false;
                      hasDirtySecretsRef.current = false;
                      setPendingImportJson(null);
                      setPreviewedBundle(null);
                      setImportPassphrase('');
                    })
                    .catch((err) => setImportError(err instanceof Error ? err.message : 'Apply failed'))
                    .finally(() => setApplyingImport(false));
                }}
                data-testid="universal_apply_import_btn"
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded bg-emerald-600 text-white text-xs font-semibold disabled:opacity-50"
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                {applyingImport ? 'Applying...' : 'Confirm & Apply'}
              </button>
            )}
          </>
        }
      >
        <InlineFormError message={importError} />
        {!previewedBundle ? (
          <label className="block space-y-1 text-xs">
            <span className="font-medium text-[var(--gvpl-text-sec)]">Vault Encryption Password</span>
            <input
              type="password"
              value={importPassphrase}
              onChange={(e) => setImportPassphrase(e.target.value)}
              placeholder="Enter password used during export"
              className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
            />
          </label>
        ) : (
          <div className="space-y-2 text-xs">
            <div className="p-2.5 rounded border border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 font-semibold">
              Decrypted successfully. Confirm to overwrite your active Storage Configuration and Admin Secrets Vault:
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 font-mono text-[11px]">
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">Exported By</div>
                <div>{previewedBundle.exportedBy || 'GVPL Admin'}</div>
              </div>
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">Exported At</div>
                <div>{previewedBundle.exportedAt || '-'}</div>
              </div>
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">Database Provider</div>
                <div>{previewedBundle.config.activeDatabaseProvider}</div>
              </div>
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">File Vault Provider</div>
                <div>{previewedBundle.config.activeFileProvider}</div>
              </div>
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">Private DB Host</div>
                <div>{previewedBundle.config.privateDatabaseProfile.hostUrl || '(empty)'}</div>
              </div>
              <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                <div className="text-[var(--gvpl-text-meta)]">Private Files Host</div>
                <div>{previewedBundle.config.privateFilesProfile.hostUrl || '(empty)'}</div>
              </div>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};
