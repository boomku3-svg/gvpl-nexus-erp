const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('gvplDesktop', {
  platform: process.platform,
  arch: process.arch,
  openExternal: (url) => {
    if (typeof url === 'string' && /^https?:\/\//i.test(url)) {
      ipcRenderer.send('gvpl:open-external', url);
    }
  },
  fetchJson: (url) => {
    if (typeof url !== 'string' || !/^https:\/\//i.test(url)) {
      return Promise.resolve({ ok: false, status: 400, error: 'Invalid URL' });
    }
    return ipcRenderer.invoke('gvpl:fetch-json', url);
  },
  lookupGstin: (params) => {
    const gstin = typeof params?.gstin === 'string' ? params.gstin : '';
    const apiKey = typeof params?.apiKey === 'string' ? params.apiKey : '';
    return ipcRenderer.invoke('gvpl:gst:lookup', { gstin, apiKey });
  },
  setPresenceOfflineTarget: (target) => {
    ipcRenderer.send('gvpl:presence-offline-target', target && typeof target === 'object' ? target : null);
  },
  download: {
    start: (params, handlers) => {
      const downloadId = `dl_${Date.now()}_${Math.random().toString(36).slice(2, 9)}`;
      const cleanup = () => {
        ipcRenderer.removeListener('gvpl:download-progress', onProgress);
        ipcRenderer.removeListener('gvpl:download-complete', onComplete);
        ipcRenderer.removeListener('gvpl:download-error', onError);
      };
      const onProgress = (_ev, data) => {
        if (data && data.downloadId === downloadId) {
          handlers?.onProgress?.(data);
        }
      };
      const onComplete = (_ev, data) => {
        if (data && data.downloadId === downloadId) {
          cleanup();
          handlers?.onComplete?.(data);
        }
      };
      const onError = (_ev, data) => {
        if (data && data.downloadId === downloadId) {
          cleanup();
          handlers?.onError?.(data?.message || 'Download failed');
        }
      };
      ipcRenderer.on('gvpl:download-progress', onProgress);
      ipcRenderer.on('gvpl:download-complete', onComplete);
      ipcRenderer.on('gvpl:download-error', onError);
      ipcRenderer.send('gvpl:download-start', {
        downloadId,
        url: params?.url || '',
        apiAssetUrl: params?.apiAssetUrl || '',
        fileName: params?.fileName || '',
        expectedSha256: params?.expectedSha256 || '',
        expectedSizeBytes: params?.expectedSizeBytes || 0,
      });
      return {
        cancel: () => {
          cleanup();
          ipcRenderer.send('gvpl:download-cancel', downloadId);
        },
      };
    },
    launch: (filePath) => ipcRenderer.invoke('gvpl:download-launch', filePath),
    reveal: (filePath) => ipcRenderer.invoke('gvpl:download-reveal', filePath),
  },
  streamPost: (params, handlers) => {
    const requestId = `ai_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
    const onChunk = (_ev, data) => {
      if (data && data.requestId === requestId && typeof data.chunk === 'string') {
        handlers?.onChunk?.(data.chunk);
      }
    };
    const cleanup = () => {
      ipcRenderer.removeListener('gvpl:stream-post-chunk', onChunk);
      ipcRenderer.removeListener('gvpl:stream-post-done', onDone);
      ipcRenderer.removeListener('gvpl:stream-post-error', onError);
    };
    const onDone = (_ev, data) => {
      if (data && data.requestId === requestId) {
        cleanup();
        handlers?.onDone?.();
      }
    };
    const onError = (_ev, data) => {
      if (data && data.requestId === requestId) {
        cleanup();
        handlers?.onError?.({
          status: data.status || 0,
          message: data.message || 'Stream error',
          body: data.body || '',
        });
      }
    };
    ipcRenderer.on('gvpl:stream-post-chunk', onChunk);
    ipcRenderer.on('gvpl:stream-post-done', onDone);
    ipcRenderer.on('gvpl:stream-post-error', onError);
    ipcRenderer.send('gvpl:stream-post-start', {
      requestId,
      url: params?.url || '',
      headers: params?.headers || {},
      body: params?.body || '',
      timeoutMs: params?.timeoutMs || 90000,
    });
    return {
      cancel: () => {
        cleanup();
        ipcRenderer.send('gvpl:stream-post-cancel', requestId);
      },
    };
  },
  openApiPortal: (params) => {
    const safeUrl = typeof params?.url === 'string' && /^https:\/\//i.test(params.url) ? params.url : '';
    if (!safeUrl) {
      return Promise.resolve({ ok: false, error: 'Invalid portal URL' });
    }
    return ipcRenderer.invoke('gvpl:open-api-portal', {
      url: safeUrl,
      email: typeof params?.email === 'string' ? params.email.slice(0, 180) : '',
      providerLabel: typeof params?.providerLabel === 'string' ? params.providerLabel.slice(0, 80) : 'API Provider',
    });
  },
  onApiPortalClosed: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const handler = (_ev, data) => callback(data || {});
    ipcRenderer.on('gvpl:api-portal-closed', handler);
    return () => ipcRenderer.removeListener('gvpl:api-portal-closed', handler);
  },
  nexus: {
    getWorkspaceInfo: () => ipcRenderer.invoke('gvpl:nexus-workspace-info'),
    pickFolder: () => ipcRenderer.invoke('gvpl:nexus-pick-folder'),
    fsList: (params) => ipcRenderer.invoke('gvpl:nexus-fs-list', params || {}),
    fsRead: (params) => ipcRenderer.invoke('gvpl:nexus-fs-read', params || {}),
    fsWrite: (params) => ipcRenderer.invoke('gvpl:nexus-fs-write', params || {}),
    execCommand: (params, handlers) => {
      const execId = `cli_${Date.now()}_${Math.random().toString(36).slice(2, 9)}`;
      const onData = (_ev, data) => {
        if (data && data.execId === execId) {
          handlers?.onData?.(data.stream || 'stdout', data.chunk || '');
        }
      };
      const cleanup = () => {
        ipcRenderer.removeListener('gvpl:nexus-exec-data', onData);
        ipcRenderer.removeListener('gvpl:nexus-exec-done', onDone);
      };
      const onDone = (_ev, data) => {
        if (data && data.execId === execId) {
          cleanup();
          handlers?.onDone?.({
            code: typeof data.code === 'number' ? data.code : 1,
            signal: data.signal || null,
            error: data.error || undefined,
            durationMs: data.durationMs || 0,
          });
        }
      };
      ipcRenderer.on('gvpl:nexus-exec-data', onData);
      ipcRenderer.on('gvpl:nexus-exec-done', onDone);
      ipcRenderer.send('gvpl:nexus-exec-start', {
        execId,
        command: params?.command || '',
        cwd: params?.cwd || '',
        timeoutMs: params?.timeoutMs || 120000,
        scrubSecrets: Array.isArray(params?.scrubSecrets) ? params.scrubSecrets : [],
      });
      return {
        cancel: () => {
          cleanup();
          ipcRenderer.send('gvpl:nexus-exec-cancel', execId);
        },
      };
    },
    lanScan: (params) => ipcRenderer.invoke('gvpl:nexus-lan-scan', params || {}),
    discoverTvs: () => ipcRenderer.invoke('gvpl:nexus-tv-discover'),
    openYoutubeOnTv: (params) => ipcRenderer.invoke('gvpl:nexus-tv-open-youtube', params || {}),
    osAction: (params) => ipcRenderer.invoke('gvpl:nexus-os-action', params || {}),
    webSearch: (params) => ipcRenderer.invoke('gvpl:nexus-web-search', params || {}),
  },
  secureStorage: {
    isAvailable: () => {
      try {
        return Boolean(ipcRenderer.sendSync('gvpl:secure-available'));
      } catch {
        return false;
      }
    },
    getItem: (key) => {
      try {
        return typeof key === 'string' && key ? String(ipcRenderer.sendSync('gvpl:secure-get', key) || '') : '';
      } catch {
        return '';
      }
    },
    setItem: (key, value) => {
      try {
        return typeof key === 'string' && key
          ? Boolean(ipcRenderer.sendSync('gvpl:secure-set', { key, value: String(value || '') }))
          : false;
      } catch {
        return false;
      }
    },
    removeItem: (key) => {
      try {
        return typeof key === 'string' && key
          ? Boolean(ipcRenderer.sendSync('gvpl:secure-remove', key))
          : false;
      } catch {
        return false;
      }
    },
  },
});
