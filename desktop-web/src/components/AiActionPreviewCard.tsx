import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  CheckCircle2,
  Edit3,
  Loader2,
  Lock,
  Play,
  ShieldAlert,
} from 'lucide-react';
import type { AgentAction } from '../lib/geminiAi';
import {
  canExecuteAgentAction,
  executeConfirmedAgentAction,
  isWriteActionType,
  moduleDisplayName,
  type ActionExecutionOutcome,
  type AiActionContextBridge,
} from '../lib/aiActionExecutor';
import type { ErpDestination } from '../types/erp';

function humanizeFieldKey(key: string): string {
  return key
    .replace(/([a-z])([A-Z])/g, '$1 $2')
    .replace(/[_-]+/g, ' ')
    .replace(/^\w/, (c) => c.toUpperCase());
}

export interface AiActionPreviewCardProps {
  action: AgentAction;
  bridge: AiActionContextBridge;
  onJumpToDestination?: (dest: ErpDestination, subSection?: string) => void;
}

export const AiActionPreviewCard: React.FC<AiActionPreviewCardProps> = ({
  action,
  bridge,
  onJumpToDestination,
}) => {
  const initialPayload = useMemo(() => {
    const out: Record<string, string> = {};
    const raw = action.payload || {};
    Object.entries(raw).forEach(([k, v]) => {
      if (v !== undefined && v !== null) {
        out[k] = typeof v === 'object' ? JSON.stringify(v) : String(v);
      }
    });
    if (
      (action.type === 'LOG_QC_INSPECTION' || action.type === 'LOG_HYDRO_TEST') &&
      !out.inspectorName &&
      bridge.activeUserName
    ) {
      out.inspectorName = bridge.activeUserName;
    }
    if (Object.keys(out).length === 0 && isWriteActionType(action.type)) {
      out.remark = 'Confirmed via GVPL Dost AI';
    }
    return out;
  }, [action, bridge.activeUserName]);

  const [fields, setFields] = useState<Record<string, string>>(initialPayload);
  const [editing, setEditing] = useState(false);
  const [executing, setExecuting] = useState(false);
  const [outcome, setOutcome] = useState<ActionExecutionOutcome | null>(null);

  const isMutating = isWriteActionType(action.type);
  const perm = canExecuteAgentAction(action.type, bridge);
  const blockedByReadOnly = isMutating && !perm.allowed;
  const moduleBadgeLabel = perm.moduleKey ? moduleDisplayName(perm.moduleKey) : null;

  if (!isMutating) {
    return (
      <button
        type="button"
        onClick={async () => {
          setExecuting(true);
          const res = await executeConfirmedAgentAction(action, fields, bridge);
          setOutcome(res);
          setExecuting(false);
        }}
        className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-2.5 py-1.5 text-[11px] font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
      >
        <Play className="h-3 w-3 shrink-0" />
        <span>{action.label}</span>
        <ArrowRight className="h-3 w-3 shrink-0" />
      </button>
    );
  }

  const fieldEntries = Object.entries(fields);

  const handleConfirm = async () => {
    if (executing || outcome?.ok || blockedByReadOnly) return;
    setExecuting(true);
    const typedPayload: Record<string, unknown> = {};
    Object.entries(fields).forEach(([k, val]) => {
      const trimmed = val.trim();
      if (/^(qty|rate|minStockQty|stockQty|price|weightKg|gstPercent|creditDays|acceptedQty|rejectedQty|shortQty|challanQty|inspectedQty|shellPressureBar|seatPressureBar|pneumaticPressureBar|holdTimeSec|downtimeMinutes|netAmount|expectedValue|overtimeHours|amount)$/i.test(k)) {
        const n = Number(trimmed);
        typedPayload[k] = Number.isFinite(n) ? n : trimmed;
      } else {
        typedPayload[k] = trimmed;
      }
    });
    const res = await executeConfirmedAgentAction(action, typedPayload, bridge);
    setOutcome(res);
    setExecuting(false);
    if (res.ok) {
      setEditing(false);
      bridge.notify(res.message, 'success');
    } else {
      bridge.notify(res.message, 'error');
    }
  };

  return (
    <div
      className={`w-full rounded-xl border p-3 text-xs space-y-2 transition-colors ${
        outcome?.ok
          ? 'border-emerald-300 bg-emerald-50/70 dark:border-emerald-800 dark:bg-emerald-950/30'
          : blockedByReadOnly
            ? 'border-amber-300 bg-amber-50/70 dark:border-amber-800 dark:bg-amber-950/30'
            : 'border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-card)]'
      }`}
    >
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0 space-y-0.5">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="rounded bg-[var(--gvpl-accent-soft)] px-1.5 py-0.5 font-mono text-[9px] font-extrabold uppercase text-[var(--gvpl-accent)]">
              {action.type.replace(/_/g, ' ')}
            </span>
            {moduleBadgeLabel && (
              <span
                className={`rounded px-1.5 py-0.5 font-mono text-[9px] font-bold uppercase ${
                  blockedByReadOnly
                    ? 'bg-amber-500/20 text-amber-800 dark:text-amber-200'
                    : 'bg-sky-500/15 text-sky-700 dark:text-sky-300'
                }`}
              >
                {moduleBadgeLabel}
              </span>
            )}
            {outcome?.ok && (
              <span className="inline-flex items-center gap-1 rounded bg-emerald-600 px-1.5 py-0.5 text-[9px] font-bold text-white">
                <CheckCircle2 className="h-2.5 w-2.5" />
                SAVED {outcome.docNo ? `(${outcome.docNo})` : ''}
              </span>
            )}
          </div>
          <div className="font-bold text-[var(--gvpl-text)]">{action.label}</div>
        </div>

        {!outcome?.ok && !blockedByReadOnly && fieldEntries.length > 0 && (
          <button
            type="button"
            onClick={() => setEditing((v) => !v)}
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
          >
            <Edit3 className="h-3 w-3" />
            {editing ? 'Done' : 'Edit Fields'}
          </button>
        )}
      </div>

      {fieldEntries.length > 0 && (
        <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-2">
          {fieldEntries.map(([key, val]) => (
            <div key={key} className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5">
              <div className="text-[10px] font-semibold uppercase tracking-wide text-[var(--gvpl-text-meta)]">
                {humanizeFieldKey(key)}
              </div>
              {editing && !outcome?.ok ? (
                <input
                  type="text"
                  value={val}
                  onChange={(e) => setFields((prev) => ({ ...prev, [key]: e.target.value }))}
                  className="mt-0.5 w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[11px] font-medium text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
                />
              ) : (
                <div className="truncate text-[11px] font-semibold text-[var(--gvpl-text)]">
                  {val || '-'}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {blockedByReadOnly && (
        <div className="flex items-center gap-1.5 rounded-lg bg-amber-500/15 px-2.5 py-1.5 text-[11px] font-semibold text-amber-800 dark:text-amber-200">
          <Lock className="h-3.5 w-3.5 shrink-0" />
          <span>{perm.reason || 'Read-Only User: Ask GVPL Admin for Write permission before saving records.'}</span>
        </div>
      )}

      {outcome && !outcome.ok && (
        <div className="flex items-start gap-1.5 rounded-lg bg-rose-500/15 px-2.5 py-1.5 text-[11px] font-semibold text-rose-700 dark:text-rose-200">
          <ShieldAlert className="h-3.5 w-3.5 shrink-0 mt-0.5" />
          <span>{outcome.message}</span>
        </div>
      )}

      <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
        {!outcome?.ok ? (
          <button
            type="button"
            disabled={executing || blockedByReadOnly}
            onClick={() => void handleConfirm()}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3 py-1.5 text-[11px] font-bold text-white hover:opacity-95 disabled:opacity-45"
          >
            {executing ? (
              <>
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                Saving to ERP...
              </>
            ) : (
              <>
                <CheckCircle2 className="h-3.5 w-3.5" />
                Confirm &amp; Save to ERP
              </>
            )}
          </button>
        ) : (
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
              {outcome.message}
            </span>
            {outcome.jumpDestination && (
              <button
                type="button"
                onClick={() => {
                  const dest = outcome.jumpDestination!;
                  if (onJumpToDestination) {
                    onJumpToDestination(dest, outcome.jumpSubSection);
                  } else {
                    bridge.setDestination(dest);
                    if (dest === 'ITEM_MASTER' && outcome.jumpSubSection) bridge.setItemSubSection(outcome.jumpSubSection as never);
                    if (dest === 'PURCHASE' && outcome.jumpSubSection) bridge.setPurchaseSubSection(outcome.jumpSubSection as never);
                    if (dest === 'STORE' && outcome.jumpSubSection) bridge.setStoreSubSection(outcome.jumpSubSection as never);
                    if (dest === 'PRODUCTION' && outcome.jumpSubSection) bridge.setProductionSubSection(outcome.jumpSubSection as never);
                    if (dest === 'QUALITY_NDT' && outcome.jumpSubSection && bridge.setQualitySubSection) {
                      bridge.setQualitySubSection(outcome.jumpSubSection as never);
                    }
                    if (dest === 'SALES' && outcome.jumpSubSection) bridge.setSalesSubSection(outcome.jumpSubSection as never);
                  }
                }}
                className="inline-flex items-center gap-1 rounded-md border border-emerald-500/40 bg-emerald-500/10 px-2.5 py-1 text-[10px] font-bold text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/20"
              >
                {outcome.ctaLabel || 'Open Record'} <ArrowRight className="h-3 w-3" />
              </button>
            )}
          </div>
        )}

        {!outcome?.ok && !blockedByReadOnly && (
          <span className="inline-flex items-center gap-1 text-[10px] text-[var(--gvpl-text-meta)]">
            <AlertTriangle className="h-3 w-3" />
            1-click preview before cloud save
          </span>
        )}
      </div>
    </div>
  );
};
