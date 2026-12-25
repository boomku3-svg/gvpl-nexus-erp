import {
  diagnoseCliFailure,
  isElectronNexusAvailable,
  parseNexusAgentBlocks,
  type LanScanResult,
  type NexusClarifyRequest,
  type NexusErrorDiagnosis,
  type NexusPlan,
  type NexusPlanStep,
  type OnlineSearchResult,
  type TvDiagnosticReport,
} from './nexusAgentTypes';
import {
  GITHUB_PAT_GUIDE_STEPS,
  GITHUB_PAT_GUIDE_URL,
  loadNexusVault,
  maskSecretToken,
} from './nexusAgentVault';
import {
  buildCloneCommandForStep,
  inspectGithubRepoForSetup,
  parseGithubRepoSlug,
  resolvePhoneForCall,
  runOnlineResearch,
} from './nexusOnlineAndGithub';

export const NEXUS_SYSTEM_CAPABILITIES_DOC = `
AUTONOMOUS NEXUS AGENT CAPABILITIES (Clarify First + 1-Tap Plan Approval Gate):
When the user asks for GitHub repo tasks, CLI/code writing & execution, installing dependencies, Wi-Fi/Hotspot control, LAN connected device scanning, Smart TV YouTube launch, phone calls, opening external apps, or live online search:
1. NEVER execute destructive or multi-step system changes blindly.
2. If ANY credential, repository URL, target path, hotspot password, or phone number is missing or ambiguous, respond with a helpful explanation AND append <NEXUS_CLARIFY>{...}</NEXUS_CLARIFY> with concise fields and optional step-by-step setup guide.
3. Once inputs are clear, output a clear 1-Tap Execution Plan inside <NEXUS_PLAN>{...}</NEXUS_PLAN>:
   Schema:
   {
     "title": "Short plan title",
     "summary": "What this plan accomplishes and what permissions it needs",
     "autoHealEnabled": true,
     "steps": [
       {
         "id": "step_1",
         "kind": "CLI_COMMAND | WRITE_FILE | READ_FILE | GITHUB_INSPECT | ONLINE_SEARCH | LAN_SCAN | TV_DISCOVER | TV_OPEN_YOUTUBE | OS_OPEN_APP | OS_CALL | OS_WIFI_HOTSPOT",
         "title": "Step label",
         "risk": "SAFE | INSTALL | WRITE | SYSTEM",
         "command": "optional shell command for CLI_COMMAND",
         "filePath": "optional relative workspace path for WRITE_FILE/READ_FILE",
         "fileContent": "optional content for WRITE_FILE",
         "target": "repo URL / search query / app name / phone / WIFI_ON | WIFI_OFF | HOTSPOT_SET",
         "param": "optional extra param such as video query or hotspot password"
       }
     ]
   }
4. Use ONLY clean text and Markdown. Zero Unicode emojis anywhere.
`;

export function shouldUseNexusToolsPrompt(prompt: string): boolean {
  return /\b(github|git|repo|repository|install|npm|pip|yarn|pnpm|python|node|code|script|cli|terminal|command|run|wifi|wi-fi|hotspot|password|network|devices|connected|kick|block|remove user|tv|youtube|cast|call|dial|whatsapp|chrome|vscode|search online|find online|internet|packet|package)\b/i.test(
    prompt
  );
}

export interface LocalNexusIntentMatch {
  replyText: string;
  clarify?: NexusClarifyRequest;
  plan?: NexusPlan;
  followUps: string[];
}

export async function tryBuildLocalNexusPlanOrClarify(params: {
  prompt: string;
  userScope?: string;
  employees: Array<{ name: string; phone?: string; mobile?: string }>;
  parties: Array<{ companyName: string; contactPerson?: string; mobile?: string; phone?: string }>;
}): Promise<LocalNexusIntentMatch | null> {
  const q = params.prompt.trim();
  const lower = q.toLowerCase();
  const vault = loadNexusVault(params.userScope);

  // 1. TV YouTube Discovery & Launch
  if (/\b(tv|smart tv|television)\b/i.test(q) && /\b(youtube|yt|open|play|connect|cast|chalu|kholo)\b/i.test(q)) {
    const queryMatch = q.match(/(?:play|search|watch)\s+["']?([^"'\n]+?)["']?\s+(?:on|in)\s+(?:my\s+)?tv/i);
    const videoQuery = queryMatch ? queryMatch[1].trim() : '';
    return {
      replyText: [
        '## Smart TV YouTube Connection Plan',
        'I will first scan your active Wi-Fi network using SSDP DIAL, Cast TCP ports (8008/8009/8080), and Android TV ADB probes to pick the best available connection method.',
        '- If a Smart TV is found, YouTube will open automatically.',
        '- If no TV responds, I will inspect Wi-Fi/subnet alignment, multicast/AP-isolation status, and show an automatic troubleshooting checklist.',
      ].join('\n\n'),
      plan: {
        id: `plan_tv_${Date.now()}`,
        title: videoQuery ? `Open YouTube ("${videoQuery}") on Smart TV` : 'Discover Smart TV & Launch YouTube',
        summary: 'Discover TV via SSDP/DIAL + TCP probes, launch YouTube, and diagnose connectivity if unreachable.',
        autoHealEnabled: true,
        status: 'AWAITING_APPROVAL',
        steps: [
          {
            id: 'tv_step_1',
            kind: 'TV_DISCOVER',
            title: 'Scan local Wi-Fi for Smart TVs (SSDP DIAL + Cast)',
            risk: 'SAFE',
            status: 'PENDING',
          },
          {
            id: 'tv_step_2',
            kind: 'TV_OPEN_YOUTUBE',
            title: videoQuery ? `Launch YouTube search: ${videoQuery}` : 'Open YouTube app on discovered TV',
            risk: 'SYSTEM',
            param: videoQuery,
            status: 'PENDING',
          },
        ],
      },
      followUps: ['Scan all network devices', 'Open TV connection troubleshooting guide'],
    };
  }

  // 2. Network Device Scan / Remove User
  if (
    (/\b(network|wifi|wi-fi|router|lan)\b/i.test(q) && /\b(device|devices|user|users|connected|list|scan|kitne|kitane|jude|kaun)\b/i.test(q)) ||
    /\b(remove|kick|block|hata|disconnect)\b.*\b(user|device|ip|mac)\b/i.test(q)
  ) {
    const isKickRequest = /\b(remove|kick|block|hata|disconnect)\b/i.test(q);
    return {
      replyText: isKickRequest
        ? [
            '## Network Device Scan & Client Removal Helper',
            'First, I will scan your current LAN subnet and ARP table to list every reachable IP, MAC address, and manufacturer so you can confirm the exact target device before taking router action.',
            'Because Wi-Fi client disconnection is enforced by your router gateway, the scan will also locate your router admin gateway so you can block the selected MAC safely.',
          ].join('\n\n')
        : [
            '## Local Network Connected Device Scan',
            'Tap **Approve & Run Plan** below to inspect your active Wi-Fi/Ethernet subnet, detect the router gateway, and list connected devices with IP, MAC, and vendor hints.',
          ].join('\n\n'),
      plan: {
        id: `plan_lan_${Date.now()}`,
        title: isKickRequest ? 'Scan LAN Devices & Open Router Block Controls' : 'Scan Connected Network Devices',
        summary: 'Probe local /24 subnet + ARP table + vendor lookup with gateway admin link.',
        autoHealEnabled: true,
        status: 'AWAITING_APPROVAL',
        steps: [
          {
            id: 'lan_step_1',
            kind: 'LAN_SCAN',
            title: 'Discover connected devices on local Wi-Fi/LAN',
            risk: 'SAFE',
            status: 'PENDING',
          },
        ],
      },
      followUps: ['Check if my TV is on this network', 'Open Router Admin Portal'],
    };
  }

  // 3. GitHub Connect or Install Repo
  if (/\b(github|git clone|install.*repo|connect.*github|setup.*repo)\b/i.test(q)) {
    const slug = parseGithubRepoSlug(q);
    const wantsRepoInstall = /\b(install|clone|setup|start|run)\b/i.test(q) || Boolean(slug);

    if (!vault.githubToken && !slug) {
      return {
        replyText: [
          '## Connect Your GitHub Account (Device-Local Vault)',
          'Before accessing private repositories or automating repository setup, I need a **GitHub Personal Access Token (PAT)**.',
          'Your token stays strictly on this device under your logged-in user account and is never synced to Firestore.',
        ].join('\n\n'),
        clarify: {
          id: `clarify_gh_${Date.now()}`,
          title: 'GitHub Connection Details Needed',
          rationale: 'Provide your GitHub Personal Access Token (and optional target repository URL) to connect safely.',
          guideTitle: 'How to Create a GitHub Personal Access Token (Step-by-Step)',
          guideUrl: GITHUB_PAT_GUIDE_URL,
          guideSteps: GITHUB_PAT_GUIDE_STEPS,
          storeKeyTarget: 'GITHUB_TOKEN',
          resumePromptTemplate: 'Inspect and prepare GitHub repository {{repoUrl}} for setup',
          fields: [
            {
              key: 'githubToken',
              label: 'GitHub Personal Access Token (PAT)',
              placeholder: 'ghp_... or github_pat_...',
              type: 'password',
              required: true,
              helperText: 'Saved per-user on this device only.',
            },
            {
              key: 'repoUrl',
              label: 'Repository URL or owner/repo (Optional)',
              placeholder: 'https://github.com/owner/repo',
              type: 'text',
              required: false,
            },
          ],
        },
        followUps: ['List my GitHub repositories', 'Install a public GitHub repo'],
      };
    }

    if (wantsRepoInstall && !slug) {
      return {
        replyText: [
          '## Repository Setup — Target Needed',
          vault.githubToken
            ? `Your GitHub token (${maskSecretToken(vault.githubToken)}) is connected locally. Enter the repository URL or \`owner/repo\` you want me to inspect, install, and run step-by-step.`
            : 'Enter the GitHub repository URL or `owner/repo` you want me to inspect, install packages for, and run step-by-step.',
        ].join('\n\n'),
        clarify: {
          id: `clarify_repo_${Date.now()}`,
          title: 'Which GitHub Repository Should I Install?',
          rationale: 'Specify the repository URL (and optionally paste a GitHub token if it is private).',
          guideTitle: 'Need a token for a private repository?',
          guideUrl: GITHUB_PAT_GUIDE_URL,
          guideSteps: GITHUB_PAT_GUIDE_STEPS,
          storeKeyTarget: 'GITHUB_TOKEN',
          resumePromptTemplate: 'Install and start GitHub repository {{repoUrl}}',
          fields: [
            {
              key: 'repoUrl',
              label: 'GitHub Repository URL or owner/repo',
              placeholder: 'https://github.com/owner/project',
              type: 'text',
              required: true,
            },
            ...(vault.githubToken
              ? []
              : [
                  {
                    key: 'githubToken',
                    label: 'GitHub PAT (Required only for private repos)',
                    placeholder: 'Leave blank for public repositories',
                    type: 'password' as const,
                    required: false,
                  },
                ]),
          ],
        },
        followUps: ['Search popular repos on GitHub', 'Verify my workspace CLI tools'],
      };
    }

    if (slug) {
      const inspection = await inspectGithubRepoForSetup(`${slug.owner}/${slug.repo}`, vault.githubToken);
      const cloneFolder = slug.repo;
      const steps: NexusPlan['steps'] = [
        {
          id: 'gh_clone_1',
          kind: 'CLI_COMMAND',
          title: `Clone ${slug.owner}/${slug.repo} into workspace`,
          description: inspection.ok
            ? `Detected stack: ${inspection.recipe.detectedStacks.join(', ') || 'Generic repository'}`
            : 'Clone repository into approved workspace directory',
          risk: 'INSTALL',
          command: buildCloneCommandForStep(slug.cleanUrl, cloneFolder, vault.githubToken),
          status: 'PENDING',
        },
      ];

      if (inspection.ok) {
        inspection.recipe.installCommands.forEach((cmd, idx) => {
          steps.push({
            id: `gh_install_${idx + 1}`,
            kind: 'CLI_COMMAND',
            title: cmd.title,
            risk: cmd.risk,
            command: cmd.command,
            cwd: cloneFolder,
            status: 'PENDING',
          });
        });
        if (inspection.recipe.testCommand) {
          steps.push({
            id: 'gh_test',
            kind: 'CLI_COMMAND',
            title: inspection.recipe.testCommand.title,
            risk: 'SAFE',
            command: inspection.recipe.testCommand.command,
            cwd: cloneFolder,
            status: 'PENDING',
          });
        }
        if (inspection.recipe.startCommand) {
          steps.push({
            id: 'gh_start',
            kind: 'CLI_COMMAND',
            title: inspection.recipe.startCommand.title,
            risk: 'SYSTEM',
            command: inspection.recipe.startCommand.command,
            cwd: cloneFolder,
            status: 'PENDING',
          });
        }
      }

      return {
        replyText: [
          `## GitHub Repository Plan: ${slug.owner}/${slug.repo}`,
          inspection.ok
            ? `Inspected repository successfully. Detected stack: **${inspection.recipe.detectedStacks.join(', ') || 'Custom Project'}** (root files: ${inspection.filesFound.slice(0, 10).join(', ')}).`
            : `Could not pre-inspect via GitHub API (${inspection.error || 'private/offline'}), so I prepared a direct clone step with automatic self-healing if dependencies or auth need adjustments.`,
          'Review the steps below and click **Approve & Run Plan** to execute inside your approved workspace.',
        ].join('\n\n'),
        plan: {
          id: `plan_repo_${Date.now()}`,
          title: `Install & Run ${slug.owner}/${slug.repo}`,
          summary: 'Clone repo, install missing packages, run build/tests, and auto-diagnose errors if any step fails.',
          repoUrl: slug.cleanUrl,
          autoHealEnabled: true,
          status: 'AWAITING_APPROVAL',
          steps,
        },
        followUps: ['Inspect package manifests', 'Search setup errors online'],
      };
    }
  }

  // 4. Wi-Fi & Hotspot Controls
  if (/\b(wifi|wi-fi|hotspot|hostport|tether)\b/i.test(q) && /\b(on|off|enable|disable|change|password|badal|chalu|band)\b/i.test(q)) {
    const wantsPasswordChange = /\b(password|passphrase|badal)\b/i.test(q);
    if (wantsPasswordChange) {
      const pwMatch = q.match(/(?:to|password|pass)\s+["']?([^\s"']{8,})["']?/i);
      if (!pwMatch) {
        return {
          replyText: [
            '## Hotspot Password Update — Input Required',
            'Enter the new Hotspot password (minimum 8 characters) so I can prepare the system update safely.',
            '- On Linux Desktop, this applies directly via `nmcli` on approval.',
            '- On Windows / Android 10+, the OS security model opens the exact Hotspot settings screen for secure confirmation.',
          ].join('\n\n'),
          clarify: {
            id: `clarify_hotspot_${Date.now()}`,
            title: 'Set New Hotspot Password',
            rationale: 'Enter at least 8 characters for your WPA2/WPA3 Hotspot passphrase.',
            resumePromptTemplate: 'Update hotspot password to {{hotspotPassword}}',
            fields: [
              {
                key: 'hotspotPassword',
                label: 'New Hotspot Password (min 8 chars)',
                placeholder: 'Enter strong passphrase',
                type: 'password',
                required: true,
              },
            ],
          },
          followUps: ['Check current Wi-Fi adapter status', 'Scan connected Wi-Fi devices'],
        };
      }
      return {
        replyText: '## Update Hotspot Password Plan\nApprove below to apply or open OS Mobile Hotspot configuration.',
        plan: {
          id: `plan_hotspot_${Date.now()}`,
          title: 'Update Hotspot Configuration',
          summary: 'Apply hotspot passphrase via native OS network command or guided system panel.',
          autoHealEnabled: false,
          status: 'AWAITING_APPROVAL',
          steps: [
            {
              id: 'wifi_hotspot_set',
              kind: 'OS_WIFI_HOTSPOT',
              title: 'Configure Hotspot Passphrase',
              risk: 'SYSTEM',
              target: 'HOTSPOT_SET',
              param: pwMatch[1],
              status: 'PENDING',
            },
          ],
        },
        followUps: ['Scan devices on network', 'Show Wi-Fi interface info'],
      };
    }

    const turnOff = /\b(off|disable|band)\b/i.test(lower);
    const isHotspot = /\b(hotspot|hostport|tether)\b/i.test(lower);
    const actionTarget = isHotspot ? 'HOTSPOT_SET' : turnOff ? 'WIFI_OFF' : 'WIFI_ON';
    return {
      replyText: `## ${isHotspot ? 'Hotspot' : 'Wi-Fi'} Control Plan\nApprove below to execute on Desktop or open the Android System Wi-Fi/Hotspot panel.`,
      plan: {
        id: `plan_wifi_${Date.now()}`,
        title: isHotspot ? 'Open / Toggle Mobile Hotspot' : turnOff ? 'Turn Wi-Fi OFF' : 'Turn Wi-Fi ON',
        summary: 'Adjust Wi-Fi adapter or open system network settings panel safely.',
        autoHealEnabled: false,
        status: 'AWAITING_APPROVAL',
        steps: [
          {
            id: 'wifi_step_1',
            kind: 'OS_WIFI_HOTSPOT',
            title: isHotspot ? 'Open Mobile Hotspot Settings' : turnOff ? 'Disable Wi-Fi Radio' : 'Enable Wi-Fi Radio',
            risk: 'SYSTEM',
            target: actionTarget,
            status: 'PENDING',
          },
        ],
      },
      followUps: ['Scan connected devices', 'Open YouTube on TV'],
    };
  }

  // 5. Call Contact / Number
  const isErpFalsePhoneQuery = /\b(call log|call report|call history|phone list|phone directory|ring joint|ring gasket|o-ring|ring type)\b/i.test(q);
  if (!isErpFalsePhoneQuery && (/^\s*(?:call|dial)\b/i.test(q) || /\b(?:call|dial|phone)\s+(?:karo|lagao|please|to|\+?\d)/i.test(q) || /\bko\s+call\b/i.test(q))) {
    const resolved = resolvePhoneForCall(q, params.employees, params.parties);
    if (!resolved) {
      return {
        replyText: '## Place Phone Call — Number Needed\nI could not find a matching phone number in Employees or Account Master. Enter the phone number below to confirm.',
        clarify: {
          id: `clarify_call_${Date.now()}`,
          title: 'Who Would You Like to Call?',
          rationale: 'Enter a phone number to launch the system dialer safely.',
          resumePromptTemplate: 'Call {{phone}}',
          fields: [
            {
              key: 'phone',
              label: 'Phone Number',
              placeholder: '+91 98XXXXXXXX',
              type: 'text',
              required: true,
            },
          ],
        },
        followUps: ['Show open Sales follow-ups', 'Check team chat'],
      };
    }
    return {
      replyText: `## Call Confirmation\nMatched **${resolved.matchedName}** (${resolved.phone}). Approve below to launch the system dialer.`,
      plan: {
        id: `plan_call_${Date.now()}`,
        title: `Call ${resolved.matchedName} (${resolved.phone})`,
        summary: 'Opens native phone dialer with pre-filled number after confirmation.',
        autoHealEnabled: false,
        status: 'AWAITING_APPROVAL',
        steps: [
          {
            id: 'call_step_1',
            kind: 'OS_CALL',
            title: `Dial ${resolved.matchedName} (${resolved.phone})`,
            risk: 'SYSTEM',
            target: resolved.phone,
            status: 'PENDING',
          },
        ],
      },
      followUps: ['Log CRM follow-up after call'],
    };
  }

  // 6. Open External App
  const openAppMatch = q.match(/\b(?:open|launch|start|kholo)\s+(whatsapp|youtube|chrome|edge|vscode|code|terminal|gmail|firefox|notepad|calculator)\b/i);
  if (openAppMatch) {
    const appName = openAppMatch[1];
    return {
      replyText: `## App Launch Approval\nApprove below to launch **${appName}** on this device.`,
      plan: {
        id: `plan_app_${Date.now()}`,
        title: `Launch ${appName}`,
        summary: `Opens ${appName} via OS application launcher or web fallback.`,
        autoHealEnabled: false,
        status: 'AWAITING_APPROVAL',
        steps: [
          {
            id: 'app_step_1',
            kind: 'OS_OPEN_APP',
            title: `Open ${appName}`,
            risk: 'SAFE',
            target: appName,
            status: 'PENDING',
          },
        ],
      },
      followUps: [`Open YouTube on TV`],
    };
  }

  return null;
}

export function extractNexusFromUnifiedReply(rawText: string): {
  cleanText: string;
  clarify?: NexusClarifyRequest;
  plan?: NexusPlan;
} {
  return parseNexusAgentBlocks(rawText);
}

export interface StepExecutionResult {
  ok: boolean;
  output: string;
  exitCode: number;
  lanResult?: LanScanResult;
  tvReport?: TvDiagnosticReport;
  searchResults?: OnlineSearchResult[];
  diagnosis?: NexusErrorDiagnosis;
}

export async function executeSingleNexusStep(params: {
  step: NexusPlanStep;
  workspacePath?: string;
  userScope?: string;
  onLogChunk?: (chunk: string) => void;
}): Promise<StepExecutionResult> {
  const { step, workspacePath, userScope, onLogChunk } = params;
  const vault = loadNexusVault(userScope);
  const secrets = vault.githubToken ? [vault.githubToken] : [];
  const electron = typeof window !== 'undefined' ? window.gvplDesktop?.nexus : undefined;

  if (step.kind === 'ONLINE_SEARCH') {
    const query = step.target || step.command || step.title;
    onLogChunk?.(`Searching online for: ${query}\n`);
    const res = await runOnlineResearch(query, 'ALL');
    const summary = res.results.length
      ? res.results.map((r, i) => `${i + 1}. [${r.source}] ${r.title}\n   ${r.url}\n   ${r.snippet}`).join('\n')
      : 'No matching online results returned.';
    onLogChunk?.(summary + '\n');
    return {
      ok: res.ok,
      output: summary,
      exitCode: res.ok ? 0 : 1,
      searchResults: res.results,
    };
  }

  if (step.kind === 'GITHUB_INSPECT') {
    const target = step.target || '';
    onLogChunk?.(`Inspecting GitHub repository: ${target}\n`);
    const res = await inspectGithubRepoForSetup(target, vault.githubToken);
    const out = res.ok
      ? `Repo: ${res.slug}\nBranch: ${res.defaultBranch}\nStacks: ${res.recipe.detectedStacks.join(', ')}\nRoot files: ${res.filesFound.join(', ')}`
      : `Inspection failed: ${res.error}`;
    onLogChunk?.(out + '\n');
    return { ok: res.ok, output: out, exitCode: res.ok ? 0 : 1 };
  }

  if (step.kind === 'LAN_SCAN') {
    if (!electron) {
      const msg = 'Direct LAN/ARP scanning requires the Electron Desktop app or Android app. Plain browser mode blocks raw LAN ARP sockets for security.';
      onLogChunk?.(msg + '\n');
      return {
        ok: false,
        output: msg,
        exitCode: 1,
        lanResult: {
          ok: false,
          localIp: '',
          subnet: '',
          gatewayIp: '',
          routerAdminUrl: '',
          devices: [],
          bridgeUnavailable: true,
          error: msg,
        },
      };
    }
    onLogChunk?.('Scanning active Wi-Fi/Ethernet subnet and ARP neighbors...\n');
    const lan = await electron.lanScan({ activeSweep: true });
    const lines = lan.devices.map(
      (d) => `- ${d.ip} | MAC: ${d.mac || 'N/A'} | ${d.role} | ${d.vendorHint}${d.openPorts.length ? ` | Ports: ${d.openPorts.join(',')}` : ''}`
    );
    const out = `Subnet: ${lan.subnet || 'Unknown'} | Gateway: ${lan.gatewayIp || 'Unknown'}\nDiscovered ${lan.devices.length} device(s):\n${lines.join('\n')}`;
    onLogChunk?.(out + '\n');
    return { ok: lan.ok, output: out, exitCode: lan.ok ? 0 : 1, lanResult: lan };
  }

  if (step.kind === 'TV_DISCOVER') {
    if (!electron) {
      const msg = 'Smart TV SSDP multicast & DIAL discovery requires the Electron Desktop app or Android app.';
      onLogChunk?.(msg + '\n');
      return { ok: false, output: msg, exitCode: 1 };
    }
    onLogChunk?.('Broadcasting SSDP M-SEARCH & probing DIAL ports (8008/8009/8080/5555)...\n');
    const report = await electron.discoverTvs();
    const out = report.tvs.length
      ? `Found ${report.tvs.length} Smart TV(s):\n` + report.tvs.map((t) => `- ${t.friendlyName} (${t.ip}) | YouTube: ${t.youtubeStatus}`).join('\n')
      : `No Smart TV found on subnet ${report.subnet || 'N/A'}.\nChecks:\n- ${report.probableCauses.join('\n- ')}\nFixes:\n- ${report.troubleshootingSteps.join('\n- ')}`;
    onLogChunk?.(out + '\n');
    return { ok: report.tvs.length > 0, output: out, exitCode: report.tvs.length > 0 ? 0 : 1, tvReport: report };
  }

  if (step.kind === 'TV_OPEN_YOUTUBE') {
    if (!electron) {
      return {
        ok: false,
        output: 'Smart TV casting requires Electron Desktop or Android app.',
        exitCode: 1,
      };
    }
    onLogChunk?.('Attempting best TV YouTube connection (DIAL -> Alternate Port -> ADB)...\n');
    const res = await electron.openYoutubeOnTv({
      targetIp: step.target || undefined,
      videoQuery: step.param || undefined,
    });
    const out = res.ok
      ? `${res.message} (Method: ${res.methodUsed})`
      : `${res.error}\n${res.report?.troubleshootingSteps?.map((s) => `- ${s}`).join('\n') || ''}`;
    onLogChunk?.(out + '\n');
    return { ok: res.ok, output: out, exitCode: res.ok ? 0 : 1, tvReport: res.report };
  }

  if (step.kind === 'OS_CALL' || step.kind === 'OS_OPEN_APP' || step.kind === 'OS_WIFI_HOTSPOT') {
    if (electron) {
      const kindMap = {
        OS_CALL: 'OPEN_CALL',
        OS_OPEN_APP: 'OPEN_APP',
        OS_WIFI_HOTSPOT: 'WIFI_CONTROL',
      } as const;
      const res = await electron.osAction({
        kind: kindMap[step.kind],
        target: step.target || '',
        param: step.param,
      });
      const out = res.ok ? res.message || 'Done.' : res.error || 'OS action failed.';
      onLogChunk?.(out + '\n');
      return { ok: res.ok, output: out, exitCode: res.ok ? 0 : 1 };
    }
    if (step.kind === 'OS_CALL' && step.target) {
      window.open(`tel:${step.target.replace(/[^0-9+*#]/g, '')}`, '_self');
      return { ok: true, output: `Opened phone dialer link for ${step.target}.`, exitCode: 0 };
    }
    if (step.kind === 'OS_OPEN_APP' && step.target) {
      const webMap: Record<string, string> = {
        youtube: 'https://www.youtube.com',
        whatsapp: 'https://web.whatsapp.com',
        github: 'https://github.com',
        gmail: 'https://mail.google.com',
      };
      const url = webMap[step.target.toLowerCase()];
      if (url) {
        window.open(url, '_blank', 'noopener,noreferrer');
        return { ok: true, output: `Opened ${url} in browser.`, exitCode: 0 };
      }
    }
    return {
      ok: false,
      output: 'Native OS/Wi-Fi controls require the Electron Desktop app or Android app.',
      exitCode: 1,
    };
  }

  if (step.kind === 'WRITE_FILE') {
    if (!electron) {
      return { ok: false, output: 'Local workspace file writes require the Electron Desktop app.', exitCode: 1 };
    }
    const res = await electron.fsWrite({
      path: step.filePath || 'script.js',
      content: step.fileContent || '',
      cwd: step.cwd || workspacePath,
    });
    const out = res.ok ? `Wrote ${res.bytes} bytes to ${res.path}` : `Write failed: ${res.error}`;
    onLogChunk?.(out + '\n');
    return { ok: res.ok, output: out, exitCode: res.ok ? 0 : 1 };
  }

  if (step.kind === 'READ_FILE') {
    if (!electron) {
      return { ok: false, output: 'Local workspace file reads require the Electron Desktop app.', exitCode: 1 };
    }
    const res = await electron.fsRead({
      path: step.filePath || 'README.md',
      cwd: step.cwd || workspacePath,
    });
    const out = res.ok ? res.content || '' : `Read failed: ${res.error}`;
    onLogChunk?.(out.slice(0, 1200) + '\n');
    return { ok: res.ok, output: out, exitCode: res.ok ? 0 : 1 };
  }

  // CLI_COMMAND
  if (!electron) {
    return {
      ok: false,
      output: `Native shell execution ("${step.command || ''}") requires the Electron Desktop app. Open GVPL Nexus Desktop on Windows/macOS/Linux to run local CLI commands with live streaming.`,
      exitCode: 1,
    };
  }

  const resolvedCwd =
    step.cwd && workspacePath && !step.cwd.includes(':') && !step.cwd.startsWith('/')
      ? `${workspacePath}/${step.cwd}`
      : step.cwd || workspacePath;

  return new Promise<StepExecutionResult>((resolve) => {
    let stdoutBuf = '';
    let stderrBuf = '';
    electron.execCommand(
      {
        command: step.command || '',
        cwd: resolvedCwd,
        timeoutMs: 180000,
        scrubSecrets: secrets,
      },
      {
        onData: (stream, chunk) => {
          if (stream === 'stderr') stderrBuf += chunk;
          else stdoutBuf += chunk;
          onLogChunk?.(chunk);
        },
        onDone: async (done) => {
          if (done.code === 0) {
            resolve({
              ok: true,
              output: `${stdoutBuf}${stderrBuf}`.trim() || `Completed in ${done.durationMs}ms`,
              exitCode: 0,
            });
            return;
          }
          const baseErr = done.error ? `${done.error}\n${stderrBuf}` : stderrBuf;
          const diagnosis = diagnoseCliFailure(step.command || '', stdoutBuf, baseErr);
          const lookup = await runOnlineResearch(
            diagnosis.suggestedFixSteps[0]?.target || `${step.command || ''} ${diagnosis.summary}`,
            'ALL'
          ).catch(() => ({ ok: false, results: [] as OnlineSearchResult[] }));
          diagnosis.onlineReferences = lookup.results;
          resolve({
            ok: false,
            output: `${stdoutBuf}\n${baseErr}`.trim() || `Exited with code ${done.code}`,
            exitCode: done.code,
            diagnosis,
          });
        },
      }
    );
  });
}
