import React, { useEffect, useMemo, useState } from 'react';
import { Hash, Info, Lock, RotateCcw, Save } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { StatusBadge } from './UiPrimitives';
import {
  VALVE_SERIAL_COUNTER_DOC_ID,
  clampPadLength,
  counterRecordToConfig,
  formatValveSerial,
  inferHighestSeqForPrefix,
  sanitizeSerialPrefix,
} from '../lib/valveSerialCounterEngine';

export const ValveSerialConfigPanel: React.FC = () => {
  const {
    systemCounters,
    allValveSerials,
    isAdmin,
    canWriteModule,
    canModifyModule,
    saveValveSerialCounterConfig,
    notify,
  } = useErp();

  const canManage = isAdmin || canWriteModule('Configuration') || canModifyModule('Configuration');

  const activeDoc = useMemo(
    () =>
      systemCounters.find((c) => c.id === VALVE_SERIAL_COUNTER_DOC_ID) ||
      systemCounters.find((c) => c.counterType === 'VALVE_SERIAL') ||
      null,
    [systemCounters]
  );

  const cloudCfg = useMemo(() => counterRecordToConfig(activeDoc), [activeDoc]);

  const [prefix, setPrefix] = useState(cloudCfg.prefix);
  const [padLength, setPadLength] = useState(cloudCfg.padLength);
  const [lastSeq, setLastSeq] = useState(cloudCfg.lastSeq);
  const [overrideReason, setOverrideReason] = useState('');
  const [dirty, setDirty] = useState(false);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (dirty) return;
    setPrefix(cloudCfg.prefix);
    setPadLength(cloudCfg.padLength);
    setLastSeq(cloudCfg.lastSeq);
  }, [cloudCfg, dirty]);

  const cleanPrefix = sanitizeSerialPrefix(prefix);
  const safePad = clampPadLength(padLength);
  const safeLastSeq = Math.max(0, Math.floor(Number(lastSeq) || 0));
  const highestExisting = useMemo(
    () => inferHighestSeqForPrefix(allValveSerials, cleanPrefix),
    [allValveSerials, cleanPrefix]
  );
  const nextPreview = formatValveSerial(cleanPrefix, safeLastSeq + 1, safePad);
  const sampleRange = `${formatValveSerial(cleanPrefix, safeLastSeq + 1, safePad)} .. ${formatValveSerial(
    cleanPrefix,
    safeLastSeq + 5,
    safePad
  )}`;

  const isLoweringOrChangingFormat =
    safeLastSeq < cloudCfg.lastSeq ||
    cleanPrefix !== cloudCfg.prefix ||
    safePad !== cloudCfg.padLength;

  const handleSave = async () => {
    if (!canManage || saving) return;
    if (isLoweringOrChangingFormat && overrideReason.trim().length < 5) {
      notify('Enter an audit reason (min 5 chars) when changing format or lowering sequence.', 'error');
      return;
    }
    setSaving(true);
    try {
      await saveValveSerialCounterConfig({
        prefix: cleanPrefix,
        padLength: safePad,
        lastSeq: safeLastSeq,
        overrideAuditReason: overrideReason.trim(),
      });
      setOverrideReason('');
      setDirty(false);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="bg-[var(--gvpl-surface)] rounded-xl border border-[var(--gvpl-border)] p-4 md:p-5 space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--gvpl-border)] pb-3">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-lg bg-blue-500/10 text-blue-700 dark:text-blue-300 flex items-center justify-center">
            <Hash className="w-5 h-5" />
          </div>
          <div>
            <div className="text-sm font-bold text-[var(--gvpl-text)]">Valve Serial Numbers</div>
            <div className="text-xs text-[var(--gvpl-muted)]">
              Atomic cloud counter (`system_counters/valve_serial`) for Sales Orders in AUTO mode
            </div>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <StatusBadge label={`NEXT: ${nextPreview}`} />
          {!canManage && (
            <span className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-amber-500/15 text-amber-700 dark:text-amber-300">
              <Lock className="w-3 h-3" /> Read-Only
            </span>
          )}
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <label className="block space-y-1">
          <span className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Serial Prefix (max 24 chars)</span>
          <input
            data-testid="valve_serial_prefix_input"
            disabled={!canManage}
            value={prefix}
            maxLength={24}
            onChange={(e) => {
              setPrefix(e.target.value.toUpperCase());
              setDirty(true);
            }}
            placeholder="G26"
            className="w-full px-3 py-2 text-sm font-mono rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
          />
        </label>
        <label className="block space-y-1">
          <span className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Numeric Pad Length (2 to 8)</span>
          <input
            data-testid="valve_serial_pad_input"
            disabled={!canManage}
            type="number"
            min={2}
            max={8}
            value={padLength}
            onChange={(e) => {
              setPadLength(Number(e.target.value));
              setDirty(true);
            }}
            className="w-full px-3 py-2 text-sm font-mono rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
          />
        </label>
        <label className="block space-y-1">
          <span className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Current Last Sequence #</span>
          <input
            data-testid="valve_serial_lastseq_input"
            disabled={!canManage}
            type="number"
            min={0}
            value={lastSeq}
            onChange={(e) => {
              setLastSeq(Number(e.target.value));
              setDirty(true);
            }}
            className="w-full px-3 py-2 text-sm font-mono rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
          />
        </label>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        <div className="rounded-lg border border-blue-200 dark:border-blue-800/60 bg-blue-50/70 dark:bg-blue-950/30 p-3">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-blue-700 dark:text-blue-300">Next Serial Preview</div>
          <div className="text-lg font-mono font-bold text-[var(--gvpl-text)] mt-0.5">{nextPreview}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)] mt-0.5">Batch of 5: {sampleRange}</div>
        </div>
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[var(--gvpl-muted)]">Highest Existing ({cleanPrefix})</div>
          <div className="text-lg font-mono font-bold text-[var(--gvpl-text)] mt-0.5">
            {highestExisting > 0 ? formatValveSerial(cleanPrefix, highestExisting, safePad) : 'None yet'}
          </div>
          {canManage && highestExisting > safeLastSeq && (
            <button
              type="button"
              onClick={() => {
                setLastSeq(highestExisting);
                setDirty(true);
              }}
              className="text-[11px] font-semibold text-blue-600 hover:underline mt-0.5"
            >
              Sync to #{highestExisting}
            </button>
          )}
        </div>
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[var(--gvpl-muted)]">Last Reserved Range</div>
          <div className="text-sm font-mono font-semibold text-[var(--gvpl-text)] mt-1">
            {cloudCfg.lastReservedRange || 'No reservations yet'}
          </div>
          <div className="text-[11px] text-[var(--gvpl-muted)] mt-0.5">
            Updated by: {cloudCfg.updatedByName || 'System default'}
          </div>
        </div>
      </div>

      {canManage && (
        <div className="space-y-3">
          <label className="block space-y-1">
            <span className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
              {isLoweringOrChangingFormat
                ? 'Override Audit Reason (Required when changing format or lowering sequence)'
                : 'Audit Reason (Optional)'}
            </span>
            <input
              data-testid="valve_serial_override_reason"
              value={overrideReason}
              onChange={(e) => setOverrideReason(e.target.value)}
              placeholder="e.g., New FY series G27 starting from 0001"
              className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
            />
          </label>

          <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
            <div className="flex items-center gap-1.5 text-xs text-[var(--gvpl-muted)]">
              <Info className="w-3.5 h-3.5 shrink-0" />
              <span>
                Only Sales Order lines in AUTO mode increment this atomic counter. CUSTOM and NONE lines leave it unchanged.
              </span>
            </div>
            <div className="flex items-center gap-2">
              {dirty && (
                <button
                  type="button"
                  onClick={() => {
                    setPrefix(cloudCfg.prefix);
                    setPadLength(cloudCfg.padLength);
                    setLastSeq(cloudCfg.lastSeq);
                    setOverrideReason('');
                    setDirty(false);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-lg border border-[var(--gvpl-border)] text-[var(--gvpl-text)] hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  <RotateCcw className="w-3.5 h-3.5" /> Reset
                </button>
              )}
              <button
                type="button"
                data-testid="valve_serial_save_btn"
                disabled={saving}
                onClick={() => void handleSave()}
                className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-lg bg-blue-600 text-white hover:bg-blue-700 disabled:opacity-60"
              >
                <Save className="w-3.5 h-3.5" /> {saving ? 'Saving...' : 'Save Serial Config'}
              </button>
            </div>
          </div>
        </div>
      )}

      {cloudCfg.overrideAuditReason && (
        <div className="text-[11px] text-[var(--gvpl-muted)] border-t border-[var(--gvpl-border)] pt-2">
          Last override note: <span className="font-medium text-[var(--gvpl-text)]">{cloudCfg.overrideAuditReason}</span>
        </div>
      )}
    </div>
  );
};
