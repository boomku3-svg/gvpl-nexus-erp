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

export const APP_VERSION = (import.meta.env.VITE_APP_VERSION || '2.4.0').trim();
export const APP_BUILD_CODE = Number(import.meta.env.VITE_APP_BUILD || '240') || 240;
export const GITHUB_OWNER = (import.meta.env.VITE_GITHUB_REPO_OWNER || 'boomku3-svg').trim();
export const GITHUB_REPO = (import.meta.env.VITE_GITHUB_REPO_NAME || 'gvpl-nexus-erp').trim();

export function detectPlatform(): DesktopPlatform {
  const bridge = (window as unknown as { gvplDesktop?: { platform?: string } }).gvplDesktop;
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
  return Boolean((window as unknown as { gvplDesktop?: unknown }).gvplDesktop);
}

export function openExternalUrl(url: string): void {
  const bridge = (window as unknown as { gvplDesktop?: { openExternal?: (u: string) => void } }).gvplDesktop;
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

export async function checkDesktopUpdate(
  owner: string = GITHUB_OWNER,
  repo: string = GITHUB_REPO
): Promise<{
  hasUpdate: boolean;
  manifest: DesktopReleaseManifest | null;
  error?: string;
}> {
  const releasePageUrl = `https://github.com/${owner}/${repo}/releases/tag/latest`;
  const manifestUrl = `https://github.com/${owner}/${repo}/releases/download/latest/desktop-update-manifest.json`;

  try {
    const res = await fetch(manifestUrl, { cache: 'no-store' });
    if (res.ok) {
      const json = (await res.json()) as Partial<DesktopReleaseManifest>;
      const manifest: DesktopReleaseManifest = {
        version: json.version || APP_VERSION,
        buildCode: Number(json.buildCode || 0),
        publishedAt: json.publishedAt || '',
        releaseNotes: json.releaseNotes || 'Latest GVPL Nexus ERP release.',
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
      const hasUpdate =
        manifest.buildCode > APP_BUILD_CODE || compareVersions(manifest.version, APP_VERSION) > 0;
      return { hasUpdate, manifest };
    }
  } catch {
    // Fallback to GitHub Releases REST API below
  }

  try {
    const apiRes = await fetch(`https://api.github.com/repos/${owner}/${repo}/releases/tags/latest`, {
      headers: { Accept: 'application/vnd.github+json' },
      cache: 'no-store',
    });
    if (!apiRes.ok) {
      return {
        hasUpdate: false,
        manifest: null,
        error: `Could not reach GitHub Releases (${apiRes.status}). Check internet or repository visibility.`,
      };
    }
    const rel = (await apiRes.json()) as {
      name?: string;
      body?: string;
      published_at?: string;
      html_url?: string;
      assets?: Array<{ name: string; browser_download_url: string }>;
    };
    const assets = rel.assets || [];
    const findAsset = (pred: (name: string) => boolean) =>
      assets.find((a) => pred(a.name.toLowerCase()))?.browser_download_url;
    const versionMatch = (rel.name || '').match(/v?(\d+\.\d+\.\d+)/);
    const version = versionMatch ? versionMatch[1] : APP_VERSION;

    const manifest: DesktopReleaseManifest = {
      version,
      buildCode: APP_BUILD_CODE,
      publishedAt: rel.published_at || '',
      releaseNotes: rel.body || 'Latest GVPL Nexus ERP release.',
      releasePageUrl: rel.html_url || releasePageUrl,
      windowsInstallerUrl: findAsset((n) => n.endsWith('.exe') && n.includes('setup')),
      windowsPortableUrl: findAsset((n) => n.endsWith('.exe') && n.includes('portable')),
      macArm64Url: findAsset((n) => n.endsWith('.dmg') && n.includes('arm64')),
      macX64Url: findAsset((n) => n.endsWith('.dmg') && n.includes('x64')),
      linuxAppImageUrl: findAsset((n) => n.endsWith('.appimage')),
      linuxDebUrl: findAsset((n) => n.endsWith('.deb')),
      webZipUrl: findAsset((n) => n.endsWith('.zip') && n.includes('web')),
      androidApkUrl: findAsset((n) => n.endsWith('.apk')),
    };
    const hasUpdate = compareVersions(manifest.version, APP_VERSION) > 0;
    return { hasUpdate, manifest };
  } catch (err) {
    return {
      hasUpdate: false,
      manifest: null,
      error: err instanceof Error ? err.message : 'Unable to check GitHub updates.',
    };
  }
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
