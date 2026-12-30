import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_AI_PROVIDER_SETTINGS,
  DEFAULT_NVIDIA_CONFIG,
  DEFAULT_NVIDIA_MODEL_ID,
  DEFAULT_OPENROUTER_CONFIG,
  NVIDIA_CUSTOM_MODEL_KEY,
  NVIDIA_DEFAULT_BASE_URL,
  OPENROUTER_DEFAULT_BASE_URL,
  OPENROUTER_DEFAULT_MODEL,
  OPENROUTER_REFERER_HEADER,
  OPENROUTER_TITLE_HEADER,
  getActiveProviderBadge,
  isNvidiaModelVisionCapable,
  maskProviderApiKey,
  resolveNvidiaChatEndpoint,
  resolveNvidiaModelId,
  sanitizeAiProviderSettings,
  validateNvidiaConfig,
} from '../src/lib/aiProviderConfig';
import {
  buildNvidiaChatPayload,
  buildOpenAiCompatHeaders,
  classifyNvidiaHttpError,
  classifyNvidiaNetworkError,
  createNvidiaSseAccumulator,
  parseNvidiaSseStreamLine,
} from '../src/lib/nvidiaNemotronClient';

test('default provider preserves Existing Default AI untouched', () => {
  assert.equal(DEFAULT_AI_PROVIDER_SETTINGS.activeProvider, 'DEFAULT');
  assert.equal(DEFAULT_NVIDIA_CONFIG.baseUrl, NVIDIA_DEFAULT_BASE_URL);
  assert.equal(DEFAULT_NVIDIA_MODEL_ID, 'nvidia/nemotron-3.5-super-vl-120b-a12b');
  assert.equal(DEFAULT_NVIDIA_CONFIG.modelSelection, 'nvidia/nemotron-3.5-super-vl-120b-a12b');
  assert.equal(DEFAULT_OPENROUTER_CONFIG.baseUrl, OPENROUTER_DEFAULT_BASE_URL);
  assert.equal(DEFAULT_OPENROUTER_CONFIG.modelSelection, OPENROUTER_DEFAULT_MODEL);
  assert.equal(DEFAULT_OPENROUTER_CONFIG.enableThinking, false);
  assert.equal(DEFAULT_NVIDIA_CONFIG.corsProxyUrl, '');
  assert.equal(DEFAULT_NVIDIA_CONFIG.temperature, 1);
  assert.equal(DEFAULT_NVIDIA_CONFIG.topP, 0.95);
  assert.equal(DEFAULT_NVIDIA_CONFIG.maxTokens, 16384);
  assert.equal(DEFAULT_NVIDIA_CONFIG.enableThinking, true);
  assert.equal(DEFAULT_NVIDIA_CONFIG.showThinkingProcess, true);
  assert.equal(DEFAULT_NVIDIA_CONFIG.autoFallbackToDefault, true);
  const badge = getActiveProviderBadge(DEFAULT_AI_PROVIDER_SETTINGS);
  assert.equal(badge.provider, 'DEFAULT');
  assert.equal(badge.label, 'Default AI');
});

test('resolveNvidiaChatEndpoint handles direct URLs, trailing slashes, CORS proxy, and Electron bypass', () => {
  assert.equal(
    resolveNvidiaChatEndpoint({ baseUrl: 'https://integrate.api.nvidia.com/v1', corsProxyUrl: '' }, false),
    'https://integrate.api.nvidia.com/v1/chat/completions'
  );
  assert.equal(
    resolveNvidiaChatEndpoint({ baseUrl: 'https://integrate.api.nvidia.com/v1///', corsProxyUrl: '' }, false),
    'https://integrate.api.nvidia.com/v1/chat/completions'
  );
  assert.equal(
    resolveNvidiaChatEndpoint(
      { baseUrl: 'https://integrate.api.nvidia.com/v1', corsProxyUrl: 'https://proxy.example.com/' },
      false
    ),
    'https://proxy.example.com/https://integrate.api.nvidia.com/v1/chat/completions'
  );
  assert.equal(
    resolveNvidiaChatEndpoint(
      { baseUrl: 'https://integrate.api.nvidia.com/v1', corsProxyUrl: 'https://proxy.example.com/' },
      true
    ),
    'https://integrate.api.nvidia.com/v1/chat/completions'
  );
});

test('validateNvidiaConfig and maskProviderApiKey enforce clean configuration and secret masking', () => {
  const empty = validateNvidiaConfig({ ...DEFAULT_NVIDIA_CONFIG, apiKey: '' });
  assert.equal(empty.ok, false);
  assert.ok(empty.errors.some((e) => e.toLowerCase().includes('api key')));

  const valid = validateNvidiaConfig({
    ...DEFAULT_NVIDIA_CONFIG,
    apiKey: 'nvapi-1234567890abcdef123456',
  });
  assert.equal(valid.ok, true);
  assert.equal(valid.errors.length, 0);

  const customMissing = validateNvidiaConfig({
    ...DEFAULT_NVIDIA_CONFIG,
    apiKey: 'nvapi-1234567890abcdef123456',
    modelSelection: NVIDIA_CUSTOM_MODEL_KEY,
    customModelId: '   ',
  });
  assert.equal(customMissing.ok, false);

  assert.equal(maskProviderApiKey(''), 'Not set');
  assert.equal(maskProviderApiKey('short'), '****');
  assert.equal(maskProviderApiKey('nvapi-1234567890abcdef9876'), 'nvapi-...9876');
});

test('sanitizeAiProviderSettings clamps numeric bounds and defaults unknown provider to DEFAULT', () => {
  const out = sanitizeAiProviderSettings({
    activeProvider: 'UNKNOWN_VALUE',
    nvidia: {
      temperature: 9,
      topP: -2,
      maxTokens: 10,
      enableThinking: false,
    },
  });
  assert.equal(out.activeProvider, 'DEFAULT');
  assert.equal(out.nvidia.temperature, 2);
  assert.equal(out.nvidia.topP, 0);
  assert.equal(out.nvidia.maxTokens, 64);
  assert.equal(out.nvidia.enableThinking, false);
});

test('buildNvidiaChatPayload includes chat_template_kwargs only when enableThinking is true and respects custom model IDs', () => {
  const cfg = {
    ...DEFAULT_NVIDIA_CONFIG,
    modelSelection: NVIDIA_CUSTOM_MODEL_KEY,
    customModelId: 'meta/llama-custom-test',
  };
  assert.equal(resolveNvidiaModelId(cfg), 'meta/llama-custom-test');
  const probePayload = buildNvidiaChatPayload(cfg, [{ role: 'user', content: 'hi' }], {
    stream: false,
    maxTokens: 50,
    enableThinking: false,
  });
  assert.equal(probePayload.model, 'meta/llama-custom-test');
  assert.equal(probePayload.stream, false);
  assert.equal(probePayload.max_tokens, 50);
  assert.equal('chat_template_kwargs' in probePayload, false);

  const thinkingPayload = buildNvidiaChatPayload(cfg, [{ role: 'user', content: 'plan' }], {
    enableThinking: true,
  });
  assert.deepEqual(thinkingPayload.chat_template_kwargs, { enable_thinking: true });
});

test('parseNvidiaSseStreamLine and accumulator handle fragmented chunks, comments, empty choices, and [DONE]', () => {
  assert.equal(parseNvidiaSseStreamLine(''), null);
  assert.equal(parseNvidiaSseStreamLine(': keep-alive'), null);
  assert.equal(parseNvidiaSseStreamLine('data: {"choices":[]}'), null);
  assert.equal(parseNvidiaSseStreamLine('data: {malformed-json'), null);
  assert.deepEqual(parseNvidiaSseStreamLine('data: [DONE]'), {
    done: true,
    contentDelta: '',
    reasoningDelta: '',
  });

  const reasoningSeen: string[] = [];
  const contentSeen: string[] = [];
  const acc = createNvidiaSseAccumulator({
    onReasoningDelta: (_d, full) => reasoningSeen.push(full),
    onContentDelta: (_d, full) => contentSeen.push(full),
  });

  acc.pushTextChunk(': ping\n\ndata: {"choices":[{"delta":{"reasoning_content":"Step ');
  acc.pushTextChunk('1."}}]}\n\ndata: {"choices":[]}\n');
  acc.pushTextChunk('data: {"choices":[{"delta":{"content":"Final "}}]}\r\n');
  acc.pushTextChunk('data: {"choices":[{"delta":{"content":"answer"}}]}\n');
  acc.pushTextChunk('data: [DONE]\n');
  acc.pushTextChunk('data: {"choices":[{"delta":{"content":" ignored"}}]}\n');
  const result = acc.flush();

  assert.equal(result.done, true);
  assert.equal(result.reasoning, 'Step 1.');
  assert.equal(result.content, 'Final answer');
  assert.deepEqual(reasoningSeen, ['Step 1.']);
  assert.deepEqual(contentSeen, ['Final ', 'Final answer']);
});

test('error classifiers and vision capability detection return clear diagnostics', () => {
  assert.equal(classifyNvidiaHttpError(401, '{"error":{"message":"bad key"}}').code, 'INVALID_KEY_401');
  assert.equal(classifyNvidiaHttpError(403, '').code, 'FORBIDDEN_403');
  const err404 = classifyNvidiaHttpError(404, '', 'nvidia/nemotron-3-ultra-550b-a55b');
  assert.equal(err404.code, 'MODEL_NOT_ENABLED_404');
  assert.ok(err404.message.includes('Model Not Enabled'));
  assert.equal(classifyNvidiaHttpError(429, '').code, 'RATE_LIMIT_429');

  const corsErr = classifyNvidiaNetworkError(new TypeError('Failed to fetch'), false);
  assert.equal(corsErr.code, 'CORS_BLOCKED');
  assert.ok(corsErr.message.includes('CORS'));

  assert.equal(isNvidiaModelVisionCapable('nvidia/nemotron-3.5-super-vl-120b-a12b'), true);
  assert.equal(isNvidiaModelVisionCapable('nvidia/nemotron-3-ultra-550b-a55b'), false);
  assert.equal(isNvidiaModelVisionCapable('custom/my-vision-model'), true);
});

test('OpenRouter headers, isolated slot, and chat_template_kwargs gating behave strictly', () => {
  const orHeaders = buildOpenAiCompatHeaders({
    baseUrl: OPENROUTER_DEFAULT_BASE_URL,
    apiKey: 'sk-or-v1-1234567890abcdef1234',
  });
  assert.equal(orHeaders['HTTP-Referer'], OPENROUTER_REFERER_HEADER);
  assert.equal(orHeaders['X-Title'], OPENROUTER_TITLE_HEADER);

  const nvHeaders = buildOpenAiCompatHeaders({
    baseUrl: NVIDIA_DEFAULT_BASE_URL,
    apiKey: 'nvapi-1234567890abcdef1234',
  });
  assert.equal('HTTP-Referer' in nvHeaders, false);
  assert.equal('X-Title' in nvHeaders, false);

  const orPayload = buildNvidiaChatPayload(
    { ...DEFAULT_OPENROUTER_CONFIG, enableThinking: true },
    [{ role: 'user', content: 'hi' }],
    { enableThinking: true }
  );
  assert.equal('chat_template_kwargs' in orPayload, false);

  const sanitized = sanitizeAiProviderSettings({
    activeProvider: 'OPENROUTER',
    nvidia: { ...DEFAULT_NVIDIA_CONFIG, apiKey: 'nvapi-kept-secret-12345678' },
    openRouter: { ...DEFAULT_OPENROUTER_CONFIG, apiKey: 'sk-or-v1-separate-87654321' },
  });
  assert.equal(sanitized.activeProvider, 'OPENROUTER');
  assert.equal(sanitized.nvidia.apiKey, 'nvapi-kept-secret-12345678');
  assert.equal(sanitized.openRouter.apiKey, 'sk-or-v1-separate-87654321');
});

test('SSE parser supports reasoning fallback key and error classifier labels active provider accurately', () => {
  const acc = createNvidiaSseAccumulator();
  acc.pushTextChunk('data: {"choices":[{"delta":{"reasoning":"OpenRouter step 1."}}]}\n');
  acc.pushTextChunk('data: {"choices":[{"delta":{"content":"Done"}}]}\n');
  acc.pushTextChunk('data: [DONE]\n');
  const res = acc.flush();
  assert.equal(res.reasoning, 'OpenRouter step 1.');
  assert.equal(res.content, 'Done');

  const or401 = classifyNvidiaHttpError(401, '', OPENROUTER_DEFAULT_MODEL, OPENROUTER_DEFAULT_BASE_URL);
  assert.match(or401.message, /OpenRouter API key/i);
  const nv429 = classifyNvidiaHttpError(429, '', DEFAULT_NVIDIA_MODEL_ID, NVIDIA_DEFAULT_BASE_URL);
  assert.match(nv429.message, /NVIDIA quota/i);
});
