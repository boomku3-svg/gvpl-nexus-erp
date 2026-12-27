import React, { useMemo, useState } from 'react';
import { AlertTriangle, CheckCircle2, ClipboardList, History, Play, Printer, Save, Send } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { formatDmy } from '../lib/enterpriseEngines';
import {
  checkMrpExceptions,
  executeBackwardMrpRun,
  isMrpRunBomDoc,
  loadMrpDemandLines,
  parseMrpRunFromBomRecord,
  type MrpDemandLine,
  type MrpExceptionItem,
  type MrpRunSnapshot,
} from '../lib/mrpAndBomTreeEngine';
import { printMrpActionPlanDossier } from '../lib/enterprisePrintDossiers';
import { PrHistoryIntelligenceModal } from './PrHistoryIntelligenceModal';

export const EnterpriseMrpRunPanel: React.FC = () => {
  const {
    bomDefinitions,
    allSalesDocs,
    items,
    allPurchaseDocs,
    allStoreTxns,
    companyInfo,
    financialYear,
    isAdmin,
    canWriteModule,
    saveMrpRun,
    releaseMrpRun,
    notify,
  } = useErp();

  const canWriteProd = canWriteModule('Production');
  const savedRuns = useMemo(
    () =>
      bomDefinitions
        .filter(isMrpRunBomDoc)
        .map(parseMrpRunFromBomRecord)
        .filter((r): r is MrpRunSnapshot => r !== null),
    [bomDefinitions]
  );

  const [selectedRunId, setSelectedRunId] = useState<string>('');
  const [unitName, setUnitName] = useState('Unit-1');
  const [cutOffDate, setCutOffDate] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 30);
    return formatDmy(d);
  });
  const [demandLines, setDemandLines] = useState<MrpDemandLine[]>([]);
  const [exceptions, setExceptions] = useState<MrpExceptionItem[]>([]);
  const [exceptionsChecked, setExceptionsChecked] = useState(false);
  const [adminOverrideChecked, setAdminOverrideChecked] = useState(false);
  const [adminOverrideReason, setAdminOverrideReason] = useState('');
  const [historyItemName, setHistoryItemName] = useState<string | null>(null);
  const [activeRun, setActiveRun] = useState<MrpRunSnapshot | null>(null);
  const [segTab, setSegTab] = useState<'PO' | 'MFG'>('PO');
  const [busy, setBusy] = useState(false);

  const blockingErrorsCount = useMemo(
    () => exceptions.filter((e) => e.severity === 'ERROR').length,
    [exceptions]
  );
  const warningNotesCount = useMemo(
    () => exceptions.filter((e) => e.severity !== 'ERROR').length,
    [exceptions]
  );
  const overridePermitted =
    blockingErrorsCount === 0 || (isAdmin && adminOverrideChecked && adminOverrideReason.trim().length > 0);

  const nextMrpNo = useMemo(
    () =>
      nextFyScopedDocNo(
        'MRP',
        financialYear,
        bomDefinitions.filter(isMrpRunBomDoc).map((b) => b.drawingNo),
        3
      ),
    [financialYear, bomDefinitions]
  );

  const displayedRun = useMemo(() => {
    if (selectedRunId) {
      const foundDoc = bomDefinitions.find((b) => b.id === selectedRunId && isMrpRunBomDoc(b));
      const parsed = foundDoc ? parseMrpRunFromBomRecord(foundDoc) : null;
      if (parsed) return parsed;
    }
    return activeRun;
  }, [selectedRunId, bomDefinitions, activeRun]);

  const handleLoadDemand = () => {
    const loaded = loadMrpDemandLines(allSalesDocs, cutOffDate);
    setSelectedRunId('');
    setActiveRun(null);
    setDemandLines(loaded);
    setExceptions([]);
    setExceptionsChecked(false);
    setAdminOverrideChecked(false);
    setAdminOverrideReason('');
    if (loaded.length === 0) {
      notify('No approved/pending Sales Orders found within selected cut-off date.', 'info');
    } else {
      notify(`Loaded ${loaded.length} Sales Order demand line(s).`, 'success');
    }
  };

  const handleCheckExceptions = () => {
    const found = checkMrpExceptions(demandLines, items, bomDefinitions);
    setExceptions(found);
    setExceptionsChecked(true);
    const errs = found.filter((e) => e.severity === 'ERROR').length;
    if (errs > 0) {
      notify(`Found ${errs} blocking BOM/Item/Routing error(s). Resolve or use Admin Override.`, 'error');
    } else {
      notify(`Exception check passed with ${found.length} advisory warning(s).`, 'success');
    }
  };

  const handleRunBackwardMrp = () => {
    const selected = demandLines.filter((d) => d.selected);
    if (selected.length === 0) {
      notify('Load and select at least one SO demand line first.', 'error');
      return;
    }
    const found = exceptionsChecked ? exceptions : checkMrpExceptions(demandLines, items, bomDefinitions);
    if (!exceptionsChecked) {
      setExceptions(found);
      setExceptionsChecked(true);
    }
    const hasBlocking = found.some((e) => e.severity === 'ERROR');
    if (hasBlocking && !(isAdmin && adminOverrideChecked && adminOverrideReason.trim().length > 0)) {
      notify(
        isAdmin
          ? 'Blocking BOM/Item errors found. Check Admin Override and enter reason to proceed.'
          : 'Resolve blocking BOM/Item/Routing errors before executing MRP.',
        'error'
      );
      return;
    }
    const snap = executeBackwardMrpRun({
      mrpNo: nextMrpNo,
      unitName,
      runDate: formatDmy(new Date()),
      cutOffDate,
      demandLines,
      items,
      bomDefinitions,
      purchaseDocs: allPurchaseDocs,
      storeTxns: allStoreTxns,
    });
    const finalSnap: MrpRunSnapshot = {
      ...snap,
      adminOverrideReason: hasBlocking ? adminOverrideReason.trim() : '',
    };
    setSelectedRunId('');
    setActiveRun(finalSnap);
    notify(`Executed Backward MRP ${finalSnap.mrpNo}: ${finalSnap.plannedLines.length} planned line(s).`, 'success');
  };

  const handleSaveRun = async () => {
    if (!displayedRun || busy) return;
    setBusy(true);
    try {
      const id = await saveMrpRun(displayedRun, selectedRunId || undefined);
      setSelectedRunId(id);
    } finally {
      setBusy(false);
    }
  };

  const handleReleaseRun = async () => {
    if (!displayedRun || busy) return;
    setBusy(true);
    try {
      let runId = selectedRunId;
      if (!runId) {
        runId = await saveMrpRun(displayedRun);
        setSelectedRunId(runId);
      }
      await releaseMrpRun(displayedRun, runId || undefined);
    } finally {
      setBusy(false);
    }
  };

  const poLines = useMemo(
    () => (displayedRun ? displayedRun.plannedLines.filter((l) => l.segregation === 'PO') : []),
    [displayedRun]
  );
  const mfgLines = useMemo(
    () => (displayedRun ? displayedRun.plannedLines.filter((l) => l.segregation === 'MFG') : []),
    [displayedRun]
  );
  const visibleLines = segTab === 'PO' ? poLines : mfgLines;

  return (
    <div className="p-4 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-3 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
            <ClipboardList className="w-4 h-4 text-[var(--gvpl-accent)]" /> Order-Wise Backward MRP Run & Segregation
          </h3>
          <p className="text-[11px] text-[var(--gvpl-text-meta)]">
            4-Step Backward Scheduling from Sales Order Delivery Dates: Load Demand, Check BOM/Cycle Exceptions, Run MRP, and Release Indents &amp; PRCs.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Saved MRP Runs"
            value={selectedRunId}
            onChange={(e) => {
              setSelectedRunId(e.target.value);
              if (!e.target.value) setActiveRun(null);
            }}
            className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
          >
            <option value="">-- New MRP Run ({nextMrpNo}) --</option>
            {bomDefinitions.filter(isMrpRunBomDoc).map((b) => {
              const p = parseMrpRunFromBomRecord(b);
              return (
                <option key={b.id} value={b.id}>
                  {p ? `${p.mrpNo} (${p.approvalState} | ${p.plannedLines.length} lines)` : b.drawingNo}
                </option>
              );
            })}
          </select>
          {displayedRun && (
            <button
              type="button"
              onClick={() => printMrpActionPlanDossier(displayedRun, companyInfo)}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-semibold"
            >
              <Printer className="w-3.5 h-3.5 text-sky-600" /> Print Action Plan
            </button>
          )}
        </div>
      </div>

      {/* Step Controls Bar */}
      <div className="grid grid-cols-1 sm:grid-cols-6 gap-2 items-end p-2.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
        <div>
          <label className="block text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)]">Plant Unit</label>
          <select
            value={unitName}
            onChange={(e) => setUnitName(e.target.value)}
            className="w-full mt-1 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
          >
            <option value="Unit-1">Unit-1 (Main Valve Works)</option>
            <option value="Unit-2">Unit-2 (CNC &amp; Hydro Lab)</option>
          </select>
        </div>
        <div>
          <label className="block text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)]">Cut-Off Date (DD-MM-YYYY)</label>
          <input
            value={cutOffDate}
            onChange={(e) => setCutOffDate(e.target.value)}
            className="w-full mt-1 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono"
          />
        </div>
        <button
          type="button"
          onClick={handleLoadDemand}
          className="px-3 py-1.5 rounded bg-sky-600 text-white font-semibold hover:bg-sky-700"
        >
          1. Load Demand
        </button>
        <button
          type="button"
          onClick={handleCheckExceptions}
          disabled={demandLines.length === 0}
          className="px-3 py-1.5 rounded bg-amber-600 text-white font-semibold hover:bg-amber-700 disabled:opacity-50"
        >
          2. Check Exceptions
        </button>
        <button
          type="button"
          onClick={handleRunBackwardMrp}
          disabled={demandLines.length === 0 || (exceptionsChecked && !overridePermitted)}
          className="inline-flex items-center justify-center gap-1 px-3 py-1.5 rounded bg-indigo-600 text-white font-semibold hover:bg-indigo-700 disabled:opacity-50"
        >
          <Play className="w-3.5 h-3.5" /> 3. Run MRP
        </button>
        <div className="text-right font-mono text-[11px] text-[var(--gvpl-text-sec)]">
          Saved Runs: <strong>{savedRuns.length}</strong>
        </div>
      </div>

      {/* Step 1: Selectable SO Demand */}
      {demandLines.length > 0 && !selectedRunId && (
        <div className="space-y-1.5">
          <div className="font-bold">Step 1 — Customer SO Demand Lines ({demandLines.filter((d) => d.selected).length}/{demandLines.length} selected)</div>
          <div className="rounded border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] max-h-48 overflow-y-auto">
            {demandLines.map((dl, idx) => (
              <label key={`${dl.soId}_${idx}`} className="px-3 py-1.5 flex items-center justify-between gap-2 cursor-pointer hover:bg-[var(--gvpl-bg)]">
                <div className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={dl.selected}
                    onChange={(e) => {
                      const next = [...demandLines];
                      next[idx] = { ...dl, selected: e.target.checked };
                      setDemandLines(next);
                    }}
                  />
                  <span className="font-mono font-bold text-sky-700 dark:text-sky-300">{dl.soNo}</span>
                  <span className="font-semibold">{dl.itemName}</span>
                  {dl.isIbrOrder && <span className="px-1.5 py-0.5 rounded bg-indigo-500/15 text-indigo-700 text-[10px] font-bold">IBR</span>}
                </div>
                <span className="font-mono">
                  Qty: <strong>{dl.qty}</strong> | Due: {dl.deliveryDate}
                </span>
              </label>
            ))}
          </div>
        </div>
      )}

      {/* Step 2: Hard Exception Gate */}
      {exceptionsChecked && (
        <div className="space-y-2">
          {exceptions.length === 0 ? (
            <div className="flex items-center gap-2 px-3 py-2 rounded border border-emerald-400/50 bg-emerald-50 dark:bg-emerald-950/20 text-emerald-700 dark:text-emerald-300 font-semibold">
              <CheckCircle2 className="w-4 h-4" /> Step 2 Passed — All selected Sales Order items and multi-level BOMs verified cleanly.
            </div>
          ) : (
            <div
              className={`rounded border divide-y ${
                blockingErrorsCount > 0
                  ? 'border-rose-500/50 bg-rose-50 dark:bg-rose-950/25 divide-rose-200/40'
                  : 'border-amber-400/50 bg-amber-50 dark:bg-amber-950/20 divide-amber-200/50'
              }`}
            >
              <div className="px-3 py-1.5 flex flex-wrap items-center justify-between gap-2 font-bold">
                <span className={blockingErrorsCount > 0 ? 'text-rose-700 dark:text-rose-300' : 'text-amber-800 dark:text-amber-300'}>
                  Exception Gate Summary: {blockingErrorsCount} Blocking Error(s) | {warningNotesCount} Warning(s)
                </span>
                {blockingErrorsCount > 0 && !isAdmin && (
                  <span className="text-[11px] text-rose-700 dark:text-rose-300">
                    MRP execution blocked — Admin override or BOM fix required.
                  </span>
                )}
              </div>
              {exceptions.map((ex, i) => (
                <div key={`${ex.code}_${i}`} className="px-3 py-1.5 flex items-center gap-2">
                  <AlertTriangle className={`w-3.5 h-3.5 shrink-0 ${ex.severity === 'ERROR' ? 'text-rose-600' : 'text-amber-600'}`} />
                  <span className={`font-bold ${ex.severity === 'ERROR' ? 'text-rose-700 dark:text-rose-300' : 'text-amber-800 dark:text-amber-300'}`}>
                    [{ex.severity}] {ex.code}
                  </span>
                  <span className="font-mono">{ex.soNo}</span>
                  <span>{ex.message}</span>
                </div>
              ))}
              {blockingErrorsCount > 0 && isAdmin && (
                <div className="p-2.5 space-y-2 bg-[var(--gvpl-card)]">
                  <label className="inline-flex items-center gap-2 text-xs font-bold text-rose-700 dark:text-rose-300 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={adminOverrideChecked}
                      onChange={(e) => setAdminOverrideChecked(e.target.checked)}
                    />
                    Admin Override Custom Valve BOM/Routing
                  </label>
                  {adminOverrideChecked && (
                    <input
                      value={adminOverrideReason}
                      onChange={(e) => setAdminOverrideReason(e.target.value)}
                      placeholder="Mandatory Admin override justification (audited on MRP Run)..."
                      className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs"
                    />
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* Step 3 & 4: Planned Lines & Release */}
      {displayedRun && (
        <div className="space-y-2 pt-1">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => setSegTab('PO')}
                className={`px-3 py-1.5 rounded font-semibold ${
                  segTab === 'PO' ? 'bg-amber-600 text-white' : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]'
                }`}
              >
                Purchase Segregation (PO) ({poLines.length})
              </button>
              <button
                type="button"
                onClick={() => setSegTab('MFG')}
                className={`px-3 py-1.5 rounded font-semibold ${
                  segTab === 'MFG' ? 'bg-emerald-600 text-white' : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]'
                }`}
              >
                Manufacturing / Subcontract (MFG) ({mfgLines.length})
              </button>
              <span className="px-2 py-0.5 rounded bg-slate-200 dark:bg-slate-800 font-mono text-[10px] font-bold">
                {displayedRun.approvalState}
              </span>
            </div>

            {canWriteProd && (
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void handleSaveRun()}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-semibold hover:border-[var(--gvpl-accent)] disabled:opacity-50"
                >
                  <Save className="w-3.5 h-3.5" /> Save Run
                </button>
                <button
                  type="button"
                  disabled={busy || displayedRun.released}
                  onClick={() => void handleReleaseRun()}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-emerald-600 text-white font-semibold hover:bg-emerald-700 disabled:opacity-50"
                >
                  <Send className="w-3.5 h-3.5" /> {displayedRun.released ? 'Released' : '4. Release MRP (PR + PRC)'}
                </button>
              </div>
            )}
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead className="bg-[var(--gvpl-bg)] text-[10px] uppercase text-[var(--gvpl-text-meta)]">
                <tr>
                  <th className="p-2">SO Ref</th>
                  <th className="p-2">Item Name</th>
                  <th className="p-2">Mode</th>
                  <th className="p-2 text-right">Gross</th>
                  <th className="p-2 text-right">Free / Open PO</th>
                  <th className="p-2 text-right">Net Short</th>
                  <th className="p-2">Start -&gt; Due</th>
                  <th className="p-2">Released Doc</th>
                  <th className="p-2 text-center">POGN</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {visibleLines.map((ln) => (
                  <tr key={ln.id}>
                    <td className="p-2 font-mono">{ln.salesOrderRef || '-'}</td>
                    <td className="p-2 font-semibold">{ln.itemName}</td>
                    <td className="p-2">
                      <span className="px-1.5 py-0.5 rounded bg-slate-500/10 font-mono text-[10px] font-bold">
                        {ln.executionType}
                      </span>
                    </td>
                    <td className="p-2 text-right font-mono">{ln.grossReqQty} {ln.uom}</td>
                    <td className="p-2 text-right font-mono">{ln.freeStockQty} / {ln.openPoQty}</td>
                    <td className={`p-2 text-right font-mono font-bold ${ln.netShortageQty > 0 ? 'text-rose-600' : 'text-emerald-600'}`}>
                      {ln.netShortageQty}
                    </td>
                    <td className="p-2 font-mono text-[11px]">{ln.plannedStartDate} -&gt; {ln.requiredDate}</td>
                    <td className="p-2 font-mono font-bold text-sky-700 dark:text-sky-300">{ln.releasedDocNo || '-'}</td>
                    <td className="p-2 text-center">
                      <button
                        type="button"
                        onClick={() => setHistoryItemName(ln.itemName)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)] text-[10px] font-semibold"
                        title="PO & GRN History Intelligence"
                      >
                        <History className="w-3 h-3 text-sky-600" /> POGN
                      </button>
                    </td>
                  </tr>
                ))}
                {visibleLines.length === 0 && (
                  <tr>
                    <td colSpan={9} className="p-4 text-center text-[var(--gvpl-text-meta)]">
                      No {segTab} planned lines in this MRP run.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          {displayedRun.adminOverrideReason && (
            <div className="px-3 py-1.5 rounded border border-amber-500/40 bg-amber-500/10 text-[11px] text-amber-800 dark:text-amber-300 font-semibold">
              Admin BOM/Routing Override Audited: {displayedRun.adminOverrideReason}
            </div>
          )}
        </div>
      )}

      <PrHistoryIntelligenceModal
        open={Boolean(historyItemName)}
        onClose={() => setHistoryItemName(null)}
        itemName={historyItemName || ''}
        purchaseDocs={allPurchaseDocs}
        storeTxns={allStoreTxns}
      />
    </div>
  );
};
