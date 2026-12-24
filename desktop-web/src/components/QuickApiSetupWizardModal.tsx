import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Check,
  CheckCircle2,
  Copy,
  Cpu,
  ExternalLink,
  Eye,
  EyeOff,
  Globe,
  KeyRound,
  Loader2,
  ShieldCheck,
  Sparkles,
  Wand2,
  X,
} from 'lucide-react';
import {
  GEMINI_PORTAL_URL,
  NVIDIA_PORTAL_URL,
  OPENROUTER_PORTAL_URL,
  analyzeGeminiApiKey,
  analyzeNvidiaApiKey,
  analyzeOpenRouterApiKey,
  detectApiKeyProvider,
  maskWizardApiKey,
  openPortalForWeb,
  sanitizePastedApiKey,
  type WizardKeyAnalysisResult,
  type WizardProviderId,
} from '../lib/apiKeyWizardEngine';
import {
  NVIDIA_MODEL_PRESETS,
  OPENROUTER_MODEL_PRESETS,
  loadAiProviderSettings,
  saveAiProviderSettings,
  type AiProviderSettings,
} from '../lib/aiProviderConfig';

interface ElectronPortalBridge {
  openApiPortal?: (params: {
    url: string;
    email: string;
    providerLabel: string;
  }) => Promise<{ ok: boolean; mode?: string; error?: string }>;
  onApiPortalClosed?: (cb: (data: { url?: string }) => void) => () => void;
}

function getElectronPortalBridge(): ElectronPortalBridge | null {
  if (typeof window === 'undefined') return null;
  const b = (window as unknown as { gvplDesktop?: ElectronPortalBridge }).gvplDesktop;
  return b && typeof b.openApiPortal === 'function' ? b : null;
}

export interface QuickApiSetupWizardModalProps {
  open: boolean;
  onClose: () => void;
  userEmail: string;
  initialProvider?: WizardProviderId | null;
  onApplyGemini: (params: { apiKey: string; model: string }) => void;
  onApplyNvidia: (params: { settings: AiProviderSettings }) => void;
  onNotify?: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

type WizardStep = 0 | 1 | 2 | 3; // 0 = Provider picker, 1 = Sign In & Generate, 2 = Analyze, 3 = Summary & Apply

const STEP_LABELS = [
  '1. Sign In & Generate Key',
  '2. Smart Key Analysis & Model Check',
  '3. Save & Activate',
] as const;

const PROVIDER_DISPLAY_LABEL: Record<WizardProviderId, string> = {
  GEMINI: 'Google AI Studio (Gemini)',
  NVIDIA_NEMOTRON: 'NVIDIA Nemotron (Ultra / Super)',
  OPENROUTER: 'OpenRouter Free (Ultra 550B)',
};

export const QuickApiSetupWizardModal: React.FC<QuickApiSetupWizardModalProps> = ({
  open,
  onClose,
  userEmail,
  initialProvider = null,
  onApplyGemini,
  onApplyNvidia,
  onNotify,
}) => {
  const [step, setStep] = useState<WizardStep>(0);
  const [provider, setProvider] = useState<WizardProviderId | null>(null);
  const [emailCopied, setEmailCopied] = useState(false);
  const [keyCopied, setKeyCopied] = useState(false);

  const [manualKey, setManualKey] = useState('');
  const [showManualKey, setShowManualKey] = useState(false);
  const [inputHint, setInputHint] = useState<string | null>(null);
  const [mismatchTarget, setMismatchTarget] = useState<{
    detected: WizardProviderId;
    key: string;
  } | null>(null);

  const [popupBlocked, setPopupBlocked] = useState(false);
  const [portalNote, setPortalNote] = useState<string | null>(null);
  const [analyzing, setAnalyzing] = useState(false);
  const [progressText, setProgressText] = useState('');
  const [result, setResult] = useState<WizardKeyAnalysisResult | null>(null);
  const [selectedModel, setSelectedModel] = useState('');

  const portalLaunchedRef = useRef(false);
  const lastAutoProbedRef = useRef('');
  const isAnalyzingRef = useRef(false);

  const displayEmail = userEmail.trim() || 'Not signed in';
  const electronBridge = getElectronPortalBridge();
  const isElectron = Boolean(electronBridge);

  const resetWizardState = useCallback(() => {
    setStep(0);
    setProvider(null);
    setManualKey('');
    setShowManualKey(false);
    setInputHint(null);
    setMismatchTarget(null);
    setPopupBlocked(false);
    setPortalNote(null);
    setAnalyzing(false);
    setProgressText('');
    setResult(null);
    setSelectedModel('');
    setEmailCopied(false);
    setKeyCopied(false);
    portalLaunchedRef.current = false;
    lastAutoProbedRef.current = '';
    isAnalyzingRef.current = false;
  }, []);

  useEffect(() => {
    if (open) {
      resetWizardState();
      if (initialProvider) {
        setProvider(initialProvider);
        setStep(1);
      }
    }
  }, [open, initialProvider, resetWizardState]);

  const runAnalysis = useCallback(
    async (targetProvider: WizardProviderId, rawKey: string) => {
      if (isAnalyzingRef.current) return;
      const detected = detectApiKeyProvider(rawKey);
      if (!detected.sanitized) {
        setInputHint('Paste your API key first before running analysis.');
        setMismatchTarget(null);
        return;
      }
      if (detected.provider === 'UNKNOWN') {
        setInputHint(detected.hint);
        setMismatchTarget(null);
        return;
      }
      if (detected.provider !== targetProvider && detected.isComplete) {
        setMismatchTarget({ detected: detected.provider, key: detected.sanitized });
        setInputHint(
          `You pasted a ${PROVIDER_DISPLAY_LABEL[detected.provider]} key while setting up ${PROVIDER_DISPLAY_LABEL[targetProvider]}.`
        );
        return;
      }
      if (!detected.isComplete) {
        setInputHint(detected.hint);
        setMismatchTarget(null);
        return;
      }

      setInputHint(null);
      setMismatchTarget(null);
      setManualKey(detected.sanitized);
      setStep(2);
      setAnalyzing(true);
      isAnalyzingRef.current = true;
      setResult(null);
      setProgressText(
        targetProvider === 'GEMINI'
          ? 'Checking Google AI Studio key & available models...'
          : targetProvider === 'OPENROUTER'
            ? 'Probing OpenRouter Free (Nemotron 3 Ultra 550B)...'
            : 'Probing NVIDIA Nemotron 3 Ultra 550B...'
      );

      try {
        let probeResult: WizardKeyAnalysisResult;
        if (targetProvider === 'GEMINI') {
          probeResult = await analyzeGeminiApiKey(detected.sanitized, (status) =>
            setProgressText(status)
          );
        } else if (targetProvider === 'OPENROUTER') {
          const currentProviderSettings = loadAiProviderSettings();
          probeResult = await analyzeOpenRouterApiKey(
            detected.sanitized,
            {
              baseUrl: currentProviderSettings.openRouter.baseUrl,
              corsProxyUrl: currentProviderSettings.openRouter.corsProxyUrl,
            },
            (status) => setProgressText(status)
          );
        } else {
          const currentProviderSettings = loadAiProviderSettings();
          probeResult = await analyzeNvidiaApiKey(
            detected.sanitized,
            {
              baseUrl: currentProviderSettings.nvidia.baseUrl,
              corsProxyUrl: currentProviderSettings.nvidia.corsProxyUrl,
            },
            (status) => setProgressText(status)
          );
        }
        setResult(probeResult);
        setSelectedModel(probeResult.recommendedModel);
        setStep(3);
      } finally {
        setAnalyzing(false);
        isAnalyzingRef.current = false;
      }
    },
    []
  );

  const tryReadClipboardAndAnalyze = useCallback(
    async (silent: boolean) => {
      if (!provider || isAnalyzingRef.current) return;
      if (!navigator.clipboard || typeof navigator.clipboard.readText !== 'function') {
        if (!silent) {
          setInputHint(
            'Clipboard access is unavailable in this browser context. Paste your key manually below.'
          );
        }
        return;
      }
      try {
        const text = await navigator.clipboard.readText();
        const cleaned = sanitizePastedApiKey(text);
        if (!cleaned) {
          if (!silent) {
            setInputHint('Clipboard is empty. Copy your generated API key and try again.');
          }
          return;
        }
        const detected = detectApiKeyProvider(cleaned);
        if (silent) {
          if (detected.provider === 'UNKNOWN' || !detected.isComplete) return;
          if (lastAutoProbedRef.current === cleaned) return;
          lastAutoProbedRef.current = cleaned;
          void runAnalysis(provider, cleaned);
        } else {
          lastAutoProbedRef.current = cleaned;
          setManualKey(cleaned);
          void runAnalysis(provider, cleaned);
        }
      } catch {
        if (!silent) {
          setInputHint(
            'Browser blocked automatic clipboard reading. Paste the key into the input box below and tap Analyze.'
          );
        }
      }
    },
    [provider, runAnalysis]
  );

  // Auto-detect & probe on window focus or Electron portal close
  useEffect(() => {
    if (!open || step !== 1 || !provider) return;

    const onFocus = () => {
      if (!portalLaunchedRef.current) return;
      window.setTimeout(() => {
        void tryReadClipboardAndAnalyze(true);
      }, 250);
    };
    window.addEventListener('focus', onFocus);

    let unsubPortal: (() => void) | undefined;
    if (electronBridge?.onApiPortalClosed) {
      unsubPortal = electronBridge.onApiPortalClosed(() => {
        portalLaunchedRef.current = true;
        window.setTimeout(() => {
          void tryReadClipboardAndAnalyze(true);
        }, 250);
      });
    }

    return () => {
      window.removeEventListener('focus', onFocus);
      unsubPortal?.();
    };
  }, [open, step, provider, electronBridge, tryReadClipboardAndAnalyze]);

  if (!open) return null;

  const handleCopyEmail = async () => {
    if (!userEmail.trim()) return;
    try {
      await navigator.clipboard.writeText(userEmail.trim());
      setEmailCopied(true);
      onNotify?.(`Copied ${userEmail.trim()} to clipboard.`, 'info');
      window.setTimeout(() => setEmailCopied(false), 2000);
    } catch {
      onNotify?.('Copy manually: ' + userEmail.trim(), 'info');
    }
  };

  const handleCopyVerifiedKey = async () => {
    if (!result?.sanitizedKey) return;
    try {
      await navigator.clipboard.writeText(result.sanitizedKey);
      setKeyCopied(true);
      window.setTimeout(() => setKeyCopied(false), 2000);
    } catch {
      onNotify?.('Unable to copy key to clipboard.', 'error');
    }
  };

  const handleChooseProvider = (chosen: WizardProviderId) => {
    setProvider(chosen);
    setStep(1);
    setManualKey('');
    setInputHint(null);
    setMismatchTarget(null);
    setPopupBlocked(false);
    setPortalNote(null);
    setResult(null);
    portalLaunchedRef.current = false;
    lastAutoProbedRef.current = '';
  };

  const handleLaunchPortal = async () => {
    if (!provider) return;
    const url =
      provider === 'GEMINI'
        ? GEMINI_PORTAL_URL
        : provider === 'OPENROUTER'
          ? OPENROUTER_PORTAL_URL
          : NVIDIA_PORTAL_URL;
    const label = PROVIDER_DISPLAY_LABEL[provider];
    portalLaunchedRef.current = true;
    setPopupBlocked(false);
    setPortalNote(null);

    if (electronBridge?.openApiPortal) {
      const res = await electronBridge.openApiPortal({
        url,
        email: userEmail.trim(),
        providerLabel: label,
      });
      if (!res.ok) {
        setPortalNote(res.error || 'Could not open portal window. Use the link or copy your key manually.');
      } else if (res.mode === 'system_browser') {
        setPortalNote('Opened in your system browser. Return here after copying your API key to auto-analyze.');
      } else {
        setPortalNote('Opened portal window. Close it after copying your key to auto-analyze.');
      }
      return;
    }

    const webRes = openPortalForWeb(url);
    if (!webRes.opened) {
      setPopupBlocked(true);
      setPortalNote('Your browser blocked the popup window. Allow popups or open the portal link below.');
    } else {
      setPortalNote('Portal opened in a new window. Copy your key and return here to auto-analyze.');
    }
  };

  const handleApplyAndActivate = () => {
    if (!result || !result.ok) return;
    const acct = userEmail.trim() || 'current user';
    if (result.provider === 'GEMINI') {
      onApplyGemini({
        apiKey: result.sanitizedKey,
        model: selectedModel || result.recommendedModel,
      });
      onNotify?.(`Google AI Studio (Gemini) activated for ${acct}`, 'success');
      onClose();
      return;
    }

    const current = loadAiProviderSettings();
    const chosenModel = selectedModel || result.recommendedModel;

    if (result.provider === 'OPENROUTER') {
      const isPreset = OPENROUTER_MODEL_PRESETS.some((p) => p.id === chosenModel);
      const updated = saveAiProviderSettings({
        activeProvider: 'OPENROUTER',
        nvidia: current.nvidia,
        openRouter: {
          ...current.openRouter,
          apiKey: result.sanitizedKey,
          modelSelection: isPreset ? chosenModel : 'CUSTOM',
          customModelId: isPreset ? current.openRouter.customModelId : chosenModel,
          autoFallbackToDefault: true,
        },
      });
      onApplyNvidia({ settings: updated });
      onNotify?.(`OpenRouter Free (Ultra 550B) activated for ${acct}`, 'success');
      onClose();
      return;
    }

    const isPreset = NVIDIA_MODEL_PRESETS.some((p) => p.id === chosenModel);
    const updated = saveAiProviderSettings({
      activeProvider: 'NVIDIA_NEMOTRON',
      nvidia: {
        ...current.nvidia,
        apiKey: result.sanitizedKey,
        modelSelection: isPreset ? chosenModel : 'CUSTOM',
        customModelId: isPreset ? current.nvidia.customModelId : chosenModel,
        autoFallbackToDefault: true,
      },
      openRouter: current.openRouter,
    });
    onApplyNvidia({ settings: updated });
    onNotify?.(`NVIDIA Nemotron activated for ${acct}`, 'success');
    onClose();
  };

  const portalUrl =
    provider === 'GEMINI'
      ? GEMINI_PORTAL_URL
      : provider === 'OPENROUTER'
        ? OPENROUTER_PORTAL_URL
        : NVIDIA_PORTAL_URL;
  const providerTitle = provider ? PROVIDER_DISPLAY_LABEL[provider] : '';

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="quick_api_wizard_title"
      data-testid="quick_api_wizard_modal"
    >
      <div className="w-full max-w-2xl max-h-[90vh] overflow-y-auto rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        {/* Header */}
        <div className="flex flex-wrap items-start justify-between gap-3 border-b border-[var(--gvpl-border)] px-5 py-4 bg-[var(--gvpl-header)]/50">
          <div className="min-w-0 space-y-1.5">
            <div className="flex items-center gap-2">
              <Wand2 className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
              <h2
                id="quick_api_wizard_title"
                className="text-base font-bold text-[var(--gvpl-text)]"
              >
                Quick API Setup Wizard
              </h2>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1.5 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-0.5 text-[11px] font-medium text-[var(--gvpl-text-sec)]">
                <ShieldCheck className="w-3 h-3 text-emerald-600 dark:text-emerald-400" />
                <span>Account: {displayEmail}</span>
              </span>
              {userEmail.trim() && (
                <button
                  type="button"
                  onClick={handleCopyEmail}
                  data-testid="wizard_copy_email_btn"
                  className="inline-flex items-center gap-1 rounded-full border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent)]/10 px-2.5 py-0.5 text-[11px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)]/20 transition-colors"
                >
                  {emailCopied ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                  <span>{emailCopied ? 'Copied' : 'Copy Email'}</span>
                </button>
              )}
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close Quick API Setup Wizard"
            data-testid="wizard_close_btn"
            className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)] transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* 3-Step Visual Progress Bar (shown once a provider is selected) */}
        {step > 0 && (
          <div className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/60 px-5 py-3">
            <div className="grid grid-cols-3 gap-2">
              {STEP_LABELS.map((label, idx) => {
                const stepNumber = (idx + 1) as WizardStep;
                const isDone = step > stepNumber || (step === 3 && stepNumber === 3 && result?.ok);
                const isCurrent = step === stepNumber;
                return (
                  <div key={label} className="space-y-1">
                    <div
                      className={`h-1.5 rounded-full transition-colors ${
                        isDone
                          ? 'bg-emerald-500'
                          : isCurrent
                            ? 'bg-[var(--gvpl-accent)]'
                            : 'bg-[var(--gvpl-border)]'
                      }`}
                    />
                    <div
                      className={`text-[10px] font-semibold truncate ${
                        isDone
                          ? 'text-emerald-700 dark:text-emerald-300'
                          : isCurrent
                            ? 'text-[var(--gvpl-accent)]'
                            : 'text-[var(--gvpl-text-meta)]'
                      }`}
                    >
                      {label}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {/* Body */}
        <div className="p-5 space-y-4">
          {/* STEP 0: Provider Selection */}
          {step === 0 && (
            <div className="space-y-4">
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Choose a provider to start the guided 3-step setup. Your API key is stored strictly
                on this device for <strong>{displayEmail}</strong> and is never synced to Firestore
                or shared with other users.
              </p>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <button
                  type="button"
                  onClick={() => handleChooseProvider('GEMINI')}
                  data-testid="wizard_select_gemini"
                  className="text-left rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-4 hover:border-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)]/6 transition-all space-y-2"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-[var(--gvpl-accent)]/12 text-[var(--gvpl-accent)]">
                      <Sparkles className="w-5 h-5" />
                    </div>
                    <span className="rounded px-1.5 py-0.5 text-[10px] font-bold uppercase bg-[var(--gvpl-accent)]/10 text-[var(--gvpl-accent)]">
                      Gemini
                    </span>
                  </div>
                  <div>
                    <div className="text-sm font-bold text-[var(--gvpl-text)]">
                      Google AI Studio (Gemini)
                    </div>
                    <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)] mt-0.5">
                      aistudio.google.com/app/apikey
                    </div>
                  </div>
                  <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                    Direct personal Gemini key setup with automatic model detection and instant
                    activation on Default AI.
                  </p>
                </button>

                <button
                  type="button"
                  onClick={() => handleChooseProvider('NVIDIA_NEMOTRON')}
                  data-testid="wizard_select_nvidia"
                  className="text-left rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-4 hover:border-emerald-500 hover:bg-emerald-500/6 transition-all space-y-2"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-500/12 text-emerald-600 dark:text-emerald-400">
                      <Cpu className="w-5 h-5" />
                    </div>
                    <span className="rounded px-1.5 py-0.5 text-[10px] font-bold uppercase bg-emerald-500/10 text-emerald-700 dark:text-emerald-300">
                      NVIDIA NIM
                    </span>
                  </div>
                  <div>
                    <div className="text-sm font-bold text-[var(--gvpl-text)]">
                      NVIDIA Nemotron (Ultra / Super)
                    </div>
                    <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)] mt-0.5">
                      build.nvidia.com/settings/api-keys
                    </div>
                  </div>
                  <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                    Generates an OpenAI-compatible nvapi key with automatic Ultra 404 to Super VL
                    fallback probing.
                  </p>
                </button>

                <button
                  type="button"
                  onClick={() => handleChooseProvider('OPENROUTER')}
                  data-testid="wizard_select_openrouter"
                  className="text-left rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-4 hover:border-indigo-500 hover:bg-indigo-500/6 transition-all space-y-2"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-indigo-500/12 text-indigo-600 dark:text-indigo-400">
                      <Globe className="w-5 h-5" />
                    </div>
                    <span className="rounded px-1.5 py-0.5 text-[10px] font-bold uppercase bg-indigo-500/10 text-indigo-700 dark:text-indigo-300">
                      Free Ultra
                    </span>
                  </div>
                  <div>
                    <div className="text-sm font-bold text-[var(--gvpl-text)]">
                      OpenRouter Free (Ultra 550B)
                    </div>
                    <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)] mt-0.5">
                      openrouter.ai/keys
                    </div>
                  </div>
                  <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                    Free Nemotron 3 Ultra 550B access with its own isolated key slot that keeps your
                    NVIDIA and Gemini keys untouched.
                  </p>
                </button>
              </div>
            </div>
          )}

          {/* STEP 1: Sign In & Generate Key */}
          {step === 1 && provider && (
            <div className="space-y-4">
              <div className="flex items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => setStep(0)}
                  className="inline-flex items-center gap-1 text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Change Provider</span>
                </button>
                <span className="text-[11px] font-semibold text-[var(--gvpl-text-meta)]">
                  {providerTitle}
                </span>
              </div>

              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 p-4 space-y-2">
                <div className="text-xs font-bold text-[var(--gvpl-text)]">
                  Quick Steps to Generate Your Key
                </div>
                <ol className="list-decimal list-inside space-y-1 text-xs text-[var(--gvpl-text-sec)]">
                  <li>
                    Open{' '}
                    <strong>
                      {provider === 'GEMINI'
                        ? 'Google AI Studio'
                        : provider === 'OPENROUTER'
                          ? 'OpenRouter Keys'
                          : 'NVIDIA Build'}
                    </strong>{' '}
                    and sign in with <strong className="font-mono">{displayEmail}</strong>.
                  </li>
                  <li>
                    {provider === 'GEMINI'
                      ? 'Click "Create API key", choose a project, and copy the key starting with "AIza".'
                      : provider === 'OPENROUTER'
                        ? 'Click "Create Key" and copy the key starting with "sk-or-".'
                        : 'Generate an API key from Settings -> API Keys and copy the key starting with "nvapi-".'}
                  </li>
                  <li>
                    {isElectron
                      ? 'Close the portal window when copied — GVPL will auto-detect and probe your key.'
                      : 'Return to this tab after copying — GVPL will auto-detect and probe your key.'}
                  </li>
                </ol>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={handleLaunchPortal}
                  data-testid="wizard_launch_portal_btn"
                  className={`inline-flex items-center gap-1.5 rounded-lg px-4 py-2.5 text-xs font-semibold text-white transition-colors ${
                    provider === 'NVIDIA_NEMOTRON'
                      ? 'bg-emerald-600 hover:bg-emerald-700'
                      : provider === 'OPENROUTER'
                        ? 'bg-indigo-600 hover:bg-indigo-700'
                        : 'bg-[var(--gvpl-accent)] hover:opacity-90'
                  }`}
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  <span>
                    Open{' '}
                    {provider === 'GEMINI'
                      ? 'Google AI Studio'
                      : provider === 'OPENROUTER'
                        ? 'OpenRouter'
                        : 'NVIDIA Build'}{' '}
                    Portal
                  </span>
                </button>
                <button
                  type="button"
                  onClick={() => void tryReadClipboardAndAnalyze(false)}
                  data-testid="wizard_analyze_clipboard_btn"
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3.5 py-2.5 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)] transition-colors"
                >
                  <KeyRound className="w-3.5 h-3.5" />
                  <span>I&apos;ve Copied My API Key — Analyze Now</span>
                </button>
              </div>

              {(portalNote || popupBlocked) && (
                <div
                  className={`rounded-md border px-3 py-2 text-[11px] flex items-start gap-2 ${
                    popupBlocked
                      ? 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200'
                      : 'border-[var(--gvpl-accent)]/35 bg-[var(--gvpl-accent)]/8 text-[var(--gvpl-text)]'
                  }`}
                >
                  <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
                  <div className="space-y-1">
                    <div>{portalNote}</div>
                    {popupBlocked && (
                      <a
                        href={portalUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1 font-semibold underline"
                      >
                        <span>Open {portalUrl} in a new tab</span>
                        <ExternalLink className="w-3 h-3" />
                      </a>
                    )}
                  </div>
                </div>
              )}

              {/* Manual Paste Fallback */}
              <div className="border-t border-[var(--gvpl-border)] pt-4 space-y-2">
                <label
                  htmlFor="wizard_manual_key_input"
                  className="text-xs font-semibold text-[var(--gvpl-text)] block"
                >
                  Or Paste Your API Key Manually
                </label>
                <div className="flex items-center gap-2">
                  <input
                    id="wizard_manual_key_input"
                    data-testid="wizard_manual_key_input"
                    type={showManualKey ? 'text' : 'password'}
                    autoComplete="off"
                    spellCheck={false}
                    value={manualKey}
                    onChange={(e) => {
                      setManualKey(e.target.value);
                      setInputHint(null);
                      setMismatchTarget(null);
                    }}
                    placeholder={
                      provider === 'GEMINI'
                        ? 'AIzaSy...'
                        : provider === 'OPENROUTER'
                          ? 'sk-or-v1-...'
                          : 'nvapi-...'
                    }
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40"
                  />
                  <button
                    type="button"
                    onClick={() => setShowManualKey((v) => !v)}
                    aria-label={showManualKey ? 'Hide pasted key' : 'Show pasted key'}
                    className="inline-flex items-center justify-center rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2 text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]"
                  >
                    {showManualKey ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                  <button
                    type="button"
                    onClick={() => void runAnalysis(provider, manualKey)}
                    data-testid="wizard_paste_analyze_btn"
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-text)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-card)] hover:opacity-90 transition-opacity shrink-0"
                  >
                    <span>Analyze</span>
                    <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                </div>

                {inputHint && (
                  <div className="rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-200 space-y-2">
                    <div className="flex items-start gap-2">
                      <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
                      <span>{inputHint}</span>
                    </div>
                    {mismatchTarget && (
                      <button
                        type="button"
                        data-testid="wizard_switch_provider_btn"
                        onClick={() => {
                          const target = mismatchTarget.detected;
                          const key = mismatchTarget.key;
                          setProvider(target);
                          setMismatchTarget(null);
                          setInputHint(null);
                          void runAnalysis(target, key);
                        }}
                        className="inline-flex items-center gap-1 rounded-md bg-amber-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-amber-700"
                      >
                        <span>
                          Switch to {PROVIDER_DISPLAY_LABEL[mismatchTarget.detected]} &amp; Analyze
                        </span>
                        <ArrowRight className="w-3 h-3" />
                      </button>
                    )}
                  </div>
                )}
              </div>
            </div>
          )}

          {/* STEP 2: Smart Key Analysis & Model Probe */}
          {step === 2 && (
            <div
              className="py-10 flex flex-col items-center justify-center text-center space-y-3"
              data-testid="wizard_probing_state"
            >
              <Loader2 className="w-8 h-8 animate-spin text-[var(--gvpl-accent)]" />
              <div className="text-sm font-bold text-[var(--gvpl-text)]">
                Analyzing Key &amp; Probing Best Model
              </div>
              <p className="text-xs text-[var(--gvpl-text-sec)] max-w-md">
                {progressText || 'Verifying API key securely from this device...'}
              </p>
              <div className="inline-flex items-center gap-1.5 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1 text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                <span>{maskWizardApiKey(manualKey)}</span>
              </div>
            </div>
          )}

          {/* STEP 3: Summary & 1-Tap Apply */}
          {step === 3 && result && (
            <div className="space-y-4" data-testid="wizard_summary_card">
              <div
                className={`rounded-xl border p-4 space-y-3 ${
                  result.ok
                    ? 'border-emerald-500/45 bg-emerald-500/8'
                    : 'border-rose-500/45 bg-rose-500/8'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    {result.ok ? (
                      <CheckCircle2 className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0" />
                    ) : (
                      <AlertTriangle className="w-5 h-5 text-rose-600 dark:text-rose-400 shrink-0" />
                    )}
                    <div>
                      <div className="text-sm font-bold text-[var(--gvpl-text)]">
                        {PROVIDER_DISPLAY_LABEL[result.provider]}
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                        {result.message}
                      </div>
                    </div>
                  </div>
                  <div className="flex items-center gap-1.5">
                    {result.latencyMs > 0 && (
                      <span className="rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-0.5 text-[10px] font-mono font-semibold text-[var(--gvpl-text-sec)]">
                        {result.latencyMs} ms
                      </span>
                    )}
                    <span
                      data-testid="wizard_status_badge"
                      className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold uppercase ${
                        result.ok
                          ? 'bg-emerald-600 text-white'
                          : 'bg-rose-600 text-white'
                      }`}
                    >
                      {result.statusLabel}
                    </span>
                  </div>
                </div>

                {/* Masked Key Preview + Copy Key */}
                <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2">
                  <div className="min-w-0">
                    <div className="text-[10px] font-semibold uppercase tracking-wide text-[var(--gvpl-text-meta)]">
                      Key Preview (Stored Device-Local Only)
                    </div>
                    <div className="text-xs font-mono font-bold text-[var(--gvpl-text)]">
                      {result.maskedKey}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={handleCopyVerifiedKey}
                    data-testid="wizard_copy_key_btn"
                    className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-[11px] font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]"
                  >
                    {keyCopied ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
                    <span>{keyCopied ? 'Copied' : 'Copy Key'}</span>
                  </button>
                </div>

                {/* Fallback Note */}
                {result.fallbackNote && (
                  <div className="rounded-lg border border-amber-500/40 bg-amber-500/12 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-200 flex items-start gap-2">
                    <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
                    <span>{result.fallbackNote}</span>
                  </div>
                )}

                {/* Recommended Model Dropdown */}
                {result.ok && (
                  <div className="space-y-1">
                    <label
                      htmlFor="wizard_model_override"
                      className="text-xs font-semibold text-[var(--gvpl-text)] block"
                    >
                      Recommended Working Model
                    </label>
                    <select
                      id="wizard_model_override"
                      data-testid="wizard_model_select"
                      value={selectedModel}
                      onChange={(e) => setSelectedModel(e.target.value)}
                      className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-mono text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-emerald-500/40"
                    >
                      {result.availableModels.map((m) => (
                        <option key={m} value={m}>
                          {m}
                          {m === result.recommendedModel ? ' (Recommended)' : ''}
                        </option>
                      ))}
                    </select>
                    <p className="text-[10px] text-[var(--gvpl-text-meta)]">
                      {result.provider === 'GEMINI'
                        ? 'Applying saves this key to your account slot, sets Key Preference to Personal Key, and activates Default AI.'
                        : result.provider === 'OPENROUTER'
                          ? 'Applying saves this key to its separate OpenRouter account slot (leaving NVIDIA & Gemini untouched), activates OpenRouter Free, and keeps Auto-Fallback enabled.'
                          : 'Applying saves this key to your account slot, activates NVIDIA Nemotron, and keeps Auto-Fallback to Default AI enabled.'}
                    </p>
                  </div>
                )}
              </div>

              <div className="flex flex-wrap items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setStep(1);
                    setResult(null);
                  }}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Try Another Key</span>
                </button>
                <div className="flex items-center gap-2">
                  {!result.ok && provider && (
                    <button
                      type="button"
                      onClick={() => void runAnalysis(provider, manualKey)}
                      disabled={analyzing}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent)]/10 px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)]/20"
                    >
                      <span>Re-Analyze Key</span>
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={handleApplyAndActivate}
                    disabled={!result.ok}
                    data-testid="wizard_apply_activate_btn"
                    className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white hover:bg-emerald-700 disabled:opacity-45 disabled:cursor-not-allowed transition-colors"
                  >
                    <Check className="w-3.5 h-3.5" />
                    <span>Apply &amp; Activate API Key</span>
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
