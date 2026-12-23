import React, { useState } from 'react';
import { Lock, LogOut, ShieldCheck, X } from 'lucide-react';
import { GVPL_LOGO_ICON_DATA_URI } from '../lib/gvplPrintBrand';
import { hashPinWeb, isValidPinDigits } from '../lib/appSettingsEngine';

interface AppLockPinGateWebProps {
  expectedPinHash: string;
  onUnlocked: () => void;
  onEmergencySignOut: () => void;
}

export const AppLockPinGateWeb: React.FC<AppLockPinGateWebProps> = ({
  expectedPinHash,
  onUnlocked,
  onEmergencySignOut,
}) => {
  const [entered, setEntered] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);

  const pushDigit = async (digit: string) => {
    if (checking || entered.length >= 4) return;
    const next = entered + digit;
    setEntered(next);
    setErrorMsg(null);
    if (next.length === 4) {
      setChecking(true);
      const hashed = await hashPinWeb(next);
      setChecking(false);
      if (hashed === expectedPinHash) {
        onUnlocked();
      } else {
        setErrorMsg('Incorrect 4-digit PIN. Try again.');
        setEntered('');
      }
    }
  };

  const rows = [
    ['1', '2', '3'],
    ['4', '5', '6'],
    ['7', '8', '9'],
    ['CLR', '0', 'DEL'],
  ];

  return (
    <div
      className="fixed inset-0 z-[100] flex items-center justify-center bg-[var(--gvpl-bg)] p-6"
      role="dialog"
      aria-modal="true"
      aria-label="GVPL Nexus ERP App Lock"
    >
      <div className="w-full max-w-sm rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-6 shadow-lg space-y-5 text-center">
        <div className="mx-auto w-14 h-14 rounded-xl border border-[var(--gvpl-accent-border)] bg-[var(--gvpl-accent-soft)] flex items-center justify-center p-2">
          <img src={GVPL_LOGO_ICON_DATA_URI} alt="GVPL Logo" className="w-full h-full object-contain" />
        </div>
        <div className="space-y-1">
          <h2 className="text-lg font-bold text-[var(--gvpl-text)] flex items-center justify-center gap-2">
            <Lock className="w-4 h-4 text-[var(--gvpl-accent)]" />
            GVPL Nexus ERP Locked
          </h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">Enter your 4-digit security PIN to unlock</p>
        </div>

        <div className="flex items-center justify-center gap-4 py-1" aria-label={`Entered ${entered.length} of 4 digits`}>
          {[0, 1, 2, 3].map((idx) => (
            <span
              key={idx}
              className={`w-4 h-4 rounded-full transition-colors ${
                idx < entered.length ? 'bg-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]'
              }`}
            />
          ))}
        </div>

        {errorMsg && <div className="text-xs font-medium text-rose-600 dark:text-rose-400">{errorMsg}</div>}

        <div className="space-y-2.5">
          {rows.map((row, ri) => (
            <div key={ri} className="grid grid-cols-3 gap-2.5">
              {row.map((key) => (
                <button
                  key={key}
                  type="button"
                  disabled={checking}
                  onClick={() => {
                    if (key === 'CLR') {
                      setEntered('');
                      setErrorMsg(null);
                    } else if (key === 'DEL') {
                      setEntered((prev) => prev.slice(0, -1));
                      setErrorMsg(null);
                    } else {
                      void pushDigit(key);
                    }
                  }}
                  className={`min-h-[52px] rounded-lg border text-sm font-bold transition-colors ${
                    key === 'CLR'
                      ? 'bg-[var(--gvpl-header)] border-[var(--gvpl-border)] text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/40'
                      : key === 'DEL'
                      ? 'bg-[var(--gvpl-header)] border-[var(--gvpl-border)] text-[var(--gvpl-text)] hover:opacity-90'
                      : 'bg-[var(--gvpl-bg)] border-[var(--gvpl-border)] text-[var(--gvpl-text)] text-base hover:border-[var(--gvpl-accent)]'
                  }`}
                >
                  {key}
                </button>
              ))}
            </div>
          ))}
        </div>

        <button
          type="button"
          onClick={onEmergencySignOut}
          className="inline-flex items-center justify-center gap-1.5 text-xs font-medium text-[var(--gvpl-text-meta)] hover:text-rose-600 dark:hover:text-rose-400 pt-1"
        >
          <LogOut className="w-3.5 h-3.5" />
          Forgot PIN? Sign out
        </button>
      </div>
    </div>
  );
};

interface VerifyPinModalWebProps {
  open: boolean;
  title: string;
  description: string;
  expectedPinHash: string;
  confirmLabel?: string;
  onCancel: () => void;
  onVerified: () => void;
}

export const VerifyPinModalWeb: React.FC<VerifyPinModalWebProps> = ({
  open,
  title,
  description,
  expectedPinHash,
  confirmLabel = 'Verify',
  onCancel,
  onVerified,
}) => {
  const [pin, setPin] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);

  if (!open) return null;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValidPinDigits(pin)) {
      setErr('Enter your 4-digit security PIN.');
      return;
    }
    setChecking(true);
    const hashed = await hashPinWeb(pin);
    setChecking(false);
    if (hashed !== expectedPinHash) {
      setErr('Incorrect PIN. Try again.');
      setPin('');
      return;
    }
    setPin('');
    setErr(null);
    onVerified();
  };

  return (
    <div
      className="fixed inset-0 z-[110] flex items-center justify-center bg-slate-900/55 p-4"
      role="dialog"
      aria-modal="true"
      aria-label={title}
    >
      <form
        onSubmit={(e) => void submit(e)}
        className="w-full max-w-sm rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 shadow-xl space-y-4"
      >
        <div className="flex items-start justify-between gap-2">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">{title}</h3>
          </div>
          <button
            type="button"
            aria-label="Close PIN verification"
            onClick={() => {
              setPin('');
              setErr(null);
              onCancel();
            }}
            className="p-1 rounded hover:bg-[var(--gvpl-header)] text-[var(--gvpl-text-meta)]"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
        <p className="text-xs text-[var(--gvpl-text-sec)] leading-relaxed">{description}</p>
        <div className="space-y-1">
          <label htmlFor="gvpl-verify-pin-input" className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
            Current 4-Digit PIN
          </label>
          <input
            id="gvpl-verify-pin-input"
            type="password"
            inputMode="numeric"
            autoComplete="off"
            autoFocus
            maxLength={4}
            value={pin}
            onChange={(e) => {
              const digits = e.target.value.replace(/\D/g, '').slice(0, 4);
              setPin(digits);
              setErr(null);
            }}
            placeholder="****"
            className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-sm font-mono tracking-[0.4em] text-center text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
          />
        </div>
        {err && <div className="text-xs font-medium text-rose-600 dark:text-rose-400">{err}</div>}
        <div className="flex justify-end gap-2 pt-1">
          <button
            type="button"
            onClick={() => {
              setPin('');
              setErr(null);
              onCancel();
            }}
            className="min-h-[40px] px-3.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={checking || pin.length !== 4}
            className="min-h-[40px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold disabled:opacity-45"
          >
            {checking ? 'Checking...' : confirmLabel}
          </button>
        </div>
      </form>
    </div>
  );
};
