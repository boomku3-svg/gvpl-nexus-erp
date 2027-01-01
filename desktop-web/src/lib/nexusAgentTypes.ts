export type NexusStepKind =
  | 'CLI_COMMAND'
  | 'WRITE_FILE'
  | 'READ_FILE'
  | 'GITHUB_INSPECT'
  | 'ONLINE_SEARCH'
  | 'LAN_SCAN'
  | 'TV_DISCOVER'
  | 'TV_OPEN_YOUTUBE'
  | 'OS_OPEN_APP'
  | 'OS_CALL'
  | 'OS_WIFI_HOTSPOT';

export type NexusRiskLevel = 'SAFE' | 'INSTALL' | 'WRITE' | 'SYSTEM';

export type NexusStepStatus = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'SKIPPED';

export interface NexusClarifyField {
  key: string;
  label: string;
  placeholder?: string;
  type: 'text' | 'password' | 'select';
  required?: boolean;
  defaultValue?: string;
  options?: string[];
  helperText?: string;
}

export interface NexusClarifyRequest {
  id: string;
  title: string;
  rationale: string;
  guideTitle?: string;
  guideUrl?: string;
  guideSteps?: string[];
  fields: NexusClarifyField[];
  resumePromptTemplate?: string;
  storeKeyTarget?: 'GITHUB_TOKEN' | 'WORKSPACE_PATH' | 'ROUTER_URL';
}

export interface NexusPlanStep {
  id: string;
  kind: NexusStepKind;
  title: string;
  description?: string;
  risk: NexusRiskLevel;
  enabled?: boolean;
  command?: string;
  cwd?: string;
  filePath?: string;
  fileContent?: string;
  target?: string;
  param?: string;
  status: NexusStepStatus;
  outputLog?: string;
  exitCode?: number | null;
}

export interface NexusErrorDiagnosis {
  summary: string;
  rootCause: string;
  suggestedFixTitle: string;
  suggestedFixSteps: NexusPlanStep[];
  onlineReferences?: OnlineSearchResult[];
}

export interface NexusPlan {
  id: string;
  title: string;
  summary: string;
  repoUrl?: string;
  workspacePath?: string;
  autoHealEnabled: boolean;
  status: 'AWAITING_APPROVAL' | 'RUNNING' | 'SELF_HEALING' | 'COMPLETED' | 'FAILED';
  steps: NexusPlanStep[];
  diagnosis?: NexusErrorDiagnosis | null;
}

export interface LanDevice {
  ip: string;
  mac: string;
  vendorHint: string;
  role: 'ROUTER' | 'SMART_TV' | 'THIS_PC' | 'DEVICE';
  openPorts: number[];
  isReachable: boolean;
  supportsDial?: boolean;
  supportsAdb?: boolean;
}

export interface LanScanResult {
  ok: boolean;
  localIp: string;
  subnet: string;
  gatewayIp: string;
  routerAdminUrl: string;
  devices: LanDevice[];
  scannedAt?: string;
  error?: string;
  bridgeUnavailable?: boolean;
}

export interface SmartTvDevice {
  ip: string;
  friendlyName: string;
  manufacturer: string;
  modelName?: string;
  applicationUrl: string;
  youtubeStatus: string;
  supportsDial: boolean;
  supportsAdb: boolean;
}

export interface TvDiagnosticReport {
  ok: boolean;
  wifiConnected: boolean;
  localIp: string;
  subnet: string;
  gatewayIp: string;
  ssdpPacketCount: number;
  tvs: SmartTvDevice[];
  probableCauses: string[];
  troubleshootingSteps: string[];
  error?: string;
  bridgeUnavailable?: boolean;
}

export interface OnlineSearchResult {
  source: string;
  title: string;
  url: string;
  snippet: string;
}

export interface RepoSetupRecipe {
  detectedStacks: string[];
  installCommands: Array<{ title: string; command: string; risk: NexusRiskLevel }>;
  startCommand?: { title: string; command: string };
  testCommand?: { title: string; command: string };
  notes: string[];
}

declare global {
  interface Window {
    gvplDesktop?: {
      platform: string;
      arch: string;
      openExternal: (url: string) => void;
      fetchJson: (url: string) => Promise<{ ok: boolean; status: number; data?: unknown; error?: string }>;
      lookupGstin?: (params: { gstin: string; apiKey?: string }) => Promise<{
        ok: boolean;
        status?: number;
        source?: string;
        data?: Record<string, unknown>;
        error?: string;
      }>;
      streamPost?: (...args: unknown[]) => unknown;
      openApiPortal?: (params: { url: string; email?: string; providerLabel?: string }) => Promise<{ ok: boolean; mode?: string; error?: string }>;
      onApiPortalClosed?: (cb: (data: { url?: string }) => void) => () => void;
      nexus?: {
        getWorkspaceInfo: () => Promise<{
          ok: boolean;
          defaultWorkspace: string;
          approvedWorkspaces: string[];
          platform: string;
          arch: string;
          interfaces: Array<{ name: string; address: string; netmask: string; mac: string; subnetPrefix: string }>;
          tools: Record<string, { available: boolean; version: string }>;
        }>;
        pickFolder: () => Promise<{ ok: boolean; canceled?: boolean; path?: string }>;
        fsList: (params: { path?: string; cwd?: string }) => Promise<{
          ok: boolean;
          cwd?: string;
          entries?: Array<{ name: string; isDir: boolean; path: string }>;
          error?: string;
        }>;
        fsRead: (params: { path: string; cwd?: string }) => Promise<{ ok: boolean; path?: string; content?: string; error?: string }>;
        fsWrite: (params: { path: string; content: string; cwd?: string }) => Promise<{ ok: boolean; path?: string; bytes?: number; error?: string }>;
        execCommand: (
          params: { command: string; cwd?: string; timeoutMs?: number; scrubSecrets?: string[] },
          handlers: {
            onData?: (stream: 'stdout' | 'stderr', chunk: string) => void;
            onDone?: (res: { code: number; signal: string | null; error?: string; durationMs: number }) => void;
          }
        ) => { cancel: () => void };
        lanScan: (params?: { activeSweep?: boolean }) => Promise<LanScanResult>;
        discoverTvs: () => Promise<TvDiagnosticReport>;
        openYoutubeOnTv: (params?: {
          targetIp?: string;
          applicationUrl?: string;
          videoQuery?: string;
          videoId?: string;
        }) => Promise<{
          ok: boolean;
          methodUsed?: string;
          tv?: SmartTvDevice;
          message?: string;
          error?: string;
          report?: TvDiagnosticReport;
        }>;
        osAction: (params: {
          kind: 'OPEN_APP' | 'OPEN_CALL' | 'WIFI_HOTSPOT_STATUS' | 'WIFI_CONTROL';
          target: string;
          param?: string;
        }) => Promise<{ ok: boolean; message?: string; output?: string; error?: string }>;
        webSearch: (params: { query: string; source?: string }) => Promise<{
          ok: boolean;
          query?: string;
          results: OnlineSearchResult[];
          error?: string;
        }>;
      };
      secureStorage?: {
        isAvailable: () => boolean;
        getItem: (key: string) => string;
        setItem: (key: string, value: string) => boolean;
        removeItem: (key: string) => boolean;
      };
    };
  }
}

export function isElectronNexusAvailable(): boolean {
  return typeof window !== 'undefined' && typeof window.gvplDesktop?.nexus?.execCommand === 'function';
}

export function stripNexusStructuredTagsForStreaming(raw: string): string {
  const markers = ['<NEXUS_CLARIFY', '<NEXUS_PLAN', '<ACTIONS', '<FOLLOWUPS'];
  let cutAt = -1;
  const upper = raw.toUpperCase();
  for (const m of markers) {
    const idx = upper.indexOf(m);
    if (idx >= 0 && (cutAt === -1 || idx < cutAt)) {
      cutAt = idx;
    }
  }
  return (cutAt >= 0 ? raw.slice(0, cutAt) : raw).trim();
}

export function parseNexusAgentBlocks(rawText: string): {
  cleanText: string;
  clarify?: NexusClarifyRequest;
  plan?: NexusPlan;
} {
  let cleanText = rawText;
  let clarify: NexusClarifyRequest | undefined;
  let plan: NexusPlan | undefined;

  const clarifyMatch = cleanText.match(/<NEXUS_CLARIFY>([\s\S]*?)<\/NEXUS_CLARIFY>/i);
  if (clarifyMatch) {
    cleanText = cleanText.replace(clarifyMatch[0], '').trim();
    try {
      const obj = JSON.parse(clarifyMatch[1].trim()) as Partial<NexusClarifyRequest>;
      if (obj && typeof obj.title === 'string' && Array.isArray(obj.fields) && obj.fields.length > 0) {
        clarify = {
          id: obj.id || `clarify_${Date.now()}`,
          title: obj.title.trim(),
          rationale: String(obj.rationale || 'Additional details are required before executing.'),
          guideTitle: obj.guideTitle ? String(obj.guideTitle) : undefined,
          guideUrl: obj.guideUrl ? String(obj.guideUrl) : undefined,
          guideSteps: Array.isArray(obj.guideSteps) ? obj.guideSteps.map((s) => String(s)) : undefined,
          storeKeyTarget: obj.storeKeyTarget,
          resumePromptTemplate: obj.resumePromptTemplate ? String(obj.resumePromptTemplate) : undefined,
          fields: obj.fields.map((f, idx) => ({
            key: String(f.key || `field_${idx}`),
            label: String(f.label || `Input ${idx + 1}`),
            placeholder: f.placeholder ? String(f.placeholder) : undefined,
            type: f.type === 'password' || f.type === 'select' ? f.type : 'text',
            required: f.required !== false,
            defaultValue: f.defaultValue ? String(f.defaultValue) : '',
            options: Array.isArray(f.options) ? f.options.map((o) => String(o)) : undefined,
            helperText: f.helperText ? String(f.helperText) : undefined,
          })),
        };
      }
    } catch {
      // ignore malformed clarify JSON
    }
  }

  const planMatch = cleanText.match(/<NEXUS_PLAN>([\s\S]*?)<\/NEXUS_PLAN>/i);
  if (planMatch) {
    cleanText = cleanText.replace(planMatch[0], '').trim();
    try {
      const obj = JSON.parse(planMatch[1].trim()) as Partial<NexusPlan>;
      if (obj && Array.isArray(obj.steps) && obj.steps.length > 0) {
        plan = {
          id: obj.id || `plan_${Date.now()}`,
          title: String(obj.title || 'Execution Plan'),
          summary: String(obj.summary || 'Review steps below and approve to execute.'),
          repoUrl: obj.repoUrl ? String(obj.repoUrl) : undefined,
          workspacePath: obj.workspacePath ? String(obj.workspacePath) : undefined,
          autoHealEnabled: obj.autoHealEnabled !== false,
          status: 'AWAITING_APPROVAL',
          steps: obj.steps.map((s, idx) => ({
            id: String(s.id || `step_${idx + 1}`),
            kind: s.kind || 'CLI_COMMAND',
            title: String(s.title || `Step ${idx + 1}`),
            description: s.description ? String(s.description) : undefined,
            risk: s.risk || (s.kind === 'WRITE_FILE' ? 'WRITE' : s.kind === 'CLI_COMMAND' ? 'INSTALL' : 'SAFE'),
            enabled: s.enabled !== false,
            command: s.command ? String(s.command) : undefined,
            cwd: s.cwd ? String(s.cwd) : undefined,
            filePath: s.filePath ? String(s.filePath) : undefined,
            fileContent: s.fileContent !== undefined ? String(s.fileContent) : undefined,
            target: s.target ? String(s.target) : undefined,
            param: s.param ? String(s.param) : undefined,
            status: 'PENDING',
          })),
        };
      }
    } catch {
      // ignore malformed plan JSON
    }
  }

  return { cleanText, clarify, plan };
}

export function analyzeRepoManifests(files: Record<string, string>): RepoSetupRecipe {
  const detectedStacks: string[] = [];
  const installCommands: Array<{ title: string; command: string; risk: NexusRiskLevel }> = [];
  let startCommand: { title: string; command: string } | undefined;
  let testCommand: { title: string; command: string } | undefined;
  const notes: string[] = [];

  if (files['package.json']) {
    detectedStacks.push('Node.js / JavaScript');
    installCommands.push({ title: 'Install Node dependencies', command: 'npm install', risk: 'INSTALL' });
    try {
      const pkg = JSON.parse(files['package.json']) as { scripts?: Record<string, string> };
      const scripts = pkg.scripts || {};
      if (scripts.build) {
        installCommands.push({ title: 'Verify build', command: 'npm run build', risk: 'SAFE' });
      }
      if (scripts.start) {
        startCommand = { title: 'Start application', command: 'npm start' };
      } else if (scripts.dev) {
        startCommand = { title: 'Run dev server', command: 'npm run dev' };
      }
      if (scripts.test && !scripts.test.includes('no test specified')) {
        testCommand = { title: 'Run test suite', command: 'npm test' };
      }
    } catch {
      notes.push('Could not parse package.json scripts; inspect manually after clone.');
    }
  }

  if (files['requirements.txt'] || files['pyproject.toml']) {
    detectedStacks.push('Python');
    if (files['requirements.txt']) {
      installCommands.push({ title: 'Install Python requirements', command: 'pip install -r requirements.txt', risk: 'INSTALL' });
    } else {
      installCommands.push({ title: 'Install Python project package', command: 'pip install -e .', risk: 'INSTALL' });
    }
    if (!startCommand) {
      startCommand = { title: 'Run Python entrypoint', command: 'python main.py' };
    }
  }

  if (files['build.gradle.kts'] || files['build.gradle']) {
    detectedStacks.push('Gradle / Android / JVM');
    installCommands.push({ title: 'Resolve Gradle dependencies & compile', command: './gradlew assembleDebug', risk: 'INSTALL' });
    if (!testCommand) {
      testCommand = { title: 'Run Gradle unit tests', command: './gradlew test' };
    }
  }

  if (files['Cargo.toml']) {
    detectedStacks.push('Rust / Cargo');
    installCommands.push({ title: 'Build Cargo crates', command: 'cargo build', risk: 'INSTALL' });
    if (!startCommand) startCommand = { title: 'Run Cargo app', command: 'cargo run' };
    if (!testCommand) testCommand = { title: 'Run Cargo tests', command: 'cargo test' };
  }

  if (detectedStacks.length === 0) {
    notes.push('No standard package manifest found in repo root; list files after cloning to pick setup script.');
  }

  return { detectedStacks, installCommands, startCommand, testCommand, notes };
}

export function diagnoseCliFailure(command: string, stdout: string, stderr: string): NexusErrorDiagnosis {
  const combined = `${stderr}\n${stdout}`.trim();

  const missingNodeMod = combined.match(/Cannot find module ['"]([^'"]+)['"]/i) || combined.match(/ERR_MODULE_NOT_FOUND.*?['"]([^'"]+)['"]/i);
  if (missingNodeMod) {
    const pkg = missingNodeMod[1].startsWith('@')
      ? missingNodeMod[1].split('/').slice(0, 2).join('/')
      : missingNodeMod[1].split('/')[0];
    return {
      summary: `Missing Node.js package: ${pkg}`,
      rootCause: `Node could not resolve "${pkg}" when running "${command}".`,
      suggestedFixTitle: `Install ${pkg} & retry`,
      suggestedFixSteps: [
        {
          id: 'fix_npm_install',
          kind: 'CLI_COMMAND',
          title: `Install missing package ${pkg}`,
          risk: 'INSTALL',
          command: `npm install ${pkg}`,
          status: 'PENDING',
        },
        {
          id: 'fix_retry_cmd',
          kind: 'CLI_COMMAND',
          title: 'Re-run original command',
          risk: 'SAFE',
          command,
          status: 'PENDING',
        },
      ],
    };
  }

  const missingPyMod = combined.match(/ModuleNotFoundError:\s*No module named ['"]([^'"]+)['"]/i);
  if (missingPyMod) {
    const mod = missingPyMod[1].split('.')[0];
    return {
      summary: `Missing Python module: ${mod}`,
      rootCause: `Python environment lacks package "${mod}".`,
      suggestedFixTitle: `Install ${mod} with pip & retry`,
      suggestedFixSteps: [
        {
          id: 'fix_pip_install',
          kind: 'CLI_COMMAND',
          title: `Install Python package ${mod}`,
          risk: 'INSTALL',
          command: `pip install ${mod}`,
          status: 'PENDING',
        },
        {
          id: 'fix_retry_cmd',
          kind: 'CLI_COMMAND',
          title: 'Re-run original command',
          risk: 'SAFE',
          command,
          status: 'PENDING',
        },
      ],
    };
  }

  if (/EADDRINUSE|address already in use/i.test(combined)) {
    return {
      summary: 'Network port is already in use by another process',
      rootCause: 'Another running server or previous instance is bound to the requested port.',
      suggestedFixTitle: 'Search port conflict fix & inspect processes',
      suggestedFixSteps: [
        {
          id: 'fix_search_port',
          kind: 'ONLINE_SEARCH',
          title: 'Lookup clean port-release fix online',
          risk: 'SAFE',
          target: `EADDRINUSE free port ${command}`,
          status: 'PENDING',
        },
      ],
    };
  }

  if (/ERESOLVE|peer dependency/i.test(combined)) {
    return {
      summary: 'npm peer dependency version conflict',
      rootCause: 'Strict peer dependency mismatch blocked npm install.',
      suggestedFixTitle: 'Retry npm install with legacy-peer-deps',
      suggestedFixSteps: [
        {
          id: 'fix_legacy_peer',
          kind: 'CLI_COMMAND',
          title: 'Install with --legacy-peer-deps',
          risk: 'INSTALL',
          command: 'npm install --legacy-peer-deps',
          status: 'PENDING',
        },
      ],
    };
  }

  if (/Authentication failed|Permission denied \(publickey\)|Repository not found/i.test(combined)) {
    return {
      summary: 'GitHub repository authentication or permission error',
      rootCause: 'Private repository or push requires a valid GitHub Personal Access Token with repo scope.',
      suggestedFixTitle: 'Verify GitHub token or search fix online',
      suggestedFixSteps: [
        {
          id: 'fix_gh_search',
          kind: 'ONLINE_SEARCH',
          title: 'Search GitHub authentication resolution',
          risk: 'SAFE',
          target: 'github git clone authentication failed token',
          status: 'PENDING',
        },
      ],
    };
  }

  return {
    summary: 'Command exited with a non-zero status',
    rootCause: combined.split(/\r?\n/).slice(-5).join(' ').slice(0, 260) || 'Unknown CLI execution failure.',
    suggestedFixTitle: 'Search error solution online',
    suggestedFixSteps: [
      {
        id: 'fix_online_lookup',
        kind: 'ONLINE_SEARCH',
        title: 'Research error fix online',
        risk: 'SAFE',
        target: `${command} ${combined.split(/\r?\n/).find((l) => /error|fail|exception/i.test(l)) || ''}`.trim().slice(0, 140),
        status: 'PENDING',
      },
    ],
  };
}
