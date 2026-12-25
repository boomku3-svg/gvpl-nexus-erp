import type { AiLearningRuleRecord } from '../types/erp';
import {
  getActiveCompatConfig,
  isNvidiaModelVisionCapable,
  isOpenAiCompatProvider,
  loadAiProviderSettings,
  resolveNvidiaModelId,
  type AiProviderId,
  type AiProviderSettings,
} from './aiProviderConfig';
import { buildLearningMemoryPromptBlock } from './aiLearningMemory';
import {
  buildScreenCopilotSystemInstruction,
  buildSystemInstruction,
  buildTurnOverrideHeader,
  callGeminiErpAgent,
  callGeminiScreenCopilot,
  isWriteActionType,
  parseAgentPayload,
  translateAiText,
  type AgentAction,
  type AgentResponse,
  type AttachedScreenImage,
  type DostPersonaOptions,
  type OfflineFallbackContext,
  type ScreenCopilotLanguage,
  type ScreenCopilotTurn,
} from './geminiAi';
import {
  NvidiaApiError,
  streamNvidiaChatCompletion,
  type NvidiaChatMessage,
} from './nvidiaNemotronClient';
import {
  parseNexusAgentBlocks,
  type NexusClarifyRequest,
  type NexusPlan,
} from './nexusAgentTypes';
import {
  NEXUS_SYSTEM_CAPABILITIES_DOC,
  shouldUseNexusToolsPrompt,
} from './nexusAgentOrchestrator';

export interface UnifiedAgentResponse extends AgentResponse {
  providerUsed: AiProviderId;
  reasoningContent?: string;
  clarify?: NexusClarifyRequest;
  nexusPlan?: NexusPlan;
}

function normalizeActionsForSafety(actions: AgentAction[]): AgentAction[] {
  return actions.map((a) => ({
    ...a,
    requiresWrite: a.requiresWrite ?? isWriteActionType(a.type),
  }));
}

function buildSafeHistoryMessages(
  history: Array<{ role: 'user' | 'assistant'; text: string; error?: boolean }>
): NvidiaChatMessage[] {
  return history
    .filter((t) => !t.error && t.text.trim().length > 0)
    .slice(-10)
    .map((t) => ({
      role: t.role === 'assistant' ? 'assistant' : 'user',
      content: t.text.trim().slice(0, 6000),
    }));
}

function shouldAutoFallback(err: unknown): boolean {
  if (err instanceof NvidiaApiError) {
    if (err.code === 'ABORTED') return false;
    return true;
  }
  return true;
}

/**
 * Unified ERP Agent router.
 * - When activeProvider === 'DEFAULT': calls existing callGeminiErpAgent completely unchanged.
 * - When activeProvider === 'NVIDIA_NEMOTRON': streams OpenAI-compatible SSE completion with
 *   reasoning_content separation, ERP-aware context prompt, strict action preview gating, and
 *   optional Auto-Fallback to Existing Default AI.
 */
export async function callUnifiedErpAgent(params: {
  apiKey: string;
  model: string;
  prompt: string;
  erpContext: string;
  history?: Array<{ role: 'user' | 'assistant'; text: string; error?: boolean; isFallbackOffline?: boolean }>;
  agentEnabled: boolean;
  persona?: DostPersonaOptions;
  learningRules?: AiLearningRuleRecord[];
  offlineContext?: OfflineFallbackContext;
  allowOfflineFallback?: boolean;
  providerOverride?: AiProviderSettings;
  signal?: AbortSignal;
  onContentDelta?: (delta: string, fullContent: string) => void;
  onReasoningDelta?: (delta: string, fullReasoning: string) => void;
  onFallbackNotice?: (reason: string) => void;
}): Promise<UnifiedAgentResponse> {
  const settings = params.providerOverride || loadAiProviderSettings();

  const includeNexusTools = shouldUseNexusToolsPrompt(params.prompt);
  const nexusAddendum = includeNexusTools ? NEXUS_SYSTEM_CAPABILITIES_DOC : '';

  if (!isOpenAiCompatProvider(settings.activeProvider)) {
    const res = await callGeminiErpAgent({
      apiKey: params.apiKey,
      model: params.model,
      prompt: params.prompt,
      erpContext: params.erpContext,
      history: params.history,
      agentEnabled: params.agentEnabled,
      persona: params.persona,
      learningRules: params.learningRules,
      offlineContext: params.offlineContext,
      allowOfflineFallback: params.allowOfflineFallback,
      extraSystemInstruction: nexusAddendum,
    });
    const nexusParsed = parseNexusAgentBlocks(res.text);
    return {
      ...res,
      text: nexusParsed.cleanText,
      clarify: nexusParsed.clarify,
      nexusPlan: nexusParsed.plan,
      actions: normalizeActionsForSafety(res.actions),
      providerUsed: 'DEFAULT',
    };
  }

  const activeProvider = settings.activeProvider;
  const activeConfig = getActiveCompatConfig(settings);
  const providerLabel = activeProvider === 'OPENROUTER' ? 'OpenRouter' : 'NVIDIA';

  const persona: DostPersonaOptions = params.persona || {
    vibe: 'FUNNY_DOST',
    humorLevel: 'PLAYFUL',
    languageMode: 'AUTO',
  };
  const learningBlock = buildLearningMemoryPromptBlock(
    params.learningRules || params.offlineContext?.learningRules || [],
    params.offlineContext?.destination
  );
  const activeModuleLabel = params.offlineContext?.screenTitle || params.offlineContext?.destination || 'GVPL Nexus ERP';
  const systemPrompt = [
    buildSystemInstruction(params.agentEnabled, persona, learningBlock),
    nexusAddendum,
    `ACTIVE ERP MODULE / SCREEN: ${activeModuleLabel}`,
    'SECURITY RULE: Never reveal, echo, or request API keys, passwords, or internal secret tokens.',
  ]
    .filter(Boolean)
    .join('\n\n');

  const overrideHeader = buildTurnOverrideHeader(persona);
  const messages: NvidiaChatMessage[] = [
    { role: 'system', content: systemPrompt },
    ...buildSafeHistoryMessages(params.history || []),
    {
      role: 'user',
      content: `${overrideHeader}\n\nLIVE ERP SNAPSHOT:\n${params.erpContext}\n\nUSER QUESTION / TASK:\n${params.prompt}`,
    },
  ];

  try {
    const streamRes = await streamNvidiaChatCompletion({
      config: activeConfig,
      messages,
      signal: params.signal,
      onContentDelta: params.onContentDelta,
      onReasoningDelta: params.onReasoningDelta,
    });

    // Parse action proposals strictly from final answer content (never from reasoning_content).
    const parsed = parseAgentPayload(streamRes.content || '');
    const nexusParsed = parseNexusAgentBlocks(parsed.cleanText || '');
    const cleanText =
      nexusParsed.cleanText.trim() ||
      (streamRes.reasoning ? 'Completed reasoning without a final text block. Expand Thinking to inspect.' : 'No response text returned.');
    return {
      text: cleanText,
      clarify: nexusParsed.clarify,
      nexusPlan: nexusParsed.plan,
      actions: normalizeActionsForSafety(parsed.actions),
      followUps: parsed.followUps,
      modelUsed: streamRes.modelUsed,
      providerUsed: activeProvider,
      reasoningContent: streamRes.reasoning || undefined,
    };
  } catch (err) {
    if (err instanceof NvidiaApiError && err.code === 'ABORTED') {
      throw err;
    }
    const reason = err instanceof Error ? err.message : `${providerLabel} request failed.`;
    if (activeConfig.autoFallbackToDefault && shouldAutoFallback(err)) {
      const notice = `${providerLabel} fallback to Default AI: ${reason}`;
      params.onFallbackNotice?.(notice);
      const fallbackRes = await callGeminiErpAgent({
        apiKey: params.apiKey,
        model: params.model,
        prompt: params.prompt,
        erpContext: params.erpContext,
        history: params.history,
        agentEnabled: params.agentEnabled,
        persona: params.persona,
        learningRules: params.learningRules,
        offlineContext: params.offlineContext,
        allowOfflineFallback: params.allowOfflineFallback,
        extraSystemInstruction: nexusAddendum,
      });
      const nexusParsed = parseNexusAgentBlocks(fallbackRes.text);
      return {
        ...fallbackRes,
        text: nexusParsed.cleanText,
        clarify: nexusParsed.clarify,
        nexusPlan: nexusParsed.plan,
        actions: normalizeActionsForSafety(fallbackRes.actions),
        providerUsed: 'DEFAULT',
        fallbackReason: fallbackRes.fallbackReason ? `${notice} | ${fallbackRes.fallbackReason}` : notice,
      };
    }
    throw err instanceof Error ? err : new Error(reason);
  }
}

/**
 * Unified Screen Copilot router (supports attached images, live SSE streaming, and safe action cards).
 */
export async function callUnifiedScreenCopilot(params: {
  apiKey: string;
  model: string;
  prompt: string;
  screenContext: string;
  history?: ScreenCopilotTurn[];
  attachedImage?: AttachedScreenImage | null;
  agentEnabled: boolean;
  languageMode: ScreenCopilotLanguage;
  persona?: DostPersonaOptions;
  learningRules?: AiLearningRuleRecord[];
  offlineContext?: OfflineFallbackContext;
  allowOfflineFallback?: boolean;
  providerOverride?: AiProviderSettings;
  signal?: AbortSignal;
  onContentDelta?: (delta: string, fullContent: string) => void;
  onReasoningDelta?: (delta: string, fullReasoning: string) => void;
  onFallbackNotice?: (reason: string) => void;
}): Promise<UnifiedAgentResponse> {
  const settings = params.providerOverride || loadAiProviderSettings();

  if (!isOpenAiCompatProvider(settings.activeProvider)) {
    const res = await callGeminiScreenCopilot({
      apiKey: params.apiKey,
      model: params.model,
      prompt: params.prompt,
      screenContext: params.screenContext,
      history: params.history,
      attachedImage: params.attachedImage,
      agentEnabled: params.agentEnabled,
      languageMode: params.languageMode,
      persona: params.persona,
      learningRules: params.learningRules,
      offlineContext: params.offlineContext,
      allowOfflineFallback: params.allowOfflineFallback,
    });
    return {
      ...res,
      actions: normalizeActionsForSafety(res.actions),
      providerUsed: 'DEFAULT',
    };
  }

  const activeProvider = settings.activeProvider;
  const activeConfig = getActiveCompatConfig(settings);
  const providerLabel = activeProvider === 'OPENROUTER' ? 'OpenRouter' : 'NVIDIA';

  const persona: DostPersonaOptions = params.persona
    ? { ...params.persona, languageMode: params.languageMode }
    : {
        vibe: 'FUNNY_DOST',
        humorLevel: 'PLAYFUL',
        languageMode: params.languageMode,
      };
  const learningBlock = buildLearningMemoryPromptBlock(
    params.learningRules || params.offlineContext?.learningRules || [],
    params.offlineContext?.destination
  );
  const systemPrompt = [
    buildScreenCopilotSystemInstruction(params.agentEnabled, params.languageMode, persona, learningBlock),
    'SECURITY RULE: Never echo or request API keys, passwords, or internal secret tokens.',
  ].join('\n\n');

  const modelId = resolveNvidiaModelId(activeConfig);
  const hasImage = Boolean(params.attachedImage?.dataBase64);
  if (hasImage && !isNvidiaModelVisionCapable(modelId) && activeConfig.autoFallbackToDefault) {
    const notice = `Selected model (${modelId}) is text-only — auto-switched this image request to Default AI.`;
    params.onFallbackNotice?.(notice);
    const fallbackRes = await callGeminiScreenCopilot({
      apiKey: params.apiKey,
      model: params.model,
      prompt: params.prompt,
      screenContext: params.screenContext,
      history: params.history,
      attachedImage: params.attachedImage,
      agentEnabled: params.agentEnabled,
      languageMode: params.languageMode,
      persona: params.persona,
      learningRules: params.learningRules,
      offlineContext: params.offlineContext,
      allowOfflineFallback: params.allowOfflineFallback,
    });
    return {
      ...fallbackRes,
      actions: normalizeActionsForSafety(fallbackRes.actions),
      providerUsed: 'DEFAULT',
      fallbackReason: fallbackRes.fallbackReason ? `${notice} | ${fallbackRes.fallbackReason}` : notice,
    };
  }

  const overrideHeader = buildTurnOverrideHeader(persona);
  const userText = `${overrideHeader}\n\nSCREEN CONTEXT:\n${params.screenContext}\n\nUSER QUESTION / TASK:\n${params.prompt}`;
  const userContent = hasImage && params.attachedImage
    ? [
        { type: 'text' as const, text: userText },
        {
          type: 'image_url' as const,
          image_url: {
            url: `data:${params.attachedImage.mimeType || 'image/jpeg'};base64,${params.attachedImage.dataBase64}`,
          },
        },
      ]
    : userText;

  const messages: NvidiaChatMessage[] = [
    { role: 'system', content: systemPrompt },
    ...buildSafeHistoryMessages(params.history || []),
    { role: 'user', content: userContent },
  ];

  try {
    const streamRes = await streamNvidiaChatCompletion({
      config: activeConfig,
      messages,
      signal: params.signal,
      onContentDelta: params.onContentDelta,
      onReasoningDelta: params.onReasoningDelta,
    });
    const parsed = parseAgentPayload(streamRes.content || '');
    const cleanText = parsed.cleanText.trim() || (streamRes.reasoning ? 'Completed reasoning without a final text block. Expand Thinking to inspect.' : 'No response text returned.');
    return {
      text: cleanText,
      actions: normalizeActionsForSafety(parsed.actions),
      followUps: parsed.followUps,
      modelUsed: streamRes.modelUsed,
      providerUsed: activeProvider,
      reasoningContent: streamRes.reasoning || undefined,
    };
  } catch (err) {
    if (err instanceof NvidiaApiError && err.code === 'ABORTED') {
      throw err;
    }
    const reason = err instanceof Error ? err.message : `${providerLabel} request failed.`;
    if (activeConfig.autoFallbackToDefault && shouldAutoFallback(err)) {
      const notice = `${providerLabel} fallback to Default AI: ${reason}`;
      params.onFallbackNotice?.(notice);
      const fallbackRes = await callGeminiScreenCopilot({
        apiKey: params.apiKey,
        model: params.model,
        prompt: params.prompt,
        screenContext: params.screenContext,
        history: params.history,
        attachedImage: params.attachedImage,
        agentEnabled: params.agentEnabled,
        languageMode: params.languageMode,
        persona: params.persona,
        learningRules: params.learningRules,
        offlineContext: params.offlineContext,
        allowOfflineFallback: params.allowOfflineFallback,
      });
      return {
        ...fallbackRes,
        actions: normalizeActionsForSafety(fallbackRes.actions),
        providerUsed: 'DEFAULT',
        fallbackReason: fallbackRes.fallbackReason ? `${notice} | ${fallbackRes.fallbackReason}` : notice,
      };
    }
    throw err instanceof Error ? err : new Error(reason);
  }
}

export async function translateUnifiedAiText(params: {
  apiKey: string;
  model: string;
  text: string;
  target: Exclude<ScreenCopilotLanguage, 'AUTO'>;
  providerOverride?: AiProviderSettings;
}): Promise<string> {
  const settings = params.providerOverride || loadAiProviderSettings();
  if (!isOpenAiCompatProvider(settings.activeProvider)) {
    return translateAiText({
      apiKey: params.apiKey,
      model: params.model,
      text: params.text,
      target: params.target,
    });
  }
  const activeConfig = getActiveCompatConfig(settings);
  const targetDesc =
    params.target === 'ENGLISH'
      ? 'crisp, professional business English (preserving all tables, numbers, and doc IDs verbatim)'
      : params.target === 'HINDI'
        ? 'simple, clear everyday Hindi in Devanagari (preserving technical ERP codes, numbers, and tables verbatim)'
        : params.target === 'GUJARATI'
          ? 'simple, clear everyday Gujarati in Gujarati script (preserving technical ERP codes, numbers, and tables verbatim)'
          : params.target === 'MARATHI'
            ? 'simple, clear everyday Marathi in Devanagari script (preserving technical ERP codes, numbers, and tables verbatim)'
            : params.target === 'TAMIL'
              ? 'simple, clear everyday Tamil in Tamil script (preserving technical ERP codes, numbers, and tables verbatim)'
              : 'friendly, crisp Hinglish (Roman script Hindi + English ERP terms, preserving all numbers verbatim)';

  try {
    const out = await streamNvidiaChatCompletion({
      config: activeConfig,
      messages: [
        {
          role: 'system',
          content:
            'You are a precise industrial ERP translator for GVPL Nexus ERP. Never use Unicode emojis. Keep all numbers, part codes, and Markdown tables 100% intact.',
        },
        {
          role: 'user',
          content: `Translate/rewrite this into ${targetDesc}:\n\n${params.text}`,
        },
      ],
      maxTokensOverride: 2048,
    });
    return (out.content || '').trim();
  } catch (err) {
    if (activeConfig.autoFallbackToDefault && shouldAutoFallback(err)) {
      return translateAiText({
        apiKey: params.apiKey,
        model: params.model,
        text: params.text,
        target: params.target,
      });
    }
    throw err;
  }
}
