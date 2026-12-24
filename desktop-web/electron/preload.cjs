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
});
