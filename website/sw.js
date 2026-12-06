/* TFT's Helper — service worker. Offline cache of the current patch's
   shell + data (champions, items, comps, guides, patch notes). No ads,
   no tracking, no third-party requests: everything cached is same-origin.
   Strategy: navigation + data JSONs = network-first with cache fallback
   (fresh when online, last copy when offline); icons/assets = cache-first.
   Bump CACHE when the shell changes. tfh-v6 (5 Dec 2026): emblem icons +
   the dark Region select on #/player — the v5 shell was stuck in phones'
   caches, so the previous deploy's CSS/JS never reached them. tfh-v7
   (5 Dec 2026): #/comps search panel actually hidden — the .search-panel
   display:flex rule defeated the `hidden` attribute, so the field and its
   Clear button stayed visible on load. tfh-v8 (5 Dec 2026): responsive
   pass — desktop comp actions in a row, landscape home 4px trim. tfh-v9
   (5 Dec 2026): comp detail split — each column scrolls on its own
   (capped column height + overflow-y), so scrolling one side never
   moves the other. tfh-v10 (6 Dec 2026): trait descriptions and every
   breakpoint tier in trait pop-ups and the Traits list. tfh-v11
   (6 Dec 2026): Collab pop-up explains the 40 rotating groups behind
   tiers 3 and 5 and lists every group. tfh-v12 (6 Dec 2026): champion
   grid tiles square (1/1) so 120x120 face icons fit without cropping. */
const CACHE = "tfh-v12";
const CORE = [
  "./", "index.html", "style.css", "app.js", "auth.js",
  "manifest.webmanifest", "icon-192.png", "icon-512.png",
  "apple-touch-icon.png", "favicon.ico",
  "data/set19_pbe_catalog_preload.json", "data/set19_comps.json",
  "data/set19_guides.json", "data/set19_trait_details.json",
  "data/patch_notes.json"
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
  if (isData || isNav) {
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
