const { app, BaseWindow, BrowserWindow, WebContentsView, Menu, ipcMain, shell, dialog, safeStorage } = require('electron');
const { registerNexusBridge } = require('./nexusBridge.cjs');
const http = require('http');
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const crypto = require('crypto');
const dns = require('dns');

try {
  if (typeof dns.setDefaultResultOrder === 'function') {
    dns.setDefaultResultOrder('ipv4first');
  }
} catch {
  // ignore on runtimes without setDefaultResultOrder
}

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
};

const COMPRESSIBLE_EXTS = new Set(['.html', '.js', '.css', '.json', '.webmanifest', '.svg']);

let staticServer = null;
let mainWindow = null;

function startLoopbackServer(distDir) {
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      try {
        const reqUrl = new URL(req.url || '/', 'http://localhost');
        let relPath = decodeURIComponent(reqUrl.pathname);
        if (relPath === '/' || relPath === '') relPath = '/index.html';

        const distBase = distDir.endsWith(path.sep) ? distDir : distDir + path.sep;
        const safePath = path.normalize(path.join(distDir, relPath));
        const withinDist = safePath === distDir || safePath.startsWith(distBase);
        let targetFile = withinDist && fs.existsSync(safePath) && fs.statSync(safePath).isFile()
          ? safePath
          : path.join(distDir, 'index.html');

        const ext = path.extname(targetFile).toLowerCase();
        const contentType = MIME_TYPES[ext] || 'application/octet-stream';
        const acceptEncoding = String(req.headers['accept-encoding'] || '').toLowerCase();
        const useBrotli = COMPRESSIBLE_EXTS.has(ext) && /\bbr\b/.test(acceptEncoding);
        const useGzip = !useBrotli && COMPRESSIBLE_EXTS.has(ext) && /\bgzip\b/.test(acceptEncoding);

        const headers = {
          'Content-Type': contentType,
          'Cache-Control': 'no-cache',
          'X-Content-Type-Options': 'nosniff',
          'Content-Security-Policy':
            "default-src 'self'; script-src 'self' https://apis.google.com https://www.google.com https://www.gstatic.com; object-src 'none'; base-uri 'self'; frame-ancestors 'self'; frame-src 'self' https://*.firebaseapp.com https://accounts.google.com https://*.google.com; img-src 'self' data: blob: https:; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' data: https://fonts.gstatic.com; connect-src 'self' https: http: ws: wss:;",
        };
        if (useBrotli) {
          headers['Content-Encoding'] = 'br';
          headers['Vary'] = 'Accept-Encoding';
        } else if (useGzip) {
          headers['Content-Encoding'] = 'gzip';
          headers['Vary'] = 'Accept-Encoding';
        }
        res.writeHead(200, headers);
        const fileStream = fs.createReadStream(targetFile);
        if (useBrotli) {
          fileStream.pipe(zlib.createBrotliCompress()).pipe(res);
        } else if (useGzip) {
          fileStream.pipe(zlib.createGzip()).pipe(res);
        } else {
          fileStream.pipe(res);
        }
      } catch (err) {
        res.writeHead(500);
        res.end('Internal server error');
      }
    });

    server.on('error', (err) => {
      if (err && err.code === 'EADDRINUSE') {
        server.listen(0, '127.0.0.1');
      } else {
        reject(err);
      }
    });

    server.listen(43817, '127.0.0.1', () => {
      const addr = server.address();
      const port = typeof addr === 'object' && addr ? addr.port : 43817;
      staticServer = server;
      trustedLoopbackOrigin = `http://localhost:${port}`;
      trustedLoopbackPort = String(port);
      resolve(`http://localhost:${port}`);
    });
  });
}

let trustedLoopbackOrigin = '';
let trustedLoopbackPort = '';

function isTrustedIpcEvent(event) {
  try {
    if (mainWindow && !mainWindow.isDestroyed() && event?.sender !== mainWindow.webContents) {
      return false;
    }
    const senderUrl = String(event?.senderFrame?.url || event?.sender?.getURL?.() || '').trim();
    if (!senderUrl) return false;
    const u = new URL(senderUrl);
    if (process.env.VITE_DEV_SERVER_URL) {
      const devUrl = new URL(process.env.VITE_DEV_SERVER_URL);
      if (u.origin === devUrl.origin) return true;
    }
    if (trustedLoopbackOrigin) {
      if (u.origin === trustedLoopbackOrigin) return true;
      if (
        u.protocol === 'http:' &&
        (u.hostname === 'localhost' || u.hostname === '127.0.0.1') &&
        u.port === trustedLoopbackPort
      ) {
        return true;
      }
    }
    return false;
  } catch {
    return false;
  }
}

function isAllowedPopupOrigin(rawUrl) {
  try {
    const u = new URL(rawUrl);
    const host = u.hostname.toLowerCase();
    return (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === 'accounts.google.com' ||
      host === 'accounts.youtube.com' ||
      host.endsWith('.google.com') ||
      host.endsWith('.googleusercontent.com') ||
      host.endsWith('.gstatic.com') ||
      host.endsWith('.firebaseapp.com') ||
      host.endsWith('.web.app') ||
      host.endsWith('.googleapis.com')
    );
  } catch {
    return false;
  }
}

async function createWindow() {
  const distDir = path.join(__dirname, '..', 'dist');
  const appUrl = process.env.VITE_DEV_SERVER_URL || (await startLoopbackServer(distDir));
  const iconPath = path.join(distDir, 'icon.png');

  mainWindow = new BrowserWindow({
    width: 1360,
    height: 860,
    minWidth: 1024,
    minHeight: 680,
    title: 'GVPL Nexus ERP — Ghanshyam Valves Pvt. Ltd.',
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    backgroundColor: '#F4F6F9',
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });

  // Clean Chromium user agent for Google Sign-In OAuth popup compatibility
  const cleanUserAgent = mainWindow.webContents.getUserAgent().replace(/Electron\/[\d.]+ /g, '');
  mainWindow.webContents.setUserAgent(cleanUserAgent);

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (isAllowedPopupOrigin(url)) {
      return {
        action: 'allow',
        overrideBrowserWindowOptions: {
          parent: mainWindow,
          width: 520,
          height: 680,
          autoHideMenuBar: true,
          webPreferences: {
            contextIsolation: true,
            nodeIntegration: false,
            sandbox: true,
          },
        },
      };
    }
    shell.openExternal(url).catch(() => {});
    return { action: 'deny' };
  });

  mainWindow.webContents.on('did-create-window', (childWin) => {
    childWin.webContents.setUserAgent(cleanUserAgent);
  });

  await mainWindow.loadURL(appUrl);
  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

const VERIFIED_MIRROR_PREFIXES = [
  { label: 'Verified Mirror 1 (ghfast)', prefix: 'https://ghfast.top/' },
  { label: 'Verified Mirror 2 (gh-proxy)', prefix: 'https://gh-proxy.com/' },
];

function isAllowedGithubUpdateUrl(rawUrl) {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    const host = u.hostname.toLowerCase();
    return (
      host === 'github.com' ||
      host === 'api.github.com' ||
      host.endsWith('.githubusercontent.com') ||
      host === 'ghfast.top' ||
      host === 'gh-proxy.com' ||
      host === 'mirror.ghproxy.com'
    );
  } catch {
    return false;
  }
}

ipcMain.on('gvpl:open-external', (event, url) => {
  if (!isTrustedIpcEvent(event)) return;
  if (typeof url !== 'string' || /[\x00-\x1F\s]/.test(url)) return;
  try {
    const u = new URL(url);
    if (u.protocol !== 'https:' && u.protocol !== 'http:') return;
    if (u.username || u.password) return;
    const host = u.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      host === '169.254.169.254' ||
      host.startsWith('169.254.') ||
      host === 'metadata.google.internal' ||
      host === 'metadata.google' ||
      host === 'metadata.azure.com' ||
      host === '100.100.100.200'
    ) {
      return;
    }
    shell.openExternal(u.toString()).catch(() => {});
  } catch {
    // ignore malformed URL
  }
});

ipcMain.handle('gvpl:fetch-json', async (event, url) => {
  if (!isTrustedIpcEvent(event)) {
    return { ok: false, status: 403, error: 'Untrusted IPC sender.' };
  }
  if (typeof url !== 'string' || !isAllowedGithubUpdateUrl(url)) {
    return { ok: false, status: 400, error: 'Unsupported update URL.' };
  }
  let lastError = 'Network error';
  for (let attempt = 0; attempt < 2; attempt += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 10_000);
    try {
      const res = await fetch(url, {
        redirect: 'follow',
        signal: controller.signal,
        headers: {
          Accept: 'application/json, application/vnd.github+json',
          'User-Agent': 'GVPL-Nexus-ERP-Desktop',
          'Cache-Control': 'no-cache',
        },
      });
      if ((res.status === 429 || res.status >= 500) && attempt === 0) {
        await new Promise((r) => setTimeout(r, 450));
        continue;
      }
      if (!res.ok) {
        return { ok: false, status: res.status, error: `HTTP ${res.status}` };
      }
      const data = await res.json();
      return { ok: true, status: res.status, data };
    } catch (err) {
      lastError =
        err instanceof Error && err.name === 'AbortError'
          ? 'Request timed out (10s)'
          : err instanceof Error
          ? err.message
          : 'Network error';
      if (attempt === 0) {
        await new Promise((r) => setTimeout(r, 450));
      }
    } finally {
      clearTimeout(timer);
    }
  }
  return { ok: false, status: 0, error: lastError };
});

const activeDownloads = new Map();

function getUpdatesDownloadDir() {
  const dir = path.join(app.getPath('downloads'), 'GVPL-Nexus-ERP-Updates');
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

function sanitizeDownloadFilename(rawName, fallbackUrl) {
  let candidate = String(rawName || '').trim();
  if (!candidate) {
    try {
      const u = new URL(fallbackUrl);
      candidate = path.basename(u.pathname) || 'GVPL-Nexus-ERP-Update.exe';
    } catch {
      candidate = 'GVPL-Nexus-ERP-Update.exe';
    }
  }
  const clean = path.basename(candidate).replace(/[^A-Za-z0-9._-]/g, '_');
  if (!/\.(exe|dmg|AppImage|deb|zip)$/i.test(clean)) {
    return `${clean}.exe`;
  }
  return clean;
}

function computeFileSha256(filePath) {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex').toLowerCase()));
    stream.on('error', reject);
  });
}

async function streamRouteWithResume({
  route,
  partPath,
  expectedSizeBytes,
  cancelState,
  onProgress,
}) {
  const existingBytes = fs.existsSync(partPath) ? fs.statSync(partPath).size : 0;
  if (expectedSizeBytes > 0 && existingBytes === expectedSizeBytes) {
    onProgress(existingBytes, expectedSizeBytes, 0);
    return { status: 206, totalBytes: expectedSizeBytes };
  }
  const headers = {
    'User-Agent': 'GVPL-Nexus-ERP-Desktop',
    Accept: 'application/octet-stream, */*',
    'Cache-Control': 'no-cache',
    ...(route.headers || {}),
  };
  let offset = existingBytes > 0 ? existingBytes : 0;
  if (offset > 0) {
    headers.Range = `bytes=${offset}-`;
  }

  const attemptController = new AbortController();
  cancelState.abortCurrent = () => attemptController.abort();

  let stallTimer = null;
  const resetStallWatchdog = () => {
    if (stallTimer) clearTimeout(stallTimer);
    stallTimer = setTimeout(() => {
      cancelState.stallTriggered = true;
      attemptController.abort();
    }, 22_000);
  };
  cancelState.stallTriggered = false;
  resetStallWatchdog();

  try {
    const res = await fetch(route.url, {
      redirect: 'follow',
      signal: attemptController.signal,
      headers,
    });
    if (res.status === 416 && expectedSizeBytes > 0 && offset >= expectedSizeBytes) {
      return { status: 416, totalBytes: expectedSizeBytes };
    }
    if (!res.ok) {
      throw new Error(`HTTP ${res.status} from ${route.label}`);
    }
    const contentType = String(res.headers.get('content-type') || '').toLowerCase();
    if (contentType.includes('text/html') || contentType.includes('application/json') || contentType.includes('text/plain')) {
      throw new Error(`Unexpected response type "${contentType}" from ${route.label}`);
    }

    const isPartial = res.status === 206;
    if (!isPartial && offset > 0) {
      offset = 0;
    }

    const contentLen = Number(res.headers.get('content-length') || 0) || 0;
    const totalBytes =
      isPartial && res.headers.get('content-range')
        ? Number(String(res.headers.get('content-range')).split('/').pop() || 0) || (offset + contentLen)
        : contentLen > 0
        ? offset + contentLen
        : expectedSizeBytes;

    const body = res.body;
    if (!body) {
      throw new Error(`Empty response stream from ${route.label}`);
    }

    const writer = fs.createWriteStream(partPath, { flags: isPartial && offset > 0 ? 'a' : 'w' });
    let downloadedBytes = offset;
    let lastReportAt = 0;
    let windowStart = Date.now();
    let windowBytes = 0;
    let currentSpeed = 0;

    try {
      const reader = body.getReader();
      while (true) {
        if (cancelState.cancelled) {
          throw new Error('DOWNLOAD_CANCELLED');
        }
        const { value, done } = await reader.read();
        if (done) break;
        resetStallWatchdog();
        if (value && value.byteLength > 0) {
          await new Promise((resolveWrite, rejectWrite) => {
            const ok = writer.write(Buffer.from(value), (err) => {
              if (err) rejectWrite(err);
              else resolveWrite();
            });
            if (!ok) {
              writer.once('drain', resolveWrite);
            }
          });
          downloadedBytes += value.byteLength;
          windowBytes += value.byteLength;
          const now = Date.now();
          const elapsed = now - windowStart;
          if (elapsed >= 500) {
            currentSpeed = Math.round((windowBytes * 1000) / elapsed);
            windowStart = now;
            windowBytes = 0;
          }
          if (now - lastReportAt >= 120 || (totalBytes > 0 && downloadedBytes >= totalBytes)) {
            lastReportAt = now;
            onProgress(downloadedBytes, totalBytes, currentSpeed);
          }
        }
      }
      await new Promise((resolveEnd, rejectEnd) => {
        writer.end((err) => (err ? rejectEnd(err) : resolveEnd()));
      });
    } catch (streamErr) {
      try {
        writer.destroy();
      } catch {
        // ignore
      }
      throw streamErr;
    }

    return { status: res.status, totalBytes: totalBytes || downloadedBytes };
  } catch (err) {
    if (cancelState.cancelled) {
      throw new Error('DOWNLOAD_CANCELLED');
    }
    if (cancelState.stallTriggered) {
      throw new Error(`Connection stalled on ${route.label} (22s timeout)`);
    }
    throw err;
  } finally {
    if (stallTimer) clearTimeout(stallTimer);
    cancelState.abortCurrent = null;
  }
}

ipcMain.on('gvpl:download-start', async (event, payload) => {
  if (!isTrustedIpcEvent(event)) return;
  const { downloadId, url, apiAssetUrl, fileName, expectedSha256, expectedSizeBytes } = payload || {};
  if (!downloadId || typeof downloadId !== 'string') return;
  if (typeof url !== 'string' || !isAllowedGithubUpdateUrl(url)) {
    event.sender.send('gvpl:download-error', {
      downloadId,
      message: 'Unsupported or unsafe download URL.',
    });
    return;
  }

  const normalizedSha256 = String(expectedSha256 || '').trim().toLowerCase().replace(/[^0-9a-f]/g, '');
  const hasVerifiedSha256 = normalizedSha256.length === 64;
  const cleanSize = Math.max(0, Number(expectedSizeBytes || 0) || 0);
  const safeName = sanitizeDownloadFilename(fileName, url);
  const targetDir = getUpdatesDownloadDir();
  const targetPath = path.join(targetDir, safeName);
  const partPath = path.join(targetDir, `${safeName}.part`);

  const cancelState = {
    cancelled: false,
    stallTriggered: false,
    abortCurrent: null,
  };
  activeDownloads.set(downloadId, cancelState);

  const routes = [{ label: 'Direct GitHub (IPv4)', url }];
  if (typeof apiAssetUrl === 'string' && /^https:\/\/api\.github\.com\//i.test(apiAssetUrl)) {
    routes.push({
      label: 'GitHub API Stream',
      url: apiAssetUrl,
      headers: { Accept: 'application/octet-stream' },
    });
  }
  if (hasVerifiedSha256) {
    for (const mirror of VERIFIED_MIRROR_PREFIXES) {
      routes.push({
        label: mirror.label,
        url: `${mirror.prefix}${url}`,
      });
    }
  }

  try {
    // Clear stale partial file if target size is known and existing part is larger
    if (fs.existsSync(partPath)) {
      const staleLen = fs.statSync(partPath).size;
      if (cleanSize > 0 && staleLen > cleanSize) {
        fs.unlinkSync(partPath);
      }
    }

    let completed = false;
    let activeRouteLabel = routes[0].label;
    let lastErrMsg = 'Network connection failed.';

    for (const route of routes) {
      if (cancelState.cancelled) break;
      activeRouteLabel = route.label;
      for (let attempt = 0; attempt < 2; attempt += 1) {
        if (cancelState.cancelled) break;
        try {
          if (!event.sender.isDestroyed()) {
            const currentBytes = fs.existsSync(partPath) ? fs.statSync(partPath).size : 0;
            const pct = cleanSize > 0 ? Math.min(99, Math.round((currentBytes * 100) / cleanSize)) : 0;
            event.sender.send('gvpl:download-progress', {
              downloadId,
              percent: pct,
              downloadedBytes: currentBytes,
              totalBytes: cleanSize,
              speedBytesPerSec: 0,
              routeLabel: attempt > 0 ? `${route.label} (Retry)` : route.label,
            });
          }
          await streamRouteWithResume({
            route,
            partPath,
            expectedSizeBytes: cleanSize,
            cancelState,
            onProgress: (downloadedBytes, totalBytes, speedBytesPerSec) => {
              if (!event.sender.isDestroyed()) {
                const denom = totalBytes || cleanSize;
                const percent = denom > 0 ? Math.min(99, Math.round((downloadedBytes * 100) / denom)) : 0;
                event.sender.send('gvpl:download-progress', {
                  downloadId,
                  percent,
                  downloadedBytes,
                  totalBytes: denom,
                  speedBytesPerSec,
                  routeLabel: route.label,
                });
              }
            },
          });
          completed = true;
          break;
        } catch (err) {
          if (cancelState.cancelled || (err instanceof Error && err.message === 'DOWNLOAD_CANCELLED')) {
            throw new Error('DOWNLOAD_CANCELLED');
          }
          lastErrMsg = err instanceof Error ? err.message : 'Download stream interrupted';
          if (attempt === 0) {
            await new Promise((r) => setTimeout(r, 600));
          }
        }
      }
      if (completed) break;
    }

    if (cancelState.cancelled) {
      return;
    }
    if (!completed || !fs.existsSync(partPath)) {
      throw new Error(
        hasVerifiedSha256
          ? `All download routes failed (${lastErrMsg}).`
          : `${lastErrMsg} Note: Mirror relays skipped because release SHA-256 was missing.`
      );
    }

    const finalBytes = fs.statSync(partPath).size;
    if (finalBytes < 1024) {
      try {
        fs.unlinkSync(partPath);
      } catch {
        // ignore
      }
      throw new Error(`Downloaded file was incomplete (${finalBytes} bytes).`);
    }
    if (cleanSize > 0 && finalBytes !== cleanSize) {
      throw new Error(`Downloaded size mismatch (${finalBytes} of ${cleanSize} bytes). Resume or retry.`);
    }

    const actualSha256 = await computeFileSha256(partPath);
    if (hasVerifiedSha256 && actualSha256 !== normalizedSha256) {
      try {
        fs.unlinkSync(partPath);
      } catch {
        // ignore
      }
      throw new Error(
        `SHA-256 security check failed (expected ${normalizedSha256.slice(0, 12)}..., got ${actualSha256.slice(0, 12)}...). Removed unsafe file.`
      );
    }

    if (fs.existsSync(targetPath)) {
      try {
        fs.unlinkSync(targetPath);
      } catch {
        // ignore
      }
    }
    try {
      fs.renameSync(partPath, targetPath);
    } catch {
      fs.copyFileSync(partPath, targetPath);
      fs.unlinkSync(partPath);
    }

    if (!event.sender.isDestroyed()) {
      event.sender.send('gvpl:download-complete', {
        downloadId,
        filePath: targetPath,
        fileName: safeName,
        sha256: actualSha256,
        verified: hasVerifiedSha256,
        sizeBytes: finalBytes,
        routeLabel: activeRouteLabel,
      });
    }
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Download failed';
    if (msg !== 'DOWNLOAD_CANCELLED' && !event.sender.isDestroyed()) {
      event.sender.send('gvpl:download-error', {
        downloadId,
        message: msg,
      });
    }
  } finally {
    activeDownloads.delete(downloadId);
  }
});

ipcMain.on('gvpl:download-cancel', (event, downloadId) => {
  if (!isTrustedIpcEvent(event)) return;
  const st = activeDownloads.get(downloadId);
  if (st) {
    st.cancelled = true;
    if (typeof st.abortCurrent === 'function') {
      st.abortCurrent();
    }
    activeDownloads.delete(downloadId);
  }
});

ipcMain.handle('gvpl:download-launch', async (event, filePath) => {
  if (!isTrustedIpcEvent(event)) {
    return { ok: false, error: 'Blocked untrusted IPC origin.' };
  }
  try {
    const resolved = path.resolve(String(filePath || ''));
    const allowedDir = path.resolve(getUpdatesDownloadDir());
    if (!resolved.startsWith(allowedDir + path.sep) || !fs.existsSync(resolved)) {
      return { ok: false, error: 'Downloaded installer file was not found.' };
    }
    if (!/\.(exe|dmg|AppImage|deb|zip)$/i.test(resolved)) {
      return { ok: false, error: 'Unsupported installer file type.' };
    }
    const errMsg = await shell.openPath(resolved);
    if (errMsg) {
      return { ok: false, error: errMsg };
    }
    return { ok: true };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Failed to launch installer' };
  }
});

ipcMain.handle('gvpl:download-reveal', async (event, filePath) => {
  if (!isTrustedIpcEvent(event)) {
    return { ok: false, error: 'Blocked untrusted IPC origin.' };
  }
  try {
    const resolved = path.resolve(String(filePath || ''));
    const allowedDir = path.resolve(getUpdatesDownloadDir());
    if (!resolved.startsWith(allowedDir + path.sep) || !fs.existsSync(resolved)) {
      return { ok: false, error: 'Downloaded file was not found.' };
    }
    shell.showItemInFolder(resolved);
    return { ok: true };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Failed to open folder' };
  }
});

const gstLookupWindowTimestamps = [];

ipcMain.handle('gvpl:gst:lookup', async (event, params) => {
  if (!isTrustedIpcEvent(event)) {
    return { ok: false, status: 403, error: 'Untrusted IPC sender.' };
  }
  const gstin = String(params?.gstin || '').trim().toUpperCase();
  if (!/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$/.test(gstin)) {
    return { ok: false, status: 400, error: 'Invalid 15-character GSTIN format.' };
  }
  const now = Date.now();
  while (gstLookupWindowTimestamps.length > 0 && now - gstLookupWindowTimestamps[0] > 60_000) {
    gstLookupWindowTimestamps.shift();
  }
  if (gstLookupWindowTimestamps.length >= 15) {
    return { ok: false, status: 429, error: 'GST lookup rate limit reached (max 15 requests/min).' };
  }
  gstLookupWindowTimestamps.push(now);

  const apiKey = String(params?.apiKey || '').trim();
  const endpoints = [];
  if (apiKey && !/[/?#\s]/.test(apiKey) && apiKey.length <= 160) {
    endpoints.push({
      source: 'Custom GST API',
      url: `https://sheet.gstincheck.co.in/check/${encodeURIComponent(apiKey)}/${encodeURIComponent(gstin)}`,
    });
  }
  endpoints.push({
    source: 'Public GST Lookup',
    url: `https://commonapi.mastersindia.co/commonapis/searchgstin?gstin=${encodeURIComponent(gstin)}`,
  });

  let lastStatus = 0;
  let lastError = 'Live GST portal unreachable';
  for (const ep of endpoints) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 6500);
    try {
      const res = await fetch(ep.url, {
        redirect: 'follow',
        signal: controller.signal,
        headers: {
          Accept: 'application/json',
          'User-Agent': 'GVPL-Nexus-ERP-Desktop',
        },
      });
      lastStatus = res.status;
      if (!res.ok) {
        lastError = `HTTP ${res.status}`;
        continue;
      }
      const json = await res.json();
      const dataObj = (json && typeof json === 'object' && json.data && typeof json.data === 'object')
        ? json.data
        : json;
      const lgnm = String(dataObj?.lgnm || '').trim();
      const tradeNam = String(dataObj?.tradeNam || '').trim();
      if (!lgnm && !tradeNam) {
        lastError = 'Empty GSTIN record';
        continue;
      }
      return { ok: true, status: res.status, source: ep.source, data: json };
    } catch (err) {
      lastError =
        err instanceof Error && err.name === 'AbortError'
          ? 'GST lookup timed out'
          : err instanceof Error
          ? err.message
          : 'Network error';
    } finally {
      clearTimeout(timer);
    }
  }
  return { ok: false, status: lastStatus, error: lastError };
});

function isAllowedAiStreamUrl(rawUrl) {
  if (typeof rawUrl !== 'string' || /[\x00-\x1F\s]/.test(rawUrl)) return false;
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    if (u.username || u.password) return false;
    const host = u.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      !host ||
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '::1' ||
      host === '0.0.0.0' ||
      host.endsWith('.local') ||
      host === 'metadata.google.internal' ||
      host === 'metadata.google' ||
      host === 'metadata.azure.com' ||
      host === '100.100.100.200' ||
      host.startsWith('169.254.') ||
      host.startsWith('10.') ||
      host.startsWith('127.') ||
      host.startsWith('192.168.') ||
      host.startsWith('fc') ||
      host.startsWith('fd') ||
      host.startsWith('fe80:') ||
      /^172\.(1[6-9]|2\d|3[01])\./.test(host)
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

const activeAiStreams = new Map();

ipcMain.on('gvpl:stream-post-start', async (event, payload) => {
  const { requestId, url, headers, body, timeoutMs } = payload || {};
  if (!requestId || typeof requestId !== 'string') return;
  if (!isTrustedIpcEvent(event)) {
    if (!event?.sender?.isDestroyed?.()) {
      event.sender.send('gvpl:stream-post-error', {
        requestId,
        status: 403,
        message: 'Untrusted IPC sender.',
      });
    }
    return;
  }
  if (typeof url !== 'string' || !isAllowedAiStreamUrl(url)) {
    event.sender.send('gvpl:stream-post-error', {
      requestId,
      status: 400,
      message: 'Only public HTTPS endpoints are allowed by Desktop streaming bridge.',
    });
    return;
  }

  const controller = new AbortController();
  activeAiStreams.set(requestId, controller);
  const timer = setTimeout(() => controller.abort(), Math.min(180000, Math.max(5000, Number(timeoutMs) || 90000)));

  try {
    const safeHeaders = {};
    if (headers && typeof headers === 'object') {
      for (const [k, v] of Object.entries(headers)) {
        if (typeof v === 'string' && !/^host|content-length$/i.test(k)) {
          safeHeaders[k] = v;
        }
      }
    }
    const res = await fetch(url, {
      method: 'POST',
      headers: safeHeaders,
      body: typeof body === 'string' ? body : '',
      signal: controller.signal,
    });
    if (!res.ok) {
      const errBody = await res.text().catch(() => '');
      if (!event.sender.isDestroyed()) {
        event.sender.send('gvpl:stream-post-error', {
          requestId,
          status: res.status,
          message: `HTTP ${res.status}`,
          body: errBody.slice(0, 2000),
        });
      }
      return;
    }
    if (!res.body) {
      const text = await res.text().catch(() => '');
      if (!event.sender.isDestroyed()) {
        if (text) event.sender.send('gvpl:stream-post-chunk', { requestId, chunk: text });
        event.sender.send('gvpl:stream-post-done', { requestId });
      }
      return;
    }
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      const chunk = decoder.decode(value, { stream: true });
      if (chunk && !event.sender.isDestroyed()) {
        event.sender.send('gvpl:stream-post-chunk', { requestId, chunk });
      }
    }
    const tail = decoder.decode();
    if (tail && !event.sender.isDestroyed()) {
      event.sender.send('gvpl:stream-post-chunk', { requestId, chunk: tail });
    }
    if (!event.sender.isDestroyed()) {
      event.sender.send('gvpl:stream-post-done', { requestId });
    }
  } catch (err) {
    if (!event.sender.isDestroyed()) {
      event.sender.send('gvpl:stream-post-error', {
        requestId,
        status: 0,
        message: err instanceof Error ? err.message : 'Network error',
      });
    }
  } finally {
    clearTimeout(timer);
    activeAiStreams.delete(requestId);
  }
});

ipcMain.on('gvpl:stream-post-cancel', (event, requestId) => {
  if (!isTrustedIpcEvent(event)) return;
  const controller = activeAiStreams.get(requestId);
  if (controller) {
    controller.abort();
    activeAiStreams.delete(requestId);
  }
});

function escapeHtmlText(raw) {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function isAllowedApiPortalUrl(rawUrl) {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    const host = u.hostname.toLowerCase();
    return (
      host === 'aistudio.google.com' ||
      host === 'build.nvidia.com' ||
      host === 'openrouter.ai' ||
      host === 'accounts.google.com' ||
      host === 'login.nvgs.nvidia.com' ||
      host.endsWith('.openrouter.ai') ||
      host.endsWith('.nvidia.com') ||
      host.endsWith('.google.com') ||
      host.endsWith('.googleusercontent.com') ||
      host.endsWith('.gstatic.com') ||
      host.endsWith('.googleapis.com')
    );
  } catch {
    return false;
  }
}

let activeApiPortalWindow = null;

function buildPortalBannerDataUrl(email, providerLabel) {
  const safeEmail = escapeHtmlText(email || 'your account');
  const safeProvider = escapeHtmlText(providerLabel || 'API Provider');
  const html = `<!doctype html>
<html>
<head>
<meta charset="utf-8" />
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
  body { background: #0f172a; color: #f8fafc; height: 58px; display: flex; align-items: center; justify-content: space-between; padding: 0 14px; border-bottom: 1px solid #334155; gap: 12px; overflow: hidden; }
  .steps { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
  .title { font-size: 11px; font-weight: 700; color: #38bdf8; letter-spacing: 0.02em; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .hint { font-size: 11px; color: #e2e8f0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .hint strong { color: #ffffff; }
  .actions { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
  a.btn { display: inline-flex; align-items: center; justify-content: center; text-decoration: none; font-size: 11px; font-weight: 600; padding: 7px 12px; border-radius: 6px; border: 1px solid #475569; color: #f8fafc; background: #1e293b; cursor: pointer; white-space: nowrap; }
  a.btn:hover { background: #334155; }
  a.btn-primary { background: #10b981; border-color: #059669; color: #ffffff; }
  a.btn-primary:hover { background: #059669; }
</style>
</head>
<body>
  <div class="steps">
    <div class="title">GVPL Nexus ERP &mdash; ${safeProvider} Setup</div>
    <div class="hint">1. Sign in with <strong>${safeEmail}</strong> &rarr; 2. Generate &amp; Copy API Key &rarr; 3. Close window to Auto-Analyze</div>
  </div>
  <div class="actions">
    <a class="btn" href="gvpl-portal://open-browser">Open in System Browser</a>
    <a class="btn btn-primary" href="gvpl-portal://close">Close &amp; Analyze</a>
  </div>
</body>
</html>`;
  return `data:text/html;charset=utf-8,${encodeURIComponent(html)}`;
}

ipcMain.handle('gvpl:open-api-portal', async (event, params) => {
  if (!isTrustedIpcEvent(event)) {
    return { ok: false, error: 'Untrusted IPC sender.' };
  }
  const targetUrl = typeof params?.url === 'string' ? params.url : '';
  const email = typeof params?.email === 'string' ? params.email : '';
  const providerLabel = typeof params?.providerLabel === 'string' ? params.providerLabel : 'API Provider';

  if (!isAllowedApiPortalUrl(targetUrl)) {
    return { ok: false, error: 'Blocked unsupported portal URL.' };
  }

  try {
    if (activeApiPortalWindow && !activeApiPortalWindow.isDestroyed()) {
      activeApiPortalWindow.focus();
      return { ok: true, reused: true };
    }
  } catch {
    activeApiPortalWindow = null;
  }

  const sender = event.sender;
  const notifyClosed = () => {
    activeApiPortalWindow = null;
    if (sender && !sender.isDestroyed()) {
      sender.send('gvpl:api-portal-closed', { url: targetUrl });
    }
  };

  const cleanUa = mainWindow && !mainWindow.isDestroyed()
    ? mainWindow.webContents.getUserAgent().replace(/Electron\/[\d.]+ /g, '')
    : undefined;

  try {
    const portalWin = new BaseWindow({
      parent: mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined,
      modal: true,
      width: 1020,
      height: 760,
      minWidth: 760,
      minHeight: 540,
      title: `${providerLabel} — Quick API Setup`,
      backgroundColor: '#0f172a',
      autoHideMenuBar: true,
    });
    activeApiPortalWindow = portalWin;

    const bannerHeight = 58;
    const bannerView = new WebContentsView({
      webPreferences: {
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });
    const contentView = new WebContentsView({
      webPreferences: {
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });

    if (cleanUa) {
      contentView.webContents.setUserAgent(cleanUa);
    }

    portalWin.contentView.addChildView(bannerView);
    portalWin.contentView.addChildView(contentView);

    const layoutViews = () => {
      if (portalWin.isDestroyed()) return;
      const [w, h] = portalWin.getContentSize();
      bannerView.setBounds({ x: 0, y: 0, width: w, height: bannerHeight });
      contentView.setBounds({ x: 0, y: bannerHeight, width: w, height: Math.max(0, h - bannerHeight) });
    };
    layoutViews();
    portalWin.on('resize', layoutViews);

    bannerView.webContents.on('will-navigate', (navEvent, navUrl) => {
      if (navUrl === 'gvpl-portal://open-browser') {
        navEvent.preventDefault();
        shell.openExternal(targetUrl).catch(() => {});
      } else if (navUrl === 'gvpl-portal://close') {
        navEvent.preventDefault();
        if (!portalWin.isDestroyed()) portalWin.close();
      } else if (!navUrl.startsWith('data:text/html')) {
        navEvent.preventDefault();
      }
    });

    contentView.webContents.setWindowOpenHandler(({ url }) => {
      if (isAllowedApiPortalUrl(url)) {
        return {
          action: 'allow',
          overrideBrowserWindowOptions: {
            width: 540,
            height: 700,
            autoHideMenuBar: true,
            webPreferences: {
              contextIsolation: true,
              nodeIntegration: false,
              sandbox: true,
            },
          },
        };
      }
      shell.openExternal(url).catch(() => {});
      return { action: 'deny' };
    });

    contentView.webContents.on('did-create-window', (childWin) => {
      if (cleanUa) childWin.webContents.setUserAgent(cleanUa);
    });

    portalWin.on('closed', notifyClosed);

    await bannerView.webContents.loadURL(buildPortalBannerDataUrl(email, providerLabel));
    await contentView.webContents.loadURL(targetUrl);
    return { ok: true, mode: 'in_app_banner' };
  } catch (err) {
    // Fallback to plain BrowserWindow or system browser
    try {
      const fallbackWin = new BrowserWindow({
        parent: mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined,
        modal: true,
        width: 1000,
        height: 740,
        title: `${providerLabel} — Quick API Setup`,
        autoHideMenuBar: true,
        webPreferences: {
          contextIsolation: true,
          nodeIntegration: false,
          sandbox: true,
        },
      });
      activeApiPortalWindow = fallbackWin;
      if (cleanUa) fallbackWin.webContents.setUserAgent(cleanUa);
      fallbackWin.on('closed', notifyClosed);
      await fallbackWin.loadURL(targetUrl);
      return { ok: true, mode: 'browser_window' };
    } catch {
      shell.openExternal(targetUrl).catch(() => {});
      return { ok: true, mode: 'system_browser', warning: err instanceof Error ? err.message : undefined };
    }
  }
});

app.whenReady().then(() => {
  Menu.setApplicationMenu(null);
  registerNexusBridge({
    ipcMain,
    dialog,
    shell,
    safeStorage,
    app,
    getMainWindow: () => mainWindow,
    isTrustedIpcSender: isTrustedIpcEvent,
  });
  void createWindow();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      void createWindow();
    }
  });
});

let presenceOfflineTarget = null;
let presenceFlushingOnQuit = false;

ipcMain.on('gvpl:presence-offline-target', (event, target) => {
  if (!isTrustedIpcEvent(event)) return;
  presenceOfflineTarget = target && typeof target === 'object' && target.projectId && target.idToken && target.sessionDocId
    ? target
    : null;
});

async function flushElectronPresenceOffline(target) {
  if (!target?.projectId || !target?.idToken || !target?.sessionDocId || !target?.workspaceId) return;
  const dbId = target.databaseId || '(default)';
  const docPath = `projects/${encodeURIComponent(target.projectId)}/databases/${encodeURIComponent(dbId)}/documents/workspaces/${encodeURIComponent(target.workspaceId)}/presence_sessions/${encodeURIComponent(target.sessionDocId)}`;
  const updateMask = ['platform', 'status', 'displayName', 'role', 'appVersion', 'lastSeen', 'clientHeartbeatMs', 'memberUids', 'updatedAt']
    .map((f) => `updateMask.fieldPaths=${encodeURIComponent(f)}`)
    .join('&');
  const url = `https://firestore.googleapis.com/v1/${docPath}?${updateMask}`;
  const nowIso = new Date().toISOString();
  const nowMs = Date.now();
  const memberUids = Array.isArray(target.memberUids) ? target.memberUids.slice(0, 200) : [];
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 1500);
  try {
    await fetch(url, {
      method: 'PATCH',
      signal: controller.signal,
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${target.idToken}`,
      },
      body: JSON.stringify({
        fields: {
          platform: { stringValue: String(target.platform || 'desktop') },
          status: { stringValue: 'offline' },
          displayName: { stringValue: String(target.displayName || 'GVPL Staff').slice(0, 120) },
          role: { stringValue: String(target.role || 'staff').slice(0, 32) },
          appVersion: { stringValue: String(target.appVersion || '').slice(0, 40) },
          lastSeen: { timestampValue: nowIso },
          clientHeartbeatMs: { integerValue: String(nowMs) },
          memberUids: {
            arrayValue: {
              values: memberUids.map((u) => ({ stringValue: String(u) })),
            },
          },
          updatedAt: { timestampValue: nowIso },
        },
      }),
    });
  } catch {
    // ignore quit network timeout
  } finally {
    clearTimeout(timer);
  }
}

app.on('before-quit', (event) => {
  if (presenceFlushingOnQuit || !presenceOfflineTarget) return;
  const target = presenceOfflineTarget;
  presenceOfflineTarget = null;
  presenceFlushingOnQuit = true;
  event.preventDefault();
  flushElectronPresenceOffline(target).finally(() => {
    app.quit();
  });
});

app.on('window-all-closed', () => {
  if (staticServer) {
    try {
      staticServer.close();
    } catch {
      // ignore
    }
  }
  if (process.platform !== 'darwin') {
    app.quit();
  }
});
