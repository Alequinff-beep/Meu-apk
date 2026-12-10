// Guarda os arquivos do app para abrir rápido. Chamadas à API do DeepSeek nunca são guardadas.
const CACHE = 'iara-v3-1';
const SHELL = ['./', './index.html', './manifest.webmanifest', './icon-192.png', './icon-512.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.hostname.includes('deepseek.com')) return;
  // Arquivos do próprio app: tenta a rede primeiro (pega atualizações), cai no cache se estiver offline.
  if (url.origin === location.origin) {
    e.respondWith(fetch(e.request).then(r => {
      const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); return r;
    }).catch(() => caches.match(e.request).then(r => r || caches.match('./index.html'))));
    return;
  }
  // Bibliotecas (Python, markdown...): usa o cache se já baixou antes.
  e.respondWith(caches.match(e.request).then(hit => hit || fetch(e.request).then(r => {
    if (r.ok) { const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); }
    return r;
  })));
});

// Toque na notificação "a Iara terminou": abre o app na conversa certa.
self.addEventListener('notificationclick', e => {
  e.notification.close();
  const chat = (e.notification.data || {}).chat || '';
  e.waitUntil(self.clients.matchAll({type: 'window', includeUncontrolled: true}).then(list => {
    const win = list[0];
    if (win) { win.postMessage({openChat: chat}); return win.focus(); }
    return self.clients.openWindow('./' + (chat ? '#chat=' + encodeURIComponent(chat) : ''));
  }));
});
