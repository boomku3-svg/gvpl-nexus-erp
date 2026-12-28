export const HYPERSCALE_LIMITS = {
  LIVE_WINDOW_LOGS: 250,
  LIVE_WINDOW_TXNS: 300,
  LIVE_WINDOW_MASTERS: 1000,
  LIVE_WINDOW_CONFIG: 1500,
  PAGE_SIZE: 200,
  CLOUD_SEARCH_LIMIT: 60,
  MAX_IN_MEMORY_ROWS_PER_COLLECTION: 1200,
  WORKER_CHUNK_SIZE: 400,
} as const;

const HIGH_CHURN_LOG_COLLECTIONS = new Set([
  'audit_logs',
  'process_logs',
  'gate_and_audit_records',
  'ibr_logs',
  'team_messages',
]);

const MASTER_AND_CONFIG_COLLECTIONS = new Set([
  'company_info',
  'config_masters',
  'members',
  'presence_sessions',
  'system_counters',
  'ai_learning_memory',
  'ai_config',
  'storage_config',
]);

const CATALOG_MASTER_COLLECTIONS = new Set([
  'items',
  'parties',
  'employees',
  'bom_definitions',
  'vendor_rates',
  'tooling_assets',
]);

export function liveWindowLimitFor(collectionName: string): number {
  if (HIGH_CHURN_LOG_COLLECTIONS.has(collectionName)) return HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS;
  if (MASTER_AND_CONFIG_COLLECTIONS.has(collectionName)) return HYPERSCALE_LIMITS.LIVE_WINDOW_CONFIG;
  if (CATALOG_MASTER_COLLECTIONS.has(collectionName)) return HYPERSCALE_LIMITS.LIVE_WINDOW_MASTERS;
  return HYPERSCALE_LIMITS.LIVE_WINDOW_TXNS;
}

export function supportsSingleFieldOrderByUpdatedAt(collectionName: string, hasWhereClause = false): boolean {
  return !hasWhereClause && collectionName !== 'company_info';
}

export interface ErpRollupRecord {
  id: string;
  rollupScope: string;
  counts: Record<string, number>;
  sums: Record<string, number>;
  lastBackfillAt?: string;
  memberUids?: string[];
  createdBy?: string;
}

export interface CollectionWindowMeta {
  collectionName: string;
  liveLoadedCount: number;
  pagedExtraCount: number;
  totalServerCount: number | null;
  hasMore: boolean;
  isLoadingMore: boolean;
  isSearchingCloud: boolean;
  cloudSearchQuery: string;
  memoryCapped: boolean;
}

export function mergeBoundedWindow<T>(
  liveTail: T[],
  pagedHistory: T[],
  idOf: (item: T) => string,
  maxInMemory: number = HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION
): { rows: T[]; memoryCapped: boolean } {
  const safeCap = Math.max(1, maxInMemory);
  if (liveTail.length === 0 && pagedHistory.length === 0) {
    return { rows: [], memoryCapped: false };
  }
  const merged: T[] = [];
  const seen = new Set<string>();

  for (let i = 0; i < liveTail.length; i++) {
    const item = liveTail[i];
    const id = idOf(item);
    if (id && !seen.has(id)) {
      seen.add(id);
      merged.push(item);
      if (merged.length >= safeCap) {
        return { rows: merged, memoryCapped: liveTail.length + pagedHistory.length > safeCap };
      }
    }
  }
  for (let i = 0; i < pagedHistory.length; i++) {
    const item = pagedHistory[i];
    const id = idOf(item);
    if (id && !seen.has(id)) {
      seen.add(id);
      merged.push(item);
      if (merged.length >= safeCap) {
        return { rows: merged, memoryCapped: true };
      }
    }
  }
  return { rows: merged, memoryCapped: false };
}

/**
 * Formats arbitrarily large database counts safely (handles Millions, Billions, Trillions, Quadrillions+).
 */
export function formatCompactScaleCount(count: number | bigint | null | undefined): string {
  if (count === null || count === undefined) return '0';
  const num = typeof count === 'bigint' ? Number(count) : Number(count);
  if (!Number.isFinite(num) || num <= 0) return '0';
  if (num >= 1e15) return `${(num / 1e15).toFixed(2)}Q`;
  if (num >= 1e12) return `${(num / 1e12).toFixed(2)}T`;
  if (num >= 1e9) return `${(num / 1e9).toFixed(2)}B`;
  if (num >= 1e6) return `${(num / 1e6).toFixed(2)}M`;
  if (num >= 1e4) return `${(num / 1e3).toFixed(1)}K`;
  return Math.trunc(num).toLocaleString('en-US');
}

export function buildNormalizedLookup<T>(
  records: T[],
  primaryKey: (item: T) => string,
  secondaryKey?: (item: T) => string
): Map<string, T> {
  const map = new Map<string, T>();
  for (let i = 0; i < records.length; i++) {
    const rec = records[i];
    const pk = String(primaryKey(rec) || '').trim();
    if (pk) {
      if (!map.has(pk)) map.set(pk, rec);
      const pkLow = pk.toLowerCase();
      if (!map.has(pkLow)) map.set(pkLow, rec);
    }
    if (secondaryKey) {
      const sk = String(secondaryKey(rec) || '').trim().toLowerCase();
      if (sk && !map.has(sk)) map.set(sk, rec);
    }
  }
  return map;
}

export function effectiveTotalCount(
  collectionName: string,
  loadedCount: number,
  rollup: ErpRollupRecord | null | undefined,
  serverExactCount: number | null | undefined
): number {
  const rollupCount = Number(rollup?.counts?.[collectionName] || 0);
  const exact = Number(serverExactCount || 0);
  return Math.max(loadedCount, Number.isFinite(rollupCount) ? rollupCount : 0, Number.isFinite(exact) ? exact : 0);
}

export function filterProjectedRows(
  projectedRows: Array<{ id: string; searchBlob: string; colValues: Record<string, string> }>,
  globalQuery: string,
  colFilters: Record<string, string>
): number[] {
  const g = globalQuery.trim().toLowerCase();
  const activeCols = Object.entries(colFilters)
    .map(([k, v]) => [k, String(v || '').trim().toLowerCase()] as const)
    .filter(([, q]) => q.length > 0);

  const matchedIndices: number[] = [];
  for (let i = 0; i < projectedRows.length; i++) {
    const r = projectedRows[i];
    if (g && !r.searchBlob.includes(g)) continue;
    let colOk = true;
    for (let c = 0; c < activeCols.length; c++) {
      const [colKey, colQ] = activeCols[c];
      const cell = r.colValues[colKey] || '';
      if (!cell.includes(colQ)) {
        colOk = false;
        break;
      }
    }
    if (colOk) matchedIndices.push(i);
  }
  return matchedIndices;
}

export function escapeCsvCell(raw: unknown): string {
  const rawStr = raw === null || raw === undefined ? '' : String(raw);
  const isNumeric = typeof raw === 'number' || /^-?\d+(\.\d+)?$/.test(rawStr.trim());
  const str = !isNumeric && /^[=+\-@\t\r]/.test(rawStr) ? `'${rawStr}` : rawStr;
  if (/[",\n\r]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export async function buildCsvAsync(
  headers: string[],
  rows: Array<Array<string | number>>,
  chunkSize: number = HYPERSCALE_LIMITS.WORKER_CHUNK_SIZE,
  onProgress?: (pct: number) => void
): Promise<string> {
  const lines: string[] = [headers.map(escapeCsvCell).join(',')];
  const safeChunk = Math.max(50, chunkSize);
  for (let i = 0; i < rows.length; i++) {
    lines.push(rows[i].map(escapeCsvCell).join(','));
    if ((i + 1) % safeChunk === 0) {
      if (onProgress) onProgress(Math.min(99, Math.round(((i + 1) / rows.length) * 100)));
      await new Promise((r) => setTimeout(r, 0));
    }
  }
  if (onProgress) onProgress(100);
  return lines.join('\r\n');
}
