import {
  analyzeRepoManifests,
  isElectronNexusAvailable,
  type OnlineSearchResult,
  type RepoSetupRecipe,
} from './nexusAgentTypes';
import { resilientFetch } from './resilientFetch';

export interface GithubRepoSummary {
  fullName: string;
  name: string;
  owner: string;
  isPrivate: boolean;
  defaultBranch: string;
  htmlUrl: string;
  cloneUrl: string;
  language: string;
  description: string;
}

export interface GithubRepoInspection {
  ok: boolean;
  slug: string;
  repoUrl: string;
  defaultBranch: string;
  isPrivate: boolean;
  description: string;
  filesFound: string[];
  recipe: RepoSetupRecipe;
  readmeExcerpt: string;
  error?: string;
}

export function parseGithubRepoSlug(raw: string): { owner: string; repo: string; cleanUrl: string } | null {
  const trimmed = (raw || '').trim().replace(/\.git$/i, '').replace(/\/+$/, '');
  if (!trimmed) return null;
  const urlMatch = trimmed.match(/github\.com[/:]([A-Za-z0-9_.-]+)\/([A-Za-z0-9_.-]+)/i);
  if (urlMatch) {
    return {
      owner: urlMatch[1],
      repo: urlMatch[2],
      cleanUrl: `https://github.com/${urlMatch[1]}/${urlMatch[2]}.git`,
    };
  }
  const shortMatch = trimmed.match(/^([A-Za-z0-9_.-]+)\/([A-Za-z0-9_.-]+)$/);
  if (shortMatch) {
    return {
      owner: shortMatch[1],
      repo: shortMatch[2],
      cleanUrl: `https://github.com/${shortMatch[1]}/${shortMatch[2]}.git`,
    };
  }
  return null;
}

function githubHeaders(token?: string): Record<string, string> {
  const h: Record<string, string> = {
    Accept: 'application/vnd.github+json',
  };
  const clean = (token || '').trim();
  if (clean) {
    h.Authorization = `Bearer ${clean}`;
  }
  return h;
}

export async function verifyGithubToken(token: string): Promise<{
  ok: boolean;
  login?: string;
  name?: string;
  error?: string;
}> {
  const clean = token.trim();
  if (!clean) return { ok: false, error: 'GitHub token is empty.' };
  try {
    const res = await resilientFetch(
      'https://api.github.com/user',
      { headers: githubHeaders(clean) },
      { timeoutMs: 12_000, maxRetries: 1, circuitKey: 'github_api' }
    );
    if (!res.ok) {
      return {
        ok: false,
        error: res.status === 401 ? 'Invalid or expired GitHub token (HTTP 401).' : `GitHub API returned HTTP ${res.status}.`,
      };
    }
    const data = (await res.json()) as { login?: string; name?: string };
    return {
      ok: true,
      login: data.login || 'github-user',
      name: data.name || data.login || 'GitHub User',
    };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Network error connecting to GitHub.' };
  }
}

export async function listGithubRepos(token: string): Promise<{ ok: boolean; repos: GithubRepoSummary[]; error?: string }> {
  try {
    const res = await resilientFetch(
      'https://api.github.com/user/repos?sort=updated&per_page=15',
      { headers: githubHeaders(token) },
      { timeoutMs: 12_000, maxRetries: 1, circuitKey: 'github_api' }
    );
    if (!res.ok) {
      return { ok: false, repos: [], error: `Could not fetch repositories (HTTP ${res.status}).` };
    }
    const arr = (await res.json()) as Array<Record<string, unknown>>;
    const repos: GithubRepoSummary[] = arr.map((r) => {
      const ownerObj = (r.owner || {}) as Record<string, unknown>;
      return {
        fullName: String(r.full_name || ''),
        name: String(r.name || ''),
        owner: String(ownerObj.login || ''),
        isPrivate: Boolean(r.private),
        defaultBranch: String(r.default_branch || 'main'),
        htmlUrl: String(r.html_url || ''),
        cloneUrl: String(r.clone_url || ''),
        language: String(r.language || 'Code'),
        description: String(r.description || ''),
      };
    });
    return { ok: true, repos };
  } catch (err) {
    return { ok: false, repos: [], error: err instanceof Error ? err.message : 'GitHub repository fetch failed.' };
  }
}

async function fetchGithubRawFile(owner: string, repo: string, filePath: string, token?: string): Promise<string | null> {
  try {
    const res = await resilientFetch(
      `https://api.github.com/repos/${owner}/${repo}/contents/${filePath}`,
      { headers: githubHeaders(token) },
      { timeoutMs: 10_000, maxRetries: 1, circuitKey: 'github_api' }
    );
    if (!res.ok) return null;
    const data = (await res.json()) as { content?: string; encoding?: string };
    if (data.content && data.encoding === 'base64') {
      const binary = atob(data.content.replace(/\n/g, ''));
      const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
      return new TextDecoder().decode(bytes);
    }
    return null;
  } catch {
    return null;
  }
}

export async function inspectGithubRepoForSetup(repoInput: string, token?: string): Promise<GithubRepoInspection> {
  const slug = parseGithubRepoSlug(repoInput);
  if (!slug) {
    return {
      ok: false,
      slug: '',
      repoUrl: repoInput,
      defaultBranch: 'main',
      isPrivate: false,
      description: '',
      filesFound: [],
      recipe: analyzeRepoManifests({}),
      readmeExcerpt: '',
      error: 'Enter a valid GitHub repository URL or owner/repo slug.',
    };
  }

  try {
    const metaRes = await resilientFetch(
      `https://api.github.com/repos/${slug.owner}/${slug.repo}`,
      { headers: githubHeaders(token) },
      { timeoutMs: 12_000, maxRetries: 1, circuitKey: 'github_api' }
    );
    if (!metaRes.ok) {
      return {
        ok: false,
        slug: `${slug.owner}/${slug.repo}`,
        repoUrl: slug.cleanUrl,
        defaultBranch: 'main',
        isPrivate: false,
        description: '',
        filesFound: [],
        recipe: analyzeRepoManifests({}),
        readmeExcerpt: '',
        error:
          metaRes.status === 404
            ? 'Repository not found (if private, connect your GitHub Personal Access Token first).'
            : `GitHub API returned HTTP ${metaRes.status}.`,
      };
    }

    const meta = (await metaRes.json()) as {
      default_branch?: string;
      private?: boolean;
      description?: string;
    };

    const contentsRes = await resilientFetch(
      `https://api.github.com/repos/${slug.owner}/${slug.repo}/contents`,
      { headers: githubHeaders(token) },
      { timeoutMs: 12_000, maxRetries: 1, circuitKey: 'github_api' }
    );
    const rootEntries = contentsRes.ok ? ((await contentsRes.json()) as Array<{ name?: string }>) : [];
    const filesFound = Array.isArray(rootEntries) ? rootEntries.map((e) => String(e.name || '')).filter(Boolean) : [];

    const manifestsToProbe = ['package.json', 'requirements.txt', 'pyproject.toml', 'build.gradle.kts', 'build.gradle', 'Cargo.toml', 'README.md'];
    const fetchedManifests: Record<string, string> = {};
    await Promise.all(
      manifestsToProbe
        .filter((f) => filesFound.some((found) => found.toLowerCase() === f.toLowerCase()))
        .map(async (target) => {
          const exactName = filesFound.find((found) => found.toLowerCase() === target.toLowerCase()) || target;
          const text = await fetchGithubRawFile(slug.owner, slug.repo, exactName, token);
          if (text) {
            fetchedManifests[target] = text;
          }
        })
    );

    const readmeKey = Object.keys(fetchedManifests).find((k) => k.toLowerCase() === 'readme.md');
    const recipe = analyzeRepoManifests(fetchedManifests);

    return {
      ok: true,
      slug: `${slug.owner}/${slug.repo}`,
      repoUrl: slug.cleanUrl,
      defaultBranch: meta.default_branch || 'main',
      isPrivate: Boolean(meta.private),
      description: meta.description || '',
      filesFound,
      recipe,
      readmeExcerpt: (fetchedManifests['README.md'] || (readmeKey ? fetchedManifests[readmeKey] : '')).slice(0, 600),
    };
  } catch (err) {
    return {
      ok: false,
      slug: `${slug.owner}/${slug.repo}`,
      repoUrl: slug.cleanUrl,
      defaultBranch: 'main',
      isPrivate: false,
      description: '',
      filesFound: [],
      recipe: analyzeRepoManifests({}),
      readmeExcerpt: '',
      error: err instanceof Error ? err.message : 'Failed to inspect repository.',
    };
  }
}

export async function runOnlineResearch(query: string, source = 'ALL'): Promise<{
  ok: boolean;
  results: OnlineSearchResult[];
  error?: string;
}> {
  const clean = query.trim();
  if (!clean) return { ok: false, results: [], error: 'Search query cannot be empty.' };

  if (isElectronNexusAvailable() && window.gvplDesktop?.nexus?.webSearch) {
    const res = await window.gvplDesktop.nexus.webSearch({ query: clean, source });
    if (res.ok && res.results.length > 0) {
      return res;
    }
  }

  const results: OnlineSearchResult[] = [];
  const tasks: Promise<void>[] = [];

  tasks.push(
    resilientFetch(
      `https://api.github.com/search/repositories?q=${encodeURIComponent(clean)}&per_page=4`,
      { headers: { Accept: 'application/vnd.github+json' } },
      { timeoutMs: 8000, maxRetries: 1, circuitKey: 'github_search' }
    )
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        for (const item of ((data as { items?: Array<Record<string, unknown>> })?.items || []).slice(0, 4)) {
          results.push({
            source: 'GITHUB_REPO',
            title: String(item.full_name || ''),
            url: String(item.html_url || ''),
            snippet: `${String(item.description || 'Repository')} | Stars: ${Number(item.stargazers_count || 0)} | Lang: ${String(item.language || '-')}`,
          });
        }
      })
      .catch(() => {})
  );

  tasks.push(
    resilientFetch(
      `https://registry.npmjs.org/-/v1/search?text=${encodeURIComponent(clean)}&size=3`,
      {},
      { timeoutMs: 8000, maxRetries: 1, circuitKey: 'npm_search' }
    )
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        for (const obj of ((data as { objects?: Array<{ package?: Record<string, unknown> }> })?.objects || []).slice(0, 3)) {
          const p = obj.package;
          if (p?.name) {
            const links = (p.links || {}) as Record<string, unknown>;
            results.push({
              source: 'NPM',
              title: `${String(p.name)}@${String(p.version || 'latest')}`,
              url: String(links.npm || `https://www.npmjs.com/package/${String(p.name)}`),
              snippet: String(p.description || 'npm package').slice(0, 240),
            });
          }
        }
      })
      .catch(() => {})
  );

  tasks.push(
    resilientFetch(
      `https://api.stackexchange.com/2.3/search/advanced?order=desc&sort=relevance&q=${encodeURIComponent(clean)}&site=stackoverflow&pagesize=3`,
      {},
      { timeoutMs: 8000, maxRetries: 1, circuitKey: 'stackoverflow_search' }
    )
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        for (const q of ((data as { items?: Array<Record<string, unknown>> })?.items || []).slice(0, 3)) {
          results.push({
            source: 'STACKOVERFLOW',
            title: String(q.title || ''),
            url: String(q.link || ''),
            snippet: `Score: ${Number(q.score || 0)} | Answers: ${Number(q.answer_count || 0)} | Answered: ${Boolean(q.is_answered)}`,
          });
        }
      })
      .catch(() => {})
  );

  await Promise.all(tasks);
  return { ok: true, results };
}

export function resolvePhoneForCall(
  query: string,
  employees: Array<{ name: string; phone?: string; mobile?: string }>,
  parties: Array<{ companyName: string; contactPerson?: string; mobile?: string; phone?: string }>
): { matchedName: string; phone: string } | null {
  const digits = query.replace(/[^0-9+]/g, '');
  if (digits.length >= 7) {
    return { matchedName: digits, phone: digits };
  }
  const clean = query
    .toLowerCase()
    .replace(/\b(call|dial|phone|ring|karo|ko|lagao|please|plz)\b/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  if (!clean) return null;

  for (const emp of employees) {
    const p = emp.mobile || emp.phone || '';
    if (p && emp.name.toLowerCase().includes(clean)) {
      return { matchedName: emp.name, phone: p };
    }
  }
  for (const party of parties) {
    const p = party.mobile || party.phone || '';
    if (
      p &&
      (party.companyName.toLowerCase().includes(clean) || (party.contactPerson || '').toLowerCase().includes(clean))
    ) {
      return { matchedName: party.contactPerson || party.companyName, phone: p };
    }
  }
  return null;
}

export function buildCloneCommandForStep(repoUrl: string, folderName: string, token?: string): string {
  const cleanUrl = repoUrl.trim().replace(/\/+$/, '');
  const safeFolder = folderName.replace(/[^a-zA-Z0-9._-]/g, '-');
  if (token && token.trim() && cleanUrl.startsWith('https://github.com/')) {
    const authed = cleanUrl.replace('https://github.com/', `https://x-access-token:${token.trim()}@github.com/`);
    return `git clone "${authed}" "${safeFolder}"`;
  }
  return `git clone "${cleanUrl}" "${safeFolder}"`;
}
