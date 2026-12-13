import type { LegacyFeatureFlags } from '../types/erp';

export const DEFAULT_LEGACY_FLAGS: LegacyFeatureFlags = {
  legacyAllYearsUnfiltered: false,
  legacySubstringMrpMatch: false,
  legacyAdminDeleteBypass: false,
  legacyStaticAiMode: false,
};

export function normalizeLegacyFlags(raw?: Partial<LegacyFeatureFlags> | Record<string, unknown> | null): LegacyFeatureFlags {
  if (!raw || typeof raw !== 'object') return { ...DEFAULT_LEGACY_FLAGS };
  return {
    legacyAllYearsUnfiltered: Boolean(raw.legacyAllYearsUnfiltered),
    legacySubstringMrpMatch: Boolean(raw.legacySubstringMrpMatch),
    legacyAdminDeleteBypass: Boolean(raw.legacyAdminDeleteBypass),
    legacyStaticAiMode: Boolean(raw.legacyStaticAiMode),
  };
}

export const LEGACY_FLAG_DESCRIPTIONS: Array<{
  key: keyof LegacyFeatureFlags;
  title: string;
  description: string;
}> = [
  {
    key: 'legacyAllYearsUnfiltered',
    title: 'Show All Financial Years Combined (Disable FY Filtering)',
    description: 'When disabled (recommended), switching 25-26 / 26-27 / 27-28 isolates transactions cleanly per year while keeping all Masters.',
  },
  {
    key: 'legacySubstringMrpMatch',
    title: 'Legacy Substring MRP Stock Matching',
    description: 'When disabled (recommended), MRP uses exact normalized item matching plus Product Group BOM explosion instead of broad substring matching.',
  },
  {
    key: 'legacyAdminDeleteBypass',
    title: 'Legacy Direct Delete Without Link Guard',
    description: 'When disabled (recommended), deleting any master used in items or transactions is blocked and shows all linked records.',
  },
  {
    key: 'legacyStaticAiMode',
    title: 'Legacy Plain-Text AI Responses (Disable Live Agent Actions)',
    description: 'When disabled (recommended), Gemini AI acts as a live agent that navigates, pre-fills forms, and launches Auto-Fix diagnostics.',
  },
];
