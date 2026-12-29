import type { ErpDestination } from '../types/erp';

/**
 * Indian industrial ERP locale helpers (INR, Lakhs/Crores, DD-MM-YYYY)
 * and allowlist-validated shareable deep-link query builders/parsers.
 */

export const ALLOWED_DEEP_LINK_MODULES: ReadonlySet<string> = new Set<string>([
  'DASHBOARD',
  'TEAM_CHAT',
  'ALERTS_CENTER',
  'AI_ASSISTANT',
  'AI_SETTINGS',
  'CONFIGURATION',
  'ACCOUNT_MASTER',
  'ITEM_MASTER',
  'USER_MASTER',
  'PURCHASE',
  'STORE',
  'PRODUCTION',
  'OUTSOURCE',
  'QUALITY_NDT',
  'MAINTENANCE',
  'SALES',
  'ACCOUNTS_BILLING',
  'NPD',
  'PACKING_DISPATCH',
  'REPORTS',
  'COMPLETED_ARCHIVE',
  'OPERATIONS_LOG',
  'ENGINEERING_TOOLS',
  'APP_SETTINGS',
]);

export interface ErpDeepLinkTarget {
  module: ErpDestination;
  recordCode?: string;
  recordKind?: 'serial' | 'heat' | 'dc' | 'mtc' | 'order' | 'prc' | 'party' | 'item';
  tab?: string;
}

const SAFE_CODE_RE = /^[A-Za-z0-9._\-\/\s]{1,64}$/;
const SAFE_TAB_RE = /^[A-Za-z0-9_\-]{1,32}$/;
const ALLOWED_KINDS = new Set(['serial', 'heat', 'dc', 'mtc', 'order', 'prc', 'party', 'item']);

/**
 * Formats numbers using Indian digit grouping (e.g. 12,45,000.00).
 */
export function formatInrAmount(amount: number, showDecimals = true): string {
  const safe = Number.isFinite(amount) ? amount : 0;
  try {
    return `INR ${safe.toLocaleString('en-IN', {
      minimumFractionDigits: showDecimals ? 2 : 0,
      maximumFractionDigits: showDecimals ? 2 : 0,
    })}`;
  } catch {
    return `INR ${showDecimals ? safe.toFixed(2) : Math.round(safe)}`;
  }
}

/**
 * Compact Indian Lakhs / Crores formatter for industrial KPIs and palette subtitles.
 */
export function formatInrCompact(amount: number): string {
  const safe = Number.isFinite(amount) ? amount : 0;
  const abs = Math.abs(safe);
  const sign = safe < 0 ? '-' : '';
  if (abs >= 1_00_00_000) {
    return `${sign}INR ${(abs / 1_00_00_000).toFixed(2)} Cr`;
  }
  if (abs >= 1_00_000) {
    return `${sign}INR ${(abs / 1_00_000).toFixed(2)} L`;
  }
  if (abs >= 1_000) {
    return `${sign}INR ${(abs / 1_000).toFixed(1)} K`;
  }
  return `${sign}INR ${Math.round(abs)}`;
}

/**
 * Converts ISO YYYY-MM-DD (or epoch millis) into Indian DD-MM-YYYY format.
 * Preserves already formatted DD-MM-YYYY strings safely.
 */
export function formatDateDdMmYyyy(input: string | number | null | undefined): string {
  if (input === null || input === undefined || input === '') return '-';
  if (typeof input === 'number') {
    if (!Number.isFinite(input) || input <= 0) return '-';
    const d = new Date(input);
    if (Number.isNaN(d.getTime())) return '-';
    const dd = String(d.getDate()).padStart(2, '0');
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const yyyy = d.getFullYear();
    return `${dd}-${mm}-${yyyy}`;
  }
  const s = String(input).trim();
  if (/^\d{2}-\d{2}-\d{4}$/.test(s)) return s;
  const isoMatch = s.match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (isoMatch) {
    return `${isoMatch[3]}-${isoMatch[2]}-${isoMatch[1]}`;
  }
  return s;
}

/**
 * Builds a sanitized, shareable query string for direct navigation to a module/record.
 */
export function buildDeepLinkQuery(target: ErpDeepLinkTarget): string {
  const params = new URLSearchParams();
  if (ALLOWED_DEEP_LINK_MODULES.has(target.module)) {
    params.set('module', target.module);
  }
  if (target.recordCode && SAFE_CODE_RE.test(target.recordCode.trim())) {
    params.set('record', target.recordCode.trim());
  }
  if (target.recordKind && ALLOWED_KINDS.has(target.recordKind)) {
    params.set('kind', target.recordKind);
  }
  if (target.tab && SAFE_TAB_RE.test(target.tab.trim())) {
    params.set('tab', target.tab.trim());
  }
  const qs = params.toString();
  return qs ? `?${qs}` : '';
}

/**
 * Parses and strictly validates URL search params against the module allowlist
 * so tampered links can never trigger unexpected routes or script injection.
 */
export function parseDeepLinkQuery(search: string): ErpDeepLinkTarget | null {
  if (!search) return null;
  try {
    const clean = search.startsWith('?') ? search.slice(1) : search;
    const params = new URLSearchParams(clean);
    const modRaw = (params.get('module') || '').trim().toUpperCase();
    if (!modRaw || !ALLOWED_DEEP_LINK_MODULES.has(modRaw)) return null;

    const result: ErpDeepLinkTarget = {
      module: modRaw as ErpDestination,
    };
    const rec = (params.get('record') || '').trim();
    if (rec && SAFE_CODE_RE.test(rec)) {
      result.recordCode = rec;
    }
    const kind = (params.get('kind') || '').trim().toLowerCase();
    if (kind && ALLOWED_KINDS.has(kind)) {
      result.recordKind = kind as ErpDeepLinkTarget['recordKind'];
    }
    const tab = (params.get('tab') || '').trim();
    if (tab && SAFE_TAB_RE.test(tab)) {
      result.tab = tab;
    }
    return result;
  } catch {
    return null;
  }
}

/**
 * Returns the index of the first step that contains a validation error, or -1 if valid.
 */
export function findFirstInvalidStep(stepErrorCounts: number[]): number {
  for (let i = 0; i < stepErrorCounts.length; i += 1) {
    if ((stepErrorCounts[i] || 0) > 0) return i;
  }
  return -1;
}

/**
 * Lightweight traceability search item shared by the Ctrl+K Command Palette.
 */
export interface TraceabilitySearchHit {
  id: string;
  kind: 'serial' | 'heat' | 'dc' | 'mtc';
  badge: string;
  code: string;
  title: string;
  subtitle: string;
  status: string;
  dest: ErpDestination;
  score: number;
}

export function scoreTraceabilityMatch(queryLower: string, fields: string[]): number {
  if (!queryLower) return 0;
  let best = 0;
  for (let i = 0; i < fields.length; i += 1) {
    const val = (fields[i] || '').toLowerCase();
    if (!val) continue;
    if (val === queryLower) best = Math.max(best, i === 0 ? 100 : 85);
    else if (val.startsWith(queryLower)) best = Math.max(best, i === 0 ? 75 : 60);
    else if (val.includes(queryLower)) best = Math.max(best, i === 0 ? 50 : 30);
  }
  return best;
}
