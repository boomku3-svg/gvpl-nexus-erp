import type { AiHumorLevel, AiPersonaVibe } from '../data/aiKnowledgeCatalog';
import type { ScreenCopilotLanguage } from './geminiAi';

export interface AiLanguageOption {
  value: ScreenCopilotLanguage;
  label: string;
  shortLabel: string;
  locale: string;
}

export const AI_LANGUAGE_OPTIONS: AiLanguageOption[] = [
  { value: 'AUTO', label: 'Auto (Match Prompt)', shortLabel: 'Auto', locale: 'en-IN' },
  { value: 'ENGLISH', label: 'English', shortLabel: 'EN', locale: 'en-IN' },
  { value: 'HINDI', label: 'Hindi (Devanagari)', shortLabel: 'HI', locale: 'hi-IN' },
  { value: 'HINGLISH', label: 'Hinglish (Roman)', shortLabel: 'Hinglish', locale: 'hi-IN' },
  { value: 'GUJARATI', label: 'Gujarati', shortLabel: 'GU', locale: 'gu-IN' },
  { value: 'MARATHI', label: 'Marathi', shortLabel: 'MR', locale: 'mr-IN' },
  { value: 'TAMIL', label: 'Tamil', shortLabel: 'TA', locale: 'ta-IN' },
];

const VALID_LANGUAGES = new Set<ScreenCopilotLanguage>(AI_LANGUAGE_OPTIONS.map((o) => o.value));

export interface DostUserPrefs {
  vibe: AiPersonaVibe;
  humorLevel: AiHumorLevel;
  language: ScreenCopilotLanguage;
  autoSpeak: boolean;
  favoriteCommandIds: string[];
  recentPrompts: string[];
}

const STORAGE_KEY = 'gvpl_dost_prefs_v1';
const PREFS_EVENT = 'gvpl:dost-prefs-changed';

const DEFAULT_PREFS: DostUserPrefs = {
  vibe: 'FUNNY_DOST',
  humorLevel: 'PLAYFUL',
  language: 'AUTO',
  autoSpeak: false,
  favoriteCommandIds: [
    'cmd_low_stock',
    'cmd_explain_screen',
    'cmd_prc_delay',
    'cmd_hydro_log',
  ],
  recentPrompts: [],
};

export function loadDostPrefs(): DostUserPrefs {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_PREFS;
    const parsed = JSON.parse(raw) as Partial<DostUserPrefs>;
    const lang = parsed.language && VALID_LANGUAGES.has(parsed.language) ? parsed.language : DEFAULT_PREFS.language;
    return {
      vibe: parsed.vibe || DEFAULT_PREFS.vibe,
      humorLevel: parsed.humorLevel || DEFAULT_PREFS.humorLevel,
      language: lang,
      autoSpeak: Boolean(parsed.autoSpeak),
      favoriteCommandIds: Array.isArray(parsed.favoriteCommandIds)
        ? parsed.favoriteCommandIds.filter((x) => typeof x === 'string')
        : DEFAULT_PREFS.favoriteCommandIds,
      recentPrompts: Array.isArray(parsed.recentPrompts)
        ? parsed.recentPrompts.filter((x) => typeof x === 'string').slice(0, 8)
        : [],
    };
  } catch {
    return DEFAULT_PREFS;
  }
}

export function saveDostPrefs(next: DostUserPrefs): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    window.dispatchEvent(new CustomEvent<DostUserPrefs>(PREFS_EVENT, { detail: next }));
  } catch {
    // ignore quota errors
  }
}

export function subscribeDostPrefs(listener: (prefs: DostUserPrefs) => void): () => void {
  if (typeof window === 'undefined') return () => {};
  const onCustom = (ev: Event) => {
    const detail = (ev as CustomEvent<DostUserPrefs>).detail;
    listener(detail || loadDostPrefs());
  };
  const onStorage = (ev: StorageEvent) => {
    if (ev.key === STORAGE_KEY) {
      listener(loadDostPrefs());
    }
  };
  window.addEventListener(PREFS_EVENT, onCustom);
  window.addEventListener('storage', onStorage);
  return () => {
    window.removeEventListener(PREFS_EVENT, onCustom);
    window.removeEventListener('storage', onStorage);
  };
}

export function resolveSpeechLocale(languageMode: ScreenCopilotLanguage, textHint = ''): string {
  switch (languageMode) {
    case 'ENGLISH':
      return 'en-IN';
    case 'HINDI':
    case 'HINGLISH':
      return 'hi-IN';
    case 'GUJARATI':
      return 'gu-IN';
    case 'MARATHI':
      return 'mr-IN';
    case 'TAMIL':
      return 'ta-IN';
    case 'AUTO':
    default: {
      if (/[\u0A80-\u0AFF]/.test(textHint)) return 'gu-IN';
      if (/[\u0B80-\u0BFF]/.test(textHint)) return 'ta-IN';
      if (/[\u0900-\u097F]/.test(textHint)) return 'hi-IN';
      return 'en-IN';
    }
  }
}

export function pushRecentPrompt(prefs: DostUserPrefs, promptText: string): DostUserPrefs {
  const clean = promptText.trim();
  if (!clean) return prefs;
  const deduped = [clean, ...prefs.recentPrompts.filter((p) => p !== clean)].slice(0, 8);
  const next = { ...prefs, recentPrompts: deduped };
  saveDostPrefs(next);
  return next;
}

export function toggleFavoriteCommand(prefs: DostUserPrefs, commandId: string): DostUserPrefs {
  const exists = prefs.favoriteCommandIds.includes(commandId);
  const nextIds = exists
    ? prefs.favoriteCommandIds.filter((id) => id !== commandId)
    : [...prefs.favoriteCommandIds, commandId];
  const next = { ...prefs, favoriteCommandIds: nextIds };
  saveDostPrefs(next);
  return next;
}

export function stripMarkdownForSpeech(raw: string): string {
  return raw
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/\|/g, ' ')
    .replace(/[*#_`>-]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function isTtsSupported(): boolean {
  return typeof window !== 'undefined' && 'speechSynthesis' in window;
}

export function speakText(
  rawText: string,
  options?: { lang?: string; onEnd?: () => void }
): boolean {
  if (!isTtsSupported()) return false;
  try {
    window.speechSynthesis.cancel();
    const cleaned = stripMarkdownForSpeech(rawText);
    if (!cleaned) return false;
    const utterance = new SpeechSynthesisUtterance(cleaned);
    utterance.lang = options?.lang || 'en-IN';
    utterance.rate = 1.02;
    utterance.pitch = 1.0;
    if (options?.onEnd) {
      utterance.onend = options.onEnd;
      utterance.onerror = options.onEnd;
    }
    window.speechSynthesis.speak(utterance);
    return true;
  } catch {
    return false;
  }
}

export function stopSpeaking(): void {
  if (isTtsSupported()) {
    try {
      window.speechSynthesis.cancel();
    } catch {
      // ignore
    }
  }
}

interface WebSpeechRecognitionLike {
  lang: string;
  interimResults: boolean;
  maxAlternatives: number;
  continuous: boolean;
  onresult: ((ev: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onerror: ((ev: { error?: string }) => void) | null;
  onend: (() => void) | null;
  start: () => void;
  stop: () => void;
}

export function isVoiceInputSupported(): boolean {
  if (typeof window === 'undefined') return false;
  const w = window as unknown as Record<string, unknown>;
  return Boolean(w.SpeechRecognition || w.webkitSpeechRecognition);
}

export function startWebSpeechRecognition(callbacks: {
  lang?: string;
  onTranscript: (text: string) => void;
  onError: (msg: string) => void;
  onEnd: () => void;
}): (() => void) | null {
  if (typeof window === 'undefined') {
    callbacks.onError('Voice input is only available in browser sessions.');
    return null;
  }
  const w = window as unknown as {
    SpeechRecognition?: new () => WebSpeechRecognitionLike;
    webkitSpeechRecognition?: new () => WebSpeechRecognitionLike;
  };
  const Ctor = w.SpeechRecognition || w.webkitSpeechRecognition;
  if (!Ctor) {
    callbacks.onError('Voice Mic is not supported in this browser. Try Chrome or Edge.');
    return null;
  }

  try {
    const rec = new Ctor();
    rec.lang = callbacks.lang || 'en-IN';
    rec.interimResults = false;
    rec.maxAlternatives = 1;
    rec.continuous = false;
    rec.onresult = (event) => {
      const first = event.results?.[0]?.[0]?.transcript;
      if (first && first.trim()) {
        callbacks.onTranscript(first.trim());
      }
    };
    rec.onerror = (event) => {
      const code = event?.error || 'unknown';
      callbacks.onError(
        code === 'not-allowed'
          ? 'Microphone permission denied. Please allow mic access and try again.'
          : `Voice recognition stopped (${code}).`
      );
    };
    rec.onend = () => callbacks.onEnd();
    rec.start();
    return () => {
      try {
        rec.stop();
      } catch {
        // ignore
      }
    };
  } catch (err) {
    callbacks.onError(err instanceof Error ? err.message : 'Could not start voice mic.');
    return null;
  }
}
