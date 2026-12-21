import React, { useMemo, useState } from 'react';
import { Check, Download, RotateCcw, Search } from 'lucide-react';
import { WORLD_CURRENCIES } from '../data/worldCurrencies';
import { exportToCsv } from '../lib/csv';
import type { ConfigMasterRecord } from '../types/erp';

interface CurrencyRow {
  docId: string;
  code: string;
  name: string;
  symbol: string;
  cloudRate: number;
}

export interface CurrencyMasterPanelProps {
  cloudCurrencies: ConfigMasterRecord[];
  canEdit: boolean;
  onSaveBatch: (
    updates: Array<{ docId: string; code: string; name: string; symbol: string; rate: number }>
  ) => Promise<number>;
  onRefresh: () => void;
}

export const CurrencyMasterPanel: React.FC<CurrencyMasterPanelProps> = ({
  cloudCurrencies,
  canEdit,
  onSaveBatch,
  onRefresh,
}) => {
  const [draftRates, setDraftRates] = useState<Record<string, string>>({});
  const [globalQuery, setGlobalQuery] = useState('');
  const [nameFilter, setNameFilter] = useState('');
  const [codeFilter, setCodeFilter] = useState('');
  const [symbolFilter, setSymbolFilter] = useState('');
  const [rateFilter, setRateFilter] = useState('');
  const [pageSize, setPageSize] = useState(25);
  const [currentPage, setCurrentPage] = useState(1);
  const [saving, setSaving] = useState(false);

  const mergedRows = useMemo<CurrencyRow[]>(() => {
    const cloudByCode = new Map<string, ConfigMasterRecord>();
    cloudCurrencies.forEach((c) => {
      const k = (c.code || '').trim().toUpperCase();
      if (k) cloudByCode.set(k, c);
    });
    const base: CurrencyRow[] = WORLD_CURRENCIES.map((def) => {
      const cloud = cloudByCode.get(def.code.toUpperCase());
      return {
        docId: cloud?.id || `cfg_cur_${def.code.toLowerCase()}`,
        code: def.code,
        name: cloud?.name || def.name,
        symbol: cloud?.symbol || cloud?.subtitle || def.symbol,
        cloudRate: cloud ? Number(cloud.numericA) || 0 : def.defaultRateInInr || 0,
      };
    });
    const knownCodes = new Set(WORLD_CURRENCIES.map((c) => c.code.toUpperCase()));
    const extras: CurrencyRow[] = cloudCurrencies
      .filter((c) => {
        const k = (c.code || '').trim().toUpperCase();
        return k && !knownCodes.has(k);
      })
      .map((c) => ({
        docId: c.id,
        code: c.code.trim().toUpperCase(),
        name: c.name,
        symbol: c.symbol || c.subtitle || '',
        cloudRate: Number(c.numericA) || 0,
      }));
    return [...base, ...extras];
  }, [cloudCurrencies]);

  const dirtyUpdates = useMemo(() => {
    const list: Array<{ docId: string; code: string; name: string; symbol: string; rate: number }> = [];
    for (const row of mergedRows) {
      const draft = draftRates[row.code];
      if (draft === undefined) continue;
      const parsed = Number(draft);
      if (!Number.isFinite(parsed) || parsed < 0) continue;
      if (Math.abs(parsed - row.cloudRate) >= 0.0001) {
        list.push({
          docId: row.docId,
          code: row.code,
          name: row.name,
          symbol: row.symbol,
          rate: parsed,
        });
      }
    }
    return list;
  }, [mergedRows, draftRates]);

  const filteredRows = useMemo(() => {
    const g = globalQuery.trim().toLowerCase();
    const nf = nameFilter.trim().toLowerCase();
    const cf = codeFilter.trim().toLowerCase();
    const sf = symbolFilter.trim().toLowerCase();
    const rf = rateFilter.trim().toLowerCase();
    return mergedRows.filter((row) => {
      const displayRate = draftRates[row.code] ?? row.cloudRate.toFixed(2);
      const matchGlobal =
        !g ||
        row.name.toLowerCase().includes(g) ||
        row.code.toLowerCase().includes(g) ||
        row.symbol.toLowerCase().includes(g) ||
        displayRate.toLowerCase().includes(g);
      return (
        matchGlobal &&
        (!nf || row.name.toLowerCase().includes(nf)) &&
        (!cf || row.code.toLowerCase().includes(cf)) &&
        (!sf || row.symbol.toLowerCase().includes(sf)) &&
        (!rf || displayRate.toLowerCase().includes(rf))
      );
    });
  }, [mergedRows, draftRates, globalQuery, nameFilter, codeFilter, symbolFilter, rateFilter]);

  const effPageSize = pageSize >= 9999 ? Math.max(1, filteredRows.length) : pageSize;
  const totalPages = Math.max(1, Math.ceil(filteredRows.length / effPageSize));
  const clampedPage = Math.min(currentPage, totalPages);
  const startIdx = (clampedPage - 1) * effPageSize;
  const pageRows = filteredRows.slice(startIdx, startIdx + effPageSize);

  const handleSave = async () => {
    if (!canEdit || saving || dirtyUpdates.length === 0) return;
    setSaving(true);
    try {
      const count = await onSaveBatch(dirtyUpdates);
      if (count > 0) {
        setDraftRates({});
      }
    } finally {
      setSaving(false);
    }
  };

  const resetFilters = () => {
    setDraftRates({});
    setGlobalQuery('');
    setNameFilter('');
    setCodeFilter('');
    setSymbolFilter('');
    setRateFilter('');
    setCurrentPage(1);
    onRefresh();
  };

  return (
    <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
      {/* Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-4 py-3">
        <div>
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
            Currency Master ({filteredRows.length} currencies)
          </h3>
          <p className="text-[11px] text-[var(--gvpl-text-sec)]">
            Edit Rate in INR inline across all 109 world currencies and commit in one atomic batch.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-2 h-3.5 w-3.5 text-[var(--gvpl-text-meta)]" />
            <input
              type="text"
              value={globalQuery}
              onChange={(e) => {
                setGlobalQuery(e.target.value);
                setCurrentPage(1);
              }}
              placeholder="Search currency..."
              className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] pl-8 pr-3 py-1.5 text-xs text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
            />
          </div>
          <select
            aria-label="Rows per page"
            value={pageSize}
            onChange={(e) => {
              setPageSize(Number(e.target.value));
              setCurrentPage(1);
            }}
            className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1.5 text-xs text-[var(--gvpl-text)]"
          >
            <option value={10}>10 rows</option>
            <option value={25}>25 rows</option>
            <option value={50}>50 rows</option>
            <option value={100}>100 rows</option>
            <option value={9999}>All</option>
          </select>
          <button
            type="button"
            onClick={() =>
              exportToCsv(
                'GVPL_Currency_Master.csv',
                ['#', 'Currency Name', 'Code', 'Symbol', 'Rate in INR'],
                filteredRows.map((r, i) => [
                  String(i + 1),
                  r.name,
                  r.code,
                  r.symbol,
                  draftRates[r.code] ?? r.cloudRate.toFixed(2),
                ])
              )
            }
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)]"
          >
            <Download className="h-3.5 w-3.5" />
            CSV
          </button>
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)]"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Reset
          </button>
          {canEdit && (
            <button
              type="button"
              disabled={saving || dirtyUpdates.length === 0}
              onClick={() => void handleSave()}
              className="inline-flex items-center gap-1.5 rounded-md bg-emerald-600 px-3.5 py-1.5 text-xs font-bold text-white hover:bg-emerald-500 disabled:cursor-not-allowed disabled:opacity-50"
            >
              <Check className="h-3.5 w-3.5" />
              {saving
                ? 'Saving...'
                : dirtyUpdates.length > 0
                  ? `Save Currency (${dirtyUpdates.length})`
                  : 'Save Currency'}
            </button>
          )}
        </div>
      </div>

      {/* Table */}
      <div className="overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[11px] font-bold uppercase text-[var(--gvpl-text-sec)]">
            <tr>
              <th className="w-12 px-3 py-2">#</th>
              <th className="px-3 py-2">Currency Name</th>
              <th className="w-28 px-3 py-2">Code</th>
              <th className="w-24 px-3 py-2">Symbol</th>
              <th className="w-44 px-3 py-2 text-right">Rate in INR</th>
            </tr>
            <tr className="border-t border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-normal normal-case">
              <th className="px-3 py-1.5" />
              <th className="px-3 py-1.5">
                <input
                  type="text"
                  value={nameFilter}
                  onChange={(e) => {
                    setNameFilter(e.target.value);
                    setCurrentPage(1);
                  }}
                  placeholder="Filter name..."
                  className="w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px]"
                />
              </th>
              <th className="px-3 py-1.5">
                <input
                  type="text"
                  value={codeFilter}
                  onChange={(e) => {
                    setCodeFilter(e.target.value);
                    setCurrentPage(1);
                  }}
                  placeholder="Code"
                  className="w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px]"
                />
              </th>
              <th className="px-3 py-1.5">
                <input
                  type="text"
                  value={symbolFilter}
                  onChange={(e) => {
                    setSymbolFilter(e.target.value);
                    setCurrentPage(1);
                  }}
                  placeholder="Symbol"
                  className="w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px]"
                />
              </th>
              <th className="px-3 py-1.5">
                <input
                  type="text"
                  value={rateFilter}
                  onChange={(e) => {
                    setRateFilter(e.target.value);
                    setCurrentPage(1);
                  }}
                  placeholder="Filter rate"
                  className="w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-right text-[11px]"
                />
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--gvpl-border)]">
            {pageRows.map((row, idx) => {
              const currentText = draftRates[row.code] ?? row.cloudRate.toFixed(2);
              const parsed = Number(currentText);
              const isDirty =
                draftRates[row.code] !== undefined &&
                Number.isFinite(parsed) &&
                Math.abs(parsed - row.cloudRate) >= 0.0001;
              const isInvalid = draftRates[row.code] !== undefined && (!Number.isFinite(parsed) || parsed < 0);
              return (
                <tr
                  key={row.docId}
                  className={
                    isDirty
                      ? 'bg-amber-50/70 dark:bg-amber-950/25'
                      : idx % 2 === 1
                        ? 'bg-[var(--gvpl-bg)]/50'
                        : ''
                  }
                >
                  <td className="px-3 py-2 font-mono text-[var(--gvpl-text-meta)]">{startIdx + idx + 1}</td>
                  <td className="px-3 py-2 font-medium text-[var(--gvpl-text)]">{row.name}</td>
                  <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{row.code}</td>
                  <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{row.symbol || '-'}</td>
                  <td className="px-3 py-1.5 text-right">
                    <input
                      type="text"
                      inputMode="decimal"
                      disabled={!canEdit}
                      aria-label={`Rate in INR for ${row.code}`}
                      value={currentText}
                      onChange={(e) => {
                        const clean = e.target.value.replace(/[^0-9.]/g, '');
                        setDraftRates((prev) => ({ ...prev, [row.code]: clean }));
                      }}
                      className={`w-28 rounded border px-2 py-1 text-right font-mono text-xs focus:outline-none disabled:cursor-not-allowed disabled:opacity-60 ${
                        isInvalid
                          ? 'border-rose-500 bg-rose-50 text-rose-800'
                          : isDirty
                            ? 'border-amber-500 bg-white font-bold text-amber-900 dark:bg-slate-900 dark:text-amber-200'
                            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)]'
                      }`}
                    />
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      {/* Pagination */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-4 py-2.5 text-xs">
        <span className="text-[var(--gvpl-text-sec)]">
          Showing {filteredRows.length === 0 ? 0 : startIdx + 1}–{Math.min(startIdx + effPageSize, filteredRows.length)} of{' '}
          {filteredRows.length}
          {dirtyUpdates.length > 0 && (
            <span className="ml-2 font-semibold text-amber-700 dark:text-amber-300">
              · {dirtyUpdates.length} unsaved change(s)
            </span>
          )}
        </span>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            disabled={clampedPage <= 1}
            onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
            className="rounded border border-[var(--gvpl-border)] px-2.5 py-1 font-semibold disabled:opacity-40"
          >
            Prev
          </button>
          <span className="px-2 font-mono text-[11px] text-[var(--gvpl-text)]">
            {clampedPage} / {totalPages}
          </span>
          <button
            type="button"
            disabled={clampedPage >= totalPages}
            onClick={() => setCurrentPage((p) => Math.min(totalPages, p + 1))}
            className="rounded border border-[var(--gvpl-border)] px-2.5 py-1 font-semibold disabled:opacity-40"
          >
            Next
          </button>
        </div>
      </div>
    </div>
  );
};
