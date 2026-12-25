import React, { useState } from 'react';
import {
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  ExternalLink,
  Eye,
  EyeOff,
  HelpCircle,
  KeyRound,
  Loader2,
  ShieldCheck,
} from 'lucide-react';
import type { NexusClarifyRequest } from '../lib/nexusAgentTypes';
import { saveNexusVault, validateGithubTokenFormat } from '../lib/nexusAgentVault';
import { verifyGithubToken } from '../lib/nexusOnlineAndGithub';

export interface NexusClarifyCardProps {
  request: NexusClarifyRequest;
  userScope?: string;
  onSubmitted: (values: Record<string, string>, resumePrompt: string) => void;
}

export const NexusClarifyCard: React.FC<NexusClarifyCardProps> = ({
  request,
  userScope,
  onSubmitted,
}) => {
  const [values, setValues] = useState<Record<string, string>>(() => {
    const init: Record<string, string> = {};
    request.fields.forEach((f) => {
      init[f.key] = f.defaultValue || (f.type === 'select' && f.options?.[0] ? f.options[0] : '');
    });
    return init;
  });
  const [revealed, setRevealed] = useState<Record<string, boolean>>({});
  const [showGuide, setShowGuide] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [verifiedNote, setVerifiedNote] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitting || done) return;
    setError(null);

    for (const f of request.fields) {
      const val = (values[f.key] || '').trim();
      if (f.required && !val) {
        setError(`Please provide: ${f.label}`);
        return;
      }
      if (f.key === 'githubToken' && val) {
        const check = validateGithubTokenFormat(val);
        if (!check.ok) {
          setError(check.reason || 'Invalid GitHub token format.');
          return;
        }
      }
    }

    setSubmitting(true);
    try {
      const tokenVal = (values.githubToken || '').trim();
      if (tokenVal) {
        const res = await verifyGithubToken(tokenVal);
        if (!res.ok) {
          setError(res.error || 'GitHub token verification failed.');
          setSubmitting(false);
          return;
        }
        saveNexusVault(
          { githubToken: tokenVal, githubUsername: res.login || '' },
          userScope
        );
        setVerifiedNote(`Connected as @${res.login} (saved locally on this device only).`);
      }

      if (request.storeKeyTarget === 'ROUTER_URL' && values.routerAdminUrl) {
        saveNexusVault({ routerAdminUrl: values.routerAdminUrl.trim() }, userScope);
      }

      let resumePrompt = request.resumePromptTemplate || '';
      if (tokenVal && request.id.startsWith('clarify_gh_') && !(values.repoUrl || '').trim()) {
        resumePrompt = '';
      } else if (resumePrompt) {
        Object.entries(values).forEach(([k, v]) => {
          const replacement = k.toLowerCase().includes('token') || k.toLowerCase().includes('password') ? '[SAVED_LOCALLY]' : v.trim();
          resumePrompt = resumePrompt.replace(new RegExp(`\\{\\{${k}\\}\\}`, 'g'), replacement);
        });
        resumePrompt = resumePrompt.trim();
      } else {
        const safePairs = request.fields
          .map((f) => {
            const v = (values[f.key] || '').trim();
            if (!v) return '';
            const displayVal = f.type === 'password' ? '[PROVIDED]' : v;
            return `${f.label}: ${displayVal}`;
          })
          .filter(Boolean)
          .join(', ');
        resumePrompt = `Proceed with ${request.title} (${safePairs})`;
      }

      setDone(true);
      onSubmitted(values, resumePrompt);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form
      onSubmit={(e) => void handleSubmit(e)}
      className="w-full rounded-xl border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-card)] p-3.5 text-xs space-y-3"
    >
      <div className="flex items-start justify-between gap-2">
        <div className="flex items-start gap-2">
          <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
            {request.storeKeyTarget === 'GITHUB_TOKEN' ? <KeyRound className="h-4 w-4" /> : <HelpCircle className="h-4 w-4" />}
          </div>
          <div>
            <div className="font-extrabold text-[var(--gvpl-text)]">{request.title}</div>
            <p className="mt-0.5 text-[11px] text-[var(--gvpl-text-sec)]">{request.rationale}</p>
          </div>
        </div>
        {done && (
          <span className="inline-flex items-center gap-1 rounded bg-emerald-600 px-2 py-0.5 text-[10px] font-bold text-white">
            <CheckCircle2 className="h-3 w-3" />
            Provided
          </span>
        )}
      </div>

      {request.guideSteps && request.guideSteps.length > 0 && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2.5 space-y-2">
          <button
            type="button"
            onClick={() => setShowGuide((v) => !v)}
            className="flex w-full items-center justify-between text-left text-[11px] font-bold text-[var(--gvpl-accent)]"
          >
            <span>{request.guideTitle || 'Step-by-Step Guide'}</span>
            {showGuide ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
          </button>
          {showGuide && (
            <div className="space-y-1.5">
              <ol className="list-decimal space-y-1 pl-4 text-[11px] text-[var(--gvpl-text-sec)]">
                {request.guideSteps.map((step, i) => (
                  <li key={i}>{step}</li>
                ))}
              </ol>
              {request.guideUrl && (
                <button
                  type="button"
                  onClick={() => {
                    if (window.gvplDesktop?.openExternal) {
                      window.gvplDesktop.openExternal(request.guideUrl!);
                    } else {
                      window.open(request.guideUrl, '_blank', 'noopener,noreferrer');
                    }
                  }}
                  className="inline-flex items-center gap-1.5 rounded-md border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] px-2.5 py-1 text-[11px] font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
                >
                  <ExternalLink className="h-3 w-3" />
                  Open Guide Page
                </button>
              )}
            </div>
          )}
        </div>
      )}

      <div className="space-y-2">
        {request.fields.map((field) => (
          <div key={field.key} className="space-y-1">
            <label className="block text-[11px] font-bold text-[var(--gvpl-text)]">
              {field.label} {field.required && <span className="text-rose-500">*</span>}
            </label>
            {field.type === 'select' && field.options ? (
              <select
                disabled={done}
                value={values[field.key] || ''}
                onChange={(e) => setValues((p) => ({ ...p, [field.key]: e.target.value }))}
                className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
              >
                {field.options.map((opt) => (
                  <option key={opt} value={opt}>
                    {opt}
                  </option>
                ))}
              </select>
            ) : (
              <div className="relative flex items-center">
                <input
                  disabled={done}
                  type={field.type === 'password' && !revealed[field.key] ? 'password' : 'text'}
                  value={values[field.key] || ''}
                  onChange={(e) => setValues((p) => ({ ...p, [field.key]: e.target.value }))}
                  placeholder={field.placeholder || ''}
                  className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 pr-9 text-xs text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
                />
                {field.type === 'password' && (
                  <button
                    type="button"
                    aria-label={revealed[field.key] ? 'Hide secret' : 'Show secret'}
                    onClick={() => setRevealed((p) => ({ ...p, [field.key]: !p[field.key] }))}
                    className="absolute right-2 rounded p-1 text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
                  >
                    {revealed[field.key] ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                  </button>
                )}
              </div>
            )}
            {field.helperText && (
              <p className="text-[10px] text-[var(--gvpl-text-meta)]">{field.helperText}</p>
            )}
          </div>
        ))}
      </div>

      {error && (
        <div className="rounded-lg bg-rose-500/15 px-2.5 py-1.5 text-[11px] font-semibold text-rose-700 dark:text-rose-300">
          {error}
        </div>
      )}
      {verifiedNote && (
        <div className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-500/15 px-2.5 py-1.5 text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
          <ShieldCheck className="h-3.5 w-3.5" />
          <span>{verifiedNote}</span>
        </div>
      )}

      {!done && (
        <div className="flex items-center justify-end gap-2">
          <button
            type="submit"
            disabled={submitting}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-[11px] font-bold text-white hover:opacity-95 disabled:opacity-50"
          >
            {submitting ? (
              <>
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                Verifying...
              </>
            ) : (
              <>
                <CheckCircle2 className="h-3.5 w-3.5" />
                Save &amp; Continue
              </>
            )}
          </button>
        </div>
      )}
    </form>
  );
};
