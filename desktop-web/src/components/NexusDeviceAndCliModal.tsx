import React, { useEffect, useState } from 'react';
import {
  CheckCircle2,
  FolderOpen,
  GitBranch,
  Globe,
  KeyRound,
  Loader2,
  PhoneCall,
  Play,
  RefreshCw,
  Search,
  Terminal,
  Tv,
  Wifi,
  Wrench,
  X,
} from 'lucide-react';
import {
  isElectronNexusAvailable,
  type LanScanResult,
  type OnlineSearchResult,
  type TvDiagnosticReport,
} from '../lib/nexusAgentTypes';
import {
  clearGithubTokenInVault,
  GITHUB_PAT_GUIDE_URL,
  loadNexusVault,
  maskSecretToken,
  saveNexusVault,
} from '../lib/nexusAgentVault';
import {
  listGithubRepos,
  runOnlineResearch,
  verifyGithubToken,
  type GithubRepoSummary,
} from '../lib/nexusOnlineAndGithub';
import { executeSingleNexusStep } from '../lib/nexusAgentOrchestrator';

type HubTab = 'CLI_WORKSPACE' | 'GITHUB_HUB' | 'LAN_AND_TV' | 'OS_CONTROLS';

export interface NexusDeviceAndCliModalProps {
  open: boolean;
  onClose: () => void;
  userScope?: string;
  onSendPromptToChat: (prompt: string) => void;
  onNotify: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

export const NexusDeviceAndCliModal: React.FC<NexusDeviceAndCliModalProps> = ({
  open,
  onClose,
  userScope,
  onSendPromptToChat,
  onNotify,
}) => {
  const [tab, setTab] = useState<HubTab>('CLI_WORKSPACE');
  const [workspacePath, setWorkspacePath] = useState(() => loadNexusVault(userScope).preferredWorkspacePath || '');
  const [toolsInfo, setToolsInfo] = useState<Record<string, { available: boolean; version: string }>>({});
  const [cliCommand, setCliCommand] = useState('node -v && npm -v && git --version');
  const [cliLog, setCliLog] = useState('');
  const [cliRunning, setCliRunning] = useState(false);

  const [githubTokenInput, setGithubTokenInput] = useState('');
  const [githubUser, setGithubUser] = useState(() => loadNexusVault(userScope).githubUsername || '');
  const [githubRepos, setGithubRepos] = useState<GithubRepoSummary[]>([]);
  const [repoUrlInput, setRepoUrlInput] = useState('');
  const [loadingGh, setLoadingGh] = useState(false);

  const [lanResult, setLanResult] = useState<LanScanResult | null>(null);
  const [tvReport, setTvReport] = useState<TvDiagnosticReport | null>(null);
  const [tvVideoQuery, setTvVideoQuery] = useState('');
  const [scanningNet, setScanningNet] = useState(false);

  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<OnlineSearchResult[]>([]);
  const [searchingWeb, setSearchingWeb] = useState(false);

  const [callInput, setCallInput] = useState('');
  const [appInput, setAppInput] = useState('WhatsApp');
  const [hotspotPass, setHotspotPass] = useState('');
  const [wifiStatusText, setWifiStatusText] = useState('');

  const isElectron = isElectronNexusAvailable();
  const vault = loadNexusVault(userScope);

  useEffect(() => {
    if (!open) return;
    const latestVault = loadNexusVault(userScope);
    setGithubUser(latestVault.githubUsername || '');
    if (latestVault.preferredWorkspacePath) {
      setWorkspacePath(latestVault.preferredWorkspacePath);
    }
    if (!isElectron) return;
    window.gvplDesktop?.nexus?.getWorkspaceInfo().then((info) => {
      if (info.ok) {
        if (!latestVault.preferredWorkspacePath && !workspacePath && info.defaultWorkspace) {
          setWorkspacePath(info.defaultWorkspace);
        }
        if (info.tools) setToolsInfo(info.tools);
      }
    }).catch(() => {});
  }, [open, isElectron, userScope]);

  if (!open) return null;

  const handleRunCli = async () => {
    if (!cliCommand.trim() || cliRunning) return;
    setCliRunning(true);
    setCliLog(`$ ${cliCommand}\n`);
    const res = await executeSingleNexusStep({
      step: {
        id: 'hub_cli',
        kind: 'CLI_COMMAND',
        title: 'Run CLI Command',
        risk: 'SYSTEM',
        command: cliCommand.trim(),
        status: 'RUNNING',
      },
      workspacePath: workspacePath || undefined,
      userScope,
      onLogChunk: (chunk) => setCliLog((prev) => (prev + chunk).slice(-14000)),
    });
    setCliRunning(false);
    if (!res.ok) {
      setCliLog((prev) => `${prev}\n[Exit ${res.exitCode}] ${res.diagnosis?.summary || ''}`);
    }
  };

  const handleConnectGithub = async () => {
    const clean = githubTokenInput.trim();
    if (!clean) return;
    setLoadingGh(true);
    const ver = await verifyGithubToken(clean);
    if (!ver.ok) {
      setLoadingGh(false);
      onNotify(ver.error || 'GitHub verification failed.', 'error');
      return;
    }
    saveNexusVault({ githubToken: clean, githubUsername: ver.login || '' }, userScope);
    setGithubUser(ver.login || '');
    setGithubTokenInput('');
    const repos = await listGithubRepos(clean);
    if (repos.ok) setGithubRepos(repos.repos);
    setLoadingGh(false);
    onNotify(`Connected GitHub as @${ver.login}`, 'success');
  };

  const handleLoadRepos = async () => {
    const tok = loadNexusVault(userScope).githubToken;
    if (!tok) {
      onNotify('Save a GitHub token first.', 'error');
      return;
    }
    setLoadingGh(true);
    const res = await listGithubRepos(tok);
    setLoadingGh(false);
    if (res.ok) {
      setGithubRepos(res.repos);
    } else {
      onNotify(res.error || 'Could not load repos.', 'error');
    }
  };

  const handleScanLan = async () => {
    setScanningNet(true);
    const res = await executeSingleNexusStep({
      step: { id: 'hub_lan', kind: 'LAN_SCAN', title: 'LAN Scan', risk: 'SAFE', status: 'RUNNING' },
      userScope,
    });
    if (res.lanResult) setLanResult(res.lanResult);
    setScanningNet(false);
    if (!res.ok) onNotify(res.output, 'error');
  };

  const handleDiscoverTv = async () => {
    setScanningNet(true);
    const res = await executeSingleNexusStep({
      step: { id: 'hub_tv', kind: 'TV_DISCOVER', title: 'TV Discover', risk: 'SAFE', status: 'RUNNING' },
      userScope,
    });
    if (res.tvReport) setTvReport(res.tvReport);
    setScanningNet(false);
  };

  const handleLaunchTvYoutube = async (targetIp?: string) => {
    setScanningNet(true);
    const res = await executeSingleNexusStep({
      step: {
        id: 'hub_tv_yt',
        kind: 'TV_OPEN_YOUTUBE',
        title: 'Launch YouTube on TV',
        risk: 'SYSTEM',
        target: targetIp,
        param: tvVideoQuery.trim() || undefined,
        status: 'RUNNING',
      },
      userScope,
    });
    if (res.tvReport) setTvReport(res.tvReport);
    setScanningNet(false);
    onNotify(res.output.split('\n')[0] || (res.ok ? 'YouTube launched.' : 'TV launch failed.'), res.ok ? 'success' : 'error');
  };

  const handleOnlineSearch = async () => {
    if (!searchQuery.trim() || searchingWeb) return;
    setSearchingWeb(true);
    const res = await runOnlineResearch(searchQuery.trim(), 'ALL');
    setSearchResults(res.results);
    setSearchingWeb(false);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-3 sm:p-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Nexus CLI, GitHub & Smart Device Control Center"
        className="flex max-h-[90vh] w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl"
      >
        <div className="flex items-center justify-between gap-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--gvpl-accent)] text-white">
              <Terminal className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-extrabold text-[var(--gvpl-text)]">
                Nexus CLI, GitHub &amp; Smart Device Control Center
              </h2>
              <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                {isElectron
                  ? 'Electron Native Runtime Active — Full Workspace CLI, LAN Discovery & TV Casting Ready'
                  : 'Web Browser Mode — GitHub/Online Research Ready (Open Desktop App or Android for Native Shell & LAN)'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Nexus Control Center"
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Navigation Tabs */}
        <div className="flex flex-wrap gap-1.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-2.5 text-xs font-bold">
          {(
            [
              { id: 'CLI_WORKSPACE', label: 'CLI & Online Search', icon: Terminal },
              { id: 'GITHUB_HUB', label: 'GitHub & Repo Setup', icon: GitBranch },
              { id: 'LAN_AND_TV', label: 'Network & Smart TV', icon: Wifi },
              { id: 'OS_CONTROLS', label: 'Call, Apps & Hotspot', icon: PhoneCall },
            ] as const
          ).map((t) => {
            const Icon = t.icon;
            const active = tab === t.id;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 transition-colors ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {t.label}
              </button>
            );
          })}
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-5 text-xs space-y-4">
          {tab === 'CLI_WORKSPACE' && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
                <div>
                  <div className="font-bold text-[var(--gvpl-text)]">Approved Workspace Folder</div>
                  <div className="font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                    {workspacePath || 'Default Home Workspace (~/.gvpl-nexus-workspace)'}
                  </div>
                </div>
                {isElectron && (
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await window.gvplDesktop?.nexus?.pickFolder();
                      if (res?.ok && res.path) {
                        setWorkspacePath(res.path);
                        saveNexusVault({ preferredWorkspacePath: res.path }, userScope);
                      }
                    }}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <FolderOpen className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" /> Change Folder
                  </button>
                )}
              </div>

              {Object.keys(toolsInfo).length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {Object.entries(toolsInfo).map(([name, info]) => (
                    <span
                      key={name}
                      className={`rounded-full px-2.5 py-1 text-[10px] font-bold ${
                        info.available
                          ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                          : 'bg-slate-200 text-slate-600 dark:bg-slate-800 dark:text-slate-400'
                      }`}
                    >
                      {name}: {info.available ? info.version : 'Not found'}
                    </span>
                  ))}
                </div>
              )}

              <div className="flex gap-2">
                <input
                  type="text"
                  value={cliCommand}
                  onChange={(e) => setCliCommand(e.target.value)}
                  placeholder="Enter command (e.g., git status, npm install, python script.py)..."
                  className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 font-mono text-xs text-[var(--gvpl-text)]"
                />
                <button
                  type="button"
                  disabled={cliRunning}
                  onClick={() => void handleRunCli()}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-4 py-2 font-bold text-white disabled:opacity-50"
                >
                  {cliRunning ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
                  Run Command
                </button>
              </div>

              {cliLog && (
                <pre className="max-h-56 overflow-auto rounded-xl border border-slate-800 bg-[#0B1120] p-3 font-mono text-[11px] text-emerald-200">
                  {cliLog}
                </pre>
              )}

              {/* Live Online Technical Search */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="inline-flex items-center gap-1.5 font-extrabold text-[var(--gvpl-text)]">
                  <Globe className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
                  Online Technical &amp; Package Lookup (GitHub / npm / StackOverflow / Web)
                </div>
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Search error message, npm package, or GitHub repo..."
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    disabled={searchingWeb}
                    onClick={() => void handleOnlineSearch()}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-3 py-1.5 font-bold text-[var(--gvpl-accent)]"
                  >
                    {searchingWeb ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Search className="h-3.5 w-3.5" />}
                    Search Online
                  </button>
                </div>
                {searchResults.length > 0 && (
                  <div className="space-y-1.5 pt-1">
                    {searchResults.map((r, i) => (
                      <a
                        key={i}
                        href={r.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="block rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2 hover:border-[var(--gvpl-accent)]"
                      >
                        <div className="font-bold text-[var(--gvpl-accent)]">
                          [{r.source}] {r.title}
                        </div>
                        <div className="text-[11px] text-[var(--gvpl-text-sec)]">{r.snippet}</div>
                      </a>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          {tab === 'GITHUB_HUB' && (
            <div className="space-y-4">
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="inline-flex items-center gap-1.5 font-extrabold text-[var(--gvpl-text)]">
                    <KeyRound className="h-4 w-4 text-[var(--gvpl-accent)]" />
                    GitHub Personal Access Token (Device-Local Only)
                  </div>
                  {vault.githubToken && (
                    <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-[10px] font-bold text-emerald-700 dark:text-emerald-300">
                      <CheckCircle2 className="h-3 w-3" />
                      {githubUser ? `@${githubUser}` : 'Token Saved'} ({maskSecretToken(vault.githubToken)})
                    </span>
                  )}
                </div>

                <div className="flex flex-wrap gap-2">
                  <input
                    type="password"
                    value={githubTokenInput}
                    onChange={(e) => setGithubTokenInput(e.target.value)}
                    placeholder="Paste ghp_... or github_pat_..."
                    className="flex-1 min-w-[240px] rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    disabled={loadingGh}
                    onClick={() => void handleConnectGithub()}
                    className="rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 font-bold text-white"
                  >
                    Verify &amp; Save Token
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (window.gvplDesktop?.openExternal) {
                        window.gvplDesktop.openExternal(GITHUB_PAT_GUIDE_URL);
                      } else {
                        window.open(GITHUB_PAT_GUIDE_URL, '_blank', 'noopener,noreferrer');
                      }
                    }}
                    className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 font-bold text-[var(--gvpl-text)]"
                  >
                    Create GitHub Token
                  </button>
                  {vault.githubToken && (
                    <button
                      type="button"
                      onClick={() => {
                        clearGithubTokenInVault(userScope);
                        setGithubUser('');
                        setGithubRepos([]);
                        onNotify('GitHub token cleared from local device storage.', 'info');
                      }}
                      className="rounded-lg border border-rose-300 bg-rose-50 px-3 py-1.5 font-bold text-rose-700"
                    >
                      Disconnect
                    </button>
                  )}
                </div>
              </div>

              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 space-y-2.5">
                <div className="font-extrabold text-[var(--gvpl-text)]">
                  Install &amp; Auto-Setup Any GitHub Repo (Step-by-Step With Self-Healing)
                </div>
                <div className="flex flex-wrap gap-2">
                  <input
                    type="text"
                    value={repoUrlInput}
                    onChange={(e) => setRepoUrlInput(e.target.value)}
                    placeholder="https://github.com/owner/repo or owner/repo"
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      if (!repoUrlInput.trim()) return;
                      onClose();
                      onSendPromptToChat(`Install and run repo ${repoUrlInput.trim()}`);
                    }}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 font-bold text-white"
                  >
                    <Wrench className="h-3.5 w-3.5" /> Prepare Setup Plan
                  </button>
                  {vault.githubToken && (
                    <button
                      type="button"
                      disabled={loadingGh}
                      onClick={() => void handleLoadRepos()}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 font-bold text-[var(--gvpl-text)]"
                    >
                      <RefreshCw className="h-3.5 w-3.5" /> Load My Repos
                    </button>
                  )}
                </div>

                {githubRepos.length > 0 && (
                  <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                    {githubRepos.map((repo) => (
                      <button
                        key={repo.fullName}
                        type="button"
                        onClick={() => {
                          onClose();
                          onSendPromptToChat(`Install and run repo ${repo.htmlUrl}`);
                        }}
                        className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2.5 text-left hover:border-[var(--gvpl-accent)]"
                      >
                        <div className="font-bold text-[var(--gvpl-accent)]">
                          {repo.fullName} ({repo.isPrivate ? 'Private' : 'Public'})
                        </div>
                        <div className="truncate text-[11px] text-[var(--gvpl-text-sec)]">
                          {repo.language} — {repo.description || 'Tap to generate 1-tap setup plan'}
                        </div>
                      </button>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          {tab === 'LAN_AND_TV' && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  disabled={scanningNet}
                  onClick={() => void handleScanLan()}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-2 font-bold text-white"
                >
                  {scanningNet ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Wifi className="h-3.5 w-3.5" />}
                  Scan Connected Devices
                </button>
                <button
                  type="button"
                  disabled={scanningNet}
                  onClick={() => void handleDiscoverTv()}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-3.5 py-2 font-bold text-[var(--gvpl-accent)]"
                >
                  <Tv className="h-3.5 w-3.5" /> Find Smart TVs
                </button>
              </div>

              <div className="flex flex-wrap items-center gap-2 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3">
                <input
                  type="text"
                  value={tvVideoQuery}
                  onChange={(e) => setTvVideoQuery(e.target.value)}
                  placeholder="Optional YouTube video or search query..."
                  className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-xs text-[var(--gvpl-text)]"
                />
                <button
                  type="button"
                  disabled={scanningNet}
                  onClick={() => void handleLaunchTvYoutube(tvReport?.tvs[0]?.ip)}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-rose-600 px-3.5 py-1.5 font-bold text-white"
                >
                  <Play className="h-3.5 w-3.5" /> Open YouTube on TV
                </button>
              </div>

              {lanResult && (
                <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                  <div className="font-bold text-[var(--gvpl-text)]">
                    LAN Devices ({lanResult.devices.length}) — Subnet: {lanResult.subnet || '-'} | Gateway: {lanResult.gatewayIp || '-'}
                  </div>
                  {lanResult.devices.map((d) => (
                    <div key={d.ip} className="flex items-center justify-between rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5">
                      <div>
                        <span className="font-mono font-bold text-[var(--gvpl-text)]">{d.ip}</span>
                        <span className="ml-2 text-[var(--gvpl-text-sec)]">{d.mac || 'No MAC'} — {d.vendorHint}</span>
                      </div>
                      <span className="rounded bg-slate-200 px-2 py-0.5 text-[10px] font-bold text-slate-700 dark:bg-slate-800 dark:text-slate-200">
                        {d.role}
                      </span>
                    </div>
                  ))}
                </div>
              )}

              {tvReport && (
                <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                  <div className="font-bold text-[var(--gvpl-text)]">
                    Smart TVs Found: {tvReport.tvs.length} (SSDP Responses: {tvReport.ssdpPacketCount})
                  </div>
                  {tvReport.tvs.map((t) => (
                    <div key={t.ip} className="flex items-center justify-between rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2">
                      <div>
                        <div className="font-bold text-[var(--gvpl-text)]">{t.friendlyName} ({t.ip})</div>
                        <div className="text-[11px] text-[var(--gvpl-text-sec)]">{t.manufacturer} — YouTube: {t.youtubeStatus}</div>
                      </div>
                      <button
                        type="button"
                        onClick={() => void handleLaunchTvYoutube(t.ip)}
                        className="rounded bg-sky-600 px-3 py-1 font-bold text-white"
                      >
                        Launch YouTube
                      </button>
                    </div>
                  ))}
                  {tvReport.tvs.length === 0 && (
                    <ol className="list-decimal space-y-1 pl-4 text-[11px] text-[var(--gvpl-text-sec)]">
                      {tvReport.troubleshootingSteps.map((s, i) => (
                        <li key={i}>{s}</li>
                      ))}
                    </ol>
                  )}
                </div>
              )}
            </div>
          )}

          {tab === 'OS_CONTROLS' && (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="font-extrabold text-[var(--gvpl-text)]">Quick Phone Call (Dialer)</div>
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={callInput}
                    onChange={(e) => setCallInput(e.target.value)}
                    placeholder="Contact name or phone number..."
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      if (!callInput.trim()) return;
                      onClose();
                      onSendPromptToChat(`Call ${callInput.trim()}`);
                    }}
                    className="rounded-lg bg-[var(--gvpl-accent)] px-3 py-1.5 font-bold text-white"
                  >
                    Prepare Call
                  </button>
                </div>
              </div>

              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="font-extrabold text-[var(--gvpl-text)]">Open Application</div>
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={appInput}
                    onChange={(e) => setAppInput(e.target.value)}
                    placeholder="WhatsApp, Chrome, VSCode, Terminal..."
                    className="flex-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await executeSingleNexusStep({
                        step: { id: 'os_app', kind: 'OS_OPEN_APP', title: 'Open App', risk: 'SAFE', target: appInput.trim(), status: 'RUNNING' },
                        userScope,
                      });
                      onNotify(res.output, res.ok ? 'success' : 'error');
                    }}
                    className="rounded-lg bg-[var(--gvpl-accent)] px-3 py-1.5 font-bold text-white"
                  >
                    Launch
                  </button>
                </div>
              </div>

              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2 sm:col-span-2">
                <div className="font-extrabold text-[var(--gvpl-text)]">Wi-Fi &amp; Hotspot Control</div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await window.gvplDesktop?.nexus?.osAction({ kind: 'WIFI_HOTSPOT_STATUS', target: '' });
                      setWifiStatusText(res?.output || res?.error || 'Status unavailable in browser mode.');
                    }}
                    className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 font-bold text-[var(--gvpl-text)]"
                  >
                    Check Wi-Fi Status
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      onClose();
                      onSendPromptToChat('Turn Wi-Fi ON');
                    }}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 font-bold text-white"
                  >
                    Wi-Fi ON Plan
                  </button>
                  <input
                    type="password"
                    value={hotspotPass}
                    onChange={(e) => setHotspotPass(e.target.value)}
                    placeholder="New hotspot passphrase (min 8 chars)..."
                    className="flex-1 min-w-[200px] rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      onClose();
                      onSendPromptToChat(
                        hotspotPass.trim().length >= 8
                          ? `Update hotspot password to ${hotspotPass.trim()}`
                          : 'Change hotspot password'
                      );
                    }}
                    className="rounded-lg bg-amber-600 px-3 py-1.5 font-bold text-white"
                  >
                    Update Hotspot
                  </button>
                </div>
                {wifiStatusText && (
                  <pre className="max-h-36 overflow-auto rounded-lg bg-[#0B1120] p-2.5 font-mono text-[11px] text-slate-200">
                    {wifiStatusText}
                  </pre>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
