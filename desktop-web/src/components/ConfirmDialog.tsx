import React, { useEffect } from 'react';
import { AlertTriangle, ShieldAlert } from 'lucide-react';

export type ConfirmTone = 'danger' | 'warning' | 'primary';

export interface ConfirmRequestOptions {
  title: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  tone?: ConfirmTone;
}

interface ConfirmDialogProps {
  open: boolean;
  options: ConfirmRequestOptions | null;
  onConfirm: () => void;
  onCancel: () => void;
}

export const ConfirmDialog: React.FC<ConfirmDialogProps> = ({
  open,
  options,
  onConfirm,
  onCancel,
}) => {
  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onCancel();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, onCancel]);

  if (!open || !options) return null;

  const tone: ConfirmTone = options.tone || 'warning';
  const headerClass =
    tone === 'danger'
      ? 'bg-rose-50 dark:bg-rose-950/40 border-rose-200 dark:border-rose-900/50 text-rose-700 dark:text-rose-300'
      : tone === 'warning'
        ? 'bg-amber-50 dark:bg-amber-950/40 border-amber-200 dark:border-amber-900/50 text-amber-800 dark:text-amber-300'
        : 'bg-[var(--gvpl-accent-soft)] border-[var(--gvpl-accent)]/30 text-[var(--gvpl-accent)]';
  const iconBoxClass =
    tone === 'danger'
      ? 'bg-rose-600 text-white'
      : tone === 'warning'
        ? 'bg-amber-600 text-white'
        : 'bg-[var(--gvpl-accent)] text-white';
  const confirmBtnClass =
    tone === 'danger'
      ? 'bg-rose-600 hover:bg-rose-700 text-white'
      : tone === 'warning'
        ? 'bg-amber-600 hover:bg-amber-700 text-white'
        : 'bg-[var(--gvpl-accent)] hover:opacity-95 text-white';
  const borderClass =
    tone === 'danger'
      ? 'border-rose-300 dark:border-rose-900/60'
      : tone === 'warning'
        ? 'border-amber-300 dark:border-amber-900/60'
        : 'border-[var(--gvpl-border)]';

  return (
    <div
      className="fixed inset-0 z-[95] flex items-center justify-center bg-slate-950/65 p-4 backdrop-blur-[1px]"
      role="dialog"
      aria-modal="true"
      aria-labelledby="gvpl-confirm-title"
      data-testid="erp-confirm-modal"
    >
      <div className={`w-full max-w-md overflow-hidden rounded-xl border ${borderClass} bg-[var(--gvpl-card)] shadow-2xl`}>
        <div className={`flex items-center gap-3 border-b px-5 py-3.5 ${headerClass}`}>
          <div className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-lg shadow-sm ${iconBoxClass}`}>
            {tone === 'danger' ? <ShieldAlert className="h-5 w-5" /> : <AlertTriangle className="h-5 w-5" />}
          </div>
          <h3 id="gvpl-confirm-title" className="text-base font-bold leading-snug">
            {options.title}
          </h3>
        </div>

        <div className="px-5 py-4">
          <p className="whitespace-pre-line text-sm leading-relaxed text-[var(--gvpl-text)]">
            {options.message}
          </p>
        </div>

        <div className="flex items-center justify-end gap-2.5 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/60 px-5 py-3">
          <button
            type="button"
            onClick={onCancel}
            data-testid="erp-confirm-no-btn"
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-4 py-2 text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]"
          >
            {options.cancelLabel || 'No, Cancel'}
          </button>
          <button
            type="button"
            onClick={onConfirm}
            data-testid="erp-confirm-yes-btn"
            className={`rounded-lg px-4 py-2 text-xs font-bold shadow-sm ${confirmBtnClass}`}
          >
            {options.confirmLabel || 'Yes, Confirm'}
          </button>
        </div>
      </div>
    </div>
  );
};
