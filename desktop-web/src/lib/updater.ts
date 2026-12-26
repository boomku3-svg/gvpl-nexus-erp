export interface DesktopReleaseManifest {
  version: string;
  buildCode: number;
  publishedAt: string;
  releaseNotes: string;
  releasePageUrl: string;
  windowsInstallerUrl?: string;
  windowsPortableUrl?: string;
  macArm64Url?: string;
  macX64Url?: string;
  linuxAppImageUrl?: string;
  linuxDebUrl?: string;
  webZipUrl?: string;
  androidApkUrl?: string;
}

export type DesktopPlatform = 'windows' | 'mac' | 'linux' | 'web';

export const APP_VERSION = (import.meta.env.VITE_APP_VERSION || '3.0.0').trim();
export const APP_BUILD_CODE = Number(import.meta.env.VITE_APP_BUILD || '3000') || 3000;
export const GITHUB_OWNER = (import.meta.env.VITE_GITHUB_REPO_OWNER || 'boomku3-svg').trim();
export const GITHUB_REPO = (import.meta.env.VITE_GITHUB_REPO_NAME || 'gvpl-nexus-erp').trim();
export const DESKTOP_RELEASE_TAG = 'desktop-latest';

const SKIPPED_UPDATE_STORAGE_KEY = 'gvpl_skipped_desktop_update_v1';

interface ElectronDesktopBridge {
  platform?: string;
  openExternal?: (u: string) => void;
  fetchJson?: (url: string) => Promise<{ ok: boolean; status: number; data?: unknown; error?: string }>;
}

function getElectronBridge(): ElectronDesktopBridge | undefined {
  return (window as unknown as { gvplDesktop?: ElectronDesktopBridge }).gvplDesktop;
}

export function detectPlatform(): DesktopPlatform {
  const bridge = getElectronBridge();
  if (bridge?.platform) {
    if (bridge.platform === 'win32') return 'windows';
    if (bridge.platform === 'darwin') return 'mac';
    if (bridge.platform === 'linux') return 'linux';
  }
  const ua = navigator.userAgent.toLowerCase();
  if (ua.includes('win')) return 'windows';
  if (ua.includes('mac')) return 'mac';
  if (ua.includes('linux')) return 'linux';
  return 'web';
}

export function isElectronApp(): boolean {
  return Boolean(getElectronBridge());
}

export function openExternalUrl(url: string): void {
  const bridge = getElectronBridge();
  if (bridge?.openExternal) {
    bridge.openExternal(url);
  } else {
    window.open(url, '_blank', 'noopener,noreferrer');
  }
}

export function compareVersions(latest: string, current: string): number {
  const a = latest.replace(/^v/i, '').split('.').map((n) => parseInt(n, 10) || 0);
  const b = current.replace(/^v/i, '').split('.').map((n) => parseInt(n, 10) || 0);
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    const diff = (a[i] || 0) - (b[i] || 0);
    if (diff !== 0) return diff;
  }
  return 0;
}

function isNewerDesktopRelease(remoteVersion: string, remoteBuildCode: number): boolean {
  const cmp = compareVersions(remoteVersion, APP_VERSION);
  if (cmp > 0) return true;
  if (cmp < 0) return false;
  return remoteBuildCode > 0 && remoteBuildCode > APP_BUILD_CODE;
}

export function skipDesktopUpdate(version: string, buildCode: number): void {
  try {
    localStorage.setItem(SKIPPED_UPDATE_STORAGE_KEY, `${version.trim()}::${buildCode}`);
  } catch {
    // ignore storage errors
  }
}

export function clearSkippedDesktopUpdate(): void {
  try {
    localStorage.removeItem(SKIPPED_UPDATE_STORAGE_KEY);
  } catch {
    // ignore storage errors
  }
}

export function isDesktopUpdateSkipped(version: string, buildCode: number): boolean {
  try {
    const saved = localStorage.getItem(SKIPPED_UPDATE_STORAGE_KEY);
    return saved === `${version.trim()}::${buildCode}`;
  } catch {
    return false;
  }
}

export function getSkippedDesktopUpdate(): { version: string; buildCode: number } | null {
  try {
    const saved = localStorage.getItem(SKIPPED_UPDATE_STORAGE_KEY);
    if (!saved) return null;
    const [ver, code] = saved.split('::');
    if (!ver) return null;
    return { version: ver, buildCode: parseInt(code || '0', 10) || 0 };
  } catch {
    return null;
  }
}

async function fetchJsonCrossPlatform<T>(
  url: string,
  timeoutMs = 10000
): Promise<{ ok: boolean; status: number; data?: T; error?: string }> {
  const bridge = getElectronBridge();
  if (bridge?.fetchJson) {
    try {
      const res = await bridge.fetchJson(url);
      return { ok: res.ok, status: res.status, data: res.data as T | undefined, error: res.error };
    } catch (err) {
      return { ok: false, status: 0, error: err instanceof Error ? err.message : 'Network error' };
    }
  }
  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;
  try {
    const res = await fetch(url, {
      cache: 'no-store',
      headers: { Accept: 'application/json, application/vnd.github+json' },
      signal: controller?.signal,
    });
    if (!res.ok) {
      return { ok: false, status: res.status, error: `HTTP ${res.status}` };
    }
    const data = (await res.json()) as T;
    return { ok: true, status: res.status, data };
  } catch (err) {
    if (err instanceof Error && err.name === 'AbortError') {
      return { ok: false, status: 0, error: 'Request timed out after 10 seconds' };
    }
    return { ok: false, status: 0, error: err instanceof Error ? err.message : 'Network error' };
  } finally {
    if (timer) clearTimeout(timer);
  }
}

export async function checkDesktopUpdate(
  owner: string = GITHUB_OWNER,
  repo: string = GITHUB_REPO
): Promise<{
  hasUpdate: boolean;
  manifest: DesktopReleaseManifest | null;
  error?: string;
}> {
  const cleanOwner = (owner || GITHUB_OWNER).trim();
  const cleanRepo = (repo || GITHUB_REPO).trim();
  const releasePageUrl = `https://github.com/${cleanOwner}/${cleanRepo}/releases/tag/${DESKTOP_RELEASE_TAG}`;
  const manifestUrl = `https://github.com/${cleanOwner}/${cleanRepo}/releases/download/${DESKTOP_RELEASE_TAG}/desktop-update-manifest.json?t=${Date.now()}`;
  const apiTagUrl = `https://api.github.com/repos/${cleanOwner}/${cleanRepo}/releases/tags/${DESKTOP_RELEASE_TAG}`;
  const apiLatestUrl = `https://api.github.com/repos/${cleanOwner}/${cleanRepo}/releases/latest`;

  // 1. In Electron (CORS-free via main-process IPC), try static desktop-update-manifest.json first
  if (getElectronBridge()?.fetchJson) {
    const manifestRes = await fetchJsonCrossPlatform<Partial<DesktopReleaseManifest>>(manifestUrl);
    if (manifestRes.ok && manifestRes.data && manifestRes.data.version) {
      const json = manifestRes.data;
      const manifest: DesktopReleaseManifest = {
        version: json.version || APP_VERSION,
        buildCode: Number(json.buildCode || 0),
        publishedAt: json.publishedAt || '',
        releaseNotes: json.releaseNotes || 'Latest GVPL Nexus ERP Desktop & Web release.',
        releasePageUrl: json.releasePageUrl || releasePageUrl,
        windowsInstallerUrl: json.windowsInstallerUrl,
        windowsPortableUrl: json.windowsPortableUrl,
        macArm64Url: json.macArm64Url,
        macX64Url: json.macX64Url,
        linuxAppImageUrl: json.linuxAppImageUrl,
        linuxDebUrl: json.linuxDebUrl,
        webZipUrl: json.webZipUrl,
        androidApkUrl: json.androidApkUrl,
      };
      return {
        hasUpdate: isNewerDesktopRelease(manifest.version, manifest.buildCode),
        manifest,
      };
    }
  }

  // 2. GitHub Releases API for the dedicated `desktop-latest` tag (CORS-friendly on Web & fallback for Desktop)
  type GithubReleasePayload = {
    name?: string;
    tag_name?: string;
    body?: string;
    published_at?: string;
    html_url?: string;
    assets?: Array<{ name: string; browser_download_url: string }>;
  };

  let apiRes = await fetchJsonCrossPlatform<GithubReleasePayload>(apiTagUrl);

  // Fallback to /releases/latest if the dedicated desktop-latest tag has not been published yet
  if ((!apiRes.ok || !apiRes.data) && apiRes.status === 404) {
    apiRes = await fetchJsonCrossPlatform<GithubReleasePayload>(apiLatestUrl);
  }

  if (!apiRes.ok || !apiRes.data) {
    if (apiRes.status === 403) {
      return {
        hasUpdate: false,
        manifest: null,
        error: `GitHub API rate limit reached (HTTP 403). Please try again shortly or open the GitHub Releases page directly.`,
      };
    }
    if (apiRes.status === 404) {
      return {
        hasUpdate: false,
        manifest: null,
        error: `No published release found for ${cleanOwner}/${cleanRepo} (checked "${DESKTOP_RELEASE_TAG}" and latest). Run "Build GVPL Nexus ERP Desktop & Web" on GitHub Actions.`,
      };
    }
    return {
      hasUpdate: false,
      manifest: null,
      error: `Could not reach GitHub Releases (${apiRes.error || apiRes.status}). Check internet connection or open GitHub Releases directly.`,
    };
  }

  const rel = apiRes.data;
  const assets = rel.assets || [];
  const findExactOrMatch = (exactName: string, pred: (name: string) => boolean) => {
    const exactLower = exactName.toLowerCase();
    const exactHit = assets.find((a) => a.name.toLowerCase() === exactLower);
    if (exactHit) return exactHit.browser_download_url;
    return assets.find((a) => pred(a.name.toLowerCase()))?.browser_download_url;
  };

  const versionMatch = (rel.name || rel.tag_name || '').match(/v?(\d+\.\d+\.\d+)/);
  const buildMatch = (rel.body || '').match(/Build\s+(\d+)/i);
  const version = versionMatch ? versionMatch[1] : APP_VERSION;
  const parsedBuildCode = buildMatch ? parseInt(buildMatch[1], 10) || 0 : 0;

  const manifest: DesktopReleaseManifest = {
    version,
    buildCode: parsedBuildCode,
    publishedAt: rel.published_at || '',
    releaseNotes: rel.body || 'Latest GVPL Nexus ERP Desktop & Web release.',
    releasePageUrl: rel.html_url || releasePageUrl,
    windowsInstallerUrl: findExactOrMatch('GVPL-Nexus-ERP-Setup-win-x64.exe', (n) => n.endsWith('.exe') && n.includes('setup')),
    windowsPortableUrl: findExactOrMatch('GVPL-Nexus-ERP-Portable-win-x64.exe', (n) => n.endsWith('.exe') && n.includes('portable')),
    macArm64Url: findExactOrMatch('GVPL-Nexus-ERP-mac-arm64.dmg', (n) => n.endsWith('.dmg') && n.includes('arm64')),
    macX64Url: findExactOrMatch('GVPL-Nexus-ERP-mac-x64.dmg', (n) => n.endsWith('.dmg') && n.includes('x64')),
    linuxAppImageUrl: findExactOrMatch('GVPL-Nexus-ERP-linux-x64.AppImage', (n) => n.endsWith('.appimage')),
    linuxDebUrl: findExactOrMatch('GVPL-Nexus-ERP-linux-x64.deb', (n) => n.endsWith('.deb')),
    webZipUrl: findExactOrMatch('GVPL-Nexus-ERP-Web.zip', (n) => n.endsWith('.zip') && n.includes('web')),
    androidApkUrl: `https://github.com/${owner}/${repo}/releases/download/latest/GVPL-Nexus-ERP.apk`,
  };

  return {
    hasUpdate: isNewerDesktopRelease(manifest.version, manifest.buildCode),
    manifest,
  };
}

export function recommendedDownloadForPlatform(
  manifest: DesktopReleaseManifest,
  platform: DesktopPlatform
): { label: string; url: string } {
  if (platform === 'windows' && manifest.windowsInstallerUrl) {
    return { label: 'Download Windows Installer (.exe)', url: manifest.windowsInstallerUrl };
  }
  if (platform === 'mac' && (manifest.macArm64Url || manifest.macX64Url)) {
    return {
      label: 'Download macOS Installer (.dmg)',
      url: manifest.macArm64Url || manifest.macX64Url || manifest.releasePageUrl,
    };
  }
  if (platform === 'linux' && (manifest.linuxAppImageUrl || manifest.linuxDebUrl)) {
    return {
      label: 'Download Linux AppImage',
      url: manifest.linuxAppImageUrl || manifest.linuxDebUrl || manifest.releasePageUrl,
    };
  }
  return { label: 'Open GitHub Release Downloads', url: manifest.releasePageUrl };
}
