import React, { useEffect, useRef, useState } from 'react';
import {
  Brain,
  Check,
  ChevronDown,
  ChevronRight,
  Cpu,
  Globe,
  Settings2,
  Sparkles,
} from 'lucide-react';
import {
  getActiveProviderBadge,
  loadAiProviderSettings,
  subscribeAiProviderSettings,
  switchActiveAiProvider,
  type AiProviderId,
  type AiProviderSettings,
} from '../lib/aiProviderConfig';

export const useAiProviderSettings = (): AiProviderSettings => {
  const [settings, setSettings] = useState<AiProviderSettings>(() => loadAiProviderSettings());
  useEffect(() => {
    setSettings(loadAiProviderSettings());
    return subscribeAiProviderSettings(setSettings);
  }, []);
  return settings;
};

export const AiProviderQuickBadge: React.FC<{
  onOpenSettings?: () => void;
  compact?: boolean;
}> = ({ onOpenSettings, compact = false }) => {
  const settings = useAiProviderSettings();
  const badge = getActiveProviderBadge(settings);
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDocClick = (ev: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(ev.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, [open]);

  const selectProvider = (provider: AiProviderId) => {
    switchActiveAiProvider(provider);
    setOpen(false);
  };

  const isNvidia = badge.provider === 'NVIDIA_NEMOTRON';
  const isOpenRouter = badge.provider === 'OPENROUTER';

  return (
    <div ref={containerRef} className="relative inline-flex items-center">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label={`Active AI provider: ${badge.label}. Click to switch provider.`}
        aria-expanded={open}
        data-testid="ai_provider_quick_badge"
        className={`inline-flex items-center gap-1.5 rounded-full border font-semibold transition-colors ${
          compact ? 'px-2 py-0.5 text-[10px]' : 'px-2.5 py-1 text-[11px]'
        } ${
          isNvidia
            ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/15'
            : isOpenRouter
              ? 'border-indigo-500/40 bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/15'
              : 'border-[var(--gvpl-accent)]/35 bg-[var(--gvpl-accent)]/10 text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)]/15'
        }`}
      >
        {isNvidia ? (
          <Cpu className="w-3 h-3 shrink-0" />
        ) : isOpenRouter ? (
          <Globe className="w-3 h-3 shrink-0" />
        ) : (
          <Sparkles className="w-3 h-3 shrink-0" />
        )}
        <span className="truncate max-w-[140px]">{badge.label}</span>
        <ChevronDown className={`w-3 h-3 transition-transform ${open ? 'rotate-180' : ''}`} />
      </button>

      {open && (
        <div
          role="menu"
          className="absolute right-0 top-full mt-1.5 z-50 w-64 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-lg p-1.5 space-y-1"
        >
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
            Switch Active AI Provider
          </div>
          <button
            type="button"
            role="menuitemradio"
            aria-checked={settings.activeProvider === 'DEFAULT'}
            onClick={() => selectProvider('DEFAULT')}
            className={`w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-md text-left text-xs transition-colors ${
              settings.activeProvider === 'DEFAULT'
                ? 'bg-[var(--gvpl-accent)]/10 text-[var(--gvpl-accent)] font-semibold'
                : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)]'
            }`}
          >
            <span className="flex items-center gap-2 min-w-0">
              <Sparkles className="w-3.5 h-3.5 shrink-0" />
              <span className="truncate">
                <span className="block">Existing Default AI</span>
                <span className="block text-[10px] text-[var(--gvpl-text-meta)] font-normal">Current ERP AI</span>
              </span>
            </span>
            {settings.activeProvider === 'DEFAULT' && <Check className="w-3.5 h-3.5 shrink-0" />}
          </button>

          <button
            type="button"
            role="menuitemradio"
            aria-checked={settings.activeProvider === 'NVIDIA_NEMOTRON'}
            onClick={() => selectProvider('NVIDIA_NEMOTRON')}
            className={`w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-md text-left text-xs transition-colors ${
              settings.activeProvider === 'NVIDIA_NEMOTRON'
                ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 font-semibold'
                : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)]'
            }`}
          >
            <span className="flex items-center gap-2 min-w-0">
              <Cpu className="w-3.5 h-3.5 shrink-0" />
              <span className="truncate">
                <span className="block">NVIDIA Nemotron</span>
                <span className="block text-[10px] text-[var(--gvpl-text-meta)] font-normal">
                  {settings.nvidia.apiKey.trim() ? 'OpenAI-Compatible API' : 'Add API key in Settings'}
                </span>
              </span>
            </span>
            {settings.activeProvider === 'NVIDIA_NEMOTRON' && <Check className="w-3.5 h-3.5 shrink-0" />}
          </button>

          <button
            type="button"
            role="menuitemradio"
            aria-checked={settings.activeProvider === 'OPENROUTER'}
            onClick={() => selectProvider('OPENROUTER')}
            className={`w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-md text-left text-xs transition-colors ${
              settings.activeProvider === 'OPENROUTER'
                ? 'bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 font-semibold'
                : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)]'
            }`}
          >
            <span className="flex items-center gap-2 min-w-0">
              <Globe className="w-3.5 h-3.5 shrink-0" />
              <span className="truncate">
                <span className="block">OpenRouter (Ultra 550B)</span>
                <span className="block text-[10px] text-[var(--gvpl-text-meta)] font-normal">
                  {settings.openRouter.apiKey.trim() ? 'Free Nemotron 3 Ultra 550B' : 'Add sk-or- key in Settings'}
                </span>
              </span>
            </span>
            {settings.activeProvider === 'OPENROUTER' && <Check className="w-3.5 h-3.5 shrink-0" />}
          </button>

          {onOpenSettings && (
            <>
              <div className="h-px bg-[var(--gvpl-border)] my-1" />
              <button
                type="button"
                role="menuitem"
                onClick={() => {
                  setOpen(false);
                  onOpenSettings();
                }}
                className="w-full flex items-center gap-2 px-2.5 py-1.5 rounded-md text-xs font-medium text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)] hover:text-[var(--gvpl-text)] transition-colors"
              >
                <Settings2 className="w-3.5 h-3.5" />
                <span>AI Provider Settings</span>
              </button>
            </>
          )}
        </div>
      )}
    </div>
  );
};

export const CollapsibleThinkingBlock: React.FC<{
  reasoning: string;
  isStreaming?: boolean;
  hasContent?: boolean;
}> = ({ reasoning, isStreaming = false, hasContent = false }) => {
  const [expanded, setExpanded] = useState<boolean>(isStreaming && !hasContent);
  const userToggledRef = useRef(false);

  useEffect(() => {
    if (userToggledRef.current) return;
    if (isStreaming && !hasContent) {
      setExpanded(true);
    } else if (hasContent) {
      setExpanded(false);
    }
  }, [isStreaming, hasContent]);

  if (!reasoning || !reasoning.trim()) return null;

  return (
    <div className="mb-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/80 overflow-hidden">
      <button
        type="button"
        onClick={() => {
          userToggledRef.current = true;
          setExpanded((v) => !v);
        }}
        aria-expanded={expanded}
        className="w-full flex items-center justify-between gap-2 px-2.5 py-1.5 text-[11px] font-semibold text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]/60 transition-colors"
      >
        <span className="flex items-center gap-1.5 min-w-0">
          <Brain className={`w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400 shrink-0 ${isStreaming && !hasContent ? 'animate-pulse' : ''}`} />
          <span className="truncate">
            {isStreaming && !hasContent ? 'Thinking...' : 'Thought Process'}
          </span>
        </span>
        <span className="flex items-center gap-1 text-[10px] text-[var(--gvpl-text-meta)] shrink-0">
          <span>{expanded ? 'Hide' : 'Show'}</span>
          {expanded ? <ChevronDown className="w-3 h-3" /> : <ChevronRight className="w-3 h-3" />}
        </span>
      </button>
      {expanded && (
        <div className="px-2.5 py-2 border-t border-[var(--gvpl-border)] text-[11px] leading-relaxed font-mono whitespace-pre-wrap text-[var(--gvpl-text-sec)] max-h-56 overflow-y-auto">
          {reasoning}
        </div>
      )}
    </div>
  );
};
