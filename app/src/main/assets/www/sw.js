/* SevTabOS service worker — offline app shell */
const CACHE = "sevtabos-v2";
const PRECACHE = [
  "/",
  "/index.html",
  "/i18n.js",
  "/manifest.webmanifest",
  "/login.html",
  "/icon-192.png",
  "/icon-512.png",
  "/icons/file.svg",
  "/icons/settings.svg",
  "/icons/apps.svg",
  "/icons/browser.svg",
  "/icons/notif.svg",
  "/icons/start.svg",
  "/icons/clipboard.svg",
  "/icons/console.svg",
  "/icons/memo.svg",
  "/icons/music.svg",
  "/icons/qr.svg",
  "/icons/quake.svg",
  "/icons/screen.svg"
];

self.addEventListener("install", e => {
  e.waitUntil(
    caches.open(CACHE).then(c => c.addAll(PRECACHE)).then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", e => {
  e.waitUntil(
    caches.keys().then(keys =>
      Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", e => {
  const req = e.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;
  // API・動的コンテンツはキャッシュしない
  if (url.pathname.startsWith("/api/") || url.pathname === "/send" ||
      url.pathname === "/share") return;

  // 画面遷移: ネットワーク優先、オフライン時はキャッシュ
  if (req.mode === "navigate") {
    e.respondWith(
      fetch(req).then(res => {
        if (res && res.ok) {
          const copy = res.clone();
          caches.open(CACHE).then(c => c.put(req, copy));
        }
        return res;
      }).catch(() => caches.match("/index.html").then(h => h || caches.match("/")))
    );
    return;
  }

  // 静的アセット: キャッシュ優先、なければネットワーク→キャッシュ保存
  const isStatic = /\.(png|jpg|jpeg|gif|svg|webmanifest|css|js|ico)$/i.test(url.pathname);
  if (!isStatic) return;

  e.respondWith(
    caches.match(req).then(hit => {
      const net = fetch(req).then(res => {
        if (res && res.ok) {
          const copy = res.clone();
          caches.open(CACHE).then(c => c.put(req, copy));
        }
        return res;
      }).catch(() => hit);
      return hit || net;
    })
  );
});
