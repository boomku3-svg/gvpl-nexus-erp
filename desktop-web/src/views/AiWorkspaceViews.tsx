import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Command,
  Cpu,
  Eye,
  EyeOff,
  FileText,
  GraduationCap,
  HelpCircle,
  History,
  KeyRound,
  Lock,
  Mic,
  MicOff,
  Pause,
  Play,
  RotateCcw,
  Send,
  ShieldCheck,
  Sliders,
  Sparkles,
  ThumbsDown,
  ThumbsUp,
  Volume2,
  VolumeX,
  Wrench,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  canApplyDiagnosticIssue,
  collectionToModuleKey,
  scanErpHealth,
} from '../lib/erpDiagnostics';
import {
  buildErpAgentContextSummary,
  callGeminiErpAgent,
  testGeminiConnection,
  type AgentAction,
  type ScreenCopilotLanguage,
} from '../lib/geminiAi';
import { LEGACY_FLAG_DESCRIPTIONS } from '../lib/legacyFlags';
import { GvplDostEmblem } from '../components/GvplDostEmblem';
import { AiActionPreviewCard } from '../components/AiActionPreviewCard';
import { AiCommandDrawer } from '../components/AiCommandDrawer';
import { TrainAiModal } from '../components/TrainAiModal';
import {
  AI_POWER_COMMANDS,
  type AiHumorLevel,
  type AiPersonaVibe,
  type AiPowerCommand,
} from '../data/aiKnowledgeCatalog';
import type { AiActionContextBridge } from '../lib/aiActionExecutor';
import {
  buildLocalErpRemark,
  detectRemarkVoiceIntent,
  type ErpRemarkDomain,
} from '../lib/aiLearningMemory';
import {
  AI_LANGUAGE_OPTIONS,
  TTS_SPEED_OPTIONS,
  isTtsSupported,
  isVoiceInputSupported,
  loadDostPrefs,
  pauseSpeaking,
  pushRecentPrompt,
  resolveSpeechLocale,
  resumeSpeaking,
  saveDostPrefs,
  speakText,
  startWebSpeechRecognition,
  stopSpeaking,
  subscribeDostPrefs,
  toggleFavoriteCommand,
  type DostUserPrefs,
} from '../lib/aiVoiceAndPrefs';
import {
  ERP_CONSTANTS,
  type AiKeyPreference,
  type DiagnosticIssue,
  type LegacyFeatureFlags,
} from '../types/erp';

interface ChatTurn {
  id: string;
  role: 'user' | 'assistant';
  text: string;
  questionAsked?: string;
  actions?: AgentAction[];
  followUps?: string[];
  modelUsed?: string;
  isFallbackOffline?: boolean;
  fallbackReason?: string;
  feedback?: 'UP' | 'DOWN';
  error?: boolean;
}

export const AutoFixDiagnosticsModal: React.FC<{ open: boolean; onClose: () => void }> = ({ open, onClose }) => {
  const {
    items,
    parties,
    configMasters,
    allPurchaseDocs,
    allStoreTxns,
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    allSalesDocs,
    allDispatchRecords,
    auditLogs,
    applyAutoFixBatch,
    undoLastAutoFix,
    lastAutoFixUndo,
    canWrite,
    isAdmin,
    canWriteModule,
  } = useErp();

  const issues = useMemo<DiagnosticIssue[]>(() => {
    if (!open) return [];
    return scanErpHealth({
      items,
      parties,
      configMasters,
      purchaseDocs: allPurchaseDocs,
      storeTxns: allStoreTxns,
      prcOrders: allPrcOrders,
      outsourceChallans: allOutsourceChallans,
      qcRecords: allQcRecords,
      salesDocs: allSalesDocs,
      dispatchRecords: allDispatchRecords,
    });
  }, [open, items, parties, configMasters, allPurchaseDocs, allStoreTxns, allPrcOrders, allOutsourceChallans, allQcRecords, allSalesDocs, allDispatchRecords]);

  const [activeTab, setActiveTab] = useState<'ISSUES' | 'HISTORY'>('ISSUES');
  const [severityFilter, setSeverityFilter] = useState<'ALL' | 'CRITICAL' | 'WARNING' | 'INFO'>('ALL');
  const [categoryFilter, setCategoryFilter] = useState<string>('ALL');
  const [selectedIds, setSelectedIds] = useState<Record<string, boolean>>({});
  const [applying, setApplying] = useState(false);

  const isPermitted = (issue: DiagnosticIssue) =>
    issue.autoFixable && issue.patches.length > 0 && canApplyDiagnosticIssue(issue, isAdmin, canWrite, canWriteModule);

  const fixableIssues = useMemo(
    () => issues.filter((i) => i.autoFixable && i.patches.length > 0),
    [issues]
  );
  const permittedFixableIssues = useMemo(
    () => fixableIssues.filter((i) => isPermitted(i)),
    [fixableIssues, isAdmin, canWrite, canWriteModule]
  );
  const categories = useMemo(
    () => ['ALL', ...Array.from(new Set(issues.map((i) => i.category)))],
    [issues]
  );
  const filteredIssues = useMemo(
    () =>
      issues.filter(
        (issue) =>
          (severityFilter === 'ALL' || issue.severity === severityFilter) &&
          (categoryFilter === 'ALL' || issue.category === categoryFilter)
      ),
    [issues, severityFilter, categoryFilter]
  );
  const autoFixHistory = useMemo(
    () => auditLogs.filter((l) => /auto-fix/i.test(l.module)).slice(0, 40),
    [auditLogs]
  );

  const isSelected = (id: string) => (id in selectedIds ? selectedIds[id] : true);
  const selectedPermitted = permittedFixableIssues.filter((i) => isSelected(i.id));

  const canUndoLast = Boolean(
    lastAutoFixUndo &&
      (isAdmin ||
        (canWrite &&
          lastAutoFixUndo.patches.every((p) => {
            const mod = collectionToModuleKey(p.collectionName);
            return mod !== null && canWriteModule(mod);
          })))
  );

  const requiredModuleLabel = (issue: DiagnosticIssue): string => {
    const mods = Array.from(
      new Set(
        issue.patches
          .map((p) => collectionToModuleKey(p.collectionName))
          .filter((m): m is string => Boolean(m))
      )
    );
    return mods.length > 0 ? mods.join(', ').toUpperCase() : 'MODULE';
  };

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4">
      <div className="flex max-h-[86vh] w-full max-w-3xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--gvpl-accent)] text-white">
              <Wrench className="h-5 w-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-[var(--gvpl-text)]">
                AI ERP Auto-Fix &amp; Data Health Scanner
              </h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                {issues.length} check(s) found · {fixableIssues.length} auto-fixable ({permittedFixableIssues.length} permitted)
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Auto-Fix Scanner"
            className="rounded-lg p-1.5 text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Summary Counters + Tabs */}
        <div className="space-y-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-3 text-xs">
          <div className="grid grid-cols-3 gap-3">
            <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 dark:border-rose-900/50 dark:bg-rose-950/30">
              <div className="text-[10px] font-semibold uppercase text-rose-700 dark:text-rose-300">Critical</div>
              <div className="font-mono text-lg font-bold text-rose-700 dark:text-rose-300">
                {issues.filter((i) => i.severity === 'CRITICAL').length}
              </div>
            </div>
            <div className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 dark:border-amber-900/50 dark:bg-amber-950/30">
              <div className="text-[10px] font-semibold uppercase text-amber-700 dark:text-amber-300">Warnings</div>
              <div className="font-mono text-lg font-bold text-amber-700 dark:text-amber-300">
                {issues.filter((i) => i.severity === 'WARNING').length}
              </div>
            </div>
            <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 dark:border-emerald-900/50 dark:bg-emerald-950/30">
              <div className="text-[10px] font-semibold uppercase text-emerald-700 dark:text-emerald-300">Auto-Fixable</div>
              <div className="font-mono text-lg font-bold text-emerald-700 dark:text-emerald-300">
                {permittedFixableIssues.length} / {fixableIssues.length}
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-0.5">
              <button
                type="button"
                onClick={() => setActiveTab('ISSUES')}
                className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-semibold transition-colors ${
                  activeTab === 'ISSUES'
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                <AlertTriangle className="h-3.5 w-3.5" />
                Issues ({issues.length})
              </button>
              <button
                type="button"
                onClick={() => setActiveTab('HISTORY')}
                className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-semibold transition-colors ${
                  activeTab === 'HISTORY'
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                <History className="h-3.5 w-3.5" />
                History ({autoFixHistory.length})
              </button>
            </div>

            {activeTab === 'ISSUES' && issues.length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5">
                {(['ALL', 'CRITICAL', 'WARNING', 'INFO'] as const).map((sev) => (
                  <button
                    key={sev}
                    type="button"
                    onClick={() => setSeverityFilter(sev)}
                    className={`rounded-md border px-2 py-1 text-[10px] font-bold uppercase transition-colors ${
                      severityFilter === sev
                        ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
                    }`}
                  >
                    {sev}
                  </button>
                ))}
                {categories.length > 2 && (
                  <select
                    aria-label="Filter issues by category"
                    value={categoryFilter}
                    onChange={(e) => setCategoryFilter(e.target.value)}
                    className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-semibold text-[var(--gvpl-text)]"
                  >
                    {categories.map((cat) => (
                      <option key={cat} value={cat}>
                        {cat === 'ALL' ? 'ALL CATEGORIES' : cat}
                      </option>
                    ))}
                  </select>
                )}
              </div>
            )}
          </div>
        </div>

        <div className="flex-1 space-y-2.5 overflow-y-auto p-5">
          {activeTab === 'HISTORY' ? (
            autoFixHistory.length === 0 ? (
              <div className="flex flex-col items-center justify-center gap-2 py-12 text-center">
                <History className="h-10 w-10 text-[var(--gvpl-text-meta)]" />
                <div className="text-sm font-bold text-[var(--gvpl-text)]">No Auto-Fix Audit History Yet</div>
                <p className="max-w-md text-xs text-[var(--gvpl-text-sec)]">
                  Applied repairs and undo rollbacks will be logged here with actor, timestamp, and affected documents.
                </p>
              </div>
            ) : (
              autoFixHistory.map((log) => (
                <div
                  key={log.id}
                  className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 text-xs space-y-1"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span
                        className={`rounded px-1.5 py-0.5 text-[10px] font-bold uppercase ${
                          /undo/i.test(log.docRef) || log.action === 'RESTORE'
                            ? 'bg-amber-500 text-white'
                            : 'bg-emerald-600 text-white'
                        }`}
                      >
                        {log.docRef || log.action}
                      </span>
                      <span className="font-semibold text-[var(--gvpl-text)]">{log.module}</span>
                    </div>
                    <span className="font-mono text-[10px] text-[var(--gvpl-text-meta)]">{log.logTime}</span>
                  </div>
                  <p className="text-[var(--gvpl-text-sec)]">{log.summary}</p>
                  {log.actorName && (
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">By {log.actorName}</div>
                  )}
                </div>
              ))
            )
          ) : issues.length === 0 ? (
            <div className="flex flex-col items-center justify-center gap-2 py-12 text-center">
              <CheckCircle2 className="h-10 w-10 text-emerald-500" />
              <div className="text-sm font-bold text-[var(--gvpl-text)]">All ERP Data Checks Passed</div>
              <p className="max-w-md text-xs text-[var(--gvpl-text-sec)]">
                Store ledger balances, PO receive/pending totals, PRC quantities, Outsource balances, duplicate doc checks, and master references are consistent.
              </p>
            </div>
          ) : filteredIssues.length === 0 ? (
            <div className="flex flex-col items-center justify-center gap-2 py-10 text-center">
              <CheckCircle2 className="h-8 w-8 text-[var(--gvpl-text-meta)]" />
              <div className="text-sm font-semibold text-[var(--gvpl-text)]">No issues match the selected filters</div>
            </div>
          ) : (
            filteredIssues.map((issue) => {
              const permitted = isPermitted(issue);
              const lockedByRbac = issue.autoFixable && issue.patches.length > 0 && !permitted;
              return (
                <div
                  key={issue.id}
                  className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 text-xs space-y-1.5"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2 flex-wrap">
                      {issue.autoFixable && issue.patches.length > 0 && (
                        <input
                          type="checkbox"
                          disabled={!permitted}
                          checked={permitted && isSelected(issue.id)}
                          onChange={(e) => setSelectedIds((p) => ({ ...p, [issue.id]: e.target.checked }))}
                          aria-label={`Select ${issue.title}`}
                        />
                      )}
                      <span
                        className={`rounded px-1.5 py-0.5 text-[10px] font-bold uppercase ${
                          issue.severity === 'CRITICAL'
                            ? 'bg-rose-600 text-white'
                            : issue.severity === 'WARNING'
                              ? 'bg-amber-500 text-white'
                              : 'bg-sky-600 text-white'
                        }`}
                      >
                        {issue.severity}
                      </span>
                      {lockedByRbac && (
                        <span className="inline-flex items-center gap-1 rounded border border-rose-300 bg-rose-50 px-1.5 py-0.5 text-[10px] font-bold uppercase text-rose-700 dark:border-rose-900/60 dark:bg-rose-950/40 dark:text-rose-300">
                          <Lock className="h-2.5 w-2.5" />
                          LOCKED · {requiredModuleLabel(issue)}
                        </span>
                      )}
                      <span className="font-bold text-[var(--gvpl-text)]">{issue.title}</span>
                    </div>
                    <span className="font-mono text-[10px] text-[var(--gvpl-text-meta)]">{issue.category}</span>
                  </div>
                  <p className="text-[var(--gvpl-text-sec)]">{issue.description}</p>
                  <div className="grid grid-cols-1 gap-2 pt-1 sm:grid-cols-2">
                    <div className="rounded border border-rose-200 bg-rose-50/70 px-2.5 py-1.5 font-mono text-[11px] text-rose-800 dark:border-rose-900/50 dark:bg-rose-950/30 dark:text-rose-200">
                      Before: {issue.beforeSummary}
                    </div>
                    <div className="rounded border border-emerald-200 bg-emerald-50/70 px-2.5 py-1.5 font-mono text-[11px] text-emerald-800 dark:border-emerald-900/50 dark:bg-emerald-950/30 dark:text-emerald-200">
                      After: {issue.afterSummary}
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3">
          <div className="flex items-center gap-2">
            {lastAutoFixUndo && (
              <button
                type="button"
                disabled={applying || !canUndoLast}
                title={canUndoLast ? 'Rollback last Auto-Fix batch' : 'Requires Admin or Write permission on all patched modules'}
                onClick={async () => {
                  setApplying(true);
                  await undoLastAutoFix();
                  setApplying(false);
                }}
                className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-semibold text-amber-800 hover:bg-amber-100 disabled:cursor-not-allowed disabled:opacity-50 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Undo Last ({lastAutoFixUndo.issueCount} fixes @ {lastAutoFixUndo.appliedAt})
              </button>
            )}
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-[var(--gvpl-border)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-text)]"
            >
              Close
            </button>
            {activeTab === 'ISSUES' && permittedFixableIssues.length > 0 && (
              <button
                type="button"
                disabled={applying || selectedPermitted.length === 0}
                onClick={async () => {
                  setApplying(true);
                  await applyAutoFixBatch(selectedPermitted);
                  setApplying(false);
                }}
                className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-4 py-2 text-xs font-bold text-white hover:bg-emerald-500 disabled:opacity-50"
              >
                <CheckCircle2 className="h-3.5 w-3.5" />
                {applying ? 'Applying Repairs...' : `Apply ${selectedPermitted.length} Auto-Fix(es)`}
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export const AiCopilotView: React.FC = () => {
  const {
    financialYear,
    setFinancialYear,
    setThemeMode,
    items,
    parties,
    configMasters,
    employees,
    purchaseDocs,
    storeTxns,
    prcOrders,
    processLogs,
    outsourceChallans,
    qcRecords,
    salesDocs,
    dispatchRecords,
    shiftAttendance,
    machineDowntime,
    allPurchaseDocs,
    allStoreTxns,
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    allSalesDocs,
    allDispatchRecords,
    resolvedAiKey,
    sharedAiConfig,
    legacyFlags,
    setDestination,
    setItemSubSection,
    setPurchaseSubSection,
    setStoreSubSection,
    setProductionSubSection,
    setSalesSubSection,
    setAutoFixOpen,
    setAgentDraftAction,
    setExplainGuideOpen,
    aiLearningRules,
    recordAiMessageFeedback,
    canWrite,
    isAdmin,
    canWriteModule,
    saveRecord,
    sendTeamMessage,
    adjustItemStock,
    notify,
  } = useErp();

  const [prefs, setPrefs] = useState<DostUserPrefs>(() => loadDostPrefs());
  const [prompt, setPrompt] = useState('');
  const [loading, setLoading] = useState(false);
  const [listening, setListening] = useState(false);
  const [speakingTurnId, setSpeakingTurnId] = useState<string | null>(null);
  const [speechPaused, setSpeechPaused] = useState(false);
  const [commandDrawerOpen, setCommandDrawerOpen] = useState(false);
  const [trainModalOpen, setTrainModalOpen] = useState(false);
  const [teachPrefill, setTeachPrefill] = useState<{
    title?: string;
    instruction?: string;
    moduleScope?: string;
  } | null>(null);
  const stopMicRef = useRef<(() => void) | null>(null);

  useEffect(() => {
    return subscribeDostPrefs((next) => setPrefs(next));
  }, []);

  const [turns, setTurns] = useState<ChatTurn[]>([
    {
      id: 'welcome',
      role: 'assistant',
      text: 'Welcome to GVPL Dost AI. Switch Vibe, Humor, or Output Language above at any time — I can audit live ERP data, draft Purchase Indents or PRCs, review quality holds, and explain any screen step-by-step.',
      actions: [
        { type: 'OPEN_AUTOFIX', label: 'Run ERP Health Scan & Auto-Fix' },
        { type: 'NAVIGATE', label: 'Open Production MRP', destination: 'PRODUCTION', subSection: 'MRP' },
        { type: 'OPEN_EXPLAIN', label: 'Open Section Guideline & Valve Glossary' },
      ],
      followUps: [
        'Give me today factory health summary and top 3 priority actions',
        'Check raw materials below minimum stock and draft Purchase Indents',
        'Give me a step-by-step Guideline for PRC SOP Desk',
      ],
    },
  ]);

  const updatePrefs = (patch: Partial<DostUserPrefs>) => {
    setPrefs((prev) => {
      const next = { ...prev, ...patch };
      saveDostPrefs(next);
      return next;
    });
  };

  const diagnostics = useMemo(
    () =>
      scanErpHealth({
        items,
        parties,
        configMasters,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcOrders: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        salesDocs: allSalesDocs,
        dispatchRecords: allDispatchRecords,
      }),
    [items, parties, configMasters, allPurchaseDocs, allStoreTxns, allPrcOrders, allOutsourceChallans, allQcRecords, allSalesDocs, allDispatchRecords]
  );

  const actionBridge: AiActionContextBridge = useMemo(
    () => ({
      financialYear,
      canWrite,
      isAdmin,
      canWriteModule,
      setDestination,
      setItemSubSection: setItemSubSection as (s: never) => void,
      setPurchaseSubSection: setPurchaseSubSection as (s: never) => void,
      setStoreSubSection: setStoreSubSection as (s: never) => void,
      setProductionSubSection: setProductionSubSection as (s: never) => void,
      setSalesSubSection: setSalesSubSection as (s: never) => void,
      setFinancialYear,
      setThemeMode,
      setAutoFixOpen,
      setAgentDraftAction,
      onOpenExplainModal: () => setExplainGuideOpen(true),
      onOpenQrLookup: () => window.dispatchEvent(new CustomEvent('gvpl:open-qr-lookup')),
      saveRecord,
      sendTeamMessage,
      adjustItemStock,
      items,
      notify,
    }),
    [
      financialYear,
      canWrite,
      isAdmin,
      canWriteModule,
      setDestination,
      setItemSubSection,
      setPurchaseSubSection,
      setStoreSubSection,
      setProductionSubSection,
      setSalesSubSection,
      setFinancialYear,
      setThemeMode,
      setAutoFixOpen,
      setAgentDraftAction,
      setExplainGuideOpen,
      saveRecord,
      sendTeamMessage,
      adjustItemStock,
      items,
      notify,
    ]
  );

  const startTurnSpeech = (turnId: string, textToSpeak: string) => {
    if (!isTtsSupported()) return;
    setSpeakingTurnId(turnId);
    setSpeechPaused(false);
    speakText(textToSpeak, {
      lang: resolveSpeechLocale(prefs.language || 'AUTO', textToSpeak),
      rate: prefs.playbackRate || 1.0,
      onEnd: () => {
        setSpeakingTurnId(null);
        setSpeechPaused(false);
      },
    });
  };

  const submitPrompt = async (customText?: string, forceSpeakReply = false) => {
    const q = (customText ?? prompt).trim();
    if (!q || loading) return;
    if (q.toLowerCase() === '/commands') {
      if (!customText) setPrompt('');
      setCommandDrawerOpen(true);
      return;
    }
    if (q.toLowerCase() === '/explain') {
      if (!customText) setPrompt('');
      setExplainGuideOpen(true);
      return;
    }
    if (q.toLowerCase() === '/train') {
      if (!customText) setPrompt('');
      setTeachPrefill(null);
      setTrainModalOpen(true);
      return;
    }

    const remarkIntent = detectRemarkVoiceIntent(q);
    if (!customText) setPrompt('');
    setPrefs((prev) => pushRecentPrompt(prev, q));
    setTurns((prev) => [...prev, { id: `u_${Date.now()}`, role: 'user', text: q }]);
    setLoading(true);
    try {
      const liveSnapshot = {
        configMasters,
        items,
        parties,
        employees,
        purchaseDocs,
        storeTxns,
        prcOrders,
        processLogs,
        outsourceChallans,
        qcRecords,
        salesDocs,
        dispatchRecords,
        shiftAttendance,
        machineDowntime,
      };
      const ctxSummary = buildErpAgentContextSummary(financialYear, liveSnapshot, diagnostics);
      const agentEnabled = !legacyFlags.legacyStaticAiMode && (sharedAiConfig?.aiAgentEnabled ?? true);
      const expanded = q.startsWith('/')
        ? AI_POWER_COMMANDS.find((c) => c.slash.toLowerCase() === q.toLowerCase())
        : undefined;
      const reply = await callGeminiErpAgent({
        apiKey: resolvedAiKey.apiKey,
        model: resolvedAiKey.model,
        prompt: expanded ? expanded.prompt : q,
        erpContext: ctxSummary,
        agentEnabled,
        history: turns.map((t) => ({ role: t.role, text: t.text, error: t.error })),
        persona: {
          vibe: prefs.vibe,
          humorLevel: prefs.humorLevel,
          languageMode: prefs.language || 'AUTO',
        },
        learningRules: aiLearningRules,
        offlineContext: {
          destination: 'AI_ASSISTANT',
          screenTitle: 'GVPL Dost Command Center',
          snapshot: liveSnapshot,
          diagnostics,
          learningRules: aiLearningRules,
        },
      });
      const turnId = `a_${Date.now()}`;
      setTurns((prev) => [
        ...prev,
        {
          id: turnId,
          role: 'assistant',
          text: reply.text,
          questionAsked: q,
          actions: reply.actions,
          followUps: reply.followUps,
          modelUsed: reply.modelUsed,
          isFallbackOffline: reply.isFallbackOffline,
          fallbackReason: reply.fallbackReason,
        },
      ]);
      if ((prefs.autoSpeak || forceSpeakReply || remarkIntent.wantsSpeech) && isTtsSupported()) {
        startTurnSpeech(turnId, reply.text);
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'AI request failed.';
      setTurns((prev) => [...prev, { id: `e_${Date.now()}`, role: 'assistant', text: msg, questionAsked: q, error: true }]);
    } finally {
      setLoading(false);
    }
  };

  const handleQuickRemark = (domain: ErpRemarkDomain, label: string) => {
    const lang = (prefs.language || 'AUTO') === 'AUTO' ? (prefs.vibe === 'SIMPLE_HINDI' ? 'HINDI' : 'ENGLISH') : prefs.language;
    if (!resolvedAiKey.apiKey) {
      const local = buildLocalErpRemark({
        domain,
        language: lang as Exclude<ScreenCopilotLanguage, 'AUTO'>,
        persona: { vibe: prefs.vibe, humorLevel: prefs.humorLevel, languageMode: prefs.language || 'AUTO' },
        snapshot: {
          configMasters,
          items,
          parties,
          employees,
          purchaseDocs,
          storeTxns,
          prcOrders,
          processLogs,
          outsourceChallans,
          qcRecords,
          salesDocs,
          dispatchRecords,
          shiftAttendance,
          machineDowntime,
        },
        screenTitle: 'GVPL Dost Command Center',
      });
      const turnId = `a_${Date.now()}`;
      setTurns((prev) => [
        ...prev,
        { id: `u_${Date.now()}`, role: 'user', text: `Generate ${label} (with voice readout)` },
        {
          id: turnId,
          role: 'assistant',
          text: `${local.title}\n\n${local.remarkText}`,
          questionAsked: `Draft ${label}`,
          actions: local.actions,
          modelUsed: 'GVPL Offline ERP Brain',
          isFallbackOffline: true,
          fallbackReason: 'Drafted locally with instant TTS voice readout',
        },
      ]);
      startTurnSpeech(turnId, local.remarkText);
      return;
    }
    void submitPrompt(
      `Generate a concise, copy-ready ${label} from live ERP data and include the matching 1-click ERP Action Card.`,
      true
    );
  };

  const handleToggleMic = () => {
    if (listening) {
      stopMicRef.current?.();
      stopMicRef.current = null;
      setListening(false);
      return;
    }
    if (!isVoiceInputSupported()) {
      notify('Voice Mic works in Chrome or Edge desktop browsers.', 'error');
      return;
    }
    setListening(true);
    stopMicRef.current = startWebSpeechRecognition({
      lang: resolveSpeechLocale(prefs.language || 'AUTO'),
      onTranscript: (spoken) => setPrompt((prev) => (prev ? `${prev} ${spoken}` : spoken)),
      onError: (msg) => {
        notify(msg, 'error');
        setListening(false);
      },
      onEnd: () => {
        setListening(false);
        stopMicRef.current = null;
      },
    });
  };

  const handleRunCommand = (cmd: AiPowerCommand) => {
    void submitPrompt(cmd.prompt);
  };

  return (
    <div className="flex h-[calc(100vh-130px)] min-h-[540px] flex-col gap-3">
      {/* Header Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            <GvplDostEmblem size={34} state={listening ? 'LISTENING' : loading ? 'THINKING' : 'WITTY'} />
          </div>
          <div>
            <h2 className="text-sm font-extrabold text-[var(--gvpl-text)]">
              GVPL Dost AI Command Center &amp; Auto-Fix
            </h2>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              FY {financialYear} Live Context • {diagnostics.length} Diagnostic Alert(s) • 108 AI Powers Ready
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-0.5 text-[11px] font-bold">
            {(
              [
                { id: 'FUNNY_DOST', label: 'Dost Hinglish' },
                { id: 'SIMPLE_HINDI', label: 'Hindi' },
                { id: 'EXECUTIVE', label: 'Boss Brief' },
              ] as Array<{ id: AiPersonaVibe; label: string }>
            ).map((v) => (
              <button
                key={v.id}
                type="button"
                onClick={() => updatePrefs({ vibe: v.id })}
                className={`rounded-md px-2.5 py-1 transition-colors ${
                  prefs.vibe === v.id
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                {v.label}
              </button>
            ))}
          </div>

          <select
            aria-label="Humor Level"
            value={prefs.humorLevel}
            onChange={(e) => updatePrefs({ humorLevel: e.target.value as AiHumorLevel })}
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs font-semibold text-[var(--gvpl-text)]"
          >
            <option value="PLAYFUL">Humor: Playful</option>
            <option value="SUBTLE">Humor: Light</option>
            <option value="OFF">Humor: Strict</option>
          </select>

          <select
            aria-label="AI Output Language"
            value={prefs.language || 'AUTO'}
            onChange={(e) => updatePrefs({ language: e.target.value as ScreenCopilotLanguage })}
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-xs font-semibold text-[var(--gvpl-text)]"
          >
            {AI_LANGUAGE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                Lang: {opt.shortLabel}
              </option>
            ))}
          </select>

          {isTtsSupported() && (
            <>
              <select
                aria-label="Voice Speed"
                value={prefs.playbackRate || 1.0}
                onChange={(e) => updatePrefs({ playbackRate: Number(e.target.value) })}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1.5 text-xs font-mono font-semibold text-[var(--gvpl-text)]"
              >
                {TTS_SPEED_OPTIONS.map((spd) => (
                  <option key={spd} value={spd}>
                    {spd}x
                  </option>
                ))}
              </select>
              <button
                type="button"
                onClick={() => {
                  if (prefs.autoSpeak) {
                    stopSpeaking();
                    setSpeakingTurnId(null);
                    setSpeechPaused(false);
                  }
                  updatePrefs({ autoSpeak: !prefs.autoSpeak });
                }}
                title="Toggle Auto-Speak Replies"
                className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-semibold ${
                  prefs.autoSpeak
                    ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
                }`}
              >
                {prefs.autoSpeak ? <Volume2 className="h-3.5 w-3.5" /> : <VolumeX className="h-3.5 w-3.5" />}
                Voice
              </button>
            </>
          )}

          <button
            type="button"
            onClick={() => {
              setTeachPrefill(null);
              setTrainModalOpen(true);
            }}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-xs font-bold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
          >
            <GraduationCap className="h-3.5 w-3.5" />
            Train AI ({aiLearningRules.filter((r) => r.recordType === 'RULE' && r.enabled).length})
          </button>

          <button
            type="button"
            onClick={() => setCommandDrawerOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] px-3 py-1.5 text-xs font-bold text-[var(--gvpl-accent)]"
          >
            <Command className="h-3.5 w-3.5" />
            108 AI Powers
          </button>

          <button
            type="button"
            onClick={() => setExplainGuideOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <HelpCircle className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
            Guideline (?)
          </button>

          <button
            type="button"
            onClick={() => setAutoFixOpen(true)}
            className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-bold ${
              diagnostics.length > 0
                ? 'border-amber-400 bg-amber-50 text-amber-800 dark:border-amber-700 dark:bg-amber-950/40 dark:text-amber-200'
                : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]'
            }`}
          >
            <Wrench className="h-3.5 w-3.5" />
            Auto-Fix ({diagnostics.length})
          </button>

          <button
            type="button"
            onClick={() => setDestination('AI_SETTINGS')}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <Sliders className="h-3.5 w-3.5" />
            AI Settings
          </button>
        </div>
      </div>

      {/* Quick Prompts & 1-Click ERP Remarks */}
      <div className="space-y-1.5">
        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[10px] font-bold ${
              resolvedAiKey.source === 'NONE'
                ? 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300'
                : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
            }`}
          >
            <KeyRound className="h-3 w-3" />
            {resolvedAiKey.source === 'NONE' ? 'Offline ERP Brain Active' : `${resolvedAiKey.source} (${resolvedAiKey.model})`}
          </span>
          {[
            'Give today Morning Boss Brief — low stock, delayed PRC, and urgent QC',
            'Check low stock raw materials and draft 1-click Purchase Indents',
            'Summarize pending Outsource Challans and machine breakdowns',
            'Review pending Sales Enquiries and dispatch bottlenecks',
          ].map((q) => (
            <button
              key={q}
              type="button"
              disabled={loading}
              onClick={() => void submitPrompt(q)}
              className="inline-flex items-center gap-1.5 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-[11px] font-medium text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              <Sparkles className="h-3 w-3" />
              {q}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span className="inline-flex items-center gap-1 text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)]">
            <FileText className="h-3 w-3" /> 1-Click ERP Remark + Voice:
          </span>
          {(
            [
              { domain: 'QC', label: 'QC Remark' },
              { domain: 'STORE_GRN', label: 'Store / GRN Remark' },
              { domain: 'REJECTION', label: 'Rejection Remark' },
              { domain: 'DISPATCH', label: 'Dispatch Remark' },
              { domain: 'VENDOR', label: 'Vendor Follow-Up' },
            ] as Array<{ domain: ErpRemarkDomain; label: string }>
          ).map((chip) => (
            <button
              key={chip.domain}
              type="button"
              disabled={loading}
              onClick={() => handleQuickRemark(chip.domain, chip.label)}
              className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1 text-[11px] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              {chip.label}
            </button>
          ))}
        </div>
      </div>

      {/* Conversation */}
      <div className="flex-1 space-y-3 overflow-y-auto rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4">
        {turns.map((turn) => (
          <div key={turn.id} className={`flex ${turn.role === 'user' ? 'justify-end' : 'justify-start'}`}>
            <div
              className={`max-w-[88%] space-y-2.5 rounded-xl border px-4 py-3 text-xs ${
                turn.role === 'user'
                  ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)] text-white'
                  : turn.error
                    ? 'border-rose-300 bg-rose-50 text-rose-800 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-200'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]'
              }`}
            >
              {turn.role === 'assistant' && !turn.error && (
                <div className="flex flex-wrap items-center justify-between gap-2 text-[10px] font-mono text-[var(--gvpl-text-meta)]">
                  <span className="inline-flex items-center gap-1.5 font-sans font-bold text-[var(--gvpl-accent)]">
                    <Cpu className="h-3 w-3" /> {turn.modelUsed || 'GVPL Dost'}
                    {turn.isFallbackOffline && (
                      <span className="rounded bg-amber-100 px-1.5 py-0.5 text-[9px] font-bold text-amber-800 dark:bg-amber-950/60 dark:text-amber-300">
                        Offline Brain
                      </span>
                    )}
                  </span>
                  <div className="flex items-center gap-1.5 font-sans">
                    {turn.isFallbackOffline && resolvedAiKey.apiKey && (
                      <button
                        type="button"
                        disabled={loading}
                        onClick={() => void submitPrompt(turn.questionAsked || 'Analyze live ERP status')}
                        className="rounded border border-amber-400/60 bg-amber-50 px-2 py-0.5 font-bold text-amber-800 hover:bg-amber-100 dark:bg-amber-950/40 dark:text-amber-200"
                      >
                        Retry Cloud
                      </button>
                    )}
                    {isTtsSupported() && (
                      <>
                        <button
                          type="button"
                          onClick={() => {
                            if (speakingTurnId === turn.id) {
                              stopSpeaking();
                              setSpeakingTurnId(null);
                              setSpeechPaused(false);
                            } else {
                              startTurnSpeech(turn.id, turn.text);
                            }
                          }}
                          className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-0.5 font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                        >
                          {speakingTurnId === turn.id ? <VolumeX className="h-3 w-3" /> : <Volume2 className="h-3 w-3" />}
                          {speakingTurnId === turn.id ? 'Stop' : 'Speak'}
                        </button>
                        {speakingTurnId === turn.id && (
                          <button
                            type="button"
                            onClick={() => {
                              if (speechPaused) {
                                resumeSpeaking();
                                setSpeechPaused(false);
                              } else {
                                pauseSpeaking();
                                setSpeechPaused(true);
                              }
                            }}
                            className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-0.5 font-bold text-[var(--gvpl-text)]"
                          >
                            {speechPaused ? <Play className="h-3 w-3" /> : <Pause className="h-3 w-3" />}
                            {speechPaused ? 'Resume' : 'Pause'}
                          </button>
                        )}
                      </>
                    )}
                    <button
                      type="button"
                      aria-label="Helpful Reply"
                      onClick={() => {
                        setTurns((prev) => prev.map((t) => (t.id === turn.id ? { ...t, feedback: 'UP' } : t)));
                        void recordAiMessageFeedback({
                          prompt: turn.questionAsked || 'GVPL Dost Assistant',
                          responseSnippet: turn.text,
                          helpful: true,
                          moduleScope: 'AI_ASSISTANT',
                          languageHint: prefs.language || 'AUTO',
                        });
                      }}
                      className={`rounded border p-1 ${
                        turn.feedback === 'UP'
                          ? 'border-emerald-500 bg-emerald-50 text-emerald-600'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      <ThumbsUp className="h-3 w-3" />
                    </button>
                    <button
                      type="button"
                      aria-label="Needs Correction"
                      onClick={() => {
                        setTurns((prev) => prev.map((t) => (t.id === turn.id ? { ...t, feedback: 'DOWN' } : t)));
                        void recordAiMessageFeedback({
                          prompt: turn.questionAsked || 'GVPL Dost Assistant',
                          responseSnippet: turn.text,
                          helpful: false,
                          moduleScope: 'AI_ASSISTANT',
                          languageHint: prefs.language || 'AUTO',
                        });
                        setTeachPrefill({
                          title: `Correction: ${(turn.questionAsked || 'ERP Query').slice(0, 50)}`,
                          instruction: `For "${(turn.questionAsked || '').slice(0, 80)}", follow: `,
                          moduleScope: 'ALL',
                        });
                        setTrainModalOpen(true);
                      }}
                      className={`rounded border p-1 ${
                        turn.feedback === 'DOWN'
                          ? 'border-rose-500 bg-rose-50 text-rose-600'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      <ThumbsDown className="h-3 w-3" />
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setTeachPrefill({
                          title: `Learned from ${(turn.questionAsked || 'Assistant').slice(0, 50)}`,
                          instruction: turn.text.slice(0, 260),
                          moduleScope: 'ALL',
                        });
                        setTrainModalOpen(true);
                      }}
                      className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-0.5 font-bold text-[var(--gvpl-accent)]"
                    >
                      <GraduationCap className="h-3 w-3" /> Teach
                    </button>
                  </div>
                </div>
              )}

              {turn.isFallbackOffline && turn.fallbackReason && (
                <div className="rounded border border-amber-300/60 bg-amber-50/70 px-2.5 py-1 text-[10px] text-amber-900 dark:border-amber-800 dark:bg-amber-950/30 dark:text-amber-200">
                  {turn.fallbackReason}
                </div>
              )}

              <div className="whitespace-pre-wrap leading-relaxed">{turn.text}</div>

              {turn.actions && turn.actions.length > 0 && (
                <div className="flex flex-wrap gap-2 pt-1.5 border-t border-[var(--gvpl-border)]">
                  {turn.actions.map((act, idx) => (
                    <AiActionPreviewCard
                      key={act.id || `${turn.id}-act-${idx}`}
                      action={act}
                      bridge={actionBridge}
                    />
                  ))}
                </div>
              )}

              {turn.followUps && turn.followUps.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5 pt-1.5 border-t border-[var(--gvpl-border)]">
                  <span className="text-[10px] font-bold text-[var(--gvpl-text-meta)]">Try next:</span>
                  {turn.followUps.map((f, fIdx) => (
                    <button
                      key={fIdx}
                      type="button"
                      disabled={loading}
                      onClick={() => void submitPrompt(f)}
                      className="rounded-full border border-[var(--gvpl-accent)]/35 bg-[var(--gvpl-card)] px-2.5 py-1 text-[10px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
                    >
                      {f}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        ))}
        {loading && (
          <div className="inline-flex items-center gap-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3.5 py-2.5 text-xs text-[var(--gvpl-text-sec)]">
            <GvplDostEmblem size={24} state="THINKING" />
            <span>GVPL Dost live ERP data scan kar raha hai...</span>
          </div>
        )}
      </div>

      {/* Input */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void submitPrompt();
        }}
        className="flex items-center gap-2 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3"
      >
        <button
          type="button"
          onClick={handleToggleMic}
          disabled={loading}
          title={listening ? 'Stop Voice Mic' : 'Speak Prompt'}
          aria-label="Toggle Voice Input"
          className={`shrink-0 rounded-lg border p-2.5 transition-colors ${
            listening
              ? 'border-rose-500 bg-rose-500 text-white animate-pulse'
              : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]'
          }`}
        >
          {listening ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
        </button>

        <input
          value={prompt}
          onChange={(e) => setPrompt(e.target.value)}
          disabled={loading}
          placeholder="Ask GVPL Dost anything (e.g., draft Purchase Indent for 10 Gate Valves, or /commands)..."
          className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3.5 py-2.5 text-xs text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
        />
        <button
          type="submit"
          disabled={loading || !prompt.trim()}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-4 py-2.5 text-xs font-bold text-white hover:opacity-95 disabled:opacity-50"
        >
          <Send className="h-3.5 w-3.5" />
          Send
        </button>
      </form>

      <AiCommandDrawer
        open={commandDrawerOpen}
        onClose={() => setCommandDrawerOpen(false)}
        favoriteIds={prefs.favoriteCommandIds}
        onToggleFavorite={(id) => setPrefs((prev) => toggleFavoriteCommand(prev, id))}
        onRunCommand={handleRunCommand}
      />

      <TrainAiModal
        open={trainModalOpen}
        onClose={() => setTrainModalOpen(false)}
        prefill={teachPrefill}
      />
    </div>
  );
};

export const AiSettingsPanel: React.FC = () => {
  const {
    isAdmin,
    personalAiKey,
    personalAiModel,
    aiKeyPreference,
    resolvedAiKey,
    setPersonalAiSettings,
    sharedAiConfig,
    legacyFlags,
    saveSharedAiConfig,
    aiLearningRules,
    setAutoFixOpen,
    setDestination,
    notify,
  } = useErp();

  const [trainModalOpen, setTrainModalOpen] = useState(false);

  const [prefs, setPrefs] = useState<DostUserPrefs>(() => loadDostPrefs());
  const [localKey, setLocalKey] = useState(personalAiKey);
  const [localModel, setLocalModel] = useState(personalAiModel);
  const [localPref, setLocalPref] = useState<AiKeyPreference>(aiKeyPreference);
  const [showPersonalKey, setShowPersonalKey] = useState(false);

  const [wsKey, setWsKey] = useState(sharedAiConfig?.sharedApiKey || '');
  const [wsEnabled, setWsEnabled] = useState(Boolean(sharedAiConfig?.workspaceKeyEnabled));
  const [wsAgentEnabled, setWsAgentEnabled] = useState(sharedAiConfig?.aiAgentEnabled ?? true);
  const [wsModel, setWsModel] = useState(sharedAiConfig?.defaultModel || ERP_CONSTANTS.AI_MODELS[0]);
  const [showWsKey, setShowWsKey] = useState(false);
  const [flags, setFlags] = useState<LegacyFeatureFlags>(legacyFlags);
  const [savingWs, setSavingWs] = useState(false);
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; message: string } | null>(null);

  useEffect(() => {
    return subscribeDostPrefs((next) => setPrefs(next));
  }, []);

  const updatePrefs = (patch: Partial<DostUserPrefs>) => {
    setPrefs((prev) => {
      const next = { ...prev, ...patch };
      saveDostPrefs(next);
      return next;
    });
  };

  const handleSavePersonal = () => {
    setPersonalAiSettings({ apiKey: localKey.trim(), model: localModel, preference: localPref });
    notify('Personal device Gemini AI & GVPL Dost preferences saved to this browser/PC.', 'success');
  };

  const handleTest = async () => {
    const keyToTest =
      localPref === 'WORKSPACE'
        ? sharedAiConfig?.sharedApiKey || ''
        : localKey.trim() || resolvedAiKey.apiKey;
    if (!keyToTest) {
      setTestResult({ ok: false, message: 'Enter a Personal key or enable Workspace key first.' });
      return;
    }
    setTesting(true);
    const res = await testGeminiConnection(keyToTest, localModel || wsModel);
    setTesting(false);
    setTestResult(res);
  };

  const handleSaveWorkspace = async () => {
    setSavingWs(true);
    try {
      await saveSharedAiConfig({
        sharedApiKey: wsKey.trim(),
        defaultModel: wsModel,
        workspaceKeyEnabled: wsEnabled,
        aiAgentEnabled: wsAgentEnabled,
        legacyFeatureFlags: flags,
      });
    } finally {
      setSavingWs(false);
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            <GvplDostEmblem size={30} state="IDLE" />
          </div>
          <div>
            <h2 className="text-sm font-bold text-[var(--gvpl-text)]">
              GVPL Dost Persona, Shared Workspace Key &amp; Compatibility Controls
            </h2>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Active Key Source:{' '}
              <strong className="text-[var(--gvpl-text)]">{resolvedAiKey.source}</strong> • Model:{' '}
              <span className="font-mono">{resolvedAiKey.model}</span>
            </p>
          </div>
        </div>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setAutoFixOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50 px-3 py-2 text-xs font-bold text-amber-800 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200"
          >
            <Wrench className="h-3.5 w-3.5" />
            Open ERP Auto-Fix
          </button>
          <button
            type="button"
            onClick={() => setDestination('AI_ASSISTANT')}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-2 text-xs font-bold text-white"
          >
            <Sparkles className="h-3.5 w-3.5" />
            Open GVPL Dost
          </button>
        </div>
      </div>

      {/* GVPL Dost Persona, Humor & Language Defaults */}
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              GVPL Dost Personality, Output Language &amp; Voice Preferences
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Customize conversation style, strictness, output language, and voice across GVPL Dost and Screen Copilot.
            </p>
          </div>
        </div>

        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 lg:grid-cols-4">
          <div className="space-y-1">
            <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Default AI Vibe</label>
            <select
              value={prefs.vibe}
              onChange={(e) => updatePrefs({ vibe: e.target.value as AiPersonaVibe })}
              className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
            >
              <option value="FUNNY_DOST">Funny Hinglish Dost (Friendly + Witty)</option>
              <option value="SIMPLE_HINDI">Simple Hindi (Easy Devanagari)</option>
              <option value="EXECUTIVE">Executive Boss Brief (Crisp Formal)</option>
            </select>
          </div>

          <div className="space-y-1">
            <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Humor Level</label>
            <select
              value={prefs.humorLevel}
              onChange={(e) => updatePrefs({ humorLevel: e.target.value as AiHumorLevel })}
              className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
            >
              <option value="PLAYFUL">Playful (Factory humor)</option>
              <option value="SUBTLE">Subtle (Light smile)</option>
              <option value="OFF">Off (Zero jokes, numbers only)</option>
            </select>
          </div>

          <div className="space-y-1">
            <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Default AI Output Language</label>
            <select
              value={prefs.language || 'AUTO'}
              onChange={(e) => updatePrefs({ language: e.target.value as ScreenCopilotLanguage })}
              className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
            >
              {AI_LANGUAGE_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>

          <div className="flex flex-wrap items-end gap-2">
            <label className="flex flex-1 cursor-pointer items-center gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs font-semibold text-[var(--gvpl-text)]">
              <input
                type="checkbox"
                checked={prefs.autoSpeak}
                onChange={(e) => updatePrefs({ autoSpeak: e.target.checked })}
              />
              Auto-Read Replies (Voice TTS)
            </label>
            <select
              aria-label="Default TTS Speed"
              value={prefs.playbackRate || 1.0}
              onChange={(e) => updatePrefs({ playbackRate: Number(e.target.value) })}
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-2 font-mono text-xs font-semibold text-[var(--gvpl-text)]"
            >
              {TTS_SPEED_OPTIONS.map((spd) => (
                <option key={spd} value={spd}>
                  {spd}x Speed
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-4 py-3 text-xs">
          <div className="flex items-center gap-2.5">
            <GraduationCap className="h-4 w-4 text-[var(--gvpl-accent)]" />
            <div>
              <div className="font-bold text-[var(--gvpl-text)]">
                Train My AI — Plant SOP Rules &amp; Learning Memory
              </div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                {aiLearningRules.filter((r) => r.recordType === 'RULE' && r.enabled).length} active rule(s) &amp;{' '}
                {aiLearningRules.filter((r) => r.recordType === 'FEEDBACK').length} feedback log(s) applied automatically across Cloud &amp; Offline Brain.
              </div>
            </div>
          </div>
          <button
            type="button"
            onClick={() => setTrainModalOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white"
          >
            <GraduationCap className="h-3.5 w-3.5" />
            Manage Learning Rules
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {/* Card 1: Personal Device Key */}
        <div className="space-y-4 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <KeyRound className="h-4 w-4 text-[var(--gvpl-accent)]" />
              Personal Device Gemini API Key
            </h3>
            <span className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-bold text-slate-600 dark:bg-slate-800 dark:text-slate-300">
              STORED LOCALLY ON THIS PC
            </span>
          </div>

          <div className="space-y-1">
            <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Gemini API Key (AIza...)</label>
            <div className="flex gap-2">
              <input
                type={showPersonalKey ? 'text' : 'password'}
                value={localKey}
                onChange={(e) => setLocalKey(e.target.value)}
                placeholder="Paste your Gemini API key..."
                className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 font-mono text-xs text-[var(--gvpl-text)]"
              />
              <button
                type="button"
                onClick={() => setShowPersonalKey((s) => !s)}
                aria-label="Toggle API key visibility"
                className="rounded-lg border border-[var(--gvpl-border)] px-3 text-[var(--gvpl-text-sec)]"
              >
                {showPersonalKey ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1">
              <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Preferred Gemini Model</label>
              <select
                value={localModel}
                onChange={(e) => setLocalModel(e.target.value)}
                className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
              >
                {ERP_CONSTANTS.AI_MODELS.map((m) => (
                  <option key={m} value={m}>
                    {m}
                  </option>
                ))}
              </select>
            </div>
            <div className="space-y-1">
              <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Key Priority Mode</label>
              <select
                value={localPref}
                onChange={(e) => setLocalPref(e.target.value as AiKeyPreference)}
                className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
              >
                <option value="AUTO">Auto (Personal first, fallback Workspace)</option>
                <option value="PERSONAL">Personal Key Only</option>
                <option value="WORKSPACE">Workspace Shared Key Only</option>
              </select>
            </div>
          </div>

          {testResult && (
            <div
              className={`rounded-lg border px-3 py-2 text-xs ${
                testResult.ok
                  ? 'border-emerald-300 bg-emerald-50 text-emerald-800 dark:border-emerald-800 dark:bg-emerald-950/40 dark:text-emerald-200'
                  : 'border-rose-300 bg-rose-50 text-rose-800 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-200'
              }`}
            >
              {testResult.message}
            </div>
          )}

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={handleSavePersonal}
              className="rounded-lg bg-[var(--gvpl-accent)] px-4 py-2 text-xs font-bold text-white hover:opacity-95"
            >
              Save Personal AI Settings
            </button>
            <button
              type="button"
              disabled={testing}
              onClick={() => void handleTest()}
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-text)]"
            >
              {testing ? 'Testing...' : 'Test Gemini Connection'}
            </button>
          </div>
        </div>

        {/* Card 2: Admin Workspace Shared Key */}
        <div className="space-y-4 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-[var(--gvpl-accent)]" />
              Admin-Managed Workspace Shared AI Key
            </h3>
            <span
              className={`rounded px-2 py-0.5 text-[10px] font-bold ${
                sharedAiConfig?.workspaceKeyEnabled && sharedAiConfig.sharedApiKey
                  ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                  : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'
              }`}
            >
              {sharedAiConfig?.workspaceKeyEnabled && sharedAiConfig.sharedApiKey ? 'SHARED ACTIVE' : 'NOT SHARED'}
            </span>
          </div>

          {isAdmin ? (
            <>
              <div className="space-y-1">
                <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">
                  Shared Workspace Gemini Key (Synced to PC/Web &amp; Android Staff)
                </label>
                <div className="flex gap-2">
                  <input
                    type={showWsKey ? 'text' : 'password'}
                    value={wsKey}
                    onChange={(e) => setWsKey(e.target.value)}
                    placeholder="Admin shared Gemini API key..."
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 font-mono text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    onClick={() => setShowWsKey((s) => !s)}
                    aria-label="Toggle workspace key visibility"
                    className="rounded-lg border border-[var(--gvpl-border)] px-3 text-[var(--gvpl-text-sec)]"
                  >
                    {showWsKey ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
              </div>

              <div className="space-y-1">
                <label className="text-xs font-medium text-[var(--gvpl-text-sec)]">Default Workspace Model</label>
                <select
                  value={wsModel}
                  onChange={(e) => setWsModel(e.target.value)}
                  className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
                >
                  {ERP_CONSTANTS.AI_MODELS.map((m) => (
                    <option key={m} value={m}>
                      {m}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-2 text-xs">
                <label className="flex items-center gap-2 font-medium text-[var(--gvpl-text)]">
                  <input type="checkbox" checked={wsEnabled} onChange={(e) => setWsEnabled(e.target.checked)} />
                  Enable Shared Workspace Key for all Active GVPL Members
                </label>
                <label className="flex items-center gap-2 font-medium text-[var(--gvpl-text)]">
                  <input type="checkbox" checked={wsAgentEnabled} onChange={(e) => setWsAgentEnabled(e.target.checked)} />
                  Enable Interactive AI Agent Actions (Navigation, 1-Click Records &amp; Auto-Fix)
                </label>
              </div>

              <button
                type="button"
                disabled={savingWs}
                onClick={() => void handleSaveWorkspace()}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-bold text-white hover:bg-slate-800 dark:bg-indigo-600 dark:hover:bg-indigo-500 disabled:opacity-50"
              >
                {savingWs ? 'Saving to Cloud...' : 'Save Workspace AI & Flags to Cloud'}
              </button>
            </>
          ) : (
            <div className="space-y-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 text-xs text-[var(--gvpl-text-sec)]">
              <div className="flex items-center gap-2 font-semibold text-[var(--gvpl-text)]">
                <AlertTriangle className="h-4 w-4 text-amber-500" />
                Workspace key value is hidden for non-admin staff.
              </div>
              <p>
                Status:{' '}
                <strong>
                  {sharedAiConfig?.workspaceKeyEnabled && sharedAiConfig.sharedApiKey
                    ? 'Enabled by Admin — available automatically for AI Agent queries.'
                    : 'Disabled or not yet configured by Admin. Add your Personal Key on the left.'}
                </strong>
              </p>
            </div>
          )}
        </div>
      </div>

      {/* Legacy Compatibility Switchboard (Non-destructive behavior preservation) */}
      <div className="space-y-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5">
        <div className="flex items-center justify-between">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              Legacy Compatibility Modes (Disabled by Default)
            </h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              Older behaviors are preserved safely disabled rather than deleted. Toggle back on anytime if needed.
            </p>
          </div>
          {isAdmin && (
            <button
              type="button"
              disabled={savingWs}
              onClick={() => void handleSaveWorkspace()}
              className="rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white disabled:opacity-50"
            >
              Save Flag Changes
            </button>
          )}
        </div>
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
          {LEGACY_FLAG_DESCRIPTIONS.map((item) => {
            const active = flags[item.key];
            return (
              <label
                key={item.key}
                className="flex cursor-pointer items-start gap-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 text-xs"
              >
                <input
                  type="checkbox"
                  disabled={!isAdmin}
                  checked={active}
                  onChange={(e) => setFlags((prev) => ({ ...prev, [item.key]: e.target.checked }))}
                  className="mt-0.5"
                />
                <div className="space-y-0.5">
                  <div className="font-bold text-[var(--gvpl-text)]">{item.title}</div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">{item.description}</div>
                </div>
              </label>
            );
          })}
        </div>
      </div>

      <TrainAiModal open={trainModalOpen} onClose={() => setTrainModalOpen(false)} />
    </div>
  );
};
