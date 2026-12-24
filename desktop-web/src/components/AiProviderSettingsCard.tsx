import React, { useEffect, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Cpu,
  Eye,
  EyeOff,
  Globe,
  Loader2,
  Save,
  ShieldCheck,
  Sparkles,
  Wand2,
  Zap,
} from 'lucide-react';
import {
  DEFAULT_NVIDIA_CONFIG,
  DEFAULT_NVIDIA_MODEL_ID,
  DEFAULT_OPENROUTER_CONFIG,
  NVIDIA_CUSTOM_MODEL_KEY,
  NVIDIA_DEFAULT_BASE_URL,
  NVIDIA_MODEL_PRESETS,
  OPENROUTER_DEFAULT_BASE_URL,
  OPENROUTER_MODEL_PRESETS,
  isElectronDesktopBridgeAvailable,
  loadAiProviderSettings,
  maskProviderApiKey,
  resolveNvidiaChatEndpoint,
  resolveNvidiaModelId,
  saveAiProviderSettings,
  subscribeAiProviderSettings,
  validateNvidiaConfig,
  type AiProviderId,
  type AiProviderSettings,
  type NvidiaProviderConfig,
} from '../lib/aiProviderConfig';
import {
  testNvidiaConnection,
  type NvidiaConnectionTestResult,
} from '../lib/nvidiaNemotronClient';
import type { WizardProviderId } from '../lib/apiKeyWizardEngine';
import { QuickApiSetupWizardModal } from './QuickApiSetupWizardModal';

export const AiProviderSettingsCard: React.FC<{
  userEmail?: string;
  onApplyGeminiWizard?: (params: { apiKey: string; model: string }) => void;
  onNotify?: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}> = ({ userEmail = '', onApplyGeminiWizard, onNotify }) => {
  const [saved, setSaved] = useState<AiProviderSettings>(() => loadAiProviderSettings());
  const [draft, setDraft] = useState<AiProviderSettings>(() => loadAiProviderSettings());
  const [showKey, setShowKey] = useState(false);
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<NvidiaConnectionTestResult | null>(null);
  const [dirty, setDirty] = useState(false);
  const [wizardOpen, setWizardOpen] = useState(false);
  const [wizardInitialProvider, setWizardInitialProvider] = useState<WizardProviderId | null>(null);

  const isElectron = isElectronDesktopBridgeAvailable();

  useEffect(() => {
    return subscribeAiProviderSettings((next) => {
      setSaved(next);
      if (!dirty) {
        setDraft(next);
      } else {
        setDraft((prev) => ({ ...prev, activeProvider: next.activeProvider }));
      }
    });
  }, [dirty]);

  const isNvidiaSelected = draft.activeProvider === 'NVIDIA_NEMOTRON';
  const isOpenRouterSelected = draft.activeProvider === 'OPENROUTER';
  const isCompatSelected = isNvidiaSelected || isOpenRouterSelected;
  const activeConfig: NvidiaProviderConfig = isOpenRouterSelected ? draft.openRouter : draft.nvidia;
  const savedActiveConfig: NvidiaProviderConfig = isOpenRouterSelected ? saved.openRouter : saved.nvidia;

  const updateActiveCompat = (patch: Partial<NvidiaProviderConfig>) => {
    setDirty(true);
    setTestResult(null);
    setDraft((prev) =>
      prev.activeProvider === 'OPENROUTER'
        ? { ...prev, openRouter: { ...prev.openRouter, ...patch } }
        : { ...prev, nvidia: { ...prev.nvidia, ...patch } }
    );
  };

  const handleSelectProvider = (provider: AiProviderId) => {
    const next: AiProviderSettings = {
      ...draft,
      activeProvider: provider,
    };
    const persisted = saveAiProviderSettings(next);
    setSaved(persisted);
    setDraft(persisted);
    setDirty(false);
    setTestResult(null);
    onNotify?.(
      provider === 'OPENROUTER'
        ? 'Switched active AI to OpenRouter (Free Nemotron 3 Ultra 550B).'
        : provider === 'NVIDIA_NEMOTRON'
          ? 'Switched active AI to NVIDIA Nemotron (OpenAI-Compatible API).'
          : 'Switched active AI to Existing Default AI.',
      'success'
    );
  };

  const handleSave = () => {
    const persisted = saveAiProviderSettings(draft);
    setSaved(persisted);
    setDraft(persisted);
    setDirty(false);
    onNotify?.('Saved AI Provider settings on this device.', 'success');
  };

  const handleTest = async (overrideCfg?: NvidiaProviderConfig) => {
    setTesting(true);
    setTestResult(null);
    try {
      const res = await testNvidiaConnection(overrideCfg || activeConfig);
      setTestResult(res);
    } finally {
      setTesting(false);
    }
  };

  const handleQuickSwitchToSuper = async () => {
    const nextNvidia: NvidiaProviderConfig = {
      ...draft.nvidia,
      modelSelection: DEFAULT_NVIDIA_MODEL_ID,
      customModelId: '',
    };
    const persisted = saveAiProviderSettings({
      ...draft,
      activeProvider: 'NVIDIA_NEMOTRON',
      nvidia: nextNvidia,
    });
    setSaved(persisted);
    setDraft(persisted);
    setDirty(false);
    onNotify?.('Switched to Nemotron 3.5 Super VL 120B — re-testing connection...', 'info');
    await handleTest(persisted.nvidia);
  };

  const handleOpenWizard = (initial: WizardProviderId | null = null) => {
    setWizardInitialProvider(initial);
    setWizardOpen(true);
  };

  const handleResetBaseUrl = () => {
    updateActiveCompat({
      baseUrl: isOpenRouterSelected ? OPENROUTER_DEFAULT_BASE_URL : NVIDIA_DEFAULT_BASE_URL,
    });
  };

  const validation = validateNvidiaConfig(activeConfig);
  const effectiveModelId = resolveNvidiaModelId(activeConfig);
  const resolvedEndpoint = resolveNvidiaChatEndpoint(activeConfig, isElectron);
  const defaultBaseUrlForActive = isOpenRouterSelected ? OPENROUTER_DEFAULT_BASE_URL : NVIDIA_DEFAULT_BASE_URL;
  const presetsForActive = isOpenRouterSelected ? OPENROUTER_MODEL_PRESETS : NVIDIA_MODEL_PRESETS;
  const showNvidia404Recovery =
    isNvidiaSelected &&
    testResult &&
    !testResult.ok &&
    (testResult.errorCode === 'MODEL_NOT_ENABLED_404' || testResult.statusCode === 404);

  return (
    <section
      className="bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] rounded-lg p-5 shadow-sm space-y-4"
      data-testid="ai_provider_settings_card"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <Cpu className="w-4 h-4 text-[var(--gvpl-accent)]" />
            <h2 className="text-base font-bold text-[var(--gvpl-text)]">
              AI Provider &amp; Model Settings
            </h2>
            <span
              className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold border ${
                saved.activeProvider === 'NVIDIA_NEMOTRON'
                  ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border-emerald-500/40'
                  : saved.activeProvider === 'OPENROUTER'
                    ? 'bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border-indigo-500/40'
                    : 'bg-[var(--gvpl-accent)]/10 text-[var(--gvpl-accent)] border-[var(--gvpl-accent)]/35'
              }`}
            >
              {saved.activeProvider === 'NVIDIA_NEMOTRON'
                ? 'NVIDIA ACTIVE'
                : saved.activeProvider === 'OPENROUTER'
                  ? 'OPENROUTER ACTIVE'
                  : 'DEFAULT AI ACTIVE'}
            </span>
          </div>
          <p className="text-xs text-[var(--gvpl-text-sec)] mt-1">
            Switch instantly between Existing Default AI, NVIDIA Nemotron, and OpenRouter (Free Ultra 550B).
            Your ERP data, active session, and open forms stay untouched.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-[11px] text-[var(--gvpl-text-sec)]">
            <ShieldCheck className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
            <span>Per-user device-local keys</span>
          </div>
          <button
            type="button"
            onClick={() => handleOpenWizard(null)}
            data-testid="open_quick_api_wizard_btn"
            className="inline-flex items-center gap-1.5 rounded-md bg-[var(--gvpl-accent)] px-3 py-1.5 text-xs font-semibold text-white hover:opacity-90 transition-opacity shadow-xs"
          >
            <Wand2 className="w-3.5 h-3.5" />
            <span>Quick API Setup Wizard</span>
          </button>
        </div>
      </div>

      {/* Radio Cards */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3" role="radiogroup" aria-label="Active AI Provider">
        <button
          type="button"
          role="radio"
          aria-checked={!isCompatSelected}
          data-testid="provider_card_default"
          onClick={() => handleSelectProvider('DEFAULT')}
          className={`text-left rounded-lg border p-3.5 transition-all ${
            !isCompatSelected
              ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)]/8 ring-1 ring-[var(--gvpl-accent)]/40'
              : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 hover:border-[var(--gvpl-accent)]/50'
          }`}
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex items-center gap-2">
              <span
                className={`w-4 h-4 rounded-full border-2 flex items-center justify-center shrink-0 ${
                  !isCompatSelected ? 'border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-text-meta)]'
                }`}
              >
                {!isCompatSelected && <span className="w-2 h-2 rounded-full bg-[var(--gvpl-accent)]" />}
              </span>
              <Sparkles className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
              <span className="text-sm font-bold text-[var(--gvpl-text)]">Existing Default AI</span>
            </div>
            <span className="text-[10px] font-bold uppercase px-1.5 py-0.5 rounded bg-[var(--gvpl-accent)]/10 text-[var(--gvpl-accent)]">
              Default
            </span>
          </div>
          <p className="text-[11px] text-[var(--gvpl-text-sec)] mt-1.5 pl-6">
            Current ERP AI integration (100% preserved, zero setup needed, multimodal support).
          </p>
        </button>

        <button
          type="button"
          role="radio"
          aria-checked={isNvidiaSelected}
          data-testid="provider_card_nvidia"
          onClick={() => handleSelectProvider('NVIDIA_NEMOTRON')}
          className={`text-left rounded-lg border p-3.5 transition-all ${
            isNvidiaSelected
              ? 'border-emerald-500 bg-emerald-500/8 ring-1 ring-emerald-500/40'
              : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 hover:border-emerald-500/50'
          }`}
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex items-center gap-2">
              <span
                className={`w-4 h-4 rounded-full border-2 flex items-center justify-center shrink-0 ${
                  isNvidiaSelected ? 'border-emerald-500' : 'border-[var(--gvpl-text-meta)]'
                }`}
              >
                {isNvidiaSelected && <span className="w-2 h-2 rounded-full bg-emerald-500" />}
              </span>
              <Cpu className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
              <span className="text-sm font-bold text-[var(--gvpl-text)]">NVIDIA Nemotron</span>
            </div>
            <span className="text-[10px] font-bold uppercase px-1.5 py-0.5 rounded bg-emerald-500/10 text-emerald-700 dark:text-emerald-300">
              OpenAI API
            </span>
          </div>
          <p className="text-[11px] text-[var(--gvpl-text-sec)] mt-1.5 pl-6">
            Direct NVIDIA NIM streaming (default: Super VL 120B) with reasoning and custom models.
          </p>
        </button>

        <button
          type="button"
          role="radio"
          aria-checked={isOpenRouterSelected}
          data-testid="provider_card_openrouter"
          onClick={() => handleSelectProvider('OPENROUTER')}
          className={`text-left rounded-lg border p-3.5 transition-all ${
            isOpenRouterSelected
              ? 'border-indigo-500 bg-indigo-500/8 ring-1 ring-indigo-500/40'
              : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 hover:border-indigo-500/50'
          }`}
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex items-center gap-2">
              <span
                className={`w-4 h-4 rounded-full border-2 flex items-center justify-center shrink-0 ${
                  isOpenRouterSelected ? 'border-indigo-500' : 'border-[var(--gvpl-text-meta)]'
                }`}
              >
                {isOpenRouterSelected && <span className="w-2 h-2 rounded-full bg-indigo-500" />}
              </span>
              <Globe className="w-4 h-4 text-indigo-600 dark:text-indigo-400 shrink-0" />
              <span className="text-sm font-bold text-[var(--gvpl-text)]">OpenRouter Free</span>
            </div>
            <span className="text-[10px] font-bold uppercase px-1.5 py-0.5 rounded bg-indigo-500/10 text-indigo-700 dark:text-indigo-300">
              Ultra 550B
            </span>
          </div>
          <p className="text-[11px] text-[var(--gvpl-text-sec)] mt-1.5 pl-6">
            Free Nemotron 3 Ultra 550B via OpenRouter with its own separate saved key slot.
          </p>
        </button>
      </div>

      {/* OpenAI-Compatible Configuration Form (NVIDIA or OpenRouter) */}
      {isCompatSelected && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/45 p-4 space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {/* Base URL */}
            <div className="space-y-1">
              <div className="flex items-center justify-between gap-2">
                <label
                  htmlFor="nvidia_base_url"
                  className="text-xs font-semibold text-[var(--gvpl-text)]"
                >
                  Base URL
                </label>
                {activeConfig.baseUrl !== defaultBaseUrlForActive && (
                  <button
                    type="button"
                    onClick={handleResetBaseUrl}
                    className="text-[10px] font-semibold text-[var(--gvpl-accent)] hover:underline"
                  >
                    Reset Default
                  </button>
                )}
              </div>
              <input
                id="nvidia_base_url"
                data-testid="nvidia_base_url_input"
                type="url"
                value={activeConfig.baseUrl}
                onChange={(e) => updateActiveCompat({ baseUrl: e.target.value })}
                placeholder={defaultBaseUrlForActive}
                className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
              />
            </div>

            {/* Optional CORS Proxy URL */}
            <div className="space-y-1">
              <label
                htmlFor="nvidia_cors_proxy"
                className="text-xs font-semibold text-[var(--gvpl-text)]"
              >
                Optional CORS Proxy URL{' '}
                <span className="text-[10px] font-normal text-[var(--gvpl-text-meta)]">
                  (browser only)
                </span>
              </label>
              <input
                id="nvidia_cors_proxy"
                data-testid="nvidia_cors_proxy_input"
                type="url"
                value={activeConfig.corsProxyUrl}
                onChange={(e) => updateActiveCompat({ corsProxyUrl: e.target.value })}
                placeholder="Blank by default (e.g. https://your-proxy.example)"
                className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
              />
              <p className="text-[10px] text-[var(--gvpl-text-meta)]">
                {isElectron
                  ? 'Desktop app bypasses CORS directly via the secure main-process bridge.'
                  : `Effective POST URL: ${resolvedEndpoint}`}
              </p>
            </div>
          </div>

          {/* API Key */}
          <div className="space-y-1">
            <div className="flex items-center justify-between gap-2">
              <label
                htmlFor="nvidia_api_key"
                className="text-xs font-semibold text-[var(--gvpl-text)]"
              >
                {isOpenRouterSelected ? 'OpenRouter API Key' : 'NVIDIA API Key'}
              </label>
              <span className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">
                Saved: {maskProviderApiKey(savedActiveConfig.apiKey)}
              </span>
            </div>
            <div className="flex items-center gap-2">
              <input
                id="nvidia_api_key"
                data-testid="nvidia_api_key_input"
                type={showKey ? 'text' : 'password'}
                autoComplete="off"
                spellCheck={false}
                value={activeConfig.apiKey}
                onChange={(e) => updateActiveCompat({ apiKey: e.target.value })}
                placeholder={isOpenRouterSelected ? 'sk-or-v1-...' : 'nvapi-...'}
                className="flex-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
              />
              <button
                type="button"
                onClick={() => setShowKey((v) => !v)}
                aria-label={showKey ? 'Hide API key' : 'Show API key'}
                data-testid="nvidia_toggle_key_btn"
                className="inline-flex items-center justify-center rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-2 text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)] transition-colors"
              >
                {showKey ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
            <p className="text-[10px] text-[var(--gvpl-text-meta)]">
              {isOpenRouterSelected
                ? 'Stored in its own device-local slot — never overwrites your NVIDIA or Gemini keys and never syncs to Firestore.'
                : 'Stored strictly in this browser\'s localStorage. Never hardcoded and never synced to Firestore.'}
            </p>
          </div>

          {/* Model Selector + Custom Editable Model ID */}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div className="space-y-1">
              <label
                htmlFor="nvidia_model_preset"
                className="text-xs font-semibold text-[var(--gvpl-text)]"
              >
                Model Preset
              </label>
              <select
                id="nvidia_model_preset"
                data-testid="nvidia_model_preset_select"
                value={activeConfig.modelSelection}
                onChange={(e) => updateActiveCompat({ modelSelection: e.target.value })}
                className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
              >
                {presetsForActive.map((preset) => (
                  <option key={preset.id} value={preset.id}>
                    {preset.label} - {preset.description}
                  </option>
                ))}
                <option value={NVIDIA_CUSTOM_MODEL_KEY}>Custom Editable Model ID...</option>
              </select>
              <p className="text-[10px] font-mono text-[var(--gvpl-text-meta)] truncate">
                Active ID: {effectiveModelId || '(Enter custom Model ID)'}
              </p>
            </div>

            {activeConfig.modelSelection === NVIDIA_CUSTOM_MODEL_KEY && (
              <div className="space-y-1">
                <label
                  htmlFor="nvidia_custom_model_id"
                  className="text-xs font-semibold text-[var(--gvpl-text)]"
                >
                  Custom Model ID
                </label>
                <input
                  id="nvidia_custom_model_id"
                  data-testid="nvidia_custom_model_input"
                  type="text"
                  value={activeConfig.customModelId}
                  onChange={(e) => updateActiveCompat({ customModelId: e.target.value })}
                  placeholder={
                    isOpenRouterSelected
                      ? 'e.g. nvidia/nemotron-3-ultra-550b-a55b:free'
                      : 'e.g. nvidia/nemotron-3.5-super-vl-120b-a12b'
                  }
                  className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                />
              </div>
            )}
          </div>

          {/* Collapsible Advanced Model Controls */}
          <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
            <button
              type="button"
              onClick={() => setAdvancedOpen((v) => !v)}
              aria-expanded={advancedOpen}
              data-testid="nvidia_advanced_toggle_btn"
              className="w-full flex items-center justify-between px-3.5 py-2.5 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]/60 transition-colors"
            >
              <span>Advanced Model Controls</span>
              <span className="flex items-center gap-1 text-[10px] text-[var(--gvpl-text-meta)]">
                <span>
                  T={activeConfig.temperature} | TopP={activeConfig.topP} | Max={activeConfig.maxTokens}
                </span>
                {advancedOpen ? (
                  <ChevronDown className="w-3.5 h-3.5" />
                ) : (
                  <ChevronRight className="w-3.5 h-3.5" />
                )}
              </span>
            </button>
            {advancedOpen && (
              <div className="p-3.5 border-t border-[var(--gvpl-border)] space-y-3">
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div className="space-y-1">
                    <label
                      htmlFor="nvidia_temperature"
                      className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]"
                    >
                      Temperature (0 - 2)
                    </label>
                    <input
                      id="nvidia_temperature"
                      type="number"
                      step="0.05"
                      min={0}
                      max={2}
                      value={activeConfig.temperature}
                      onChange={(e) =>
                        updateActiveCompat({ temperature: Number(e.target.value) || 0 })
                      }
                      className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs font-mono text-[var(--gvpl-text)]"
                    />
                  </div>
                  <div className="space-y-1">
                    <label
                      htmlFor="nvidia_top_p"
                      className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]"
                    >
                      Top P (0 - 1)
                    </label>
                    <input
                      id="nvidia_top_p"
                      type="number"
                      step="0.01"
                      min={0}
                      max={1}
                      value={activeConfig.topP}
                      onChange={(e) => updateActiveCompat({ topP: Number(e.target.value) || 0 })}
                      className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs font-mono text-[var(--gvpl-text)]"
                    />
                  </div>
                  <div className="space-y-1">
                    <label
                      htmlFor="nvidia_max_tokens"
                      className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]"
                    >
                      Max Tokens
                    </label>
                    <input
                      id="nvidia_max_tokens"
                      type="number"
                      step="256"
                      min={64}
                      max={131072}
                      value={activeConfig.maxTokens}
                      onChange={(e) =>
                        updateActiveCompat({
                          maxTokens: Math.round(
                            Number(e.target.value) ||
                              (isOpenRouterSelected
                                ? DEFAULT_OPENROUTER_CONFIG.maxTokens
                                : DEFAULT_NVIDIA_CONFIG.maxTokens)
                          ),
                        })
                      }
                      className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs font-mono text-[var(--gvpl-text)]"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 pt-1">
                  <label className="flex items-start gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-2.5 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={activeConfig.enableThinking}
                      onChange={(e) => updateActiveCompat({ enableThinking: e.target.checked })}
                      className="mt-0.5 accent-emerald-600"
                    />
                    <span className="text-[11px]">
                      <span className="block font-semibold text-[var(--gvpl-text)]">
                        Enable Thinking
                      </span>
                      <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                        {isOpenRouterSelected
                          ? 'NVIDIA endpoints only (omitted on OpenRouter)'
                          : 'Sends enable_thinking flag on NVIDIA'}
                      </span>
                    </span>
                  </label>

                  <label className="flex items-start gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-2.5 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={activeConfig.showThinkingProcess}
                      onChange={(e) => updateActiveCompat({ showThinkingProcess: e.target.checked })}
                      className="mt-0.5 accent-emerald-600"
                    />
                    <span className="text-[11px]">
                      <span className="block font-semibold text-[var(--gvpl-text)]">
                        Show Thinking in UI
                      </span>
                      <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                        Collapsible Thought Process
                      </span>
                    </span>
                  </label>

                  <label className="flex items-start gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-2.5 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={activeConfig.autoFallbackToDefault}
                      onChange={(e) => updateActiveCompat({ autoFallbackToDefault: e.target.checked })}
                      className="mt-0.5 accent-emerald-600"
                    />
                    <span className="text-[11px]">
                      <span className="block font-semibold text-[var(--gvpl-text)]">
                        Auto-Fallback
                      </span>
                      <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                        Fallback to Default AI on error
                      </span>
                    </span>
                  </label>
                </div>
              </div>
            )}
          </div>

          {/* Warnings */}
          {validation.warnings.length > 0 && (
            <div className="rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-200 flex items-start gap-2">
              <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
              <div className="space-y-0.5">
                {validation.warnings.map((w) => (
                  <div key={w}>{w}</div>
                ))}
              </div>
            </div>
          )}

          {/* Test Result + Smart 404 1-Tap Recovery */}
          {testResult && (
            <div
              role="status"
              data-testid="nvidia_test_result"
              className={`rounded-md border px-3 py-2.5 text-xs space-y-2 ${
                testResult.ok
                  ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200'
                  : 'border-rose-500/40 bg-rose-500/10 text-rose-800 dark:text-rose-200'
              }`}
            >
              <div className="flex items-start gap-2">
                {testResult.ok ? (
                  <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
                ) : (
                  <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                )}
                <div className="min-w-0">
                  <div className="font-semibold">
                    {testResult.ok ? 'Connection Successful' : 'Connection Failed'}
                    {testResult.latencyMs > 0 && (
                      <span className="ml-2 font-mono text-[10px] opacity-80">
                        {testResult.latencyMs} ms
                      </span>
                    )}
                  </div>
                  <div className="text-[11px] mt-0.5 break-words">{testResult.message}</div>
                </div>
              </div>
              {showNvidia404Recovery && (
                <div className="flex flex-wrap gap-2 pt-1.5 border-t border-rose-500/25">
                  <button
                    type="button"
                    onClick={() => void handleQuickSwitchToSuper()}
                    disabled={testing}
                    data-testid="recover_switch_super_btn"
                    className="inline-flex items-center gap-1.5 rounded-md bg-emerald-600 px-3 py-1.5 text-[11px] font-semibold text-white hover:bg-emerald-700 disabled:opacity-50 transition-colors"
                  >
                    <Cpu className="w-3.5 h-3.5" />
                    <span>Switch to Nemotron 3.5 Super</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => handleOpenWizard('OPENROUTER')}
                    data-testid="recover_openrouter_btn"
                    className="inline-flex items-center gap-1.5 rounded-md bg-indigo-600 px-3 py-1.5 text-[11px] font-semibold text-white hover:bg-indigo-700 transition-colors"
                  >
                    <Globe className="w-3.5 h-3.5" />
                    <span>Set up OpenRouter Free Ultra</span>
                  </button>
                </div>
              )}
            </div>
          )}

          {/* Action Row */}
          <div className="flex flex-wrap items-center justify-end gap-2 pt-1">
            <button
              type="button"
              onClick={() => void handleTest()}
              disabled={testing}
              data-testid="nvidia_test_connection_btn"
              className={`inline-flex items-center gap-1.5 rounded-md border bg-[var(--gvpl-card)] px-3.5 py-2 text-xs font-semibold disabled:opacity-50 transition-colors ${
                isOpenRouterSelected
                  ? 'border-indigo-500/50 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/10'
                  : 'border-emerald-500/50 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/10'
              }`}
            >
              {testing ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Zap className="w-3.5 h-3.5" />
              )}
              <span>{testing ? 'Testing...' : 'Test Connection'}</span>
            </button>
            <button
              type="button"
              onClick={handleSave}
              disabled={!dirty && JSON.stringify(draft) === JSON.stringify(saved)}
              data-testid="nvidia_save_settings_btn"
              className={`inline-flex items-center gap-1.5 rounded-md px-3.5 py-2 text-xs font-semibold text-white disabled:opacity-50 transition-colors ${
                isOpenRouterSelected
                  ? 'bg-indigo-600 hover:bg-indigo-700'
                  : 'bg-emerald-600 hover:bg-emerald-700'
              }`}
            >
              <Save className="w-3.5 h-3.5" />
              <span>Save Provider Settings</span>
            </button>
          </div>
        </div>
      )}
      <QuickApiSetupWizardModal
        open={wizardOpen}
        initialProvider={wizardInitialProvider}
        onClose={() => {
          setWizardOpen(false);
          setWizardInitialProvider(null);
        }}
        userEmail={userEmail}
        onApplyGemini={({ apiKey, model }) => {
          onApplyGeminiWizard?.({ apiKey, model });
          const next = saveAiProviderSettings({ ...draft, activeProvider: 'DEFAULT' });
          setSaved(next);
          setDraft(next);
          setDirty(false);
          setTestResult(null);
        }}
        onApplyNvidia={({ settings }) => {
          setSaved(settings);
          setDraft(settings);
          setDirty(false);
          setTestResult(null);
        }}
        onNotify={onNotify}
      />
    </section>
  );
};
