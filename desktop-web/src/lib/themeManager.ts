import type { ThemeMode } from '../types/erp';

export type UiThemeId = 'default' | 'apple-glass';
export type GlassColorMode = 'light' | 'dark';

export interface UiThemePreference {
  uiTheme: UiThemeId;
  colorMode: GlassColorMode;
}

export const UI_THEME_STORAGE_KEY = 'gvpl_ui_theme_v1';

export const DEFAULT_UI_THEME_PREFERENCE: UiThemePreference = {
  uiTheme: 'default',
  colorMode: 'light',
};

export function normalizeUiThemePreference(
  raw: Partial<UiThemePreference> | null | undefined,
  fallbackColorMode: GlassColorMode = 'light'
): UiThemePreference {
  if (!raw || raw.uiTheme !== 'apple-glass') {
    const colorMode: GlassColorMode =
      raw?.colorMode === 'dark' || raw?.colorMode === 'light' ? raw.colorMode : fallbackColorMode;
    return {
      uiTheme: 'default',
      colorMode,
    };
  }
  const colorMode: GlassColorMode =
    raw.colorMode === 'dark' || raw.colorMode === 'light' ? raw.colorMode : fallbackColorMode;
  return {
    uiTheme: 'apple-glass',
    colorMode,
  };
}

export function loadUiThemePreference(fallbackThemeMode?: ThemeMode): UiThemePreference {
  const fallbackMode: GlassColorMode = fallbackThemeMode === 'DARK' ? 'dark' : 'light';
  if (typeof window === 'undefined') {
    return { ...DEFAULT_UI_THEME_PREFERENCE, colorMode: fallbackMode };
  }
  try {
    const raw = window.localStorage.getItem(UI_THEME_STORAGE_KEY);
    if (!raw) {
      return { ...DEFAULT_UI_THEME_PREFERENCE, colorMode: fallbackMode };
    }
    const parsed = JSON.parse(raw) as Partial<UiThemePreference>;
    return normalizeUiThemePreference(parsed, fallbackMode);
  } catch {
    return { ...DEFAULT_UI_THEME_PREFERENCE, colorMode: fallbackMode };
  }
}

export function saveUiThemePreference(pref: UiThemePreference): UiThemePreference {
  const normalized = normalizeUiThemePreference(pref);
  if (typeof window !== 'undefined') {
    try {
      if (normalized.uiTheme === 'default') {
        window.localStorage.removeItem(UI_THEME_STORAGE_KEY);
      } else {
        window.localStorage.setItem(UI_THEME_STORAGE_KEY, JSON.stringify(normalized));
      }
    } catch {
      // ignore storage quota errors
    }
  }
  return normalized;
}

export function hasPendingThemeChange(
  active: UiThemePreference,
  staged: UiThemePreference
): boolean {
  if (active.uiTheme !== staged.uiTheme) return true;
  if (active.uiTheme === 'apple-glass' && active.colorMode !== staged.colorMode) return true;
  return false;
}

export function applyUiThemeAttributesToRoot(
  pref: UiThemePreference,
  rootElement?: HTMLElement | null
): void {
  const root =
    rootElement ?? (typeof document !== 'undefined' ? document.documentElement : null);
  if (!root) return;
  if (pref.uiTheme !== 'apple-glass') {
    root.removeAttribute('data-ui-theme');
    root.removeAttribute('data-color-mode');
    return;
  }
  root.setAttribute('data-ui-theme', 'apple-glass');
  root.setAttribute('data-color-mode', pref.colorMode);
}

export function syncColorModeWithActiveGlassTheme(
  isDark: boolean,
  rootElement?: HTMLElement | null
): void {
  const active = loadUiThemePreference();
  if (active.uiTheme !== 'apple-glass') {
    applyUiThemeAttributesToRoot(active, rootElement);
    return;
  }
  const nextColorMode: GlassColorMode = isDark ? 'dark' : 'light';
  const nextPref: UiThemePreference = {
    uiTheme: 'apple-glass',
    colorMode: nextColorMode,
  };
  saveUiThemePreference(nextPref);
  applyUiThemeAttributesToRoot(nextPref, rootElement);
}

export function triggerCleanAppRestart(reloadFn?: () => void): void {
  if (reloadFn) {
    reloadFn();
    return;
  }
  if (typeof window !== 'undefined' && window.location) {
    window.location.reload();
  }
}
