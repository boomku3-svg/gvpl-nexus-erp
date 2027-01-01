import React, { useEffect, useState } from 'react';
import { Check, Monitor, Moon, RefreshCw, Sun } from 'lucide-react';
import { Modal } from './UiPrimitives';
import type { ThemeMode } from '../types/erp';
import {
  applyUiThemeAttributesToRoot,
  hasPendingThemeChange,
  loadUiThemePreference,
  saveUiThemePreference,
  triggerCleanAppRestart,
  type GlassColorMode,
  type UiThemeId,
  type UiThemePreference,
} from '../lib/themeManager';

const PREFS_STORAGE_KEY = 'gvpl_web_prefs_v1';

function syncLegacyPrefsThemeMode(nextThemeMode: ThemeMode): void {
  if (typeof window === 'undefined') return;
  try {
    const raw = window.localStorage.getItem(PREFS_STORAGE_KEY);
    const parsed = raw ? (JSON.parse(raw) as Record<string, unknown>) : {};
    window.localStorage.setItem(
      PREFS_STORAGE_KEY,
      JSON.stringify({
        ...parsed,
        themeMode: nextThemeMode,
      })
    );
  } catch {
    // ignore storage errors
  }
}

const ThemeThumbnailPreview: React.FC<{
  variant: 'default' | 'glass-light' | 'glass-dark';
  active: boolean;
  label: string;
}> = ({ variant, active, label }) => {
  const isDark = variant === 'glass-dark';
  const isGlassLight = variant === 'glass-light';

  return (
    <div
      className={`rounded-lg border p-2.5 text-left transition-colors ${
        active
          ? 'border-[#2563EB] ring-2 ring-[#2563EB]/25'
          : 'border-[var(--gvpl-border)]'
      }`}
      aria-label={`${label} preview`}
    >
      <div
        className="relative h-20 w-full overflow-hidden rounded-md border p-2"
        style={{
          background: isDark
            ? 'linear-gradient(135deg, #0B0F17 0%, #111318 65%, #172554 100%)'
            : isGlassLight
            ? 'linear-gradient(135deg, #F8FAFC 0%, #EFF6FF 55%, #EEF2FF 100%)'
            : '#F4F6F9',
          borderColor: isDark
            ? 'rgba(255, 255, 255, 0.16)'
            : 'rgba(15, 23, 42, 0.10)',
        }}
      >
        <div
          className="flex h-3.5 items-center justify-between rounded px-1.5"
          style={{
            background: isDark
              ? 'rgba(255, 255, 255, 0.12)'
              : isGlassLight
              ? 'rgba(255, 255, 255, 0.78)'
              : '#FFFFFF',
            border: isDark
              ? '1px solid rgba(255, 255, 255, 0.24)'
              : '1px solid rgba(15, 23, 42, 0.08)',
          }}
        >
          <span
            className="h-1.5 w-8 rounded-full"
            style={{ backgroundColor: isDark ? '#F3F4F6' : '#111827', opacity: 0.75 }}
          />
          <span
            className="h-1.5 w-3 rounded-full"
            style={{ backgroundColor: variant === 'default' ? '#0052CC' : '#2563EB' }}
          />
        </div>
        <div className="mt-1.5 grid grid-cols-3 gap-1.5">
          <div
            className="col-span-1 h-10 rounded"
            style={{
              background: isDark
                ? 'rgba(255, 255, 255, 0.12)'
                : isGlassLight
                ? 'rgba(255, 255, 255, 0.72)'
                : '#FFFFFF',
              border: isDark
                ? '1px solid rgba(255, 255, 255, 0.22)'
                : '1px solid rgba(15, 23, 42, 0.08)',
            }}
          />
          <div
            className="col-span-2 flex h-10 flex-col justify-between rounded p-1.5"
            style={{
              background: isDark
                ? 'rgba(255, 255, 255, 0.12)'
                : isGlassLight
                ? 'rgba(255, 255, 255, 0.72)'
                : '#FFFFFF',
              border: isDark
                ? '1px solid rgba(255, 255, 255, 0.22)'
                : '1px solid rgba(15, 23, 42, 0.08)',
            }}
          >
            <div
              className="h-1.5 w-12 rounded-full"
              style={{ backgroundColor: isDark ? '#F3F4F6' : '#111827', opacity: 0.8 }}
            />
            <div className="flex items-center justify-between gap-1">
              <div
                className="h-1.5 w-9 rounded-full"
                style={{ backgroundColor: isDark ? '#9CA3AF' : '#4B5563', opacity: 0.7 }}
              />
              <div
                className="h-2.5 w-5 rounded"
                style={{ backgroundColor: variant === 'default' ? '#0052CC' : '#2563EB' }}
              />
            </div>
          </div>
        </div>
      </div>
      <div className="mt-2 flex items-center justify-between gap-1.5">
        <span className="text-xs font-semibold text-[var(--gvpl-text)]">{label}</span>
        {active && (
          <span className="inline-flex h-4 w-4 items-center justify-center rounded-full bg-[#2563EB] text-white">
            <Check className="h-2.5 w-2.5" strokeWidth={2} />
          </span>
        )}
      </div>
    </div>
  );
};

export const AppearanceThemeCard: React.FC<{
  currentThemeMode: ThemeMode;
  onSyncThemeMode: (mode: ThemeMode) => void;
}> = ({ currentThemeMode, onSyncThemeMode }) => {
  const [activePref, setActivePref] = useState<UiThemePreference>(() =>
    loadUiThemePreference(currentThemeMode)
  );
  const [pendingTheme, setPendingTheme] = useState<UiThemeId>(activePref.uiTheme);
  const [pendingColorMode, setPendingColorMode] = useState<GlassColorMode>(activePref.colorMode);
  const [confirmOpen, setConfirmOpen] = useState(false);

  // Sync active status if the top-bar Sun/Moon quick toggle updates Glass Light/Dark
  useEffect(() => {
    const latest = loadUiThemePreference(currentThemeMode);
    if (latest.uiTheme === activePref.uiTheme && latest.colorMode === activePref.colorMode) {
      return;
    }
    if (pendingTheme === activePref.uiTheme && pendingColorMode === activePref.colorMode) {
      setPendingTheme(latest.uiTheme);
      setPendingColorMode(latest.colorMode);
    }
    setActivePref(latest);
  }, [currentThemeMode, activePref, pendingTheme, pendingColorMode]);

  const stagedPref: UiThemePreference = {
    uiTheme: pendingTheme,
    colorMode: pendingColorMode,
  };
  const isDirty = hasPendingThemeChange(activePref, stagedPref);

  const handleConfirmApplyAndRestart = () => {
    const saved = saveUiThemePreference(stagedPref);
    applyUiThemeAttributesToRoot(saved);
    if (saved.uiTheme === 'apple-glass') {
      const nextMode: ThemeMode = saved.colorMode === 'dark' ? 'DARK' : 'LIGHT';
      syncLegacyPrefsThemeMode(nextMode);
      onSyncThemeMode(nextMode);
    }
    setActivePref(saved);
    setConfirmOpen(false);
    triggerCleanAppRestart();
  };

  return (
    <>
      <div
        className="ag-glass-card ag-glass-card-lg ag-theme-controls rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4 lg:col-span-2"
        data-testid="appearance-interface-theme-card"
      >
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1 text-left">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              Appearance / Interface Theme
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Choose between the classic GVPL ERP interface or the optional Apple / Linear Glass UI. Applying a theme restarts the app cleanly so every screen loads consistently.
            </p>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1 text-xs font-semibold text-[var(--gvpl-text)]">
            <Monitor className="h-3.5 w-3.5" strokeWidth={1.5} />
            Active:{' '}
            {activePref.uiTheme === 'apple-glass'
              ? `Apple / Linear Glass (${activePref.colorMode === 'dark' ? 'Dark' : 'Light'})`
              : 'Default ERP Theme'}
          </span>
        </div>

        {/* Theme Option Cards */}
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
          <button
            type="button"
            data-testid="theme-choice-default"
            onClick={() => setPendingTheme('default')}
            className={`flex min-h-[44px] flex-col items-start justify-between rounded-lg border p-4 text-left transition-colors ${
              pendingTheme === 'default'
                ? 'border-[#2563EB] bg-[#2563EB]/5 ring-1 ring-[#2563EB]'
                : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[#2563EB]/60'
            }`}
          >
            <div className="flex w-full items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <svg
                  className="h-4 w-4 text-[var(--gvpl-text)]"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth={1.5}
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  aria-hidden="true"
                >
                  <rect x="3" y="4" width="18" height="16" rx="2" />
                  <path d="M9 4v16" />
                  <path d="M3 10h18" />
                </svg>
                <span className="text-sm font-semibold text-[var(--gvpl-text)]">
                  Default ERP Theme
                </span>
              </div>
              {pendingTheme === 'default' && (
                <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-[#2563EB] text-white">
                  <Check className="h-3 w-3" strokeWidth={2} />
                </span>
              )}
            </div>
            <p className="mt-1.5 text-xs text-[var(--gvpl-text-sec)]">
              Original GVPL industrial layout, color palettes, and compact density with zero CSS changes.
            </p>
          </button>

          <button
            type="button"
            data-testid="theme-choice-apple-glass"
            onClick={() => setPendingTheme('apple-glass')}
            className={`flex min-h-[44px] flex-col items-start justify-between rounded-lg border p-4 text-left transition-colors ${
              pendingTheme === 'apple-glass'
                ? 'border-[#2563EB] bg-[#2563EB]/5 ring-1 ring-[#2563EB]'
                : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[#2563EB]/60'
            }`}
          >
            <div className="flex w-full items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <svg
                  className="h-4 w-4 text-[#2563EB]"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth={1.5}
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  aria-hidden="true"
                >
                  <rect x="4" y="4" width="16" height="16" rx="4" />
                  <path d="M8 9h8" />
                  <path d="M8 14h5" />
                </svg>
                <span className="text-sm font-semibold text-[var(--gvpl-text)]">
                  Apple / Linear Glass UI
                </span>
              </div>
              {pendingTheme === 'apple-glass' && (
                <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-[#2563EB] text-white">
                  <Check className="h-3 w-3" strokeWidth={2} />
                </span>
              )}
            </div>
            <p className="mt-1.5 text-xs text-[var(--gvpl-text-sec)]">
              Crisp Inter typography, 8px spacing rhythm, single Apple Blue accent, and selective frosted glass chrome &amp; cards.
            </p>
          </button>
        </div>

        {/* Light / Dark Mode Sub-Toggle when Apple / Linear Glass UI is selected */}
        {pendingTheme === 'apple-glass' && (
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
            <div className="text-left">
              <div className="text-xs font-semibold text-[var(--gvpl-text)]">
                Glass Color Mode
              </div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                Identical 8px layout geometry across Light and Dark surfaces.
              </div>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                data-testid="glass-mode-light"
                onClick={() => setPendingColorMode('light')}
                className={`inline-flex min-h-[44px] items-center gap-1.5 rounded-md border px-3.5 py-2 text-xs font-semibold transition-colors ${
                  pendingColorMode === 'light'
                    ? 'border-[#2563EB] bg-[#2563EB] text-white'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[#2563EB]'
                }`}
              >
                <Sun className="h-3.5 w-3.5" strokeWidth={1.5} />
                Light Mode
              </button>
              <button
                type="button"
                data-testid="glass-mode-dark"
                onClick={() => setPendingColorMode('dark')}
                className={`inline-flex min-h-[44px] items-center gap-1.5 rounded-md border px-3.5 py-2 text-xs font-semibold transition-colors ${
                  pendingColorMode === 'dark'
                    ? 'border-[#2563EB] bg-[#2563EB] text-white'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[#2563EB]'
                }`}
              >
                <Moon className="h-3.5 w-3.5" strokeWidth={1.5} />
                Dark Mode
              </button>
            </div>
          </div>
        )}

        {/* Mini Visual Preview Swatches */}
        <div className="space-y-1.5">
          <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
            Visual Preview
          </div>
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <button
              type="button"
              onClick={() => setPendingTheme('default')}
              className="w-full rounded-lg focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#2563EB]"
            >
              <ThemeThumbnailPreview
                variant="default"
                active={pendingTheme === 'default'}
                label="Default ERP"
              />
            </button>
            <button
              type="button"
              onClick={() => {
                setPendingTheme('apple-glass');
                setPendingColorMode('light');
              }}
              className="w-full rounded-lg focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#2563EB]"
            >
              <ThemeThumbnailPreview
                variant="glass-light"
                active={pendingTheme === 'apple-glass' && pendingColorMode === 'light'}
                label="Glass Light"
              />
            </button>
            <button
              type="button"
              onClick={() => {
                setPendingTheme('apple-glass');
                setPendingColorMode('dark');
              }}
              className="w-full rounded-lg focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#2563EB]"
            >
              <ThemeThumbnailPreview
                variant="glass-dark"
                active={pendingTheme === 'apple-glass' && pendingColorMode === 'dark'}
                label="Glass Dark"
              />
            </button>
          </div>
        </div>

        {/* Staged Action Footer */}
        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--gvpl-border)] pt-3">
          <span className="text-xs text-[var(--gvpl-text-sec)]">
            {isDirty
              ? `Ready to apply: ${
                  pendingTheme === 'apple-glass'
                    ? `Apple / Linear Glass UI (${pendingColorMode === 'dark' ? 'Dark Mode' : 'Light Mode'})`
                    : 'Default ERP Theme'
                }`
              : 'Select a different theme or color mode above to enable Apply & Restart.'}
          </span>
          <button
            type="button"
            data-testid="apply-restart-theme-btn"
            disabled={!isDirty}
            onClick={() => setConfirmOpen(true)}
            className="ag-primary-cta inline-flex min-h-[44px] items-center gap-2 rounded-md border border-[#2563EB] bg-[#2563EB] px-4 py-2 text-xs font-semibold text-white hover:bg-[#1D4ED8] disabled:cursor-not-allowed disabled:opacity-50"
          >
            <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.5} />
            Apply &amp; Restart App
          </button>
        </div>
      </div>

      {/* Confirmation Dialog before Restart */}
      <Modal
        open={confirmOpen}
        title="Apply Theme & Restart App"
        subtitle="Safe Theme Switch Confirmation"
        maxWidthClass="max-w-md"
        onClose={() => setConfirmOpen(false)}
        footer={
          <div className="flex items-center justify-end gap-2">
            <button
              type="button"
              data-testid="cancel-theme-restart-btn"
              onClick={() => setConfirmOpen(false)}
              className="min-h-[44px] rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-4 py-2 text-xs font-semibold text-[var(--gvpl-text)] hover:border-[#2563EB]"
            >
              Cancel
            </button>
            <button
              type="button"
              data-testid="confirm-theme-restart-btn"
              onClick={handleConfirmApplyAndRestart}
              className="ag-primary-cta inline-flex min-h-[44px] items-center gap-1.5 rounded-md border border-[#2563EB] bg-[#2563EB] px-4 py-2 text-xs font-semibold text-white hover:bg-[#1D4ED8]"
            >
              <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.5} />
              Continue &amp; Restart
            </button>
          </div>
        }
      >
        <p className="text-sm leading-relaxed text-[var(--gvpl-text)]">
          Applying the new theme will restart the application to ensure all screens load cleanly. Any unsaved form changes will be lost. Continue?
        </p>
      </Modal>
    </>
  );
};
