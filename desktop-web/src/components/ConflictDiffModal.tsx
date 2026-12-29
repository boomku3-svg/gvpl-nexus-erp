import React, { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, Check, GitMerge, RefreshCw, X } from 'lucide-react';
import {
  setBulkResolution,
  setFieldResolution,
  type ConflictAnalysisResult,
  type FieldDiffItem,
  type FieldResolutionChoice,
} from '../lib/conflictDiffEngine';
import { formatDateDdMmYyyy } from '../lib/localeAndDeepLink';

export interface ConflictDiffModalProps {
  open: boolean;
  analysis: ConflictAnalysisResult | null;
  saving?: boolean;
  onApplyMerge: (resolvedItems: FieldDiffItem[]) => void;
  onCancel: () => void;
}

/**
 * Interactive side-by-side field diff dialog for simultaneous Store, QC,
 * Production, or Sales edits. Prevents silent overwrites by letting the
 * operator Keep All Mine, Use All Server, or Merge Field-by-Field.
 */
export const ConflictDiffModal: React.FC<ConflictDiffModalProps> = ({
  open,
  analysis,
  saving = false,
  onApplyMerge,
  onCancel,
}) => {
  const [items, setItems] = useState<FieldDiffItem[]>([]);
  const [showAllFields, setShowAllFields] = useState(false);

  useEffect(() => {
    if (open && analysis) {
      setItems(analysis.items);
      setShowAllFields(false);
    }
  }, [open, analysis]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !saving) {
        e.preventDefault();
        onCancel();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, saving, onCancel]);

  const visibleItems = useMemo(() => {
    if (showAllFields) return items;
    return items.filter((item) => item.kind !== 'same');
  }, [items, showAllFields]);

  const summary = useMemo(() => {
    let mineCount = 0;
    let serverCount = 0;
    let conflictCount = 0;
    for (const item of items) {
      if (item.kind === 'same') continue;
      if (item.kind === 'conflict') conflictCount += 1;
      if (item.resolution === 'mine') mineCount += 1;
      else serverCount += 1;
    }
    return { mineCount, serverCount, conflictCount };
  }, [items]);

  if (!open || !analysis) return null;

  const chooseAll = (choice: FieldResolutionChoice) => {
    setItems((prev) => setBulkResolution(prev, choice));
  };

  const chooseOne = (key: string, choice: FieldResolutionChoice) => {
    setItems((prev) => setFieldResolution(prev, key, choice));
  };

  return (
    <div
      className="fixed inset-0 z-[98] flex items-center justify-center bg-slate-950/65 p-3 sm:p-5 backdrop-blur-[1px]"
      role="dialog"
      aria-modal="true"
      aria-labelledby="gvpl-conflict-diff-title"
      data-testid="conflict-diff-modal"
    >
      <div className="flex max-h-[90vh] w-full max-w-4xl flex-col overflow-hidden rounded-xl border border-amber-300 dark:border-amber-800 bg-[var(--gvpl-card)] shadow-2xl">
        {/* Header */}
        <div className="flex items-start justify-between gap-3 border-b border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/40 px-5 py-3.5">
          <div className="flex items-start gap-3">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-amber-600 text-white shadow-sm">
              <GitMerge className="h-5 w-5" />
            </div>
            <div>
              <h3
                id="gvpl-conflict-diff-title"
                className="text-base font-bold text-amber-950 dark:text-amber-100"
              >
                Simultaneous Edit Detected — Review &amp; Merge
              </h3>
              <p className="mt-0.5 text-xs text-amber-900/90 dark:text-amber-200/90">
                Record: <span className="font-mono font-bold">{analysis.label}</span> ({analysis.entityType})
                {analysis.serverUpdatedAtMs > 0
                  ? ` | Server updated ${formatDateDdMmYyyy(analysis.serverUpdatedAtMs)}`
                  : ''}
              </p>
            </div>
          </div>
          <button
            type="button"
            disabled={saving}
            onClick={onCancel}
            aria-label="Close conflict review"
            className="rounded-lg p-1.5 text-amber-900 dark:text-amber-200 hover:bg-amber-100 dark:hover:bg-amber-900/50 disabled:opacity-50"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Summary & Bulk Controls */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-2.5 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1 rounded-full bg-rose-100 dark:bg-rose-950/60 px-2.5 py-0.5 font-mono text-[11px] font-bold text-rose-800 dark:text-rose-200">
              <AlertTriangle className="h-3 w-3" /> {summary.conflictCount} Conflict{summary.conflictCount === 1 ? '' : 's'}
            </span>
            <span className="font-mono text-[11px] tabular-nums text-[var(--gvpl-text-sec)]">
              Selected: {summary.mineCount} Mine | {summary.serverCount} Server
            </span>
            <button
              type="button"
              onClick={() => setShowAllFields((v) => !v)}
              className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-0.5 text-[11px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
            >
              {showAllFields ? 'Changed Only' : 'Show Unchanged'}
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => chooseAll('mine')}
              data-testid="conflict-keep-all-mine-btn"
              className="rounded-md border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-2.5 py-1 text-[11px] font-bold text-[var(--gvpl-accent)] hover:opacity-90"
            >
              Keep All Mine
            </button>
            <button
              type="button"
              onClick={() => chooseAll('server')}
              data-testid="conflict-use-all-server-btn"
              className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1 text-[11px] font-bold text-[var(--gvpl-text)] hover:border-amber-500"
            >
              Use All Server
            </button>
          </div>
        </div>

        {/* Column Header (Desktop) */}
        <div className="hidden grid-cols-12 gap-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-2 text-[10px] font-extrabold uppercase tracking-wider text-[var(--gvpl-text-meta)] md:grid">
          <div className="col-span-3">Field</div>
          <div className="col-span-4">Your Edit (Mine)</div>
          <div className="col-span-4">Latest Saved (Server)</div>
          <div className="col-span-1 text-right">Status</div>
        </div>

        {/* Field Diff Rows */}
        <div className="flex-1 overflow-y-auto divide-y divide-[var(--gvpl-border)]">
          {visibleItems.length === 0 ? (
            <div className="p-8 text-center text-sm text-[var(--gvpl-text-sec)]">
              No field differences remain. You can apply the merged record now.
            </div>
          ) : (
            visibleItems.map((item) => {
              const isConflict = item.kind === 'conflict';
              const isSame = item.kind === 'same';
              const mineSelected = item.resolution === 'mine';
              return (
                <div
                  key={item.key}
                  className={`grid grid-cols-1 gap-2 px-5 py-3 md:grid-cols-12 md:items-center md:gap-3 ${
                    isConflict
                      ? 'bg-rose-50/40 dark:bg-rose-950/15'
                      : isSame
                        ? 'opacity-65'
                        : ''
                  }`}
                >
                  {/* Field Metadata */}
                  <div className="md:col-span-3">
                    <div className="text-xs font-bold text-[var(--gvpl-text)]">{item.label}</div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                      {item.category}
                      {!isSame && (
                        <span className="ml-1.5 font-mono">
                          Base: {item.baseValue}
                        </span>
                      )}
                    </div>
                  </div>

                  {/* Your Value */}
                  <button
                    type="button"
                    disabled={isSame}
                    onClick={() => chooseOne(item.key, 'mine')}
                    data-testid={`conflict-mine-${item.key}`}
                    className={`md:col-span-4 flex items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-xs transition-colors ${
                      !isSame && mineSelected
                        ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] font-semibold text-[var(--gvpl-text)]'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]/60'
                    } ${isSame ? 'cursor-default' : ''}`}
                  >
                    <span className="break-words font-mono tabular-nums">{item.localValue}</span>
                    {!isSame && mineSelected && (
                      <Check className="h-3.5 w-3.5 shrink-0 text-[var(--gvpl-accent)]" />
                    )}
                  </button>

                  {/* Server Value */}
                  <button
                    type="button"
                    disabled={isSame}
                    onClick={() => chooseOne(item.key, 'server')}
                    data-testid={`conflict-server-${item.key}`}
                    className={`md:col-span-4 flex items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-xs transition-colors ${
                      !isSame && !mineSelected
                        ? 'border-amber-500 bg-amber-50 dark:bg-amber-950/40 font-semibold text-[var(--gvpl-text)]'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-amber-500/70'
                    } ${isSame ? 'cursor-default' : ''}`}
                  >
                    <span className="break-words font-mono tabular-nums">{item.serverValue}</span>
                    {!isSame && !mineSelected && (
                      <Check className="h-3.5 w-3.5 shrink-0 text-amber-600 dark:text-amber-400" />
                    )}
                  </button>

                  {/* Status Pill */}
                  <div className="md:col-span-1 flex md:justify-end">
                    <span
                      className={`rounded px-1.5 py-0.5 font-mono text-[9px] font-extrabold uppercase ${
                        item.kind === 'conflict'
                          ? 'bg-rose-100 text-rose-800 dark:bg-rose-950/70 dark:text-rose-200'
                          : item.kind === 'server_only'
                            ? 'bg-amber-100 text-amber-800 dark:bg-amber-950/70 dark:text-amber-200'
                            : item.kind === 'local_only'
                              ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/70 dark:text-emerald-200'
                              : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'
                      }`}
                    >
                      {item.kind === 'conflict'
                        ? 'Conflict'
                        : item.kind === 'server_only'
                          ? 'Server'
                          : item.kind === 'local_only'
                            ? 'Mine'
                            : 'Same'}
                    </span>
                  </div>
                </div>
              );
            })
          )}
        </div>

        {/* Footer */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-3">
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">
            Your unsaved draft remains safe until you confirm Apply Merged Save.
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={onCancel}
              data-testid="conflict-cancel-btn"
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)] disabled:opacity-50"
            >
              Back to Editing
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => onApplyMerge(items)}
              data-testid="conflict-apply-merge-btn"
              className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-4 py-2 text-xs font-bold text-white shadow-sm hover:opacity-95 disabled:opacity-50"
            >
              {saving ? <RefreshCw className="h-3.5 w-3.5 animate-spin" /> : <GitMerge className="h-3.5 w-3.5" />}
              {saving ? 'Applying Merge...' : 'Apply Merged Save'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
