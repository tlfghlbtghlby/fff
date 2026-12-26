// يعمل البرنامج بلا إنترنت: الشبكة أولاً ثم النسخة المخزنة
const C = 'halaqi-v1';
const FILES = ['/app/', '/style.css', '/config.js', '/lib/common.js', '/lib/api.js', '/lib/store.js', '/vendor/qrcode.js', '/app/app.js', '/app/icon-192.png'];
self.addEventListener('install', (e) => e.waitUntil(caches.open(C).then((c) => c.addAll(FILES)).then(() => self.skipWaiting())));
self.addEventListener('activate', (e) => e.waitUntil(caches.keys().then((k) => Promise.all(k.filter((x) => x !== C).map((x) => caches.delete(x)))).then(() => self.clients.claim())));
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin || !FILES.includes(u.pathname)) return;
  e.respondWith(fetch(e.request).then((r) => { if (r.ok) { const copy = r.clone(); caches.open(C).then((c) => c.put(u.pathname, copy)); } return r; })
    .catch(() => caches.match(u.pathname)));
});
self.addEventListener('notificationclick', (e) => { e.notification.close(); e.waitUntil(self.clients.openWindow('/app/')); });
