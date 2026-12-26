import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import {
  analyzeRepoManifests,
  diagnoseCliFailure,
  parseNexusAgentBlocks,
  stripNexusStructuredTagsForStreaming,
} from '../src/lib/nexusAgentTypes';
import {
  loadNexusVault,
  maskSecretToken,
  saveNexusVault,
  validateGithubTokenFormat,
} from '../src/lib/nexusAgentVault';
import {
  buildCloneCommandForStep,
  parseGithubRepoSlug,
  resolvePhoneForCall,
} from '../src/lib/nexusOnlineAndGithub';
import { tryBuildLocalNexusPlanOrClarify } from '../src/lib/nexusAgentOrchestrator';

import fs from 'node:fs';
import path from 'node:path';
const require = createRequire(import.meta.url);
const bridgePath = fs.existsSync(path.resolve(process.cwd(), 'electron/nexusBridge.cjs'))
  ? path.resolve(process.cwd(), 'electron/nexusBridge.cjs')
  : path.resolve(process.cwd(), 'desktop-web/electron/nexusBridge.cjs');
const nexusBridge = require(bridgePath);

function createMemoryStorage(initial: Record<string, string> = {}): Storage {
  const map = new Map<string, string>(Object.entries(initial));
  return {
    get length() {
      return map.size;
    },
    clear() {
      map.clear();
    },
    getItem(key: string) {
      return map.has(key) ? map.get(key)! : null;
    },
    key(index: number) {
      return Array.from(map.keys())[index] ?? null;
    },
    removeItem(key: string) {
      map.delete(key);
    },
    setItem(key: string, value: string) {
      map.set(key, String(value));
    },
  };
}

test('parseNexusAgentBlocks extracts clarify and plan and strips tags', () => {
  const raw = [
    'Review the GitHub & setup plan.',
    '<NEXUS_CLARIFY>',
    JSON.stringify({
      id: 'cl_gh',
      title: 'GitHub PAT Needed',
      rationale: 'Needed for repo inspection',
      storeKeyTarget: 'GITHUB_TOKEN',
      fields: [{ key: 'githubToken', label: 'PAT', type: 'password', required: true }],
    }),
    '</NEXUS_CLARIFY>',
    '<NEXUS_PLAN>',
    JSON.stringify({
      id: 'pl_tv',
      title: 'Open YouTube on Smart TV',
      summary: 'Discover and launch',
      steps: [
        { id: 's1', kind: 'TV_DISCOVER', title: 'Scan Wi-Fi TVs', risk: 'SAFE' },
        { id: 's2', kind: 'TV_OPEN_YOUTUBE', title: 'Launch YouTube', risk: 'SYSTEM', param: 'valve demo' },
      ],
    }),
    '</NEXUS_PLAN>',
  ].join('\n');

  const parsed = parseNexusAgentBlocks(raw);
  assert.equal(parsed.cleanText, 'Review the GitHub & setup plan.');
  assert.equal(parsed.clarify?.title, 'GitHub PAT Needed');
  assert.equal(parsed.clarify?.storeKeyTarget, 'GITHUB_TOKEN');
  assert.equal(parsed.plan?.status, 'AWAITING_APPROVAL');
  assert.equal(parsed.plan?.steps.length, 2);
  assert.equal(parsed.plan?.steps[1].param, 'valve demo');
});

test('stripNexusStructuredTagsForStreaming truncates partial clarify/plan tags', () => {
  const raw = 'Preparing execution...\n<NEXUS_PLAN>{"title":"pending"';
  assert.equal(stripNexusStructuredTagsForStreaming(raw), 'Preparing execution...');
});

test('per-user local Nexus vault isolates GitHub tokens between users', () => {
  const store = createMemoryStorage();
  saveNexusVault({ githubToken: 'ghp_userA1234567890abcdef', githubUsername: 'alice' }, 'uid_alice', store);
  saveNexusVault({ githubToken: 'ghp_userB0987654321fedcba', githubUsername: 'bob' }, 'uid_bob', store);

  const a = loadNexusVault('uid_alice', store);
  const b = loadNexusVault('uid_bob', store);
  assert.equal(a.githubUsername, 'alice');
  assert.equal(b.githubUsername, 'bob');
  assert.notEqual(a.githubToken, b.githubToken);
  assert.equal(maskSecretToken(a.githubToken), 'ghp_us...cdef');
  assert.equal(validateGithubTokenFormat('short').ok, false);
  assert.equal(validateGithubTokenFormat('ghp_1234567890abcdefghij').ok, true);
});

test('parseGithubRepoSlug, buildCloneCommandForStep, and analyzeRepoManifests work cleanly', () => {
  assert.deepEqual(parseGithubRepoSlug('https://github.com/octocat/hello-world.git'), {
    owner: 'octocat',
    repo: 'hello-world',
    cleanUrl: 'https://github.com/octocat/hello-world.git',
  });
  assert.equal(parseGithubRepoSlug('not a repo'), null);

  const cmd = buildCloneCommandForStep('https://github.com/octocat/hello-world.git', 'hello-world', 'ghp_test123');
  assert.ok(cmd.includes('x-access-token:ghp_test123@github.com/octocat/hello-world.git'));

  const recipe = analyzeRepoManifests({
    'package.json': JSON.stringify({ scripts: { dev: 'vite', test: 'node --test' } }),
    'requirements.txt': 'fastapi\nuvicorn\n',
  });
  assert.ok(recipe.detectedStacks.includes('Node.js / JavaScript'));
  assert.ok(recipe.detectedStacks.includes('Python'));
  assert.equal(recipe.startCommand?.command, 'npm run dev');
  assert.equal(recipe.testCommand?.command, 'npm test');
});

test('diagnoseCliFailure detects missing npm/python modules and EADDRINUSE', () => {
  const npmErr = diagnoseCliFailure('node index.js', '', "Error: Cannot find module 'zod'");
  assert.equal(npmErr.suggestedFixSteps[0]?.command, 'npm install zod');

  const pyErr = diagnoseCliFailure('python app.py', '', "ModuleNotFoundError: No module named 'flask'");
  assert.equal(pyErr.suggestedFixSteps[0]?.command, 'pip install flask');

  const portErr = diagnoseCliFailure('npm run dev', '', 'Error: listen EADDRINUSE :::5173');
  assert.equal(portErr.suggestedFixSteps[0]?.kind, 'ONLINE_SEARCH');
});

test('resolvePhoneForCall resolves employees, parties, and raw phone numbers', () => {
  const employees = [{ name: 'Ramesh Patel', mobile: '+919876543210' }];
  const parties = [{ companyName: 'Shakti Castings', contactPerson: 'Kiranbhai', phone: '9825011223' }];

  assert.equal(resolvePhoneForCall('call Ramesh', employees, parties)?.phone, '+919876543210');
  assert.equal(resolvePhoneForCall('dial Shakti', employees, parties)?.phone, '9825011223');
  assert.equal(resolvePhoneForCall('call +91 99887 76655', employees, parties)?.phone, '+919988776655');
});

test('tryBuildLocalNexusPlanOrClarify produces plans for TV, LAN, and Wi-Fi queries', async () => {
  const tvMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Mere TV me YouTube open karo',
    employees: [],
    parties: [],
  });
  assert.equal(tvMatch?.plan?.steps[0]?.kind, 'TV_DISCOVER');
  assert.equal(tvMatch?.plan?.steps[1]?.kind, 'TV_OPEN_YOUTUBE');

  const lanMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Mere WiFi network se kitne devices jude hue he list nikalo',
    employees: [],
    parties: [],
  });
  assert.equal(lanMatch?.plan?.steps[0]?.kind, 'LAN_SCAN');
});

test('Electron nexusBridge blocks destructive commands and scrubs secret tokens', () => {
  assert.ok(nexusBridge.isBlockedCommand('rm -rf /'));
  assert.ok(nexusBridge.isBlockedCommand('shutdown -h now'));
  assert.equal(nexusBridge.isBlockedCommand('npm install lucide-react'), null);

  const scrubbed = nexusBridge.scrubSecrets(
    'Cloning with ghp_supersecret1234567890 and nvapi-abcdef1234567890',
    ['myCustomSecretKey']
  );
  assert.ok(!scrubbed.includes('ghp_supersecret1234567890'));
  assert.ok(!scrubbed.includes('nvapi-abcdef1234567890'));
  assert.equal(nexusBridge.lookupOuiVendor('CC:6E:A4:11:22:33'), '');
  assert.equal(nexusBridge.lookupOuiVendor('00:1A:79:11:22:33'), 'Samsung TV / Electronics');

  const resolvedRepoCwd = nexusBridge.resolveWorkspaceTarget('.', 'sample-repo');
  assert.ok(resolvedRepoCwd.endsWith(path.join('gvpl-nexus-workspace', 'sample-repo')));
});

test('tryBuildLocalNexusPlanOrClarify ignores ERP valve/directory queries and handles calls and calculator', async () => {
  const valveMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Ring joint flange stock check',
    employees: [],
    parties: [],
  });
  assert.equal(valveMatch, null);

  const dirMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Phone directory report for suppliers',
    employees: [],
    parties: [],
  });
  assert.equal(dirMatch, null);

  const callMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Ramesh ko call karo',
    employees: [{ name: 'Ramesh Patel', mobile: '+919876543210' }],
    parties: [],
  });
  assert.equal(callMatch?.plan?.steps[0]?.kind, 'OS_CALL');

  const calcMatch = await tryBuildLocalNexusPlanOrClarify({
    prompt: 'Open calculator',
    employees: [],
    parties: [],
  });
  assert.equal(calcMatch?.plan?.steps[0]?.kind, 'OS_OPEN_APP');
  assert.equal(calcMatch?.plan?.steps[0]?.target?.toLowerCase(), 'calculator');
});

test('Electron nexusBridge enforces dialog confirmation with default Cancel, sanitized child env, and safeStorage encryption', async () => {
  const sanitized = nexusBridge.buildSanitizedChildEnv({
    PATH: '/usr/bin',
    HOME: '/home/tester',
    GITHUB_TOKEN: 'ghp_secret_must_never_leak',
    FIREBASE_TOKEN: 'fb_secret',
    NVIDIA_API_KEY: 'nvapi-secret',
  });
  assert.equal(sanitized.PATH, '/usr/bin');
  assert.equal(sanitized.HOME, '/home/tester');
  assert.equal(sanitized.CI, '1');
  assert.equal(sanitized.GITHUB_TOKEN, undefined);
  assert.equal(sanitized.FIREBASE_TOKEN, undefined);
  assert.equal(sanitized.NVIDIA_API_KEY, undefined);

  const seenOpts: Array<{ defaultId: number; cancelId: number; detail: string }> = [];
  const fakeCancelDialog = {
    showMessageBox: async (_w: unknown, opts?: { defaultId: number; cancelId: number; detail: string }) => {
      const o = (opts || _w) as { defaultId: number; cancelId: number; detail: string };
      seenOpts.push(o);
      return { response: 0 };
    },
  };
  assert.equal(
    await nexusBridge.confirmCommandExecWithDialog({
      dialog: fakeCancelDialog,
      command: 'git status && echo hi',
      cwd: '/tmp/work',
    }),
    false
  );
  assert.equal(seenOpts[0].defaultId, 0);
  assert.equal(seenOpts[0].cancelId, 0);
  assert.ok(seenOpts[0].detail.includes('git status && echo hi'));
  assert.equal(
    await nexusBridge.confirmFileWriteWithDialog({
      dialog: {
        showMessageBox: async (_w: unknown, opts?: { defaultId: number; cancelId: number; detail: string }) => {
          const o = (opts || _w) as { defaultId: number; cancelId: number; detail: string };
          seenOpts.push(o);
          return { response: 1 };
        },
      },
      filePath: '/tmp/work/out.txt',
      byteLength: 12,
    }),
    true
  );
  assert.ok(seenOpts[1].detail.includes('/tmp/work/out.txt'));

  const vaultFile = path.join('/tmp', `gvpl-sec-test-${Date.now()}.json`);
  try {
    const fakeSafeStorage = {
      isEncryptionAvailable: () => true,
      encryptString: (text: string) => Buffer.from(`ENC::${text}`, 'utf8'),
      decryptString: (buf: Buffer) => {
        const s = buf.toString('utf8');
        return s.startsWith('ENC::') ? s.slice(5) : '';
      },
    };
    const handlers = nexusBridge.createSafeStorageHandlers({ safeStorage: fakeSafeStorage, vaultFilePath: vaultFile });
    assert.equal(handlers.isAvailable(), true);
    assert.equal(handlers.setItem('gh_tok', 'ghp_1234567890abcdef1234'), true);
    const rawDisk = fs.readFileSync(vaultFile, 'utf8');
    assert.ok(!rawDisk.includes('ghp_1234567890abcdef1234'));
    assert.equal(handlers.getItem('gh_tok'), 'ghp_1234567890abcdef1234');
    assert.equal(handlers.removeItem('gh_tok'), true);
    assert.equal(handlers.getItem('gh_tok'), '');
  } finally {
    if (fs.existsSync(vaultFile)) fs.unlinkSync(vaultFile);
  }
});

