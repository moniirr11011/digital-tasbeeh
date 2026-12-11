// Offline support. Pages are fetched fresh when online (network-first),
// so updates show up straight away; the saved copy is used only when offline.
const C = 'tasbeeh-v35';
const FILES = ['./', './index.html', './manifest.json','./quran.json', './azkar.json', './names.json', './icon-192.png', './icon-512.png',
  './fonts/amiri-quran.woff2', './fonts/amiri-400.woff2', './fonts/amiri-700.woff2',
  './fonts/hind-400.woff2', './fonts/hind-600.woff2', './fonts/hind-700.woff2', './fonts/hind-latin-400.woff2'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(C).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' })))));
  self.skipWaiting();
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(k => Promise.all(k.filter(x => x !== C).map(x => caches.delete(x)))).then(() => self.clients.claim()));
});

self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET' || new URL(req.url).origin !== location.origin) return;
  const isPage = req.mode === 'navigate' || req.url.endsWith('/index.html') || req.url.endsWith('/');
  if (isPage) {
    // network first: newest version when online, saved copy when offline
    e.respondWith(fetch(req, { cache: 'no-store' }).then(res => {
      const cp = res.clone(); caches.open(C).then(c => c.put('./index.html', cp)); return res;
    }).catch(() => caches.match('./index.html')));
    return;
  }
  // other files (fonts, icons): saved copy first, refreshed in the background
  e.respondWith(caches.match(req).then(hit => {
    const net = fetch(req).then(res => { if (res.ok) { const cp = res.clone(); caches.open(C).then(c => c.put(req, cp)); } return res; }).catch(() => hit);
    return hit || net;
  }));
});

// Tapping a notification brings the app forward; an azan notification opens the azan page.
self.addEventListener('notificationclick', e => {
  const az = e.notification.data && e.notification.data.az;
  e.notification.close();
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(list => {
    const c = list.find(w => w.url.includes(self.registration.scope));
    if (c) { if (az) c.postMessage({ az }); return c.focus(); }
    return self.clients.openWindow('./index.html' + (az ? '?az=' + az : ''));
  }));
});
