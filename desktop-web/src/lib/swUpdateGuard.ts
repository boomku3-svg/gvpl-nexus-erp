export const DRAFT_STORAGE_PREFIX = 'gvpl_form_draft_v1:';
export const DRAFTS_CLEARED_EVENT = 'gvpl:drafts-cleared';

export type DraftStorageLike = Pick<Storage, 'length' | 'key' | 'getItem'>;

function resolveStorage(explicit?: DraftStorageLike | null): DraftStorageLike | null {
  if (explicit) return explicit;
  try {
    if (typeof globalThis !== 'undefined' && 'localStorage' in globalThis && globalThis.localStorage) {
      return globalThis.localStorage;
    }
  } catch {
    // ignore storage access restrictions
  }
  return null;
}

export function listActiveFormDraftKeys(storage?: DraftStorageLike | null): string[] {
  const store = resolveStorage(storage);
  if (!store) return [];
  const keys: string[] = [];
  try {
    const len = store.length || 0;
    for (let i = 0; i < len; i += 1) {
      const k = store.key(i);
      if (k && k.startsWith(DRAFT_STORAGE_PREFIX)) {
        const val = store.getItem(k);
        if (val && val.trim().length > 0) {
          keys.push(k);
        }
      }
    }
  } catch {
    // ignore storage read errors
  }
  return keys;
}

export function hasUnsavedFormDrafts(storage?: DraftStorageLike | null): boolean {
  return listActiveFormDraftKeys(storage).length > 0;
}

export function notifyDraftClearedIfNoneRemain(storage?: DraftStorageLike | null): void {
  if (typeof window === 'undefined') return;
  if (!hasUnsavedFormDrafts(storage)) {
    window.dispatchEvent(new CustomEvent(DRAFTS_CLEARED_EVENT));
  }
}

export interface SwUpdateGuardOptions {
  swUrl?: string;
  storage?: DraftStorageLike | null;
  serviceWorker?: Pick<ServiceWorkerContainer, 'register' | 'controller' | 'addEventListener' | 'removeEventListener'> | null;
  onDeferredUpdate?: (waitingWorker: ServiceWorker) => void;
  onActivateUpdate?: (waitingWorker: ServiceWorker) => void;
  onReload?: () => void;
}

export async function setupDraftSafeSwUpdates(options: SwUpdateGuardOptions = {}): Promise<() => void> {
  const swContainer =
    options.serviceWorker !== undefined
      ? options.serviceWorker
      : typeof navigator !== 'undefined' && 'serviceWorker' in navigator
        ? navigator.serviceWorker
        : null;

  if (!swContainer) {
    return () => {};
  }

  const swUrl = options.swUrl || './sw.js';
  let pendingWaiting: ServiceWorker | null = null;
  let reloading = false;
  let registered: ServiceWorkerRegistration | null = null;
  let activeInstalling: ServiceWorker | null = null;

  const tryPromoteWaiting = (worker: ServiceWorker | null | undefined) => {
    if (!worker) return;
    if (hasUnsavedFormDrafts(options.storage)) {
      pendingWaiting = worker;
      options.onDeferredUpdate?.(worker);
      return;
    }
    pendingWaiting = null;
    options.onActivateUpdate?.(worker);
    worker.postMessage({ type: 'SKIP_WAITING' });
  };

  const handleDraftsMaybeCleared = () => {
    const candidate = pendingWaiting || registered?.waiting || null;
    if (candidate && !hasUnsavedFormDrafts(options.storage)) {
      pendingWaiting = null;
      options.onActivateUpdate?.(candidate);
      candidate.postMessage({ type: 'SKIP_WAITING' });
    }
  };

  const handleControllerChange = () => {
    if (reloading) return;
    if (hasUnsavedFormDrafts(options.storage)) return;
    reloading = true;
    if (options.onReload) {
      options.onReload();
    } else if (typeof window !== 'undefined' && window.location) {
      window.location.reload();
    }
  };

  const handleUpdateFound = () => {
    if (!registered) return;
    const installing = registered.installing;
    if (!installing) return;
    activeInstalling = installing;
    installing.addEventListener('statechange', () => {
      if (installing.state === 'installed' && swContainer.controller) {
        tryPromoteWaiting(registered?.waiting || installing);
      }
    });
  };

  swContainer.addEventListener('controllerchange', handleControllerChange);
  if (typeof window !== 'undefined') {
    window.addEventListener(DRAFTS_CLEARED_EVENT, handleDraftsMaybeCleared);
    window.addEventListener('storage', handleDraftsMaybeCleared);
  }

  try {
    registered = await swContainer.register(swUrl);
    if (registered.waiting && swContainer.controller) {
      tryPromoteWaiting(registered.waiting);
    }
    registered.addEventListener('updatefound', handleUpdateFound);
  } catch {
    // Service worker registration is optional
  }

  return () => {
    swContainer.removeEventListener('controllerchange', handleControllerChange);
    registered?.removeEventListener('updatefound', handleUpdateFound);
    if (typeof window !== 'undefined') {
      window.removeEventListener(DRAFTS_CLEARED_EVENT, handleDraftsMaybeCleared);
      window.removeEventListener('storage', handleDraftsMaybeCleared);
    }
    void activeInstalling;
  };
}
