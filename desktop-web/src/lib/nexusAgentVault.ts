export interface NexusAgentVault {
  githubToken: string;
  githubUsername: string;
  preferredWorkspacePath: string;
  routerAdminUrl: string;
  autoHealOnError: boolean;
}

const VAULT_PREFIX = 'gvpl_nexus_agent_vault_v1';
const LEGACY_UNSCOPED_KEY = VAULT_PREFIX;

const DEFAULT_VAULT: NexusAgentVault = {
  githubToken: '',
  githubUsername: '',
  preferredWorkspacePath: '',
  routerAdminUrl: '',
  autoHealOnError: true,
};

function normalizeScope(scope?: string): string {
  return (scope || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9._@-]+/g, '_');
}

function getStorageKey(scope?: string): string {
  const norm = normalizeScope(scope);
  return norm ? `${VAULT_PREFIX}::${norm}` : LEGACY_UNSCOPED_KEY;
}

function getSecureStorageBridge(): {
  isAvailable: () => boolean;
  getItem: (key: string) => string;
  setItem: (key: string, value: string) => boolean;
  removeItem: (key: string) => boolean;
} | null {
  if (typeof window === 'undefined') return null;
  const sec = (window as unknown as {
    gvplDesktop?: {
      secureStorage?: {
        isAvailable: () => boolean;
        getItem: (key: string) => string;
        setItem: (key: string, value: string) => boolean;
        removeItem: (key: string) => boolean;
      };
    };
  }).gvplDesktop?.secureStorage;
  if (!sec || typeof sec.isAvailable !== 'function') return null;
  try {
    return sec.isAvailable() ? sec : null;
  } catch {
    return null;
  }
}

function getSecureTokenKey(scope?: string): string {
  const norm = normalizeScope(scope);
  return norm ? `${VAULT_PREFIX}_token::${norm}` : `${VAULT_PREFIX}_token`;
}

import { loadWebVaultSecret, saveWebVaultSecret } from './webSecretVault';

function getBrowserVaultTokenKey(scope?: string): string {
  return `gvpl_web_sec::${getSecureTokenKey(scope)}`;
}

export function loadNexusVault(scope?: string, storageOverride?: Storage): NexusAgentVault {
  const store = storageOverride || (typeof window !== 'undefined' ? window.localStorage : null);
  const sec = storageOverride ? null : getSecureStorageBridge();
  let parsedMeta: Partial<NexusAgentVault> = {};
  let legacyPlainToken = '';
  if (store) {
    try {
      const raw = store.getItem(getStorageKey(scope));
      if (raw) {
        const parsed = JSON.parse(raw) as Partial<NexusAgentVault>;
        parsedMeta = parsed || {};
        legacyPlainToken = typeof parsed?.githubToken === 'string' ? parsed.githubToken.trim() : '';
      }
    } catch {
      parsedMeta = {};
    }
  }
  let githubToken = legacyPlainToken;
  if (sec) {
    const secKey = getSecureTokenKey(scope);
    const storedSecret = sec.getItem(secKey).trim();
    if (storedSecret) {
      githubToken = storedSecret;
    } else if (legacyPlainToken) {
      sec.setItem(secKey, legacyPlainToken);
    }
  } else if (store) {
    const browserSlot = getBrowserVaultTokenKey(scope);
    const sealed = loadWebVaultSecret(browserSlot, store).trim();
    if (sealed) {
      githubToken = sealed;
    } else if (legacyPlainToken) {
      saveWebVaultSecret(browserSlot, legacyPlainToken, store);
    }
  }
  // Scrub any legacy plaintext githubToken from localStorage metadata slot
  if (store && legacyPlainToken) {
    try {
      store.setItem(
        getStorageKey(scope),
        JSON.stringify({
          githubToken: '',
          githubUsername: typeof parsedMeta.githubUsername === 'string' ? parsedMeta.githubUsername.trim() : '',
          preferredWorkspacePath:
            typeof parsedMeta.preferredWorkspacePath === 'string' ? parsedMeta.preferredWorkspacePath.trim() : '',
          routerAdminUrl: typeof parsedMeta.routerAdminUrl === 'string' ? parsedMeta.routerAdminUrl.trim() : '',
          autoHealOnError: typeof parsedMeta.autoHealOnError === 'boolean' ? parsedMeta.autoHealOnError : true,
        })
      );
    } catch {
      // ignore quota errors
    }
  }
  if (!store && !sec) return { ...DEFAULT_VAULT };
  return {
    githubToken,
    githubUsername: typeof parsedMeta.githubUsername === 'string' ? parsedMeta.githubUsername.trim() : '',
    preferredWorkspacePath:
      typeof parsedMeta.preferredWorkspacePath === 'string' ? parsedMeta.preferredWorkspacePath.trim() : '',
    routerAdminUrl: typeof parsedMeta.routerAdminUrl === 'string' ? parsedMeta.routerAdminUrl.trim() : '',
    autoHealOnError: typeof parsedMeta.autoHealOnError === 'boolean' ? parsedMeta.autoHealOnError : true,
  };
}

export function saveNexusVault(
  next: Partial<NexusAgentVault>,
  scope?: string,
  storageOverride?: Storage
): NexusAgentVault {
  const current = loadNexusVault(scope, storageOverride);
  const merged: NexusAgentVault = {
    githubToken: next.githubToken !== undefined ? next.githubToken.trim() : current.githubToken,
    githubUsername: next.githubUsername !== undefined ? next.githubUsername.trim() : current.githubUsername,
    preferredWorkspacePath:
      next.preferredWorkspacePath !== undefined ? next.preferredWorkspacePath.trim() : current.preferredWorkspacePath,
    routerAdminUrl: next.routerAdminUrl !== undefined ? next.routerAdminUrl.trim() : current.routerAdminUrl,
    autoHealOnError: next.autoHealOnError !== undefined ? next.autoHealOnError : current.autoHealOnError,
  };
  const sec = storageOverride ? null : getSecureStorageBridge();
  const store = storageOverride || (typeof window !== 'undefined' ? window.localStorage : null);
  if (sec) {
    const secKey = getSecureTokenKey(scope);
    if (merged.githubToken) {
      sec.setItem(secKey, merged.githubToken);
    } else {
      sec.removeItem(secKey);
    }
  } else if (store) {
    saveWebVaultSecret(getBrowserVaultTokenKey(scope), merged.githubToken, store);
  }
  if (store) {
    try {
      const persisted = sec || store ? { ...merged, githubToken: '' } : merged;
      store.setItem(getStorageKey(scope), JSON.stringify(persisted));
    } catch {
      // ignore quota errors
    }
  }
  return merged;
}

export function clearGithubTokenInVault(scope?: string, storageOverride?: Storage): NexusAgentVault {
  return saveNexusVault({ githubToken: '', githubUsername: '' }, scope, storageOverride);
}

export function maskSecretToken(token?: string): string {
  const clean = (token || '').trim();
  if (!clean) return 'Not set';
  if (clean.length <= 10) return '********';
  return `${clean.slice(0, 6)}...${clean.slice(-4)}`;
}

export function validateGithubTokenFormat(token: string): { ok: boolean; reason?: string } {
  const clean = token.trim();
  if (!clean) return { ok: false, reason: 'Please enter a GitHub Personal Access Token.' };
  if (/\s/.test(clean)) return { ok: false, reason: 'GitHub token cannot contain spaces or line breaks.' };
  if (clean.length < 20) return { ok: false, reason: 'Token looks too short. Copy the full ghp_ or github_pat_ token.' };
  if (!/^(ghp_|github_pat_|gho_|ghu_)/i.test(clean)) {
    return { ok: true, reason: 'Token saved, though standard GitHub tokens usually start with ghp_ or github_pat_.' };
  }
  return { ok: true };
}

export const GITHUB_PAT_GUIDE_URL = 'https://github.com/settings/tokens/new?description=GVPL+Nexus+Agent&scopes=repo,read:user';

export const GITHUB_PAT_GUIDE_STEPS: string[] = [
  'Sign in to your GitHub account in browser (using the guided button below).',
  'Open Settings -> Developer settings -> Personal access tokens -> Tokens (classic) or Fine-grained tokens.',
  'Click "Generate new token", set Expiration (e.g. 30 or 90 days), and check "repo" + "read:user" scopes.',
  'Click "Generate token", copy the secret immediately (starts with ghp_ or github_pat_), and paste it here.',
  'Your token stays strictly on this device per your user account and is never synced to Firestore.',
];
