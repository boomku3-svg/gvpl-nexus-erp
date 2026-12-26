import { useEffect, useState } from 'react';

export const DEFAULT_SEARCH_DEBOUNCE_MS = 280;

export function clampDebounceDelay(delayMs: number): number {
  if (!Number.isFinite(delayMs) || delayMs <= 0) return 0;
  return Math.min(Math.round(delayMs), 2000);
}

/**
 * Debounces fast-changing filter/search values (default 280ms) to avoid redundant
 * list scans and heavy table re-renders on every keystroke, cancelling timers on unmount.
 */
export function useDebouncedValue<T>(value: T, delayMs: number = DEFAULT_SEARCH_DEBOUNCE_MS): T {
  const safeDelay = clampDebounceDelay(delayMs);
  const [debounced, setDebounced] = useState<T>(value);

  useEffect(() => {
    if (safeDelay === 0) {
      setDebounced(value);
      return undefined;
    }
    const timer = window.setTimeout(() => {
      setDebounced(value);
    }, safeDelay);
    return () => {
      window.clearTimeout(timer);
    };
  }, [value, safeDelay]);

  return debounced;
}
