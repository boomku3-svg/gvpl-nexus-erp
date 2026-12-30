import { ERP_CONSTANTS, type AiKeyPreference, type AiLearningCategory, type AiLearningRuleRecord, type SharedAiConfig } from '../types/erp';
import type { ScreenCopilotLanguage } from './geminiAi';

export const AI_EXPORT_SCHEMA_VERSION = 1;
export const AI_PUBLIC_CONFIG_DOC_ID = 'main';
export const AI_ADMIN_KEY_DOC_ID = 'admin_key';

export const AI_MODEL_FALLBACK_CHAIN: readonly string[] = [
  'gemini-4-hydrogen',
  'gemini-3.8-flash',
  'gemini-3.5-flash-lite',
  'gemini-4-argon',
];

export const LEGACY_AI_MODELS: readonly string[] = [
  'gemini-2.5-flash',
  'gemini-2.5-flash-lite',
  'gemini-3.1-flash-lite',
  'gemini-3-flash-preview',
  'gemini-2.0-flash',
  'gemini-flash-latest',
];

export interface ApiKeyValidationResult {
  isBlank: boolean;
  isValid: boolean;
  isWarningOnly?: boolean;
  message?: string;
}

export interface ResolvedAiKeyResult {
  apiKey: string;
  source: 'PERSONAL' | 'WORKSPACE' | 'NONE';
  sourceLabel: string;
  model: string;
}

export interface AiSettingsStatus {
  resolved: ResolvedAiKeyResult;
  readiness: 'READY' | 'NEEDS_KEY' | 'WARNING';
  warnings: string[];
}

export interface RuleImportCandidate {
  record: Omit<AiLearningRuleRecord, 'id' | 'memberUids' | 'createdBy'> & { id?: string };
  isDuplicate: boolean;
  existingId?: string;
}

export interface RulesImportPreview {
  ok: boolean;
  errorMessage?: string;
  candidates: RuleImportCandidate[];
  invalidCount: number;
  version: number;
  newCount: number;
  duplicateCount: number;
}

const VALID_TRAIN_CATEGORIES: readonly AiLearningCategory[] = [
  'SOP_RULE',
  'TERMINOLOGY',
  'REMARK_TEMPLATE',
  'WORKFLOW_SHORTCUT',
  'CORRECTION',
];

export function maskApiKey(raw: string): string {
  const clean = raw.trim();
  if (!clean) return 'Not set';
  if (clean.length <= 8) return '****';
  return `${clean.slice(0, 4)}...${clean.slice(-4)}`;
}

export function validateApiKeyFormat(raw: string): ApiKeyValidationResult {
  const clean = raw.trim();
  if (!clean) return { isBlank: true, isValid: true };
  if (/\s/.test(clean)) {
    return {
      isBlank: false,
      isValid: false,
      message: 'API key cannot contain spaces or line breaks.',
    };
  }
  if (clean.length > 256) {
    return {
      isBlank: false,
      isValid: false,
      message: 'API key exceeds maximum supported length (256 characters).',
    };
  }
  if (clean.length < 20) {
    return {
      isBlank: false,
      isValid: false,
      message: 'API key looks too short. Gemini keys are typically ~39 characters starting with AIza.',
    };
  }
  if (!clean.startsWith('AIza')) {
    return {
      isBlank: false,
      isValid: true,
      isWarningOnly: true,
      message: "Key does not start with 'AIza'. Verify it is a valid Google AI Studio Gemini key.",
    };
  }
  return { isBlank: false, isValid: true };
}

export function normalizeSupportedModel(raw?: string | null): string {
  const clean = (raw || '').trim();
  return (ERP_CONSTANTS.AI_MODELS as readonly string[]).includes(clean)
    ? clean
    : ERP_CONSTANTS.AI_MODELS[0];
}

export function buildModelFallbackChain(primaryModel: string): string[] {
  const clean = (primaryModel || '').trim();
  const ordered = [
    clean || ERP_CONSTANTS.AI_MODELS[0],
    ...(LEGACY_AI_MODELS.includes(clean) ? LEGACY_AI_MODELS.filter((m) => m !== clean).slice(0, 2) : []),
    ...AI_MODEL_FALLBACK_CHAIN,
  ];
  return Array.from(new Set(ordered.filter((m) => m && m.trim())));
}

export function resolveEffectiveAiCredentials(params: {
  personalKey: string;
  personalModel: string;
  preference: AiKeyPreference;
  sharedPublic: SharedAiConfig | null;
  adminSharedKey?: string;
}): ResolvedAiKeyResult {
  const pKey = params.personalKey.trim();
  const sharedEnabled = Boolean(params.sharedPublic?.workspaceKeyEnabled);
  const rawAdminKey = (params.adminSharedKey || '').trim() || (params.sharedPublic?.sharedApiKey || '').trim();
  const wKey = sharedEnabled ? rawAdminKey : '';
  const publicModel = normalizeSupportedModel(params.sharedPublic?.defaultModel);
  const personalModelValid =
    (ERP_CONSTANTS.AI_MODELS as readonly string[]).includes(params.personalModel) ||
    LEGACY_AI_MODELS.includes(params.personalModel);
  const model = personalModelValid ? params.personalModel : publicModel;

  if (params.preference === 'PERSONAL') {
    return pKey
      ? { apiKey: pKey, source: 'PERSONAL', sourceLabel: 'Personal Device Key', model }
      : { apiKey: '', source: 'NONE', sourceLabel: 'No Personal Key', model };
  }
  if (params.preference === 'WORKSPACE') {
    if (wKey) {
      return {
        apiKey: wKey,
        source: 'WORKSPACE',
        sourceLabel: 'Workspace Shared Key (Admin)',
        model: params.sharedPublic?.defaultModel || model,
      };
    }
    return {
      apiKey: '',
      source: 'NONE',
      sourceLabel: sharedEnabled ? 'Admin Key Vault (Admin-Only)' : 'No Workspace Key',
      model: publicModel,
    };
  }
  if (pKey) {
    return { apiKey: pKey, source: 'PERSONAL', sourceLabel: 'Personal Key (Auto)', model };
  }
  if (wKey) {
    return {
      apiKey: wKey,
      source: 'WORKSPACE',
      sourceLabel: 'Workspace Shared Key (Auto)',
      model: params.sharedPublic?.defaultModel || model,
    };
  }
  return { apiKey: '', source: 'NONE', sourceLabel: 'Offline ERP Brain (No Cloud Key)', model };
}

export function evaluateAiSettingsStatus(params: {
  personalKey: string;
  personalModel: string;
  preference: AiKeyPreference;
  sharedPublic: SharedAiConfig | null;
  adminSharedKey?: string;
  isAdmin: boolean;
}): AiSettingsStatus {
  const resolved = resolveEffectiveAiCredentials(params);
  const warnings: string[] = [];

  const personalCheck = validateApiKeyFormat(params.personalKey);
  if (!personalCheck.isBlank && (!personalCheck.isValid || personalCheck.isWarningOnly)) {
    warnings.push(`Personal Key: ${personalCheck.message}`);
  }
  let wsCheck: ApiKeyValidationResult | null = null;
  if (params.isAdmin) {
    const wsKey = (params.adminSharedKey ?? params.sharedPublic?.sharedApiKey ?? '').trim();
    wsCheck = validateApiKeyFormat(wsKey);
    if (!wsCheck.isBlank && (!wsCheck.isValid || wsCheck.isWarningOnly)) {
      warnings.push(`Workspace Key: ${wsCheck.message}`);
    }
    if (params.sharedPublic?.workspaceKeyEnabled && !wsKey) {
      warnings.push('Workspace Shared Key is enabled but empty. Add a key or disable sharing.');
    }
  }

  if (params.preference === 'PERSONAL' && !params.personalKey.trim()) {
    warnings.push('Personal Key Only mode is selected, but no personal key is saved.');
  } else if (params.preference === 'WORKSPACE') {
    if (!params.sharedPublic?.workspaceKeyEnabled) {
      warnings.push('Workspace Shared Key mode is selected, but sharing is disabled by Admin.');
    } else if (!params.isAdmin) {
      warnings.push('The Admin Shared Key is stored in the Admin-only vault. Add a Personal Key on this browser or use Android Firebase AI Logic.');
    } else if (!resolved.apiKey) {
      warnings.push('Workspace Shared Key is blank. Save a key in the Admin panel.');
    }
  }

  const activePersonalInvalid = resolved.source === 'PERSONAL' && !personalCheck.isValid;
  const activeWorkspaceInvalid = resolved.source === 'WORKSPACE' && wsCheck !== null && !wsCheck.isValid;
  const readiness: AiSettingsStatus['readiness'] =
    !resolved.apiKey
      ? 'NEEDS_KEY'
      : activePersonalInvalid ||
          activeWorkspaceInvalid ||
          warnings.some((w) => w.startsWith('Personal Key:') && !personalCheck.isValid)
        ? 'WARNING'
        : 'READY';

  return { resolved, readiness, warnings };
}

export function sampleVoicePhrase(language: ScreenCopilotLanguage): string {
  switch (language) {
    case 'HINDI':
      return 'नमस्ते, मैं जीवीपीएल दोस्त हूं। आपका वॉइस सेटअप तैयार है।';
    case 'HINGLISH':
      return 'Namaste! Main GVPL Dost hoon. Aapka voice speed aur audio setup ekdum ready hai.';
    case 'GUJARATI':
      return 'નમસ્તે, હું જીવીપીએલ દોસ્ત છું. તમારો વોઇસ સેટઅપ તૈયાર છે.';
    case 'MARATHI':
      return 'नमस्कार, मी जीव्हीपीएल दोस्त आहे. तुमचा व्हॉइस सेटअप तयार आहे.';
    case 'TAMIL':
      return 'வணக்கம், நான் ஜிவிபிஎல் தோஸ்த். உங்கள் குரல் அமைப்பு தயாராக உள்ளது.';
    case 'ENGLISH':
    case 'AUTO':
    default:
      return 'Hello from GVPL Dost. Your voice readout language and playback speed are ready.';
  }
}

export function normalizedRuleKey(title: string, moduleScope = 'ALL'): string {
  return `${(moduleScope || 'ALL').trim().toUpperCase()}::${title.trim().toLowerCase().replace(/\s+/g, ' ')}`;
}

export function findDuplicateRule(
  existing: AiLearningRuleRecord[],
  title: string,
  moduleScope = 'ALL',
  excludeId = ''
): AiLearningRuleRecord | undefined {
  if (!title.trim()) return undefined;
  const key = normalizedRuleKey(title, moduleScope);
  return existing.find(
    (r) =>
      r.recordType === 'RULE' &&
      (!excludeId || r.id !== excludeId) &&
      normalizedRuleKey(r.title, r.moduleScope) === key
  );
}

export function buildRulesExportJson(rules: AiLearningRuleRecord[], exportedAtIso = new Date().toISOString()): string {
  const cleanRules = rules
    .filter((r) => r.recordType === 'RULE')
    .map((r) => ({
      category: VALID_TRAIN_CATEGORIES.includes(r.category) ? r.category : 'SOP_RULE',
      title: r.title.trim().slice(0, 160),
      instruction: r.instruction.trim().slice(0, 1500),
      moduleScope: (r.moduleScope || 'ALL').trim().slice(0, 80),
      languageHint: (r.languageHint || 'AUTO').trim().slice(0, 40),
      enabled: Boolean(r.enabled),
    }));
  return JSON.stringify(
    {
      app: 'GVPL_NEXUS_ERP',
      version: AI_EXPORT_SCHEMA_VERSION,
      exportedAt: exportedAtIso,
      ruleCount: cleanRules.length,
      rules: cleanRules,
    },
    null,
    2
  );
}

export function parseRulesImportJson(rawJson: string, existingRules: AiLearningRuleRecord[]): RulesImportPreview {
  const trimmed = rawJson.trim();
  if (!trimmed) {
    return {
      ok: false,
      errorMessage: 'Paste or select a valid JSON backup file first.',
      candidates: [],
      invalidCount: 0,
      version: 1,
      newCount: 0,
      duplicateCount: 0,
    };
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(trimmed);
  } catch (err) {
    return {
      ok: false,
      errorMessage: `Invalid JSON syntax: ${err instanceof Error ? err.message : 'parse error'}`,
      candidates: [],
      invalidCount: 0,
      version: 1,
      newCount: 0,
      duplicateCount: 0,
    };
  }

  let rawRules: unknown[];
  let version = 1;
  if (Array.isArray(parsed)) {
    rawRules = parsed;
  } else if (parsed && typeof parsed === 'object' && Array.isArray((parsed as { rules?: unknown }).rules)) {
    const obj = parsed as { version?: unknown; rules: unknown[] };
    version = typeof obj.version === 'number' ? obj.version : 1;
    rawRules = obj.rules;
  } else {
    return {
      ok: false,
      errorMessage: "JSON must be an object with a 'rules' array or a raw array of rules.",
      candidates: [],
      invalidCount: 0,
      version: 1,
      newCount: 0,
      duplicateCount: 0,
    };
  }

  const candidates: RuleImportCandidate[] = [];
  const seenKeys = new Set<string>();
  let invalidCount = 0;

  for (const item of rawRules) {
    if (!item || typeof item !== 'object') {
      invalidCount += 1;
      continue;
    }
    const rec = item as Record<string, unknown>;
    const title = typeof rec.title === 'string' ? rec.title.trim().slice(0, 160) : '';
    const instruction = typeof rec.instruction === 'string' ? rec.instruction.trim().slice(0, 1500) : '';
    if (!title || !instruction) {
      invalidCount += 1;
      continue;
    }
    const rawCat = typeof rec.category === 'string' ? rec.category.trim().toUpperCase() : '';
    const category: AiLearningCategory = (VALID_TRAIN_CATEGORIES as readonly string[]).includes(rawCat)
      ? (rawCat as AiLearningCategory)
      : 'SOP_RULE';
    const moduleScope =
      typeof rec.moduleScope === 'string' && rec.moduleScope.trim()
        ? rec.moduleScope.trim().toUpperCase().slice(0, 80)
        : 'ALL';
    const languageHint =
      typeof rec.languageHint === 'string' && rec.languageHint.trim()
        ? rec.languageHint.trim().toUpperCase().slice(0, 40)
        : 'AUTO';
    const enabled = typeof rec.enabled === 'boolean' ? rec.enabled : true;

    const key = normalizedRuleKey(title, moduleScope);
    if (seenKeys.has(key)) {
      invalidCount += 1;
      continue;
    }
    seenKeys.add(key);

    const existing = findDuplicateRule(existingRules, title, moduleScope);
    candidates.push({
      record: {
        id: existing?.id,
        recordType: 'RULE',
        category,
        title,
        instruction,
        moduleScope,
        languageHint,
        enabled,
        helpfulCount: existing?.helpfulCount ?? 0,
        unhelpfulCount: existing?.unhelpfulCount ?? 0,
        createdByName: existing?.createdByName,
      },
      isDuplicate: Boolean(existing),
      existingId: existing?.id,
    });
  }

  if (candidates.length === 0) {
    return {
      ok: false,
      errorMessage: invalidCount > 0 ? `No valid rules found (${invalidCount} invalid/duplicate entry skipped).` : 'Backup contains zero rules.',
      candidates: [],
      invalidCount,
      version,
      newCount: 0,
      duplicateCount: 0,
    };
  }

  const duplicateCount = candidates.filter((c) => c.isDuplicate).length;
  return {
    ok: true,
    candidates,
    invalidCount,
    version,
    newCount: candidates.length - duplicateCount,
    duplicateCount,
  };
}
