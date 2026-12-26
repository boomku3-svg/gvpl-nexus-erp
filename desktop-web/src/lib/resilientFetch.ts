import { sharedWebObservability } from './observability';

/**
 * Shared resilience primitives for Web external HTTP integrations (Google Drive, GitHub, GST):
 * - Explicit AbortController request timeouts
 * - Exponential backoff with jitter on transient 408/429/5xx & network errors
 * - Per-service Circuit Breaker (CLOSED -> OPEN -> HALF_OPEN) so failing external APIs fail fast
 */

export type CircuitState = 'CLOSED' | 'OPEN' | 'HALF_OPEN';

export interface CircuitStatusSnapshot {
  serviceKey: string;
  state: CircuitState;
  lastError: string;
}

interface CircuitEntry {
  state: CircuitState;
  consecutiveFailures: number;
  openedAtMs: number;
  lastError: string;
}

export class CircuitBreakerOpenError extends Error {
  readonly serviceKey: string;
  readonly retryAfterMs: number;

  constructor(serviceKey: string, retryAfterMs: number, lastError?: string) {
    const secs = Math.max(1, Math.ceil(retryAfterMs / 1000));
    super(
      `${serviceKey} is temporarily paused after repeated failures. Auto-retry in ${secs}s${
        lastError ? ` (${lastError})` : ''
      }.`
    );
    this.name = 'CircuitBreakerOpenError';
    this.serviceKey = serviceKey;
    this.retryAfterMs = retryAfterMs;
  }
}

export class CircuitBreakerRegistry {
  private readonly entries = new Map<string, CircuitEntry>();
  private readonly now: () => number;

  constructor(nowProvider: () => number = () => Date.now()) {
    this.now = nowProvider;
  }

  getState(serviceKey: string, cooldownMs = 30_000): CircuitState {
    const entry = this.entries.get(serviceKey);
    if (!entry) return 'CLOSED';
    if (entry.state === 'OPEN') {
      if (this.now() - entry.openedAtMs >= cooldownMs) {
        entry.state = 'HALF_OPEN';
      }
    }
    return entry.state;
  }

  listOpenOrHalfOpen(cooldownMs = 30_000): string[] {
    const active: string[] = [];
    for (const [serviceKey, entry] of this.entries.entries()) {
      const state = this.getState(serviceKey, cooldownMs);
      if (state !== 'CLOSED') {
        active.push(`${serviceKey}:${state}${entry.lastError ? ` (${entry.lastError})` : ''}`);
      }
    }
    return active;
  }

  assertCanRequest(serviceKey: string, cooldownMs = 30_000): void {
    const state = this.getState(serviceKey, cooldownMs);
    if (state === 'OPEN') {
      const entry = this.entries.get(serviceKey)!;
      const remaining = Math.max(0, cooldownMs - (this.now() - entry.openedAtMs));
      throw new CircuitBreakerOpenError(serviceKey, remaining, entry.lastError);
    }
  }

  recordSuccess(serviceKey: string): void {
    this.entries.delete(serviceKey);
  }

  recordFailure(
    serviceKey: string,
    errorMessage: string,
    failureThreshold = 3
  ): CircuitState {
    const current = this.entries.get(serviceKey) || {
      state: 'CLOSED' as CircuitState,
      consecutiveFailures: 0,
      openedAtMs: 0,
      lastError: '',
    };
    const nextFailures = current.consecutiveFailures + 1;
    const shouldOpen = current.state === 'HALF_OPEN' || nextFailures >= failureThreshold;
    const next: CircuitEntry = {
      state: shouldOpen ? 'OPEN' : 'CLOSED',
      consecutiveFailures: nextFailures,
      openedAtMs: shouldOpen ? this.now() : current.openedAtMs,
      lastError: errorMessage.slice(0, 120),
    };
    this.entries.set(serviceKey, next);
    return next.state;
  }

  reset(serviceKey?: string): void {
    if (serviceKey) this.entries.delete(serviceKey);
    else this.entries.clear();
  }
}

export const sharedCircuitBreaker = new CircuitBreakerRegistry();

const TRANSIENT_STATUSES = new Set([408, 429, 500, 502, 503, 504]);

function sleepWithJitter(baseMs: number, attempt: number): Promise<void> {
  const backoff = baseMs * Math.pow(2, attempt);
  const jitter = Math.floor(Math.random() * 140);
  return new Promise((resolve) => setTimeout(resolve, backoff + jitter));
}

export interface ResilientFetchOptions {
  timeoutMs?: number;
  maxRetries?: number;
  baseBackoffMs?: number;
  circuitKey?: string;
  failureThreshold?: number;
  cooldownMs?: number;
  breaker?: CircuitBreakerRegistry;
}

export async function resilientFetch(
  url: string,
  init: RequestInit = {},
  options: ResilientFetchOptions = {}
): Promise<Response> {
  const timeoutMs = Math.max(1500, options.timeoutMs ?? 15_000);
  const maxRetries = Math.max(0, options.maxRetries ?? 2);
  const baseBackoffMs = Math.max(100, options.baseBackoffMs ?? 350);
  const breaker = options.breaker ?? sharedCircuitBreaker;
  const circuitKey = options.circuitKey;
  const failureThreshold = options.failureThreshold ?? 3;
  const cooldownMs = options.cooldownMs ?? 30_000;
  const opName = `http:${circuitKey || 'external'}`;
  const reqStartedAt = Date.now();

  if (circuitKey) {
    try {
      breaker.assertCanRequest(circuitKey, cooldownMs);
    } catch (err) {
      sharedWebObservability.recordOperation(
        opName,
        Date.now() - reqStartedAt,
        false,
        err instanceof Error ? err.message : 'circuit open'
      );
      throw err;
    }
  }

  let lastErr: unknown = null;

  for (let attempt = 0; attempt <= maxRetries; attempt += 1) {
    const controller = new AbortController();
    const outerSignal = init.signal;
    const onOuterAbort = () => controller.abort();
    if (outerSignal) {
      if (outerSignal.aborted) {
        controller.abort();
      } else {
        outerSignal.addEventListener('abort', onOuterAbort, { once: true });
      }
    }
    const timer = setTimeout(() => controller.abort(), timeoutMs);

    try {
      const res = await fetch(url, { ...init, signal: controller.signal });
      if (TRANSIENT_STATUSES.has(res.status) && attempt < maxRetries) {
        await sleepWithJitter(baseBackoffMs, attempt);
        continue;
      }
      if (circuitKey) {
        if (res.status >= 500 || res.status === 429) {
          breaker.recordFailure(circuitKey, `HTTP ${res.status}`, failureThreshold);
        } else {
          breaker.recordSuccess(circuitKey);
        }
      }
      sharedWebObservability.recordOperation(
        opName,
        Date.now() - reqStartedAt,
        res.ok,
        res.ok ? '' : `HTTP ${res.status}`
      );
      return res;
    } catch (err) {
      lastErr = err;
      const isUserAborted = Boolean(outerSignal?.aborted);
      if (isUserAborted) {
        throw err;
      }
      const msg =
        err instanceof Error && err.name === 'AbortError'
          ? `Request timed out after ${Math.round(timeoutMs / 1000)}s`
          : err instanceof Error
          ? err.message
          : 'Network failure';
      if (attempt < maxRetries) {
        await sleepWithJitter(baseBackoffMs, attempt);
        continue;
      }
      if (circuitKey) {
        breaker.recordFailure(circuitKey, msg, failureThreshold);
      }
      sharedWebObservability.recordOperation(opName, Date.now() - reqStartedAt, false, msg);
      throw err instanceof Error ? err : new Error(msg);
    } finally {
      clearTimeout(timer);
      if (outerSignal) {
        outerSignal.removeEventListener('abort', onOuterAbort);
      }
    }
  }

  throw lastErr instanceof Error ? lastErr : new Error('Request failed after retries.');
}
