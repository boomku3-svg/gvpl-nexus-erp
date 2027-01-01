import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';

export const RELEASE_ARTIFACTS = [
  { file: 'GVPL-Nexus-ERP-Setup-win-x64.exe', urlKey: 'windowsInstallerUrl', shaKey: 'windowsInstallerSha256' },
  { file: 'GVPL-Nexus-ERP-Portable-win-x64.exe', urlKey: 'windowsPortableUrl', shaKey: 'windowsPortableSha256' },
  { file: 'GVPL-Nexus-ERP-mac-arm64.dmg', urlKey: 'macArm64Url', shaKey: 'macArm64Sha256' },
  { file: 'GVPL-Nexus-ERP-mac-x64.dmg', urlKey: 'macX64Url', shaKey: 'macX64Sha256' },
  { file: 'GVPL-Nexus-ERP-linux-x64.AppImage', urlKey: 'linuxAppImageUrl', shaKey: 'linuxAppImageSha256' },
  { file: 'GVPL-Nexus-ERP-linux-x64.deb', urlKey: 'linuxDebUrl', shaKey: 'linuxDebSha256' },
  { file: 'GVPL-Nexus-ERP-Web.zip', urlKey: 'webZipUrl', shaKey: 'webZipSha256' },
];

export function computeFileSha256(filePath) {
  const hash = crypto.createHash('sha256');
  const buf = fs.readFileSync(filePath);
  hash.update(buf);
  return hash.digest('hex');
}

export function parseSha256SumsText(rawText) {
  const map = new Map();
  if (!rawText) return map;
  for (const line of String(rawText).split(/\r?\n/)) {
    const m = line.trim().match(/^([a-fA-F0-9]{64})\s+\*?(.+)$/);
    if (m) {
      map.set(path.basename(m[2].trim()), m[1].toLowerCase());
    }
  }
  return map;
}

export function formatSha256SumsMap(sumsMap) {
  return Array.from(sumsMap.entries())
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([file, sha]) => `${sha}  ${file}`)
    .join('\n') + (sumsMap.size > 0 ? '\n' : '');
}

export function mergeDesktopReleaseArtifacts({
  dir,
  repoFull,
  version,
  buildCode,
  releaseNotes,
  publishedAt,
  existingManifest = null,
  existingSumsText = '',
  preserveExistingMeta = false,
}) {
  const base = `https://github.com/${repoFull}/releases/download/desktop-latest`;
  const androidBase = `https://github.com/${repoFull}/releases/download/latest`;
  const prev = existingManifest && typeof existingManifest === 'object' ? { ...existingManifest } : {};
  const prevChecksums =
    prev.assetChecksums && typeof prev.assetChecksums === 'object' ? { ...prev.assetChecksums } : {};
  const sumsMap = parseSha256SumsText(existingSumsText);
  const assetChecksums = {};

  const manifest = {
    version: preserveExistingMeta && prev.version ? prev.version : version,
    buildCode: preserveExistingMeta && Number(prev.buildCode || 0) > 0 ? Number(prev.buildCode) : Number(buildCode || 0),
    publishedAt: publishedAt || new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
    releaseNotes: preserveExistingMeta && prev.releaseNotes ? prev.releaseNotes : releaseNotes,
    releasePageUrl: prev.releasePageUrl || `https://github.com/${repoFull}/releases/tag/desktop-latest`,
  };

  for (const spec of RELEASE_ARTIFACTS) {
    const localPath = path.join(dir, spec.file);
    if (fs.existsSync(localPath) && fs.statSync(localPath).isFile()) {
      const sha = computeFileSha256(localPath);
      const sizeBytes = fs.statSync(localPath).size;
      manifest[spec.urlKey] = `${base}/${spec.file}`;
      manifest[spec.shaKey] = sha;
      sumsMap.set(spec.file, sha);
      assetChecksums[spec.file] = { sha256: sha, sizeBytes };
    } else {
      const preservedUrl = prev[spec.urlKey];
      const preservedSha = prev[spec.shaKey] || prevChecksums[spec.file]?.sha256 || sumsMap.get(spec.file);
      if (preservedUrl) manifest[spec.urlKey] = preservedUrl;
      if (preservedSha) {
        manifest[spec.shaKey] = preservedSha;
        sumsMap.set(spec.file, preservedSha);
        assetChecksums[spec.file] = {
          sha256: preservedSha,
          ...(prevChecksums[spec.file]?.sizeBytes ? { sizeBytes: prevChecksums[spec.file].sizeBytes } : {}),
        };
      }
    }
  }

  for (const [fname, meta] of Object.entries(prevChecksums)) {
    if (!assetChecksums[fname] && meta && typeof meta === 'object' && meta.sha256) {
      assetChecksums[fname] = meta;
    }
  }

  manifest.androidApkUrl = prev.androidApkUrl || `${androidBase}/GVPL-Nexus-ERP.apk`;
  manifest.assetChecksums = assetChecksums;

  return {
    manifest,
    sumsText: formatSha256SumsMap(sumsMap),
  };
}

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i += 1) {
    const token = argv[i];
    if (token === '--preserve-meta') {
      args.preserveMeta = true;
    } else if (token.startsWith('--') && i + 1 < argv.length) {
      args[token.slice(2)] = argv[i + 1];
      i += 1;
    }
  }
  return args;
}

if (process.argv[1] && path.resolve(process.argv[1]) === path.resolve(new URL(import.meta.url).pathname)) {
  const args = parseArgs(process.argv.slice(2));
  const dir = path.resolve(args.dir || '.');
  const existingManifestPath = args['existing-manifest'] ? path.resolve(args['existing-manifest']) : '';
  const existingSumsPath = args['existing-sums'] ? path.resolve(args['existing-sums']) : '';

  let existingManifest = null;
  if (existingManifestPath && fs.existsSync(existingManifestPath)) {
    try {
      existingManifest = JSON.parse(fs.readFileSync(existingManifestPath, 'utf8'));
    } catch {
      existingManifest = null;
    }
  }
  const existingSumsText = existingSumsPath && fs.existsSync(existingSumsPath)
    ? fs.readFileSync(existingSumsPath, 'utf8')
    : '';

  const { manifest, sumsText } = mergeDesktopReleaseArtifacts({
    dir,
    repoFull: args.repo || 'boomku3-svg/gvpl-nexus-erp',
    version: args.version || '3.0.0',
    buildCode: Number(args['build-code'] || 3000),
    releaseNotes: args['release-notes'] || 'GVPL Nexus ERP Desktop & Web release',
    existingManifest,
    existingSumsText,
    preserveExistingMeta: Boolean(args.preserveMeta),
  });

  fs.writeFileSync(path.join(dir, 'desktop-update-manifest.json'), JSON.stringify(manifest, null, 2) + '\n', 'utf8');
  fs.writeFileSync(path.join(dir, 'GVPL-Nexus-ERP-SHA256SUMS.txt'), sumsText, 'utf8');
}
