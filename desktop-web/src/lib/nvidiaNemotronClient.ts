import {
  NVIDIA_DEFAULT_BASE_URL,
  OPENROUTER_REFERER_HEADER,
  OPENROUTER_TITLE_HEADER,
  isElectronDesktopBridgeAvailable,
  isNvidiaEndpoint,
  isOpenRouterEndpoint,
  resolveNvidiaChatEndpoint,
  resolveNvidiaModelId,
  validateNvidiaConfig,
  type NvidiaProviderConfig,
} from './aiProviderConfig';

export type NvidiaMessageContent =
  | string
  | Array<{ type: 'text'; text: string } | { type: 'image_url'; image_url: { url: string } }>;

export interface NvidiaChatMessage {
  role: 'system' | 'user' | 'assistant';
  content: NvidiaMessageContent;
}

export type NvidiaErrorCode =
  | 'INVALID_CONFIG'
  | 'INVALID_KEY_401'
  | 'FORBIDDEN_403'
  | 'MODEL_NOT_ENABLED_404'
  | 'RATE_LIMIT_429'
  | 'SERVER_ERROR'
  | 'CORS_BLOCKED'
  | 'TIMEOUT'
  | 'ABORTED'
  | 'NETWORK_ERROR'
  | 'BAD_REQUEST_400'
  | 'UNKNOWN';

export interface NvidiaConnectionTestResult {
  ok: boolean;
  message: string;
  latencyMs: number;
  statusCode?: number;
  modelUsed?: string;
  errorCode?: NvidiaErrorCode;
}

export class NvidiaApiError extends Error {
  readonly code: NvidiaErrorCode;
  readonly statusCode: number;

  constructor(message: string, code: NvidiaErrorCode, statusCode = 0) {
    super(message);
    this.name = 'NvidiaApiError';
    this.code = code;
    this.statusCode = statusCode;
  }
}

export interface ParsedSseEvent {
  done: boolean;
  contentDelta: string;
  reasoningDelta: string;
}

export interface NvidiaChatPayload {
  model: string;
  messages: NvidiaChatMessage[];
  temperature: number;
  top_p: number;
  max_tokens: number;
  chat_template_kwargs?: { enable_thinking: true };
  stream: boolean;
}

export function buildOpenAiCompatHeaders(config: Pick<NvidiaProviderConfig, 'baseUrl' | 'apiKey'>): Record<string, string> {
  const headers: Record<string, string> = {
    Authorization: `Bearer ${config.apiKey.trim()}`,
    'Content-Type': 'application/json',
    Accept: 'application/json',
  };
  if (isOpenRouterEndpoint(config.baseUrl)) {
    headers['HTTP-Referer'] = OPENROUTER_REFERER_HEADER;
    headers['X-Title'] = OPENROUTER_TITLE_HEADER;
  }
  return headers;
}

export function buildNvidiaChatPayload(
  config: NvidiaProviderConfig,
  messages: NvidiaChatMessage[],
  overrides?: Partial<{ maxTokens: number; stream: boolean; temperature: number; enableThinking: boolean }>
): NvidiaChatPayload {
  const model = resolveNvidiaModelId(config);
  const useThinking = overrides?.enableThinking ?? config.enableThinking;
  const payload: NvidiaChatPayload = {
    model,
    messages,
    temperature: overrides?.temperature ?? config.temperature,
    top_p: config.topP,
    max_tokens: overrides?.maxTokens ?? config.maxTokens,
    stream: overrides?.stream ?? true,
  };
  if (useThinking && isNvidiaEndpoint(config.baseUrl)) {
    payload.chat_template_kwargs = { enable_thinking: true };
  }
  return payload;
}

/**
 * Parses a single SSE line from an OpenAI-compatible streaming response.
 * Safely ignores blank lines, SSE comments, malformed non-JSON lines, and empty choices[] chunks.
 */
export function parseNvidiaSseStreamLine(rawLine: string): ParsedSseEvent | null {
  const line = rawLine.trim();
  if (!line || line.startsWith(':')) return null;
  if (!line.startsWith('data:')) return null;

  const payload = line.slice(5).trim();
  if (!payload) return null;
  if (payload === '[DONE]') {
    return { done: true, contentDelta: '', reasoningDelta: '' };
  }

  try {
    const chunk = JSON.parse(payload) as {
      choices?: Array<{
        delta?: { content?: unknown; reasoning_content?: unknown; reasoning?: unknown };
        message?: { content?: unknown; reasoning_content?: unknown; reasoning?: unknown };
      }>;
    };
    if (!chunk || !Array.isArray(chunk.choices) || chunk.choices.length === 0) {
      return null;
    }
    const first = chunk.choices[0];
    const delta = first?.delta || first?.message;
    if (!delta) return null;
    const contentDelta = typeof delta.content === 'string' ? delta.content : '';
    const reasoningContent = typeof delta.reasoning_content === 'string' ? delta.reasoning_content : '';
    const reasoningFallback = typeof delta.reasoning === 'string' ? delta.reasoning : '';
    const reasoningDelta = reasoningContent || reasoningFallback;
    if (!contentDelta && !reasoningDelta) return null;
    return { done: false, contentDelta, reasoningDelta };
  } catch {
    return null;
  }
}

export interface SseStreamAccumulator {
  pushTextChunk: (chunkText: string) => { done: boolean; content: string; reasoning: string };
  flush: () => { done: boolean; content: string; reasoning: string };
  getResult: () => { content: string; reasoning: string };
}

export function createNvidiaSseAccumulator(callbacks?: {
  onContentDelta?: (delta: string, fullContent: string) => void;
  onReasoningDelta?: (delta: string, fullReasoning: string) => void;
}): SseStreamAccumulator {
  let buffer = '';
  let content = '';
  let reasoning = '';
  let finished = false;

  const processLine = (line: string) => {
    if (finished) return;
    const ev = parseNvidiaSseStreamLine(line);
    if (!ev) return;
    if (ev.done) {
      finished = true;
      return;
    }
    if (ev.reasoningDelta) {
      reasoning += ev.reasoningDelta;
      callbacks?.onReasoningDelta?.(ev.reasoningDelta, reasoning);
    }
    if (ev.contentDelta) {
      content += ev.contentDelta;
      callbacks?.onContentDelta?.(ev.contentDelta, content);
    }
  };

  return {
    pushTextChunk(chunkText: string) {
      if (finished || !chunkText) return { done: finished, content, reasoning };
      buffer += chunkText.replace(/\r\n/g, '\n');
      let newlineIdx = buffer.indexOf('\n');
      while (newlineIdx !== -1 && !finished) {
        const line = buffer.slice(0, newlineIdx);
        buffer = buffer.slice(newlineIdx + 1);
        processLine(line);
        newlineIdx = buffer.indexOf('\n');
      }
      return { done: finished, content, reasoning };
    },
    flush() {
      if (!finished && buffer.trim()) {
        processLine(buffer);
      }
      buffer = '';
      return { done: finished, content, reasoning };
    },
    getResult() {
      return { content, reasoning };
    },
  };
}

function resolveProviderLabel(baseUrl?: string): string {
  const target = (baseUrl || NVIDIA_DEFAULT_BASE_URL).trim();
  if (isOpenRouterEndpoint(target)) return 'OpenRouter';
  if (isNvidiaEndpoint(target)) return 'NVIDIA';
  return 'AI Endpoint';
}

export function classifyNvidiaHttpError(
  status: number,
  bodyText: string,
  modelId?: string,
  baseUrl: string = NVIDIA_DEFAULT_BASE_URL
): NvidiaApiError {
  const providerLabel = resolveProviderLabel(baseUrl);
  let detail = '';
  try {
    const parsed = JSON.parse(bodyText) as { error?: { message?: string } | string; detail?: string; message?: string };
    if (typeof parsed.error === 'string') detail = parsed.error;
    else if (parsed.error?.message) detail = parsed.error.message;
    else if (parsed.detail) detail = parsed.detail;
    else if (parsed.message) detail = parsed.message;
  } catch {
    detail = bodyText.trim().slice(0, 180);
  }
  const suffix = detail ? ` (${detail.slice(0, 160)})` : '';
  switch (status) {
    case 401:
      return new NvidiaApiError(`401 Invalid Key — check your ${providerLabel} API key in AI Provider Settings.${suffix}`, 'INVALID_KEY_401', 401);
    case 403:
      return new NvidiaApiError(`403 Forbidden — your API key does not have access to this endpoint or model.${suffix}`, 'FORBIDDEN_403', 403);
    case 404:
      return new NvidiaApiError(
        `404 Model Not Enabled on Account${modelId ? ` (${modelId})` : ''} — enable this model or choose another preset.${suffix}`,
        'MODEL_NOT_ENABLED_404',
        404
      );
    case 429:
      return new NvidiaApiError(`429 Rate Limit — ${providerLabel} quota or requests-per-minute exceeded. Retry shortly.${suffix}`, 'RATE_LIMIT_429', 429);
    case 400:
    case 415:
    case 422:
      return new NvidiaApiError(`${status} Bad Request — check model ID, parameters, or image attachment support.${suffix}`, 'BAD_REQUEST_400', status);
    default:
      if (status >= 500) {
        return new NvidiaApiError(`${status} ${providerLabel} Server Error — endpoint temporarily unavailable.${suffix}`, 'SERVER_ERROR', status);
      }
      return new NvidiaApiError(`HTTP ${status} error from ${providerLabel} endpoint.${suffix}`, 'UNKNOWN', status);
  }
}

export function classifyNvidiaNetworkError(
  err: unknown,
  usedProxy: boolean,
  baseUrl: string = NVIDIA_DEFAULT_BASE_URL
): NvidiaApiError {
  if (err instanceof NvidiaApiError) return err;
  if (err instanceof DOMException && err.name === 'AbortError') {
    return new NvidiaApiError('Request stopped by user.', 'ABORTED', 0);
  }
  const providerLabel = resolveProviderLabel(baseUrl);
  const msg = err instanceof Error ? err.message : String(err || 'Network error');
  const lower = msg.toLowerCase();
  if (lower.includes('aborted') || lower.includes('abort')) {
    return new NvidiaApiError('Request stopped by user.', 'ABORTED', 0);
  }
  if (lower.includes('timeout') || lower.includes('timed out')) {
    return new NvidiaApiError(`Request timed out waiting for ${providerLabel} API.`, 'TIMEOUT', 0);
  }
  if (lower.includes('cors') || lower.includes('failed to fetch') || lower.includes('networkerror when attempting')) {
    const hint = usedProxy
      ? 'Check your CORS Proxy URL or verify internet access.'
      : 'CORS Blocked by browser. Add an optional CORS Proxy URL in AI Provider Settings, or use the GVPL Desktop app / Android app.';
    return new NvidiaApiError(`CORS Blocked — ${hint}`, 'CORS_BLOCKED', 0);
  }
  return new NvidiaApiError(`Network error: ${msg.slice(0, 160)}`, 'NETWORK_ERROR', 0);
}

interface ElectronStreamBridge {
  streamPost: (
    params: {
      url: string;
      headers: Record<string, string>;
      body: string;
      timeoutMs?: number;
    },
    handlers: {
      onChunk: (text: string) => void;
      onError: (err: { status?: number; message: string; body?: string }) => void;
      onDone: () => void;
    }
  ) => { cancel: () => void };
}

function getElectronBridge(): ElectronStreamBridge | null {
  if (!isElectronDesktopBridgeAvailable()) return null;
  return (window as unknown as { gvplDesktop: ElectronStreamBridge }).gvplDesktop;
}

export interface NvidiaStreamResponse {
  content: string;
  reasoning: string;
  modelUsed: string;
}

export async function streamNvidiaChatCompletion(params: {
  config: NvidiaProviderConfig;
  messages: NvidiaChatMessage[];
  signal?: AbortSignal;
  timeoutMs?: number;
  maxTokensOverride?: number;
  onContentDelta?: (delta: string, fullContent: string) => void;
  onReasoningDelta?: (delta: string, fullReasoning: string) => void;
}): Promise<NvidiaStreamResponse> {
  const validation = validateNvidiaConfig(params.config);
  if (!validation.ok) {
    throw new NvidiaApiError(validation.errors[0], 'INVALID_CONFIG', 0);
  }
  const modelUsed = resolveNvidiaModelId(params.config);
  const electronBridge = getElectronBridge();
  const endpoint = resolveNvidiaChatEndpoint(params.config, Boolean(electronBridge));
  const usedProxy = !electronBridge && Boolean(params.config.corsProxyUrl.trim());
  const headers = buildOpenAiCompatHeaders(params.config);
  const payload = buildNvidiaChatPayload(params.config, params.messages, {
    maxTokens: params.maxTokensOverride,
    stream: true,
  });
  const bodyJson = JSON.stringify(payload);
  const accumulator = createNvidiaSseAccumulator({
    onContentDelta: params.onContentDelta,
    onReasoningDelta: params.onReasoningDelta,
  });

  if (electronBridge) {
    return new Promise<NvidiaStreamResponse>((resolve, reject) => {
      let settled = false;
      const cleanupAbort = () => {
        if (params.signal) {
          params.signal.removeEventListener('abort', onAbort);
        }
      };
      const handle = electronBridge.streamPost(
        { url: endpoint, headers, body: bodyJson, timeoutMs: params.timeoutMs ?? 90000 },
        {
          onChunk: (chunkText) => {
            if (!settled) accumulator.pushTextChunk(chunkText);
          },
          onError: (err) => {
            if (settled) return;
            settled = true;
            cleanupAbort();
            if (err.status && err.status >= 400) {
              reject(classifyNvidiaHttpError(err.status, err.body || err.message, modelUsed, params.config.baseUrl));
            } else {
              reject(classifyNvidiaNetworkError(new Error(err.message), false, params.config.baseUrl));
            }
          },
          onDone: () => {
            if (settled) return;
            settled = true;
            cleanupAbort();
            const res = accumulator.flush();
            resolve({ content: res.content, reasoning: res.reasoning, modelUsed });
          },
        }
      );
      const onAbort = () => {
        if (settled) return;
        settled = true;
        handle.cancel();
        cleanupAbort();
        reject(new NvidiaApiError('Request stopped by user.', 'ABORTED', 0));
      };
      if (params.signal) {
        if (params.signal.aborted) {
          onAbort();
        } else {
          params.signal.addEventListener('abort', onAbort, { once: true });
        }
      }
    });
  }

  const controller = new AbortController();
  let timedOut = false;
  const timer = window.setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, params.timeoutMs ?? 90000);

  const forwardAbort = () => controller.abort();
  if (params.signal) {
    if (params.signal.aborted) controller.abort();
    else params.signal.addEventListener('abort', forwardAbort, { once: true });
  }

  try {
    const res = await fetch(endpoint, {
      method: 'POST',
      headers,
      body: bodyJson,
      signal: controller.signal,
    });
    if (!res.ok) {
      const errBody = await res.text().catch(() => '');
      throw classifyNvidiaHttpError(res.status, errBody, modelUsed, params.config.baseUrl);
    }

    const contentType = (res.headers.get('content-type') || '').toLowerCase();
    if (!res.body || contentType.includes('application/json')) {
      const jsonText = await res.text();
      try {
        const obj = JSON.parse(jsonText) as {
          choices?: Array<{ message?: { content?: string; reasoning_content?: string; reasoning?: string } }>;
        };
        const msg = obj.choices?.[0]?.message;
        const c = typeof msg?.content === 'string' ? msg.content : '';
        const rc = typeof msg?.reasoning_content === 'string' ? msg.reasoning_content : '';
        const rf = typeof msg?.reasoning === 'string' ? msg.reasoning : '';
        const r = rc || rf;
        if (r) params.onReasoningDelta?.(r, r);
        if (c) params.onContentDelta?.(c, c);
        return { content: c, reasoning: r, modelUsed };
      } catch {
        accumulator.pushTextChunk(jsonText);
        const final = accumulator.flush();
        return { content: final.content, reasoning: final.reasoning, modelUsed };
      }
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      const textChunk = decoder.decode(value, { stream: true });
      const step = accumulator.pushTextChunk(textChunk);
      if (step.done) break;
    }
    const tail = decoder.decode();
    if (tail) accumulator.pushTextChunk(tail);
    const final = accumulator.flush();
    return { content: final.content, reasoning: final.reasoning, modelUsed };
  } catch (err) {
    if (timedOut) {
      throw new NvidiaApiError(
        `Request timed out waiting for ${resolveProviderLabel(params.config.baseUrl)} API.`,
        'TIMEOUT',
        0
      );
    }
    throw classifyNvidiaNetworkError(err, usedProxy, params.config.baseUrl);
  } finally {
    window.clearTimeout(timer);
    if (params.signal) {
      params.signal.removeEventListener('abort', forwardAbort);
    }
  }
}

export async function testNvidiaConnection(config: NvidiaProviderConfig): Promise<NvidiaConnectionTestResult> {
  const validation = validateNvidiaConfig(config);
  if (!validation.ok) {
    return {
      ok: false,
      message: validation.errors[0],
      latencyMs: 0,
      errorCode: 'INVALID_CONFIG',
    };
  }
  const modelUsed = resolveNvidiaModelId(config);
  const start = performance.now();
  const electronBridge = getElectronBridge();
  const endpoint = resolveNvidiaChatEndpoint(config, Boolean(electronBridge));
  const usedProxy = !electronBridge && Boolean(config.corsProxyUrl.trim());
  const headers = buildOpenAiCompatHeaders(config);
  const bodyJson = JSON.stringify(
    buildNvidiaChatPayload(config, [{ role: 'user', content: 'hi' }], {
      maxTokens: 50,
      stream: false,
      enableThinking: false,
    })
  );

  try {
    let rawText = '';
    if (electronBridge) {
      rawText = await new Promise<string>((resolve, reject) => {
        let acc = '';
        electronBridge.streamPost(
          { url: endpoint, headers, body: bodyJson, timeoutMs: 25000 },
          {
            onChunk: (chunk) => {
              acc += chunk;
            },
            onError: (err) => {
              if (err.status && err.status >= 400) {
                reject(classifyNvidiaHttpError(err.status, err.body || err.message, modelUsed, config.baseUrl));
              } else {
                reject(classifyNvidiaNetworkError(new Error(err.message), false, config.baseUrl));
              }
            },
            onDone: () => resolve(acc),
          }
        );
      });
    } else {
      const controller = new AbortController();
      const timer = window.setTimeout(() => controller.abort(), 25000);
      try {
        const res = await fetch(endpoint, {
          method: 'POST',
          headers,
          body: bodyJson,
          signal: controller.signal,
        });
        if (!res.ok) {
          const errBody = await res.text().catch(() => '');
          throw classifyNvidiaHttpError(res.status, errBody, modelUsed, config.baseUrl);
        }
        rawText = await res.text();
      } finally {
        window.clearTimeout(timer);
      }
    }

    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    let preview = '';
    try {
      const parsed = JSON.parse(rawText) as {
        choices?: Array<{ message?: { content?: string; reasoning_content?: string; reasoning?: string } }>;
      };
      const m = parsed.choices?.[0]?.message;
      preview = (m?.content || m?.reasoning_content || m?.reasoning || '').trim().slice(0, 60);
    } catch {
      preview = 'OK';
    }
    return {
      ok: true,
      message: `Connected (${modelUsed}) in ${latencyMs} ms${preview ? `: ${preview}` : ''}`,
      latencyMs,
      statusCode: 200,
      modelUsed,
    };
  } catch (err) {
    const latencyMs = Math.max(0, Math.round(performance.now() - start));
    const classified = classifyNvidiaNetworkError(err, usedProxy, config.baseUrl);
    return {
      ok: false,
      message: classified.message,
      latencyMs,
      statusCode: classified.statusCode || undefined,
      modelUsed,
      errorCode: classified.code,
    };
  }
}
