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
});
