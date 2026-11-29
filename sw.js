const C='tasbeeh-v5';
const FILES=['./','./index.html','./manifest.json','./icon-192.png','./icon-512.png','./fonts/amiri-quran.woff2','./fonts/amiri-400.woff2','./fonts/amiri-700.woff2','./fonts/hind-400.woff2','./fonts/hind-600.woff2','./fonts/hind-700.woff2','./fonts/hind-latin-400.woff2'];
self.addEventListener('install',e=>{e.waitUntil(caches.open(C).then(c=>c.addAll(FILES)));self.skipWaiting()});
self.addEventListener('activate',e=>{e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(x=>x!==C).map(x=>caches.delete(x)))));self.clients.claim()});
self.addEventListener('fetch',e=>{e.respondWith(caches.match(e.request).then(r=>r||fetch(e.request).then(res=>{const cp=res.clone();caches.open(C).then(c=>c.put(e.request,cp));return res}).catch(()=>caches.match('./index.html'))))});
