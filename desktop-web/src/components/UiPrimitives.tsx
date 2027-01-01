import React, { useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import {
  AlertCircle,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Database,
  Download,
  ExternalLink,
  FileSpreadsheet,
  FolderOpen,
  Globe,
  Loader2,
  MoreVertical,
  Play,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  X,
} from 'lucide-react';
import {
  APP_BUILD_CODE,
  APP_VERSION,
  GITHUB_OWNER,
  GITHUB_REPO,
  buildMirrorDownloadUrls,
  detectPlatform,
  formatTransferBytes,
  getAssetSecurityMeta,
  hasDesktopInAppDownloader,
  launchDesktopDownloadedFile,
  openExternalUrl,
  recommendedDownloadForPlatform,
  revealDesktopDownloadedFile,
  startDesktopAssetDownload,
  type DesktopDownloadComplete,
  type DesktopDownloadProgress,
  type DesktopReleaseManifest,
} from '../lib/updater';
import { filterProjectedRowsInWorker } from '../lib/erpWorkerClient';
import { formatCompactScaleCount, type CollectionWindowMeta } from '../lib/hyperScaleEngine';
import { useDebouncedValue } from '../lib/useDebouncedValue';

export function statusTone(status: string): string {
  const s = (status || '').toUpperCase();
  if (['COMPLETED', 'PASS', 'ACTIVE', 'APPROVED', 'DISPATCHED', 'READY', 'OK', 'PRESENT', 'RESOLVED'].includes(s)) {
    return 'bg-emerald-50 text-emerald-700 border-emerald-200 dark:bg-emerald-950/60 dark:text-emerald-300 dark:border-emerald-800';
  }
  if (['IN_PROGRESS', 'OPEN', 'ISSUED', 'PACKING', 'FORGED', 'CAST', 'REGULAR', 'PO', 'GRN', 'OVERTIME', 'IN_REPAIR', 'CUSTOMER'].includes(s)) {
    return 'bg-blue-50 text-blue-700 border-blue-200 dark:bg-blue-950/60 dark:text-blue-300 dark:border-blue-800';
  }
  if (['PENDING', 'PLANNING', 'ON_HOLD', 'HOLD', 'PARTIAL', 'RFQ', 'INDENT', 'LATE', 'HALF_DAY', 'LEAD', 'WARNING'].includes(s)) {
    return 'bg-amber-50 text-amber-800 border-amber-200 dark:bg-amber-950/60 dark:text-amber-300 dark:border-amber-800';
  }
  if (['FAIL', 'REJECTED', 'DELAYED', 'SHORTAGE', 'SHORT_CLOSED', 'SHORT_CLOSE', 'INACTIVE', 'ABSENT', 'CRITICAL', 'URGENT'].includes(s)) {
    return 'bg-rose-50 text-rose-700 border-rose-200 dark:bg-rose-950/60 dark:text-rose-300 dark:border-rose-800';
  }
  return 'bg-slate-100 text-slate-700 border-slate-200 dark:bg-slate-800 dark:text-slate-300 dark:border-slate-700';
}

export const StatusBadge: React.FC<{ label: string; className?: string }> = React.memo(({ label, className = '' }) => (
  <span
    className={`inline-flex items-center px-2 py-0.5 text-[11px] font-semibold uppercase tracking-wide rounded border ${statusTone(label)} ${className}`}
  >
    {(label || '-').replace(/_/g, ' ')}
  </span>
));

export const KpiCard: React.FC<{
  title: string;
  value: string | number;
  subtitle: string;
  icon: React.ReactNode;
  onClick?: () => void;
}> = React.memo(({ title, value, subtitle, icon, onClick }) => (
  <div
    onClick={onClick}
    className={`rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 transition ${
      onClick ? 'cursor-pointer hover:border-[var(--gvpl-accent)] hover:shadow-sm' : ''
    }`}
  >
    <div className="flex items-center justify-between gap-2">
      <span className="text-xs font-medium text-[var(--gvpl-text-sec)] truncate">{title}</span>
      <div className="w-8 h-8 rounded-md bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] flex items-center justify-center shrink-0">
        {icon}
      </div>
    </div>
    <div className="mt-2 text-2xl font-bold tabular-nums text-[var(--gvpl-text)]">{value}</div>
    <div className="mt-1 text-xs text-[var(--gvpl-text-meta)] truncate">{subtitle}</div>
  </div>
));

export const Modal: React.FC<{
  open: boolean;
  title: string;
  subtitle?: string;
  onClose: () => void;
  maxWidthClass?: string;
  zIndexClass?: string;
  disableEscape?: boolean;
  footer?: React.ReactNode;
  children: React.ReactNode;
}> = ({
  open,
  title,
  subtitle,
  onClose,
  maxWidthClass = 'max-w-2xl',
  zIndexClass = 'z-50',
  disableEscape = false,
  footer,
  children,
}) => {
  useEffect(() => {
    if (!open || disableEscape) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, disableEscape, onClose]);

  if (!open) return null;
  return (
    <div className={`fixed inset-0 ${zIndexClass} flex items-center justify-center bg-slate-950/60 p-4`}>
      <div
        className={`w-full ${maxWidthClass} max-h-[90vh] flex flex-col rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden`}
      >
        <div className="flex items-center justify-between gap-3 px-5 py-3.5 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
          <div className="min-w-0">
            <h3 className="text-base font-bold text-[var(--gvpl-text)] truncate">{title}</h3>
            {subtitle && <p className="text-xs text-[var(--gvpl-text-sec)] truncate">{subtitle}</p>}
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-1.5 rounded-md text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-border)]/40 hover:text-[var(--gvpl-text)]"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
        <div className="p-5 overflow-y-auto flex-1 space-y-4">{children}</div>
        {footer && (
          <div className="px-5 py-3 bg-[var(--gvpl-card)] border-t border-[var(--gvpl-border)] flex items-center justify-end gap-2">
            {footer}
          </div>
        )}
      </div>
    </div>
  );
};

export const InlineFormError: React.FC<{ message: string | null }> = ({ message }) => {
  if (!message) return null;
  return (
    <div
      role="alert"
      className="px-3.5 py-2.5 rounded-lg border border-rose-300 bg-rose-50 text-rose-700 dark:bg-rose-950/60 dark:border-rose-800 dark:text-rose-200 text-xs font-medium flex items-start gap-2"
    >
      <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
      <span className="leading-relaxed break-words">{message}</span>
    </div>
  );
};

export const SaveActionButton: React.FC<{
  saving: boolean;
  disabled?: boolean;
  label?: string;
  savingLabel?: string;
  onClick: () => void;
}> = ({ saving, disabled = false, label = 'Save to Cloud', savingLabel = 'Saving...', onClick }) => (
  <button
    type="button"
    disabled={saving || disabled}
    onClick={onClick}
    className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95 disabled:opacity-60 disabled:cursor-not-allowed"
  >
    {saving ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Check className="w-3.5 h-3.5" />}
    {saving ? savingLabel : label}
  </button>
);

export const Field: React.FC<{
  label: string;
  value: string | number;
  onChange?: (v: string) => void;
  placeholder?: string;
  type?: string;
  disabled?: boolean;
  readOnly?: boolean;
  mono?: boolean;
}> = ({ label, value, onChange, placeholder, type = 'text', disabled, readOnly, mono }) => (
  <label className="block space-y-1">
    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">{label}</span>
    <input
      type={type}
      value={value}
      disabled={disabled}
      readOnly={readOnly}
      aria-readonly={readOnly || undefined}
      onChange={(e) => {
        if (!readOnly && onChange) onChange(e.target.value);
      }}
      placeholder={placeholder}
      className={`w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] ${
        readOnly ? 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] cursor-default' : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)]'
      } placeholder:text-[var(--gvpl-text-meta)] focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40 focus:border-[var(--gvpl-accent)] disabled:opacity-60 ${
        mono ? 'font-mono' : ''
      }`}
    />
  </label>
);

export type SelectOption = string | { value: string; label: string };

export const SelectField: React.FC<{
  label: string;
  value: string;
  options: SelectOption[];
  onChange: (v: string) => void;
  disabled?: boolean;
}> = ({ label, value, options, onChange, disabled }) => (
  <label className="block space-y-1">
    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">{label}</span>
    <select
      value={value}
      disabled={disabled}
      onChange={(e) => onChange(e.target.value)}
      className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40 focus:border-[var(--gvpl-accent)] disabled:opacity-60 disabled:cursor-not-allowed"
    >
      {options.map((opt, idx) => {
        const optValue = typeof opt === 'string' ? opt : opt.value;
        const optLabel = typeof opt === 'string' ? opt : opt.label;
        return (
          <option key={`${optValue}_${idx}`} value={optValue}>
            {optLabel}
          </option>
        );
      })}
    </select>
  </label>
);

export const TextAreaField: React.FC<{
  label: string;
  value: string;
  onChange: (v: string) => void;
  placeholder?: string;
  rows?: number;
  disabled?: boolean;
}> = ({ label, value, onChange, placeholder, rows = 3, disabled }) => (
  <label className="block space-y-1">
    <span className="text-xs font-medium text-[var(--gvpl-text-sec)]">{label}</span>
    <textarea
      value={value}
      disabled={disabled}
      onChange={(e) => onChange(e.target.value)}
      placeholder={placeholder}
      rows={rows}
      className="w-full px-3 py-2 text-sm rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40 focus:border-[var(--gvpl-accent)] disabled:opacity-60 disabled:cursor-not-allowed"
    />
  </label>
);

export interface ColumnDef<T> {
  key: string;
  label: string;
  searchable?: boolean;
  mono?: boolean;
  align?: 'left' | 'right';
  accessor: (row: T) => string | number;
  render?: (row: T) => React.ReactNode;
}

export function DataGrid<T extends { id: string }>({
  rows,
  columns,
  addLabel,
  onAdd,
  onExport,
  onRefresh,
  onRowClick,
  renderActions,
  emptyTitle = 'No records found',
  emptyHint = 'Create a new entry or adjust your filters.',
  windowMeta,
  onLoadMoreFromCloud,
  onSearchCloudHistory,
}: {
  rows: T[];
  columns: ColumnDef<T>[];
  addLabel?: string;
  onAdd?: () => void;
  onExport?: (filtered: T[]) => void;
  onRefresh?: () => void;
  onRowClick?: (row: T) => void;
  renderActions?: (row: T) => React.ReactNode;
  emptyTitle?: string;
  emptyHint?: string;
  windowMeta?: CollectionWindowMeta;
  onLoadMoreFromCloud?: () => void | Promise<unknown>;
  onSearchCloudHistory?: (q: string) => void | Promise<unknown>;
}) {
  const [globalSearch, setGlobalSearch] = useState('');
  const [colFilters, setColFilters] = useState<Record<string, string>>({});
  const [pageSize, setPageSize] = useState(50);
  const [page, setPage] = useState(1);
  const [scrollTop, setScrollTop] = useState(0);
  const [isFiltering, setIsFiltering] = useState(false);

  const deferredGlobalSearch = useDebouncedValue(globalSearch, 300);
  const deferredColFilters = useDebouncedValue(colFilters, 300);

  const projectedRows = useMemo(
    () =>
      rows.map((row) => {
        const colValues: Record<string, string> = {};
        const blobParts: string[] = [];
        for (let i = 0; i < columns.length; i++) {
          const c = columns[i];
          const val = String(c.accessor(row) ?? '').toLowerCase();
          colValues[c.key] = val;
          blobParts.push(val);
        }
        return { id: row.id, searchBlob: blobParts.join('\u0001'), colValues };
      }),
    [rows, columns]
  );

  const [filtered, setFiltered] = useState<T[]>(rows);
  const filterSeqRef = useRef(0);

  useEffect(() => {
    const g = deferredGlobalSearch.trim();
    const hasColFilter = Object.values(deferredColFilters).some((v) => v.trim().length > 0);
    if (!g && !hasColFilter) {
      filterSeqRef.current += 1;
      setIsFiltering(false);
      setFiltered(rows);
      return;
    }
    const seq = ++filterSeqRef.current;
    setIsFiltering(true);
    void filterProjectedRowsInWorker(projectedRows, g, deferredColFilters)
      .then((matchedIndices) => {
        if (seq !== filterSeqRef.current) return;
        setFiltered(matchedIndices.map((idx) => rows[idx]).filter((r): r is T => Boolean(r)));
        setIsFiltering(false);
      })
      .catch(() => {
        if (seq !== filterSeqRef.current) return;
        setIsFiltering(false);
      });
  }, [rows, projectedRows, deferredGlobalSearch, deferredColFilters]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const safePage = Math.min(page, totalPages);
  const paged = useMemo(
    () => filtered.slice((safePage - 1) * pageSize, safePage * pageSize),
    [filtered, safePage, pageSize]
  );

  useEffect(() => {
    setPage(1);
    setScrollTop(0);
  }, [deferredGlobalSearch, deferredColFilters, pageSize]);

  const startIdx = filtered.length === 0 ? 0 : (safePage - 1) * pageSize + 1;
  const endIdx = Math.min(safePage * pageSize, filtered.length);

  // Viewport virtualization engages automatically whenever current page exceeds 60 rows
  const shouldVirtualize = paged.length > 60;
  const ROW_HEIGHT_PX = 42;
  const OVERSCAN_ROWS = 8;
  const VIEWPORT_PX = 560;
  const startVis = shouldVirtualize ? Math.max(0, Math.floor(scrollTop / ROW_HEIGHT_PX) - OVERSCAN_ROWS) : 0;
  const endVis = shouldVirtualize
    ? Math.min(paged.length, Math.ceil((scrollTop + VIEWPORT_PX) / ROW_HEIGHT_PX) + OVERSCAN_ROWS)
    : paged.length;
  const visiblePaged = useMemo(
    () => (shouldVirtualize ? paged.slice(startVis, endVis) : paged),
    [shouldVirtualize, paged, startVis, endVis]
  );
  const colSpanCount = columns.length + (renderActions ? 2 : 1);

  return (
    <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
      {/* ERP Toolbar */}
      <div className="p-3 border-b border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2 bg-[var(--gvpl-card)]">
        <div className="flex flex-wrap items-center gap-2">
          <select
            value={pageSize}
            onChange={(e) => setPageSize(Number(e.target.value))}
            aria-label="Rows per page"
            className="px-2.5 py-1.5 text-xs font-medium rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
          >
            {[10, 25, 50, 100, 250, 500].map((n) => (
              <option key={n} value={n}>
                Show {n} rows
              </option>
            ))}
          </select>
          {onExport && (
            <button
              type="button"
              onClick={() => onExport(filtered)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <FileSpreadsheet className="w-3.5 h-3.5" />
              Excel
            </button>
          )}
          {onRefresh && (
            <button
              type="button"
              onClick={onRefresh}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              Refresh
            </button>
          )}
          {windowMeta && windowMeta.totalServerCount != null && (
            <span
              className="inline-flex items-center gap-1.5 px-2.5 py-1 text-[11px] font-medium rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] tabular-nums"
              title="Bounded active memory window vs total cloud documents"
            >
              <Database className="w-3 h-3 text-[var(--gvpl-accent)]" />
              Cloud Total: {formatCompactScaleCount(windowMeta.totalServerCount)}
              {windowMeta.memoryCapped ? ' • LRU Window' : ''}
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={globalSearch}
              onChange={(e) => setGlobalSearch(e.target.value)}
              placeholder="Search....."
              className="pl-8 pr-3 py-1.5 w-52 sm:w-64 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none focus:border-[var(--gvpl-accent)]"
            />
          </div>
          {onSearchCloudHistory && globalSearch.trim().length >= 2 && (
            <button
              type="button"
              disabled={Boolean(windowMeta?.isSearchingCloud)}
              onClick={() => void onSearchCloudHistory(globalSearch.trim())}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded border border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] hover:opacity-90 disabled:opacity-60"
              title="Query older cloud archive directly from server indexes"
            >
              {windowMeta?.isSearchingCloud ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Search className="w-3.5 h-3.5" />
              )}
              Cloud Archive
            </button>
          )}
          {addLabel && onAdd && (
            <button
              type="button"
              onClick={onAdd}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-semibold rounded bg-[var(--gvpl-accent)] text-white hover:opacity-95 shadow-sm"
            >
              <Plus className="w-3.5 h-3.5" />
              {addLabel}
            </button>
          )}
        </div>
      </div>

      {/* Responsive & Virtualized Table */}
      <div
        className={`overflow-x-auto ${shouldVirtualize ? 'max-h-[560px] overflow-y-auto' : ''}`}
        onScroll={shouldVirtualize ? (e) => setScrollTop(e.currentTarget.scrollTop) : undefined}
      >
        <table className="w-full text-left border-collapse text-xs">
          <thead className={shouldVirtualize ? 'sticky top-0 z-10 shadow-sm' : ''}>
            <tr className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              {renderActions && <th className="py-2.5 px-3 font-semibold whitespace-nowrap w-28">Action</th>}
              <th className="py-2.5 px-2.5 font-semibold w-10 text-center">#</th>
              {columns.map((c) => (
                <th
                  key={c.key}
                  className={`py-2.5 px-3 font-semibold whitespace-nowrap ${c.align === 'right' ? 'text-right' : ''}`}
                >
                  {c.label}
                </th>
              ))}
            </tr>
            <tr className="bg-[var(--gvpl-card)] border-b border-[var(--gvpl-border)]">
              {renderActions && <th className="py-1.5 px-2" />}
              <th className="py-1.5 px-2" />
              {columns.map((c) => (
                <th key={c.key} className="py-1.5 px-2">
                  {c.searchable !== false && (
                    <input
                      type="text"
                      value={colFilters[c.key] || ''}
                      onChange={(e) => setColFilters((prev) => ({ ...prev, [c.key]: e.target.value }))}
                      placeholder={`Search ${c.label}`}
                      className="w-full min-w-[90px] px-2 py-1 text-[11px] font-normal rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none focus:border-[var(--gvpl-accent)]"
                    />
                  )}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {visiblePaged.length === 0 ? (
              <tr>
                <td
                  colSpan={colSpanCount}
                  className="py-12 text-center text-[var(--gvpl-text-sec)]"
                >
                  <div className="font-semibold text-sm text-[var(--gvpl-text)]">
                    {isFiltering ? 'Filtering records in background...' : emptyTitle}
                  </div>
                  <div className="text-xs text-[var(--gvpl-text-meta)] mt-1">{emptyHint}</div>
                </td>
              </tr>
            ) : (
              <>
                {shouldVirtualize && startVis > 0 && (
                  <tr aria-hidden="true" style={{ height: `${startVis * ROW_HEIGHT_PX}px` }}>
                    <td colSpan={colSpanCount} className="p-0 border-0" />
                  </tr>
                )}
                {visiblePaged.map((row, localIdx) => {
                  const actualIdx = startVis + localIdx;
                  return (
                    <tr
                      key={row.id}
                      onClick={onRowClick ? () => onRowClick(row) : undefined}
                      className={`border-b border-[var(--gvpl-border)]/70 hover:bg-[var(--gvpl-accent-soft)]/40 transition-colors ${
                        onRowClick ? 'cursor-pointer' : ''
                      } ${actualIdx % 2 === 1 ? 'bg-[var(--gvpl-stripe)]' : 'bg-[var(--gvpl-card)]'}`}
                    >
                      {renderActions && <td className="py-2 px-3 whitespace-nowrap">{renderActions(row)}</td>}
                      <td className="py-2 px-2.5 text-center text-[var(--gvpl-text-meta)] tabular-nums">
                        {startIdx + actualIdx}
                      </td>
                      {columns.map((c) => (
                        <td
                          key={c.key}
                          className={`py-2 px-3 text-[var(--gvpl-text)] ${c.mono ? 'font-mono text-[11px]' : ''} ${
                            c.align === 'right' ? 'text-right tabular-nums' : ''
                          }`}
                        >
                          {c.render ? c.render(row) : String(c.accessor(row) ?? '-')}
                        </td>
                      ))}
                    </tr>
                  );
                })}
                {shouldVirtualize && endVis < paged.length && (
                  <tr aria-hidden="true" style={{ height: `${(paged.length - endVis) * ROW_HEIGHT_PX}px` }}>
                    <td colSpan={colSpanCount} className="p-0 border-0" />
                  </tr>
                )}
              </>
            )}
          </tbody>
        </table>
      </div>

      {/* Pagination & Cloud Cursor Footer */}
      <div className="px-3.5 py-2.5 border-t border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2 text-xs text-[var(--gvpl-text-sec)] bg-[var(--gvpl-card)]">
        <div className="flex flex-wrap items-center gap-2">
          <span className="tabular-nums">
            Showing {startIdx} to {endIdx} of {filtered.length} loaded entries
            {shouldVirtualize ? ' (virtualized)' : ''}
          </span>
          {windowMeta?.hasMore && onLoadMoreFromCloud && (
            <button
              type="button"
              disabled={windowMeta.isLoadingMore}
              onClick={() => void onLoadMoreFromCloud()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-accent)]/50 text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] font-medium hover:opacity-90 disabled:opacity-50"
            >
              {windowMeta.isLoadingMore ? (
                <Loader2 className="w-3 h-3 animate-spin" />
              ) : (
                <Download className="w-3 h-3" />
              )}
              {windowMeta.isLoadingMore ? 'Loading...' : 'Load +200 Older'}
            </button>
          )}
        </div>
        <div className="flex items-center gap-1">
          <button
            type="button"
            disabled={safePage <= 1}
            onClick={() => {
              setPage((p) => Math.max(1, p - 1));
              setScrollTop(0);
            }}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-border)] disabled:opacity-40 hover:border-[var(--gvpl-accent)]"
          >
            <ChevronLeft className="w-3.5 h-3.5" />
            Previous
          </button>
          <span className="px-3 py-1 rounded bg-[var(--gvpl-accent)] text-white font-semibold tabular-nums">
            {safePage} / {totalPages}
          </span>
          <button
            type="button"
            disabled={safePage >= totalPages}
            onClick={() => {
              setPage((p) => Math.min(totalPages, p + 1));
              setScrollTop(0);
            }}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-border)] disabled:opacity-40 hover:border-[var(--gvpl-accent)]"
          >
            Next
            <ChevronRight className="w-3.5 h-3.5" />
          </button>
        </div>
      </div>
    </div>
  );
}

export const UpdateModal: React.FC<{
  open: boolean;
  checking: boolean;
  hasUpdate: boolean;
  manifest: DesktopReleaseManifest | null;
  error?: string | null;
  releasesUrl?: string;
  onClose: () => void;
  onRecheck: () => void;
  onSkip?: () => void;
}> = ({ open, checking, hasUpdate, manifest, error, releasesUrl, onClose, onRecheck, onSkip }) => {
  const platform = detectPlatform();
  const canInAppDownload = hasDesktopInAppDownloader();
  const rec = manifest ? recommendedDownloadForPlatform(manifest, platform) : null;
  const fallbackReleasesUrl = releasesUrl || `https://github.com/${GITHUB_OWNER}/${GITHUB_REPO}/releases`;
  const liveWebErpUrl = `https://${GITHUB_OWNER.toLowerCase()}.github.io/${GITHUB_REPO}/`;

  const [dlPhase, setDlPhase] = useState<'IDLE' | 'DOWNLOADING' | 'READY' | 'ERROR'>('IDLE');
  const [dlTargetLabel, setDlTargetLabel] = useState('');
  const [dlTargetUrl, setDlTargetUrl] = useState('');
  const [dlProgress, setDlProgress] = useState<DesktopDownloadProgress | null>(null);
  const [dlComplete, setDlComplete] = useState<DesktopDownloadComplete | null>(null);
  const [dlError, setDlError] = useState<string | null>(null);
  const [launchError, setLaunchError] = useState<string | null>(null);
  const activeHandleRef = useRef<{ cancel: () => void } | null>(null);

  useEffect(() => {
    if (!open) {
      activeHandleRef.current?.cancel();
      activeHandleRef.current = null;
      setDlPhase('IDLE');
      setDlProgress(null);
      setDlComplete(null);
      setDlError(null);
      setLaunchError(null);
    }
  }, [open]);

  const handleStartAssetAction = (label: string, url: string) => {
    if (!url) return;
    if (!canInAppDownload) {
      openExternalUrl(url);
      return;
    }
    activeHandleRef.current?.cancel();
    setDlPhase('DOWNLOADING');
    setDlTargetLabel(label);
    setDlTargetUrl(url);
    setDlProgress(null);
    setDlComplete(null);
    setDlError(null);
    setLaunchError(null);

    const handle = startDesktopAssetDownload(
      { url, manifest },
      {
        onProgress: (p) => setDlProgress(p),
        onComplete: (done) => {
          activeHandleRef.current = null;
          setDlComplete(done);
          setDlPhase('READY');
          void launchDesktopDownloadedFile(done.filePath).then((res) => {
            if (!res.ok && res.error) {
              setLaunchError(res.error);
            }
          });
        },
        onError: (msg) => {
          activeHandleRef.current = null;
          setDlError(msg);
          setDlPhase('ERROR');
        },
      }
    );
    if (!handle) {
      setDlPhase('IDLE');
      openExternalUrl(url);
      return;
    }
    activeHandleRef.current = handle;
  };

  const handleCancelDownload = () => {
    activeHandleRef.current?.cancel();
    activeHandleRef.current = null;
    setDlPhase('IDLE');
    setDlProgress(null);
  };

  const recMeta = rec && manifest ? getAssetSecurityMeta(manifest, rec.url) : null;
  const recMirrors = rec ? buildMirrorDownloadUrls(rec.url) : [];
  const activeUrlMirrors = dlTargetUrl ? buildMirrorDownloadUrls(dlTargetUrl) : recMirrors;

  return (
    <Modal
      open={open}
      onClose={() => {
        if (dlPhase === 'DOWNLOADING') return;
        onClose();
      }}
      disableEscape={dlPhase === 'DOWNLOADING'}
      title="GVPL Nexus ERP — Desktop & Web Updates"
      subtitle={`Installed: v${APP_VERSION} (Build ${APP_BUILD_CODE}) • Platform: ${platform.toUpperCase()}`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          {hasUpdate && manifest && onSkip && dlPhase === 'IDLE' && (
            <button
              type="button"
              onClick={onSkip}
              className="mr-auto px-3 py-2 text-xs font-medium rounded-md border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:border-amber-500 hover:text-amber-600"
            >
              Skip This Version
            </button>
          )}
          <button
            type="button"
            disabled={checking || dlPhase === 'DOWNLOADING'}
            onClick={onRecheck}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-medium rounded-md border border-[var(--gvpl-border)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-60 disabled:cursor-not-allowed"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${checking ? 'animate-spin' : ''}`} />
            {checking ? 'Checking...' : 'Check Again'}
          </button>
          <button
            type="button"
            disabled={dlPhase === 'DOWNLOADING'}
            onClick={onClose}
            className="px-4 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white disabled:opacity-60"
          >
            Close
          </button>
        </>
      }
    >
      {checking ? (
        <div className="py-6 flex flex-col items-center justify-center gap-2 text-center text-sm text-[var(--gvpl-text-sec)]">
          <Loader2 className="w-5 h-5 animate-spin text-[var(--gvpl-accent)]" />
          <span>Checking GitHub Releases (IPv4 + mirror fallback)...</span>
        </div>
      ) : error ? (
        <div className="space-y-3">
          <div className="p-3.5 rounded-lg border border-rose-300 bg-rose-50 dark:bg-rose-950/50 dark:border-rose-800 text-xs text-rose-700 dark:text-rose-300">
            {error}
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => openExternalUrl(liveWebErpUrl)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
            >
              <Globe className="w-3.5 h-3.5" />
              Open Live Web ERP
            </button>
            <button
              type="button"
              onClick={() => openExternalUrl(fallbackReleasesUrl)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              Open GitHub Releases Page
            </button>
          </div>
        </div>
      ) : manifest ? (
        <div className="space-y-3">
          <div className="flex items-center justify-between gap-2">
            <StatusBadge label={hasUpdate ? 'NEW VERSION AVAILABLE' : 'UP TO DATE'} />
            <span className="font-mono text-xs text-[var(--gvpl-text-sec)]">
              Latest: v{manifest.version}{manifest.buildCode > 0 ? ` (Build ${manifest.buildCode})` : ''}
            </span>
          </div>

          <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs text-[var(--gvpl-text-sec)] whitespace-pre-wrap">
            {manifest.releaseNotes}
          </div>

          {dlPhase === 'DOWNLOADING' && (
            <div className="p-3.5 rounded-lg border border-blue-400/50 bg-blue-50/70 dark:bg-blue-950/30 space-y-2.5">
              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="font-semibold text-[var(--gvpl-text)] truncate">{dlTargetLabel}</span>
                <span className="px-2 py-0.5 rounded bg-blue-600/15 text-blue-700 dark:text-blue-300 font-mono text-[10px] shrink-0">
                  {dlProgress?.routeLabel || 'Connecting (IPv4)...'}
                </span>
              </div>
              <div className="w-full h-2.5 rounded-full bg-slate-200 dark:bg-slate-800 overflow-hidden">
                <div
                  className="h-full bg-[var(--gvpl-accent)] transition-[width] duration-150"
                  style={{ width: `${Math.min(100, Math.max(3, dlProgress?.percent || 3))}%` }}
                />
              </div>
              <div className="flex items-center justify-between text-[11px] font-mono text-[var(--gvpl-text-sec)]">
                <span>
                  {dlProgress?.percent ?? 0}% • {formatTransferBytes(dlProgress?.downloadedBytes || 0)}
                  {dlProgress?.totalBytes ? ` / ${formatTransferBytes(dlProgress.totalBytes)}` : ''}
                </span>
                <span>
                  {dlProgress?.speedBytesPerSec ? `${formatTransferBytes(dlProgress.speedBytesPerSec)}/s` : 'Negotiating...'}
                </span>
              </div>
              <button
                type="button"
                onClick={handleCancelDownload}
                className="w-full py-2 text-xs font-semibold rounded-md border border-rose-400 text-rose-600 dark:text-rose-400 hover:bg-rose-500/10"
              >
                Cancel Download
              </button>
            </div>
          )}

          {dlPhase === 'READY' && dlComplete && (
            <div className="p-3.5 rounded-lg border border-emerald-400/60 bg-emerald-50/70 dark:bg-emerald-950/30 space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <StatusBadge label={dlComplete.verified ? 'SHA-256 VERIFIED' : 'DOWNLOAD READY'} />
                <span className="font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                  {formatTransferBytes(dlComplete.sizeBytes)} • {dlComplete.routeLabel}
                </span>
              </div>
              <div className="text-xs text-[var(--gvpl-text)] font-medium truncate" title={dlComplete.filePath}>
                Saved: {dlComplete.fileName}
              </div>
              <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)] truncate">
                SHA-256: {dlComplete.sha256}
              </div>
              {launchError && (
                <div className="text-[11px] text-amber-700 dark:text-amber-300">
                  Installer prompt notice: {launchError}
                </div>
              )}
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setLaunchError(null);
                    void launchDesktopDownloadedFile(dlComplete.filePath).then((res) => {
                      if (!res.ok && res.error) setLaunchError(res.error);
                    });
                  }}
                  className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-700"
                >
                  <Play className="w-3.5 h-3.5" />
                  Launch Installer
                </button>
                <button
                  type="button"
                  onClick={() => void revealDesktopDownloadedFile(dlComplete.filePath)}
                  className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                >
                  <FolderOpen className="w-3.5 h-3.5" />
                  Open Folder
                </button>
              </div>
            </div>
          )}

          {dlPhase === 'ERROR' && dlError && (
            <div className="p-3.5 rounded-lg border border-rose-400/60 bg-rose-50/70 dark:bg-rose-950/30 space-y-2.5">
              <div className="text-xs text-rose-700 dark:text-rose-300 font-medium">{dlError}</div>
              <div className="flex flex-wrap gap-2">
                {dlTargetUrl && (
                  <button
                    type="button"
                    onClick={() => handleStartAssetAction(dlTargetLabel || 'Retry Update', dlTargetUrl)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    Retry &amp; Resume
                  </button>
                )}
                {activeUrlMirrors[0] && (
                  <button
                    type="button"
                    onClick={() => openExternalUrl(activeUrlMirrors[0].url)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    Open Verified Mirror in Browser
                  </button>
                )}
              </div>
            </div>
          )}

          {dlPhase !== 'DOWNLOADING' && rec && (
            <div className="space-y-1.5">
              <button
                type="button"
                onClick={() => handleStartAssetAction(rec.label, rec.url)}
                className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-md bg-[var(--gvpl-accent)] text-white text-sm font-semibold hover:opacity-95"
              >
                <Download className="w-4 h-4" />
                {canInAppDownload ? `${rec.label} (In-App Auto-Resume)` : rec.label}
              </button>
              {recMeta?.sha256 && (
                <div className="flex items-center justify-between gap-2 text-[10px] font-mono text-[var(--gvpl-text-meta)] px-0.5">
                  <span className="inline-flex items-center gap-1 truncate">
                    <ShieldCheck className="w-3 h-3 text-emerald-600 shrink-0" />
                    SHA-256: {recMeta.sha256.slice(0, 16)}...
                  </span>
                  {recMeta.sizeBytes ? <span>{formatTransferBytes(recMeta.sizeBytes)}</span> : null}
                </div>
              )}
            </div>
          )}

          <div className="grid grid-cols-2 gap-2 pt-1">
            {manifest.windowsPortableUrl && (
              <button
                type="button"
                disabled={dlPhase === 'DOWNLOADING'}
                onClick={() => handleStartAssetAction('Windows Portable (.exe)', manifest.windowsPortableUrl!)}
                className="px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-left disabled:opacity-50"
              >
                Windows Portable (.exe)
              </button>
            )}
            {manifest.webZipUrl && (
              <button
                type="button"
                onClick={() => openExternalUrl(manifest.webZipUrl!)}
                className="px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-left"
              >
                Pure Web Bundle (.zip)
              </button>
            )}
            {manifest.macArm64Url && (
              <button
                type="button"
                disabled={dlPhase === 'DOWNLOADING'}
                onClick={() => handleStartAssetAction('macOS Apple Silicon (.dmg)', manifest.macArm64Url!)}
                className="px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-left disabled:opacity-50"
              >
                macOS Apple Silicon (.dmg)
              </button>
            )}
            {manifest.linuxDebUrl && (
              <button
                type="button"
                disabled={dlPhase === 'DOWNLOADING'}
                onClick={() => handleStartAssetAction('Linux Debian/Ubuntu (.deb)', manifest.linuxDebUrl!)}
                className="px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-left disabled:opacity-50"
              >
                Linux Debian/Ubuntu (.deb)
              </button>
            )}
            {recMirrors[0] && (
              <button
                type="button"
                onClick={() => openExternalUrl(recMirrors[0].url)}
                className="inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                Browser Mirror Link
              </button>
            )}
            <button
              type="button"
              onClick={() => openExternalUrl(liveWebErpUrl)}
              className="inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
            >
              <Globe className="w-3.5 h-3.5" />
              Live Web ERP (No ZIP)
            </button>
            <button
              type="button"
              onClick={() => openExternalUrl(manifest.releasePageUrl)}
              className="col-span-2 inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              All GitHub Release Downloads
            </button>
          </div>
        </div>
      ) : (
        <div className="text-xs text-[var(--gvpl-text-sec)]">No release metadata loaded yet.</div>
      )}
    </Modal>
  );
};

export const ModuleSkeletonLoader: React.FC<{ title?: string }> = ({ title }) => (
  <div className="space-y-4 animate-pulse" aria-busy="true" aria-label={title || 'Loading module'}>
    <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
      <div className="space-y-2">
        <div className="h-5 w-48 rounded bg-slate-200 dark:bg-slate-800" />
        <div className="h-3 w-72 max-w-full rounded bg-slate-100 dark:bg-slate-800/70" />
      </div>
      <div className="flex gap-2">
        <div className="h-8 w-24 rounded-md bg-slate-200 dark:bg-slate-800" />
        <div className="h-8 w-28 rounded-md bg-slate-200 dark:bg-slate-800" />
      </div>
    </div>
    <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
      {[0, 1, 2, 3].map((idx) => (
        <div key={idx} className="h-24 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5 space-y-2">
          <div className="h-3 w-20 rounded bg-slate-200 dark:bg-slate-800" />
          <div className="h-6 w-24 rounded bg-slate-200 dark:bg-slate-800" />
          <div className="h-2.5 w-32 rounded bg-slate-100 dark:bg-slate-800/60" />
        </div>
      ))}
    </div>
    <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
      <div className="flex justify-between gap-3 pb-2 border-b border-[var(--gvpl-border)]">
        <div className="h-8 w-56 rounded bg-slate-100 dark:bg-slate-800/70" />
        <div className="h-8 w-32 rounded bg-slate-100 dark:bg-slate-800/70" />
      </div>
      {[0, 1, 2, 3, 4, 5].map((r) => (
        <div key={r} className="h-10 rounded bg-slate-100/90 dark:bg-slate-800/50" />
      ))}
    </div>
  </div>
);

export const EmptyStatePanel: React.FC<{
  title: string;
  description: string;
  ctaLabel?: string;
  onCta?: () => void;
  icon?: React.ReactNode;
}> = ({ title, description, ctaLabel, onCta, icon }) => (
  <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-card)] py-10 px-6 text-center flex flex-col items-center justify-center gap-2.5">
    <div className="w-10 h-10 rounded-full bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] flex items-center justify-center">
      {icon || <Database className="w-5 h-5" />}
    </div>
    <div className="text-sm font-semibold text-[var(--gvpl-text)]">{title}</div>
    <p className="text-xs text-[var(--gvpl-text-sec)] max-w-md">{description}</p>
    {ctaLabel && onCta && (
      <button
        type="button"
        onClick={onCta}
        className="mt-1 inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
      >
        <Plus className="w-3.5 h-3.5" />
        {ctaLabel}
      </button>
    )}
  </div>
);

export const CompactActionMenuContext = React.createContext<boolean>(false);

export interface RowActionItem {
  id: string;
  label: string;
  shortLabel?: string;
  icon?: React.ReactNode;
  onClick: () => void;
  disabled?: boolean;
  hidden?: boolean;
  title?: string;
  group?: 'safe' | 'reverse' | 'delete';
  tone?: 'default' | 'primary' | 'success' | 'warning' | 'danger' | 'indigo' | 'teal';
  iconOnlyInline?: boolean;
  inlineClassName?: string;
}

function inlineToneClasses(tone: RowActionItem['tone']): string {
  switch (tone) {
    case 'primary':
      return 'border-blue-300 bg-blue-50 text-blue-700 hover:bg-blue-100 dark:border-blue-800 dark:bg-blue-950/50 dark:text-blue-300';
    case 'success':
      return 'border-emerald-300 bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:border-emerald-800 dark:bg-emerald-950/50 dark:text-emerald-300';
    case 'warning':
      return 'border-amber-300 bg-amber-50 text-amber-800 hover:bg-amber-100 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300';
    case 'danger':
      return 'border-rose-300 bg-rose-50 text-rose-700 hover:bg-rose-100 dark:border-rose-800 dark:bg-rose-950/50 dark:text-rose-300';
    case 'indigo':
      return 'border-indigo-300 bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:border-indigo-800 dark:bg-indigo-950/50 dark:text-indigo-300';
    case 'teal':
      return 'border-teal-300 bg-teal-50 text-teal-700 hover:bg-teal-100 dark:border-teal-800 dark:bg-teal-950/50 dark:text-teal-300';
    default:
      return 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]';
  }
}

function menuToneClasses(tone: RowActionItem['tone'], group: RowActionItem['group']): string {
  if (group === 'delete' || tone === 'danger') {
    return 'text-rose-700 hover:bg-rose-50 dark:text-rose-300 dark:hover:bg-rose-950/40';
  }
  if (group === 'reverse' || tone === 'warning') {
    return 'text-amber-800 hover:bg-amber-50 dark:text-amber-300 dark:hover:bg-amber-950/40';
  }
  if (tone === 'primary' || tone === 'indigo') {
    return 'text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent-soft)]';
  }
  if (tone === 'success' || tone === 'teal') {
    return 'text-emerald-700 hover:bg-emerald-50 dark:text-emerald-300 dark:hover:bg-emerald-950/40';
  }
  return 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]';
}

export const AdaptiveRowActions: React.FC<{
  actions: RowActionItem[];
  compact?: boolean;
  align?: 'left' | 'right';
  inlineLeading?: React.ReactNode;
}> = ({ actions, compact, align = 'left', inlineLeading }) => {
  const ctxCompact = useContext(CompactActionMenuContext);
  const isCompact = compact ?? ctxCompact;
  const visibleActions = useMemo(() => actions.filter((a) => !a.hidden), [actions]);

  const [menuOpen, setMenuOpen] = useState(false);
  const [menuPos, setMenuPos] = useState<{ top: number; left: number }>({ top: 0, left: 0 });
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const menuRef = useRef<HTMLDivElement | null>(null);

  const repositionMenu = useCallback(() => {
    const btn = triggerRef.current;
    if (!btn || typeof window === 'undefined') return;
    const rect = btn.getBoundingClientRect();
    const menuWidth = 224;
    const estHeight = Math.min(340, Math.max(88, visibleActions.length * 34 + 20));
    let left = align === 'right' ? rect.right - menuWidth : rect.left;
    if (left + menuWidth > window.innerWidth - 8) {
      left = Math.max(8, window.innerWidth - menuWidth - 8);
    }
    if (left < 8) left = 8;
    let top = rect.bottom + 4;
    if (top + estHeight > window.innerHeight - 8 && rect.top - estHeight - 4 >= 8) {
      top = rect.top - estHeight - 4;
    }
    setMenuPos({ top, left });
  }, [align, visibleActions.length]);

  useEffect(() => {
    if (!menuOpen) return;
    repositionMenu();
    const onMouseDown = (e: MouseEvent) => {
      const target = e.target as Node | null;
      if (triggerRef.current?.contains(target) || menuRef.current?.contains(target)) return;
      setMenuOpen(false);
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setMenuOpen(false);
    };
    const onViewportChange = () => setMenuOpen(false);
    document.addEventListener('mousedown', onMouseDown);
    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('resize', onViewportChange);
    window.addEventListener('scroll', onViewportChange, true);
    return () => {
      document.removeEventListener('mousedown', onMouseDown);
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('resize', onViewportChange);
      window.removeEventListener('scroll', onViewportChange, true);
    };
  }, [menuOpen, repositionMenu]);

  if (visibleActions.length === 0 && !inlineLeading) return null;

  if (!isCompact) {
    return (
      <div className="flex flex-wrap items-center gap-1">
        {inlineLeading}
        {visibleActions.map((act) => (
          <button
            key={act.id}
            type="button"
            disabled={act.disabled}
            onClick={act.onClick}
            title={act.title || act.label}
            aria-label={act.label}
            className={
              act.inlineClassName ||
              `inline-flex items-center gap-1 px-2 py-1 rounded border text-[11px] font-semibold transition-colors disabled:opacity-45 disabled:cursor-not-allowed ${inlineToneClasses(
                act.tone
              )}`
            }
          >
            {act.icon}
            {!act.iconOnlyInline && <span>{act.shortLabel || act.label}</span>}
          </button>
        ))}
      </div>
    );
  }

  const safeGroup = visibleActions.filter((a) => (a.group || 'safe') === 'safe');
  const reverseGroup = visibleActions.filter((a) => a.group === 'reverse');
  const deleteGroup = visibleActions.filter((a) => a.group === 'delete');

  return (
    <div className="inline-flex items-center gap-1">
      {inlineLeading}
      {visibleActions.length > 0 && (
        <>
          <button
            ref={triggerRef}
            type="button"
            aria-haspopup="menu"
            aria-expanded={menuOpen}
            onClick={() => {
              if (!menuOpen) repositionMenu();
              setMenuOpen((prev) => !prev);
            }}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[11px] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] transition-colors"
          >
            <MoreVertical className="w-3.5 h-3.5" />
            <span>Actions</span>
            <ChevronDown className="w-3 h-3 opacity-70" />
          </button>
          {menuOpen &&
            typeof document !== 'undefined' &&
            createPortal(
              <div
                ref={menuRef}
                role="menu"
                style={{ top: menuPos.top, left: menuPos.left }}
                className="fixed z-[9999] w-56 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl py-1 overflow-hidden"
              >
                {safeGroup.map((act) => (
                  <button
                    key={act.id}
                    type="button"
                    role="menuitem"
                    disabled={act.disabled}
                    onClick={() => {
                      setMenuOpen(false);
                      act.onClick();
                    }}
                    className={`w-full px-3 py-2 text-left text-xs font-medium flex items-center gap-2 transition-colors disabled:opacity-45 disabled:cursor-not-allowed ${menuToneClasses(
                      act.tone,
                      act.group
                    )}`}
                  >
                    {act.icon && <span className="shrink-0">{act.icon}</span>}
                    <span className="truncate">{act.label}</span>
                  </button>
                ))}
                {safeGroup.length > 0 && (reverseGroup.length > 0 || deleteGroup.length > 0) && (
                  <div className="my-1 border-t border-[var(--gvpl-border)]" />
                )}
                {[...reverseGroup, ...deleteGroup].map((act) => (
                  <button
                    key={act.id}
                    type="button"
                    role="menuitem"
                    disabled={act.disabled}
                    onClick={() => {
                      setMenuOpen(false);
                      act.onClick();
                    }}
                    className={`w-full px-3 py-2 text-left text-xs font-semibold flex items-center gap-2 transition-colors disabled:opacity-45 disabled:cursor-not-allowed ${menuToneClasses(
                      act.tone,
                      act.group
                    )}`}
                  >
                    {act.icon && <span className="shrink-0">{act.icon}</span>}
                    <span className="truncate">{act.label}</span>
                  </button>
                ))}
              </div>,
              document.body
            )}
        </>
      )}
    </div>
  );
};
