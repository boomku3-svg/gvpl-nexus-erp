import React from 'react';
import { AlertCircle, Check, ChevronLeft, ChevronRight, Save } from 'lucide-react';
import { formatDraftTime } from '../lib/formDrafts';

export interface FormStepDef {
  id: string;
  label: string;
  description?: string;
  errorCount?: number;
  completed?: boolean;
}

export interface GuidedFormStepperProps {
  steps: FormStepDef[];
  activeStep: number;
  onStepChange: (index: number) => void;
  lastSavedAt?: number | null;
  className?: string;
}

/**
 * Compact industrial step bar embedded inside long ERP modals/forms.
 * Preserves random-access step jumping, highlights validation errors, and
 * surfaces live local draft autosave status without hiding or dropping fields.
 */
export const GuidedFormStepper: React.FC<GuidedFormStepperProps> = ({
  steps,
  activeStep,
  onStepChange,
  lastSavedAt,
  className = '',
}) => {
  const safeActive = Math.max(0, Math.min(activeStep, Math.max(0, steps.length - 1)));
  const draftTime = lastSavedAt ? formatDraftTime(lastSavedAt) : '';

  return (
    <div
      className={`rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 ${className}`}
      data-testid="guided-form-stepper"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div
          className="flex flex-1 items-center gap-1.5 overflow-x-auto pb-0.5"
          role="tablist"
          aria-label="Form steps"
        >
          {steps.map((step, idx) => {
            const isActive = idx === safeActive;
            const hasErrors = (step.errorCount || 0) > 0;
            const isDone = Boolean(step.completed) && !hasErrors && !isActive;

            return (
              <React.Fragment key={step.id}>
                <button
                  type="button"
                  role="tab"
                  aria-selected={isActive}
                  onClick={() => onStepChange(idx)}
                  data-testid={`form-step-btn-${idx}`}
                  className={`inline-flex shrink-0 items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-[11px] font-bold transition-colors ${
                    isActive
                      ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)] text-white shadow-sm'
                      : hasErrors
                        ? 'border-rose-400 bg-rose-50 text-rose-800 dark:border-rose-800 dark:bg-rose-950/50 dark:text-rose-200'
                        : isDone
                          ? 'border-emerald-300 bg-emerald-50 text-emerald-800 dark:border-emerald-800 dark:bg-emerald-950/40 dark:text-emerald-200'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]/60 hover:text-[var(--gvpl-text)]'
                  }`}
                >
                  <span
                    className={`flex h-4 w-4 shrink-0 items-center justify-center rounded-full font-mono text-[10px] ${
                      isActive
                        ? 'bg-white/25 text-white'
                        : hasErrors
                          ? 'bg-rose-600 text-white'
                          : isDone
                            ? 'bg-emerald-600 text-white'
                            : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
                    }`}
                  >
                    {hasErrors ? (
                      <AlertCircle className="h-3 w-3" />
                    ) : isDone ? (
                      <Check className="h-3 w-3" />
                    ) : (
                      idx + 1
                    )}
                  </span>
                  <span className="whitespace-nowrap">{step.label}</span>
                  {hasErrors && (
                    <span className="rounded bg-rose-600 px-1 py-0 text-[9px] font-extrabold text-white">
                      {step.errorCount}
                    </span>
                  )}
                </button>
                {idx < steps.length - 1 && (
                  <ChevronRight className="h-3 w-3 shrink-0 text-[var(--gvpl-text-meta)]" />
                )}
              </React.Fragment>
            );
          })}
        </div>

        {/* Autosave Status + Step Nav */}
        <div className="flex shrink-0 items-center gap-1.5">
          {draftTime && (
            <span
              className="inline-flex items-center gap-1 rounded-full border border-emerald-300 dark:border-emerald-800 bg-emerald-50 dark:bg-emerald-950/40 px-2 py-0.5 font-mono text-[10px] font-semibold text-emerald-800 dark:text-emerald-200"
              data-testid="autosave-status-pill"
              title="Local draft automatically saved"
            >
              <Save className="h-2.5 w-2.5" /> Draft {draftTime}
            </span>
          )}
          <button
            type="button"
            disabled={safeActive <= 0}
            onClick={() => onStepChange(safeActive - 1)}
            aria-label="Previous step"
            title="Previous step"
            className="inline-flex h-7 w-7 items-center justify-center rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] disabled:opacity-40"
          >
            <ChevronLeft className="h-3.5 w-3.5" />
          </button>
          <button
            type="button"
            disabled={safeActive >= steps.length - 1}
            onClick={() => onStepChange(safeActive + 1)}
            aria-label="Next step"
            title="Next step"
            className="inline-flex h-7 w-7 items-center justify-center rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] disabled:opacity-40"
          >
            <ChevronRight className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>
      {steps[safeActive]?.description && (
        <div className="mt-1.5 text-[11px] text-[var(--gvpl-text-sec)]">
          Step {safeActive + 1} of {steps.length}: {steps[safeActive].description}
        </div>
      )}
    </div>
  );
};

/**
 * Reusable zero-jank skeleton rows for heavy ERP ledgers and dashboards.
 */
export const TableSkeletonRows: React.FC<{ rows?: number; columns?: number }> = ({
  rows = 5,
  columns = 5,
}) => (
  <div className="w-full space-y-2 py-2" aria-busy="true" aria-label="Loading records">
    {Array.from({ length: rows }).map((_, rIdx) => (
      <div
        key={rIdx}
        className="grid gap-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2.5 animate-pulse"
        style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}
      >
        {Array.from({ length: columns }).map((__, cIdx) => (
          <div
            key={cIdx}
            className="h-3.5 rounded bg-slate-200 dark:bg-slate-700/70"
            style={{ width: cIdx === 0 ? '70%' : cIdx === columns - 1 ? '55%' : '85%' }}
          />
        ))}
      </div>
    ))}
  </div>
);
