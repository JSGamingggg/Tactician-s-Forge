/* TFT's Helper — web v2. Static SPA. Data: data/*.json (from the app repo).
   LIVE: Set 19 "Prismatic Tour", patch 19.1 (launched 2 Dec 2026 — verified
   against Riot's 19.1 notes and Data Dragon 16.23.1, whose tft-champion.json
   carries the same 94-champion Set 19 roster as the D19 file below).
   PBE: patch 19.2-PBE — the next patch on the Public Beta Environment.
   OLD SETS ARE REMOVED when a new set releases — like the APK, the site
   shows only the current live set (and the PBE set while one actually
   exists on PBE). Set 18 was dropped 5 Dec 2026.
   COMPS: data/set19_comps.json, built by fetch_comps.py from the same
   sources the app uses — curated guides + ranked-game stat clusters,
   merged the same way the app merges them. LIVE comps carry live stats;
   PBE comps carry PBE stats (same boards, PBE games — that is what the
   PBE feed returns). The app's other PBE guide source blocks this
   server, so PBE is stat clusters only for now.
   STALE TRAITS: Set 18 traits are not in Set 19. Trait counts in
   fetch_comps.py are derived ONLY from the Set 19 catalog, so no stale
   set's traits can leak into comps — that was the bug in the app's
   MetaRepository (fixed there too: stale CommunityDragon catalogs are
   no longer merged into the live catalog).
   NOTE: the D19 file still labels the set "Remix Rumble Revival (PBE)" and
   its filename still says "pbe" (repo asset name). The live set name is
   Prismatic Tour, so the UI relabels it and never shows the old PBE label. */
"use strict";
const $ = (s, r) => (r || document).querySelector(s);
const $$ = (s, r) => Array.from((r || document).querySelectorAll(s));
const esc = s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const initials = n => (n || "?").replace(/[^A-Za-z0-9 ]/g, "").split(" ").map(w => w[0]).join("").slice(0, 2).toUpperCase() || "?";

const LIVE_PATCH = "19.1";
const LIVE_SET_LABEL = "Set 19: Prismatic Tour";
const LIVE_LAUNCH = "2 Dec 2026";
const PBE_PATCH = "19.2-PBE";
const NEXT_PATCH_LABEL = "19.2 · 15 Dec 2026";
const DD_VERSION = "16.23.1"; /* Data Dragon version the Set 19 data was verified against */
const OFFICIAL_191_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-1";

let D19 = null;
let COMPS = null; /* { live: [...], pbe: [...], updatedAt } from set19_comps.json */
let PATCH_NOTES = null; /* { patches: { "19.1": {...}, ... } } from patch_notes.json (build-time fetch of Riot's notes) */
let loaded = false, loadError = null;

/* ---------- browse two-pane state ----------
   When the visitor is in the Browse two-pane view, detail-sheet links
   (champion / item / augment / trait) open their sheet in place instead
   of navigating away, so both panes stay put. */
let browseActive = false;

/* ---------- environment (LIVE / PBE) — same toggle the app has on its
   comps, champion and patches screens. The app uses one Set 19 catalog
   for both environments; only comps and patches differ between them. */
const ENV_KEY = "tfh-env-v1";
let env = "live";
try { const e = localStorage.getItem(ENV_KEY); if (e === "pbe" || e === "live") env = e; } catch (err) {}
function setEnv(e) {
  if (e !== "live" && e !== "pbe") return;
  env = e;
  try { localStorage.setItem(ENV_KEY, e); } catch (err) {}
  route();
}
function envToggleHtml() {
  return `<div class="env-toggle" role="tablist" aria-label="Environment">
    <button class="${env === "live" ? "on" : ""}" data-env="live">LIVE · ${LIVE_PATCH}</button>
    <button class="${env === "pbe" ? "on" : ""}" data-env="pbe">PBE · ${PBE_PATCH}</button>
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-env]");
  if (!b) return;
  setEnv(b.dataset.env);
});
function envLabel() { return env === "pbe" ? "PBE · " + PBE_PATCH : "LIVE · " + LIVE_PATCH; }
function compsForEnv() { return (COMPS && COMPS[env]) || []; }
function compById(id) {
  const all = ((COMPS && COMPS.live) || []).concat((COMPS && COMPS.pbe) || []);
  return all.find(c => c.id === id) || null;
}
function normKey(s) { return String(s || "").toLowerCase().replace(/[^a-z0-9]/g, ""); }
function byNorm(map) { const o = {}; for (const k in map) o[normKey(k)] = map[k]; return o; }
let _champByNorm = null, _itemByNorm = null, _augByNorm = null, _traitByNorm = null;
/* The data's own missing-art image (Trait Ladder icon) — the fallback for
   any name with no specific icon, so nothing ever renders blank. */
function genericIcon() { return (D19 && D19.augmentIcons && D19.augmentIcons["Trait Ladder"]) || ""; }
function itemIcon19(name) {
  if (!D19 || !D19.itemIcons) return "";
  if (D19.itemIcons[name]) return D19.itemIcons[name];
  if (!_itemByNorm) _itemByNorm = byNorm(D19.itemIcons);
  const byN = _itemByNorm[normKey(name)];
  if (byN) return byN;
  /* Trait emblems have no item art — show the trait's own icon. */
  if (name && name.endsWith(" Emblem")) {
    const t = traitIcon19(name.slice(0, -" Emblem".length));
    if (t) return t;
  }
  /* Bard's unique item has no item art — show Bard. */
  if (name === "Bard Unique Item") return champIcon19("Bard");
  return genericIcon();
}
function augIcon19(name) {
  if (!D19 || !D19.augmentIcons) return "";
  if (D19.augmentIcons[name]) return D19.augmentIcons[name];
  if (!_augByNorm) _augByNorm = byNorm(D19.augmentIcons);
  return _augByNorm[normKey(name)] || genericIcon();
}
function traitIcon19(name) {
  if (!D19 || !D19.traitIcons) return "";
  if (D19.traitIcons[name]) return D19.traitIcons[name];
  if (!_traitByNorm) _traitByNorm = byNorm(D19.traitIcons);
  return _traitByNorm[normKey(name)] || "";
}

/* ---------- favorites (localStorage only, v2) ---------- */
const FAV_KEY = "tfh-favs-v1";
let favs = { champs: [], comps: [], items: [], augments: [] };
try { const f = JSON.parse(localStorage.getItem(FAV_KEY) || "null"); if (f) favs = Object.assign(favs, f); } catch (e) {}
function saveFavs() { try { localStorage.setItem(FAV_KEY, JSON.stringify(favs)); } catch (e) {} }
function isFav(kind, id) { return (favs[kind] || []).includes(id); }
function toggleFav(kind, id) {
  const a = favs[kind] || (favs[kind] = []);
  const i = a.indexOf(id);
  if (i >= 0) a.splice(i, 1); else a.push(id);
  saveFavs();
}

/* ---------- toast ---------- */
let toastTimer = null;
function toast(msg) {
  const r = $("#toastRoot"); r.innerHTML = `<div class="toast">${esc(msg)}</div>`;
  clearTimeout(toastTimer); toastTimer = setTimeout(() => { r.innerHTML = ""; }, 2200);
}

/* ---------- icon resolvers (URLs come from the data file) ---------- */
/* Champion icon keys use the catalog's spelling ("KSante", "Dr Mundo",
   "Kaisa") while comp data uses display names ("K'Sante", "Dr. Mundo",
   "Kai'Sa") — so lookups fall back to a punctuation-insensitive match. */
function champIcon19(name) {
  if (!D19 || !D19.championIcons) return "";
  if (D19.championIcons[name]) return D19.championIcons[name];
  if (!_champByNorm) _champByNorm = byNorm(D19.championIcons);
  return _champByNorm[normKey(name)] || "";
}
/* Champion detail by display name — catalog keys use the catalog's
   spelling ("KSante", "Dr Mundo") while comp data uses display names
   ("K'Sante", "Dr. Mundo"), so fall back to a normalized match. */
let _detailByNorm = null;
function champDetails19(name) {
  if (!D19 || !D19.championDetails) return null;
  if (D19.championDetails[name]) return D19.championDetails[name];
  if (!_detailByNorm) _detailByNorm = byNorm(D19.championDetails);
  return _detailByNorm[normKey(name)] || null;
}
/* apiNames carry the set marker ("DA_18_Ornn",
   "DA_Elderwood18_Protector", "DA_Fiddlesticks18") and camelCase
   ("DA_DragonsClaw"). Display names must strip all of that. */
function apiNameToDisplay(apiName) {
  if (!apiName) return "";
  let s = String(apiName).replace(/^(DA|TFT\d*)_/, "").replace(/_/g, " ");
  s = s.replace(/([a-z])([A-Z])/g, "$1 $2");
  s = s.split(" ").map(w => w.replace(/^\d+/, "").replace(/\d+$/, "")).filter(Boolean).join(" ").replace(/\s+/g, " ").trim();
  return s || String(apiName);
}
/* face/thumb html: initials show through if the icon fails to load.
   Every face carries data-champ (and, on comp boards, data-champ-items
   with that unit's items on that board) — the champion hover popup
   (below) reads them. `items` is an array when the context knows the
   unit's items (comp boards); omitted elsewhere, where the popup falls
   back to the catalog's suggested items. */
function safeUrl(u) {
  const s = String(u || "").trim();
  if (!s) return "";
  if (/^(assets\/|https?:\/\/)/i.test(s)) return s;
  return "";
}
function faceHtml(url, name, extraCls, items) {
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  const safe = safeUrl(url);
  return `<span class="face ${extraCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
function thumbHtml(url, name, extraCls) {
  const safe = safeUrl(url);
  return `<span class="thumb${extraCls ? " " + esc(extraCls) : ""}"><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
/* Augment tier (from the catalog — the source of truth) and its icon with
   a tier frame, so the frame always matches the augment's real tier even
   when Riot's single-version icon art is gold-toned (e.g. Deadlier Caps
   is Prismatic, but Data Dragon only serves its gold _II art). */
function augTier19(name) {
  const a = (D19 && D19.augments || []).find(x => x.name === name);
  return (a && a.tier) || "";
}
function augThumbHtml(name) {
  const t = augTier19(name);
  return thumbHtml(augIcon19(name), name, t ? "aug-" + t.toLowerCase() : "");
}
/* Items that exist in the current set's catalog (82 in Set 19). Pop-ups
   only ever show these — stale refs from older sets (Guardbreaker,
   Redemption, Runaan's Hurricane in "Builds into") are dropped. */
function knownItems19(names) {
  const s = new Set((D19.items || []).map(i => i.name));
  return (names || []).filter(n => s.has(n));
}
/* 56px square face for comp-detail unit rows (was unstyled -> 1024px blow-up) */
function ufaceHtml(url, name, costCls, items) {
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  const safe = safeUrl(url);
  return `<span class="uface ${costCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}

const COST = { 1: "c1", 2: "c2", 3: "c3", 4: "c4", 5: "c5", 7: "c7" };
/* Tier helpers — currently unused (Set 19 meta tiers are still forming);
   kept for when the app's Set 19 data update brings tier lists. */
const TIER_ORDER = ["S", "A", "B", "C", "X"];
function tierPill(t) { return `<span class="pill tier-${esc(t || "C")}">${esc(t || "?")}-TIER</span>`; }
function costPill(c) { return `<span class="pill cost-${c}">${c} cost</span>`; }

/* ---------- data load (live set only — old sets are dropped on release) ---------- */
async function loadData() {
  try {
    D19 = await fetch("data/set19_pbe_catalog_preload.json").then(r => { if (!r.ok) throw new Error("set19 " + r.status); return r.json(); });
    loaded = true;
  } catch (e) { loadError = String(e && e.message || e); }
  try {
    COMPS = await fetch("data/set19_comps.json").then(r => { if (!r.ok) throw new Error("comps " + r.status); return r.json(); });
  } catch (e) { COMPS = { live: [], pbe: [] }; }
  /* Patch notes are fetched at build time (fetch_patch_notes.py) and
     served as a static file — the client never fetches Riot directly. */
  try {
    PATCH_NOTES = await fetch("data/patch_notes.json").then(r => { if (!r.ok) throw new Error("notes " + r.status); return r.json(); });
  } catch (e) { PATCH_NOTES = null; }
}

/* ---------- mobile back button ----------
   One step back in the navigation history — never straight to Home, unless
   there is no in-app page to go back to (fresh deep link: navDepth is 0
   because no hash navigation has happened since load), in which case it
   falls back to Home so the user is never stranded. An in-place detail
   sheet (Browse two-pane) is the topmost layer, so Back closes it instead
   of leaving the page; sheets opened by a hash route (#/champ/…) are
   closed by history.back() itself. */
let navDepth = 0;
window.addEventListener("hashchange", () => { navDepth++; });
function goMobileBack() {
  /* An open detail sheet closes first (same as tapping its ✕: the page
     underneath is untouched, same scroll position) — Back never navigates
     away from under an open pop-up. */
  const sheet = document.querySelector("#sheetRoot .sheet");
  if (sheet) {
    const closeBtn = document.getElementById("sheetClose");
    if (closeBtn) { closeBtn.click(); return; }
    document.getElementById("sheetRoot").innerHTML = "";
    return;
  }
  if (navDepth > 0) history.back();
  else location.hash = "#/";
}

/* ---------- router ---------- */
const NAVPAGE = { home: "home", browse: "browse", champs: "champs", champ: "champs", items: "items", item: "items", aug: "items", trait: "items", comps: "comps", comp: "comps", patches: "patches", contact: "contact" };
function route() {
  const h = (location.hash || "#/").replace(/^#/, "");
  const parts = h.split("/").filter(Boolean);
  let page = parts[0] || "home";
  /* The Meta page was removed 5 Dec 2026 — the split-screen homepage is
     the home route now. Old #/meta links land on the homepage. */
  if (page === "meta") { history.replaceState(null, "", "#/"); page = "home"; }
  /* Old PBE routes now point at the live Set 19 pages (Set 19 is live). */
  if (page === "champs-pbe") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "items-pbe") { history.replaceState(null, "", "#/items"); page = "items"; }
  /* Old Set 18 archive routes now point at the live Set 19 pages — the
     archive was removed when Set 19 released, like the app does. */
  if (page === "champs-18") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "items-18") { history.replaceState(null, "", "#/items"); page = "items"; }
  if (page === "champ-18") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "item-18" || page === "aug-18" || page === "trait-18") { history.replaceState(null, "", "#/items"); page = "items"; }
  if (page === "comp" && parts[1]) return renderCompDetail(decodeURIComponent(parts[1]));
  if (page === "comp") { history.replaceState(null, "", "#/comps"); page = "comps"; }
  /* Mobile back button: every page except Home. (Placed before the early
     comp-detail return so detail views get it too.) */
  const _backBtn = document.getElementById("mobileBackBtn");
  if (_backBtn) _backBtn.classList.toggle("show", page !== "home");
  const navPage = NAVPAGE[page] || "";
  $$("#nav a").forEach(a => a.classList.toggle("on", a.dataset.nav === navPage));
  $("#favBtn").classList.toggle("on", page === "favs");
  browseActive = (page === "browse");
  if (!loaded) { $("#view").innerHTML = loadError ? `<div class="empty">Could not load data.<br><span class="small">${esc(loadError)}</span></div>` : `<div class="loading">Loading Tactician's Forge…</div>`; return; }
  if (page === "home") return renderHome();
  if (page === "browse") return renderBrowse(parts[1] || null);
  if (page === "champs") return renderChamps19();
  if (page === "items") { item19UI.tab = "items"; return renderItems19(); }
  if (page === "comps") return renderComps();
  if (page === "champ" && parts[1]) { renderChamps19(); return openChamp19Sheet(decodeURIComponent(parts[1]), "#/champs"); }
  if (page === "item" && parts[1]) { renderItems19(null, "items"); return openItem19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "aug" && parts[1]) { renderItems19(null, "augments"); return openAug19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "trait" && parts[1]) { renderItems19(null, "traits"); return openTrait19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "patches") return renderPatches();
  if (page === "contact") return renderContact();
  if (page === "favs") return renderFavs();
  if (page === "about") return renderAbout();
  renderHome();
}
/* A detail sheet is a modal over the current page: when the user actually
   navigates (hash change — top/bottom nav, back link, comp card), the
   sheet must go with the old page instead of floating over the new one.
   Only the hashchange path clears it: route() is also called after a
   favorite toggle, and a sheet's own "Save favorite" button must not
   close the sheet under the user's finger. */
window.addEventListener("hashchange", () => { const sr = $("#sheetRoot"); if (sr) sr.innerHTML = ""; route(); });

/* ---------- shared bits ---------- */
function statStrip(cells) {
  return `<div class="stats">${cells.map(c => `<div><label>${esc(c[0])}</label><b class="${c[2] || ""}">${esc(c[1])}</b></div>`).join("")}</div>`;
}
function favStarBtn(kind, id, label) {
  const on = isFav(kind, id);
  return `<button class="btn ${on ? "gold" : "ghost"} block" data-fav="${kind}:${esc(id)}">${on ? "★" : "☆"} ${on ? "Saved" : (label || "Save favorite")}</button>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-fav]");
  if (!b) return;
  const [kind, id] = b.dataset.fav.split(/:(.*)/).filter((_, i) => i < 2);
  toggleFav(kind, decodeURIComponent(id));
  toast(isFav(kind, decodeURIComponent(id)) ? "Saved to favorites" : "Removed from favorites");
  if (window.TFHAuth) window.TFHAuth.onLocalFavChange(kind, decodeURIComponent(id));
  route();
});

/* ---------- copy Team Planner code (same code as the app's Code button) ---------- */
function fallbackCopy(text, done, fail) {
  try {
    const ta = document.createElement("textarea");
    ta.value = text; ta.style.position = "fixed"; ta.style.opacity = "0";
    document.body.appendChild(ta); ta.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(ta);
    ok ? done() : fail();
  } catch (e) { fail(); }
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-copycode]");
  if (!b) return;
  const c = compById(decodeURIComponent(b.dataset.copycode));
  if (!c || !c.teamPlannerCode) { toast("No Team Planner code for this comp yet."); return; }
  const envLabel = c.env === "pbe" ? "PBE" : "LIVE";
  const units = c.teamPlannerUnits || (c.hex || []).length;
  const skipped = (c.teamPlannerSkipped || []).length
    ? " • Skipped: " + c.teamPlannerSkipped.join(", ") : "";
  const done = () => toast(`Copied ${envLabel} (TFTSet19) code • ${units} units${skipped} • Paste in TFT`);
  const fail = () => toast("Copy failed — your browser blocked it.");
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(c.teamPlannerCode).then(done, () => fallbackCopy(c.teamPlannerCode, done, fail));
  } else fallbackCopy(c.teamPlannerCode, done, fail);
});

/* ---------- champion hover popup ----------
   Every champion face carries data-champ (and, on comp boards,
   data-champ-items with that unit's items on that board). Hovering a
   face shows a small popup with the champion's icon, cost, traits and
   items. Items come from the board when the face is on one (hex board,
   early board, comp list, unit rows); everywhere else the popup shows
   the catalog's suggested items for that champion — never invented.
   On touch devices there is no hover, so the first tap pins the same
   popup (tap again to follow the link, tap elsewhere or ✕ to close). */
let _champPopEl = null, _champPopName = null, _champPopPinned = false, _champPopHideTimer = null;
function champPopupHtml(name, contextItems, hasContextItems) {
  const c = champDetails19(name);
  /* Show the name the visitor just hovered (comp data uses display names
     like "K'Sante"; the catalog stores "KSante") — the details lookup
     above is what resolves the traits/cost/items. */
  const displayName = name;
  const cost = c && c.cost;
  const traits = (c && c.traits) || [];
  const items = hasContextItems ? (contextItems || []) : ((c && c.items) || []);
  const itemsLabel = hasContextItems ? "Items on this board" : "Suggested items";
  const iconUrl = champIcon19(displayName);
  const traitsHtml = traits.length
    ? traits.map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml(traitIcon19(t), t)}${esc(t)}</button>`).join("")
    : `<span class="muted small">No traits in the data.</span>`;
  const itemsHtml = items.length
    ? items.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")
    : `<span class="muted small">${hasContextItems ? "No items on this board." : "No suggested items."}</span>`;
  return `<button class="champ-pop-close" data-champpop-close aria-label="Close">✕</button>
    <div class="champ-pop-head">
      <span class="face${cost ? " c" + cost : ""}"><span class="init">${esc(initials(displayName))}</span>${iconUrl ? `<img src="${esc(iconUrl)}" alt="${esc(displayName)}">` : ""}</span>
      <div><b>${esc(displayName)}</b>
      <div class="tag-row" style="margin:4px 0 0">${cost ? costPill(cost) : ""}<span class="pill gold">Set 19</span></div></div>
    </div>
    <div class="champ-pop-label">Traits</div>
    <div class="tag-row">${traitsHtml}</div>
    <div class="champ-pop-label">${esc(itemsLabel)}</div>
    <div class="tag-row">${itemsHtml}</div>`;
}
function champPopEl() {
  if (!_champPopEl) {
    _champPopEl = document.createElement("div");
    _champPopEl.className = "champ-pop";
    _champPopEl.id = "champPop";
    document.body.appendChild(_champPopEl);
  }
  return _champPopEl;
}
function showChampPopup(anchor, name, pinned) {
  const el = champPopEl();
  let contextItems = null, hasContextItems = false;
  if (anchor && anchor.dataset && anchor.dataset.champItems !== undefined) {
    hasContextItems = true;
    try { contextItems = JSON.parse(anchor.dataset.champItems); } catch (e) { contextItems = []; }
  }
  el.innerHTML = champPopupHtml(name, contextItems, hasContextItems);
  el.style.display = "block";
  _champPopName = name; _champPopPinned = !!pinned;
  /* Position near the anchor, clamped to the viewport: below it when
     there is room, above it otherwise, never off the left/right edge. */
  const r = anchor && anchor.getBoundingClientRect ? anchor.getBoundingClientRect() : { left: 8, top: 8, bottom: 8, right: 8, width: 0, height: 0 };
  const pw = Math.min(280, window.innerWidth - 16);
  el.style.width = pw + "px";
  const ph = el.offsetHeight || 180;
  let top = r.bottom + 8;
  if (top + ph > window.innerHeight - 8) top = Math.max(8, r.top - ph - 8);
  const left = Math.min(Math.max(8, r.left + r.width / 2 - pw / 2), window.innerWidth - pw - 8);
  el.style.top = top + "px";
  el.style.left = left + "px";
}
function hideChampPopup() {
  if (_champPopEl) _champPopEl.style.display = "none";
  _champPopName = null; _champPopPinned = false;
  if (_champPopHideTimer) { clearTimeout(_champPopHideTimer); _champPopHideTimer = null; }
}
function cancelChampPopHide() { if (_champPopHideTimer) { clearTimeout(_champPopHideTimer); _champPopHideTimer = null; } }
function scheduleChampPopHide() {
  cancelChampPopHide();
  _champPopHideTimer = setTimeout(() => { if (!_champPopPinned) hideChampPopup(); }, 180);
}
const _champPopTouch = (window.matchMedia && window.matchMedia("(pointer: coarse)").matches) || ("ontouchstart" in window);
document.addEventListener("mouseover", e => {
  const t = e.target && e.target.closest ? e.target.closest("[data-champ]") : null;
  if (t) {
    cancelChampPopHide();
    if (_champPopName !== t.dataset.champ) showChampPopup(t, t.dataset.champ, false);
    return;
  }
  if (_champPopEl && _champPopEl.contains(e.target)) { cancelChampPopHide(); return; }
  if (_champPopName) scheduleChampPopHide();
});
document.addEventListener("click", e => {
  const closeBtn = e.target && e.target.closest ? e.target.closest("[data-champpop-close]") : null;
  if (closeBtn) { hideChampPopup(); return; }
  const t = e.target && e.target.closest ? e.target.closest("[data-champ]") : null;
  /* Faces inside an open sheet belong to the sheet: roster faces are
     detail buttons (the data-pop handler opens their sheet), the sheet's
     own head face does nothing — never pin a hover preview over a sheet. */
  if (t && t.closest("#sheetRoot")) return;
  if (!_champPopTouch) {
    /* Desktop: hover owns the preview; a click on a bare champion face
       opens its detail sheet (faces inside a detail button are owned by
       the button — the delegated data-pop handler opens the sheet). */
    if (t && !t.closest("[data-pop]")) { openChamp19Sheet(t.dataset.champ, location.hash); return; }
    if (!t && _champPopEl && !_champPopEl.contains(e.target)) hideChampPopup();
    return;
  }
  if (t) {
    /* A face inside a detail button belongs to the button: the tap opens
       the detail sheet on the FIRST tap — it must not be hijacked into
       the hover preview (that was the Rakan bug: tap did nothing but pin
       the small preview). A bare face (comp boards, rosters) pins the
       preview on the first tap and opens the detail sheet on the second. */
    if (t.closest("[data-pop]")) return;
    if (_champPopPinned && _champPopName === t.dataset.champ) { openChamp19Sheet(t.dataset.champ, location.hash); return; }
    e.preventDefault(); e.stopPropagation();
    showChampPopup(t, t.dataset.champ, true);
    return;
  }
  if (_champPopEl && !_champPopEl.contains(e.target)) hideChampPopup();
}, true);
window.addEventListener("scroll", () => { if (_champPopName && !_champPopPinned) hideChampPopup(); }, { capture: true, passive: true });
window.addEventListener("hashchange", hideChampPopup);
document.addEventListener("keydown", e => { if (e.key === "Escape") hideChampPopup(); });

/* ---------- SET 19 (LIVE) helpers ---------- */
function d19Champs() { return Object.values((D19 && D19.championDetails) || {}); }
function d19Traits() {
  const s = new Set();
  d19Champs().forEach(c => (c.traits || []).forEach(t => s.add(t)));
  return Array.from(s).sort();
}
function d19TraitCount(t) { return d19Champs().filter(c => (c.traits || []).includes(t)).length; }

/* ---------- HOME (split screen: BROWSE / COMPOSITIONS) ----------
   The homepage is a logo banner plus two full-height halves. BROWSE opens
   the category chooser; COMPOSITIONS opens the comp list. Art is
   self-hosted League of Legends splash art (assets/home/, downloaded
   from Data Dragon at build time) — never hotlinked. */
function renderHome() {
  const liveN = (COMPS && COMPS.live || []).length, pbeN = (COMPS && COMPS.pbe || []).length;
  const topComp = ((COMPS && COMPS.live) || []).find(c => c.tier === "S") || ((COMPS && COMPS.live) || [])[0];
  const faces = topComp ? (topComp.hex || []).slice(0, 8).map(h => faceHtml(champIcon19(h.unit), h.unit, COST[(D19.championCosts && D19.championCosts[h.unit]) || h.cost] || "c1", h.items)).join("") : "";
  $("#view").innerHTML = `
  <section class="home">
    <div class="home-banner">
      <img class="home-logo" src="icon-512.png" alt="Tactician's Forge logo" onerror="this.remove()">
      <div class="home-banner-text">
        <h1 class="home-title">Tactician's Forge</h1>
        <p class="home-sub">TFT's Helper · Set 19: Prismatic Tour · LIVE patch ${LIVE_PATCH}</p>
      </div>
      <span class="pill gold home-count">${d19Champs().length} champions · ${liveN} live comps · ${pbeN} PBE comps</span>
    </div>
    <div class="home-split">
      <a class="home-half" href="#/browse" aria-label="Browse champions, items and augments">
        <span class="home-half-bg" style="background-image:url('assets/home/Ahri_0.jpg')"></span>
        <span class="home-half-shade"></span>
        <span class="home-half-text"><b>BROWSE</b><i>Champions · Items · Augments</i><em>Explore the whole set →</em></span>
      </a>
      <a class="home-half" href="#/comps" aria-label="Browse compositions">
        <span class="home-half-bg" style="background-image:url('assets/home/Yone_0.jpg')"></span>
        <span class="home-half-shade"></span>
        ${faces ? `<span class="home-half-faces">${faces}</span>` : ""}
        <span class="home-half-text"><b>COMPOSITIONS</b><i>${liveN} live comps · ${pbeN} PBE comps</i><em>Find your next comp →</em></span>
      </a>
    </div>
    <p class="home-foot">Unofficial companion — not endorsed by Riot Games. <a href="#/about">About this site</a> · <a href="#/contact">Contact us</a> · <a href="#/patches">Patches</a> · <a href="#/favs">My favorites</a></p>
  </section>`;
}

/* ---------- BROWSE (category chooser → two-pane) ----------
   #/browse shows the three categories centred. Clicking one slides the
   category list from the centre to the left side and opens the content
   on the right — both panes stay interactable and scroll on their own
   sides. The list element is reused across hash changes so the dock
   animates instead of re-rendering. On phones the panes stack and a
   back control returns to the category list. */
function browseCats() {
  return [
    { id: "champs", label: "Champions", desc: "Every champion in the set, grouped by cost", count: d19Champs().length + " champions", banner: "assets/home/Jinx_0.jpg" },
    { id: "items", label: "Items", desc: "Combined items, components and artifacts", count: (D19.items || []).length + " items", banner: "assets/home/browse-items.jpg", strip: true },
    { id: "augments", label: "Augments", desc: "Every augment in the set, by tier", count: (D19.augments || []).length + " augments", banner: "assets/home/browse-augments.jpg", strip: true }
  ];
}
function renderBrowse(cat) {
  const view = $("#view");
  const cats = browseCats();
  const existing = view.querySelector(".browse-wrap");
  if (existing) {
    /* Morph the existing shell. With a category: the list docks left and
       the content slides in on the right. Without one (back to #/browse):
       back to the centred chooser — never leave the wrap stuck in split
       mode with an empty content pane (on phones that rendered a blank
       page: split hides the nav and the content was empty). */
    existing.classList.toggle("split", !!cat);
    existing.classList.toggle("chooser", !cat);
    $$(".browse-cat", existing).forEach(a => a.classList.toggle("on", a.dataset.cat === cat));
    renderBrowseContent(cat);
    return;
  }
  view.innerHTML = `
  <section class="browse-wrap ${cat ? "split" : "chooser"}">
    <div class="browse-nav" role="navigation" aria-label="Browse categories">
      <p><a href="#/">← Home</a></p>
      <h1 class="browse-title">Browse the set</h1>
      <p class="browse-sub">Set 19 · ${esc(LIVE_SET_LABEL)} · ${envLabel()}</p>
      ${cats.map(c => `<a class="browse-cat ${cat === c.id ? "on" : ""}" data-cat="${c.id}" href="#/browse/${c.id}">
        <span class="browse-cat-banner${c.strip ? " banner-strip" : ""}" style="background-image:url('${esc(c.banner)}')"></span>
        <span class="browse-cat-foot"><span class="browse-cat-body"><b>${esc(c.label)}</b><i>${esc(c.desc)}</i></span>
        <span class="browse-cat-count">${esc(c.count)}</span></span></a>`).join("")}
      <p class="browse-nav-note">Tap a category — it slides to the side and the list opens beside it. Both sides stay scrollable.</p>
    </div>
    <div class="browse-content" id="browseContent" tabindex="-1"></div>
  </section>`;
  if (cat) renderBrowseContent(cat);
}
function renderBrowseContent(cat) {
  const el = $("#browseContent");
  if (!el) return;
  if (!cat) { el.innerHTML = ""; return; }
  el.innerHTML = `<a class="browse-back" href="#/browse">← Categories</a><div class="browse-pane" id="browsePane"></div>`;
  const pane = $("#browsePane");
  if (cat === "champs") renderChamps19(pane);
  else if (cat === "items") renderItems19(pane, "items");
  else if (cat === "augments") renderItems19(pane, "augments");
  else { el.innerHTML = `<div class="empty">Unknown category.</div>`; return; }
  el.scrollTop = 0;
}
/* Category buttons are toggles: clicking the category that is already open
   closes it back to the chooser; clicking it again re-opens it. Desktop
   and mobile alike. */
document.addEventListener("click", e => {
  const a = e.target && e.target.closest ? e.target.closest(".browse-cat") : null;
  if (!a) return;
  if (location.hash === "#/browse/" + a.dataset.cat) {
    e.preventDefault();
    location.hash = "#/browse";
  }
});
/* Item/augment links anywhere else open their detail sheet as a pop-up over
   the current page — never a navigation. (The champion hover/tap pop-up
   works the same way: the page underneath stays exactly as it was, same
   scroll position, nothing reloaded. Close with ✕ / outside tap / Escape /
   the mobile back button.) Deep links (#/item/…, #/aug/…) still work: the
   route renders the list and opens the same sheet. */
document.addEventListener("click", e => {
  if (browseActive) return; /* the Browse interceptor above already handled it */
  const a = e.target && e.target.closest ? e.target.closest('a[href^="#/item/"], a[href^="#/aug/"]') : null;
  if (!a) return;
  e.preventDefault();
  const parts = a.getAttribute("href").slice(2).split("/");
  const name = decodeURIComponent(parts[1] || "");
  if (!name) return;
  if (parts[0] === "item") openItem19Sheet(name, location.hash);
  else if (parts[0] === "aug") openAug19Sheet(name, location.hash);
});
document.addEventListener("click", e => {
  if (!browseActive) return;
  const a = e.target && e.target.closest ? e.target.closest('a[href^="#/champ/"], a[href^="#/item/"], a[href^="#/aug/"], a[href^="#/trait/"]') : null;
  if (!a) return;
  e.preventDefault();
  const parts = a.getAttribute("href").slice(2).split("/");
  const name = decodeURIComponent(parts[1] || "");
  if (!name) return;
  if (parts[0] === "champ") openChamp19Sheet(name, location.hash);
  else if (parts[0] === "item") openItem19Sheet(name, location.hash);
  else if (parts[0] === "aug") openAug19Sheet(name, location.hash);
  else if (parts[0] === "trait") openTrait19Sheet(name, location.hash);
});
/* ---------- CHAMPIONS — SET 19 LIVE ---------- */
const champ19UI = { q: "", cost: "all", trait: "all" };
/* root: optional container to render into (the Browse right pane).
   Without it the list renders full-page into #view, as before. */
function renderChamps19(root) {
  const view = root || $("#view");
  const traits = d19Traits();
  /* No filter chip with 0 items, anywhere on the site: costs with no
     champions in the current set are hidden (same rule as item categories
     and augment tiers below). */
  const costCounts = {};
  d19Champs().forEach(c => { costCounts[c.cost] = (costCounts[c.cost] || 0) + 1; });
  const costs = ["all", "1", "2", "3", "4", "5", "7"].filter(c => c === "all" || (costCounts[c] || 0) > 0);
  view.innerHTML = `
  <section>
    ${root ? "" : `<p><a href="#/">← Home</a></p>`}
    <h1>Set 19 champions — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${d19Champs().length} champions · tap a champion for the full detail sheet</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set 19 catalog as LIVE — the app does the same. Only comps and patches differ between environments.</p>` : ""}
    <div class="champ-tools">
      <input class="search" id="cq" type="search" placeholder="Search champions…" value="${esc(champ19UI.q)}" autocomplete="off">
      <select class="sel" id="traitSel" style="margin-bottom:10px"><option value="all">All traits</option>${traits.map(t => `<option ${champ19UI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(t)}</option>`).join("")}</select>
    </div>
    <div class="chips" id="costChips">${costs.map(c => `<button class="chip ${champ19UI.cost === c ? "on" : ""}" data-cost="${c}">${c === "all" ? "All costs" : c + " cost"}</button>`).join("")}</div>
    <div id="champList"></div>
    <p class="muted small" style="margin-top:10px">Champions are grouped by cost. Meta tiers live on the <a href="#/comps">Comps</a> page.</p>
  </section>`;
  view.querySelector("#cq").addEventListener("input", e => { champ19UI.q = e.target.value; renderChamp19List(view); });
  $$("#costChips .chip", view).forEach(b => b.addEventListener("click", () => { champ19UI.cost = b.dataset.cost; renderChamps19(root); }));
  view.querySelector("#traitSel").addEventListener("change", e => { champ19UI.trait = e.target.value; renderChamp19List(view); });
  renderChamp19List(view);
}
function renderChamp19List(scope) {
  const q = champ19UI.q.trim().toLowerCase();
  let list = d19Champs().slice();
  if (q) list = list.filter(c => c.name.toLowerCase().includes(q) || (c.traits || []).some(t => t.toLowerCase().includes(q)));
  if (champ19UI.cost !== "all") list = list.filter(c => String(c.cost) === champ19UI.cost);
  if (champ19UI.trait !== "all") list = list.filter(c => (c.traits || []).includes(champ19UI.trait));
  const el = (scope || document).querySelector("#champList");
  if (!list.length) { el.innerHTML = `<div class="empty">No champions match that filter.</div>`; return; }
  el.innerHTML = [1, 2, 3, 4, 5, 7].map(cost => {
    const group = list.filter(c => c.cost === cost).sort((a, b) => a.name.localeCompare(b.name));
    if (!group.length) return "";
    return `<div class="cost-head"><b class="c${cost}">${cost}-cost</b><span class="bar"></span><span class="muted small">${group.length}</span></div>
    <div class="grid">${group.map(c => `
      <button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">
        ${faceHtml(champIcon19(c.name), c.name)}
        <span class="nm">${esc(c.name)}</span>
        <span class="sub2">${c.cost} cost · ${esc((c.traits || []).join(" · "))}</span>
      </button>`).join("")}</div>`;
  }).join("");
}
function openChamp19Sheet(name, returnTo) {
  const c = D19.championDetails && D19.championDetails[name];
  if (!c) return;
  openSheet(`
    <div class="detail-head ${COST[c.cost] || "c1"}">${faceHtml(champIcon19(c.name), c.name)}
      <div><h2 style="margin:0">${esc(c.name)}</h2>
      <div class="tag-row">${costPill(c.cost)}<span class="pill gold">LIVE · ${LIVE_PATCH}</span></div></div>
    </div>
    <h2>Traits</h2>
    <div class="tag-row">${(c.traits || []).map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml((D19.traitIcons || {})[t], t)}${esc(t)}</button>`).join("") || `<span class="muted">—</span>`}</div>
    <h2>Ability — ${esc(c.abilityName || "")}</h2>
    <p class="kv">${esc(c.abilityDescription || "No ability text in the data.")}</p>
    <h2>Suggested items</h2>
    <div class="tag-row">${(c.items || []).map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</button>`).join("") || `<span class="muted">—</span>`}</div>
    <p class="muted small" style="margin-top:10px">Set 19 · ${envLabel()}.</p>
    <div style="margin-top:14px">${favStarBtn("champs", c.name, "Save champion")}</div>`, returnTo);
}

/* ---------- SHEETS (bottom sheets on phones, centred modal on PC) ---------- */
function openSheet(html, returnTo) {
  /* A sheet replaces any hover pop-up: the pop-up sits above the sheet
     layer (z-index 90 vs 60), so it must go or it floats over the sheet. */
  hideChampPopup();
  const root = $("#sheetRoot");
  root.innerHTML = `<div class="sheet-wrap" id="sheetWrap"><div class="sheet"><div class="grab"></div>
    <button class="close" id="sheetClose" aria-label="Close">✕</button>${html}</div></div>`;
  const close = () => { root.innerHTML = ""; if (returnTo && location.hash !== returnTo) history.replaceState(null, "", returnTo); };
  $("#sheetClose").addEventListener("click", close);
  $("#sheetWrap").addEventListener("click", e => { if (e.target.id === "sheetWrap") close(); });
  document.addEventListener("keydown", function esc2(e) { if (e.key === "Escape") { close(); document.removeEventListener("keydown", esc2); } });
}
/* --- Set 19 detail sheets --- */
function openItem19Sheet(name, returnTo) {
  const it = (D19.items || []).find(x => x.name === name);
  if (!it) return;
  const icon = (D19.itemIcons || {})[name] || "";
  /* Only items in the current set's catalog are shown — stale "Builds
     into"/"Built from" refs from older sets are dropped here (and scrubbed
     at build time in build.sh), so a pop-up never lists an item that
     doesn't exist in Set 19. */
  const into = knownItems19(it.into), combine = knownItems19(it.combine);
  const cat = itemCategory19(it);
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, it.name)}
      <div><h2 style="margin:0">${esc(it.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span>${cat ? `<span class="pill">${esc(ITEM_CAT_LABEL[cat])}</span>` : ""}${it.radiant ? `<span class="pill">Radiant</span>` : ""}${it.artifact ? `<span class="pill">Artifact</span>` : ""}</div></div>
    </div>
    ${(it.bonus || []).map(b => `<p class="kv">${esc(b)}</p>`).join("")}
    <h2>Built from</h2>
    <div class="tag-row">${combine.length ? combine.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</button>`).join("") : `<span class="muted">Base component — not crafted.</span>`}</div>
    <h2>Builds into</h2>
    <div class="tag-row">${into.length ? into.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</button>`).join("") : `<span class="muted">—</span>`}</div>
    <div style="margin-top:14px">${favStarBtn("items", it.name, "Save item")}</div>`, returnTo);
}
function openAug19Sheet(name, returnTo) {
  const a = (D19.augments || []).find(x => x.name === name);
  if (!a) return;
  openSheet(`
    <div class="detail-head">${augThumbHtml(a.name)}
      <div><h2 style="margin:0">${esc(a.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span><span class="pill">${esc(a.tier || "")}</span></div></div>
    </div>
    <p class="kv">${esc(a.bonus || "")}</p>
    <div style="margin-top:14px">${favStarBtn("augments", a.name, "Save augment")}</div>`, returnTo);
}
function openTrait19Sheet(name, returnTo) {
  const holders = d19Champs().filter(c => (c.traits || []).includes(name)).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  if (!holders.length && !d19Traits().includes(name)) return;
  /* The catalog carries no trait description or breakpoint text (no
     traits/traitDetails in the data — only icons and the champion->trait
     map), so none is invented: the sheet shows the icon, the name, the
     champion count and every unit with the trait — tap one for its sheet. */
  openSheet(`
    <div class="detail-head">${thumbHtml((D19.traitIcons || {})[name], name)}
      <div><h2 style="margin:0">${esc(name)}</h2><p class="meta">${holders.length} champions · Set 19 · LIVE</p></div>
    </div>
    <h2>Champions</h2>
    <div class="roster">${holders.map(c => `<button type="button" class="face-btn" data-pop="champ:${esc(c.name)}" title="${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")}</button>`).join("")}</div>
    <p class="muted small" style="margin-top:10px">Set 19 · patch ${LIVE_PATCH}. Trait breakpoints come with the app's Set 19 data update.</p>`, returnTo);
}

/* ---------- same-page detail pop-ups (champion / trait / item / augment)
   NOTHING for these four types navigates: every tappable one, everywhere
   on the site, is a real <button data-pop="kind:name"> and this one
   delegated handler opens the matching detail sheet over the current page
   — hash unchanged, scroll position kept, closed by ✕ / outside tap /
   Escape / the mobile back button. Comp detail pages stay pages; only the
   champions, traits, items and augments inside them (and everywhere else)
   open pop-ups. Trait emblems ("Boy Band Emblem") are not items in the
   catalog, so they open their trait's sheet instead of a dead tap. */
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-pop]") : null;
  if (!b) return;
  const raw = b.dataset.pop || "";
  const i = raw.indexOf(":");
  if (i < 0) return;
  const kind = raw.slice(0, i), name = raw.slice(i + 1);
  if (!name) return;
  if (kind === "champ") openChamp19Sheet(name, location.hash);
  else if (kind === "trait") openTrait19Sheet(name, location.hash);
  else if (kind === "aug") openAug19Sheet(name, location.hash);
  else if (kind === "item") {
    if (name.endsWith(" Emblem")) openTrait19Sheet(name.slice(0, -" Emblem".length), location.hash);
    else if ((D19.items || []).some(x => x.name === name)) openItem19Sheet(name, location.hash);
  }
});

/* ---------- ITEMS / AUGMENTS / TRAITS — SET 19 LIVE ---------- */
const item19UI = { tab: "items", q: "", cat: "all", augTier: "all" };
/* ---------- ITEM CATEGORIES (Items page filter) ----------
   Every item lands in exactly one of six groups, classified from the
   catalog's own fields — no guessing, no invented data:
   - Radiant: the radiant flag, or a "Radiant …" name.
   - Artifact: the artifact flag, or no recipe AND builds into nothing
     (Ornn artifacts have no recipe — verified against the published
     Set 19 artifact list: Death's Defiance, Gold Collector, Fishbones,
     Statikk Shiv, Wit's End, Dawncore, Cappa Juice, …).
   - Spatula & Frying Pan: Spatula / Frying Pan themselves, any "* Emblem",
     or anything built from a Spatula / Frying Pan (Tactician's items).
   - Support: the known support items (Locket of the Iron Solari, Zeke's
     Herald, Banshee's Claw, …) — none are in the Set 19 catalog, so this
     group is empty for now and the rule is there for future data.
   - Component: no recipe, builds into other items (the 8 base components).
   - Completed: built from two components.
   Current catalog: 8 components, 36 completed, 5 spatula, 33 artifacts,
   0 radiant, 0 support — all 82 items classified, none unclassified.
   Radiant and Support are genuinely empty in this catalog (no "Radiant …"
   item, no radiant flag, none of the support names), so their chips are
   hidden by the no-empty-chip rule in renderItems19 — never a "· 0" chip.
   If a later catalog gains them, the chips reappear on their own. */
const ITEM_CATS = [
  ["all", "All"],
  ["component", "Components"],
  ["completed", "Completed Items"],
  ["spatula", "Spatula & Frying Pan Items"],
  ["radiant", "Radiant Items"],
  ["artifact", "Artifacts"],
  ["support", "Support Items"]
];
const ITEM_CAT_LABEL = { component: "Component", completed: "Completed Item", spatula: "Spatula & Frying Pan", radiant: "Radiant Item", artifact: "Artifact", support: "Support Item" };
const SUPPORT_ITEM_NAMES = new Set(["Locket of the Iron Solari", "Zeke's Herald", "Banshee's Claw", "Aegis of the Legion", "Obsidian Cleaver", "Randuin's Omen", "Chalice of Power", "Shroud of Stillness", "Zz'Rot Portal"]);
function itemCategory19(it) {
  if (!it) return null;
  const name = it.name || "";
  const combine = it.combine || [];
  const into = it.into || [];
  if (it.radiant || name.indexOf("Radiant ") === 0) return "radiant";
  if (it.artifact) return "artifact";
  if (name === "Spatula" || name === "Frying Pan" || /Emblem$/.test(name) || combine.indexOf("Spatula") >= 0 || combine.indexOf("Frying Pan") >= 0) return "spatula";
  if (SUPPORT_ITEM_NAMES.has(name)) return "support";
  if (!combine.length && into.length) return "component";
  if (!combine.length && !into.length) return "artifact";
  if (combine.length) return "completed";
  return null;
}
function itemCatCounts() {
  const counts = { all: (D19.items || []).length };
  (D19.items || []).forEach(it => { const c = itemCategory19(it); if (c) counts[c] = (counts[c] || 0) + 1; });
  return counts;
}
/* root: optional container (Browse right pane). tab may be passed as the
   first argument from the old call sites — renderItems19("items") still
   works: a string first argument is treated as the tab. */
function renderItems19(root, tab) {
  if (typeof root === "string") { tab = root; root = null; }
  const view = root || $("#view");
  if (tab) item19UI.tab = tab;
  view.innerHTML = `
  <section>
    ${root ? "" : `<p><a href="#/">← Home</a></p>`}
    <h1>Set 19 items, augments &amp; traits — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap any row for details</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set 19 catalog as LIVE — the app does the same. Only comps and patches differ between environments.</p>` : ""}
    <div class="chips">
      <a class="chip on" href="#/items">Set 19 ${env === "pbe" ? "PBE" : "LIVE"}</a>
    </div>
    <div class="chips" id="itemTabs">
      ${[["items", "Items"], ["augments", "Augments"], ["traits", "Traits"]].map(([k, l]) => `<button class="chip ${item19UI.tab === k ? "on teal-on" : ""}" data-tab="${k}">${l}</button>`).join("")}
    </div>
    ${item19UI.tab === "items" ? `<div class="chips" id="itemCatChips">${(() => { const counts = itemCatCounts(); return ITEM_CATS.filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<button class="chip ${item19UI.cat === k ? "on" : ""}" data-cat="${k}">${esc(l)} · ${counts[k] || 0}</button>`).join(""); })()}</div>` : ""}
    ${item19UI.tab === "augments" ? `<div class="chips" id="augTierChips">${(() => { const counts = { all: (D19.augments || []).length, Silver: 0, Gold: 0, Prismatic: 0 }; (D19.augments || []).forEach(a => { if (counts[a.tier] != null) counts[a.tier]++; }); return [["all", "All"], ["Silver", "Silver"], ["Gold", "Gold"], ["Prismatic", "Prismatic"]].filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<button class="chip ${item19UI.augTier === k ? "on" : ""}" data-tiert="${k}">${esc(l)} · ${counts[k] || 0}</button>`).join(""); })()}</div>` : ""}
    <input class="search" id="iq" type="search" placeholder="Search…" value="${esc(item19UI.q)}" autocomplete="off">
    <div id="itemList"></div>
  </section>`;
  $$("#itemTabs .chip", view).forEach(b => b.addEventListener("click", () => { item19UI.tab = b.dataset.tab; renderItems19(root); }));
  $$("#itemCatChips .chip", view).forEach(b => b.addEventListener("click", () => { item19UI.cat = b.dataset.cat; renderItems19(root); }));
  $$("#augTierChips .chip", view).forEach(b => b.addEventListener("click", () => { item19UI.augTier = b.dataset.tiert; renderItems19(root); }));
  view.querySelector("#iq").addEventListener("input", e => { item19UI.q = e.target.value; renderItem19List(view); });
  renderItem19List(view);
}
function renderItem19List(scope) {
  const q = item19UI.q.trim().toLowerCase();
  const L = (scope || document).querySelector("#itemList");
  if (item19UI.tab === "items") {
    let list = (D19.items || []).slice().sort((a, b) => a.name.localeCompare(b.name));
    if (item19UI.cat && item19UI.cat !== "all") list = list.filter(i => itemCategory19(i) === item19UI.cat);
    if (q) list = list.filter(i => i.name.toLowerCase().includes(q) || (i.bonus || []).join(" ").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>${esc((i.bonus || [])[0] || "")}${(i.into || []).length ? " · builds into " + i.into.length : ""}</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No items match.</div>`}</div>`;
  } else if (item19UI.tab === "augments") {
    /* NOTE (5 Dec 2026): no quality sort (S/A/B/C) on augments — the catalog
       carries no quality rating for augments (fields are bonus/id/name/tier/
       tierlist; `tierlist` is an undocumented 1–4 number that does not behave
       like a quality scale, e.g. Band of Thieves II is 4 while II++ is 2),
       so no S/A/B ratings are invented. Only the Silver/Gold/Prismatic tier
       filter below. If ratings get a source, add the sort here. */
    let list = (D19.augments || []).slice().sort((a, b) => a.name.localeCompare(b.name));
    if (item19UI.augTier && item19UI.augTier !== "all") list = list.filter(a => a.tier === item19UI.augTier);
    if (q) list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc((a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No augments match.</div>`}</div>`;
  } else {
    let list = d19Traits();
    if (q) list = list.filter(t => t.toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(t => `<button type="button" class="row" data-pop="trait:${esc(t)}">${thumbHtml((D19.traitIcons || {})[t], t)}<span class="body"><b>${esc(t)}</b><span>${d19TraitCount(t)} champions</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No traits match.</div>`}</div>`;
  }
}

/* Mobile collapsible section (comp detail): on phones the long sections
   start collapsed with a tap-to-expand toggle; on desktop they render open.
   Nothing is removed — the detail is one tap away. */
function collapsibleHtml(title, meta, bodyHtml) {
  return `<div class="collapsible">
    <button class="collapse-toggle" type="button" aria-expanded="false"><span>${esc(title)}</span>${meta ? `<span class="collapse-meta">${esc(meta)}</span>` : ""}<span class="collapse-chev">▸</span></button>
    <div class="collapsible-body">${bodyHtml}</div>
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest(".collapse-toggle") : null;
  if (!b) return;
  const box = b.closest(".collapsible");
  if (!box) return;
  const open = box.classList.toggle("open");
  b.setAttribute("aria-expanded", open ? "true" : "false");
});

/* ---------- COMPS ---------- */
const compUI = { q: "", tier: "all", favOnly: false };
/* root: optional container (Browse right pane does not use comps, but the
   same pattern keeps the full-page and pane renders identical). */
function renderComps(root) {
  const view = root || $("#view");
  const list = compsForEnv();
  /* No filter chip with 0 items: tiers with no comps in this environment
     are hidden (same rule as item categories and augment tiers). */
  const tierCounts = {};
  list.forEach(c => { tierCounts[c.tier] = (tierCounts[c.tier] || 0) + 1; });
  const tiers = ["S", "A", "B", "C", "X"].filter(t => (tierCounts[t] || 0) > 0);
  view.innerHTML = `
  <section class="comps-view">
    ${root ? "" : `<p><a href="#/">← Home</a></p>`}
    <h1>Meta comps — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${list.length} comps · tiers from ranked games · updated ${COMPS && COMPS.updatedAt ? esc(COMPS.updatedAt.slice(0, 10)) : "recently"}</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE comps carry PBE stats — the boards are the same as LIVE (that is what the PBE feed returns), the numbers come from PBE games.</p>` : ""}
    <input class="search" id="compq" type="search" placeholder="Search comps, units or traits…" value="${esc(compUI.q)}" autocomplete="off">
    <div class="chips" id="compTierChips">
      <button class="chip ${compUI.tier === "all" ? "on" : ""}" data-tier="all">All tiers</button>
      ${tiers.map(t => `<button class="chip ${compUI.tier === t ? "on" : ""}" data-tier="${t}">${t}-tier</button>`).join("")}
      <button class="chip ${compUI.favOnly ? "on" : ""}" data-favonly="1">★ Favorites</button>
    </div>
    <div id="compList"></div>
    <p class="muted small" style="margin-top:10px">Comp data: curated guides + ranked-game stats, merged the same way as the app. Tiers: S ≤ 4.15 avg · A ≤ 4.42 · B ≤ 4.68 · else C. Tap a comp for the hex board, level guide and items.</p>
  </section>`;
  view.querySelector("#compq").addEventListener("input", e => { compUI.q = e.target.value; renderCompList(view); });
  $$("#compTierChips .chip", view).forEach(b => b.addEventListener("click", () => {
    if (b.dataset.favonly) { compUI.favOnly = !compUI.favOnly; }
    else { compUI.tier = b.dataset.tier; }
    renderComps(root);
  }));
  renderCompList(view);
}
function renderCompList(scope) {
  const q = compUI.q.trim().toLowerCase();
  let list = compsForEnv().slice();
  if (compUI.tier !== "all") list = list.filter(c => c.tier === compUI.tier);
  if (compUI.favOnly) list = list.filter(c => isFav("comps", c.id));
  if (q) list = list.filter(c =>
    c.title.toLowerCase().includes(q) ||
    (c.coreUnits || []).some(u => u.toLowerCase().includes(q)) ||
    (c.traits || []).some(t => t.toLowerCase().includes(q)) ||
    (c.playstyle || "").toLowerCase().includes(q));
  const el = (scope || document).querySelector("#compList");
  if (!list.length) { el.innerHTML = `<div class="empty">${compsForEnv().length ? "No comps match that filter." : "Comp data has not loaded yet — check back after the next site build."}</div>`; return; }
  el.innerHTML = ["S", "A", "B", "C", "X"].map(tier => {
    const group = list.filter(c => c.tier === tier);
    if (!group.length) return "";
    return `<div class="tier-head">${tierPill(tier)}<span class="bar"></span><span class="muted small">${group.length}</span></div>
    <div class="comp-grid">${group.map(c => `
      <a class="comp-card" href="#/comp/${encodeURIComponent(c.id)}">
        <div class="comp-top"><b>${esc(c.title)}</b>${tierPill(c.tier)}</div>
        <div class="comp-meta">${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")} · avg ${esc(String(c.avgPlacement))} · top 4 ${esc(String(c.top4Rate))}%</div>
        <div class="comp-traits">${(c.traits || []).slice(0, 4).map(t => `<span class="pill">${esc(t)}</span>`).join("")}</div>
        <div class="roster">${(c.hex || []).slice(0, 9).map(h => faceHtml(champIcon19(h.unit), h.unit, COST[D19.championCosts && D19.championCosts[h.unit] || h.cost] || "c1", h.items)).join("")}</div>
        <div class="comp-src">${isFav("comps", c.id) ? "★ Saved · " : ""}${esc(c.sourceLabel || "")}</div>
      </a>`).join("")}</div>`;
  }).join("");
}
function hexBoardHtml(comp) {
  const cells = Array.from({ length: 28 }, () => null);
  (comp.hex || []).forEach(h => {
    if (h.row != null && h.col != null && h.row >= 0 && h.row < 4 && h.col >= 0 && h.col < 7) cells[h.row * 7 + h.col] = h;
  });
  return `<div class="board">${cells.map(h => h ? `<div class="cell filled" title="${esc(h.unit)}${h.carry ? " — carry" : ""}">${faceHtml(champIcon19(h.unit), h.unit, undefined, h.items)}${h.stars >= 3 ? `<span class="hex-stars">★★★</span>` : ""}</div>` : `<div class="cell"></div>`).join("")}</div>`;
}
function unitRowHtml(h) {
  const cost = (D19.championCosts && D19.championCosts[h.unit]) || h.cost || 3;
  return `<div class="urow">
    <button type="button" class="face-btn" data-pop="champ:${esc(h.unit)}" aria-label="${esc(h.unit)}">${ufaceHtml(champIcon19(h.unit), h.unit, COST[cost] || "c1", h.items)}</button>
    <div class="ubody"><b><button type="button" class="linklike" data-pop="champ:${esc(h.unit)}">${esc(h.unit)}</button>${h.carry ? ` <span class="pill gold">Carry</span>` : ""}${h.stars >= 3 ? ` <span class="pill">3★</span>` : ""}</b>
    <span>${cost} cost${(h.items || []).length ? " · " + esc(h.items.join(" · ")) : " · no items"}</span></div>
    <div class="uitems">${(h.items || []).map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>
  </div>`;
}
function renderCompDetail(id) {
  const c = compById(id);
  if (!c) { renderComps(); return; }
  const favd = isFav("comps", c.id);
  const stageHtml = (c.levelGuide || []).map(s => `
    <div class="stage">
      <div class="stage-head"><b>${esc(s.label)}</b><span class="muted small">${esc(s.timing || "")}</span></div>
      <div class="roster">${(s.units || []).map(u => faceHtml(champIcon19(u), u, COST[(D19.championCosts && D19.championCosts[u]) || 3] || "c1")).join("")}</div>
      ${s.tip ? `<p class="kv" style="margin-top:6px">${esc(s.tip)}</p>` : ""}
    </div>`).join("");
  const carries = (c.hex || []).filter(h => h.carry);
  $("#view").innerHTML = `
  <section>
    <p><a href="#/comps">← All comps</a>${c.teamPlannerCode ? ` <button class="btn teal-o" data-copycode="${esc(c.id)}">⧉ Code</button>` : ""} <button class="btn ${favd ? "gold" : "ghost"}" data-fav="comps:${esc(c.id)}">${favd ? "★ Saved" : "☆ Save comp"}</button></p>
    <h1>${esc(c.title)}</h1>
    <p class="sub">${esc(c.metaTitle || "")}</p>
    <div class="tag-row">${tierPill(c.tier)}<span class="pill ${c.env === "pbe" ? "teal" : "gold"}">${esc(c.env === "pbe" ? "PBE · " + PBE_PATCH : "LIVE · " + LIVE_PATCH)}</span><span class="pill">${esc(c.playstyle || "")}</span>${c.difficulty ? `<span class="pill">${esc(c.difficulty)}</span>` : ""}</div>
    ${statStrip([["AVG", String(c.avgPlacement), ""], ["TOP 4", String(c.top4Rate) + "%", "gold"], ["WIN", String(c.winRate) + "%", "purple"], ["PICK", String(c.pickRate) + "%", ""]])}
    <div class="comp-layout">
      <div>
        <h2>Hex board — frontline top, backline bottom</h2>
        ${hexBoardHtml(c)}
        <h2>Traits</h2>
        <div class="tag-row">${(c.traits || []).map(t => {
          const name = t.replace(/^\d+\s+/, "");
          return `<button type="button" class="item-chip" data-pop="trait:${esc(name)}">${thumbHtml(traitIcon19(name), name)}${esc(t)}</button>`;
        }).join("") || `<span class="muted">—</span>`}</div>
        ${carries.length ? `<h2>Carry</h2>${carries.map(unitRowHtml).join("")}` : ""}
        ${collapsibleHtml("Units & items", (c.hex || []).length + " units", (c.hex || []).map(unitRowHtml).join(""))}
      </div>
      <div>
        ${collapsibleHtml("Level guide & transitions", (c.levelGuide || []).length + " stages", stageHtml || `<p class="muted">No level guide in the source data.</p>`)}
        <h2>Early board</h2>
        <div class="roster">${(c.early || []).map(u => faceHtml(champIcon19(u.unit), u.unit, COST[(D19.championCosts && D19.championCosts[u.unit]) || 3] || "c1", u.items)).join("") || `<span class="muted">—</span>`}</div>
        ${(c.early || []).some(u => (u.items || []).length) ? `<p class="muted small" style="margin-top:6px">${(c.early || []).filter(u => (u.items || []).length).map(u => esc(u.unit) + ": " + esc(u.items.join(", "))).join(" · ")}</p>` : ""}
        ${c.levelUps && c.levelUps.length ? `<h2>Level-up units</h2><div class="roster">${c.levelUps.map(u => faceHtml(champIcon19(u), u, COST[(D19.championCosts && D19.championCosts[u]) || 3] || "c1")).join("")}</div>` : ""}
        ${(c.augments || []).length ? collapsibleHtml("Augments", c.augments.length + " augments", `<div class="tag-row">${c.augments.map(n => `<button type="button" class="item-chip" data-pop="aug:${esc(n)}">${augThumbHtml(n)}${esc(n)}</button>`).join("")}</div>`) : ""}
        ${(c.carousel || []).length ? collapsibleHtml("Carousel priority", c.carousel.length + " items", `<div class="tag-row">${c.carousel.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>`) : ""}
        ${(c.tips || []).length ? collapsibleHtml("Tips", c.tips.length + " tips", `<ul class="tips">${c.tips.map(t => `<li><b>${esc(t.stage)}:</b> ${esc(t.tip)}</li>`).join("")}</ul>`) : ""}
        <div style="margin-top:14px">${favStarBtn("comps", c.id, "Save comp")}</div>
        <p class="muted small" style="margin-top:12px">Source: ${esc(c.sourceLabel || "")} · Set 19 · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}<br>Made By JS96 + MK</p>
      </div>
    </div>
  </section>`;
  /* Desktop: the collapsible sections render open (they only start
     collapsed on phones). */
  if (!window.matchMedia("(max-width: 899px)").matches) {
    $$(".collapsible").forEach(box => {
      box.classList.add("open");
      const b = box.querySelector(".collapse-toggle");
      if (b) b.setAttribute("aria-expanded", "true");
    });
  }
}
/* ---------- PATCHES ----------
   Full official patch notes are fetched at build time
   (fetch_patch_notes.py) into data/patch_notes.json and rendered inline
   under each patch card — the visitor never leaves the site to read them.
   The notes HTML is sanitized at build time (safe tags only, no images);
   it is rendered as-is here. If a patch's notes aren't published yet (or
   the fetch failed), the card falls back to the Riot link-out. */
const PATCH_191_URL = OFFICIAL_191_URL;
const PATCH_192_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2/";
const PATCH_192_PBE_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2-pbe/";
function patchNotesHtml(key, label, fallbackUrl) {
  const p = PATCH_NOTES && PATCH_NOTES.patches && PATCH_NOTES.patches[key];
  if (!p || p.status !== "published") {
    return `<p class="muted small">Full notes for ${esc(label)} aren't published yet — read them on Riot's site when they land: <a href="${esc(fallbackUrl)}" target="_blank" rel="noopener">Riot — TFT patch ${esc(label)}</a>.</p>`;
  }
  const sections = (p.sections || []).map(s =>
    `<h3 class="pn-h">${esc(s.heading)}</h3>` +
    (s.blocks || []).map(b =>
      (b.title ? `<h4 class="pn-sub">${esc(b.title)}</h4>` : "") +
      `<div class="pn-block">${b.html || ""}</div>`
    ).join("")
  ).join("");
  return `<details class="patch-notes">
    <summary>Read the full patch notes — ${esc(p.title || ("TFT patch " + label))}</summary>
    <p class="muted small pn-src">Published ${esc(p.published || "")} · Source: <a href="${esc(p.sourceUrl || fallbackUrl)}" target="_blank" rel="noopener">Riot — TFT patch ${esc(label)}</a> · Notes © Riot Games</p>
    ${p.intro ? `<div class="pn-intro">${p.intro}</div>` : ""}
    ${sections}
  </details>`;
}
function renderPatches() {
  const isPbe = env === "pbe";
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Patches — ${isPbe ? "PBE" : "LIVE"}</h1>
    <p class="sub">Live and upcoming patch status for TFT — full official notes inline, no need to leave the site</p>
    ${envToggleHtml()}
    <div class="meta-grid">
      <div class="card ${isPbe ? "" : "gold-border"}">
        <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span><span class="pill">Launched ${LIVE_LAUNCH}</span></div>
        <p class="meta" style="margin-top:8px">Set 19 “Prismatic Tour” is live — 94 champions, unlockable champions, 7-cost units, music band traits (K/DA, Pentakill, Heartsteel, True Damage, 8-Bit, Hyperpop) and reworked core items.</p>
        <p class="meta">Champion/item data: Data Dragon ${DD_VERSION}.</p>
        ${patchNotesHtml("19.1", LIVE_PATCH, PATCH_191_URL)}
      </div>
      <div class="card teal-border">
        <div class="tag-row"><span class="pill teal">NEXT · 19.2</span><span class="pill">Live patch ${NEXT_PATCH_LABEL}</span></div>
        <p class="meta" style="margin-top:8px">First balance patch for Prismatic Tour, scheduled live ${NEXT_PATCH_LABEL} (Riot patch calendar). The full notes appear here automatically once Riot publishes them.</p>
        ${patchNotesHtml("19.2", "19.2", PATCH_192_URL)}
      </div>
      <div class="card ${isPbe ? "gold-border" : "teal-border"}">
        <div class="tag-row"><span class="pill teal">PBE · ${PBE_PATCH}</span><span class="pill">Live patch ${NEXT_PATCH_LABEL}</span></div>
        <p class="meta" style="margin-top:8px">First balance patch for Prismatic Tour, on the Public Beta Environment now, scheduled live ${NEXT_PATCH_LABEL} (Riot patch calendar).</p>
        <p class="meta">PBE comps: <a href="#/comps">Meta comps — PBE</a> (${(COMPS && COMPS.pbe || []).length} comps with PBE stats).</p>
        ${patchNotesHtml("19.2-pbe", "19.2-PBE", PATCH_192_PBE_URL)}
      </div>
    </div>
    <div class="notice">Patch alerts (push notifications when a new patch ships) are an Android-only feature in the app and are <b>not</b> in this web v2. Patch info here is updated when the site is rebuilt from the app repo.</div>
    <h2 class="teal">Official patch notes</h2>
    <p class="kv">Full notes live on Riot's site: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">teamfighttactics.leagueoflegends.com — TFT patch ${LIVE_PATCH}</a> · <a href="https://www.leagueoflegends.com/en-gb/news/tags/patch-notes/" target="_blank" rel="noopener">leagueoflegends.com — patch notes</a></p>
  </section>`;
}

/* ---------- CONTACT ----------
   Static site, no backend: the form composes an email to Jordon's inbox
   via mailto: — it opens the visitor's email app with the feedback
   pre-filled, nothing is sent until they press send there. The
   destination address is assembled in JavaScript at submit time, from
   parts — it never appears as a complete string in any served file, so
   it can't be scraped from the page source or seen in the status bar on
   hover. The Donate button links to Jordon's Buy Me a Coffee page
   (https://buymeacoffee.com/jsgamingg — verified 5 Dec 2026, shows
   "Jordon"). No amount is hardcoded in the URL: supporters choose the
   amount on that page (floor $1 per coffee; the coffee price is set in
   his Buy Me a Coffee settings, not here). */
function renderContact() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Contact us</h1>
    <p class="sub">Questions, feedback, or a comp you want featured — send it straight to Jordon.</p>
    <div class="card contact-card">
      <form id="contactForm" class="contact-form">
        <label>Your name
          <input name="name" type="text" placeholder="Your name" autocomplete="name" required>
        </label>
        <label>Your message
          <textarea name="message" rows="6" placeholder="Tell us what's on your mind…" required></textarea>
        </label>
        <button class="btn gold" type="submit">Send feedback</button>
        <p class="muted small">This opens your email app with the message pre-filled — nothing is sent until you press send there. Replies come from Jordon.</p>
      </form>
      <div class="donate-block">
        <p>Enjoying Tactician's Forge? If you'd like to support Jordon and help keep the site running, you can donate — you choose the amount.</p>
        <a class="btn gold" href="https://buymeacoffee.com/jsgamingg" target="_blank" rel="noopener">☕ Donate to Jordon — Buy Me a Coffee</a>
      </div>
    </div>
    <div class="notice">TFT's Helper is an unofficial companion, made by Jordon.</div>
  </section>`;
  $("#contactForm").addEventListener("submit", e => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const name = (fd.get("name") || "").toString().trim();
    const msg = (fd.get("message") || "").toString().trim();
    const subject = encodeURIComponent("TFT's Helper feedback" + (name ? " — " + name : ""));
    const body = encodeURIComponent("Hi Jordon,\n\n" + msg + "\n\n— " + (name || "A visitor"));
    /* Destination assembled here, at submit time, from parts — the full
       address never appears in any served file. */
    const to = ["jsgamingggg", "@", "gmail", ".com"].join("");
    location.href = "mailto:" + to + "?subject=" + subject + "&body=" + body;
    toast("Opening your email app…");
  });
}

/* ---------- FAVORITES / ABOUT ---------- */
function renderFavs() {
  /* Favorites are resolved against the CURRENT set only. Anything saved
     from a removed set simply doesn't resolve and is skipped — the page
     never breaks on stale favorites. */
  const champ19Favs = (favs.champs || []).map(id => { const c = D19.championDetails && D19.championDetails[id]; return c ? { name: c.name, cost: c.cost } : null; }).filter(Boolean);
  const item19Favs = (favs.items || []).map(id => { const it = (D19.items || []).find(i => i.name === id); return it ? { name: it.name } : null; }).filter(Boolean);
  const aug19Favs = (favs.augments || []).map(id => { const a = (D19.augments || []).find(x => x.name === id); return a ? { name: a.name } : null; }).filter(Boolean);
  const compFavs = (favs.comps || []).map(id => compById(id)).filter(Boolean);
  const empty = !champ19Favs.length && !item19Favs.length && !aug19Favs.length && !compFavs.length;
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>My favorites</h1>
    <p class="sub">Champions, items and augments save on this device only. Comp favorites sync with the app when signed in with Google.</p>
    <div id="syncCard"></div>
    ${empty ? `<div class="empty">Nothing saved yet.<br><span class="small">Tap ☆ on any champion, item, augment or comp to save it here.</span></div>` : `
    ${compFavs.length ? `<h2>Comps</h2>${compFavs.map(c => `<a class="row" href="#/comp/${encodeURIComponent(c.id)}">${faceHtml(champIcon19(c.carryName || (c.coreUnits || [])[0]), c.title)}<span class="body"><b>${esc(c.title)}</b><span>${esc(c.tier)}-tier · ${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}</span></span><span class="chev">›</span></a>`).join("")}` : ""}
    ${champ19Favs.length ? `<h2>Set 19 champions</h2><div class="grid">${champ19Favs.map(c => `<button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name)}<span class="nm">${esc(c.name)}</span></button>`).join("")}</div>` : ""}
    ${item19Favs.length ? `<h2>Set 19 items</h2>${item19Favs.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>Set 19</span></span></button>`).join("")}` : ""}
    ${aug19Favs.length ? `<h2>Set 19 augments</h2>${aug19Favs.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>Set 19</span></span></button>`).join("")}` : ""}`}
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}
function renderAbout() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>About</h1>
    <div id="syncCard"></div>
    <div class="card">
      <h3>TFT's Helper — web v2</h3>
      <p class="meta">Unofficial Teamfight Tactics companion. Built from Jordon's Tactician's Forge app data.</p>
      <p class="kv" style="margin-top:10px">TFT's Helper isn't endorsed by Riot Games and doesn't reflect the views or opinions of Riot Games or anyone officially involved in producing or managing Riot Games properties. Riot Games, and all associated properties are trademarks or registered trademarks of Riot Games, Inc.</p>
      <p class="kv" style="margin-top:10px">Read-only reference companion: zero memory reading, zero game hooks, zero screen scraping, zero input automation.</p>
    </div>
    <h2>Data sources</h2>
    <div class="card">
      <p class="kv">• Set 19 live roster, items, augments &amp; traits — the app's Set 19 data files, verified against Riot Data Dragon ${DD_VERSION} (94 champions)<br>
      • Meta comps — curated guides plus ranked-game stats (LIVE) and PBE stats, merged the same way as the app; rebuilt by fetch_comps.py on every site build, and refreshed automatically every hour from the live feeds — new comps appear and removed comps disappear on their own.<br>
      • Old sets are removed when a new set releases, like the app does — this site only ever shows the current live set.<br>
      • The site rebuilds itself from the app repo whenever a new version is pushed, and patch notes are fetched from Riot at build time and shown in full on the Patches page.</p>
    </div>
    <h2 class="teal">What's in v2 — and what isn't</h2>
    <div class="card">
      <p class="kv">In: split-screen homepage (Browse + Compositions), Set 19 live (patch ${LIVE_PATCH}) and PBE (${PBE_PATCH}), champion/item/augment/trait browsers, meta comps with tiers, hex boards and level guides, full patch notes on-site, patches, on-device favorites, Google sign-in with cloud-synced comp favorites, and a proper desktop website layout.<br><br>
      Not in v2: the floating live-match overlay (Android-only), push notifications, APK self-updates.</p>
    </div>
    <div class="footer">TFT's Helper web v2 · Set 19 live (patch ${LIVE_PATCH}) · Data Dragon ${DD_VERSION}</div>
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}

/* ---------- boot ---------- */
$("#favBtn").addEventListener("click", () => { location.hash = "#/favs"; });
$("#mobileBackBtn").addEventListener("click", goMobileBack);
loadData().then(route);

/* Bridge for auth.js (classic scripts: top-level let/const are not on window). */
window.TFH = {
  get favs() { return favs; },
  get guides() {
    /* Comp list for auth.js cloud sync: LIVE + PBE comps in the new
       set19_comps.json shape (auth.js guideToDoc reads hex/playstyle/
       carryName/env from it, falling back to the old guide shape). */
    return ((COMPS && COMPS.live) || []).concat((COMPS && COMPS.pbe) || []);
  },
  get d19() { return D19; },
  route: route,
  toast: toast,
  toggleFav: toggleFav,
  isFav: isFav,
  saveFavs: saveFavs,
  apiNameToDisplay: apiNameToDisplay
};
