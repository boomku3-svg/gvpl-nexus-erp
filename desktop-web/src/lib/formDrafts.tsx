import React, { useEffect, useRef } from 'react';
import { History, RotateCcw } from 'lucide-react';
import { notifyDraftClearedIfNoneRemain } from './swUpdateGuard';

const DRAFT_PREFIX = 'gvpl_form_draft_v1:';
const DEFAULT_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000;

interface StoredDraftEnvelope<T> {
  updatedAt: number;
  data: T;
}

export function saveLocalDraft<T>(draftKey: string, data: T): void {
  if (!draftKey) return;
  try {
    const payload: StoredDraftEnvelope<T> = {
      updatedAt: Date.now(),
      data,
    };
    localStorage.setItem(`${DRAFT_PREFIX}${draftKey}`, JSON.stringify(payload));
  } catch {
    // ignore storage quota errors
  }
}

export function loadLocalDraft<T>(
  draftKey: string,
  maxAgeMs: number = DEFAULT_MAX_AGE_MS
): StoredDraftEnvelope<T> | null {
  if (!draftKey) return null;
  try {
    const raw = localStorage.getItem(`${DRAFT_PREFIX}${draftKey}`);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as StoredDraftEnvelope<T>;
    if (!parsed || typeof parsed.updatedAt !== 'number' || !parsed.data || typeof parsed.data !== 'object') {
      return null;
    }
    if (Date.now() - parsed.updatedAt > maxAgeMs) {
      localStorage.removeItem(`${DRAFT_PREFIX}${draftKey}`);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function clearLocalDraft(draftKey: string): void {
  if (!draftKey) return;
  try {
    localStorage.removeItem(`${DRAFT_PREFIX}${draftKey}`);
    notifyDraftClearedIfNoneRemain();
  } catch {
    // ignore
  }
}

export function formatDraftTime(ts: number | null): string {
  if (!ts) return '';
  try {
    return new Date(ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  } catch {
    return '';
  }
}

/**
 * Automatically persists unsaved form edits to localStorage with a 300ms debounce,
 * plus an immediate flush whenever the window loses focus or hides (e.g. Alt+Tab).
 * Only writes once the user has modified at least one field relative to the baseline
 * captured when the modal opened.
 */
export function useDraftAutoSave<T extends Record<string, unknown>>({
  open,
  draftKey,
  sessionKey,
  snapshot,
  baselineRef,
  onSavedAt,
}: {
  open: boolean;
  draftKey: string;
  sessionKey: string;
  snapshot: T;
  baselineRef: React.MutableRefObject<string | null>;
  onSavedAt?: (ts: number) => void;
}): void {
  const latestRef = useRef<{ open: boolean; draftKey: string; snapshot: T; onSavedAt?: (ts: number) => void }>({
    open,
    draftKey,
    snapshot,
    onSavedAt,
  });
  latestRef.current = { open, draftKey, snapshot, onSavedAt };

  useEffect(() => {
    if (!open || !draftKey) return;
    const serialized = JSON.stringify(snapshot);
    if (baselineRef.current === null) return;
    if (serialized === baselineRef.current) return;

    const timer = window.setTimeout(() => {
      saveLocalDraft(draftKey, snapshot);
      latestRef.current.onSavedAt?.(Date.now());
    }, 300);

    return () => window.clearTimeout(timer);
  }, [open, draftKey, sessionKey, snapshot, baselineRef]);

  useEffect(() => {
    if (!open || !draftKey) return;
    const flushNow = () => {
      const { open: isOpen, draftKey: k, snapshot: snap, onSavedAt: cb } = latestRef.current;
      if (!isOpen || !k || baselineRef.current === null) return;
      try {
        if (JSON.stringify(snap) !== baselineRef.current) {
          saveLocalDraft(k, snap);
          cb?.(Date.now());
        }
      } catch {
        // ignore
      }
    };
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') flushNow();
    };
    window.addEventListener('blur', flushNow);
    window.addEventListener('pagehide', flushNow);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      window.removeEventListener('blur', flushNow);
      window.removeEventListener('pagehide', flushNow);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [open, draftKey, baselineRef]);
}

export const DraftRestoredBanner: React.FC<{
  restoredAt: number | null;
  onDiscard: () => void;
}> = ({ restoredAt, onDiscard }) => {
  if (!restoredAt) return null;
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-300 bg-amber-50/90 dark:border-amber-800 dark:bg-amber-950/40 px-3 py-2 text-xs text-amber-900 dark:text-amber-200">
      <div className="inline-flex items-center gap-1.5 font-medium">
        <History className="w-3.5 h-3.5 shrink-0" />
        <span>Unsaved draft restored ({formatDraftTime(restoredAt)}) — your Alt+Tab entries are safe.</span>
      </div>
      <button
        type="button"
        onClick={onDiscard}
        className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-amber-400/70 dark:border-amber-700 bg-white/80 dark:bg-slate-900/60 hover:bg-white text-[11px] font-semibold"
      >
        <RotateCcw className="w-3 h-3" /> Discard Draft
      </button>
    </div>
  );
};
