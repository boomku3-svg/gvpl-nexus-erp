import { ERP_CONSTANTS } from '../types/erp';
import {
  NVIDIA_DEFAULT_BASE_URL,
  NVIDIA_MODEL_PRESETS,
  OPENROUTER_DEFAULT_BASE_URL,
  OPENROUTER_DEFAULT_MODEL,
  OPENROUTER_MODEL_PRESETS,
  isElectronDesktopBridgeAvailable,
  resolveNvidiaChatEndpoint,
  type NvidiaProviderConfig,
} from './aiProviderConfig';
import {
  buildNvidiaChatPayload,
  buildOpenAiCompatHeaders,
  classifyNvidiaHttpError,
  classifyNvidiaNetworkError,
  type NvidiaErrorCode,
} from './nvidiaNemotronClient';

export type WizardProviderId = 'GEMINI' | 'NVIDIA_NEMOTRON' | 'OPENROUTER';

export const GEMINI_PORTAL_URL = 'https://aistudio.google.com/app/apikey';
export const NVIDIA_PORTAL_URL = 'https://build.nvidia.com/settings/api-keys';
export const OPENROUTER_PORTAL_URL = 'https://openrouter.ai/keys';
export const GEMINI_MODELS_ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/models';
export const NVIDIA_PRIMARY_PROBE_MODEL = NVIDIA_MODEL_PRESETS[0].id; // nvidia/nemotron-3-ultra-550b-a55b
export const NVIDIA_FALLBACK_PROBE_MODEL = NVIDIA_MODEL_PRESETS[1].id; // nvidia/nemotron-3.5-super-vl-120b-a12b

export const GEMINI_LEGACY_PROBE_MODELS: readonly string[] = [
  'gemini-2.5-flash',
  'gemini-2.5-flash-lite',
  'gemini-3.1-flash-lite',
  'gemini-3-flash-preview',
  'gemini-2.0-flash',
  'gemini-flash-latest',
];

export interface DetectedKeyInfo {
  sanitized: string;
  provider: WizardProviderId | 'UNKNOWN';
  isComplete: boolean;
  hint: string;
}

export interface WizardKeyAnalysisResult {
  ok: boolean;
  provider: WizardProviderId;
  sanitizedKey: string;
  maskedKey: string;
  statusLabel: string;
  message: string;
  statusCode?: number;
  errorCode?: NvidiaErrorCode | 'INVALID_KEY' | 'FORBIDDEN' | 'RATE_LIMIT' | 'NETWORK_ERROR' | 'TIMEOUT' | 'UNKNOWN';
  latencyMs: number;
  recommendedModel: string;
  availableModels: string[];
  fallbackNote?: string;
}

/**
 * Cleans a pasted API key from clipboard text without ever logging its raw value.
 */
export function sanitizePastedApiKey(raw: string): string {
  let clean = (raw || '').trim();
  if (!clean) return '';
  if (/^bearer\s+/i.test(clean)) {
    clean = clean.replace(/^bearer\s+/i, '').trim();
  }
  while (
    clean.length >= 2 &&
    ((clean.startsWith('"') && clean.endsWith('"')) ||
      (clean.startsWith("'") && clean.endsWith("'")) ||
      (clean.startsWith('`') && clean.endsWith('`')))
  ) {
    clean = clean.slice(1, -1).trim();
  }
  return clean;
}

/**
 * Detects whether a pasted string belongs to Google AI Studio (Gemini) or NVIDIA Nemotron.
 */
export function detectApiKeyProvider(raw: string): DetectedKeyInfo {
  const sanitized = sanitizePastedApiKey(raw);
  if (!sanitized) {
    return {
      sanitized: '',
      provider: 'UNKNOWN',
      isComplete: false,
      hint: 'Paste your API key from Google AI Studio, NVIDIA Build, or OpenRouter.',
    };
  }
  if (/\s/.test(sanitized)) {
    return {
      sanitized,
      provider: 'UNKNOWN',
      isComplete: false,
      hint: 'Key contains spaces or line breaks. Copy only the single API key string.',
    };
  }
  if (sanitized.startsWith('AIza')) {
    if (sanitized.length >= 20) {
      return {
        sanitized,
        provider: 'GEMINI',
        isComplete: true,
        hint: 'Detected Google AI Studio (Gemini) API key.',
      };
    }
    return {
      sanitized,
      provider: 'GEMINI',
      isComplete: false,
      hint: 'Looks like a Gemini key, but appears incomplete. Copy the full key starting with "AIza".',
    };
  }
  if (sanitized.startsWith('nvapi-')) {
    if (sanitized.length >= 20) {
      return {
        sanitized,
        provider: 'NVIDIA_NEMOTRON',
        isComplete: true,
        hint: 'Detected NVIDIA Nemotron API key.',
      };
    }
    return {
      sanitized,
      provider: 'NVIDIA_NEMOTRON',
      isComplete: false,
      hint: 'Looks like an NVIDIA key, but appears incomplete. Copy the full key starting with "nvapi-".',
    };
  }
  if (sanitized.startsWith('sk-or-')) {
    if (sanitized.length >= 20) {
      return {
        sanitized,
        provider: 'OPENROUTER',
        isComplete: true,
        hint: 'Detected OpenRouter API key.',
      };
    }
    return {
      sanitized,
      provider: 'OPENROUTER',
      isComplete: false,
      hint: 'Looks like an OpenRouter key, but appears incomplete. Copy the full key starting with "sk-or-".',
    };
  }
  return {
    sanitized,
    provider: 'UNKNOWN',
    isComplete: false,
    hint: 'Unrecognized key format. Gemini starts with "AIza", NVIDIA with "nvapi-", and OpenRouter with "sk-or-".',
  };
}

/**
 * Produces a safe masked key preview (e.g. nvapi-W6W7••••LMcr, sk-or-v1-••••xxxx, AIzaSy••••xxxx).
 */
export function maskWizardApiKey(raw: string): string {
  const clean = sanitizePastedApiKey(raw);
  if (!clean) return 'Not set';
  if (clean.length <= 10) return '••••';
  if (clean.startsWith('sk-or-v1-') && clean.length > 14) {
    return `${clean.slice(0, 9)}••••${clean.slice(-4)}`;
  }
  if (clean.startsWith('sk-or-') && clean.length > 12) {
    return `${clean.slice(0, 6)}••••${clean.slice(-4)}`;
  }
  if (clean.startsWith('nvapi-') && clean.length > 14) {
    return `${clean.slice(0, 10)}••••${clean.slice(-4)}`;
  }
  if (clean.startsWith('AIza') && clean.length > 12) {
    return `${clean.slice(0, 6)}••••${clean.slice(-4)}`;
  }
  return `${clean.slice(0, 4)}••••${clean.slice(-4)}`;
}

function redactKeyFromText(text: string, secretKey: string): string {
  let out = text || '';
  if (secretKey) {
    out = out.split(secretKey).join('[redacted]');
  }
  return out.replace(/key=[^&\s"']+/gi, 'key=[redacted]');
}

export interface ParsedGeminiModels {
  availableModels: string[];
  recommendedModel: string;
  fallbackNote?: string;
}

/**
 * Filters Gemini `/v1beta/models` response to generateContent-capable models and picks the best working model.
 */
export function parseGeminiModelsResponse(
  jsonText: string,
  preferredModels: readonly string[] = ERP_CONSTANTS.AI_MODELS,
  legacyModels: readonly string[] = GEMINI_LEGACY_PROBE_MODELS
): ParsedGeminiModels {
  const fallback = preferredModels[0] || 'gemini-2.5-flash';
  try {
    const parsed = JSON.parse(jsonText) as {
      models?: Array<{ name?: string; supportedGenerationMethods?: string[] }>;
    };
    const rawList = Array.isArray(parsed.models) ? parsed.models : [];
    const usableSet = new Set<string>();
    for (const item of rawList) {
      const fullName = typeof item?.name === 'string' ? item.name.trim() : '';
      if (!fullName) continue;
      const methods = Array.isArray(item?.supportedGenerationMethods)
        ? item.supportedGenerationMethods
        : [];
      if (methods.length > 0 && !methods.includes('generateContent')) continue;
      const shortName = fullName.replace(/^models\//i, '').trim();
      if (!shortName) continue;
      const lower = shortName.toLowerCase();
      if (lower.includes('embedding') || lower.includes('aqa') || lower.includes('imagen')) continue;
      usableSet.add(shortName);
    }

    if (usableSet.size === 0) {
      return {
        availableModels: [...preferredModels],
        recommendedModel: fallback,
        fallbackNote: 'No generateContent models returned; defaulted to primary model.',
      };
    }

    const ordered: string[] = [];
    const seen = new Set<string>();
    const addIfUsable = (id: string) => {
      if (usableSet.has(id) && !seen.has(id)) {
        seen.add(id);
        ordered.push(id);
      }
    };
    preferredModels.forEach(addIfUsable);
    legacyModels.forEach(addIfUsable);
    const remainingFlash = Array.from(usableSet)
      .filter((id) => !seen.has(id) && id.toLowerCase().includes('gemini') && id.toLowerCase().includes('flash'))
      .sort();
    const remainingGemini = Array.from(usableSet)
      .filter((id) => !seen.has(id) && id.toLowerCase().includes('gemini'))
      .sort();
    for (const id of [...remainingFlash, ...remainingGemini]) {
      if (!seen.has(id)) {
        seen.add(id);
        ordered.push(id);
      }
    }

    const preferredMatch = preferredModels.find((id) => usableSet.has(id));
    if (preferredMatch) {
      return { availableModels: ordered, recommendedModel: preferredMatch };
    }
    const legacyMatch = legacyModels.find((id) => usableSet.has(id));
    if (legacyMatch) {
      return {
        availableModels: ordered,
        recommendedModel: legacyMatch,
        fallbackNote: `Primary ERP models were not listed for this key — auto-selected ${legacyMatch}.`,
      };
    }
    const best = ordered[0] || fallback;
    return {
      availableModels: ordered,
      recommendedModel: best,
      fallbackNote: `Auto-selected best active model (${best}) from your Google AI Studio account.`,
    };
  } catch {
    return { availableModels: [...preferredModels], recommendedModel: fallback };
  }
}

export function classifyGeminiHttpError(
  status: number,
  bodyText: string,
  secretKey = ''
): {
  statusLabel: string;
  message: string;
  errorCode: 'INVALID_KEY' | 'FORBIDDEN' | 'RATE_LIMIT' | 'NETWORK_ERROR' | 'TIMEOUT' | 'UNKNOWN';
} {
  let detail = '';
  try {
    const obj = JSON.parse(bodyText) as { error?: { message?: string; status?: string } };
    detail = obj.error?.message || obj.error?.status || '';
  } catch {
    detail = bodyText.trim().slice(0, 180);
  }
  const safeDetail = redactKeyFromText(detail, secretKey).slice(0, 180);
  const lower = safeDetail.toLowerCase();
  if (
    status === 401 ||
    (status === 400 && (lower.includes('api key not valid') || lower.includes('api_key_invalid')))
  ) {
    return {
      statusLabel: `${status} Invalid Key`,
      message: `API key rejected by Google AI Studio.${safeDetail ? ` (${safeDetail})` : ''}`,
      errorCode: 'INVALID_KEY',
    };
  }
  if (status === 403) {
    return {
      statusLabel: '403 Forbidden',
      message: `This key lacks permission for the Gemini API.${safeDetail ? ` (${safeDetail})` : ''}`,
      errorCode: 'FORBIDDEN',
    };
  }
  if (status === 429) {
    return {
      statusLabel: '429 Rate Limit',
      message: `Google AI Studio quota or rate limit reached.${safeDetail ? ` (${safeDetail})` : ''}`,
      errorCode: 'RATE_LIMIT',
    };
  }
  return {
    statusLabel: `HTTP ${status}`,
    message: `Unexpected response from Google AI Studio.${safeDetail ? ` (${safeDetail})` : ''}`,
    errorCode: 'UNKNOWN',
  };
}

function formatNvidiaStatusLabel(code: NvidiaErrorCode, statusCode: number): string {
  switch (code) {
    case 'INVALID_KEY_401':
      return '401 Invalid Key';
    case 'FORBIDDEN_403':
      return '403 Forbidden';
    case 'MODEL_NOT_ENABLED_404':
      return '404 Model Not Enabled';
    case 'RATE_LIMIT_429':
      return '429 Rate Limit';
    case 'CORS_BLOCKED':
      return 'CORS / Network';
    case 'TIMEOUT':
      return 'Timeout';
    case 'NETWORK_ERROR':
      return 'Network Error';
    default:
      return statusCode >= 400 ? `HTTP ${statusCode}` : 'Check Error';
  }
}

interface ElectronStreamBridge {
  streamPost: (
    params: { url: string; headers: Record<string, string>; body: string; timeoutMs?: number },
    handlers: {
      onChunk: (text: string) => void;
      onError: (err: { status?: number; message: string; body?: string }) => void;
      onDone: () => void;
    }
  ) => { cancel: () => void };
}

function getElectronStreamBridge(): ElectronStreamBridge | null {
  if (!isElectronDesktopBridgeAvailable()) return null;
  return (window as unknown as { gvplDesktop: ElectronStreamBridge }).gvplDesktop;
}

async function postJsonForProbe(params: {
  url: string;
  headers: Record<string, string>;
  body: string;
  timeoutMs?: number;
  usedProxy: boolean;
  modelId: string;
  baseUrl?: string;
}): Promise<{ ok: true; text: string } | { ok: false; status: number; body: string; error: Error }> {
  const electronBridge = getElectronStreamBridge();
  if (electronBridge) {
    return new Promise((resolve) => {
      let acc = '';
      electronBridge.streamPost(
        {
          url: params.url,
          headers: params.headers,
          body: params.body,
          timeoutMs: params.timeoutMs ?? 22000,
        },
        {
          onChunk: (chunk) => {
            acc += chunk;
          },
          onError: (err) => {
            const status = err.status || 0;
            const body = err.body || err.message || '';
            const classified =
              status >= 400
                ? classifyNvidiaHttpError(status, body, params.modelId, params.baseUrl)
                : classifyNvidiaNetworkError(new Error(err.message), false, params.baseUrl);
            resolve({ ok: false, status, body, error: classified });
          },
          onDone: () => resolve({ ok: true, text: acc }),
        }
      );
    });
  }

  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), params.timeoutMs ?? 22000);
  try {
    const res = await fetch(params.url, {
      method: 'POST',
      headers: params.headers,
      body: params.body,
      signal: controller.signal,
    });
    const text = await res.text().catch(() => '');
    if (!res.ok) {
      return {
        ok: false,
        status: res.status,
        body: text,
        error: classifyNvidiaHttpError(res.status, text, params.modelId, params.baseUrl),
      };
    }
    return { ok: true, text };
  } catch (err) {
    return {
      ok: false,
      status: 0,
      body: '',
      error: classifyNvidiaNetworkError(err, params.usedProxy, params.baseUrl),
    };
  } finally {
    window.clearTimeout(timer);
  }
}

/**
 * Probes an NVIDIA Nemotron API key with lightweight parameters.
 * Probes `nemotron-3-ultra-550b-a55b` first; on HTTP 404 automatically falls back to `nemotron-3.5-super-vl-120b-a12b`.
 */
export async function analyzeNvidiaApiKey(
  rawKey: string,
  baseConfig?: Partial<NvidiaProviderConfig>,
  onProgress?: (status: string) => void
): Promise<WizardKeyAnalysisResult> {
  const sanitizedKey = sanitizePastedApiKey(rawKey);
  const maskedKey = maskWizardApiKey(sanitizedKey);
  const presetIds = NVIDIA_MODEL_PRESETS.map((p) => p.id);
  const effectiveBase: NvidiaProviderConfig = {
    baseUrl: baseConfig?.baseUrl?.trim() || NVIDIA_DEFAULT_BASE_URL,
    corsProxyUrl: baseConfig?.corsProxyUrl?.trim() || '',
    apiKey: sanitizedKey,
    modelSelection: NVIDIA_PRIMARY_PROBE_MODEL,
    customModelId: '',
    temperature: 0.7,
    topP: 0.95,
    maxTokens: 32,
    enableThinking: false,
    showThinkingProcess: true,
    autoFallbackToDefault: true,
  };
  const electronBridge = getElectronStreamBridge();
  const endpoint = resolveNvidiaChatEndpoint(effectiveBase, Boolean(electronBridge));
  const usedProxy = !electronBridge && Boolean(effectiveBase.corsProxyUrl);
  const headers = buildOpenAiCompatHeaders(effectiveBase);

  const start = performance.now();
  onProgress?.('Probing NVIDIA Nemotron 3 Ultra 550B...');
  const primaryPayload = JSON.stringify(
    buildNvidiaChatPayload(
      { ...effectiveBase, modelSelection: NVIDIA_PRIMARY_PROBE_MODEL },
      [{ role: 'user', content: 'hi' }],
      { maxTokens: 32, stream: false, enableThinking: false }
    )
  );
  const primaryRes = await postJsonForProbe({
    url: endpoint,
    headers,
    body: primaryPayload,
    usedProxy,
    modelId: NVIDIA_PRIMARY_PROBE_MODEL,
    baseUrl: effectiveBase.baseUrl,
  });

  if (primaryRes.ok) {
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    return {
      ok: true,
      provider: 'NVIDIA_NEMOTRON',
      sanitizedKey,
      maskedKey,
      statusLabel: 'Valid & Ready',
      message: `Key verified on ${NVIDIA_PRIMARY_PROBE_MODEL} in ${latencyMs} ms.`,
      statusCode: 200,
      latencyMs,
      recommendedModel: NVIDIA_PRIMARY_PROBE_MODEL,
      availableModels: presetIds,
    };
  }

  // On 404, automatically probe Nemotron 3.5 Super VL 120B
  if (primaryRes.status === 404) {
    onProgress?.('Ultra returned 404. Auto-probing Nemotron 3.5 Super VL 120B...');
    const fallbackPayload = JSON.stringify(
      buildNvidiaChatPayload(
        { ...effectiveBase, modelSelection: NVIDIA_FALLBACK_PROBE_MODEL },
        [{ role: 'user', content: 'hi' }],
        { maxTokens: 32, stream: false, enableThinking: false }
      )
    );
    const fallbackRes = await postJsonForProbe({
      url: endpoint,
      headers,
      body: fallbackPayload,
      usedProxy,
      modelId: NVIDIA_FALLBACK_PROBE_MODEL,
      baseUrl: effectiveBase.baseUrl,
    });
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    if (fallbackRes.ok) {
      return {
        ok: true,
        provider: 'NVIDIA_NEMOTRON',
        sanitizedKey,
        maskedKey,
        statusLabel: 'Valid & Ready',
        message: `Key verified on ${NVIDIA_FALLBACK_PROBE_MODEL} in ${latencyMs} ms.`,
        statusCode: 200,
        latencyMs,
        recommendedModel: NVIDIA_FALLBACK_PROBE_MODEL,
        availableModels: [
          NVIDIA_FALLBACK_PROBE_MODEL,
          ...presetIds.filter((id) => id !== NVIDIA_FALLBACK_PROBE_MODEL),
        ],
        fallbackNote:
          'Nemotron 3 Ultra 550B returned 404 for this account — auto-selected Nemotron 3.5 Super VL 120B.',
      };
    }
    const classified = classifyNvidiaNetworkError(fallbackRes.error, usedProxy, effectiveBase.baseUrl);
    return {
      ok: false,
      provider: 'NVIDIA_NEMOTRON',
      sanitizedKey,
      maskedKey,
      statusLabel: formatNvidiaStatusLabel(classified.code, fallbackRes.status),
      message: redactKeyFromText(classified.message, sanitizedKey),
      statusCode: fallbackRes.status || undefined,
      errorCode: classified.code,
      latencyMs,
      recommendedModel: NVIDIA_FALLBACK_PROBE_MODEL,
      availableModels: presetIds,
      fallbackNote: 'Both Ultra 550B and Super VL 120B probes failed on this key.',
    };
  }

  const latencyMs = Math.max(0, Math.round(performance.now() - start));
  const classified = classifyNvidiaNetworkError(primaryRes.error, usedProxy, effectiveBase.baseUrl);
  return {
    ok: false,
    provider: 'NVIDIA_NEMOTRON',
    sanitizedKey,
    maskedKey,
    statusLabel: formatNvidiaStatusLabel(classified.code, primaryRes.status),
    message: redactKeyFromText(classified.message, sanitizedKey),
    statusCode: primaryRes.status || undefined,
    errorCode: classified.code,
    latencyMs,
    recommendedModel: NVIDIA_PRIMARY_PROBE_MODEL,
    availableModels: presetIds,
  };
}

/**
 * Probes an OpenRouter API key against the Free Nemotron 3 Ultra 550B model using lightweight parameters.
 * Attaches required HTTP-Referer and X-Title headers and omits NVIDIA-only chat_template_kwargs.
 */
export async function analyzeOpenRouterApiKey(
  rawKey: string,
  baseConfig?: Partial<NvidiaProviderConfig>,
  onProgress?: (status: string) => void
): Promise<WizardKeyAnalysisResult> {
  const sanitizedKey = sanitizePastedApiKey(rawKey);
  const maskedKey = maskWizardApiKey(sanitizedKey);
  const presetIds = OPENROUTER_MODEL_PRESETS.map((p) => p.id);
  const effectiveBase: NvidiaProviderConfig = {
    baseUrl: baseConfig?.baseUrl?.trim() || OPENROUTER_DEFAULT_BASE_URL,
    corsProxyUrl: baseConfig?.corsProxyUrl?.trim() || '',
    apiKey: sanitizedKey,
    modelSelection: OPENROUTER_DEFAULT_MODEL,
    customModelId: '',
    temperature: 0.7,
    topP: 0.95,
    maxTokens: 32,
    enableThinking: false,
    showThinkingProcess: true,
    autoFallbackToDefault: true,
  };
  const electronBridge = getElectronStreamBridge();
  const endpoint = resolveNvidiaChatEndpoint(effectiveBase, Boolean(electronBridge));
  const usedProxy = !electronBridge && Boolean(effectiveBase.corsProxyUrl);
  const headers = buildOpenAiCompatHeaders(effectiveBase);

  const start = performance.now();
  onProgress?.('Probing OpenRouter Free (Nemotron 3 Ultra 550B)...');
  const payload = JSON.stringify(
    buildNvidiaChatPayload(
      effectiveBase,
      [{ role: 'user', content: 'hi' }],
      { maxTokens: 32, stream: false, enableThinking: false }
    )
  );
  const res = await postJsonForProbe({
    url: endpoint,
    headers,
    body: payload,
    usedProxy,
    modelId: OPENROUTER_DEFAULT_MODEL,
    baseUrl: effectiveBase.baseUrl,
  });

  if (res.ok) {
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    return {
      ok: true,
      provider: 'OPENROUTER',
      sanitizedKey,
      maskedKey,
      statusLabel: 'Valid & Ready',
      message: `Key verified on ${OPENROUTER_DEFAULT_MODEL} in ${latencyMs} ms.`,
      statusCode: 200,
      latencyMs,
      recommendedModel: OPENROUTER_DEFAULT_MODEL,
      availableModels: presetIds,
    };
  }

  const latencyMs = Math.max(0, Math.round(performance.now() - start));
  const classified = classifyNvidiaNetworkError(res.error, usedProxy, effectiveBase.baseUrl);
  return {
    ok: false,
    provider: 'OPENROUTER',
    sanitizedKey,
    maskedKey,
    statusLabel: formatNvidiaStatusLabel(classified.code, res.status),
    message: redactKeyFromText(classified.message, sanitizedKey),
    statusCode: res.status || undefined,
    errorCode: classified.code,
    latencyMs,
    recommendedModel: OPENROUTER_DEFAULT_MODEL,
    availableModels: presetIds,
  };
}

/**
 * Verifies a Google AI Studio (Gemini) API key via the `/v1beta/models` endpoint and picks the best working model.
 */
export async function analyzeGeminiApiKey(
  rawKey: string,
  onProgress?: (status: string) => void
): Promise<WizardKeyAnalysisResult> {
  const sanitizedKey = sanitizePastedApiKey(rawKey);
  const maskedKey = maskWizardApiKey(sanitizedKey);
  const start = performance.now();
  onProgress?.('Checking Google AI Studio key & available Gemini models...');

  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 18000);
  try {
    const res = await fetch(GEMINI_MODELS_ENDPOINT, {
      method: 'GET',
      headers: { 'x-goog-api-key': sanitizedKey },
      signal: controller.signal,
    });
    const bodyText = await res.text().catch(() => '');
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    if (!res.ok) {
      const classified = classifyGeminiHttpError(res.status, bodyText, sanitizedKey);
      return {
        ok: false,
        provider: 'GEMINI',
        sanitizedKey,
        maskedKey,
        statusLabel: classified.statusLabel,
        message: classified.message,
        statusCode: res.status,
        errorCode: classified.errorCode,
        latencyMs,
        recommendedModel: ERP_CONSTANTS.AI_MODELS[0],
        availableModels: [...ERP_CONSTANTS.AI_MODELS],
      };
    }

    const parsed = parseGeminiModelsResponse(bodyText);
    return {
      ok: true,
      provider: 'GEMINI',
      sanitizedKey,
      maskedKey,
      statusLabel: 'Valid & Ready',
      message: `Key verified (${parsed.availableModels.length} compatible model${parsed.availableModels.length === 1 ? '' : 's'}) in ${latencyMs} ms.`,
      statusCode: 200,
      latencyMs,
      recommendedModel: parsed.recommendedModel,
      availableModels: parsed.availableModels,
      fallbackNote: parsed.fallbackNote,
    };
  } catch (err) {
    const latencyMs = Math.max(0, Math.round(performance.now() - start));
    const msg = err instanceof Error ? err.message : 'Network error';
    const isAbort = err instanceof DOMException && err.name === 'AbortError';
    return {
      ok: false,
      provider: 'GEMINI',
      sanitizedKey,
      maskedKey,
      statusLabel: isAbort ? 'Timeout' : 'CORS / Network',
      message: isAbort
        ? 'Request timed out contacting Google AI Studio.'
        : redactKeyFromText(`Unable to reach Google AI Studio: ${msg}`, sanitizedKey),
      errorCode: isAbort ? 'TIMEOUT' : 'NETWORK_ERROR',
      latencyMs,
      recommendedModel: ERP_CONSTANTS.AI_MODELS[0],
      availableModels: [...ERP_CONSTANTS.AI_MODELS],
    };
  } finally {
    window.clearTimeout(timer);
  }
}

/**
 * Opens the provider key generation portal in a cleanly positioned popup window on PC Web.
 */
export function openPortalForWeb(url: string): { opened: boolean; popup: Window | null } {
  if (typeof window === 'undefined') return { opened: false, popup: null };
  try {
    const width = 980;
    const height = 740;
    const left = Math.max(0, Math.round(window.screenX + (window.outerWidth - width) / 2));
    const top = Math.max(0, Math.round(window.screenY + (window.outerHeight - height) / 2));
    const features = `popup=yes,width=${width},height=${height},left=${left},top=${top},resizable=yes,scrollbars=yes`;
    const popup = window.open(url, 'gvpl_api_setup_portal', features);
    if (!popup) return { opened: false, popup: null };
    popup.focus?.();
    return { opened: true, popup };
  } catch {
    return { opened: false, popup: null };
  }
}
