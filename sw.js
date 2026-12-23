// Offline support. Pages are fetched fresh when online (network-first),
// so updates show up straight away; the saved copy is used only when offline.
const C = 'tasbeeh-v84';
const FILES = ['./', './index.html', './manifest.json','./quran.json', './azkar.json', './names.json', './icon-192.png', './icon-512.png',
  './fonts/noto-naskh-arabic-400.woff2', './fonts/digitalkhatt-indopak.woff2', './fonts/dseg7-bold.woff2', './fonts/amiri-quran.woff2', './fonts/amiri-400.woff2', './fonts/amiri-700.woff2',
  './fonts/hind-400.woff2', './fonts/hind-600.woff2', './fonts/hind-700.woff2', './fonts/hind-latin-400.woff2'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(C).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' })))));
  self.skipWaiting();
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(k => Promise.all(k.filter(x => x !== C && x !== 'ib-state').map(x => caches.delete(x)))).then(() => self.clients.claim()));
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

// Push from the Ibadah 360 server: prayer-time reminders and the hadith of the day.
self.addEventListener('push', e => {
  let d = {};
  try { d = e.data ? e.data.json() : {}; } catch (x) { d = { title: 'Ibadah 360', body: e.data ? e.data.text() : '' }; }
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(list => {
    const open = list.find(w => w.visibilityState === 'visible');
    // the app is on screen: its own azan/pop-up handles prayer times, so don't double up
    if (open && ['fajr','dhuhr','asr','maghrib','isha','jumuah'].includes(d.kind)) { open.postMessage({ pushShown: 1, kind: d.kind, title: d.title }); return; }
    // "have you prayed?" check: if that prayer is already ticked on this phone, show a quiet confirmation instead
    if (d.kind === 'chk') return caches.open('ib-state').then(c => c.match('nm')).then(r => r ? r.json() : null).catch(() => null).then(st => {
      const n = new Date(), day = n.getFullYear() + '-' + String(n.getMonth() + 1).padStart(2, '0') + '-' + String(n.getDate()).padStart(2, '0');
      const done = st && st.d === day && st.p && st.p[d.p];
      return self.registration.showNotification((done ? d.t2 : d.title) || 'Ibadah 360', { body: (done ? d.b2 : d.body) || '', icon: 'icon-192.png', badge: 'icon-192.png', tag: 'chk', renotify: !done, silent: !!done, data: { open: 'namaz' } });
    });
    return self.registration.showNotification(d.title || 'Ibadah 360', {
      body: d.body || '', icon: 'icon-192.png', badge: 'icon-192.png', tag: d.tag || d.kind || 'ib360',
      renotify: true, data: { open: d.open || 'home' }
    });
  }));
});

// Tapping a notification brings the app forward; an azan notification opens the azan page.
self.addEventListener('notificationclick', e => {
  const data = e.notification.data || {}, az = data.az, open = data.open;
  e.notification.close();
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(list => {
    const c = list.find(w => w.url.includes(self.registration.scope));
    if (c) { if (az) c.postMessage({ az }); if (open) c.postMessage({ open }); return c.focus(); }
    return self.clients.openWindow('./index.html' + (az ? '?az=' + az : open ? '?open=' + open : ''));
  }));
});
