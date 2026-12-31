/* Tactician's Forge — service worker. Offline cache of the current patch's
   shell + data. Strategy: navigation + data JSONs = network-first with
   cache fallback; icons/assets = cache-first. The cache version is
   derived from a hash of the built shell+data by build.sh, which
   replaces __BUILD_HASH__ in the staged copy — never bump it by hand. */
const CACHE = "tfh-__BUILD_HASH__";
const CORE = [
  "./", "index.html", "style.css", "app.js",
  "manifest.webmanifest", "logo.svg", "icon-192.png", "icon-512.png",
  "apple-touch-icon.png", "favicon.ico",
  "data/set19_pbe_catalog_preload.json", "data/set19_comps.json",
  "data/set19_guides.json", "data/set19_trait_details.json",
  "data/teamplanner_codes.json", "data/augment_tiers.json", "data/item_best_use.json", "data/comp_explainers.json", "data/comp_difficulty.json",
  "data/patch_notes.json", "robots.txt", "sitemap.xml"
];
self.addEventListener("install", e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(CORE)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", e => {
  e.waitUntil(caches.keys().then(keys => Promise.all(
    keys.filter(k => k !== CACHE).map(k => caches.delete(k))
  )).then(() => self.clients.claim()));
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== self.location.origin) return;
  /* Player lookup is live server data, never a cached copy: a cached
     503 not_configured (or a stale result) would lie to the player. */
  if (url.pathname.startsWith("/api/")) return;
  const isData = url.pathname.includes("/data/");
  const isNav = e.request.mode === "navigate";
  /* Shell code is network-first too: cache-first app.js/style.css left
     the APK running stale code against fresh data (blank comp detail). */
  const isShell = /\/(app\.js|style\.css|index\.html)$/.test(url.pathname);
  if (isData || isNav || isShell) {
    /* Network first, cache fallback — data must be fresh when online. */
    e.respondWith(fetch(e.request).then(res => {
      const copy = res.clone();
      caches.open(CACHE).then(c => c.put(e.request, copy)).catch(() => {});
      return res;
    }).catch(() => caches.match(e.request).then(r => r || caches.match("index.html"))));
    return;
  }
  /* Assets + icons: cache first, network fills the cache. */
  e.respondWith(caches.match(e.request).then(hit => hit || fetch(e.request).then(res => {
    const copy = res.clone();
    caches.open(CACHE).then(c => c.put(e.request, copy)).catch(() => {});
    return res;
  })));
});
