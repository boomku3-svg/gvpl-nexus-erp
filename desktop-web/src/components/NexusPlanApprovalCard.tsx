import React, { useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ChevronRight,
  Copy,
  ExternalLink,
  FolderOpen,
  Loader2,
  Play,
  RefreshCw,
  ShieldCheck,
  Terminal,
  Tv,
  Wifi,
  Wrench,
  XCircle,
} from 'lucide-react';
import {
  isElectronNexusAvailable,
  type LanDevice,
  type LanScanResult,
  type NexusErrorDiagnosis,
  type NexusPlan,
  type NexusPlanStep,
  type TvDiagnosticReport,
} from '../lib/nexusAgentTypes';
import { executeSingleNexusStep } from '../lib/nexusAgentOrchestrator';
import { loadNexusVault, saveNexusVault } from '../lib/nexusAgentVault';

export interface NexusPlanApprovalCardProps {
  initialPlan: NexusPlan;
  userScope?: string;
  onNotify?: (msg: string, tone?: 'info' | 'success' | 'error') => void;
  onAskAiForFollowup?: (prompt: string) => void;
}

const RISK_STYLE: Record<NexusPlanStep['risk'], string> = {
  SAFE: 'bg-sky-500/15 text-sky-700 dark:text-sky-300',
  INSTALL: 'bg-amber-500/15 text-amber-800 dark:text-amber-300',
  WRITE: 'bg-indigo-500/15 text-indigo-700 dark:text-indigo-300',
  SYSTEM: 'bg-rose-500/15 text-rose-700 dark:text-rose-300',
};

export const NexusPlanApprovalCard: React.FC<NexusPlanApprovalCardProps> = ({
  initialPlan,
  userScope,
  onNotify,
  onAskAiForFollowup,
}) => {
  const [plan, setPlan] = useState<NexusPlan>(initialPlan);
  const [workspacePath, setWorkspacePath] = useState<string>(
    () => initialPlan.workspacePath || loadNexusVault(userScope).preferredWorkspacePath || ''
  );
  const [consoleLog, setConsoleLog] = useState<string>('');
  const [lanResult, setLanResult] = useState<LanScanResult | null>(null);
  const [tvReport, setTvReport] = useState<TvDiagnosticReport | null>(null);
  const [diagnosis, setDiagnosis] = useState<NexusErrorDiagnosis | null>(null);
  const [selectedBlockDevice, setSelectedBlockDevice] = useState<LanDevice | null>(null);
  const [editingStepId, setEditingStepId] = useState<string | null>(null);

  const isElectron = isElectronNexusAvailable();
  const hasCliSteps = plan.steps.some((s) => s.kind === 'CLI_COMMAND' || s.kind === 'WRITE_FILE' || s.kind === 'READ_FILE');

  const handlePickFolder = async () => {
    const picker = window.gvplDesktop?.nexus?.pickFolder;
    if (!picker) return;
    const res = await picker();
    if (res.ok && res.path) {
      setWorkspacePath(res.path);
      saveNexusVault({ preferredWorkspacePath: res.path }, userScope);
      onNotify?.(`Workspace set to ${res.path}`, 'success');
    }
  };

  const runStepsSequence = async (stepsToRun: NexusPlanStep[]) => {
    setDiagnosis(null);
    setSelectedBlockDevice(null);
    setLanResult(null);
    setTvReport(null);
    setPlan((p) => ({ ...p, status: 'RUNNING' }));

    for (let i = 0; i < stepsToRun.length; i++) {
      const step = stepsToRun[i];
      if (step.enabled === false) {
        setPlan((p) => ({
          ...p,
          steps: p.steps.map((s) => (s.id === step.id ? { ...s, status: 'SKIPPED' } : s)),
        }));
        continue;
      }

      setPlan((p) => ({
        ...p,
        steps: p.steps.map((s) => (s.id === step.id ? { ...s, status: 'RUNNING' } : s)),
      }));
      setConsoleLog((prev) => `${prev}\n$ [${step.title}] ${step.command || step.target || step.kind}\n`);

      const res = await executeSingleNexusStep({
        step,
        workspacePath: workspacePath || undefined,
        userScope,
        onLogChunk: (chunk) => setConsoleLog((prev) => (prev + chunk).slice(-14000)),
      });

      if (res.lanResult) setLanResult(res.lanResult);
      if (res.tvReport) setTvReport(res.tvReport);

      setPlan((p) => ({
        ...p,
        steps: p.steps.map((s) =>
          s.id === step.id
            ? {
                ...s,
                status: res.ok ? 'SUCCEEDED' : 'FAILED',
                outputLog: res.output,
                exitCode: res.exitCode,
              }
            : s
        ),
      }));

      if (!res.ok) {
        if (res.diagnosis) {
          setDiagnosis(res.diagnosis);
          setPlan((p) => ({ ...p, status: 'SELF_HEALING' }));
        } else {
          setPlan((p) => ({ ...p, status: 'FAILED' }));
        }
        onNotify?.(`Step failed: ${step.title}`, 'error');
        return;
      }
    }

    setPlan((p) => ({ ...p, status: 'COMPLETED' }));
    onNotify?.(`Completed: ${plan.title}`, 'success');
  };

  const handleApplyFixAndRetry = async () => {
    if (!diagnosis) return;
    const fixSteps = diagnosis.suggestedFixSteps.map((s, idx) => ({
      ...s,
      id: `${s.id}_${Date.now()}_${idx}`,
      enabled: true,
      status: 'PENDING' as const,
    }));
    const pendingRest = plan.steps.filter((s) => s.status === 'PENDING');
    const mergedSteps = [
      ...plan.steps.filter((s) => s.status === 'SUCCEEDED' || s.status === 'SKIPPED'),
      ...fixSteps,
      ...pendingRest,
    ];
    setPlan((p) => ({ ...p, steps: mergedSteps, status: 'RUNNING' }));
    await runStepsSequence([...fixSteps, ...pendingRest]);
  };

  const isRunning = plan.status === 'RUNNING';

  return (
    <div className="w-full rounded-xl border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-card)] p-3.5 text-xs space-y-3">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-0.5">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center gap-1 rounded bg-[var(--gvpl-accent-soft)] px-2 py-0.5 text-[10px] font-extrabold uppercase text-[var(--gvpl-accent)]">
              <Terminal className="h-3 w-3" />
              1-Tap Execution Plan
            </span>
            <span
              className={`rounded px-2 py-0.5 text-[10px] font-bold uppercase ${
                plan.status === 'COMPLETED'
                  ? 'bg-emerald-600 text-white'
                  : plan.status === 'FAILED' || plan.status === 'SELF_HEALING'
                    ? 'bg-rose-600 text-white'
                    : plan.status === 'RUNNING'
                      ? 'bg-amber-500 text-white'
                      : 'bg-slate-200 text-slate-700 dark:bg-slate-700 dark:text-slate-200'
              }`}
            >
              {plan.status.replace(/_/g, ' ')}
            </span>
          </div>
          <div className="text-sm font-extrabold text-[var(--gvpl-text)]">{plan.title}</div>
          <p className="text-[11px] text-[var(--gvpl-text-sec)]">{plan.summary}</p>
        </div>

        {hasCliSteps && isElectron && plan.status === 'AWAITING_APPROVAL' && (
          <button
            type="button"
            onClick={() => void handlePickFolder()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1.5 text-[11px] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <FolderOpen className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
            {workspacePath ? workspacePath.split(/[/\\]/).pop() : 'Choose Workspace Folder'}
          </button>
        )}
      </div>

      {/* Step Checklist */}
      <div className="space-y-1.5">
        {plan.steps.map((step, idx) => {
          const isEditing = editingStepId === step.id;
          return (
            <div
              key={step.id}
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-2 space-y-1.5"
            >
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2 min-w-0">
                  {plan.status === 'AWAITING_APPROVAL' ? (
                    <input
                      type="checkbox"
                      aria-label={`Include step ${step.title}`}
                      checked={step.enabled !== false}
                      onChange={(e) =>
                        setPlan((p) => ({
                          ...p,
                          steps: p.steps.map((s) =>
                            s.id === step.id ? { ...s, enabled: e.target.checked } : s
                          ),
                        }))
                      }
                    />
                  ) : step.status === 'RUNNING' ? (
                    <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-[var(--gvpl-accent)]" />
                  ) : step.status === 'SUCCEEDED' ? (
                    <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-emerald-600" />
                  ) : step.status === 'FAILED' ? (
                    <XCircle className="h-3.5 w-3.5 shrink-0 text-rose-600" />
                  ) : (
                    <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[var(--gvpl-text-meta)]" />
                  )}

                  <span className="truncate text-[11px] font-bold text-[var(--gvpl-text)]">
                    {idx + 1}. {step.title}
                  </span>
                </div>

                <div className="flex items-center gap-1.5 shrink-0">
                  <span className={`rounded px-1.5 py-0.5 font-mono text-[9px] font-extrabold ${RISK_STYLE[step.risk]}`}>
                    {step.risk}
                  </span>
                  {plan.status === 'AWAITING_APPROVAL' && (step.command || step.target || step.filePath || step.param) && (
                    <button
                      type="button"
                      onClick={() => setEditingStepId(isEditing ? null : step.id)}
                      className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
                    >
                      {isEditing ? 'Done' : 'Edit'}
                    </button>
                  )}
                </div>
              </div>

              {(step.command || step.target || step.filePath || isEditing) && (
                <div className="pl-5">
                  {isEditing ? (
                    (() => {
                      const editField: 'command' | 'filePath' | 'target' =
                        step.kind === 'CLI_COMMAND' || Boolean(step.command)
                          ? 'command'
                          : step.kind === 'WRITE_FILE' || step.kind === 'READ_FILE'
                            ? 'filePath'
                            : 'target';
                      const curVal =
                        editField === 'command'
                          ? step.command || ''
                          : editField === 'filePath'
                            ? step.filePath || ''
                            : step.target || '';
                      return (
                        <input
                          type="text"
                          value={curVal}
                          onChange={(e) => {
                            const val = e.target.value;
                            setPlan((p) => ({
                              ...p,
                              steps: p.steps.map((s) =>
                                s.id === step.id ? { ...s, [editField]: val } : s
                              ),
                            }));
                          }}
                          className="w-full rounded border border-[var(--gvpl-accent)] bg-[var(--gvpl-card)] px-2 py-1 font-mono text-[11px] text-[var(--gvpl-text)]"
                        />
                      );
                    })()
                  ) : (
                    <div className="truncate font-mono text-[10px] text-[var(--gvpl-text-meta)]">
                      {step.command
                        ? step.command.replace(/x-access-token:[^@]+@/g, 'x-access-token:***@')
                        : step.filePath
                          ? step.filePath
                          : `${step.target || ''}${step.param ? ` (${step.param})` : ''}`}
                    </div>
                  )}
                </div>
              )}
            </div>
          );
        })}
      </div>

      {/* Live Monospace Terminal Console */}
      {consoleLog && (
        <div className="rounded-lg border border-slate-800 bg-[#0B1120] p-2.5 text-slate-100">
          <div className="mb-1 flex items-center justify-between text-[10px] font-bold uppercase tracking-wider text-sky-400">
            <span className="inline-flex items-center gap-1">
              <Terminal className="h-3 w-3" /> Live Execution Output
            </span>
            <button
              type="button"
              onClick={() => {
                navigator.clipboard?.writeText(consoleLog).catch(() => {});
                onNotify?.('Console output copied.', 'info');
              }}
              className="inline-flex items-center gap-1 text-slate-400 hover:text-white"
            >
              <Copy className="h-3 w-3" /> Copy
            </button>
          </div>
          <pre className="max-h-52 overflow-auto whitespace-pre-wrap break-all font-mono text-[11px] leading-relaxed text-emerald-200">
            {consoleLog}
          </pre>
        </div>
      )}

      {/* Discovered LAN Devices Interactive Table */}
      {lanResult && lanResult.devices.length > 0 && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2.5 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex items-center gap-1.5 text-[11px] font-extrabold text-[var(--gvpl-text)]">
              <Wifi className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
              Connected Network Devices ({lanResult.devices.length}) — {lanResult.subnet}
            </div>
            {lanResult.routerAdminUrl && (
              <button
                type="button"
                onClick={() => {
                  if (window.gvplDesktop?.openExternal) {
                    window.gvplDesktop.openExternal(lanResult.routerAdminUrl);
                  } else {
                    window.open(lanResult.routerAdminUrl, '_blank', 'noopener,noreferrer');
                  }
                }}
                className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-accent)]"
              >
                <ExternalLink className="h-3 w-3" /> Open Router Admin ({lanResult.gatewayIp})
              </button>
            )}
          </div>

          <div className="max-h-52 overflow-auto">
            <table className="w-full text-left text-[11px]">
              <thead className="border-b border-[var(--gvpl-border)] text-[10px] uppercase text-[var(--gvpl-text-meta)]">
                <tr>
                  <th className="py-1 pr-2">IP</th>
                  <th className="py-1 pr-2">MAC</th>
                  <th className="py-1 pr-2">Role / Vendor</th>
                  <th className="py-1 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]/60">
                {lanResult.devices.map((dev) => (
                  <tr key={dev.ip}>
                    <td className="py-1.5 pr-2 font-mono font-bold tabular-nums text-[var(--gvpl-text)]">{dev.ip}</td>
                    <td className="py-1.5 pr-2 font-mono text-[10px] text-[var(--gvpl-text-sec)]">{dev.mac || '-'}</td>
                    <td className="py-1.5 pr-2 text-[var(--gvpl-text-sec)]">
                      <span className="font-semibold text-[var(--gvpl-text)]">{dev.role}</span> — {dev.vendorHint}
                    </td>
                    <td className="py-1.5 text-right">
                      {dev.role === 'SMART_TV' ? (
                        <button
                          type="button"
                          onClick={() => onAskAiForFollowup?.(`Open YouTube on TV ${dev.ip}`)}
                          className="inline-flex items-center gap-1 rounded bg-sky-600 px-2 py-0.5 text-[10px] font-bold text-white"
                        >
                          <Tv className="h-3 w-3" /> Cast YT
                        </button>
                      ) : dev.role !== 'ROUTER' && dev.role !== 'THIS_PC' ? (
                        <button
                          type="button"
                          onClick={() => {
                            if (dev.mac) navigator.clipboard?.writeText(dev.mac).catch(() => {});
                            setSelectedBlockDevice(dev);
                          }}
                          className="rounded border border-rose-400/50 bg-rose-500/10 px-2 py-0.5 text-[10px] font-bold text-rose-700 dark:text-rose-300"
                        >
                          Block / Remove
                        </button>
                      ) : null}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {selectedBlockDevice && (
            <div className="rounded-lg border border-amber-400/50 bg-amber-500/10 p-2.5 text-[11px] space-y-1.5">
              <div className="font-bold text-amber-800 dark:text-amber-200">
                Router MAC Block Helper for {selectedBlockDevice.ip} ({selectedBlockDevice.mac || 'MAC unavailable'})
              </div>
              <p className="text-[var(--gvpl-text-sec)]">
                Copied MAC address to clipboard. Open your Router Admin ({lanResult.routerAdminUrl || lanResult.gatewayIp}) -&gt; Access Control / MAC Filtering -&gt; Add &amp; Block this MAC to disconnect the device permanently.
              </p>
            </div>
          )}
        </div>
      )}

      {/* Smart TV Diagnostic & Troubleshooting Helper */}
      {tvReport && tvReport.tvs.length === 0 && (
        <div className="rounded-lg border border-amber-400/50 bg-amber-500/10 p-2.5 text-[11px] space-y-2">
          <div className="flex items-center gap-1.5 font-extrabold text-amber-800 dark:text-amber-200">
            <AlertTriangle className="h-3.5 w-3.5" />
            Smart TV Auto-Diagnostic Report ({tvReport.wifiConnected ? `Wi-Fi ${tvReport.localIp}` : 'No Wi-Fi'})
          </div>
          {tvReport.probableCauses.length > 0 && (
            <ul className="list-disc space-y-0.5 pl-4 text-[var(--gvpl-text-sec)]">
              {tvReport.probableCauses.map((c, idx) => (
                <li key={idx}>{c}</li>
              ))}
            </ul>
          )}
          <div className="font-bold text-[var(--gvpl-text)]">All Possible Fixes to Connect Your TV:</div>
          <ol className="list-decimal space-y-0.5 pl-4 text-[var(--gvpl-text-sec)]">
            {tvReport.troubleshootingSteps.map((s, idx) => (
              <li key={idx}>{s}</li>
            ))}
          </ol>
        </div>
      )}

      {/* Self-Healing Recovery Card */}
      {diagnosis && (
        <div className="rounded-lg border border-rose-400/50 bg-rose-500/10 p-3 space-y-2">
          <div className="flex items-start justify-between gap-2">
            <div>
              <div className="inline-flex items-center gap-1.5 font-extrabold text-rose-700 dark:text-rose-300">
                <Wrench className="h-3.5 w-3.5" />
                Self-Healing Diagnosis: {diagnosis.summary}
              </div>
              <p className="mt-0.5 text-[11px] text-[var(--gvpl-text-sec)]">{diagnosis.rootCause}</p>
            </div>
            <button
              type="button"
              disabled={isRunning}
              onClick={() => void handleApplyFixAndRetry()}
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-3 py-1.5 text-[11px] font-bold text-white hover:bg-emerald-700"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              {diagnosis.suggestedFixTitle}
            </button>
          </div>
          {diagnosis.onlineReferences && diagnosis.onlineReferences.length > 0 && (
            <div className="space-y-1 border-t border-rose-300/30 pt-2">
              <div className="text-[10px] font-bold uppercase text-[var(--gvpl-text-meta)]">Live Online Solutions Found:</div>
              {diagnosis.onlineReferences.slice(0, 3).map((ref, idx) => (
                <a
                  key={idx}
                  href={ref.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="block truncate text-[11px] font-semibold text-[var(--gvpl-accent)] hover:underline"
                >
                  [{ref.source}] {ref.title}
                </a>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Footer Approval / Action Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
        {plan.status === 'AWAITING_APPROVAL' ? (
          <button
            type="button"
            disabled={isRunning}
            onClick={() => void runStepsSequence(plan.steps)}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-2 text-[11px] font-extrabold text-white hover:opacity-95"
          >
            <Play className="h-3.5 w-3.5" />
            Approve &amp; Run Plan
          </button>
        ) : (
          <button
            type="button"
            disabled={isRunning}
            onClick={() => void runStepsSequence(plan.steps.map((s) => ({ ...s, status: 'PENDING' })))}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-[11px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Re-run Plan
          </button>
        )}
        <span className="inline-flex items-center gap-1 text-[10px] text-[var(--gvpl-text-meta)]">
          <ShieldCheck className="h-3.5 w-3.5" />
          Supervised approval gate active
        </span>
      </div>
    </div>
  );
};
