const C = 'oorish-290becab4f', F = ['./', 'app.js', 'app.css', 'icon.svg', 'icon-192.png', 'manifest.webmanifest', 'noto-sans-armenian-armenian-wght-normal.woff2', 'noto-sans-armenian-extra-wght-normal.woff2', 'noto-sans-armenian-latin-ext-wght-normal.woff2', 'noto-sans-armenian-latin-wght-normal.woff2', 'onest-cyrillic-ext-wght-normal.woff2', 'onest-cyrillic-wght-normal.woff2', 'onest-extra-wght-normal.woff2', 'onest-latin-ext-wght-normal.woff2', 'onest-latin-wght-normal.woff2', 'onest-math-wght-normal.woff2', 'onest-symbols-wght-normal.woff2', 'onest-vietnamese-wght-normal.woff2']
self.addEventListener('install', e => e.waitUntil(caches.open(C).then(c => c.addAll(F)).then(() => skipWaiting())))
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(k => Promise.all(k.filter(x => x.startsWith('oorish-') && x !== C).map(x => caches.delete(x)))).then(() => clients.claim())))
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url); if (e.request.method !== 'GET' || u.origin !== location.origin) return
  e.respondWith(caches.open(C).then(c => c.match(e.request.mode === 'navigate' ? './' : e.request, { ignoreSearch: true })).then(r => r || fetch(e.request)))
})
