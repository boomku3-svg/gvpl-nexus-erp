import React from 'react';
import { AlertTriangle, ExternalLink, Link2, ShieldAlert, X } from 'lucide-react';
import type { ErpDestination, LinkedRecordRef } from '../types/erp';

interface Props {
  open: boolean;
  targetLabel: string;
  links: LinkedRecordRef[];
  onClose: () => void;
  onJumpToLink: (dest: ErpDestination, subSection?: string) => void;
}

export const LinkedRecordsBlockerModal: React.FC<Props> = ({
  open,
  targetLabel,
  links,
  onClose,
  onJumpToLink,
}) => {
  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm">
      <div className="w-full max-w-2xl overflow-hidden rounded-2xl border border-rose-200 bg-white shadow-2xl dark:border-rose-900/50 dark:bg-slate-900">
        <div className="flex items-start justify-between gap-3 border-b border-rose-100 bg-rose-50/90 px-5 py-4 dark:border-rose-900/40 dark:bg-rose-950/30">
          <div className="flex items-start gap-3">
            <div className="mt-0.5 flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-rose-600 text-white shadow-sm">
              <ShieldAlert className="h-5 w-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-white">
                Delete Blocked — Record In Active Use
              </h3>
              <p className="mt-0.5 text-xs text-slate-600 dark:text-slate-300">
                <span className="font-semibold text-rose-700 dark:text-rose-300">{targetLabel}</span> is currently referenced by{' '}
                <span className="font-bold">{links.length}</span> linked record{links.length === 1 ? '' : 's'}. Remove or update those links before deleting.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close delete guard dialog"
            className="rounded-lg p-1.5 text-slate-500 hover:bg-rose-100 dark:text-slate-400 dark:hover:bg-slate-800"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="max-h-[56vh] space-y-2 overflow-y-auto p-5">
          <div className="mb-2 flex items-center gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900 dark:border-amber-900/50 dark:bg-amber-950/30 dark:text-amber-200">
            <AlertTriangle className="h-4 w-4 shrink-0 text-amber-600" />
            <span>
              Referential integrity protection prevents broken BOMs, missing grades, and orphaned transactions.
            </span>
          </div>

          {links.map((lk) => (
            <div
              key={`${lk.collectionName}:${lk.recordId}`}
              className="flex items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 dark:border-slate-700 dark:bg-slate-800/70"
            >
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-2">
                  <Link2 className="h-3.5 w-3.5 shrink-0 text-indigo-600 dark:text-indigo-400" />
                  <span className="rounded bg-indigo-100 px-1.5 py-0.5 text-[10px] font-bold uppercase tracking-wide text-indigo-800 dark:bg-indigo-950/70 dark:text-indigo-300">
                    {lk.module}
                  </span>
                  <span className="truncate text-xs font-bold text-slate-900 dark:text-white">{lk.docRef}</span>
                </div>
                <p className="mt-1 truncate text-xs text-slate-600 dark:text-slate-300">{lk.summary}</p>
              </div>
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onJumpToLink(lk.targetDestination, lk.targetSubSection);
                }}
                className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-indigo-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-indigo-700 hover:bg-indigo-50 dark:border-indigo-800 dark:bg-slate-900 dark:text-indigo-300 dark:hover:bg-indigo-950/50"
              >
                Open
                <ExternalLink className="h-3.5 w-3.5" />
              </button>
            </div>
          ))}
        </div>

        <div className="flex items-center justify-end border-t border-slate-200 bg-slate-50 px-5 py-3 dark:border-slate-800 dark:bg-slate-900/60">
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 dark:bg-indigo-600 dark:hover:bg-indigo-500"
          >
            Understood
          </button>
        </div>
      </div>
    </div>
  );
};
