const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('gvplDesktop', {
  platform: process.platform,
  arch: process.arch,
  openExternal: (url) => {
    if (typeof url === 'string' && /^https?:\/\//i.test(url)) {
      ipcRenderer.send('gvpl:open-external', url);
    }
  },
});
