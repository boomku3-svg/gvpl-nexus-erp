// Network-first service worker with runtime caching and draft-safe update activation
const CACHE_NAME = 'gvpl-nexus-erp-__GVPL_SW_BUILD__';

self.addEventListener('install', () => {
  // Wait in "installed" state until the active tab confirms no unsaved drafts exist
});

self.addEventListener('message', (event) => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;
  if (url.pathname.includes('/__/') || url.pathname.endsWith('sw.js')) return;

  event.respondWith(
    fetch(event.request)
      .then((response) => {
        if (response && response.ok && (response.type === 'basic' || response.type === 'cors')) {
          const clone = response.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(event.request, clone)).catch(() => {});
        }
        return response;
      })
      .catch(async () => {
        const cached = await caches.match(event.request);
        if (cached) return cached;
        if (event.request.mode === 'navigate') {
          return (await caches.match('./')) || (await caches.match('index.html')) || Response.error();
        }
        return Response.error();
      })
  );
});
