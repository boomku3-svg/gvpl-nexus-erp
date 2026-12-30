import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRight,
  Bell,
  Boxes,
  ChevronLeft,
  ChevronRight,
  Factory,
  FileSpreadsheet,
  History,
  LayoutDashboard,
  PackageCheck,
  QrCode,
  Search,
  Settings,
  ShieldCheck,
  ShoppingCart,
  Sparkles,
  X,
} from 'lucide-react';
import type { ErpDestination } from '../types/erp';
import {
  ONBOARDING_PROFILE_META,
  buildTourSteps,
  nextStepIndex,
  prevStepIndex,
  type OnboardingIconKey,
  type OnboardingTourProfile,
} from '../lib/onboardingTour';

interface OnboardingTourModalProps {
  open: boolean;
  profile: OnboardingTourProfile;
  onJumpToDestination: (dest: ErpDestination) => void;
  onClose: () => void;
}

function renderOnboardingIcon(key: OnboardingIconKey): React.ReactNode {
  const cls = 'w-6 h-6';
  switch (key) {
    case 'DASHBOARD':
      return <LayoutDashboard className={cls} />;
    case 'SHIELD_LOCK':
      return <ShieldCheck className={cls} />;
    case 'STORE':
      return <Boxes className={cls} />;
    case 'PRODUCTION':
      return <Factory className={cls} />;
    case 'QUALITY_NDT':
      return <ShieldCheck className={cls} />;
    case 'ACCOUNTS':
      return <FileSpreadsheet className={cls} />;
    case 'PURCHASE':
      return <ShoppingCart className={cls} />;
    case 'PACKING_DISPATCH':
      return <PackageCheck className={cls} />;
    case 'QR_SCAN':
      return <QrCode className={cls} />;
    case 'SEARCH':
      return <Search className={cls} />;
    case 'BELL_ALERT':
      return <Bell className={cls} />;
    case 'SETTINGS_GEAR':
      return <Settings className={cls} />;
    case 'AI_ASSISTANT':
      return <Sparkles className={cls} />;
    case 'AUDIT_HISTORY':
      return <History className={cls} />;
  }
}

export const OnboardingTourModal: React.FC<OnboardingTourModalProps> = ({
  open,
  profile,
  onJumpToDestination,
  onClose,
}) => {
  const steps = useMemo(() => buildTourSteps(profile), [profile]);
  const [stepIdx, setStepIdx] = useState(0);

  useEffect(() => {
    if (open) setStepIdx(0);
  }, [open, profile]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      } else if (e.key === 'ArrowRight') {
        e.preventDefault();
        setStepIdx((prev) => nextStepIndex(prev, steps.length));
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        setStepIdx((prev) => prevStepIndex(prev));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, steps.length, onClose]);

  if (!open || steps.length === 0) return null;

  const meta = ONBOARDING_PROFILE_META[profile];
  const step = steps[Math.min(stepIdx, steps.length - 1)];
  const isFirst = stepIdx === 0;
  const isLast = stepIdx === steps.length - 1;

  return (
    <div
      className="fixed inset-0 z-[90] bg-slate-950/60 backdrop-blur-[1px] flex items-center justify-center p-4"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={`${meta.label} Onboarding Tour`}
        data-testid="onboarding-tour-modal"
        className="w-full max-w-lg rounded-xl bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] shadow-2xl overflow-hidden text-[var(--gvpl-text)]"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex items-center justify-between gap-3">
          <div className="min-w-0">
            <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">
              Role Tour: {meta.label}
            </div>
            <div className="text-xs text-[var(--gvpl-text-sec)]">
              Step {stepIdx + 1} of {steps.length} &middot; {meta.summary}
            </div>
          </div>
          <button
            type="button"
            aria-label="Skip onboarding tour"
            onClick={onClose}
            className="p-2 rounded-md hover:bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          <div className="flex items-start gap-3.5">
            <div className="w-12 h-12 rounded-xl bg-[var(--gvpl-accent)]/12 text-[var(--gvpl-accent)] flex items-center justify-center shrink-0">
              {renderOnboardingIcon(step.iconKey)}
            </div>
            <div className="min-w-0">
              <h2 className="text-base font-bold text-[var(--gvpl-text)]">{step.title}</h2>
              <p className="text-xs font-medium text-[var(--gvpl-accent)] mt-0.5">{step.shortcutHint}</p>
            </div>
          </div>

          <p className="text-sm leading-relaxed text-[var(--gvpl-text-sec)]">{step.description}</p>

          <button
            type="button"
            data-testid="onboarding-jump-btn"
            onClick={() => {
              onJumpToDestination(step.targetDestination);
              onClose();
            }}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)] text-xs font-semibold text-[var(--gvpl-text)] transition-colors"
          >
            <span>{step.actionLabel}</span>
            <ArrowRight className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
          </button>

          <div className="flex items-center gap-1.5 pt-1" aria-hidden="true">
            {steps.map((s, idx) => (
              <span
                key={s.id}
                className={`h-1.5 rounded-full transition-all ${
                  idx === stepIdx
                    ? 'flex-[2] bg-[var(--gvpl-accent)]'
                    : idx < stepIdx
                      ? 'flex-1 bg-[var(--gvpl-accent)]/45'
                      : 'flex-1 bg-[var(--gvpl-border)]'
                }`}
              />
            ))}
          </div>
        </div>

        <div className="px-4 py-3 border-t border-[var(--gvpl-border)] flex items-center justify-between gap-2">
          <button
            type="button"
            data-testid="onboarding-skip-btn"
            onClick={onClose}
            className="px-3 py-2 rounded-md text-xs font-semibold text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)] transition-colors"
          >
            Skip Tour
          </button>

          <div className="flex items-center gap-2">
            {!isFirst && (
              <button
                type="button"
                data-testid="onboarding-back-btn"
                onClick={() => setStepIdx((prev) => prevStepIndex(prev))}
                className="inline-flex items-center gap-1 px-3 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:bg-[var(--gvpl-bg)] transition-colors"
              >
                <ChevronLeft className="w-3.5 h-3.5" />
                Back
              </button>
            )}
            <button
              type="button"
              data-testid="onboarding-next-btn"
              onClick={() => {
                if (isLast) {
                  onClose();
                } else {
                  setStepIdx((prev) => nextStepIndex(prev, steps.length));
                }
              }}
              className="inline-flex items-center gap-1 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 transition-opacity"
            >
              {isLast ? 'Finish' : 'Next'}
              {!isLast && <ChevronRight className="w-3.5 h-3.5" />}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
