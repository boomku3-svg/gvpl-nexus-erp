import React, { useEffect, useMemo, useState } from 'react';
import {
  Bell,
  Bot,
  Database,
  Download,
  ExternalLink,
  Globe,
  KeyRound,
  Lock,
  LogOut,
  Monitor,
  Printer,
  RefreshCw,
  RotateCcw,
  Shield,
  Sliders,
  Smartphone,
  Trash2,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, Modal, SelectField, StatusBadge } from '../components/UiPrimitives';
import { AppearanceThemeCard } from '../components/AppearanceThemeCard';
import { AdminDiagnosticsPanel } from '../components/AdminDiagnosticsPanel';
import { todayIsoDate } from '../lib/csv';
import {
  APP_BUILD_CODE,
  APP_VERSION,
  clearSkippedDesktopUpdate,
  DESKTOP_RELEASE_TAG,
  detectPlatform,
  getSkippedDesktopUpdate,
  openExternalUrl,
} from '../lib/updater';
import { clearStoredFirebaseConfig } from '../lib/firebase';
import { computeFyRolloverPreview, downloadTextFile, fmtInr } from '../lib/phase4Engines';
import {
  AI_LANGUAGE_OPTIONS,
  loadDostPrefs,
  saveDostPrefs,
  subscribeDostPrefs,
  type DostUserPrefs,
} from '../lib/aiVoiceAndPrefs';
import type { ScreenCopilotLanguage } from '../lib/geminiAi';
import {
  DEFAULT_GITHUB_OWNER,
  DEFAULT_GITHUB_REPO,
  formatCurrencySetting,
  formatExportFilename,
  hashPinHardenedWeb,
  isQuietHoursActive,
  isValidPinDigits,
  isWeakPin,
  parseBackupPreview,
  QUIET_HOUR_PRESETS,
  validateGithubRepo,
  verifyBackupBundleIntegrity,
  type DensityMode,
  type SettingsResetCategory,
} from '../lib/appSettingsEngine';
import { dispatchReplayOnboardingEvent } from '../lib/onboardingTour';
import { StorageHubSection } from './StorageHubSection';
import { type AccentPalette, type ThemeMode } from '../types/erp';
import {
  resolveStepUpDecision,
  validateUploadFile,
  type StepUpSensitivity,
} from '../lib/enterpriseSecurityGuards';
import { formatPlatformBadgeLabel, listActiveDeviceSessions } from '../lib/presenceEngine';
import { sharedWebRateLimiter } from '../lib/rateLimiter';

type SettingsTabId = 'DISPLAY' | 'STORAGE' | 'UPDATES' | 'ALERTS' | 'SECURITY' | 'PRINT' | 'DEFAULTS';

const TABS: Array<{ id: SettingsTabId; label: string; icon: React.ReactNode }> = [
  { id: 'DISPLAY', label: 'Display', icon: <Monitor className="w-3.5 h-3.5" /> },
  { id: 'STORAGE', label: 'Storage & Plans', icon: <Database className="w-3.5 h-3.5" /> },
  { id: 'UPDATES', label: 'Updates', icon: <Download className="w-3.5 h-3.5" /> },
  { id: 'ALERTS', label: 'Alerts', icon: <Bell className="w-3.5 h-3.5" /> },
  { id: 'SECURITY', label: 'Security & PIN', icon: <Lock className="w-3.5 h-3.5" /> },
  { id: 'PRINT', label: 'Print & Export', icon: <Printer className="w-3.5 h-3.5" /> },
  { id: 'DEFAULTS', label: 'ERP & Backup', icon: <Sliders className="w-3.5 h-3.5" /> },
];

const ToggleRow: React.FC<{
  title: string;
  subtitle: string;
  checked: boolean;
  onChange: (next: boolean) => void;
}> = ({ title, subtitle, checked, onChange }) => (
  <div className="flex items-center justify-between gap-3 py-2 border-b border-[var(--gvpl-border)] last:border-b-0">
    <div className="min-w-0">
      <div className="text-xs font-semibold text-[var(--gvpl-text)]">{title}</div>
      <div className="text-[11px] text-[var(--gvpl-text-sec)]">{subtitle}</div>
    </div>
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={() => onChange(!checked)}
      className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors ${
        checked ? 'bg-[var(--gvpl-accent)]' : 'bg-slate-300 dark:bg-slate-700'
      }`}
    >
      <span
        className={`pointer-events-none inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform ${
          checked ? 'translate-x-5' : 'translate-x-0'
        }`}
      />
    </button>
  </div>
);

const OptionChips: React.FC<{
  label: string;
  options: Array<{ value: string; label: string }>;
  selected: string;
  onSelect: (value: string) => void;
}> = ({ label, options, selected, onSelect }) => (
  <div className="space-y-1.5">
    <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">{label}</div>
    <div className="flex flex-wrap gap-2">
      {options.map((opt) => (
        <button
          key={opt.value}
          type="button"
          onClick={() => onSelect(opt.value)}
          className={`min-h-[38px] px-3 py-1.5 text-xs font-semibold rounded-md border transition-colors ${
            selected === opt.value
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
          }`}
        >
          {opt.label}
        </button>
      ))}
    </div>
  </div>
);

const ResetTabBar: React.FC<{ label: string; onReset: () => void }> = ({ label, onReset }) => (
  <div className="pt-3 border-t border-[var(--gvpl-border)] flex justify-end">
    <button
      type="button"
      onClick={onReset}
      className="inline-flex items-center gap-1.5 min-h-[38px] px-3 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-text)]"
    >
      <RotateCcw className="w-3.5 h-3.5" />
      Reset {label} to Default
    </button>
  </div>
);

export const AppSettingsWebView: React.FC<{
  onCheckUpdate: (overrideRepo?: { owner: string; repo: string }) => void;
  checkingUpdate?: boolean;
}> = ({ onCheckUpdate, checkingUpdate = false }) => {
  const {
    themeMode,
    setThemeMode,
    accentPalette,
    setAccentPalette,
    showSampleAndDefaultLoaders,
    setShowSampleAndDefaultLoaders,
    webAppSettings,
    updateWebAppSettings,
    resetWebAppSettingsCategory,
    lockAppNow,
    verifyPinOrRun,
    signOutUser,
    firebaseConfig,
    user,
    currentMember,
    syncStatus,
    syncErrors,
    pendingSyncCount,
    fromCacheCount,
    lastSyncedAt,
    lastServerSyncAt,
    isPrimaryCloudTarget,
    resetToPrimaryCloudConfig,
    resyncAll,
    clearLocalCacheAndReload,
    configMasters,
    parties,
    items,
    prcOrders,
    allPrcOrders,
    allSalesDocs,
    allFinanceVouchers,
    financialYear,
    isAdmin,
    storeTxns,
    teamMessages,
    members,
    aiSettingsStatus,
    setDestination,
    setAutoFixOpen,
    buildWorkspaceBackupJson,
    restoreWorkspaceBackupJson,
    clearWorkspaceForGoLive,
    executeFyCarryForward,
    loadEnterpriseDemoScenario,
    reauthenticateCurrentUser,
    presenceSessions,
    currentSessionDocId,
    currentSessionId,
    revokeRemoteSession,
    confirmAction,
    notify,
  } = useErp();

  const runWithStepUp = (action: string, sensitivity: StepUpSensitivity, fn: () => void) => {
    const hasPin = Boolean(webAppSettings.pinLockEnabled && webAppSettings.pinHash);
    const decision = resolveStepUpDecision({
      action,
      sensitivity,
      hasPinConfigured: hasPin,
      isAdmin,
    });
    if (decision.required === 'NONE') {
      fn();
    } else if (decision.required === 'PIN') {
      verifyPinOrRun(action, decision.reason, fn);
    } else if (decision.required === 'GOOGLE_REAUTH') {
      void reauthenticateCurrentUser().then((res) => {
        if (res.ok) fn();
        else notify(res.error || 'Verification failed.', 'error');
      });
    } else {
      notify(decision.reason, 'error');
    }
  };

  const [activeTab, setActiveTab] = useState<SettingsTabId>('DISPLAY');
  const [dostPrefs, setDostPrefs] = useState<DostUserPrefs>(() => loadDostPrefs());
  const [skippedUpdate, setSkippedUpdate] = useState<{ version: string; buildCode: number } | null>(() =>
    getSkippedDesktopUpdate()
  );

  // Repo editor draft
  const [repoOwner, setRepoOwner] = useState(webAppSettings.githubRepoOwner);
  const [repoName, setRepoName] = useState(webAppSettings.githubRepoName);
  const [repoError, setRepoError] = useState<string | null>(null);

  // Footer draft
  const [footerDraft, setFooterDraft] = useState(webAppSettings.pdfFooterSignatory);

  // PIN setup modal
  const [pinModalOpen, setPinModalOpen] = useState(false);
  const [newPin, setNewPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');
  const [pinError, setPinError] = useState<string | null>(null);

  // Backup restore preview modal
  const [pendingRestore, setPendingRestore] = useState<{ fileName: string; json: string } | null>(null);

  // Go-live modal
  const [goLiveModalOpen, setGoLiveModalOpen] = useState(false);
  const [goLiveIncludeMasters, setGoLiveIncludeMasters] = useState(false);
  const [goLiveConfirmText, setGoLiveConfirmText] = useState('');
  const [clearingGoLive, setClearingGoLive] = useState(false);

  // Dual Enterprise Demo Scenarios modal
  const [demoModalOpen, setDemoModalOpen] = useState(false);
  const [loadingDemo, setLoadingDemo] = useState(false);

  useEffect(() => {
    return subscribeDostPrefs((next) => setDostPrefs(next));
  }, []);

  useEffect(() => {
    setRepoOwner(webAppSettings.githubRepoOwner);
    setRepoName(webAppSettings.githubRepoName);
  }, [webAppSettings.githubRepoOwner, webAppSettings.githubRepoName]);

  useEffect(() => {
    setFooterDraft(webAppSettings.pdfFooterSignatory);
  }, [webAppSettings.pdfFooterSignatory]);

  const fyPreview = useMemo(
    () => computeFyRolloverPreview(financialYear, items, allFinanceVouchers, allPrcOrders, allSalesDocs),
    [financialYear, items, allFinanceVouchers, allPrcOrders, allSalesDocs]
  );

  const restorePreview = useMemo(
    () => (pendingRestore ? parseBackupPreview(pendingRestore.json) : null),
    [pendingRestore]
  );

  const restoreIntegrity = useMemo(
    () => (pendingRestore ? verifyBackupBundleIntegrity(pendingRestore.json) : null),
    [pendingRestore]
  );

  const nowDate = new Date();
  const quietNow = isQuietHoursActive(
    webAppSettings.quietHoursEnabled,
    webAppSettings.quietHoursStart,
    webAppSettings.quietHoursEnd,
    nowDate.getHours() * 60 + nowDate.getMinutes()
  );

  const liveWebUrl = `https://${webAppSettings.githubRepoOwner}.github.io/${webAppSettings.githubRepoName}/`;
  const syncErrorEntries = Object.entries(syncErrors);

  const handleResetCategory = (category: SettingsResetCategory, label: string) => {
    resetWebAppSettingsCategory(category);
    notify(`Reset ${label} settings to default.`, 'success');
  };

  const handleSavePin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValidPinDigits(newPin)) {
      setPinError('PIN must be 4 to 6 numeric digits.');
      return;
    }
    if (isWeakPin(newPin)) {
      setPinError('PIN is too predictable (avoid 1234, 0000, repeated, or sequential digits).');
      return;
    }
    if (newPin !== confirmPin) {
      setPinError('Confirmation PIN does not match.');
      return;
    }
    const hashed = await hashPinHardenedWeb(newPin);
    updateWebAppSettings({ pinLockEnabled: true, pinHash: hashed });
    setPinModalOpen(false);
    setNewPin('');
    setConfirmPin('');
    setPinError(null);
    notify(`${newPin.length}-Digit App Lock PIN enabled with PBKDF2-SHA256 protection.`, 'success');
  };

  const doExportBackup = () => {
    if (!sharedWebRateLimiter.tryAcquire('backup_export_json', { minIntervalMs: 3000, maxPerWindow: 6, windowMs: 60_000 })) {
      notify('Please wait a few seconds before exporting another backup snapshot.', 'info');
      return;
    }
    const json = buildWorkspaceBackupJson();
    const integrity = verifyBackupBundleIntegrity(json);
    if (integrity.malformedDocs > 0) {
      notify(
        `Backup integrity check blocked export: ${integrity.malformedDocs} malformed record(s) found.`,
        'error'
      );
      return;
    }
    const filename = formatExportFilename(
      `GVPL_Backup_FY${financialYear}`,
      'json',
      webAppSettings.includeTimestampInFilenames,
      todayIsoDate()
    );
    downloadTextFile(filename, json, 'application/json');
    notify(
      integrity.valid
        ? `Downloaded ${filename} (Integrity verified: ${integrity.totalDocuments} docs across ${integrity.verifiedCollections} collections).`
        : `Downloaded ${filename}.`,
      'success'
    );
  };

  return (
    <div className="space-y-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-bold text-[var(--gvpl-text)]">App Settings &amp; System Control</h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Display scaling, cloud storage, GitHub updater, smart alerts, 4-digit PIN lock, print defaults &amp; validated JSON backup.
          </p>
        </div>
        <StatusBadge label={`v${APP_VERSION} • Build ${APP_BUILD_CODE}`} />
      </div>

      {/* 7-Tab Strip matching Android */}
      <div className="flex flex-wrap gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2">
        {TABS.map((tab) => {
          const active = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => {
                setActiveTab(tab.id);
                if (tab.id === 'UPDATES') setSkippedUpdate(getSkippedDesktopUpdate());
              }}
              className={`inline-flex items-center gap-1.5 min-h-[38px] px-3 py-1.5 rounded-md text-xs font-semibold transition-colors ${
                active
                  ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              {tab.icon}
              {tab.label}
            </button>
          );
        })}
      </div>

      {activeTab === 'DISPLAY' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <AppearanceThemeCard
            currentThemeMode={themeMode}
            onSyncThemeMode={setThemeMode}
          />
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Appearance &amp; Theme</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">Choose Light, Dark, or System mode and GVPL accent palette.</p>
            </div>
            <OptionChips
              label="Theme Mode"
              options={[
                { value: 'LIGHT', label: 'Light' },
                { value: 'DARK', label: 'Dark' },
                { value: 'SYSTEM', label: 'System' },
              ]}
              selected={themeMode}
              onSelect={(v) => setThemeMode(v as ThemeMode)}
            />
            <OptionChips
              label="Accent Color Palette"
              options={[
                { value: 'ROYAL_BLUE', label: 'GVPL Royal Blue' },
                { value: 'STEEL_TEAL', label: 'Steel Teal' },
                { value: 'FORGE_INDIGO', label: 'Forge Indigo' },
                { value: 'AMBER_FORGE', label: 'Amber Forge' },
              ]}
              selected={accentPalette}
              onSelect={(v) => setAccentPalette(v as AccentPalette)}
            />
            <div className="pt-2 border-t border-[var(--gvpl-border)] text-xs text-[var(--gvpl-text-sec)]">
              Live Currency Sample:{' '}
              <strong className="font-mono text-[var(--gvpl-text)]">
                {formatCurrencySetting(425680.5, webAppSettings)}
              </strong>
            </div>
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Scaling, Density &amp; Accessibility</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">Live CSS sizing applied across all ERP modules and tables.</p>
            </div>
            <div className="space-y-1">
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-[var(--gvpl-text)]">UI Zoom Scale</span>
                <span className="font-mono font-bold text-[var(--gvpl-accent)]">{Math.round(webAppSettings.uiScale * 100)}%</span>
              </div>
              <input
                type="range"
                min={0.85}
                max={1.2}
                step={0.05}
                value={webAppSettings.uiScale}
                onChange={(e) => updateWebAppSettings({ uiScale: parseFloat(e.target.value) })}
                className="w-full accent-[var(--gvpl-accent)]"
              />
            </div>
            <div className="space-y-1">
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-[var(--gvpl-text)]">Text / Font Scale</span>
                <span className="font-mono font-bold text-[var(--gvpl-accent)]">{Math.round(webAppSettings.fontScale * 100)}%</span>
              </div>
              <input
                type="range"
                min={0.85}
                max={1.25}
                step={0.05}
                value={webAppSettings.fontScale}
                onChange={(e) => updateWebAppSettings({ fontScale: parseFloat(e.target.value) })}
                className="w-full accent-[var(--gvpl-accent)]"
              />
            </div>
            <OptionChips
              label="Information Density"
              options={[
                { value: 'COMPACT', label: 'Compact' },
                { value: 'COMFORTABLE', label: 'Comfortable' },
                { value: 'SPACIOUS', label: 'Spacious' },
              ]}
              selected={webAppSettings.densityMode}
              onSelect={(v) => updateWebAppSettings({ densityMode: v as DensityMode })}
            />
            <div className="pt-1">
              <ToggleRow
                title="High-Contrast Structural Borders"
                subtitle="Crisper card and table grid lines for bright factory lighting"
                checked={webAppSettings.highContrastBorders}
                onChange={(v) => updateWebAppSettings({ highContrastBorders: v })}
              />
              <ToggleRow
                title="Compact Indian Number Format (L / Cr)"
                subtitle="Abbreviate large totals like INR 4.26 L or 1.10 Cr"
                checked={webAppSettings.showCompactNumbers}
                onChange={(v) => updateWebAppSettings({ showCompactNumbers: v })}
              />
              <ToggleRow
                title="Show Currency Decimals (.00)"
                subtitle="Display exact paise / decimal values in rates & invoices"
                checked={webAppSettings.showCurrencyDecimals}
                onChange={(v) => updateWebAppSettings({ showCurrencyDecimals: v })}
              />
              <ToggleRow
                title="Smooth UI Transitions"
                subtitle="Enable subtle screen transitions and animations"
                checked={webAppSettings.enableAnimations}
                onChange={(v) => updateWebAppSettings({ enableAnimations: v })}
              />
              <ToggleRow
                title="Compact Action Menu (Collapse Row Buttons)"
                subtitle="Collapse table row actions into a single Actions dropdown menu"
                checked={webAppSettings.compactActionMenu}
                onChange={(v) => {
                  updateWebAppSettings({ compactActionMenu: v });
                  notify(
                    v
                      ? 'Compact Action Menu enabled — row buttons collapsed into Actions menu.'
                      : 'Compact Action Menu disabled — showing full inline action buttons.',
                    'info'
                  );
                }}
              />
              <ToggleRow
                title="Show Sample & Default Data Loaders"
                subtitle="Display Load GVPL Defaults and Load Sample buttons across modules"
                checked={showSampleAndDefaultLoaders}
                onChange={(v) => {
                  setShowSampleAndDefaultLoaders(v);
                  notify(v ? 'Sample & default loaders enabled.' : 'Sample & default loaders hidden.', 'info');
                }}
              />
            </div>
            <div className="pt-2 border-t border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
              <div className="text-xs text-[var(--gvpl-text-sec)]">
                Need a quick walkthrough of modules tailored to your role?
              </div>
              <button
                type="button"
                data-testid="btn-replay-onboarding-tour"
                onClick={() => dispatchReplayOnboardingEvent()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)] text-xs font-semibold text-[var(--gvpl-text)] transition-colors"
              >
                <RotateCcw className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
                Replay Role Onboarding Tour
              </button>
            </div>
            <ResetTabBar label="Display" onReset={() => handleResetCategory('DISPLAY', 'Display & Theme')} />
          </div>
        </div>
      )}

      {activeTab === 'STORAGE' && <StorageHubSection />}

      {activeTab === 'UPDATES' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Desktop &amp; Web GitHub Updater</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Configure release repository source, check for updates, and manage skipped version alerts.
              </p>
            </div>
            <StatusBadge label={`v${APP_VERSION}`} />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-4 gap-3 text-xs">
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Version / Build</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)]">v{APP_VERSION} ({APP_BUILD_CODE})</div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Platform</div>
              <div className="font-mono font-bold uppercase text-[var(--gvpl-text)]">{detectPlatform()}</div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Release Feed</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] truncate">
                {webAppSettings.githubRepoOwner}/{webAppSettings.githubRepoName} ({DESKTOP_RELEASE_TAG})
              </div>
            </div>
            <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Last Checked</div>
              <div className="font-mono font-bold text-[var(--gvpl-text)] truncate">{webAppSettings.lastCheckedTimestamp}</div>
            </div>
          </div>

          {skippedUpdate && (
            <div className="p-3 rounded-md border border-amber-400/60 bg-amber-50 dark:bg-amber-950/40 flex flex-wrap items-center justify-between gap-2 text-xs">
              <span className="font-semibold text-amber-800 dark:text-amber-200">
                Skipped Update Reminder: v{skippedUpdate.version} (Build {skippedUpdate.buildCode})
              </span>
              <button
                type="button"
                onClick={() => {
                  clearSkippedDesktopUpdate();
                  setSkippedUpdate(null);
                  notify('Cleared skipped update version.', 'success');
                }}
                className="min-h-[36px] px-3 rounded-md border border-amber-500 text-amber-800 dark:text-amber-200 font-semibold"
              >
                Clear Skipped Version
              </button>
            </div>
          )}

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={checkingUpdate}
              onClick={() => {
                const res = validateGithubRepo(repoOwner, repoName);
                if (res.ok && res.owner && res.repo) {
                  setRepoError(null);
                  onCheckUpdate({ owner: res.owner, repo: res.repo });
                } else {
                  onCheckUpdate();
                }
              }}
              className="inline-flex items-center gap-2 min-h-[40px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-60 disabled:cursor-not-allowed"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${checkingUpdate ? 'animate-spin' : ''}`} />
              {checkingUpdate ? 'Checking GitHub...' : 'Check GitHub for Latest Release'}
            </button>
            <button
              type="button"
              onClick={() => openExternalUrl(liveWebUrl)}
              className="inline-flex items-center gap-1.5 min-h-[40px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              Open Live Web ERP
            </button>
          </div>
          <div className="p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-[11px] text-[var(--gvpl-text-sec)]">
            Desktop updates download inside the app with IPv4-first routing, byte-range auto-resume, and automatic SHA-256 mirror fallback if GitHub release-assets resets on your ISP. For instant zero-download browser access on Windows without SmartScreen/ZIP warnings, use Open Live Web ERP above.
          </div>

          <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-3">
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <Field
                label="GitHub Owner"
                value={repoOwner}
                onChange={(v) => {
                  setRepoOwner(v);
                  setRepoError(null);
                }}
                placeholder={DEFAULT_GITHUB_OWNER}
              />
              <Field
                label="Repository Name"
                value={repoName}
                onChange={(v) => {
                  setRepoName(v);
                  setRepoError(null);
                }}
                placeholder={DEFAULT_GITHUB_REPO}
              />
            </div>
            {repoError && <div className="text-xs font-medium text-rose-600 dark:text-rose-400">{repoError}</div>}
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => {
                  const res = validateGithubRepo(repoOwner, repoName);
                  if (!res.ok) {
                    setRepoError(res.errorMessage || 'Invalid repository coordinates.');
                    return;
                  }
                  setRepoError(null);
                  updateWebAppSettings({ githubRepoOwner: res.owner, githubRepoName: res.repo });
                  notify(`Saved GitHub repository source (${res.owner}/${res.repo}).`, 'success');
                }}
                className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-xs font-semibold"
              >
                Save Repo Source
              </button>
              <button
                type="button"
                onClick={() => {
                  setRepoOwner(DEFAULT_GITHUB_OWNER);
                  setRepoName(DEFAULT_GITHUB_REPO);
                  setRepoError(null);
                  updateWebAppSettings({
                    githubRepoOwner: DEFAULT_GITHUB_OWNER,
                    githubRepoName: DEFAULT_GITHUB_REPO,
                  });
                  notify('Reset GitHub repository source to default.', 'info');
                }}
                className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text-sec)]"
              >
                Reset Default Repo
              </button>
            </div>
            <ToggleRow
              title="Auto-Check Updates on Launch"
              subtitle="Silently check GitHub Releases 4 seconds after entering workspace"
              checked={webAppSettings.autoCheckUpdates}
              onChange={(v) => updateWebAppSettings({ autoCheckUpdates: v })}
            />
          </div>

          <ResetTabBar label="Updates" onReset={() => handleResetCategory('UPDATES', 'GitHub Updates')} />
        </div>
      )}

      {activeTab === 'ALERTS' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Smart Plant Exception Alerts &amp; Quiet Hours</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Control which exception categories notify you and schedule silent hours.
              </p>
            </div>
            <StatusBadge label={quietNow ? 'QUIET ACTIVE NOW' : 'ALERTS ACTIVE'} />
          </div>

          <div>
            <ToggleRow
              title="Master Smart Alerts Monitoring"
              subtitle="Enable live plant exception detection across ERP modules"
              checked={webAppSettings.alertsEnabled}
              onChange={(v) => updateWebAppSettings({ alertsEnabled: v })}
            />
            <ToggleRow
              title="Low Stock & MRP Shortage Alerts"
              subtitle="Trigger alert when item stock drops below safety threshold"
              checked={webAppSettings.alertLowStock}
              onChange={(v) => updateWebAppSettings({ alertLowStock: v })}
            />
            <div className="py-2.5 border-b border-[var(--gvpl-border)] space-y-1">
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-[var(--gvpl-text)]">Low-Stock Safety Multiplier</span>
                <span className="font-mono font-bold text-[var(--gvpl-accent)]">
                  {webAppSettings.lowStockMultiplier.toFixed(1)}x Min Stock
                </span>
              </div>
              <input
                type="range"
                min={0.5}
                max={2.5}
                step={0.25}
                value={webAppSettings.lowStockMultiplier}
                onChange={(e) => updateWebAppSettings({ lowStockMultiplier: parseFloat(e.target.value) })}
                className="w-full accent-[var(--gvpl-accent)]"
              />
            </div>
            <ToggleRow
              title="Delayed PRC & Dispatch Alerts"
              subtitle="Flag delayed route cards and pending customer dispatches"
              checked={webAppSettings.alertDelayedPrcDispatch}
              onChange={(v) => updateWebAppSettings({ alertDelayedPrcDispatch: v })}
            />
            <ToggleRow
              title="QC Hold & Hydrostatic Rejection Alerts"
              subtitle="Alert immediately when NDT or pressure test reports FAIL or HOLD"
              checked={webAppSettings.alertQcHoldReject}
              onChange={(v) => updateWebAppSettings({ alertQcHoldReject: v })}
            />
            <ToggleRow
              title="Pending Vendor Outsource Challans"
              subtitle="Track pending forging, machining, or heat-treatment job work"
              checked={webAppSettings.alertPendingOutsource}
              onChange={(v) => updateWebAppSettings({ alertPendingOutsource: v })}
            />
            <ToggleRow
              title="Open Machine Breakdown Alerts"
              subtitle="Flag unresolved CNC, VMC, or hydro-test rig breakdowns"
              checked={webAppSettings.alertMachineDowntime}
              onChange={(v) => updateWebAppSettings({ alertMachineDowntime: v })}
            />
            <ToggleRow
              title="Pending Staff RBAC Approvals"
              subtitle="Notify administrators when new employees request workspace access"
              checked={webAppSettings.alertPendingApprovals}
              onChange={(v) => updateWebAppSettings({ alertPendingApprovals: v })}
            />
            <ToggleRow
              title="Alert Sound Chime"
              subtitle="Play subtle chime for critical plant exceptions"
              checked={webAppSettings.alertSoundEnabled}
              onChange={(v) => updateWebAppSettings({ alertSoundEnabled: v })}
            />
            <ToggleRow
              title="Quiet Hours Schedule"
              subtitle={`Silence non-critical alerts between ${webAppSettings.quietHoursStart} and ${webAppSettings.quietHoursEnd}`}
              checked={webAppSettings.quietHoursEnabled}
              onChange={(v) => updateWebAppSettings({ quietHoursEnabled: v })}
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <SelectField
              label="Quiet Hours Start"
              value={webAppSettings.quietHoursStart}
              onChange={(v) => updateWebAppSettings({ quietHoursStart: v })}
              options={QUIET_HOUR_PRESETS.map((t) => ({ value: t, label: t }))}
            />
            <SelectField
              label="Quiet Hours End"
              value={webAppSettings.quietHoursEnd}
              onChange={(v) => updateWebAppSettings({ quietHoursEnd: v })}
              options={QUIET_HOUR_PRESETS.map((t) => ({ value: t, label: t }))}
            />
          </div>

          <ResetTabBar label="Alerts" onReset={() => handleResetCategory('ALERTS', 'Smart Alerts')} />
        </div>
      )}

      {activeTab === 'SECURITY' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">App Lock 4-Digit Security PIN &amp; Privacy</h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Protect shared shop-floor PCs with automatic inactivity lock and PIN gates on destructive actions or exports.
            </p>
          </div>

          <ToggleRow
            title="Enable Hardened App Lock PIN (4–6 Digits)"
            subtitle={
              webAppSettings.pinHash
                ? webAppSettings.pinHash.startsWith('v3_pbkdf2:')
                  ? 'PIN is protected with salted PBKDF2-SHA256 + brute-force lockout + Google re-auth'
                  : 'Legacy SHA-256 PIN active — Change PIN anytime to upgrade to PBKDF2-SHA256'
                : 'Set a 4 to 6 digit non-trivial PIN before enabling'
            }
            checked={webAppSettings.pinLockEnabled}
            onChange={(enable) => {
              if (enable && !webAppSettings.pinHash) {
                setNewPin('');
                setConfirmPin('');
                setPinError(null);
                setPinModalOpen(true);
              } else if (!enable && webAppSettings.pinHash) {
                runWithStepUp('Disable App Lock PIN', 'PIN_OR_REAUTH', () => {
                  updateWebAppSettings({ pinLockEnabled: false });
                  notify('App Lock PIN disabled.', 'info');
                });
              } else {
                updateWebAppSettings({ pinLockEnabled: enable });
              }
            }}
          />

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => {
                const openSetup = () => {
                  setNewPin('');
                  setConfirmPin('');
                  setPinError(null);
                  setPinModalOpen(true);
                };
                if (webAppSettings.pinHash) {
                  runWithStepUp('Change Security PIN', 'PIN_OR_REAUTH', openSetup);
                } else {
                  openSetup();
                }
              }}
              className="min-h-[40px] px-4 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-xs font-semibold"
            >
              {webAppSettings.pinHash ? 'Change PIN' : 'Set Security PIN'}
            </button>
            {webAppSettings.pinLockEnabled && webAppSettings.pinHash && (
              <button
                type="button"
                onClick={lockAppNow}
                className="inline-flex items-center gap-1.5 min-h-[40px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
              >
                <Lock className="w-3.5 h-3.5" />
                Lock App Now
              </button>
            )}
          </div>

          <OptionChips
            label="Auto-Lock Inactivity Timeout (Tab Return)"
            options={[
              { value: '0', label: 'Immediate' },
              { value: '1', label: '1 min' },
              { value: '5', label: '5 min' },
              { value: '15', label: '15 min' },
            ]}
            selected={String(webAppSettings.autoLockMinutes)}
            onSelect={(v) => updateWebAppSettings({ autoLockMinutes: parseInt(v, 10) })}
          />

          <div>
            <ToggleRow
              title="Require PIN Before Deleting Records"
              subtitle="Prompt 4-digit PIN before danger-level confirmations"
              checked={webAppSettings.requirePinForDelete}
              onChange={(v) => {
                if (!v && webAppSettings.pinLockEnabled && webAppSettings.pinHash) {
                  verifyPinOrRun(
                    'Disable Delete PIN Gate',
                    'Enter your current 4-digit PIN to turn off delete protection.',
                    () => updateWebAppSettings({ requirePinForDelete: false })
                  );
                } else {
                  updateWebAppSettings({ requirePinForDelete: v });
                }
              }}
            />
            <ToggleRow
              title="Require PIN Before Exporting Data"
              subtitle="Protect workspace JSON snapshots from unauthorized sharing"
              checked={webAppSettings.requirePinForExport}
              onChange={(v) => {
                if (!v && webAppSettings.pinLockEnabled && webAppSettings.pinHash) {
                  verifyPinOrRun(
                    'Disable Export PIN Gate',
                    'Enter your current 4-digit PIN to turn off export protection.',
                    () => updateWebAppSettings({ requirePinForExport: false })
                  );
                } else {
                  updateWebAppSettings({ requirePinForExport: v });
                }
              }}
            />
            <ToggleRow
              title="Privacy Mask for Financial Values"
              subtitle="Hide monetary totals as 'INR ****' on shared screens"
              checked={webAppSettings.maskFinancialValues}
              onChange={(v) => updateWebAppSettings({ maskFinancialValues: v })}
            />
            <ToggleRow
              title="Cloud ERP Audit Trail Logging"
              subtitle="Record user actions and backups into Firestore Audit Logs"
              checked={webAppSettings.enableAuditTrail}
              onChange={(v) => updateWebAppSettings({ enableAuditTrail: v })}
            />
          </div>

          <div className="pt-3 border-t border-[var(--gvpl-border)] flex justify-end">
            <button
              type="button"
              onClick={() => {
                void (async () => {
                  const ok = await confirmAction({
                    title: 'Sign Out?',
                    message: `Sign out of ${currentMember?.displayName || user?.displayName || 'your GVPL account'}?`,
                    confirmLabel: 'Yes, Sign Out',
                    cancelLabel: 'Cancel',
                    tone: 'danger',
                  });
                  if (ok) void signOutUser();
                })();
              }}
              className="inline-flex items-center gap-1.5 min-h-[40px] px-4 rounded-md border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-semibold hover:bg-rose-50 dark:hover:bg-rose-950/40"
            >
              <LogOut className="w-3.5 h-3.5" />
              Sign Out of Google Workspace
            </button>
          </div>

          <div className="pt-4 border-t border-[var(--gvpl-border)] space-y-3">
            <div>
              <h4 className="text-sm font-bold text-[var(--gvpl-text)]">Active Logged-In Devices &amp; Sessions</h4>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Monitor connected Android, Web, and PC sessions. Administrators can revoke remote sessions immediately.
              </p>
            </div>
            {(() => {
              const activeDevices = listActiveDeviceSessions(
                presenceSessions,
                currentSessionDocId,
                currentSessionId
              );
              if (activeDevices.length === 0) {
                return (
                  <div className="text-xs text-[var(--gvpl-text-sec)] p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                    No active device sessions reported yet.
                  </div>
                );
              }
              return (
                <div className="space-y-2">
                  {activeDevices.map((dev) => {
                    const DeviceIcon =
                      dev.platform === 'android'
                        ? Smartphone
                        : dev.platform === 'desktop'
                          ? Monitor
                          : Globe;
                    return (
                      <div
                        key={dev.docId}
                        className={`flex flex-wrap items-center justify-between gap-3 p-3 rounded-md border bg-[var(--gvpl-bg)] ${
                          dev.isCurrentDevice
                            ? 'border-[var(--gvpl-accent)]'
                            : 'border-[var(--gvpl-border)]'
                        }`}
                      >
                        <div className="flex items-center gap-3 min-w-0">
                          <DeviceIcon
                            className={`w-4 h-4 shrink-0 ${
                              dev.isOnlineNow ? 'text-[var(--gvpl-accent)]' : 'text-[var(--gvpl-text-meta)]'
                            }`}
                          />
                          <div className="min-w-0">
                            <div className="flex flex-wrap items-center gap-2">
                              <span className="text-xs font-semibold text-[var(--gvpl-text)] truncate">
                                {dev.displayName}
                              </span>
                              <StatusBadge label={formatPlatformBadgeLabel(dev.platform)} />
                            </div>
                            <div className="text-[11px] text-[var(--gvpl-text-sec)] font-mono">
                              {dev.role.toUpperCase()} &bull; Last seen {dev.lastSeenText}
                              {dev.appVersion ? ` • v${dev.appVersion}` : ''}
                            </div>
                          </div>
                        </div>
                        <div className="flex items-center gap-2">
                          {dev.isCurrentDevice ? (
                            <StatusBadge label="Current Device" />
                          ) : isAdmin ? (
                            <button
                              type="button"
                              onClick={() => {
                                runWithStepUp('Revoke Remote Session', 'STRICT_ADMIN_REAUTH', () => {
                                  void revokeRemoteSession(
                                    dev.docId,
                                    `${dev.displayName} (${formatPlatformBadgeLabel(dev.platform)})`
                                  );
                                });
                              }}
                              className="min-h-[36px] px-3 rounded-md border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-semibold hover:bg-rose-50 dark:hover:bg-rose-950/40"
                            >
                              Revoke
                            </button>
                          ) : null}
                        </div>
                      </div>
                    );
                  })}
                </div>
              );
            })()}
          </div>
        </div>
      )}

      {activeTab === 'PRINT' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Print Sheets, PDF &amp; CSV Export</h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Configure Purchase Orders, Job Challans, Hydrostatic Test Certificates, and CSV defaults.
            </p>
          </div>
          <OptionChips
            label="Default Print Paper Size"
            options={[
              { value: 'A4', label: 'ISO A4' },
              { value: 'LETTER', label: 'US Letter' },
              { value: 'THERMAL_80', label: '80mm Slip' },
            ]}
            selected={webAppSettings.pdfPaperSize}
            onSelect={(v) => updateWebAppSettings({ pdfPaperSize: v as 'A4' | 'LETTER' | 'THERMAL_80' })}
          />
          <div>
            <ToggleRow
              title="Include GVPL GSTIN & Bank Details"
              subtitle="Print GSTIN, CIN, IFSC, and bank details on PO and Dispatch PDFs"
              checked={webAppSettings.pdfIncludeGstinBank}
              onChange={(v) => updateWebAppSettings({ pdfIncludeGstinBank: v })}
            />
            <ToggleRow
              title="Include QR Traceability Block on PRC Sheets"
              subtitle="Add PRC batch/heat identifier header on printed shop-floor sheets"
              checked={webAppSettings.pdfIncludeQrHeader}
              onChange={(v) => updateWebAppSettings({ pdfIncludeQrHeader: v })}
            />
          </div>
          <div className="flex flex-col sm:flex-row gap-2 items-end">
            <div className="flex-1 w-full">
              <Field
                label="PDF Authorized Signatory Footer"
                value={footerDraft}
                onChange={setFooterDraft}
                placeholder="For Ghanshyam Valves Private Limited - Authorized Signatory"
              />
            </div>
            <button
              type="button"
              onClick={() => {
                updateWebAppSettings({ pdfFooterSignatory: footerDraft.trim() });
                notify('Saved PDF signatory footer.', 'success');
              }}
              className="min-h-[38px] px-4 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              Save Footer
            </button>
          </div>
          <OptionChips
            label="CSV Field Delimiter"
            options={[
              { value: ',', label: 'Comma (,)' },
              { value: ';', label: 'Semicolon (;)' },
            ]}
            selected={webAppSettings.csvDelimiter}
            onSelect={(v) => updateWebAppSettings({ csvDelimiter: v as ',' | ';' })}
          />
          <ToggleRow
            title="Append Date & Time to Export Filenames"
            subtitle="Avoid overwriting previous exports with timestamp suffixes"
            checked={webAppSettings.includeTimestampInFilenames}
            onChange={(v) => updateWebAppSettings({ includeTimestampInFilenames: v })}
          />
          <ResetTabBar label="Print & Export" onReset={() => handleResetCategory('PRINT', 'Print & Export')} />
        </div>
      )}

      {activeTab === 'DEFAULTS' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Regional &amp; Shop-Floor ERP Defaults</h3>
                <p className="text-xs text-[var(--gvpl-text-sec)]">
                  Pre-fill common GVPL valve factory values automatically.
                </p>
              </div>
              <OptionChips
                label="Display Currency"
                options={[
                  { value: 'INR', label: 'INR (Rs)' },
                  { value: 'USD', label: 'USD ($)' },
                  { value: 'EUR', label: 'EUR' },
                ]}
                selected={webAppSettings.currencySymbol}
                onSelect={(v) => updateWebAppSettings({ currencySymbol: v as 'INR' | 'USD' | 'EUR' })}
              />
              <OptionChips
                label="Date Format"
                options={[
                  { value: 'dd-MM-yyyy', label: 'DD-MM-YYYY' },
                  { value: 'yyyy-MM-dd', label: 'YYYY-MM-DD' },
                  { value: 'dd MMM yyyy', label: '12 Dec 2026' },
                ]}
                selected={webAppSettings.dateFormatPattern}
                onSelect={(v) => updateWebAppSettings({ dateFormatPattern: v as 'dd-MM-yyyy' | 'yyyy-MM-dd' | 'dd MMM yyyy' })}
              />
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <SelectField
                  label="Default Store Location"
                  value={webAppSettings.defaultStoreLocation}
                  onChange={(v) => updateWebAppSettings({ defaultStoreLocation: v })}
                  options={['Main Store', 'Forging Bay Store', 'Casting Yard', 'Finished Goods Store', 'Tool Crib'].map(
                    (s) => ({ value: s, label: s })
                  )}
                />
                <SelectField
                  label="Default Factory Shift"
                  value={webAppSettings.defaultShift}
                  onChange={(v) => updateWebAppSettings({ defaultShift: v })}
                  options={['Day Shift', 'Night Shift', 'General Shift', 'Shift A', 'Shift B', 'Shift C'].map((s) => ({
                    value: s,
                    label: s,
                  }))}
                />
                <SelectField
                  label="Default Valve Category"
                  value={webAppSettings.defaultValveCategory}
                  onChange={(v) => updateWebAppSettings({ defaultValveCategory: v as 'FORGED' | 'CAST' })}
                  options={[
                    { value: 'FORGED', label: 'Forged Steel' },
                    { value: 'CAST', label: 'Cast Steel' },
                  ]}
                />
                <SelectField
                  label="Default GST Rate"
                  value={webAppSettings.defaultGstPercent}
                  onChange={(v) => updateWebAppSettings({ defaultGstPercent: v as '5' | '12' | '18' | '28' })}
                  options={['5', '12', '18', '28'].map((g) => ({ value: g, label: `${g}%` }))}
                />
                <div className="sm:col-span-2">
                  <SelectField
                    label="Default Department"
                    value={webAppSettings.defaultDepartment}
                    onChange={(v) => updateWebAppSettings({ defaultDepartment: v })}
                    options={['Production', 'Machining', 'Forging', 'Quality & NDT', 'Store', 'Dispatch', 'Maintenance'].map(
                      (d) => ({ value: d, label: d })
                    )}
                  />
                </div>
              </div>
              <div>
                <ToggleRow
                  title="Auto-Generate Document Series Numbers"
                  subtitle="Pre-fill PRC, GRN, PO, and QC report numbers automatically"
                  checked={webAppSettings.autoGenerateDocNumbers}
                  onChange={(v) => updateWebAppSettings({ autoGenerateDocNumbers: v })}
                />
                <ToggleRow
                  title="Confirm Before Deleting Records"
                  subtitle="Prompt confirmation before permanent Firestore record deletion"
                  checked={webAppSettings.confirmBeforeDelete}
                  onChange={(v) => updateWebAppSettings({ confirmBeforeDelete: v })}
                />
                <ToggleRow
                  title="Strict Maker-Checker Mode"
                  subtitle="Route new SO, PO, MR/MIV, GRN, Subcontract, QC & Invoice entries to Approvals Inbox when Operator Mode is MAKER (OFF = Auto-Approve)"
                  checked={webAppSettings.strictMakerCheckerEnabled}
                  onChange={(v) => updateWebAppSettings({ strictMakerCheckerEnabled: v })}
                />
              </div>
              <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-3">
                <OptionChips
                  label="Active Operator Mode (Header Switcher)"
                  options={[
                    { value: 'APPROVER', label: 'APPROVER (Direct Post)' },
                    { value: 'MAKER', label: 'MAKER (Submit for Approval)' },
                  ]}
                  selected={webAppSettings.activeOperatorMode}
                  onSelect={(v) => updateWebAppSettings({ activeOperatorMode: v as 'MAKER' | 'APPROVER' })}
                />
                <OptionChips
                  label="Default Invoice Prefix"
                  options={[
                    { value: 'GVPL/INV/', label: 'GVPL/INV/' },
                    { value: 'GVPL/EXP/', label: 'GVPL/EXP/' },
                    { value: 'GVPL/OS/', label: 'GVPL/OS/' },
                  ]}
                  selected={webAppSettings.defaultInvoicePrefix}
                  onSelect={(v) => updateWebAppSettings({ defaultInvoicePrefix: v })}
                />
                <Field
                  label="Custom Invoice Prefix"
                  value={webAppSettings.defaultInvoicePrefix}
                  onChange={(v) => updateWebAppSettings({ defaultInvoicePrefix: v.toUpperCase() })}
                  placeholder="GVPL/INV/"
                />
                {isAdmin && (
                  <div className="pt-2 border-t border-[var(--gvpl-border)] flex items-center justify-between gap-3">
                    <div>
                      <div className="text-xs font-semibold text-[var(--gvpl-text)]">Dual Enterprise Demo Scenarios (Opt-In)</div>
                      <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                        Idempotently loads IBR 6-inch Gate Valve + Non-IBR 2-inch Gate Valve end-to-end sample data with SF7 serials, GRN-SC, and TPI IRN.
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => setDemoModalOpen(true)}
                      className="shrink-0 min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] text-xs font-bold hover:bg-[var(--gvpl-accent)] hover:text-white transition"
                    >
                      Load Demo Scenarios
                    </button>
                  </div>
                )}
              </div>
              <ResetTabBar label="ERP Defaults" onReset={() => handleResetCategory('DEFAULTS', 'Regional & ERP Defaults')} />
            </div>

            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
                  <Shield className="w-4 h-4 text-[var(--gvpl-accent)]" />
                  Live Cloud Sync &amp; AI Preferences
                </h3>
                <StatusBadge label={syncStatus === 'LIVE' ? 'ACTIVE' : syncStatus === 'ERROR' ? 'FAIL' : 'PENDING'} />
              </div>

              <div className="grid grid-cols-3 gap-2 text-center text-[11px]">
                {[
                  ['Config', configMasters.length],
                  ['Accounts', parties.length],
                  ['Items', items.length],
                  ['PRCs', prcOrders.length],
                  ['Store Txns', storeTxns.length],
                  ['Chat Msgs', teamMessages.length],
                ].map(([label, count]) => (
                  <div key={String(label)} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">{label}</div>
                    <div className="font-mono font-bold text-sm text-[var(--gvpl-text)]">{count}</div>
                  </div>
                ))}
              </div>

              <div className="text-[11px] space-y-1 text-[var(--gvpl-text-sec)]">
                <div>
                  Database Parity:{' '}
                  <strong className={isPrimaryCloudTarget ? 'text-emerald-600 dark:text-emerald-400' : 'text-amber-600 dark:text-amber-400'}>
                    {isPrimaryCloudTarget ? 'MATCHED WITH ANDROID (Primary GVPL)' : 'MISMATCH WARNING (Custom DB)'}
                  </strong>
                </div>
                <div className="font-mono">Project: {firebaseConfig?.projectId || '-'} • DB: {firebaseConfig?.databaseId || '-'}</div>
                <div>
                  Members: <strong>{members.length}</strong> • Pending Writes: <strong>{pendingSyncCount}</strong> •{' '}
                  Cache: <strong>{fromCacheCount > 0 ? `Offline (${fromCacheCount} col)` : 'Server Live'}</strong>
                </div>
                <div>
                  Last Server Sync: <span className="font-mono">{lastServerSyncAt || lastSyncedAt || 'Connecting...'}</span>
                </div>
                <div>
                  Signed in as <strong>{user?.email || '-'}</strong> ({currentMember?.role?.toUpperCase() || 'ACTIVE'})
                </div>
              </div>

              {syncErrorEntries.length > 0 && (
                <div className="p-2.5 rounded bg-rose-50 dark:bg-rose-950/60 border border-rose-300 dark:border-rose-800 text-[11px] text-rose-700 dark:text-rose-200 space-y-1">
                  {syncErrorEntries.map(([col, err]) => (
                    <div key={col} className="truncate">
                      <strong>{col}:</strong> {err}
                    </div>
                  ))}
                </div>
              )}

              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() => void resyncAll()}
                  className="inline-flex items-center gap-1.5 min-h-[38px] px-3 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-xs font-semibold"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  Force Re-Sync
                </button>
                <button
                  type="button"
                  onClick={() => void clearLocalCacheAndReload()}
                  className="min-h-[38px] px-3 rounded-md border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 text-xs font-semibold"
                >
                  Clear Local Cache
                </button>
                {!isPrimaryCloudTarget && (
                  <button
                    type="button"
                    onClick={() => void resetToPrimaryCloudConfig()}
                    className="min-h-[38px] px-3 rounded-md bg-amber-600 text-white text-xs font-semibold"
                  >
                    Primary GVPL Cloud
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    void (async () => {
                      const ok = await confirmAction({
                        title: 'Reset Local Firebase Config?',
                        message: 'Clear locally saved Firebase Web Config and reopen setup?',
                        confirmLabel: 'Yes, Reset',
                        cancelLabel: 'Cancel',
                        tone: 'danger',
                      });
                      if (ok) {
                        clearStoredFirebaseConfig();
                        window.location.reload();
                      }
                    })();
                  }}
                  className="min-h-[38px] px-3 rounded-md border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-semibold"
                >
                  Reset Local Firebase Config
                </button>
              </div>

              <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-2.5 text-xs">
                <div className="font-semibold text-[var(--gvpl-text)] flex items-center gap-1.5">
                  <KeyRound className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
                  AI Output Language &amp; Active Source
                </div>
                <select
                  aria-label="Preferred AI Output Language"
                  value={dostPrefs.language || 'AUTO'}
                  onChange={(e) => {
                    const language = e.target.value as ScreenCopilotLanguage;
                    const next = { ...dostPrefs, language };
                    setDostPrefs(next);
                    saveDostPrefs(next);
                    const opt = AI_LANGUAGE_OPTIONS.find((o) => o.value === language);
                    notify(`AI Output Language set to ${opt?.label || language}.`, 'success');
                  }}
                  className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
                >
                  {AI_LANGUAGE_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Active AI Source: <strong>{aiSettingsStatus.resolved.sourceLabel}</strong> • Model:{' '}
                  <span className="font-mono">{aiSettingsStatus.resolved.model}</span>
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => setDestination('AI_SETTINGS')}
                    className="inline-flex items-center gap-1.5 min-h-[36px] px-3 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
                  >
                    <KeyRound className="w-3.5 h-3.5" />
                    AI Settings
                  </button>
                  <button
                    type="button"
                    onClick={() => setDestination('AI_ASSISTANT')}
                    className="inline-flex items-center gap-1.5 min-h-[36px] px-3 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
                  >
                    <Bot className="w-3.5 h-3.5" />
                    AI Agent
                  </button>
                  <button
                    type="button"
                    onClick={() => setAutoFixOpen(true)}
                    className="inline-flex items-center gap-1.5 min-h-[36px] px-3 rounded-md border border-amber-300 bg-amber-50 text-amber-800 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200 text-xs font-semibold"
                  >
                    <Wrench className="w-3.5 h-3.5" />
                    Auto-Fix Scan
                  </button>
                </div>
              </div>
            </div>
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Full Workspace JSON Backup &amp; Restore</h3>
                <p className="text-xs text-[var(--gvpl-text-sec)]">
                  Export a complete snapshot or validate and preview collection counts before restoring (Admin).
                </p>
              </div>
              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() => {
                    if (webAppSettings.pinLockEnabled && webAppSettings.pinHash && webAppSettings.requirePinForExport) {
                      verifyPinOrRun(
                        'Verify PIN to Export Backup',
                        'Enter your 4-digit security PIN before downloading the workspace JSON backup.',
                        doExportBackup
                      );
                    } else {
                      doExportBackup();
                    }
                  }}
                  className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
                >
                  <Download className="w-3.5 h-3.5" />
                  Download Backup JSON
                </button>
                {isAdmin && (
                  <label className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 rounded-md border border-amber-400 text-amber-700 dark:text-amber-300 bg-amber-50 dark:bg-amber-950/40 text-xs font-semibold cursor-pointer">
                    Preview &amp; Restore JSON (Admin)
                    <input
                      type="file"
                      accept=".json,application/json"
                      className="hidden"
                      onChange={(e) => {
                        const file = e.target.files?.[0];
                        e.target.value = '';
                        if (!file) return;
                        void file.arrayBuffer().then((buf) => {
                          const bytes = new Uint8Array(buf);
                          const check = validateUploadFile({
                            fileName: file.name,
                            mimeType: file.type,
                            bytes,
                            allowedKinds: ['JSON'],
                            maxBytes: 32 * 1024 * 1024,
                          });
                          if (!check.valid) {
                            notify(check.reason, 'error');
                            return;
                          }
                          const text = new TextDecoder('utf-8').decode(bytes);
                          setPendingRestore({ fileName: file.name, json: text });
                        });
                      }}
                    />
                  </label>
                )}
                {isAdmin && (
                  <button
                    type="button"
                    onClick={() => {
                      setGoLiveIncludeMasters(false);
                      setGoLiveConfirmText('');
                      setGoLiveModalOpen(true);
                    }}
                    className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 rounded-md border border-rose-400 text-rose-700 dark:text-rose-300 bg-rose-50 dark:bg-rose-950/40 text-xs font-semibold"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    Go-Live Cleanup (Admin)
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    void (async () => {
                      const ok = await confirmAction({
                        title: 'Reset General App Preferences?',
                        message:
                          'Resets Display, Update, Alert, Print, and ERP defaults back to factory values. Your active 4-digit PIN lock, cloud connection, and Firestore data stay safely preserved.',
                        confirmLabel: 'Reset Safe Defaults',
                        cancelLabel: 'Cancel',
                        tone: 'warning',
                      });
                      if (ok) handleResetCategory('ALL_SAFE', 'General Preferences');
                    })();
                  }}
                  className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  Safe Global Reset
                </button>
              </div>
            </div>

            <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Financial Year Closing &amp; Rollover</h3>
                  <p className="text-xs text-[var(--gvpl-text-sec)]">
                    Carry forward stock valuation &amp; open balances to FY {fyPreview.nextFy}.
                  </p>
                </div>
                <StatusBadge label={`FY ${fyPreview.currentFy}`} />
              </div>
              <div className="grid grid-cols-2 gap-2 text-xs font-mono">
                <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] text-[var(--gvpl-text-sec)]">Stock ({fyPreview.stockItemCount} items)</div>
                  <div className="font-bold">INR {fmtInr(fyPreview.totalClosingStockValue)}</div>
                </div>
                <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] text-[var(--gvpl-text-sec)]">Open WIP / SOs</div>
                  <div className="font-bold">{fyPreview.openPrcCount} PRCs • {fyPreview.openSalesOrderCount} SOs</div>
                </div>
                <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] text-[var(--gvpl-text-sec)]">Receivables ({fyPreview.receivablePartyCount})</div>
                  <div className="font-bold text-emerald-600">INR {fmtInr(fyPreview.totalReceivableCarryForward)}</div>
                </div>
                <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                  <div className="text-[10px] text-[var(--gvpl-text-sec)]">Payables ({fyPreview.payablePartyCount})</div>
                  <div className="font-bold text-amber-600">INR {fmtInr(fyPreview.totalPayableCarryForward)}</div>
                </div>
              </div>
              {isAdmin && (
                <button
                  type="button"
                  onClick={() => {
                    void (async () => {
                      const ok = await confirmAction({
                        title: 'Execute Financial Year Rollover?',
                        message: `Roll over from FY ${fyPreview.currentFy} to FY ${fyPreview.nextFy}? Closing stock INR ${fmtInr(fyPreview.totalClosingStockValue)} and open balances will carry forward.`,
                        confirmLabel: 'Yes, Roll Over FY',
                        cancelLabel: 'Cancel',
                        tone: 'warning',
                      });
                      if (ok) {
                        runWithStepUp('Execute Financial Year Rollover', 'STRICT_ADMIN_REAUTH', () => {
                          void executeFyCarryForward(fyPreview.nextFy);
                        });
                      }
                    })();
                  }}
                  className="w-full min-h-[38px] px-3.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold"
                >
                  Roll Over FY {fyPreview.currentFy} to FY {fyPreview.nextFy} (Admin)
                </button>
              )}
            </div>
          </div>
          <AdminDiagnosticsPanel />
        </div>
      )}

      {/* Set / Change Hardened 4-6 Digit PIN Modal */}
      <Modal
        open={pinModalOpen}
        onClose={() => setPinModalOpen(false)}
        title="Set Security PIN (4–6 Digits)"
        maxWidthClass="max-w-sm"
      >
        <form onSubmit={(e) => void handleSavePin(e)} className="space-y-3">
          <Field
            label="New Security PIN (4 to 6 digits)"
            value={newPin}
            onChange={(v) => {
              setNewPin(v.replace(/\D/g, '').slice(0, 6));
              setPinError(null);
            }}
            type="password"
            placeholder="e.g. 294716"
          />
          <Field
            label="Confirm Security PIN"
            value={confirmPin}
            onChange={(v) => {
              setConfirmPin(v.replace(/\D/g, '').slice(0, 6));
              setPinError(null);
            }}
            type="password"
            placeholder="Re-enter 4 to 6 digits"
          />
          <p className="text-[11px] text-[var(--gvpl-text-meta)]">
            Stored with salted PBKDF2-SHA256 (120,000 rounds). Repeated or sequential PINs like 1234 or 0000 are blocked.
          </p>
          {pinError && <div className="text-xs font-medium text-rose-600 dark:text-rose-400">{pinError}</div>}
          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setPinModalOpen(false)}
              className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="min-h-[38px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold"
            >
              Save PIN
            </button>
          </div>
        </form>
      </Modal>

      {/* Backup Schema Validation & Collection Count Preview Modal */}
      <Modal
        open={pendingRestore !== null}
        onClose={() => setPendingRestore(null)}
        title={restorePreview?.ok ? 'Preview & Restore JSON Backup' : 'Invalid Backup File'}
        maxWidthClass="max-w-lg"
      >
        {pendingRestore && restorePreview && (
          <div className="space-y-3 text-xs">
            <div className="text-[var(--gvpl-text-sec)]">
              File: <strong className="font-mono text-[var(--gvpl-text)]">{pendingRestore.fileName}</strong>
            </div>
            {!restorePreview.ok ? (
              <div className="p-3 rounded-md border border-rose-300 bg-rose-50 dark:bg-rose-950/50 dark:border-rose-800 text-rose-700 dark:text-rose-200 space-y-1">
                <StatusBadge label="VALIDATION FAILED" />
                <div>{restorePreview.errorMessage || 'Selected JSON does not match GVPL Nexus ERP backup format.'}</div>
              </div>
            ) : (
              <>
                <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <StatusBadge label={restoreIntegrity?.malformedDocs ? 'ROW ERRORS FOUND' : 'SCHEMA VALIDATED'} />
                  <span className="font-mono">
                    <strong>{restorePreview.totalDocuments}</strong> restorable docs •{' '}
                    {restorePreview.schemaVersion || 'Legacy'}
                  </span>
                </div>
                {restoreIntegrity && restoreIntegrity.errors.length > 0 && (
                  <div className="p-2.5 rounded-md border border-rose-300 bg-rose-50 dark:bg-rose-950/50 dark:border-rose-800 text-rose-700 dark:text-rose-200 space-y-1">
                    {restoreIntegrity.errors.slice(0, 5).map((errLine, idx) => (
                      <div key={idx}>{errLine}</div>
                    ))}
                  </div>
                )}
                {restorePreview.exportedAt && (
                  <div className="text-[var(--gvpl-text-sec)] font-mono">
                    Exported At: {restorePreview.exportedAt}
                  </div>
                )}
                {restorePreview.warnings.length > 0 && (
                  <div className="p-2.5 rounded-md border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 text-amber-800 dark:text-amber-200 space-y-1">
                    {restorePreview.warnings.slice(0, 5).map((w, i) => (
                      <div key={i}>{w}</div>
                    ))}
                  </div>
                )}
                <div className="max-h-56 overflow-y-auto rounded-md border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)]">
                  {restorePreview.collections.map((c) => (
                    <div key={c.name} className="px-3 py-1.5 flex items-center justify-between font-mono">
                      <span className={c.recognized ? 'text-[var(--gvpl-text)]' : 'text-[var(--gvpl-text-meta)]'}>
                        {c.recognized ? c.name : `${c.name} (ignored)`}
                      </span>
                      <span className={c.recognized ? 'font-bold text-[var(--gvpl-accent)]' : 'text-[var(--gvpl-text-meta)]'}>
                        {c.count}
                      </span>
                    </div>
                  ))}
                </div>
              </>
            )}
            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setPendingRestore(null)}
                className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={!restorePreview.ok || (restoreIntegrity !== null && !restoreIntegrity.valid)}
                onClick={() => {
                  const json = pendingRestore.json;
                  setPendingRestore(null);
                  runWithStepUp('Restore Workspace JSON Backup', 'STRICT_ADMIN_REAUTH', () => {
                    void restoreWorkspaceBackupJson(json);
                  });
                }}
                className="min-h-[38px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold disabled:opacity-40"
              >
                Restore Now
              </button>
            </div>
          </div>
        )}
      </Modal>

      {/* Go-Live Cleanup Modal */}
      <Modal
        open={goLiveModalOpen}
        onClose={() => {
          if (!clearingGoLive) setGoLiveModalOpen(false);
        }}
        title="Company Go-Live: Clear Test & Completed Data"
        maxWidthClass="max-w-lg"
      >
        <div className="space-y-4">
          <p className="text-xs text-[var(--gvpl-text-sec)] leading-relaxed">
            Deletes all test &amp; completed entries across Sales, Purchase, Store, Production, Quality, IBR, HR &amp; Finance,
            resets Item stock counters to <strong>0</strong>, and hides sample loaders. Company Info, Staff Logins &amp; immutable Audit Trail remain 100% safe.
          </p>
          <label className="flex items-start gap-2.5 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] cursor-pointer text-xs text-[var(--gvpl-text)]">
            <input
              type="checkbox"
              checked={goLiveIncludeMasters}
              onChange={(e) => setGoLiveIncludeMasters(e.target.checked)}
              className="mt-0.5"
            />
            <span>
              <strong>Also delete Items, Parties, Employees &amp; Config Masters</strong> (Full Reset)
            </span>
          </label>
          <Field
            label="Type CLEAR to confirm"
            value={goLiveConfirmText}
            onChange={setGoLiveConfirmText}
            placeholder="CLEAR"
          />
          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              disabled={clearingGoLive}
              onClick={() => setGoLiveModalOpen(false)}
              className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={clearingGoLive || goLiveConfirmText.trim().toUpperCase() !== 'CLEAR'}
              onClick={() => {
                const includeMasters = goLiveIncludeMasters;
                setGoLiveModalOpen(false);
                runWithStepUp('Go-Live Cleanup', 'STRICT_ADMIN_REAUTH', () => {
                  setClearingGoLive(true);
                  void clearWorkspaceForGoLive(includeMasters).finally(() => {
                    setClearingGoLive(false);
                  });
                });
              }}
              className="min-h-[38px] px-4 rounded-md bg-rose-600 text-white text-xs font-bold disabled:opacity-40"
            >
              {clearingGoLive ? 'Clearing Cloud Data...' : 'Clear Data for Go-Live'}
            </button>
          </div>
        </div>
      </Modal>

      <Modal
        open={demoModalOpen}
        onClose={() => {
          if (!loadingDemo) setDemoModalOpen(false);
        }}
        title="Load Dual Enterprise Demo Scenarios?"
        maxWidthClass="max-w-lg"
      >
        <div className="space-y-4">
          <p className="text-xs text-[var(--gvpl-text-sec)] leading-relaxed">
            This writes idempotent demo records (doc IDs prefixed with <span className="font-mono">demo_</span>) across 10 existing collections for both the IBR 6-inch Gate Valve and Non-IBR 2-inch Gate Valve workflows. Existing live records will not be modified or deleted.
          </p>
          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              disabled={loadingDemo}
              onClick={() => setDemoModalOpen(false)}
              className="min-h-[38px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={loadingDemo}
              onClick={() => {
                setLoadingDemo(true);
                void loadEnterpriseDemoScenario().finally(() => {
                  setLoadingDemo(false);
                  setDemoModalOpen(false);
                });
              }}
              className="min-h-[38px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold disabled:opacity-40"
            >
              {loadingDemo ? 'Loading Demo Data...' : 'Load Demo Scenarios'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
