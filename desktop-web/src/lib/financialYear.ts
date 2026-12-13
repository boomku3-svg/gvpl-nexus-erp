// Dynamic Indian Financial Year (April 1 - March 31) utilities for GVPL Nexus ERP

export function computeIndianFy(date: Date = new Date()): string {
  const year = date.getFullYear();
  const month = date.getMonth() + 1; // 1 = Jan .. 12 = Dec
  const startYear = month >= 4 ? year : year - 1;
  const yy1 = String(startYear).slice(-2).padStart(2, '0');
  const yy2 = String(startYear + 1).slice(-2).padStart(2, '0');
  return `${yy1}-${yy2}`;
}

export function getFyDateBounds(fy: string): { startIso: string; endIso: string; startYear: number; endYear: number } {
  const match = fy.trim().match(/^(\d{2})-(\d{2})$/);
  const baseStart = match ? 2000 + parseInt(match[1], 10) : 2000 + parseInt(computeIndianFy().slice(0, 2), 10);
  const baseEnd = baseStart + 1;
  return {
    startIso: `${baseStart}-04-01`,
    endIso: `${baseEnd}-03-31`,
    startYear: baseStart,
    endYear: baseEnd,
  };
}

/**
 * Parses any GVPL date format (`dd-MM-yyyy`, `yyyy-MM-dd`, `dd/MM/yyyy`) into a JS Date, or null if invalid.
 */
export function parseFlexibleDate(raw?: string | null): Date | null {
  if (!raw) return null;
  const s = raw.trim().slice(0, 10);
  if (!s) return null;
  const iso = s.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/);
  if (iso) {
    const d = new Date(Number(iso[1]), Number(iso[2]) - 1, Number(iso[3]));
    return Number.isNaN(d.getTime()) ? null : d;
  }
  const dmy = s.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
  if (dmy) {
    const d = new Date(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1]));
    return Number.isNaN(d.getTime()) ? null : d;
  }
  return null;
}

/**
 * Extracts FY string from a document number like `PO/26-27/5` or `PRC/25-26/12`.
 */
export function extractFyFromDocNo(docNo?: string | null): string | null {
  if (!docNo) return null;
  const m = docNo.match(/\/(\d{2}-\d{2})\//);
  return m ? m[1] : null;
}

/**
 * Determines which Financial Year a transactional record belongs to:
 * 1) Explicit `/YY-YY/` token in docNo/prcNo/challanNo takes priority so FY-scoped series never drift.
 * 2) Otherwise derives FY from the transaction date (`Apr 1` to `Mar 31`).
 * 3) If neither parses cleanly, falls back to current Indian FY so brand-new/legacy rows remain visible in current FY.
 */
export function resolveRecordFy(docNo?: string | null, dateStr?: string | null): string | null {
  const fromDoc = extractFyFromDocNo(docNo);
  if (fromDoc) return fromDoc;
  const d = parseFlexibleDate(dateStr);
  if (d) return computeIndianFy(d);
  return null;
}

export function belongsToFy(
  targetFy: string,
  docNo?: string | null,
  dateStr?: string | null,
  allowLegacyAll = false
): boolean {
  if (allowLegacyAll || !targetFy) return true;
  const resolved = resolveRecordFy(docNo, dateStr);
  if (!resolved) return targetFy === computeIndianFy();
  return resolved === targetFy;
}

/**
 * Builds sorted descending list of Financial Years starting with current Indian FY (plus previous FY & any FY found in records).
 */
export function buildAvailableFys(
  docPairs: Array<{ docNo?: string | null; date?: string | null }>,
  workspaceFy?: string | null
): string[] {
  const currentFy = computeIndianFy();
  const prevStartYear = parseInt(currentFy.slice(0, 2), 10) - 1;
  const prevFy = `${String(prevStartYear).padStart(2, '0')}-${String(prevStartYear + 1).padStart(2, '0')}`;

  const set = new Set<string>([currentFy, prevFy]);
  if (workspaceFy && /^\d{2}-\d{2}$/.test(workspaceFy.trim())) {
    set.add(workspaceFy.trim());
  }
  for (const pair of docPairs) {
    const resolved = resolveRecordFy(pair.docNo, pair.date);
    if (resolved) set.add(resolved);
  }
  return Array.from(set).sort((a, b) => b.localeCompare(a));
}

/**
 * Generates next sequential doc number strictly scoped to `prefix/${fy}/<max + 1>`.
 * Scans the UNFILTERED document list so numbers never collide.
 */
export function nextFyScopedDocNo(
  prefix: string,
  fy: string,
  existingDocNos: Array<string | undefined | null>,
  padDigits = 0
): string {
  const escapedPrefix = prefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const escapedFy = fy.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const regex = new RegExp(`^${escapedPrefix}/${escapedFy}/(\\d+)$`, 'i');
  let maxNum = 0;
  for (const raw of existingDocNos) {
    if (!raw) continue;
    const m = raw.trim().match(regex);
    if (m) {
      const n = parseInt(m[1], 10);
      if (Number.isFinite(n) && n > maxNum) maxNum = n;
    }
  }
  const nextVal = maxNum + 1;
  const suffix = padDigits > 0 ? String(nextVal).padStart(padDigits, '0') : String(nextVal);
  return `${prefix}/${fy}/${suffix}`;
}
