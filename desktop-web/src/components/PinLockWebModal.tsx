import React, { useEffect, useState } from 'react';
import { Lock, LogOut, ShieldAlert, ShieldCheck, X } from 'lucide-react';
import { GVPL_LOGO_ICON_DATA_URI } from '../lib/gvplPrintBrand';
import {
  PIN_LOCKOUT_FREE_ATTEMPTS,
  formatLockoutRemaining,
  getPinLockoutRemainingMs,
  isValidPinDigits,
  loadPinLockoutState,
  recordPinFailure,
  recordPinSuccess,
  savePinLockoutState,
  verifyPinHashWeb,
  type PinLockoutState,
} from '../lib/appSettingsEngine';

interface AppLockPinGateWebProps {
  expectedPinHash: string;
  onUnlocked: () => void;
  onEmergencySignOut: () => void;
  onReauthUnlock?: () => Promise<{ ok: boolean; error?: string }>;
}

export const AppLockPinGateWeb: React.FC<AppLockPinGateWebProps> = ({
  expectedPinHash,
  onUnlocked,
  onEmergencySignOut,
  onReauthUnlock,
}) => {
  const [entered, setEntered] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);
  const [reauthing, setReauthing] = useState(false);
  const [lockout, setLockout] = useState<PinLockoutState>(() => loadPinLockoutState());
  const [nowMs, setNowMs] = useState(() => Date.now());

  const remainingMs = getPinLockoutRemainingMs(lockout, nowMs);
  const isLockedOut = remainingMs > 0;

  useEffect(() => {
    if (!isLockedOut) return;
    const timer = window.setInterval(() => setNowMs(Date.now()), 500);
    return () => window.clearInterval(timer);
  }, [isLockedOut]);

  const submitPin = async (candidate: string) => {
    if (checking || isLockedOut) return;
    if (!isValidPinDigits(candidate)) {
      setErrorMsg('Enter your 4 to 6 digit security PIN.');
      return;
    }
    setChecking(true);
    setErrorMsg(null);
    const ok = await verifyPinHashWeb(candidate, expectedPinHash);
    setChecking(false);
    if (ok) {
      const cleared = recordPinSuccess();
      setLockout(cleared);
      savePinLockoutState(cleared);
      setEntered('');
      onUnlocked();
    } else {
      const nextLock = recordPinFailure(lockout, Date.now());
      setLockout(nextLock);
      savePinLockoutState(nextLock);
      setNowMs(Date.now());
      const rem = getPinLockoutRemainingMs(nextLock, Date.now());
      if (rem > 0) {
        setErrorMsg(`Too many wrong attempts. Locked for ${formatLockoutRemaining(rem)}.`);
      } else {
        const left = Math.max(0, PIN_LOCKOUT_FREE_ATTEMPTS - nextLock.failedAttempts);
        setErrorMsg(
          left > 0
            ? `Incorrect PIN. ${left} attempt${left === 1 ? '' : 's'} left before temporary lockout.`
            : 'Incorrect PIN. Try again.'
        );
      }
      setEntered('');
    }
  };

  const pushDigit = (digit: string) => {
    if (checking || isLockedOut || entered.length >= 6) return;
    const next = entered + digit;
    setEntered(next);
    setErrorMsg(null);
  };

  const handleGoogleReauth = async () => {
    if (!onReauthUnlock || reauthing) return;
    setReauthing(true);
    setErrorMsg(null);
    try {
      const res = await onReauthUnlock();
      if (res.ok) {
        const cleared = recordPinSuccess();
        setLockout(cleared);
        savePinLockoutState(cleared);
        setEntered('');
        onUnlocked();
      } else if (res.error) {
        setErrorMsg(res.error);
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Google re-authentication failed.');
    } finally {
      setReauthing(false);
    }
  };

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (checking || reauthing || isLockedOut) return;
      if (/^\d$/.test(e.key)) {
        e.preventDefault();
        setEntered((prev) => (prev.length < 6 ? prev + e.key : prev));
        setErrorMsg(null);
      } else if (e.key === 'Backspace') {
        e.preventDefault();
        setEntered((prev) => prev.slice(0, -1));
      } else if (e.key === 'Enter' && entered.length >= 4) {
        e.preventDefault();
        void submitPin(entered);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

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
      <div className="w-full max-w-sm rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-6 shadow-lg space-y-4 text-center">
        <div className="mx-auto w-14 h-14 rounded-xl border border-[var(--gvpl-accent-border)] bg-[var(--gvpl-accent-soft)] flex items-center justify-center p-2">
          <img src={GVPL_LOGO_ICON_DATA_URI} alt="GVPL Logo" className="w-full h-full object-contain" />
        </div>
        <div className="space-y-1">
          <h2 className="text-lg font-bold text-[var(--gvpl-text)] flex items-center justify-center gap-2">
            <Lock className="w-4 h-4 text-[var(--gvpl-accent)]" />
            GVPL Nexus ERP Locked
          </h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Enter your 4 to 6 digit security PIN and press Unlock
          </p>
        </div>

        <div
          className="flex items-center justify-center gap-3 py-1"
          aria-label={`Entered ${entered.length} digits`}
        >
          {[0, 1, 2, 3, 4, 5].map((idx) => (
            <span
              key={idx}
              className={`w-3.5 h-3.5 rounded-full transition-colors ${
                idx < entered.length
                  ? 'bg-[var(--gvpl-accent)]'
                  : idx < 4
                  ? 'bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]'
                  : 'bg-transparent border border-dashed border-[var(--gvpl-border)]'
              }`}
            />
          ))}
        </div>

        {isLockedOut && (
          <div
            role="alert"
            className="inline-flex items-center justify-center gap-1.5 rounded-md border border-rose-300 bg-rose-50 dark:border-rose-800 dark:bg-rose-950/50 px-3 py-2 text-xs font-semibold text-rose-700 dark:text-rose-300 w-full tabular-nums"
          >
            <ShieldAlert className="w-4 h-4 shrink-0" />
            <span>Locked due to failed attempts — retry in {formatLockoutRemaining(remainingMs)}</span>
          </div>
        )}

        {!isLockedOut && errorMsg && (
          <div role="alert" className="text-xs font-medium text-rose-600 dark:text-rose-400">
            {errorMsg}
          </div>
        )}

        <div className="space-y-2">
          {rows.map((row, ri) => (
            <div key={ri} className="grid grid-cols-3 gap-2">
              {row.map((key) => (
                <button
                  key={key}
                  type="button"
                  disabled={checking || reauthing || isLockedOut}
                  onClick={() => {
                    if (key === 'CLR') {
                      setEntered('');
                      setErrorMsg(null);
                    } else if (key === 'DEL') {
                      setEntered((prev) => prev.slice(0, -1));
                      setErrorMsg(null);
                    } else {
                      pushDigit(key);
                    }
                  }}
                  className={`min-h-[48px] rounded-lg border text-sm font-bold transition-colors disabled:opacity-45 ${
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
          disabled={checking || reauthing || isLockedOut || entered.length < 4}
          onClick={() => void submitPin(entered)}
          className="w-full min-h-[44px] rounded-lg bg-[var(--gvpl-accent)] text-white text-sm font-bold disabled:opacity-45 hover:opacity-95"
        >
          {checking ? 'Verifying PIN...' : 'Unlock'}
        </button>

        <div className="flex flex-col items-center gap-1.5 pt-1">
          {onReauthUnlock && (
            <button
              type="button"
              disabled={checking || reauthing}
              onClick={() => void handleGoogleReauth()}
              className="inline-flex items-center justify-center gap-1.5 min-h-[36px] text-xs font-semibold text-[var(--gvpl-accent)] hover:underline disabled:opacity-50"
            >
              <ShieldCheck className="w-3.5 h-3.5" />
              {reauthing ? 'Verifying Google account...' : 'Forgot PIN? Verify with Google'}
            </button>
          )}
          <button
            type="button"
            onClick={onEmergencySignOut}
            className="inline-flex items-center justify-center gap-1.5 text-xs font-medium text-[var(--gvpl-text-meta)] hover:text-rose-600 dark:hover:text-rose-400"
          >
            <LogOut className="w-3.5 h-3.5" />
            Sign out instead
          </button>
        </div>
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
  onReauthVerify?: () => Promise<{ ok: boolean; error?: string }>;
}

export const VerifyPinModalWeb: React.FC<VerifyPinModalWebProps> = ({
  open,
  title,
  description,
  expectedPinHash,
  confirmLabel = 'Verify',
  onCancel,
  onVerified,
  onReauthVerify,
}) => {
  const [pin, setPin] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);
  const [reauthing, setReauthing] = useState(false);
  const [lockout, setLockout] = useState<PinLockoutState>(() => loadPinLockoutState());
  const [nowMs, setNowMs] = useState(() => Date.now());

  const remainingMs = getPinLockoutRemainingMs(lockout, nowMs);
  const isLockedOut = remainingMs > 0;

  useEffect(() => {
    if (!open) return;
    setLockout(loadPinLockoutState());
    setNowMs(Date.now());
  }, [open]);

  useEffect(() => {
    if (!open || !isLockedOut) return;
    const timer = window.setInterval(() => setNowMs(Date.now()), 500);
    return () => window.clearInterval(timer);
  }, [open, isLockedOut]);

  if (!open) return null;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isLockedOut) return;
    if (!isValidPinDigits(pin)) {
      setErr('Enter your 4 to 6 digit security PIN.');
      return;
    }
    setChecking(true);
    const ok = await verifyPinHashWeb(pin, expectedPinHash);
    setChecking(false);
    if (!ok) {
      const nextLock = recordPinFailure(lockout, Date.now());
      setLockout(nextLock);
      savePinLockoutState(nextLock);
      setNowMs(Date.now());
      const rem = getPinLockoutRemainingMs(nextLock, Date.now());
      if (rem > 0) {
        setErr(`Too many failed attempts. Try again in ${formatLockoutRemaining(rem)}.`);
      } else {
        const left = Math.max(0, PIN_LOCKOUT_FREE_ATTEMPTS - nextLock.failedAttempts);
        setErr(
          left > 0
            ? `Incorrect PIN. ${left} attempt${left === 1 ? '' : 's'} left before lockout.`
            : 'Incorrect PIN. Try again.'
        );
      }
      setPin('');
      return;
    }
    const cleared = recordPinSuccess();
    setLockout(cleared);
    savePinLockoutState(cleared);
    setPin('');
    setErr(null);
    onVerified();
  };

  const handleReauth = async () => {
    if (!onReauthVerify || reauthing) return;
    setReauthing(true);
    setErr(null);
    try {
      const res = await onReauthVerify();
      if (res.ok) {
        const cleared = recordPinSuccess();
        setLockout(cleared);
        savePinLockoutState(cleared);
        setPin('');
        onVerified();
      } else if (res.error) {
        setErr(res.error);
      }
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Google re-authentication failed.');
    } finally {
      setReauthing(false);
    }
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
            Current Security PIN (4 to 6 digits)
          </label>
          <input
            id="gvpl-verify-pin-input"
            type="password"
            inputMode="numeric"
            autoComplete="off"
            autoFocus
            disabled={isLockedOut || reauthing}
            maxLength={6}
            value={pin}
            onChange={(e) => {
              const digits = e.target.value.replace(/\D/g, '').slice(0, 6);
              setPin(digits);
              setErr(null);
            }}
            placeholder="******"
            className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-sm font-mono tracking-[0.4em] text-center text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none disabled:opacity-50"
          />
        </div>
        {isLockedOut && (
          <div
            role="alert"
            className="inline-flex items-center gap-1.5 w-full rounded border border-rose-300 bg-rose-50 dark:border-rose-800 dark:bg-rose-950/40 px-2.5 py-2 text-xs font-semibold text-rose-700 dark:text-rose-300 tabular-nums"
          >
            <ShieldAlert className="w-3.5 h-3.5 shrink-0" />
            <span>Locked — retry in {formatLockoutRemaining(remainingMs)}</span>
          </div>
        )}
        {!isLockedOut && err && <div role="alert" className="text-xs font-medium text-rose-600 dark:text-rose-400">{err}</div>}
        <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
          {onReauthVerify ? (
            <button
              type="button"
              disabled={checking || reauthing}
              onClick={() => void handleReauth()}
              className="text-xs font-semibold text-[var(--gvpl-accent)] hover:underline disabled:opacity-50"
            >
              {reauthing ? 'Verifying...' : 'Confirm with Google'}
            </button>
          ) : (
            <span />
          )}
          <div className="flex gap-2">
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
              disabled={checking || reauthing || isLockedOut || pin.length < 4}
              className="min-h-[40px] px-4 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold disabled:opacity-45"
            >
              {checking ? 'Checking...' : confirmLabel}
            </button>
          </div>
        </div>
      </form>
    </div>
  );
};

