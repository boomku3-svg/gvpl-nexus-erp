export type AiProviderId = 'DEFAULT' | 'NVIDIA_NEMOTRON';

export const NVIDIA_DEFAULT_BASE_URL = 'https://integrate.api.nvidia.com/v1';
export const NVIDIA_CUSTOM_MODEL_KEY = 'CUSTOM';

export interface NvidiaPresetModel {
  id: string;
  label: string;
  shortLabel: string;
  description: string;
  supportsVision: boolean;
}

export const NVIDIA_MODEL_PRESETS: readonly NvidiaPresetModel[] = [
  {
    id: 'nvidia/nemotron-3-ultra-550b-a55b',
    label: 'Nemotron 3 Ultra 550B',
    shortLabel: 'Nemotron Ultra',
    description: 'Flagship Reasoning & Agentic',
    supportsVision: false,
  },
  {
    id: 'nvidia/nemotron-3.5-super-vl-120b-a12b',
    label: 'Nemotron 3.5 Super VL 120B',
    shortLabel: 'Nemotron Super',
    description: 'Fast High-Accuracy Super (Vision)',
    supportsVision: true,
  },
  {
    id: 'nvidia/nemotron-3-nano-omni-30b-a3b-reasoning',
    label: 'Nemotron 3 Nano Omni 30B',
    shortLabel: 'Nemotron Nano',
    description: 'Lightweight Reasoning',
    supportsVision: false,
  },
];

export interface NvidiaProviderConfig {
  baseUrl: string;
  corsProxyUrl: string;
  apiKey: string;
  modelSelection: string; // preset ID or 'CUSTOM'
  customModelId: string;
  temperature: number;
  topP: number;
  maxTokens: number;
  enableThinking: boolean;
  showThinkingProcess: boolean;
  autoFallbackToDefault: boolean;
}

export interface AiProviderSettings {
  activeProvider: AiProviderId;
  nvidia: NvidiaProviderConfig;
}

export const DEFAULT_NVIDIA_CONFIG: NvidiaProviderConfig = {
  baseUrl: NVIDIA_DEFAULT_BASE_URL,
  corsProxyUrl: '',
  apiKey: '',
  modelSelection: NVIDIA_MODEL_PRESETS[0].id,
  customModelId: '',
  temperature: 1,
  topP: 0.95,
  maxTokens: 16384,
  enableThinking: true,
  showThinkingProcess: true,
  autoFallbackToDefault: true,
};

export const DEFAULT_AI_PROVIDER_SETTINGS: AiProviderSettings = {
  activeProvider: 'DEFAULT',
  nvidia: { ...DEFAULT_NVIDIA_CONFIG },
};

const STORAGE_KEY = 'gvpl_ai_provider_settings_v1';
const SCOPED_STORAGE_PREFIX = 'gvpl_ai_provider_settings_u_';
const MIGRATED_FLAG_KEY = 'gvpl_ai_provider_migrated_v1';
const PROVIDER_EVENT = 'gvpl:ai-provider-changed';

let activeUserScope = '';

export function normalizeUserScopeKey(uid?: string | null, email?: string | null): string {
  const raw = (uid || '').trim() || (email || '').trim().toLowerCase();
  if (!raw) return '';
  return raw
    .replace(/[^a-zA-Z0-9_-]/g, '_')
    .replace(/_+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 64);
}

export function getScopedProviderStorageKey(scope?: string | null): string {
  const norm = normalizeUserScopeKey(scope);
  return norm ? `${SCOPED_STORAGE_PREFIX}${norm}` : STORAGE_KEY;
}

export function getActiveAiUserScope(): string {
  return activeUserScope;
}

function getStorageSafe(storageOverride?: Storage): Storage | null {
  if (storageOverride) return storageOverride;
  if (typeof window === 'undefined') return null;
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

export function migrateLegacyAiProviderSettingsOnce(
  scope: string,
  storageOverride?: Storage
): boolean {
  const norm = normalizeUserScopeKey(scope);
  if (!norm) return false;
  const store = getStorageSafe(storageOverride);
  if (!store) return false;
  try {
    if (store.getItem(MIGRATED_FLAG_KEY) === '1') return false;
    const legacyRaw = store.getItem(STORAGE_KEY);
    if (legacyRaw) {
      const scopedKey = getScopedProviderStorageKey(norm);
      if (!store.getItem(scopedKey)) {
        const parsed = sanitizeAiProviderSettings(JSON.parse(legacyRaw));
        const hasMeaningfulData =
          Boolean(parsed.nvidia.apiKey.trim()) ||
          parsed.activeProvider === 'NVIDIA_NEMOTRON' ||
          parsed.nvidia.baseUrl !== NVIDIA_DEFAULT_BASE_URL ||
          Boolean(parsed.nvidia.corsProxyUrl.trim());
        if (hasMeaningfulData) {
          store.setItem(scopedKey, JSON.stringify(parsed));
        }
      }
      store.removeItem(STORAGE_KEY);
    }
    store.setItem(MIGRATED_FLAG_KEY, '1');
    return true;
  } catch {
    return false;
  }
}

export function setActiveAiUserScope(uid?: string | null, email?: string | null): string {
  const nextScope = normalizeUserScopeKey(uid, email);
  const changed = nextScope !== activeUserScope;
  activeUserScope = nextScope;
  if (nextScope) {
    migrateLegacyAiProviderSettingsOnce(nextScope);
  }
  if (changed && typeof window !== 'undefined') {
    const nextSettings = nextScope
      ? loadAiProviderSettingsForUser(nextScope)
      : { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
    window.dispatchEvent(new CustomEvent<AiProviderSettings>(PROVIDER_EVENT, { detail: nextSettings }));
  }
  return nextScope;
}

export function resolveNvidiaModelId(config: NvidiaProviderConfig): string {
  if (config.modelSelection === NVIDIA_CUSTOM_MODEL_KEY) {
    return config.customModelId.trim();
  }
  return (config.modelSelection || NVIDIA_MODEL_PRESETS[0].id).trim();
}

export function getNvidiaShortModelLabel(config: NvidiaProviderConfig): string {
  const id = resolveNvidiaModelId(config);
  const preset = NVIDIA_MODEL_PRESETS.find((p) => p.id === id);
  if (preset) return preset.shortLabel;
  if (!id) return 'Nemotron';
  const tail = id.split('/').pop() || id;
  return tail.length > 22 ? `${tail.slice(0, 19)}...` : tail;
}

export function isNvidiaModelVisionCapable(modelId: string): boolean {
  const lower = modelId.trim().toLowerCase();
  const preset = NVIDIA_MODEL_PRESETS.find((p) => p.id.toLowerCase() === lower);
  if (preset) return preset.supportsVision;
  return lower.includes('-vl-') || lower.includes('vision') || lower.includes('omni');
}

export function normalizeNvidiaBaseUrl(raw: string): string {
  const trimmed = (raw || '').trim().replace(/\/+$/, '');
  return trimmed || NVIDIA_DEFAULT_BASE_URL;
}

export function normalizeCorsProxyUrl(raw: string): string {
  return (raw || '').trim().replace(/\/+$/, '');
}

export function isElectronDesktopBridgeAvailable(): boolean {
  if (typeof window === 'undefined') return false;
  const bridge = (window as unknown as { gvplDesktop?: { streamPost?: unknown } }).gvplDesktop;
  return typeof bridge?.streamPost === 'function';
}

/**
 * Resolves the exact POST endpoint for NVIDIA OpenAI-compatible chat completions.
 * - Direct baseUrl + '/chat/completions' on Electron desktop (CORS-free via main IPC) or when proxy is blank.
 * - Routes through '{proxyUrl}/{baseUrl}/chat/completions' in browsers when optional CORS proxy is provided.
 */
export function resolveNvidiaChatEndpoint(
  config: Pick<NvidiaProviderConfig, 'baseUrl' | 'corsProxyUrl'>,
  useElectronBridge = isElectronDesktopBridgeAvailable()
): string {
  const base = normalizeNvidiaBaseUrl(config.baseUrl);
  const direct = base.endsWith('/chat/completions') ? base : `${base}/chat/completions`;
  if (useElectronBridge) return direct;
  const proxy = normalizeCorsProxyUrl(config.corsProxyUrl);
  if (!proxy) return direct;
  return `${proxy}/${direct}`;
}

export function maskProviderApiKey(raw: string): string {
  const clean = (raw || '').trim();
  if (!clean) return 'Not set';
  if (clean.length <= 10) return '****';
  return `${clean.slice(0, 6)}...${clean.slice(-4)}`;
}

export interface NvidiaConfigValidation {
  ok: boolean;
  errors: string[];
  warnings: string[];
}

export function validateNvidiaConfig(config: NvidiaProviderConfig): NvidiaConfigValidation {
  const errors: string[] = [];
  const warnings: string[] = [];

  const base = normalizeNvidiaBaseUrl(config.baseUrl);
  if (!/^https?:\/\/\S+$/i.test(base)) {
    errors.push('Base URL must start with https:// or http:// and contain no spaces.');
  } else if (base.startsWith('http://') && !/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?(\/|$)/i.test(base)) {
    warnings.push('Using plain HTTP for a remote endpoint. HTTPS is strongly recommended to protect your API key.');
  }

  const proxy = normalizeCorsProxyUrl(config.corsProxyUrl);
  if (proxy && !/^https?:\/\/\S+$/i.test(proxy)) {
    errors.push('CORS Proxy URL must start with https:// or http:// and contain no spaces.');
  }

  const key = config.apiKey.trim();
  if (!key) {
    errors.push('Enter your NVIDIA API key first.');
  } else if (/\s/.test(key)) {
    errors.push('API key cannot contain spaces or line breaks.');
  } else if (key.length < 16) {
    errors.push('API key looks too short. Verify your NVIDIA API key.');
  } else if (!key.startsWith('nvapi-')) {
    warnings.push('Key does not start with "nvapi-". Confirm this matches your OpenAI-compatible provider.');
  }

  const modelId = resolveNvidiaModelId(config);
  if (!modelId) {
    errors.push('Enter a valid Model ID.');
  } else if (/\s/.test(modelId)) {
    errors.push('Model ID cannot contain spaces.');
  }

  if (!Number.isFinite(config.temperature) || config.temperature < 0 || config.temperature > 2) {
    errors.push('Temperature must be between 0 and 2.');
  }
  if (!Number.isFinite(config.topP) || config.topP < 0 || config.topP > 1) {
    errors.push('Top P must be between 0 and 1.');
  }
  if (!Number.isFinite(config.maxTokens) || config.maxTokens < 64 || config.maxTokens > 131072) {
    errors.push('Max Tokens must be between 64 and 131072.');
  }

  return { ok: errors.length === 0, errors, warnings };
}

function clampNum(value: unknown, min: number, max: number, fallback: number): number {
  const n = typeof value === 'number' ? value : Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}

export function sanitizeAiProviderSettings(raw: unknown): AiProviderSettings {
  if (!raw || typeof raw !== 'object') return { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
  const obj = raw as Record<string, unknown>;
  const activeProvider: AiProviderId = obj.activeProvider === 'NVIDIA_NEMOTRON' ? 'NVIDIA_NEMOTRON' : 'DEFAULT';
  const n = obj.nvidia && typeof obj.nvidia === 'object' ? (obj.nvidia as Record<string, unknown>) : {};
  const modelSelection =
    typeof n.modelSelection === 'string' && n.modelSelection.trim()
      ? n.modelSelection.trim()
      : NVIDIA_MODEL_PRESETS[0].id;
  return {
    activeProvider,
    nvidia: {
      baseUrl: typeof n.baseUrl === 'string' && n.baseUrl.trim() ? n.baseUrl.trim() : NVIDIA_DEFAULT_BASE_URL,
      corsProxyUrl: typeof n.corsProxyUrl === 'string' ? n.corsProxyUrl.trim() : '',
      apiKey: typeof n.apiKey === 'string' ? n.apiKey.trim() : '',
      modelSelection,
      customModelId: typeof n.customModelId === 'string' ? n.customModelId.trim() : '',
      temperature: clampNum(n.temperature, 0, 2, DEFAULT_NVIDIA_CONFIG.temperature),
      topP: clampNum(n.topP, 0, 1, DEFAULT_NVIDIA_CONFIG.topP),
      maxTokens: Math.round(clampNum(n.maxTokens, 64, 131072, DEFAULT_NVIDIA_CONFIG.maxTokens)),
      enableThinking: typeof n.enableThinking === 'boolean' ? n.enableThinking : DEFAULT_NVIDIA_CONFIG.enableThinking,
      showThinkingProcess:
        typeof n.showThinkingProcess === 'boolean' ? n.showThinkingProcess : DEFAULT_NVIDIA_CONFIG.showThinkingProcess,
      autoFallbackToDefault:
        typeof n.autoFallbackToDefault === 'boolean'
          ? n.autoFallbackToDefault
          : DEFAULT_NVIDIA_CONFIG.autoFallbackToDefault,
    },
  };
}

export function loadAiProviderSettingsForUser(
  scope: string,
  storageOverride?: Storage
): AiProviderSettings {
  const norm = normalizeUserScopeKey(scope);
  const store = getStorageSafe(storageOverride);
  if (!store || !norm) {
    return { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
  }
  try {
    migrateLegacyAiProviderSettingsOnce(norm, store);
    const raw = store.getItem(getScopedProviderStorageKey(norm));
    if (!raw) return { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
    return sanitizeAiProviderSettings(JSON.parse(raw));
  } catch {
    return { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
  }
}

export function saveAiProviderSettingsForUser(
  next: AiProviderSettings,
  scope: string,
  storageOverride?: Storage
): AiProviderSettings {
  const clean = sanitizeAiProviderSettings(next);
  const norm = normalizeUserScopeKey(scope);
  const store = getStorageSafe(storageOverride);
  if (store && norm) {
    try {
      store.setItem(getScopedProviderStorageKey(norm), JSON.stringify(clean));
    } catch {
      // ignore quota errors
    }
  }
  if (typeof window !== 'undefined' && (!storageOverride || storageOverride === window.localStorage)) {
    if (norm === activeUserScope) {
      window.dispatchEvent(new CustomEvent<AiProviderSettings>(PROVIDER_EVENT, { detail: clean }));
    }
  }
  return clean;
}

export function switchActiveAiProviderForUser(
  provider: AiProviderId,
  scope: string,
  storageOverride?: Storage
): AiProviderSettings {
  const current = loadAiProviderSettingsForUser(scope, storageOverride);
  return saveAiProviderSettingsForUser({ ...current, activeProvider: provider }, scope, storageOverride);
}

export function loadAiProviderSettings(): AiProviderSettings {
  if (!activeUserScope) {
    return { ...DEFAULT_AI_PROVIDER_SETTINGS, nvidia: { ...DEFAULT_NVIDIA_CONFIG } };
  }
  return loadAiProviderSettingsForUser(activeUserScope);
}

export function saveAiProviderSettings(next: AiProviderSettings): AiProviderSettings {
  const clean = sanitizeAiProviderSettings(next);
  if (!activeUserScope) {
    if (typeof window !== 'undefined') {
      try {
        window.localStorage.setItem(STORAGE_KEY, JSON.stringify(clean));
        window.dispatchEvent(new CustomEvent<AiProviderSettings>(PROVIDER_EVENT, { detail: clean }));
      } catch {
        // ignore quota errors
      }
    }
    return clean;
  }
  return saveAiProviderSettingsForUser(clean, activeUserScope);
}

export function switchActiveAiProvider(provider: AiProviderId): AiProviderSettings {
  const current = loadAiProviderSettings();
  return saveAiProviderSettings({ ...current, activeProvider: provider });
}

export function subscribeAiProviderSettings(listener: (settings: AiProviderSettings) => void): () => void {
  if (typeof window === 'undefined') return () => {};
  const onCustom = (ev: Event) => {
    const detail = (ev as CustomEvent<AiProviderSettings>).detail;
    listener(detail ? sanitizeAiProviderSettings(detail) : loadAiProviderSettings());
  };
  const onStorage = (ev: StorageEvent) => {
    const expectedKey = activeUserScope ? getScopedProviderStorageKey(activeUserScope) : STORAGE_KEY;
    if (ev.key === expectedKey) {
      listener(loadAiProviderSettings());
    }
  };
  window.addEventListener(PROVIDER_EVENT, onCustom);
  window.addEventListener('storage', onStorage);
  return () => {
    window.removeEventListener(PROVIDER_EVENT, onCustom);
    window.removeEventListener('storage', onStorage);
  };
}

export function getActiveProviderBadge(settings: AiProviderSettings): {
  provider: AiProviderId;
  label: string;
  subLabel: string;
} {
  if (settings.activeProvider === 'NVIDIA_NEMOTRON') {
    return {
      provider: 'NVIDIA_NEMOTRON',
      label: getNvidiaShortModelLabel(settings.nvidia),
      subLabel: 'NVIDIA Nemotron',
    };
  }
  return {
    provider: 'DEFAULT',
    label: 'Default AI',
    subLabel: 'Current ERP AI',
  };
}
