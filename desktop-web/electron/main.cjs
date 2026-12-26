const { app, BaseWindow, BrowserWindow, WebContentsView, Menu, ipcMain, shell, dialog, safeStorage } = require('electron');
const { registerNexusBridge } = require('./nexusBridge.cjs');
const http = require('http');
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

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

        const safePath = path.normalize(path.join(distDir, relPath));
        let targetFile = safePath.startsWith(distDir) && fs.existsSync(safePath) && fs.statSync(safePath).isFile()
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
      resolve(`http://localhost:${port}`);
    });
  });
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

function isAllowedGithubUpdateUrl(rawUrl) {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    const host = u.hostname.toLowerCase();
    return (
      host === 'github.com' ||
      host === 'api.github.com' ||
      host.endsWith('.githubusercontent.com')
    );
  } catch {
    return false;
  }
}

ipcMain.on('gvpl:open-external', (_event, url) => {
  if (typeof url === 'string' && /^https?:\/\//i.test(url)) {
    shell.openExternal(url).catch(() => {});
  }
});

ipcMain.handle('gvpl:fetch-json', async (_event, url) => {
  if (typeof url !== 'string' || !isAllowedGithubUpdateUrl(url)) {
    return { ok: false, status: 400, error: 'Unsupported update URL.' };
  }
  let lastError = 'Network error';
  for (let attempt = 0; attempt < 2; attempt += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 12_000);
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
          ? 'Request timed out (12s)'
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

function isAllowedAiStreamUrl(rawUrl) {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    const host = u.hostname.toLowerCase();
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '::1' ||
      host.startsWith('169.254.') ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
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

ipcMain.on('gvpl:stream-post-cancel', (_event, requestId) => {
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
  registerNexusBridge({ ipcMain, dialog, shell, safeStorage, app, getMainWindow: () => mainWindow });
  void createWindow();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      void createWindow();
    }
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
