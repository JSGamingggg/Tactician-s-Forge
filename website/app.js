/* TFT's Helper — web v2. Static SPA. Data: data/*.json.
   LIVE set/patch labels come from the data files at runtime (never a
   hardcoded fallback: unknown stays unknown). A patch whose notes publish
   before its scheduled go-live date does not become LIVE early.
   OLD SETS ARE REMOVED when a new set releases — the site shows only the
   current live set (and the PBE patch while one exists).
   COMPS: data/set19_comps.json — curated guides + ranked-game stat
   clusters, merged at build time. Guide-only comps carry no stats
   (statsForming) and render an honest "stats forming" state.
   Trait counts are derived ONLY from the current set catalog, so no
   stale set's traits can leak into comps. */
"use strict";
const $ = (s, r) => (r || document).querySelector(s);
const $$ = (s, r) => Array.from((r || document).querySelectorAll(s));
const esc = s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const initials = n => (n || "?").replace(/[^A-Za-z0-9 ]/g, "").split(" ").map(w => w[0]).join("").slice(0, 2).toUpperCase() || "?";

let LIVE_SET_NUM = 19;
let LIVE_PATCH = ""; /* "" = unknown until data loads */
let LIVE_SET_LABEL = "Set 19: Prismatic Tour";
let LIVE_LAUNCH = "";
let PBE_PATCH = "";
let NEXT_PATCH_KEY = "";
let NEXT_PATCH_LABEL = "";

let D19 = null;
let COMPS = null; /* { set, setName, livePatch, pbePatch, live: [...], pbe: [...], updatedAt, gamesTotal } */
let PATCH_NOTES = null; /* { set, livePatch, nextPatch, pbePatch, patches: {...} } */
let GUIDES = null;
let TRAIT_DETAILS = null;
let REFRESH_STATUS = null; /* data/refresh_status.json from build.sh */ /* { set, patch, traits: { catalogName: { description, tiers/groups, note } } } */
let loaded = false, loadError = null;

function syncActiveSetMeta() {
  const compsSet = (COMPS && Number.isInteger(COMPS.set) && COMPS.set >= 19) ? COMPS.set : null;
  const notesSet = (PATCH_NOTES && Number.isInteger(PATCH_NOTES.set) && PATCH_NOTES.set >= 19) ? PATCH_NOTES.set : null;
  const catSet = (D19 && Number.isInteger(D19.setNumber) && D19.setNumber >= 19) ? D19.setNumber : null;
  LIVE_SET_NUM = Math.max(19, compsSet || 19, notesSet || 19, catSet || 19);

  if (COMPS && typeof COMPS.setName === "string" && COMPS.setName.trim()) {
    LIVE_SET_LABEL = COMPS.setName.trim();
  } else if (LIVE_SET_NUM === 19) {
    LIVE_SET_LABEL = "Set 19: Prismatic Tour";
  } else if (D19 && typeof D19.setName === "string" && D19.setName.trim() && !/revival/i.test(D19.setName)) {
    LIVE_SET_LABEL = D19.setName.trim();
  } else {
    LIVE_SET_LABEL = "Set " + LIVE_SET_NUM;
  }

  /* Patch labels: from the data only. Notes publishing before a patch's
     scheduled go-live date must not flip LIVE early (19.2: 15 Dec 2026).
     If nothing in the data names a live patch, LIVE_PATCH stays "" and
     the UI says "patch unknown" rather than guessing. */
  const PATCH_GO_LIVE = { "19.2": "2026-12-15" };
  const todayIso = new Date().toISOString().slice(0, 10);
  const isLiveNow = p => !PATCH_GO_LIVE[p] || todayIso >= PATCH_GO_LIVE[p];
  const prevMinor = p => { const mm = /^(\d+)\.(\d+)/.exec(p || ""); return mm && Number(mm[2]) > 1 ? mm[1] + "." + (Number(mm[2]) - 1) : ""; };
  let pnLive = (PATCH_NOTES && typeof PATCH_NOTES.livePatch === "string" && PATCH_NOTES.livePatch.startsWith(LIVE_SET_NUM + ".")) ? PATCH_NOTES.livePatch : "";
  const cLive = (COMPS && typeof COMPS.livePatch === "string" && COMPS.livePatch.startsWith(LIVE_SET_NUM + ".")) ? COMPS.livePatch : "";
  if (!pnLive && PATCH_NOTES && PATCH_NOTES.patches) {
    const published = Object.keys(PATCH_NOTES.patches)
      .filter(k => k.startsWith(LIVE_SET_NUM + ".") && !/-pbe$/i.test(k) &&
        PATCH_NOTES.patches[k] && PATCH_NOTES.patches[k].status === "published")
      .sort((a, b) => parseFloat(a) - parseFloat(b));
    if (published.length) pnLive = published[published.length - 1];
  }
  let liveCandidate = pnLive || cLive;
  if (liveCandidate && !isLiveNow(liveCandidate)) liveCandidate = prevMinor(liveCandidate);
  LIVE_PATCH = liveCandidate || "";

  const pnNext = (PATCH_NOTES && typeof PATCH_NOTES.nextPatch === "string" && PATCH_NOTES.nextPatch.startsWith(LIVE_SET_NUM + ".")) ? PATCH_NOTES.nextPatch : "";
  const m = /^(\d+)\.(\d+)/.exec(LIVE_PATCH);
  NEXT_PATCH_KEY = pnNext || (m ? `${m[1]}.${Number(m[2]) + 1}` : "");
  if (NEXT_PATCH_KEY && m && parseFloat(NEXT_PATCH_KEY) <= parseFloat(LIVE_PATCH)) {
    NEXT_PATCH_KEY = m[1] + "." + (Number(m[2]) + 1);
  }
  NEXT_PATCH_LABEL = !NEXT_PATCH_KEY ? "to be confirmed"
    : (PATCH_GO_LIVE[NEXT_PATCH_KEY] ? NEXT_PATCH_KEY + " · " + PATCH_GO_LIVE[NEXT_PATCH_KEY].split("-").reverse().join("/") : NEXT_PATCH_KEY);
  if (NEXT_PATCH_KEY === "19.2") NEXT_PATCH_LABEL = "19.2 · 15 Dec 2026";

  const pnPbe = (PATCH_NOTES && typeof PATCH_NOTES.pbePatch === "string" && PATCH_NOTES.pbePatch.startsWith(LIVE_SET_NUM + ".")) ? PATCH_NOTES.pbePatch : "";
  const cPbe = (COMPS && typeof COMPS.pbePatch === "string" && COMPS.pbePatch.startsWith(LIVE_SET_NUM + ".")) ? COMPS.pbePatch : "";
  PBE_PATCH = pnPbe || cPbe || (NEXT_PATCH_KEY ? NEXT_PATCH_KEY + "-PBE" : "");

  const liveObj = PATCH_NOTES && PATCH_NOTES.patches && PATCH_NOTES.patches[LIVE_PATCH];
  if (liveObj && liveObj.published) {
    LIVE_LAUNCH = liveObj.published;
  }
}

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
    <button class="${env === "live" ? "on" : ""}" data-env="live">LIVE · ${esc(livePatchLabel())}</button>
    <button class="${env === "pbe" ? "on" : ""}" data-env="pbe">PBE · ${esc(pbePatchLabel())}</button>
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-env]");
  if (!b) return;
  setEnv(b.dataset.env);
});
function livePatchLabel() { return LIVE_PATCH || "patch unknown"; }
function pbePatchLabel() { return PBE_PATCH || "patch unknown"; }
function envLabel() { return env === "pbe" ? "PBE · " + pbePatchLabel() : "LIVE · " + livePatchLabel(); }
function hasRealStats(c) { return !!(c && c.games && c.avgPlacement != null && !c.statsForming); }
function trendDataForming() {
  const all = ((COMPS && COMPS.live) || []).concat((COMPS && COMPS.pbe) || []);
  return !all.some(c => c.trend != null && Math.abs(c.trend) >= 0.005);
}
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

/* ---------- favourites (localStorage only, v2) ---------- */
const FAV_KEY = "tfh-favs-v1";
let favs = { champs: [], comps: [], items: [], augments: [] };
try { const f = JSON.parse(localStorage.getItem(FAV_KEY) || "null"); if (f) favs = Object.assign(favs, f); } catch (e) {}
function saveFavs() { try { localStorage.setItem(FAV_KEY, JSON.stringify(favs)); } catch (e) {} }
function isFav(kind, id) { return (favs[kind] || []).includes(id); }
/* Clear everything this site stored on this device (favourites,
   environment choice, saved player searches). Used by the account
   clear-data / delete-account flows in auth.js. */
const LOCAL_DATA_KEYS = [FAV_KEY, "tfh-env-v1", "tfh-player-searches-v1"];
function clearLocalData() {
  favs = { champs: [], comps: [], items: [], augments: [] };
  LOCAL_DATA_KEYS.forEach(k => { try { localStorage.removeItem(k); } catch (e) {} });
}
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
   is Prismatic, but the icon set only serves its gold _II art). */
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
  /* Guides data (unlocks, quests, shop odds, econ, patch diffs) is a static
     file built from verified sources — the client never fetches it live. */
  try {
    GUIDES = await fetch("data/set19_guides.json").then(r => { if (!r.ok) throw new Error("guides " + r.status); return r.json(); });
  } catch (e) { GUIDES = null; }
  /* Trait descriptions and every breakpoint tier are a static, validated
     data file. It is only used when its set matches the live set, so a
     future set never inherits stale Set 19 tiers. */
  try {
    TRAIT_DETAILS = await fetch("data/set19_trait_details.json").then(r => { if (!r.ok) throw new Error("traits " + r.status); return r.json(); });
  } catch (e) { TRAIT_DETAILS = null; }
  try {
    REFRESH_STATUS = await fetch("data/refresh_status.json").then(r => r.ok ? r.json() : null);
  } catch (e) { REFRESH_STATUS = null; }
  syncActiveSetMeta();
  paintStaleBanner();
}
/* Staleness alarm: comps refresh every few minutes when the pipeline is
   healthy, so data older than 2 hours means a refresh fell back to the
   previous copy. Say so plainly instead of presenting it as current. */
function paintStaleBanner() {
  const el = document.getElementById("staleBanner");
  if (!el) return;
  const ts = COMPS && COMPS.updatedAt ? Date.parse(COMPS.updatedAt) : NaN;
  const stale = !COMPS || !(COMPS.live || []).length || !isFinite(ts) ||
    (Date.now() - ts > 2 * 60 * 60 * 1000) ||
    !!(REFRESH_STATUS && REFRESH_STATUS.stale);
  if (!stale) { el.hidden = true; el.textContent = ""; return; }
  el.hidden = false;
  el.textContent = isFinite(ts)
    ? "Comp data may be out of date — last updated " + new Date(ts).toLocaleString("en-GB") + ". A refresh is pending."
    : "Comp data has not loaded yet — figures below may be missing or out of date.";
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
    clearSheets();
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
  if (page === "guides") return renderGuides();
  if (page === "beginner") return renderBeginner();
  if (page === "positioning") return renderPositioning();
  if (page === "unlocks") return renderUnlocks();
  if (page === "quests") return renderQuests();
  if (page === "collab") return renderCollab();
  if (page === "leveling") return renderLeveling();
  if (page === "econ") return renderEcon();
  if (page === "tools") return renderTools();
  if (page === "player") return renderPlayer();
  if (page === "profile") return renderProfile();
  renderHome();
}
/* A detail sheet is a modal over the current page: when the user actually
   navigates (hash change — top/bottom nav, back link, comp card), the
   sheet must go with the old page instead of floating over the new one.
   Only the hashchange path clears it: route() is also called after a
   favourite toggle, and a sheet's own "Save favourite" button must not
   close the sheet under the user's finger. */
window.addEventListener("hashchange", () => { clearSheets(); route(); });

/* ---------- shared bits ---------- */
function statStrip(cells) {
  return `<div class="stats">${cells.map(c => `<div><label>${esc(c[0])}</label><b class="${c[2] || ""}">${esc(c[1])}</b></div>`).join("")}</div>`;
}
function favStarBtn(kind, id, label) {
  const on = isFav(kind, id);
  return `<button class="btn ${on ? "gold" : "ghost"} block" data-fav="${kind}:${esc(id)}">${on ? "★" : "☆"} ${on ? "Saved" : (label || "Save favourite")}</button>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-fav]");
  if (!b) return;
  const [kind, id] = b.dataset.fav.split(/:(.*)/).filter((_, i) => i < 2);
  toggleFav(kind, decodeURIComponent(id));
  toast(isFav(kind, decodeURIComponent(id)) ? "Saved to favourites" : "Removed from favourites");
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
  const b = e.target.closest("[data-sharelink]");
  if (!b) return;
  const url = "https://js-tft.co.uk/#/comp/" + encodeURIComponent(b.dataset.sharelink);
  const done = () => toast("Share link copied — send it to anyone.");
  const fail = () => toast("Copy failed — your browser blocked it.");
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(url).then(done, () => fallbackCopy(url, done, fail));
  } else fallbackCopy(url, done, fail);
});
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
    ? traits.map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml(traitIcon19(t), traitDisplayName(t))}${esc(traitDisplayName(t))}</button>`).join("")
    : `<span class="muted small">No traits in the data.</span>`;
  const itemsHtml = items.length
    ? items.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")
    : `<span class="muted small">${hasContextItems ? "No items on this board." : "No suggested items."}</span>`;
  return `<button class="champ-pop-close" data-champpop-close aria-label="Close">✕</button>
    <div class="champ-pop-head">
      <span class="face${cost ? " c" + cost : ""}"><span class="init">${esc(initials(displayName))}</span>${iconUrl ? `<img src="${esc(iconUrl)}" alt="${esc(displayName)}">` : ""}</span>
      <div><b>${esc(displayName)}</b>
      <div class="tag-row" style="margin:4px 0 0">${cost ? costPill(cost) : ""}<span class="pill gold">Set ${LIVE_SET_NUM}</span></div></div>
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
function resolveTraitName(name) {
  const traits = d19Traits();
  if (traits.includes(name)) return name;
  return traits.find(t => normKey(t) === normKey(name)) || name;
}
function traitDetail19(name) {
  if (!TRAIT_DETAILS || TRAIT_DETAILS.set !== LIVE_SET_NUM || !TRAIT_DETAILS.traits) return null;
  return TRAIT_DETAILS.traits[resolveTraitName(name)] || null;
}
function traitDisplayName(name) {
  const detail = traitDetail19(name);
  return (detail && detail.displayName) || name;
}
function traitTierLabel(tier) { return tier.label || String(tier.at); }
function traitBreakpointSummary(name) {
  const detail = traitDetail19(name);
  if (!detail) return "";
  const tiers = detail.tiers || (detail.groups || []).flatMap(g => g.tiers || []);
  const labels = [];
  tiers.forEach(tier => {
    const label = traitTierLabel(tier);
    if (!labels.includes(label)) labels.push(label);
  });
  return labels.join(" / ");
}
function traitTierRowsHtml(tiers) {
  return `<div class="trait-tiers">${(tiers || []).map(tier => `
    <div class="trait-tier${tier.prismatic ? " prismatic" : ""}">
      <span class="trait-tier-at">${esc(traitTierLabel(tier))}</span>
      <span class="trait-tier-text">${esc(tier.text || "")}</span>
    </div>`).join("")}</div>`;
}
function collabCombinationsHtml() {
  const detail = traitDetail19("Collab");
  const groups = (detail && detail.combinations) || [];
  if (!groups.length) return "";
  return `
    <details class="collab-groups">
      <summary>All ${groups.length} possible Collab groups</summary>
      <p class="muted small">One group is picked each game. Sona always has Collab too once unlocked and is not repeated in the groups.</p>
      <ol class="collab-group-list">${groups.map(group => `<li>${esc(group.join(", "))}</li>`).join("")}</ol>
    </details>`;
}
function traitDetailsHtml(name) {
  const detail = traitDetail19(name);
  if (!detail) return "";
  const groupsHtml = (detail.groups || []).map(group => `
    <div class="trait-tier-group">
      <h3>${esc(group.label || "")}</h3>
      ${traitTierRowsHtml(group.tiers)}
    </div>`).join("");
  return `
    ${detail.description ? `<p class="kv trait-description">${esc(detail.description)}</p>` : ""}
    <h2>Trait tiers</h2>
    ${detail.unit ? `<p class="muted small trait-unit">Breakpoints count ${esc(detail.unit)}.</p>` : ""}
    ${detail.tiers ? traitTierRowsHtml(detail.tiers) : groupsHtml}
    ${detail.note ? `<p class="muted small trait-note">${esc(detail.note)}</p>` : ""}
    ${detail.combinations ? collabCombinationsHtml() : ""}`;
}

/* ---------- HOME (split screen: BROWSE / COMPOSITIONS) ----------
   The homepage is a logo banner plus two full-height halves. BROWSE opens
   the category chooser; COMPOSITIONS opens the comp list. Art is
   self-hosted League of Legends splash art (assets/home/, downloaded
   at build time) — never hotlinked. */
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
        <p class="home-sub">TFT's Helper · ${esc(LIVE_SET_LABEL)} · LIVE patch ${esc(livePatchLabel())}</p>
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
    <p class="home-foot">Unofficial companion — not endorsed by Riot Games. No ads · fast · works offline once installed.</p>
  </section>`;
}

/* ---------- BROWSE (category chooser → two-pane) ----------
   #/browse shows the five categories centred. Clicking one slides the
   category list from the centre to the left side and opens the content
   on the right — both panes stay interactable and scroll on their own
   sides. The list element is reused across hash changes so the dock
   animates instead of re-rendering. On phones the panes stack and a
   back control returns to the category list. */
function browseCats() {
  const liveN = ((COMPS && COMPS.live) || []).length;
  const pbeN = ((COMPS && COMPS.pbe) || []).length;
  return [
    { id: "champs", label: "Champions", desc: "Every champion in the set, grouped by cost", count: d19Champs().length + " champions", banner: "assets/home/Jinx_0.jpg" },
    { id: "items", label: "Items", desc: "Combined items, components and artifacts", count: (D19.items || []).length + " items", banner: "assets/home/browse-items.jpg", strip: true },
    { id: "augments", label: "Augments", desc: "Every augment in the set, by tier", count: (D19.augments || []).length + " augments", banner: "assets/home/browse-augments.jpg", strip: true },
    { id: "comps", label: "Compositions", desc: "Meta comps with tiers, hex boards and level guides", count: liveN + " live · " + pbeN + " PBE", banner: "assets/home/Yone_0.jpg", href: "#/comps" },
    { id: "guides", label: "Guides", desc: `Set ${LIVE_SET_NUM} gameplay guides — beginner, econ, levelling, positioning`, count: "9 guides", banner: "assets/home/browse-guides.jpg", strip: true }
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
  <section class="browse-wrap ${cat ? "split" : "chooser"}${cats.length > 3 ? " four" : ""}">
    <div class="browse-nav" role="navigation" aria-label="Browse categories">
      <p><a href="#/">← Home</a></p>
      <h1 class="browse-title">Browse the set</h1>
      <p class="browse-sub">Set ${LIVE_SET_NUM} · ${esc(LIVE_SET_LABEL)} · ${envLabel()}</p>
      ${cats.map(c => `<a class="browse-cat ${cat === c.id ? "on" : ""}" data-cat="${c.id}" href="${esc(c.href || ("#/browse/" + c.id))}">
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
  else if (cat === "guides") renderGuides(pane);
  else { el.innerHTML = `<div class="empty">Unknown category.</div>`; return; }
  el.scrollTop = 0;
}
/* Guides inside the Browse pane: a hub card opens its guide in the right
   pane (same two-pane pattern as the other categories), and ← Guides goes
   back to the hub. Full-page routes (#/unlocks etc.) still work as pages.
   NOTE: #/player is NOT a pane guide — player lookup is owned by a separate
   builder; the hub links to it as a normal page and nothing here touches
   its data wiring. */
const GUIDE_PANE_RENDERERS = {
  beginner: renderBeginner, econ: renderEcon, leveling: renderLeveling,
  positioning: renderPositioning, unlocks: renderUnlocks, quests: renderQuests,
  collab: renderCollab, tools: renderTools
};
function renderGuideInPane(name) {
  const pane = $("#browsePane");
  const fn = GUIDE_PANE_RENDERERS[name];
  if (!pane || !fn) return;
  fn(pane);
  const bc = $("#browseContent");
  if (bc) bc.scrollTop = 0;
}
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-guide]") : null;
  if (!b || !$("#browsePane")) return;
  e.preventDefault();
  renderGuideInPane(b.dataset.guide);
});
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-guide-back]") : null;
  if (!b || !$("#browsePane")) return;
  renderGuides($("#browsePane"));
});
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
const champ19UI = { q: "", cost: "all", trait: "all", sort: "tier" };
/* Champion tier, grounded in real data (never invented): a champion's tier
   is the highest tier of the comps it appears in — S=0 … X=4, 5 = in no
   listed comp. Names are normalised (K'Sante -> ksante) because comp
   boards spell a few names with punctuation the catalog drops. The
   catalog's own champion "tier" field is 1 for all 94 champions, so it
   carries no signal and is ignored. Tiers come from the current env's
   comps (LIVE or PBE), so they follow the env toggle. */
const CHAMP_TIER_RANK = { S: 0, A: 1, B: 2, C: 3, X: 4 };
const CHAMP_TIER_LETTER = ["S", "A", "B", "C", "X"];
function champTierMap19() {
  const m = {};
  (compsForEnv() || []).forEach(c => {
    const r = CHAMP_TIER_RANK[c.tier] != null ? CHAMP_TIER_RANK[c.tier] : 5;
    (c.hex || []).forEach(h => {
      const k = String(h.unit || "").toLowerCase().replace(/[^a-z0-9]/g, "");
      if (k && (m[k] == null || r < m[k])) m[k] = r;
    });
  });
  return m;
}
function champTier19(name, map) {
  const r = (map || {})[String(name || "").toLowerCase().replace(/[^a-z0-9]/g, "")];
  return r == null || r >= 5 ? null : CHAMP_TIER_LETTER[r];
}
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
    <h1>Set ${LIVE_SET_NUM} champions — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${d19Champs().length} champions · tap a champion for the full detail sheet</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set ${LIVE_SET_NUM} catalog as LIVE. Only comps and patches differ between environments.</p>` : ""}
    <input class="search" id="cq" type="search" placeholder="Search champions…" value="${esc(champ19UI.q)}" autocomplete="off">
    <div class="comp-controls">
      <select class="dd-select" id="sortSel" aria-label="Sort champions">
        <option value="tier"${champ19UI.sort === "tier" ? " selected" : ""}>Tier (S → C)</option>
        <option value="costAsc"${champ19UI.sort === "costAsc" ? " selected" : ""}>Cost: low → high</option>
        <option value="costDesc"${champ19UI.sort === "costDesc" ? " selected" : ""}>Cost: high → low</option>
        <option value="name"${champ19UI.sort === "name" ? " selected" : ""}>Name (A–Z)</option>
      </select>
      <select class="dd-select" id="costSel" aria-label="Filter by cost">${costs.map(c => `<option value="${c}"${champ19UI.cost === c ? " selected" : ""}>${c === "all" ? "All costs" : c + "-cost"}</option>`).join("")}</select>
      <select class="dd-select" id="traitSel" aria-label="Filter by trait"><option value="all">All traits</option>${traits.map(t => `<option ${champ19UI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(traitDisplayName(t))}</option>`).join("")}</select>
    </div>
    <div id="champList"></div>
    <p class="muted small" style="margin-top:10px">A champion's tier is the highest tier of the comps it appears in (core board). Sort by tier, cost or name.</p>
  </section>`;
  view.querySelector("#cq").addEventListener("input", e => { champ19UI.q = e.target.value; renderChamp19List(view); });
  view.querySelector("#sortSel").addEventListener("change", e => { champ19UI.sort = e.target.value; renderChamp19List(view); });
  view.querySelector("#costSel").addEventListener("change", e => { champ19UI.cost = e.target.value; renderChamps19(root); });
  view.querySelector("#traitSel").addEventListener("change", e => { champ19UI.trait = e.target.value; renderChamp19List(view); });
  renderChamp19List(view);
}
function renderChamp19List(scope) {
  const q = champ19UI.q.trim().toLowerCase();
  let list = d19Champs().slice();
  if (q) list = list.filter(c => c.name.toLowerCase().includes(q) || (c.traits || []).some(t => t.toLowerCase().includes(q) || traitDisplayName(t).toLowerCase().includes(q)));
  if (champ19UI.cost !== "all") list = list.filter(c => String(c.cost) === champ19UI.cost);
  if (champ19UI.trait !== "all") list = list.filter(c => (c.traits || []).includes(champ19UI.trait));
  const el = (scope || document).querySelector("#champList");
  if (!list.length) { el.innerHTML = `<div class="empty">No champions match that filter.</div>`; return; }
  const tmap = champTierMap19();
  const rankOf = c => { const r = tmap[String(c.name || "").toLowerCase().replace(/[^a-z0-9]/g, "")]; return r == null ? 5 : r; };
  const byName = (a, b) => a.name.localeCompare(b.name);
  const unitHtml = c => {
    const tier = champTier19(c.name, tmap);
    return `
      <button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">
        ${faceHtml(champIcon19(c.name), c.name)}
        <span class="nm">${esc(c.name)}</span>
        <span class="sub2">${c.cost} cost${tier ? " · " + tier + "-tier" : ""} · ${esc((c.traits || []).map(traitDisplayName).join(" · "))}</span>
      </button>`;
  };
  const gridHtml = group => `<div class="grid">${group.map(unitHtml).join("")}</div>`;
  if (champ19UI.sort === "tier") {
    list.sort((a, b) => rankOf(a) - rankOf(b) || byName(a, b));
    el.innerHTML = [0, 1, 2, 3, 4, 5].map(r => {
      const group = list.filter(c => rankOf(c) === r);
      if (!group.length) return "";
      const head = r < 5
        ? `<div class="tier-head">${tierPill(CHAMP_TIER_LETTER[r])}<span class="bar"></span><span class="muted small">${group.length}</span></div>`
        : `<div class="tier-head"><b>Not in a listed comp</b><span class="bar"></span><span class="muted small">${group.length}</span></div>`;
      return head + gridHtml(group);
    }).join("");
    return;
  }
  if (champ19UI.sort === "name") {
    list.sort(byName);
    el.innerHTML = gridHtml(list);
    return;
  }
  const costs = champ19UI.sort === "costDesc" ? [7, 5, 4, 3, 2, 1] : [1, 2, 3, 4, 5, 7];
  el.innerHTML = costs.map(cost => {
    const group = list.filter(c => c.cost === cost).sort(byName);
    if (!group.length) return "";
    return `<div class="cost-head"><b class="c${cost}">${cost}-cost</b><span class="bar"></span><span class="muted small">${group.length}</span></div>` + gridHtml(group);
  }).join("");
}
function openChamp19Sheet(name, returnTo) {
  const c = D19.championDetails && D19.championDetails[name];
  if (!c) return;
  /* Unlock condition (full text, never truncated) for the locked
     champions — shown in the sheet as well as on the Unlocks page. */
  const _unlock = (typeof GUIDES !== "undefined" && GUIDES && GUIDES.unlocks || []).find(u => u.name === name);
  const _unlockHtml = _unlock ? `
    <h2>Unlock</h2>
    <p class="kv">🔓 ${esc(_unlock.condition)} ${_unlock.level ? "Level " + _unlock.level + " required." : "No level requirement."}</p>` : "";
  openSheet(`
    <div class="detail-head ${COST[c.cost] || "c1"}">${faceHtml(champIcon19(c.name), c.name)}
      <div><h2 style="margin:0">${esc(c.name)}</h2>
      <div class="tag-row">${costPill(c.cost)}<span class="pill gold">LIVE · ${esc(livePatchLabel())}</span></div></div>
    </div>
    <h2>Traits</h2>
    <div class="tag-row">${(c.traits || []).map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml((D19.traitIcons || {})[t], traitDisplayName(t))}${esc(traitDisplayName(t))}</button>`).join("") || `<span class="muted">—</span>`}</div>
    <h2>Ability — ${esc(c.abilityName || "")}</h2>
    <p class="kv">${esc(c.abilityDescription || "No ability text in the data.")}</p>${_unlockHtml}
    <h2>Suggested items</h2>
    <div class="tag-row">${(c.items || []).map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</button>`).join("") || `<span class="muted">—</span>`}</div>
    <p class="muted small" style="margin-top:10px">Set ${LIVE_SET_NUM} · ${envLabel()}.</p>
    <div style="margin-top:14px">${favStarBtn("champs", c.name, "Save champion")}</div>`, returnTo);
}

/* ---------- SHEETS (bottom sheets on phones, centred modal on PC) ----------
   Sheets stack: opening a detail sheet from inside another sheet (a
   champion tapped in a trait sheet) pushes the current sheet and opens
   the new one on top with a ← Back button — the sheet underneath stays
   open, and ✕ / outside tap / Escape / mobile back pop one level at a
   time. Only when the stack empties does the page underneath return. */
let _sheetStack = [];
let _sheetCurrent = null;
function openSheet(html, returnTo) {
  /* A sheet replaces any hover pop-up: the pop-up sits above the sheet
     layer (z-index 90 vs 60), so it must go or it floats over the sheet. */
  hideChampPopup();
  if (_sheetCurrent) {
    _sheetStack.push(_sheetCurrent);
    html = `<button type="button" class="sheet-back" data-sheet-back>← Back</button>` + html;
  }
  _sheetCurrent = { html, returnTo };
  renderSheet(html);
}
function renderSheet(html) {
  const root = $("#sheetRoot");
  root.innerHTML = `<div class="sheet-wrap" id="sheetWrap"><div class="sheet"><div class="grab"></div>
    <button class="close" id="sheetClose" aria-label="Close">✕</button>${html}</div></div>`;
  $("#sheetClose").addEventListener("click", closeSheet);
  $("#sheetWrap").addEventListener("click", e => { if (e.target.id === "sheetWrap") closeSheet(); });
  const back = $("#sheetRoot [data-sheet-back]");
  if (back) back.addEventListener("click", closeSheet);
}
function closeSheet() {
  const root = $("#sheetRoot");
  if (_sheetStack.length) {
    _sheetCurrent = _sheetStack.pop();
    renderSheet(_sheetCurrent.html);
    return;
  }
  const rt = _sheetCurrent && _sheetCurrent.returnTo;
  _sheetCurrent = null;
  root.innerHTML = "";
  if (rt && location.hash !== rt) history.replaceState(null, "", rt);
}
function clearSheets() {
  _sheetStack = [];
  _sheetCurrent = null;
  const sr = $("#sheetRoot");
  if (sr) sr.innerHTML = "";
}
document.addEventListener("keydown", e => { if (e.key === "Escape" && _sheetCurrent) closeSheet(); });
/* --- Set 19 detail sheets --- */
function openItem19Sheet(name, returnTo) {
  const it = (D19.items || []).find(x => x.name === name);
  if (!it) return;
  const icon = itemIcon19(name);
  /* Only items in the current set's catalog are shown — stale "Builds
     into"/"Built from" refs from older sets are dropped here (and scrubbed
     at build time in build.sh), so a pop-up never lists an item that
     doesn't exist in Set 19. */
  const into = knownItems19(it.into), combine = knownItems19(it.combine);
  const cat = itemCategory19(it);
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, it.name)}
      <div><h2 style="margin:0">${esc(it.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${esc(livePatchLabel())}</span>${cat ? `<span class="pill">${esc(ITEM_CAT_LABEL[cat])}</span>` : ""}${it.radiant ? `<span class="pill">Radiant</span>` : ""}${it.artifact ? `<span class="pill">Artifact</span>` : ""}</div></div>
    </div>
    ${(it.bonus || []).map(b => `<p class="kv">${esc(b)}</p>`).join("")}
    <h2>Built from</h2>
    <div class="tag-row">${combine.length ? combine.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("") : name.endsWith(" Emblem") ? `<span class="muted">Not craftable.</span>` : `<span class="muted">Base component — not crafted.</span>`}</div>
    <h2>Builds into</h2>
    <div class="tag-row">${into.length ? into.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("") : `<span class="muted">—</span>`}</div>
    <div style="margin-top:14px">${favStarBtn("items", it.name, "Save item")}</div>`, returnTo);
}
function openAug19Sheet(name, returnTo) {
  const a = (D19.augments || []).find(x => x.name === name);
  if (!a) return;
  openSheet(`
    <div class="detail-head">${augThumbHtml(a.name)}
      <div><h2 style="margin:0">${esc(a.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${esc(livePatchLabel())}</span><span class="pill">${esc(a.tier || "")}</span></div></div>
    </div>
    <p class="kv">${esc(a.bonus || "")}</p>
    <div style="margin-top:14px">${favStarBtn("augments", a.name, "Save augment")}</div>`, returnTo);
}
function openTrait19Sheet(name, returnTo) {
  name = resolveTraitName(name);
  const holders = d19Champs().filter(c => (c.traits || []).includes(name)).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  if (!holders.length && !d19Traits().includes(name)) return;
  const displayName = traitDisplayName(name);
  const isCollab = name === "Collab";
  /* Collab lands on a different set of champions each game. Sona is the
     fixed holder in the catalog; showing the catalog's rotating snapshot
     as permanent holders would be wrong. */
  const rosterHolders = isCollab ? holders.filter(c => c.name === "Sona") : holders;
  const meta = isCollab
    ? `Rotating trait · Set ${LIVE_SET_NUM} · LIVE`
    : `${holders.length} champion${holders.length === 1 ? "" : "s"} · Set ${LIVE_SET_NUM} · LIVE`;
  openSheet(`
    <div class="detail-head">${thumbHtml((D19.traitIcons || {})[name], displayName)}
      <div><h2 style="margin:0">${esc(displayName)}</h2><p class="meta">${esc(meta)}</p></div>
    </div>
    ${traitDetailsHtml(name)}
    <h2>${isCollab ? "Always Collab" : "Champions"}</h2>
    <div class="roster">${rosterHolders.map(c => `<button type="button" class="face-btn roster-face" data-pop="champ:${esc(c.name)}" title="${esc(c.name)}" aria-label="${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")}<span class="roster-name">${esc(c.name)}</span></button>`).join("")}</div>
    ${isCollab ? `<p class="muted small trait-note">Sona is the only champion who always has Collab. The other 5–6 come from that game's preset group above.</p>` : ""}
    <p class="muted small" style="margin-top:10px">Set ${LIVE_SET_NUM} · patch ${esc(livePatchLabel())}.</p>`, returnTo);
}

/* ---------- same-page detail pop-ups (champion / trait / item / augment)
   NOTHING for these four types navigates: every tappable one, everywhere
   on the site, is a real <button data-pop="kind:name"> and this one
   delegated handler opens the matching detail sheet over the current page
   — hash unchanged, scroll position kept, closed by ✕ / outside tap /
   Escape / the mobile back button. Comp detail pages stay pages; only the
   champions, traits, items and augments inside them (and everywhere else)
   open pop-ups. Set 19 emblems ARE items in the catalog, so they open
   their item sheet; an emblem name with no catalog entry (e.g.
   "Boy Band Emblem") still opens its trait's sheet instead of a dead tap. */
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
    if ((D19.items || []).some(x => x.name === name)) openItem19Sheet(name, location.hash);
    else if (name.endsWith(" Emblem")) openTrait19Sheet(name.slice(0, -" Emblem".length), location.hash);
  }
});

/* ---------- ITEMS / AUGMENTS / TRAITS — SET 19 LIVE ---------- */
const item19UI = { tab: "items", q: "", cat: "all", augTier: "all", augSort: "tierDesc" };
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
   Current catalog: 8 components, 36 completed, 26 spatula, 33 artifacts,
   0 radiant, 0 support — all 103 items classified, none unclassified.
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
    <h1>Set ${LIVE_SET_NUM} items, augments &amp; traits — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap any row for details</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set ${LIVE_SET_NUM} catalog as LIVE. Only comps and patches differ between environments.</p>` : ""}
    <div class="chips">
      <a class="chip on" href="#/items">Set ${LIVE_SET_NUM} ${env === "pbe" ? "PBE" : "LIVE"}</a>
    </div>
    <div class="chips" id="itemTabs">
      ${[["items", "Items"], ["augments", "Augments"], ["traits", "Traits"]].map(([k, l]) => `<button class="chip ${item19UI.tab === k ? "on teal-on" : ""}" data-tab="${k}">${l}</button>`).join("")}
    </div>
    ${item19UI.tab === "items" ? `<select class="dd-select" id="itemCatSel" aria-label="Filter by category" style="margin-bottom:10px">${(() => { const counts = itemCatCounts(); return ITEM_CATS.filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<option value="${k}"${item19UI.cat === k ? " selected" : ""}>${esc(l)} · ${counts[k] || 0}</option>`).join(""); })()}</select>` : ""}
    ${item19UI.tab === "augments" ? `<select class="dd-select" id="augTierSel" aria-label="Filter by tier" style="margin-bottom:10px">${(() => { const counts = { all: (D19.augments || []).length, Silver: 0, Gold: 0, Prismatic: 0 }; (D19.augments || []).forEach(a => { if (counts[a.tier] != null) counts[a.tier]++; }); return [["all", "All"], ["Silver", "Silver"], ["Gold", "Gold"], ["Prismatic", "Prismatic"]].filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<option value="${k}"${item19UI.augTier === k ? " selected" : ""}>${esc(l)} · ${counts[k] || 0}</option>`).join(""); })()}</select>` : ""}
    ${item19UI.tab === "augments" ? `<select class="dd-select" id="augSortSel" aria-label="Sort augments" style="margin-bottom:10px">${[["tierDesc", "Tier (Prismatic → Silver)"], ["tierAsc", "Tier (Silver → Prismatic)"], ["name", "Name (A–Z)"]].map(([k, l]) => `<option value="${k}"${item19UI.augSort === k ? " selected" : ""}>${esc(l)}</option>`).join("")}</select>` : ""}
    <input class="search" id="iq" type="search" placeholder="Search…" value="${esc(item19UI.q)}" autocomplete="off">
    <div id="itemList"></div>
  </section>`;
  $$("#itemTabs .chip", view).forEach(b => b.addEventListener("click", () => { item19UI.tab = b.dataset.tab; renderItems19(root); }));
  const catSel = view.querySelector("#itemCatSel");
  if (catSel) catSel.addEventListener("change", e => { item19UI.cat = e.target.value; renderItems19(root); });
  const tierSel = view.querySelector("#augTierSel");
  if (tierSel) tierSel.addEventListener("change", e => { item19UI.augTier = e.target.value; renderItems19(root); });
  const augSortSel = view.querySelector("#augSortSel");
  if (augSortSel) augSortSel.addEventListener("change", e => { item19UI.augSort = e.target.value; renderItem19List(view); });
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
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml(itemIcon19(i.name), i.name)}<span class="body"><b>${esc(i.name)}</b><span>${esc((i.bonus || [])[0] || "")}${(i.into || []).length ? " · builds into " + i.into.length : ""}</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No items match.</div>`}</div>`;
  } else if (item19UI.tab === "augments") {
    /* Tier sort (5 Dec 2026): augments carry a real Silver/Gold/Prismatic
       tier in the catalog, so they sort top-tier-down (Prismatic first) by
       default, with a reverse option and Name. This is NOT a quality
       (S/A/B/C) rating — the catalog carries no quality rating for
       augments (`tierlist` is an undocumented 1–4 number that does not
       behave like a quality scale, e.g. Band of Thieves II is 4 while
       II++ is 2), so no S/A/B grades are invented. */
    const AUG_TIER_RANK = { Prismatic: 0, Gold: 1, Silver: 2 };
    const augTierRank = a => AUG_TIER_RANK[a.tier] != null ? AUG_TIER_RANK[a.tier] : 3;
    let list = (D19.augments || []).slice();
    if (item19UI.augSort === "tierAsc") list.sort((a, b) => augTierRank(b) - augTierRank(a) || a.name.localeCompare(b.name));
    else if (item19UI.augSort === "name") list.sort((a, b) => a.name.localeCompare(b.name));
    else list.sort((a, b) => augTierRank(a) - augTierRank(b) || a.name.localeCompare(b.name));
    if (item19UI.augTier && item19UI.augTier !== "all") list = list.filter(a => a.tier === item19UI.augTier);
    if (q) list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc((a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No augments match.</div>`}</div>`;
  } else {
    let list = d19Traits();
    if (q) list = list.filter(t => t.toLowerCase().includes(q) || traitDisplayName(t).toLowerCase().includes(q) || traitBreakpointSummary(t).toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(t => {
      const summary = traitBreakpointSummary(t);
      const count = t === "Collab" ? "40 rotating groups" : `${d19TraitCount(t)} champion${d19TraitCount(t) === 1 ? "" : "s"}`;
      const sub = summary ? `Tiers ${summary} · ${count}` : count;
      return `<button type="button" class="row" data-pop="trait:${esc(t)}">${thumbHtml((D19.traitIcons || {})[t], traitDisplayName(t))}<span class="body"><b>${esc(traitDisplayName(t))}</b><span class="trait-list-tiers">${esc(sub)}</span></span><span class="chev">›</span></button>`;
    }).join("") : `<div class="empty">No traits match.</div>`}</div>`;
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
const compUI = { q: "", tier: "all", favOnly: false, sort: "tier" };
let compSearchOpen = false; // the Search drop-down panel (open = search field visible)
/* "Updated HH:MM · n games" line for the Comps page. The time is the
   comps file's last real change (fetch_comps.py keeps the previous file
   when nothing changed, so the stamp means "last real change", not "last
   fetch"). gamesTotal is the sum of the real game counts behind the
   comps that carry one — guide-only comps contribute no games. */
function fmtNum(n) { return Number(n || 0).toLocaleString("en-GB"); }
function compsUpdatedLine() {
  if (!COMPS || !COMPS.updatedAt) return "";
  let t = "";
  try { t = new Date(COMPS.updatedAt).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" }); } catch (e) {}
  const g = COMPS.gamesTotal ? " · " + fmtNum(COMPS.gamesTotal) + " games" : "";
  return "Updated " + t + g;
}
function trendHtml(c) {
  if (!hasRealStats(c)) return `<span class="muted">trend — stats forming</span>`;
  if (c.trend == null || trendDataForming()) return `<span class="muted">trend — forming</span>`;
  const d = Number(c.trend);
  if (Math.abs(d) < 0.005) return `<span class="muted">trend — steady</span>`;
  /* Trend is avg-placement change vs the last data update: negative is
     better (placing higher), so a down arrow is good here. */
  return d < 0
    ? `<span style="color:var(--teal)">▼ ${Math.abs(d).toFixed(2)} better</span>`
    : `<span style="color:#f472b6">▲ ${d.toFixed(2)} worse</span>`;
}
function gamesHtml(c) {
  return hasRealStats(c) ? fmtNum(c.games) + " games" : "stats forming";
}
/* Contestedness, honestly: the feeds carry no lobby count, so the band is
   derived from pick rate and labelled as such — never presented as a
   measured "players per lobby" number. */
function contestedBand(c) {
  if (!hasRealStats(c)) return "Not known yet";
  const p = Number(c.pickRate || 0);
  if (p >= 5) return "Very contested";
  if (p >= 2) return "Contested";
  if (p >= 0.8) return "Somewhat contested";
  return "Quiet";
}
function trendText(c) {
  if (!hasRealStats(c) || c.trend == null || trendDataForming()) return "forming";
  const d = Number(c.trend);
  if (Math.abs(d) < 0.005) return "— steady";
  return (d < 0 ? "▼ " : "▲ ") + Math.abs(d).toFixed(2);
}
/* Pivot options, derived from the data — never invented: other comps in
   the same environment that share this comp's carry, or share 4+ core
   units, so switching to them keeps most of the board. Sorted by shared
   units, then by avg place. */
function pivotOptions(c) {
  const others = compsForEnv().filter(o => o.id !== c.id);
  const mine = new Set(c.coreUnits || []);
  const scored = others.map(o => {
    const shared = (o.coreUnits || []).filter(u => mine.has(u)).length;
    return { o, shared, sameCarry: o.carryName && c.carryName && o.carryName === c.carryName };
  }).filter(x => x.sameCarry || x.shared >= 4)
    .sort((a, b) => (b.shared - a.shared) || ((a.o.avgPlacement ?? 99) - (b.o.avgPlacement ?? 99)))
    .slice(0, 3);
  if (!scored.length) return "";
  return `<h2>Pivot options — if this comp is taken</h2>
    <p class="muted small" style="margin-bottom:8px">Comps that share this carry or most of this board, so the switch costs the fewest units:</p>
    ${scored.map(({ o, shared, sameCarry }) => `<a class="row" href="#/comp/${encodeURIComponent(o.id)}">${faceHtml(champIcon19(o.carryName || (o.coreUnits || [])[0]), o.title)}<span class="body"><b>${esc(o.title)}</b><span>${esc(o.tier)}-tier · ${hasRealStats(o) ? "avg " + esc(String(o.avgPlacement)) : "stats forming"} · ${sameCarry ? "same carry (" + esc(o.carryName) + ")" : shared + " shared units"}</span></span><span class="chev">›</span></a>`).join("")}`;
}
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
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${list.length} comps${compsUpdatedLine() ? " · " + esc(compsUpdatedLine()) : ""}</p>
    ${envToggleHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE comps carry PBE stats — the boards are the same as LIVE.</p>` : ""}
    <p class="muted small" style="margin-bottom:10px">Avg Place, Win %, Top 4 % and Pick Rate are ranked-game stats where shown; Games is the number of games behind that comp. Guide-only comps show "stats forming" until ranked games back them. Trend is avg-place change vs the last update. No rank split (Diamond+/Platinum+) or day window (3/7/14 days) filter is shown.</p>
    <div class="comp-controls">
      <button type="button" class="dd-btn" id="compSearchBtn" aria-expanded="${compSearchOpen}"><span class="dd-label" id="compSearchLabel">🔍 ${compUI.q ? "“" + esc(compUI.q) + "”" : "Search"}</span><span class="dd-chev">▾</span></button>
      <select class="dd-select" id="compSortSel" aria-label="Sort comps">
        ${[["tier", "Tier (S → C)"], ["avg", "Avg place"], ["win", "Win %"], ["top4", "Top 4 %"], ["pick", "Pick rate"], ["games", "Games"]].map(([k, l]) => `<option value="${k}"${compUI.sort === k ? " selected" : ""}>${l}</option>`).join("")}
      </select>
      <select class="dd-select" id="compTierSel" aria-label="Filter by tier">
        <option value="all"${compUI.tier === "all" ? " selected" : ""}>All tiers</option>
        ${tiers.map(t => `<option value="${t}"${compUI.tier === t ? " selected" : ""}>${t}-tier</option>`).join("")}
      </select>
    </div>
    <div class="search-panel" id="compSearchPanel" ${compSearchOpen ? "" : "hidden"}>
      <input class="search" id="compq" type="search" placeholder="Search comps, units or traits…" value="${esc(compUI.q)}" autocomplete="off">
      <button type="button" class="btn ghost" id="compClearSearch" ${compUI.q ? "" : "hidden"}>✕ Clear</button>
    </div>
    <button type="button" class="fav-toggle ${compUI.favOnly ? "on" : ""}" id="compFavToggle" aria-pressed="${compUI.favOnly}">★ Favourites only</button>
    <div id="compList"></div>
    <p class="muted small" style="margin-top:10px">Tiers: S ≤ 4.15 avg · A ≤ 4.42 · B ≤ 4.68 · else C. Tap a comp for the hex board, level guide and items.</p>
  </section>`;
  const searchBtn = view.querySelector("#compSearchBtn");
  if (searchBtn) searchBtn.addEventListener("click", () => {
    compSearchOpen = !compSearchOpen;
    renderComps(root);
    if (compSearchOpen) { const q = view.querySelector("#compq"); if (q) q.focus(); }
  });
  const searchInput = view.querySelector("#compq");
  if (searchInput) {
    searchInput.addEventListener("input", e => {
      compUI.q = e.target.value;
      const lbl = view.querySelector("#compSearchLabel");
      if (lbl) lbl.textContent = compUI.q ? "🔍 “" + compUI.q + "”" : "🔍 Search";
      const clr = view.querySelector("#compClearSearch");
      if (clr) clr.hidden = !compUI.q;
      renderCompList(view);
    });
    searchInput.addEventListener("keydown", e => {
      if (e.key === "Escape") { compSearchOpen = false; renderComps(root); }
    });
  }
  const clearBtn = view.querySelector("#compClearSearch");
  if (clearBtn) clearBtn.addEventListener("click", () => {
    compUI.q = ""; renderComps(root);
    const q = view.querySelector("#compq"); if (q) q.focus();
  });
  const sortSel = view.querySelector("#compSortSel");
  if (sortSel) sortSel.addEventListener("change", e => { compUI.sort = e.target.value; renderComps(root); });
  const tierSel = view.querySelector("#compTierSel");
  if (tierSel) tierSel.addEventListener("change", e => { compUI.tier = e.target.value; renderComps(root); });
  const favToggle = view.querySelector("#compFavToggle");
  if (favToggle) favToggle.addEventListener("click", () => { compUI.favOnly = !compUI.favOnly; renderComps(root); });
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
  const cardHtml = c => `
      <a class="comp-card" href="#/comp/${encodeURIComponent(c.id)}">
        <div class="comp-top"><b>${esc(c.title)}</b>${tierPill(c.tier)}</div>
        <div class="comp-meta">${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}${hasRealStats(c) ? ` · avg ${esc(String(c.avgPlacement))} · top 4 ${esc(String(c.top4Rate))}% · win ${esc(String(c.winRate))}% · pick ${esc(String(c.pickRate))}%` : " · stats forming"}</div>
        <div class="comp-meta">${esc(gamesHtml(c))} · ${trendHtml(c)}</div>
        <div class="comp-traits">${(c.traits || []).slice(0, 4).map(t => { const name = t.replace(/^\d+\s+/, ""); const count = (t.match(/^\d+\s+/) || [""])[0]; return `<span class="pill">${esc(count + traitDisplayName(name))}</span>`; }).join("")}</div>
        <div class="roster">${(c.hex || []).slice(0, 9).map(h => faceHtml(champIcon19(h.unit), h.unit, COST[D19.championCosts && D19.championCosts[h.unit] || h.cost] || "c1", h.items)).join("")}</div>
        <div class="comp-src">${isFav("comps", c.id) ? "★ Saved" : ""}</div>
      </a>`;
  if (compUI.sort !== "tier") {
    const key = { avg: c => c.avgPlacement ?? 99, win: c => -(c.winRate ?? -1), top4: c => -(c.top4Rate ?? -1), pick: c => -(c.pickRate ?? -1), games: c => -(c.games || 0) }[compUI.sort] || (c => c.avgPlacement ?? 99);
    list = list.slice().sort((a, b) => key(a) - key(b));
    el.innerHTML = `<div class="comp-grid">${list.map(cardHtml).join("")}</div>`;
    return;
  }
  el.innerHTML = ["S", "A", "B", "C", "X"].map(tier => {
    const group = list.filter(c => c.tier === tier);
    if (!group.length) return "";
    return `<div class="tier-head">${tierPill(tier)}<span class="bar"></span><span class="muted small">${group.length}</span></div>
    <div class="comp-grid">${group.map(cardHtml).join("")}</div>`;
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
    <p class="comp-actions"><a href="#/comps">← All comps</a>${c.teamPlannerCode ? ` <button class="btn teal-o" data-copycode="${esc(c.id)}">⧉ Code</button>` : ""} <button class="btn ${favd ? "gold" : "ghost"}" data-fav="comps:${esc(c.id)}">${favd ? "★ Saved" : "☆ Save comp"}</button></p>
    <h1>${esc(c.title)}</h1>
    <p class="sub">${esc(c.metaTitle || "")}</p>
    <div class="tag-row">${tierPill(c.tier)}<span class="pill ${c.env === "pbe" ? "teal" : "gold"}">${esc(c.env === "pbe" ? "PBE · " + pbePatchLabel() : "LIVE · " + livePatchLabel())}</span><span class="pill">${esc(c.playstyle || "")}</span>${c.difficulty ? `<span class="pill">${esc(c.difficulty)}</span>` : ""}</div>
    ${hasRealStats(c) ? statStrip([["AVG", String(c.avgPlacement), ""], ["TOP 4", String(c.top4Rate) + "%", "gold"], ["WIN", String(c.winRate) + "%", "purple"], ["PICK", String(c.pickRate) + "%", ""], ["GAMES", fmtNum(c.games), ""], ["TREND", trendText(c), ""]])
      : `<div class="notice">Stats forming — no ranked games back this guide yet, so no average, top-4, win or pick rate is shown.</div>`}
    <p class="muted small" style="margin-bottom:10px">${compsUpdatedLine() ? esc(compsUpdatedLine()) + " · " : ""}${hasRealStats(c) ? "Trend is avg-place change vs the last update (▼ better). Games is the number of games behind this comp." : "Stats will appear here once ranked games back this comp."}</p>
    <p class="muted small" style="margin-bottom:10px">Contested: <b>${esc(contestedBand(c))}</b>${hasRealStats(c) ? " (from pick rate " + esc(String(c.pickRate)) + "%)" : ""} · Difficulty: <b>${esc(c.difficulty || "Not stated")}</b></p>
    <div class="comp-layout">
      <div>
        <h2>Hex board — frontline top, backline bottom</h2>
        ${hexBoardHtml(c)}
        <h2>Traits</h2>
        <div class="tag-row">${(c.traits || []).map(t => {
          const name = t.replace(/^\d+\s+/, "");
          const count = (t.match(/^\d+\s+/) || [""])[0];
          return `<button type="button" class="item-chip" data-pop="trait:${esc(name)}">${thumbHtml(traitIcon19(name), traitDisplayName(name))}${esc(count + traitDisplayName(name))}</button>`;
        }).join("") || `<span class="muted">—</span>`}</div>
        ${carries.length ? `<h2>Carry</h2>${carries.map(unitRowHtml).join("")}` : ""}
        ${collapsibleHtml("Units & items", (c.hex || []).length + " units", (c.hex || []).map(unitRowHtml).join(""))}
      </div>
      <div>
        ${collapsibleHtml("Level guide & transitions", (c.levelGuide || []).length + " stages", stageHtml || `<p class="muted">No level guide for this comp yet.</p>`)}
        <h2>Early board</h2>
        <div class="roster">${(c.early || []).map(u => faceHtml(champIcon19(u.unit), u.unit, COST[(D19.championCosts && D19.championCosts[u.unit]) || 3] || "c1", u.items)).join("") || `<span class="muted">—</span>`}</div>
        ${(c.early || []).some(u => (u.items || []).length) ? `<p class="muted small" style="margin-top:6px">${(c.early || []).filter(u => (u.items || []).length).map(u => esc(u.unit) + ": " + esc(u.items.join(", "))).join(" · ")}</p>` : ""}
        ${c.levelUps && c.levelUps.length ? `<h2>Level-up units</h2><div class="roster">${c.levelUps.map(u => faceHtml(champIcon19(u), u, COST[(D19.championCosts && D19.championCosts[u]) || 3] || "c1")).join("")}</div>` : ""}
        ${(c.augments || []).length ? collapsibleHtml("Augments", c.augments.length + " augments", `<div class="tag-row">${c.augments.map(n => `<button type="button" class="item-chip" data-pop="aug:${esc(n)}">${augThumbHtml(n)}${esc(n)}</button>`).join("")}</div>`) : ""}
        ${(c.carousel || []).length ? collapsibleHtml("Carousel priority", c.carousel.length + " items", `<div class="tag-row">${c.carousel.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>`) : ""}
        ${(c.tips || []).length ? collapsibleHtml("Tips", c.tips.length + " tips", `<ul class="tips">${c.tips.map(t => `<li><b>${esc(t.stage)}:</b> ${esc(t.tip)}</li>`).join("")}</ul>`) : ""}
        ${pivotOptions(c)}
        <div class="card share-card">
          <h3 style="margin-bottom:6px">Share this comp</h3>
          <p class="meta" style="margin-bottom:10px">Copy the Team Planner code to paste in TFT, or copy the link to this comp page.</p>
          ${c.teamPlannerCode ? `<button class="btn gold block" data-copycode="${esc(c.id)}" style="margin-bottom:8px">⧉ Copy Team Planner code (${esc(String(c.teamPlannerUnits || (c.hex || []).length))} units${(c.teamPlannerSkipped || []).length ? " · skips " + esc(c.teamPlannerSkipped.join(", ")) : ""})</button>` : ""}
          <button class="btn teal-o block" data-sharelink="${esc(c.id)}">🔗 Copy share link</button>
          <p class="muted small" style="margin-top:8px; overflow-wrap:anywhere">https://js-tft.co.uk/#/comp/${esc(c.id)}</p>
        </div>
        <div style="margin-top:14px">${favStarBtn("comps", c.id, "Save comp")}</div>
        <p class="muted small" style="margin-top:12px">Set ${LIVE_SET_NUM} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}<br>Made By JS96 + MK</p>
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
function riotPatchUrlFor(key) {
  const slug = String(key || "").toLowerCase().replace(/\./g, "-");
  return `https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-${slug}/`;
}
function patchNotesHtml(key, label, fallbackUrl) {
  if (!key) return `<p class="muted small">Patch details are not available yet — check back after the next data refresh.</p>`;
  const p = PATCH_NOTES && PATCH_NOTES.patches && PATCH_NOTES.patches[key];
  const url = fallbackUrl || riotPatchUrlFor(key);
  if (!p || p.status !== "published") {
    return `<p class="muted small">Full notes for ${esc(label)} aren't published yet — read them on Riot's site when they land: <a href="${esc(url)}" target="_blank" rel="noopener">Riot — TFT patch ${esc(label)}</a>.</p>`;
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
    <p class="muted small pn-src">Published ${esc(p.published || "")}</p>
    ${p.intro ? `<div class="pn-intro">${p.intro}</div>` : ""}
    ${sections}
  </details>`;
}
function renderPatches() {
  const isPbe = env === "pbe";
  const pbeKey = String(PBE_PATCH || (NEXT_PATCH_KEY + "-pbe")).toLowerCase();
  const champCount = d19Champs().length;
  const extraPublished = Object.keys((PATCH_NOTES && PATCH_NOTES.patches) || {})
    .filter(k => k !== LIVE_PATCH && k !== NEXT_PATCH_KEY && k !== pbeKey &&
      PATCH_NOTES.patches[k] && PATCH_NOTES.patches[k].status === "published")
    .sort().reverse();
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Patches — ${isPbe ? "PBE" : "LIVE"}</h1>
    <p class="sub">Live and upcoming patch status for ${esc(LIVE_SET_LABEL)} — full official notes inline, updated automatically</p>
    ${envToggleHtml()}
    <div class="meta-grid">
      <div class="card ${isPbe ? "" : "gold-border"}">
        <div class="tag-row"><span class="pill gold">LIVE · ${esc(livePatchLabel())}</span>${LIVE_LAUNCH ? `<span class="pill">Published ${esc(LIVE_LAUNCH)}</span>` : ""}</div>
        <p class="meta" style="margin-top:8px">${esc(LIVE_SET_LABEL)} is live — ${champCount} champions in the current set catalog. Older sets are automatically removed.</p>
        ${patchNotesHtml(LIVE_PATCH, LIVE_PATCH, riotPatchUrlFor(LIVE_PATCH))}
      </div>
      <div class="card teal-border">
        <div class="tag-row"><span class="pill teal">NEXT · ${esc(NEXT_PATCH_KEY || "to be confirmed")}</span><span class="pill">Upcoming ${esc(NEXT_PATCH_LABEL)}</span></div>
        <p class="meta" style="margin-top:8px">Next scheduled live balance patch for ${esc(LIVE_SET_LABEL)}. Full notes appear here automatically once Riot publishes them.</p>
        ${patchNotesHtml(NEXT_PATCH_KEY, NEXT_PATCH_KEY, riotPatchUrlFor(NEXT_PATCH_KEY))}
      </div>
      <div class="card ${isPbe ? "gold-border" : "teal-border"}">
        <div class="tag-row"><span class="pill teal">PBE · ${esc(pbePatchLabel())}</span><span class="pill">Upcoming ${esc(NEXT_PATCH_LABEL)}</span></div>
        <p class="meta" style="margin-top:8px">Preview patch on the Public Beta Environment for ${esc(LIVE_SET_LABEL)}.</p>
        <p class="meta">PBE comps: <a href="#/comps">Meta comps — PBE</a> (${(COMPS && COMPS.pbe || []).length} comps with PBE stats).</p>
        ${patchNotesHtml(pbeKey, PBE_PATCH, riotPatchUrlFor(pbeKey))}
      </div>
      ${extraPublished.map(k => `<div class="card">
        <div class="tag-row"><span class="pill">${esc(k.toUpperCase())}</span><span class="pill">Set ${LIVE_SET_NUM}</span></div>
        ${patchNotesHtml(k, k.toUpperCase(), riotPatchUrlFor(k))}
      </div>`).join("")}
    </div>
    <div class="notice">Patch alerts (push notifications when a new patch ships) are an Android-only feature in the app. Patch notes and comps here refresh automatically alongside the app.</div>
    <h2 class="teal">What changed — buffs &amp; nerfs with before → after</h2>
    ${patchDiffHtml()}
    <h2 class="teal">What moved — trend since the last update</h2>
    ${moversHtml()}
    <h2 class="teal">PBE vs LIVE — same comp, both environments</h2>
    ${pbeLiveDiffHtml()}
    <p class="muted small">New patches and sets appear here automatically once Riot publishes them — old sets and retired comps are removed automatically.</p>
  </section>`;
}

/* ---------- CONTACT ----------
   The form posts to the site's own server endpoint (/api/contact, see
   server/player_api.py), which stores the message for Jordon to read.
   No email address is assembled or exposed anywhere in served code.
   The Donate button links to Jordon's Buy Me a Coffee page; no amount
   is hardcoded — supporters choose the amount there. */
function renderContact() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Contact us</h1>
    <p class="sub">Questions, feedback, or a comp you want featured — send it straight to Jordon.</p>
    <p><a href="#/about">About this site</a> — what TFT's Helper is and the Riot disclaimer.</p>
    <div class="card contact-card">
      <form id="contactForm" class="contact-form">
        <label>Your name
          <input name="name" type="text" placeholder="Your name" autocomplete="name" maxlength="80" required>
        </label>
        <label>Your message
          <textarea name="message" rows="6" placeholder="Tell us what's on your mind…" maxlength="4000" required></textarea>
        </label>
        <input name="website" type="text" tabindex="-1" autocomplete="off" aria-hidden="true" style="position:absolute;left:-9999px;width:1px;height:1px;opacity:0">
        <button class="btn gold" type="submit" id="contactSend">Send feedback</button>
        <p class="muted small" id="contactStatus">Your message is stored on this site's server for Jordon to read. Please do not include passwords or payment details.</p>
      </form>
      <div class="donate-block">
        <p>Enjoying Tactician's Forge? If you'd like to support Jordon, you can leave a tip — you choose the amount. Donations are voluntary and unlock nothing: everything on the site stays free, and no Riot content is ever for sale.</p>
        <a class="btn gold" href="https://buymeacoffee.com/jsgamingg" target="_blank" rel="noopener">☕ Donate to Jordon — Buy Me a Coffee</a>
      </div>
    </div>
    <div class="notice">TFT's Helper is an unofficial companion, made by Jordon.</div>
  </section>`;
  $("#contactForm").addEventListener("submit", async e => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const name = (fd.get("name") || "").toString().trim();
    const message = (fd.get("message") || "").toString().trim();
    const website = (fd.get("website") || "").toString();
    const status = $("#contactStatus"), btn = $("#contactSend");
    if (!name || !message) return;
    btn.disabled = true; status.textContent = "Sending…";
    try {
      const r = await fetch("/api/contact", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name, message, website })
      });
      const data = await r.json().catch(() => ({}));
      if (!r.ok || !data.ok) throw new Error(data.message || "send failed");
      e.target.reset();
      status.textContent = "Thanks — your message has been sent to Jordon.";
      toast("Message sent — thank you.");
    } catch (err) {
      status.textContent = "Sorry — the message could not be sent just now. Please try again later.";
    } finally { btn.disabled = false; }
  });
}

/* ---------- FAVOURITES / ABOUT ---------- */
function renderFavs() {
  /* Favourites are resolved against the CURRENT set only. Anything saved
     from a removed set simply doesn't resolve and is skipped — the page
     never breaks on stale favourites. */
  const champ19Favs = (favs.champs || []).map(id => { const c = D19.championDetails && D19.championDetails[id]; return c ? { name: c.name, cost: c.cost } : null; }).filter(Boolean);
  const item19Favs = (favs.items || []).map(id => { const it = (D19.items || []).find(i => i.name === id); return it ? { name: it.name } : null; }).filter(Boolean);
  const aug19Favs = (favs.augments || []).map(id => { const a = (D19.augments || []).find(x => x.name === id); return a ? { name: a.name } : null; }).filter(Boolean);
  const compFavs = (favs.comps || []).map(id => compById(id)).filter(Boolean);
  const empty = !champ19Favs.length && !item19Favs.length && !aug19Favs.length && !compFavs.length;
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>My favourites</h1>
    <p class="sub">Sign in with Google to sync all favourites — comps, champions, items and augments — across devices. Signed out, they save on this device only.</p>
    <div id="syncCard"></div>
    ${empty ? `<div class="empty">Nothing saved yet.<br><span class="small">Tap ☆ on any champion, item, augment or comp to save it here.</span></div>` : `
    ${compFavs.length ? `<h2>Comps</h2>${compFavs.map(c => `<a class="row" href="#/comp/${encodeURIComponent(c.id)}">${faceHtml(champIcon19(c.carryName || (c.coreUnits || [])[0]), c.title)}<span class="body"><b>${esc(c.title)}</b><span>${esc(c.tier)}-tier · ${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}</span></span><span class="chev">›</span></a>`).join("")}` : ""}
    ${champ19Favs.length ? `<h2>Set ${LIVE_SET_NUM} champions</h2><div class="grid">${champ19Favs.map(c => `<button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name)}<span class="nm">${esc(c.name)}</span></button>`).join("")}</div>` : ""}
    ${item19Favs.length ? `<h2>Set ${LIVE_SET_NUM} items</h2>${item19Favs.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>Set ${LIVE_SET_NUM}</span></span></button>`).join("")}` : ""}
    ${aug19Favs.length ? `<h2>Set ${LIVE_SET_NUM} augments</h2>${aug19Favs.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>Set ${LIVE_SET_NUM}</span></span></button>`).join("")}` : ""}`}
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
      <p class="meta">Unofficial Teamfight Tactics companion.</p>
      <p class="kv" style="margin-top:10px">TFT's Helper isn't endorsed by Riot Games and doesn't reflect the views or opinions of Riot Games or anyone officially involved in producing or managing Riot Games properties. Riot Games, and all associated properties are trademarks or registered trademarks of Riot Games, Inc. TFT's Helper was created under Riot Games' "Legal Jibber Jabber" policy using assets owned by Riot Games.</p>
      <p class="kv" style="margin-top:10px">Read-only reference companion: zero memory reading, zero game hooks, zero screen scraping, zero input automation.</p>
    </div>
    <h2 class="teal">What's in v2 — and what isn't</h2>
    <div class="card">
      <p class="kv">In: split-screen homepage (Browse + Compositions), Set ${LIVE_SET_NUM} live (patch ${esc(livePatchLabel())}) and PBE (${esc(pbePatchLabel())}), champion/item/augment/trait browsers, meta comps with tiers, hex boards and level guides, full patch notes on-site, patches, favourites, Google sign-in with cloud-synced favourites, and a proper desktop website layout.<br><br>
      Not in v2: the floating live-match overlay (Android-only), push notifications, APK self-updates.</p>
    </div>
    <h2 class="teal">Fast, no ads, works offline</h2>
    <div class="card">
      <p class="kv">No ads, no tracking scripts, self-hosted icons. The site is a PWA: install it from your browser (Add to Home screen / Install) and the current patch's champions, items, comps and guides keep working offline. <button class="btn gold" data-install-app type="button">Install the app</button></p>
    </div>
    <div class="footer">TFT's Helper web v2 · Set ${LIVE_SET_NUM} live (patch ${esc(livePatchLabel())})</div>
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}

/* ---------- GUIDES (Set 19) ----------
   All guide content comes from data/set19_guides.json, hand-built from
   verified data. Nothing here is invented: unlock conditions are
   the official wording, shop odds / XP / econ are the published
   Set 19 tables, patch diffs are the official numbers. Where a source does not give a number, the page says so. */
function guidesMissing() {
  return `<div class="empty">Guide data has not loaded yet — check back after the next site build.</div>`;
}
function guideBackHtml(inPane) {
  return inPane ? `<button type="button" class="browse-back" data-guide-back>← Guides</button>`
    : `<p><a href="#/guides">\u2190 Guides</a></p>`;
}
/* Text guides (beginner / positioning) are data-driven: sections live in
   data/set19_guides.json, grounded in the site's own catalog counts. */
function renderTextGuide(root, key, title, sub) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES || !GUIDES[key]) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES[key];
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>${esc(title)}</h1>
    <p class="sub">${esc(sub)}</p>
    <p class="kv">${esc(g.intro)}</p>
    ${g.sections.map(s => `<h2>${esc(s.h)}</h2><p class="kv">${esc(s.body)}</p>`).join("")}
    <h2>Keep going</h2>
    <div class="tag-row">${(g.next || []).map(n => `<a class="pill" href="${esc(n)}">${esc(n.replace("#/", ""))}</a>`).join("")}</div>
  </section>`;
}
function renderBeginner(root) { renderTextGuide(root, "beginner", "Beginner guide — Set 19: Prismatic Tour", "Set 19 · New to TFT? Start here."); }
function renderPositioning(root) { renderTextGuide(root, "positioning", "Positioning guide", "Set 19 · Where to stand your units — and why."); }
/* The Guides hub. "pane" cards open inside the Browse right pane; the two
   "href" cards (patches, player) are normal pages — player lookup is owned
   by a separate builder and is linked, never re-rendered, from here. */
const GUIDE_HUB_CARDS = [
  { id: "beginner", icon: "🔰", title: "Beginner guide", desc: "New to TFT? How a game works, champions, traits, items and augments — Set 19 only.", pane: true, route: "#/beginner" },
  { id: "econ", icon: "💰", title: "Econ & streaks", desc: "Interest breakpoints, streak gold, base income, and carousel priority — the economy rules in one place.", pane: true, route: "#/econ" },
  { id: "leveling", icon: "📈", title: "Levelling guide", desc: "Fast 8, Fast 9, Standard and reroll — when to level, what each level costs, and the shop odds at every level.", pane: true, route: "#/leveling" },
  { id: "positioning", icon: "🧭", title: "Positioning guide", desc: "Frontline and backline, protecting the carry, corners, and when to spread or clump.", pane: true, route: "#/positioning" },
  { id: "unlocks", icon: "🔓", title: "Unlocks guide", desc: "Every unlockable champion — the exact unlock condition and level requirement for each.", pane: true, route: "#/unlocks" },
  { id: "quests", icon: "✦", title: "Prismatic Quests", desc: "The five traits whose Prismatic breakpoint only opens through a Prismatic quest augment.", pane: true, route: "#/quests" },
  { id: "collab", icon: "🎵", title: "Collab explainer", desc: "The trait that lands on a different set of champions every game — what it does and how it ties to Sona.", pane: true, route: "#/collab" },
  { id: "tools", icon: "🎲", title: "Roll calculator & item builder", desc: "Your odds of hitting a unit for the gold you have, what two components build, and what to build with what you have.", pane: true, route: "#/tools" },
  { id: "patches", icon: "🩹", title: "Patch diffs & movers", desc: "What changed in the latest patch with before → after numbers, which comps rose and fell, and LIVE vs PBE.", pane: false, href: "#/patches" },
  { id: "player", icon: "🔍", title: "Player lookup", desc: "Search a Riot ID for rank, recent placements and comps played.", pane: false, href: "#/player" }
];
function renderGuides(root) {
  const inPane = !!root;
  const view = root || $("#view");
  view.innerHTML = `
  <section>
    ${inPane ? "" : `<p><a href="#/">← Home</a></p>`}
    <h1>Guides — Set 19: Prismatic Tour</h1>
    <p class="sub">The Set 19 questions players actually search for, answered in one place. No ads, no invented numbers.</p>
    <div class="meta-grid">
      ${GUIDE_HUB_CARDS.map(c => c.pane && inPane
        ? `<button type="button" class="card" data-guide="${c.id}"><h3>${c.icon} ${esc(c.title)}</h3><p class="meta">${esc(c.desc)}</p></button>`
        : `<a class="card" href="${esc(c.pane ? c.route : c.href)}"><h3>${c.icon} ${esc(c.title)}</h3><p class="meta">${esc(c.desc)}</p></a>`).join("")}
    </div>
    <div class="notice">Augment tier list: deliberately not here. The Set 19 catalog carries no augment quality rating, so no S/A/B grades are shown — each comp page lists the augments that fit that comp, and the Augments browser shows every augment's full in-game text.</div>
  </section>`;
}
const unlockUI = { q: "", cost: "all" };
function renderUnlocks(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  const costs = ["all", "1", "2", "3", "4", "5", "7"].filter(c => c === "all" || g.unlocks.some(u => String((champDetails19(u.name) || {}).cost) === c));
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Unlocks guide — ${(g.unlocks || []).length} unlockable champions</h1>
    <p class="sub">Set 19 · ${esc(g.setName)} · The exact unlock condition for each locked champion. Level is shown only where one applies.</p>
    <p class="kv" style="margin-bottom:12px">${esc(g.unlockRules)}</p>
    <input class="search" id="uq" type="search" placeholder="Search unlockable champions…" value="${esc(unlockUI.q)}" autocomplete="off">
    <div class="chips">${costs.map(c => `<button class="chip ${unlockUI.cost === c ? "on" : ""}" data-ucost="${c}">${c === "all" ? "All costs" : c + "-cost"}</button>`).join("")}</div>
    <div id="unlockList"></div>
  </section>`;
  view.querySelector("#uq").addEventListener("input", e => { unlockUI.q = e.target.value; renderUnlockList(); });
  $$(".chip[data-ucost]", view).forEach(b => b.addEventListener("click", () => { unlockUI.cost = b.dataset.ucost; renderUnlocks(); }));
  renderUnlockList();
}
function renderUnlockList() {
  const g = GUIDES;
  const q = unlockUI.q.trim().toLowerCase();
  let list = g.unlocks.slice();
  if (q) list = list.filter(u => u.name.toLowerCase().includes(q) || u.condition.toLowerCase().includes(q));
  if (unlockUI.cost !== "all") list = list.filter(u => String((champDetails19(u.name) || {}).cost) === unlockUI.cost);
  const el = $("#unlockList");
  if (!list.length) { el.innerHTML = `<div class="empty">No unlockable champions match that filter.</div>`; return; }
  el.innerHTML = [1, 2, 3, 4, 5, 7].map(cost => {
    const group = list.filter(u => (champDetails19(u.name) || {}).cost === cost).sort((a, b) => a.name.localeCompare(b.name));
    if (!group.length) return "";
    return `<div class="cost-head"><b class="c${cost}">${cost}-cost</b><span class="bar"></span><span class="muted small">${group.length}</span></div>
    ${group.map(u => {
      const c = champDetails19(u.name) || {};
      return `<div class="row unlock-row" style="cursor:default"><button type="button" class="face-btn" data-pop="champ:${esc(u.name)}" aria-label="${esc(u.name)}">${faceHtml(champIcon19(u.name), u.name, COST[c.cost] || "c1")}</button>
      <span class="body"><b><button type="button" class="linklike" data-pop="champ:${esc(u.name)}">${esc(u.name)}</button></b>
      <span class="unlock-cond">${esc(u.condition)}${u.numberNotStated ? ` <i>(No number is given for this one.)</i>` : ""}</span></span>
      <span class="pill ${u.level ? "gold" : ""}">${u.level ? "Level " + u.level : "No level req."}</span></div>`;
    }).join("")}`;
  }).join("");
}
function renderQuests(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  const q = g.prismaticQuests;
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Prismatic Trait Quests</h1>
    <p class="sub">Set 19 · ${esc(g.setName)}</p>
    <p class="kv">${esc(q.text)}</p>
    <h2>How the quest augments work</h2>
    <p class="kv">${esc(q.howItWorks || "")}</p>
    <h2>The five quests</h2>
    <div class="tag-row" style="margin-bottom:12px">${q.traits.map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml(traitIcon19(t), t)}${esc(t)}</button>`).join("")}</div>
    ${(q.quests || []).map(x => `<div class="card quest-card" style="margin-bottom:12px">
      <h3>${thumbHtml(traitIcon19(x.trait), x.trait)} ${esc(x.trait)} — ${esc(x.tier)}</h3>
      <p class="kv" style="margin-top:6px">${esc(x.objective)}</p>
      <p class="meta" style="margin-top:6px">Quest augment can appear: ${esc(x.rounds)}</p>
    </div>`).join("")}
    <p class="muted small" style="margin-top:10px">${esc(q.note)}</p>
  </section>`;
}
function renderCollab(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Collab — the trait that changes every game</h1>
    <p class="sub">Set 19 · ${esc(g.setName)}</p>
    <p class="kv">${esc(g.collab.text)}</p>
    <p class="kv" style="margin-top:8px">${esc(g.collab.balance191b)}</p>
    <p class="muted small" style="margin-top:10px">${esc(g.collab.checkIngame)}</p>
    <h2>How tiers 3 and 5 work</h2>
    <p class="kv">Each game picks one of 40 preset groups of 5–6 champions and gives that group Collab. Field 3 of them for the first tier or 5 for the second. Sona always has Collab too once unlocked.</p>
    ${collabCombinationsHtml()}
    <h2>Collab and Sona</h2>
    <p class="kv">Sona (7-cost, Producer / Collab) is unlockable: ${esc((g.unlocks.find(u => u.name === "Sona") || {}).condition || "")} ${esc("Level " + ((g.unlocks.find(u => u.name === "Sona") || {}).level || "") + " required.")}</p>
    <div class="roster"><button type="button" class="face-btn" data-pop="champ:Sona" aria-label="Sona">${faceHtml(champIcon19("Sona"), "Sona", "c7")}</button></div>
  </section>`;
}
function shopOddsTableHtml() {
  const g = GUIDES;
  if (!g) return "";
  return `<table class="dtable"><thead><tr><th>Level</th><th>1-cost</th><th>2-cost</th><th>3-cost</th><th>4-cost</th><th>5-cost</th></tr></thead><tbody>
    ${g.shopOdds.levels.map(r => `<tr><td><b>${r.level}</b></td>${r.odds.map(o => `<td>${o}%</td>`).join("")}</tr>`).join("")}
  </tbody></table>
  <p class="muted small" style="margin-top:8px">${esc(g.shopOdds.note)} ${esc(g.shopOdds.poolNote)}</p>`;
}
function renderLeveling(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Levelling guide — Fast 8 / Fast 9 / Standard / Reroll</h1>
    <p class="sub">Set 19 · ${esc(g.setName)} · ${esc(g.leveling.note)}</p>
    ${g.leveling.patterns.map(p => `<div class="card"><h3>${esc(p.name)}</h3><p class="meta">${esc(p.for)}</p><p class="kv" style="margin-top:6px">${esc(p.plan)}</p></div>`).join("")}
    <h2>Typical level timings</h2>
    <table class="dtable"><thead><tr><th>Level</th><th>Around</th><th>Why there</th></tr></thead><tbody>
    ${g.leveling.timings.map(t => `<tr><td><b>${t.level}</b></td><td>${esc(t.around)}</td><td>${esc(t.why)}</td></tr>`).join("")}
    </tbody></table>
    <h2>XP cost per level</h2>
    <table class="dtable"><thead><tr><th>Reach level</th><th>XP needed</th><th>Gold if you buy it all</th></tr></thead><tbody>
    ${g.xpTable.levels.map(l => `<tr><td><b>${l.level}</b></td><td>${l.xp} XP</td><td>${l.xp} gold</td></tr>`).join("")}
    </tbody></table>
    <p class="muted small" style="margin-top:8px">${esc(g.xpTable.note)} XP from level 7 to 8 is 60 in Set 19 (Riot raised it from 56 in the 19.1 notes).</p>
    <h2>Shop odds by level</h2>
    ${shopOddsTableHtml()}
  </section>`;
}
function renderEcon(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Econ &amp; streaks guide</h1>
    <p class="sub">Set 19 · ${esc(g.setName)} · The economy rules in one place.</p>
    <h2>Interest — gold held vs bonus gold per round</h2>
    <table class="dtable"><thead><tr><th>Gold held</th><th>Interest</th></tr></thead><tbody>
    ${g.econ.interest.map(r => `<tr><td>${esc(r.gold)}</td><td><b>+${r.bonus}</b></td></tr>`).join("")}
    </tbody></table>
    <h2>Streaks</h2>
    <table class="dtable"><thead><tr><th>Streak</th><th>Bonus gold</th></tr></thead><tbody>
    ${g.econ.streaks.map(r => `<tr><td>${esc(r.streak)} in a row</td><td><b>+${r.bonus}</b></td></tr>`).join("")}
    </tbody></table>
    <h2>Base income</h2>
    <table class="dtable"><thead><tr><th>Round</th><th>Gold</th></tr></thead><tbody>
    ${g.econ.baseIncome.map(r => `<tr><td>${esc(r.round)}</td><td><b>+${r.gold}</b></td></tr>`).join("")}
    </tbody></table>
    <p class="kv" style="margin-top:8px">Winning a round pays +${g.econ.winBonus} gold on top. ${esc(g.econ.notes.join(" "))}</p>
    <h2>Carousel priority</h2>
    <ul class="tips">${g.carousel.rules.map(r => `<li>${esc(r)}</li>`).join("")}</ul>
    <p class="muted small">${esc(g.carousel.note)}</p>
  </section>`;
}

/* ---------- TOOLS: roll calculator + item builder ----------
   Roll math uses the game's own shop odds and pool sizes from
   data/set19_guides.json. Per-slot chance of your target =
   tier odds × (copies of your target left ÷ copies of that tier left).
   A roll is 5 independent slots; hitting a star is a binomial over all
   slots bought. 7-cost champions are excluded: they are unlockable and
   do not appear in the standard shop odds. */
const toolsUI = { compA: "B.F. Sword", compB: "B.F. Sword", have: [] };
function components19() {
  const comps = (D19.items || []).filter(i => !(i.combine || []).length && (i.into || []).length);
  const names = comps.map(i => i.name);
  ["Spatula", "Frying Pan"].forEach(n => { if ((D19.items || []).some(i => i.name === n) && !names.includes(n)) names.push(n); });
  return names;
}
function bestHolders19(itemName) {
  return d19Champs().filter(c => (c.items || []).includes(itemName)).map(c => c.name).slice(0, 6);
}
function binomAtLeast(n, p, k) {
  if (k <= 0) return 1;
  if (n <= 0 || p <= 0) return 0;
  if (p >= 1) return 1;
  /* Sum P(X >= k) by iterating the binomial PMF from 0 upward. */
  let pmf = Math.pow(1 - p, n), sum = pmf;
  for (let i = 0; i < k - 1 && i < n; i++) {
    pmf = pmf * (n - i) / (i + 1) * p / (1 - p);
    sum += pmf;
  }
  return Math.min(1, Math.max(0, 1 - sum));
}
function renderTools(root) {
  const inPane = !!root;
  const view = root || $("#view");
  if (!GUIDES) { view.innerHTML = guidesMissing(); return; }
  const g = GUIDES;
  const champs = d19Champs().filter(c => c.cost >= 1 && c.cost <= 5).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  const comps = components19();
  view.innerHTML = `
  <section>
    ${guideBackHtml(inPane)}
    <h1>Tools — roll calculator &amp; item builder</h1>
    <p class="sub">Set 19 · ${esc(g.setName)} · Only Set 19 items are ever shown here — recipes come from the current set's catalog.</p>
    <div class="card">
      <h3>🎲 Roll calculator</h3>
      <p class="meta">Your chance of hitting a 2-star or 3-star for the gold you have, from the game's own shop odds and pool.</p>
      <div class="tool-grid">
        <label>Level
          <select class="sel" id="rollLevel">${g.shopOdds.levels.filter(r => r.level >= 2).map(r => `<option value="${r.level}" ${r.level === 8 ? "selected" : ""}>Level ${r.level}</option>`).join("")}</select>
        </label>
        <label>Target unit
          <select class="sel" id="rollChamp">${[1, 2, 3, 4, 5].map(cost => `<optgroup label="${cost}-cost">${champs.filter(c => c.cost === cost).map(c => `<option value="${esc(c.name)}">${esc(c.name)}</option>`).join("")}</optgroup>`).join("")}</select>
        </label>
        <label>Target star
          <select class="sel" id="rollStar"><option value="2" selected>2★ (3 copies)</option><option value="3">3★ (9 copies)</option></select>
        </label>
        <label>Copies you own
          <input class="search" id="rollOwned" type="number" min="0" max="8" value="0" style="margin-bottom:0">
        </label>
        <label>Copies out of the pool (taken by others)
          <input class="search" id="rollOut" type="number" min="0" max="30" value="0" style="margin-bottom:0">
        </label>
        <label>Gold to spend on rolls
          <input class="search" id="rollGold" type="number" min="0" max="200" value="30" style="margin-bottom:0">
        </label>
      </div>
      <button class="btn gold block" id="rollCalcBtn" style="margin-top:12px">Calculate my odds</button>
      <div id="rollResult" style="margin-top:12px"></div>
    </div>
    <div class="card">
      <h3>⚔️ Item builder — pick 2 components</h3>
      <p class="meta">What do these two components make? Best holders come from the catalog's suggested items for each champion.</p>
      <div class="tool-grid">
        <label>Component 1
          <select class="sel" id="itemA">${comps.map(n => `<option ${n === toolsUI.compA ? "selected" : ""}>${esc(n)}</option>`).join("")}</select>
        </label>
        <label>Component 2
          <select class="sel" id="itemB">${comps.map(n => `<option ${n === toolsUI.compB ? "selected" : ""}>${esc(n)}</option>`).join("")}</select>
        </label>
      </div>
      <div id="itemBuildResult" style="margin-top:12px"></div>
    </div>
    <div class="card">
      <h3>🧰 What do I build with what I have?</h3>
      <p class="meta">Tap the components on your bench — completed items you can make right now, and the ones one component away.</p>
      <div class="tag-row" id="haveChips">${comps.map(n => `<button type="button" class="item-chip ${toolsUI.have.includes(n) ? "have-on" : ""}" data-have="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>
      <div id="haveResult" style="margin-top:12px"></div>
    </div>
    <h2>Shop odds by level</h2>
    ${shopOddsTableHtml()}
  </section>`;
  const calc = () => {
    const level = parseInt($("#rollLevel").value, 10);
    const name = $("#rollChamp").value;
    const star = parseInt($("#rollStar").value, 10);
    const owned = Math.max(0, parseInt($("#rollOwned").value || "0", 10));
    const out = Math.max(0, parseInt($("#rollOut").value || "0", 10));
    const gold = Math.max(0, parseInt($("#rollGold").value || "0", 10));
    const champ = champDetails19(name);
    const cost = champ ? champ.cost : 1;
    const row = g.shopOdds.levels.find(r => r.level === level);
    const tierOdds = row ? row.odds[cost - 1] / 100 : 0;
    const pool = g.shopOdds.poolSizes[String(cost)] || 9;
    const distinct = d19Champs().filter(c => c.cost === cost).length;
    const copiesLeft = Math.max(0, pool - owned - out);
    const tierLeft = Math.max(1, distinct * pool - owned - out);
    const pSlot = tierOdds * copiesLeft / tierLeft;
    const rolls = Math.floor(gold / 2);
    const slots = rolls * 5;
    const need = Math.max(0, (star === 3 ? 9 : 3) - owned);
    const pOneRoll = 1 - Math.pow(1 - pSlot, 5);
    const pHit = binomAtLeast(slots, pSlot, need);
    const expected = slots * pSlot;
    const unlock = (g.unlocks || []).find(u => u.name === name);
    $("#rollResult").innerHTML = `
      <p class="kv"><b>${esc(name)}</b> · ${cost}-cost · Level ${level} · ${tierOdds * 100}% of slots are ${cost}-cost · ${copiesLeft} of ${pool} copies left in the pool</p>
      ${unlock ? `<p class="muted small" style="margin-top:6px">⚠️ ${esc(name)} is unlockable — ${esc(unlock.condition)} Standard shop odds only apply once it is unlocked.</p>` : ""}
      ${need === 0 ? `<p class="kv" style="margin-top:8px">You already own enough copies for ${star}★.</p>` : `
      ${statStrip([["PER ROLL", (pOneRoll * 100).toFixed(1) + "%", ""], ["WITH " + gold + "G", (pHit * 100).toFixed(1) + "%", "gold"], ["EXPECTED", expected.toFixed(1) + " copies", ""], ["NEED", String(need), ""]])}
      <p class="muted small">Chance of at least one copy in a single 5-slot roll: ${(pOneRoll * 100).toFixed(1)}%. Chance of ${need} more ${need === 1 ? "copy" : "copies"} in ${rolls} rolls (${slots} slots): ${(pHit * 100).toFixed(1)}%. Rerolls cost 2 gold each.</p>`}`;
  };
  $("#rollCalcBtn").addEventListener("click", calc);
  ["rollLevel", "rollChamp", "rollStar", "rollOwned", "rollOut", "rollGold"].forEach(id => $("#" + id).addEventListener("change", calc));
  const build = () => {
    const a = $("#itemA").value, b = $("#itemB").value;
    toolsUI.compA = a; toolsUI.compB = b;
    const made = (D19.items || []).filter(it => {
      const cb = it.combine || [];
      if (cb.length !== 2) return false;
      const s = [a, b].sort().join("|");
      return cb.slice().sort().join("|") === s;
    });
    $("#itemBuildResult").innerHTML = made.length ? made.map(it => {
      const holders = bestHolders19(it.name);
      return `<div class="row" style="cursor:default">${thumbHtml(itemIcon19(it.name), it.name)}<span class="body"><b>${esc(it.name)}</b><span>${esc((it.bonus || []).join(" "))}</span>${holders.length ? `<span>Best holders: ${holders.map(h => esc(h)).join(", ")}</span>` : ""}</span></div>`;
    }).join("") : `<div class="empty">Those two components don't make a completed item in Set ${LIVE_SET_NUM}.</div>`;
  };
  $("#itemA").addEventListener("change", build);
  $("#itemB").addEventListener("change", build);
  build();
  const haveCalc = () => {
    const have = toolsUI.have.slice();
    const counts = {};
    have.forEach(n => { counts[n] = (counts[n] || 0) + 1; });
    const can = [], oneAway = [];
    (D19.items || []).forEach(it => {
      const cb = it.combine || [];
      if (cb.length !== 2) return;
      const need = {};
      cb.forEach(n => { need[n] = (need[n] || 0) + 1; });
      let missing = 0, missingName = "";
      Object.keys(need).forEach(n => {
        const short = need[n] - (counts[n] || 0);
        if (short > 0) { missing += short; missingName = n; }
      });
      if (missing === 0) can.push(it);
      else if (missing === 1) oneAway.push({ it, missingName });
    });
    $("#haveResult").innerHTML = `
      ${can.length ? `<p class="kv" style="margin-bottom:6px"><b>You can make now:</b></p><div class="tag-row">${can.map(it => `<button type="button" class="item-chip" data-pop="item:${esc(it.name)}">${thumbHtml(itemIcon19(it.name), it.name)}${esc(it.name)}</button>`).join("")}</div>` : `<p class="muted small">Nothing completable yet — tap two components that pair up.</p>`}
      ${oneAway.length ? `<p class="kv" style="margin:10px 0 6px"><b>One component away:</b></p><div class="tag-row">${oneAway.slice(0, 12).map(({ it, missingName }) => `<button type="button" class="item-chip" data-pop="item:${esc(it.name)}" title="Needs ${esc(missingName)}">${thumbHtml(itemIcon19(it.name), it.name)}${esc(it.name)} · +${esc(missingName)}</button>`).join("")}</div>` : ""}`;
  };
  $$("#haveChips [data-have]").forEach(b => b.addEventListener("click", () => {
    const n = b.dataset.have;
    const i = toolsUI.have.indexOf(n);
    if (i >= 0) toolsUI.have.splice(i, 1); else toolsUI.have.push(n);
    b.classList.toggle("have-on");
    haveCalc();
  }));
  haveCalc();
  calc();
}

/* ---------- PLAYER LOOKUP (Riot ID) ----------
   Live lookups go through our own server backend (server/player_api.py),
   which calls the official Riot API with a server-side key and caches
   aggressively — the key never reaches the browser. When no key is
   configured on the server the backend answers 503 not_configured and
   this page shows the notice below instead of any player data. Nothing
   here is faked: no rank, placements or comps are shown unless the
   backend returned them. */
const PLAYER_KEY = "tfh-player-searches-v1";
const PLAYER_REGIONS = ["EUW", "EUNE", "NA", "BR", "LAN", "LAS", "KR", "JP", "OCE", "TR", "RU", "PH", "SG", "TH", "TW", "VN", "ME"];
function playerSearches() {
  try { return JSON.parse(localStorage.getItem(PLAYER_KEY) || "[]"); } catch (e) { return []; }
}
/* Riot match data uses API names ("TFT19_Augment_BuriedTreasures",
   "TFT_Item_InfinityEdge", "TFT19_Jinx") — prettify them, then prefer
   the catalog's exact display spelling when it matches. */
function riotDisplay(apiName) {
  let s = String(apiName || "").replace(/^(TFT\d*|DA|Set\d+)_/, "");
  s = s.replace(/^(Augment|Item)_/, "").replace(/_/g, " ");
  s = s.replace(/([a-z])([A-Z])/g, "$1 $2").replace(/\d+$/, "").trim();
  return s.replace(/\s+/g, " ").trim() || String(apiName || "");
}
function riotCatalogName(apiName, kind) {
  const pretty = riotDisplay(apiName);
  if (!D19) return pretty;
  if (kind === "augment" || kind === "item") {
    const list = kind === "augment" ? D19.augments : D19.items;
    const hit = (list || []).find(x => normKey(x.name) === normKey(pretty));
    return hit ? hit.name : pretty;
  }
  if (kind === "trait") {
    const k = Object.keys(D19.traitIcons || {}).find(n => normKey(n) === normKey(pretty));
    return k || pretty;
  }
  const k = Object.keys(D19.championDetails || {}).find(n => normKey(n) === normKey(pretty));
  return k || pretty;
}
function playerSaveSearch(id, region) {
  const entry = region && region !== "EUW" ? id + " @ " + region : id;
  const list = playerSearches();
  if (entry && !list.includes(entry)) { list.unshift(entry); try { localStorage.setItem(PLAYER_KEY, JSON.stringify(list.slice(0, 20))); } catch (err) {} }
}
function parseSavedSearch(entry) {
  const m = String(entry || "").match(/^(.*?) @ ([A-Z]+)$/);
  if (m && PLAYER_REGIONS.includes(m[2])) return { id: m[1], region: m[2] };
  return { id: String(entry || ""), region: "EUW" };
}
function playerRankHtml(rank) {
  if (!rank || !rank.tier) return `<p class="meta">Unranked in ranked TFT.</p>`;
  const tier = String(rank.tier).charAt(0) + String(rank.tier).slice(1).toLowerCase();
  return `<p class="kv"><b>${esc(tier)}${rank.division ? " " + esc(rank.division) : ""}</b> · ${esc(rank.lp == null ? "—" : rank.lp + " LP")}</p>
  <p class="meta">${esc(rank.wins == null ? "—" : rank.wins + "W")} – ${esc(rank.losses == null ? "—" : rank.losses + "L")} ranked</p>`;
}
function playerMatchHtml(m) {
  const place = m.placement || 0;
  const placeStyle = place === 1 ? "color:#f5c542" : place <= 4 ? "color:var(--teal)" : "color:var(--muted)";
  const date = m.date ? new Date(m.date).toLocaleDateString(undefined, { month: "short", day: "numeric" }) : "";
  const units = (m.units || []).map(u => {
    const name = riotCatalogName(u.characterId, "champ");
    const det = champDetails19(name);
    const cls = COST[(det && det.cost) || ""] || "c1";
    const items = (u.itemNames || []).map(n => riotCatalogName(n, "item"));
    return `<span title="${esc(name)}${items.length ? " — " + esc(items.join(", ")) : ""}">${faceHtml(champIcon19(name), name, cls, items)}${u.tier > 1 ? `<span class="muted small">${"★".repeat(Math.min(u.tier, 3))}</span>` : ""}</span>`;
  }).join("");
  const augs = (m.augments || []).map(a => {
    const name = riotCatalogName(a, "augment");
    return `<span class="item-chip" style="cursor:default">${augThumbHtml(name)}${esc(name)}</span>`;
  }).join("");
  const traits = (m.traits || []).filter(t => (t.numUnits || 0) >= 2).map(t => {
    const name = riotCatalogName(t.name, "trait");
    return `<span class="item-chip" style="cursor:default">${thumbHtml(traitIcon19(name), name)}${esc(name)} ×${esc(t.numUnits)}</span>`;
  }).join("");
  return `<div class="row" style="cursor:default;align-items:flex-start"><span class="body" style="min-width:52px;text-align:center"><b style="${placeStyle};font-size:18px">#${esc(place)}</b><span>${esc(date)}</span><span>Lvl ${esc(m.level == null ? "—" : m.level)}</span></span>
  <span class="body"><span class="tag-row" style="margin:0">${units || `<span class="muted small">No units recorded</span>`}</span>
  ${augs ? `<span class="tag-row" style="margin-top:6px">${augs}</span>` : ""}
  ${traits ? `<span class="tag-row" style="margin-top:6px">${traits}</span>` : ""}</span></div>`;
}
async function runPlayerLookup(gameName, tag, region) {
  const res = $("#playerResult");
  res.innerHTML = `<p class="muted">Searching ${esc(gameName)}#${esc(tag)} (${esc(region)})…</p>`;
  const btn = $("#playerSearchBtn");
  if (btn) btn.disabled = true;
  try {
    const url = "/api/player?gameName=" + encodeURIComponent(gameName) + "&tagLine=" + encodeURIComponent(tag) + "&region=" + encodeURIComponent(region);
    const r = await fetch(url);
    let data = null;
    try { data = await r.json(); } catch (e) {}
    if (r.ok && data) {
      playerSaveSearch(gameName + "#" + tag, region);
      const note = $("#playerKeyNotice");
      if (note) note.style.display = "none";
      res.innerHTML = `
      <div class="card"><h3>${esc(data.riotId.gameName)}#${esc(data.riotId.tagLine)} <span class="muted small">(${esc(data.region)})</span></h3>
      ${playerRankHtml(data.rank)}
      <p class="muted small" style="margin-top:6px">Last ${esc((data.matches || []).length)} ranked Set ${LIVE_SET_NUM} games${data.cached ? " · served from cache" : ""}.</p></div>
      ${(data.matches || []).length ? (data.matches || []).map(playerMatchHtml).join("") : `<div class="empty">No ranked Set ${LIVE_SET_NUM} games found for this player yet.</div>`}`;
      renderPlayerSaved();
      toast("Player found");
    } else if (r.status === 503 && data && data.error === "not_configured") {
      playerSaveSearch(gameName + "#" + tag, region);
      renderPlayerSaved();
      res.innerHTML = `<div class="notice"><b>Not live yet — needs a Riot API key.</b><br>Player lookup needs a Riot Games API key, and no key has been added to the server. Your search was saved on this device only; no player data was fetched.</div>`;
      toast("Saved — waiting for the Riot API key");
    } else if (r.status === 404) {
      res.innerHTML = `<div class="notice">No player found with that Riot ID — check the spelling, tagline and region.</div>`;
    } else if (r.status === 503 && data && data.error === "rate_limited") {
      res.innerHTML = `<div class="notice">Riot is rate-limiting lookups right now — try again in ${esc(data.retryAfter || 10)} seconds.</div>`;
    } else {
      res.innerHTML = `<div class="notice">Riot's API did not answer — try again in a moment.</div>`;
    }
  } catch (e) {
    res.innerHTML = `<div class="notice">Couldn't reach the lookup service — check your connection and try again.</div>`;
  }
  if (btn) btn.disabled = false;
}
function renderPlayerSaved() {
  const saved = playerSearches();
  const host = $("#playerSaved");
  if (!host) return;
  host.innerHTML = saved.length ? `<h3 style="margin-top:14px">Saved searches</h3>${saved.map(s => { const p = parseSavedSearch(s); return `<div class="row" data-player-search="${esc(s)}" style="cursor:pointer"><span class="body"><b>${esc(p.id)}</b><span>${esc(p.region)}</span></span><span class="chev">›</span></div>`; }).join("")}<button class="btn ghost" id="playerClear">Clear saved searches</button>` : "";
  $$("#playerSaved [data-player-search]").forEach(row => row.addEventListener("click", () => {
    const p = parseSavedSearch(row.dataset.playerSearch);
    const parts = p.id.split("#");
    if (parts.length < 2) return;
    const form = $("#playerForm");
    if (form) { form.gameName.value = parts[0]; form.tag.value = parts.slice(1).join("#"); form.region.value = p.region; }
    runPlayerLookup(parts[0], parts.slice(1).join("#"), p.region);
  }));
  const clr = $("#playerClear");
  if (clr) clr.addEventListener("click", () => { try { localStorage.removeItem(PLAYER_KEY); } catch (e) {} renderPlayerSaved(); });
}
function renderPlayer() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Player lookup — Riot ID search</h1>
    <p class="sub">Rank, LP, recent placements, comps played and augments taken — for any Riot ID.</p>
    <div class="card gold-border" id="playerKeyNotice">
      <h3>⚠️ Not live yet — needs a Riot API key</h3>
      <p class="meta">Player lookup needs a Riot Games API key, and no key has been added to the server. Until one exists, searches are saved on this device only and no player data is fetched — nothing shown below is real player data, because there is none.</p>
      <p class="meta" style="margin-top:8px">When a key is added, this same search will return: rank + LP, the last 20 placements in order, the comps played in those games, and the augments taken.</p>
    </div>
    <div class="card">
      <h3>Search a Riot ID</h3>
      <form id="playerForm" class="contact-form">
        <label>Game name
          <input name="gameName" type="text" placeholder="e.g. Faker" autocomplete="off" required>
        </label>
        <label>Tagline (after the #)
          <input name="tag" type="text" placeholder="e.g. EUW" autocomplete="off" required>
        </label>
        <label>Region
          <select name="region" class="sel">${PLAYER_REGIONS.map(r => `<option value="${r}"${r === "EUW" ? " selected" : ""}>${r}</option>`).join("")}</select>
        </label>
        <button class="btn gold" type="submit" id="playerSearchBtn">Search player</button>
        <p class="muted small">Rank and match history come from the official Riot API via our server — the API key is never in your browser. Searches are saved on this device only.</p>
      </form>
      <div id="playerResult" style="margin-top:12px"></div>
      <div id="playerSaved"></div>
    </div>
  </section>`;
  renderPlayerSaved();
  $("#playerForm").addEventListener("submit", e => {
    e.preventDefault();
    const fd = new FormData(e.target);
    runPlayerLookup((fd.get("gameName") || "").toString().trim(), (fd.get("tag") || "").toString().trim(), (fd.get("region") || "EUW").toString().trim().toUpperCase());
  });
  fetch("/api/player/status").then(r => r.json()).then(st => {
    const note = $("#playerKeyNotice");
    if (!note) return;
    if (st && st.configured) note.style.display = "none";
  }).catch(() => {
    const note = $("#playerKeyNotice");
    if (note) note.querySelector("h3").textContent = "⚠️ Player lookup is temporarily unavailable";
  });
}

/* ---------- PROFILE (avatar) ----------
   Tap the top-right avatar: signed in it opens this page; signed out it
   prompts Google sign-in first. The linked Riot ID is saved per-user in
   Firebase (users/{uid}/linkedAccount/profile via TFHAuth — never local
   storage), so it follows the account across devices and survives
   sign-out. Recent matches come from the player-lookup backend
   (/api/player, same endpoint + response shape as #/player) — nothing
   here is ever invented: with no backend or no key the section says so. */
function linkedFormHtml(acct) {
  return `<div class="card"><h3>${acct ? "Edit linked LoL account" : "Link your LoL account"}</h3>
  <form id="linkForm" class="contact-form">
    <label>Game name
      <input name="gameName" type="text" placeholder="e.g. Faker" autocomplete="off" required value="${esc(acct ? acct.gameName : "")}">
    </label>
    <label>Tagline (after the #)
      <input name="tag" type="text" placeholder="e.g. EUW" autocomplete="off" required value="${esc(acct ? acct.tagLine : "")}">
    </label>
    <label>Region
      <select name="region" class="sel">${PLAYER_REGIONS.map(r => `<option value="${r}"${(acct ? acct.region === r : r === "EUW") ? " selected" : ""}>${r}</option>`).join("")}</select>
    </label>
    <button class="btn gold" type="submit">${acct ? "Save changes" : "Save Riot ID"}</button>
    ${acct ? `<button class="btn ghost" type="button" id="linkCancel">Cancel</button>` : ""}
    <p class="muted small">Saved to your account in Firebase — it follows you to the app and any other device you sign in on. Only you can see it on your profile.</p>
    <div id="linkError"></div>
  </form></div>`;
}
function wireLinkForm(acct) {
  const form = $("#linkForm");
  if (!form) return;
  form.addEventListener("submit", e => {
    e.preventDefault();
    const A = window.TFHAuth;
    const fd = new FormData(form);
    const g = (fd.get("gameName") || "").toString().trim();
    const t = (fd.get("tag") || "").toString().trim();
    const r = (fd.get("region") || "EUW").toString().trim().toUpperCase();
    const errBox = $("#linkError");
    const vErr = A && A.validateLinkedAccount ? A.validateLinkedAccount(g, t, r) : null;
    if (vErr) { errBox.innerHTML = `<div class="notice">${esc(vErr)}</div>`; return; }
    A.saveLinkedAccount(g, t, r).then(() => {
      toast("Riot ID saved to your account");
      renderProfile();
    }).catch(err => {
      errBox.innerHTML = err && err.code === "rules-not-published"
        ? `<div class="notice"><b>Couldn't save — the Firestore rules for linked accounts aren't published yet.</b><br>Publish <b>firestore.rules</b> in the Firebase console (Firestore → Rules), then try again.</div>`
        : `<div class="notice">Couldn't save your Riot ID — check your connection and try again.</div>`;
    });
  });
  const cancel = $("#linkCancel");
  if (cancel) cancel.addEventListener("click", () => renderProfile());
}
async function loadProfileMatches(acct) {
  const host = $("#profileMatches");
  if (!host) return;
  host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="muted">Loading ${esc(acct.gameName)}#${esc(acct.tagLine)} (${esc(acct.region)})…</p></div>`;
  /* The lookup backend may not be deployed yet: check its status first so
     a missing backend reads as "not ready", never as "no player found". */
  let status = null;
  try {
    const r = await fetch("/api/player/status", { cache: "no-store" });
    if (r.ok) status = await r.json();
  } catch (e) { /* no backend route: falls through to the not-deployed note */ }
  if (!status || status.configured === undefined) {
    host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">The player lookup backend isn't deployed yet, so recent matches can't load. Your Riot ID is saved — matches will appear here once the backend is live. <a href="#/player">Full player lookup →</a></p></div>`;
    return;
  }
  if (!status.configured) {
    host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">The lookup backend is up but no Riot API key has been added to the server yet. Your Riot ID is saved — matches will appear here once the key is added. <a href="#/player">Full player lookup →</a></p></div>`;
    return;
  }
  try {
    const url = "/api/player?gameName=" + encodeURIComponent(acct.gameName) + "&tagLine=" + encodeURIComponent(acct.tagLine) + "&region=" + encodeURIComponent(acct.region);
    const r = await fetch(url, { cache: "no-store" });
    let data = null;
    try { data = await r.json(); } catch (e) {}
    if (r.ok && data) {
      host.innerHTML = `<div class="card"><h3>Recent matches — ${esc(data.riotId.gameName)}#${esc(data.riotId.tagLine)}</h3>${playerRankHtml(data.rank)}
      <p class="muted small" style="margin-top:6px">Last ${esc((data.matches || []).length)} ranked Set ${LIVE_SET_NUM} games${data.cached ? " · served from cache" : ""}.</p>
      <p style="margin-top:8px"><a href="#/player">View full player lookup →</a></p></div>
      ${(data.matches || []).length ? (data.matches || []).slice(0, 5).map(playerMatchHtml).join("") : `<div class="empty">No ranked Set ${LIVE_SET_NUM} games found for this player yet.</div>`}`;
    } else if (r.status === 404) {
      host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">No player found with the linked Riot ID — check the spelling, tagline and region, then edit the linked account. <a href="#/player">Full player lookup →</a></p></div>`;
    } else if (r.status === 503 && data && data.error === "rate_limited") {
      host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">Riot is rate-limiting lookups right now — try again in ${esc(data.retryAfter || 10)} seconds. <a href="#/player">Full player lookup →</a></p></div>`;
    } else {
      host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">Riot's API did not answer — try again in a moment. <a href="#/player">Full player lookup →</a></p></div>`;
    }
  } catch (e) {
    host.innerHTML = `<div class="card"><h3>Recent matches</h3><p class="meta">Couldn't reach the lookup service — check your connection and try again. <a href="#/player">Full player lookup →</a></p></div>`;
  }
}
function renderProfile() {
  const A = window.TFHAuth;
  const view = $("#view");
  if (!A || !A.configured) {
    view.innerHTML = `
    <section>
      <p><a href="#/">← Home</a></p>
      <h1>Profile</h1>
      <div class="notice">Google sign-in is not set up yet — the profile needs it to save your linked LoL account.</div>
      <div id="syncCard"></div>
    </section>`;
    if (window.TFHAuth) window.TFHAuth.paintSyncCard();
    return;
  }
  if (!A.isSignedIn()) {
    view.innerHTML = `
    <section>
      <p><a href="#/">← Home</a></p>
      <h1>Profile</h1>
      <div class="card gold-border"><h3>👤 Sign in to link your LoL account</h3>
      <p class="meta">Your Riot ID is saved to your Google account in Firebase — never only on this device — so it follows you across devices. Signing out never deletes it.</p>
      <div class="btn-row"><button class="btn gold" id="profileSignIn">Sign in with Google</button></div></div>
    </section>`;
    $("#profileSignIn").addEventListener("click", () => A.signIn());
    return;
  }
  const u = A.currentUser() || {};
  const initial = (u.displayName || "?").trim().charAt(0).toUpperCase();
  view.innerHTML = `
  <section>
    <p><a href="#/">← Home</a></p>
    <h1>Profile</h1>
    <div class="card"><h3>${esc(initial)} · ${esc(u.displayName || "Tactician")}</h3>
    <p class="meta">Signed in with Google. Your linked LoL account is saved to this account, not this device.</p>
    <div class="btn-row"><button class="btn ghost" id="profileSignOut">Log out</button></div></div>
    <div id="linkedAccountBox"><div class="loading">Loading your linked account…</div></div>
    <div id="profileMatches"></div>
    <div id="syncCard"></div>
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
  $("#profileSignOut").addEventListener("click", () => A.signOut());
  A.getLinkedAccount().then(acct => {
    const box = $("#linkedAccountBox");
    if (!box) return; // navigated away while loading
    if (!acct) {
      box.innerHTML = linkedFormHtml(null);
      wireLinkForm(null);
      return;
    }
    box.innerHTML = `<div class="card teal-border"><h3>🔗 Linked LoL account</h3>
    <p class="kv"><b>${esc(acct.gameName)}#${esc(acct.tagLine)}</b> · ${esc(acct.region)}</p>
    <p class="meta">Saved to your account. It stays saved if you sign out — sign back in and it's still here.</p>
    <div class="btn-row"><button class="btn ghost" id="linkEdit">Edit</button><button class="btn ghost" id="linkRemove">Remove</button></div></div>`;
    $("#linkEdit").addEventListener("click", () => {
      box.innerHTML = linkedFormHtml(acct);
      wireLinkForm(acct);
    });
    let armed = false;
    const rm = $("#linkRemove");
    rm.addEventListener("click", () => {
      if (!armed) { armed = true; rm.textContent = "Tap again to confirm removal"; return; }
      A.removeLinkedAccount().then(() => { toast("LoL account removed"); renderProfile(); });
    });
    loadProfileMatches(acct);
  }).catch(() => {
    const box = $("#linkedAccountBox");
    if (box) box.innerHTML = `<div class="notice">Couldn't load your linked account — check your connection and try again.</div>`;
  });
}

/* ---------- PATCH DIFFS + TREND MOVERS (Patches page) ---------- */
function patchDiffHtml() {
  const g = GUIDES;
  if (!g) return "";
  const dirPill = d => d === "buff" ? `<span class="pill teal">Buff</span>` : d === "nerf" ? `<span class="pill" style="color:#f472b6;border-color:#f472b6">Nerf</span>` : `<span class="pill">Change</span>`;
  return Object.keys(g.patchDiffs).map(k => {
    const d = g.patchDiffs[k];
    return `<div class="card"><h3>${esc(d.label)}</h3><p class="meta">${esc(d.note)}</p>
    <table class="dtable"><thead><tr><th></th><th>What</th><th>Before</th><th>After</th></tr></thead><tbody>
    ${d.changes.map(c => `<tr><td>${dirPill(c.dir)}</td><td>${esc(c.what)}</td><td>${esc(c.before)}</td><td><b>${esc(c.after)}</b></td></tr>`).join("")}
    </tbody></table></div>`;
  }).join("");
}
function pbeLiveDiffHtml() {
  if (!COMPS) return "";
  const normTitle = t => String(t || "").toLowerCase().replace(/[^a-z0-9]/g, "");
  const liveByTitle = {};
  (COMPS.live || []).forEach(c => { liveByTitle[normTitle(c.title)] = c; });
  const rows = (COMPS.pbe || []).map(p => {
    const l = liveByTitle[normTitle(p.title)];
    if (!l || !hasRealStats(l) || !hasRealStats(p)) return null;
    return { title: p.title, live: l.avgPlacement, pbe: p.avgPlacement, delta: +(p.avgPlacement - l.avgPlacement).toFixed(2) };
  }).filter(Boolean).sort((a, b) => Math.abs(b.delta) - Math.abs(a.delta));
  if (!rows.length) return `<p class="muted small">No comp appears in both LIVE and PBE yet, so no diff can be computed.</p>`;
  return `<table class="dtable"><thead><tr><th>Comp</th><th>LIVE avg</th><th>PBE avg</th><th>Difference</th></tr></thead><tbody>
    ${rows.slice(0, 12).map(r => `<tr><td><b>${esc(r.title)}</b></td><td>${r.live}</td><td>${r.pbe}</td><td>${r.delta < 0 ? "▼ " + Math.abs(r.delta).toFixed(2) + " better on PBE" : r.delta > 0 ? "▲ " + r.delta.toFixed(2) + " worse on PBE" : "Same"}</td></tr>`).join("")}
  </tbody></table>
  <p class="muted small" style="margin-top:8px">PBE numbers come from PBE games; LIVE numbers from ranked games. A comp can look stronger on PBE simply because PBE lobbies play differently — treat the diff as a signal, not a verdict.</p>`;
}
function moversHtml() {
  if (!COMPS) return "";
  const all = (COMPS.live || []).concat(COMPS.pbe || []).filter(c => c.trend != null && Math.abs(c.trend) >= 0.05);
  if (!all.length) return `<p class="muted small">${trendDataForming()
    ? "Trend data is still forming — there is no measured movement to show yet. Movers will appear here once comps have moved between data updates."
    : "No comp has moved by 0.05 avg place or more since the last data update. Movers appear here automatically after the next refresh."}${compsUpdatedLine() ? " (" + esc(compsUpdatedLine()) + ")" : ""}</p>`;
  const risers = all.filter(c => c.trend < 0).sort((a, b) => a.trend - b.trend).slice(0, 5);
  const fallers = all.filter(c => c.trend > 0).sort((a, b) => b.trend - a.trend).slice(0, 5);
  const row = c => `<tr><td><b>${esc(c.title)}</b></td><td>${esc(c.env === "pbe" ? "PBE" : "LIVE")}</td><td>${c.avgPlacement}</td><td>${trendHtml(c)}</td></tr>`;
  return `<div class="meta-grid">
    <div><h3 style="color:var(--teal)">▲ Rising</h3><table class="dtable"><thead><tr><th>Comp</th><th>Env</th><th>Avg</th><th>Trend</th></tr></thead><tbody>${risers.map(row).join("") || `<tr><td colspan="4">None</td></tr>`}</tbody></table></div>
    <div><h3 style="color:#f472b6">▼ Falling</h3><table class="dtable"><thead><tr><th>Comp</th><th>Env</th><th>Avg</th><th>Trend</th></tr></thead><tbody>${fallers.map(row).join("") || `<tr><td colspan="4">None</td></tr>`}</tbody></table></div>
  </div>
  <p class="muted small" style="margin-top:8px">Trend is avg-place change vs the last update. ${compsUpdatedLine() ? esc(compsUpdatedLine()) + "." : ""}</p>`;
}

/* ---------- boot ---------- */
$("#favBtn").addEventListener("click", () => { location.hash = "#/favs"; });
$("#mobileBackBtn").addEventListener("click", goMobileBack);
/* PWA: installable, offline cache of the current patch's data (sw.js).
   Guarded — a failed registration (e.g. plain http preview) must never
   break the site. No ads, no Overwolf, nothing else bundled. */
let _installEvt = null;
window.addEventListener("beforeinstallprompt", e => { e.preventDefault(); _installEvt = e; });
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-install-app]") : null;
  if (!b) return;
  if (_installEvt) { _installEvt.prompt(); _installEvt = null; }
  else toast("Use your browser's Install / Add to Home screen — the site works offline once installed.");
});
if ("serviceWorker" in navigator && /^https?:/.test(location.protocol)) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("sw.js").catch(() => { /* offline cache is a bonus, not a requirement */ });
  });
}
/* ---------- live catalog sync (shared source of truth) ----------
   The comps on this site and in the Android app come from ONE pipeline
   (fetch_comps.py -> data/set19_comps.json). When that data changes, this
   page must pick it up on its own — no reload, no button, no hourly wait.
   Two legs, either one sufficient:
   1. Firestore listener on sharedCatalog/set19 (the deploy pipeline
      pushes the new version there the moment a build deploys — open
      clients hear about it in seconds). No sign-in needed: the doc is
      public-read; writes are strictly validated by firestore.rules.
   2. Fallback poll: data/catalog_version.json every 60s (same-origin,
      network-first through the service worker), plus an immediate check
      whenever the tab becomes visible again. This leg also covers the
      window before the Firestore rules are pasted in the console.
   The announced version is only a *signal*: the new comps file is
   re-fetched over HTTPS and its SHA-256 is verified against the
   announcement before anything is applied, so a bad/forged signal can
   never inject data — at worst it triggers one wasted re-fetch.
   Comps + patch notes apply live (current page re-renders). A catalog
   change (champion/item/augment data — icons ship with the build) shows
   a reload banner instead: the new icons only exist after the deploy
   that published the new catalog, so a reload is the honest path. */
let liveSyncVersion = 0;
let liveSyncCatalogSha = "";
let liveSyncStarted = false;
let liveSyncApplying = false;
async function sha256Hex(text) {
  try {
    if (!window.crypto || !crypto.subtle) return "";
    const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
    return Array.from(new Uint8Array(buf)).map(b => b.toString(16).padStart(2, "0")).join("");
  } catch (e) { return ""; }
}
function showCatalogBanner() {
  if (document.getElementById("catalogBanner")) return;
  const d = document.createElement("div");
  d.id = "catalogBanner";
  d.className = "catalog-banner";
  d.innerHTML = `New ${esc(LIVE_SET_LABEL)} champion/item data is live — <button id="catalogReload">Reload</button>`;
  const b = d.querySelector("#catalogReload");
  if (b) b.addEventListener("click", () => location.reload());
  document.body.appendChild(d);
}
async function applyCatalogVersion(v) {
  if (!v || typeof v.version !== "number" || v.version <= liveSyncVersion || liveSyncApplying) return false;
  liveSyncApplying = true;
  try {
    const res = await fetch("data/set19_comps.json?v=" + v.version, { cache: "no-store" });
    if (!res.ok) return false;
    const text = await res.text();
    if (v.compsSha256) {
      const sha = await sha256Hex(text);
      if (sha && sha !== v.compsSha256) {
        console.warn("[live-sync] comps SHA mismatch for version " + v.version + " — ignoring");
        return false;
      }
    }
    const next = JSON.parse(text);
    if (!Number.isInteger(next.set) || next.set < 19 || !Array.isArray(next.live) || !Array.isArray(next.pbe)) return false;
    COMPS = next;
    liveSyncVersion = v.version;
    if (v.patchNotesSha256) {
      try {
        const nr = await fetch("data/patch_notes.json?v=" + v.version, { cache: "no-store" });
        if (nr.ok) {
          const ntext = await nr.text();
          const nsha = await sha256Hex(ntext);
          if (!nsha || nsha === v.patchNotesSha256) PATCH_NOTES = JSON.parse(ntext);
        }
      } catch (e) { /* keep previous notes */ }
    }
    if (v.catalogSha256) {
      if (liveSyncCatalogSha && v.catalogSha256 !== liveSyncCatalogSha) {
        try {
          const cr = await fetch("data/set19_pbe_catalog_preload.json?v=" + v.version, { cache: "no-store" });
          if (cr.ok) {
            const ctext = await cr.text();
            D19 = JSON.parse(ctext);
            _champByNorm = null; _itemByNorm = null; _augByNorm = null; _traitByNorm = null;
          }
        } catch (e) { /* banner offers full reload */ }
        showCatalogBanner();
      }
      liveSyncCatalogSha = v.catalogSha256;
    }
    syncActiveSetMeta();
    route();
    toast(`Comps updated (${LIVE_SET_LABEL}) — ${next.live.length} LIVE · ${next.pbe.length} PBE`);
    return true;
  } catch (e) {
    console.warn("[live-sync] apply failed", e);
    return false;
  } finally {
    liveSyncApplying = false;
  }
}
async function pollCatalogVersion() {
  try {
    const r = await fetch("data/catalog_version.json?v=" + Date.now(), { cache: "no-store" });
    if (!r.ok) return;
    applyCatalogVersion(await r.json());
  } catch (e) { /* offline — the next tick retries */ }
}
async function startFirestoreListener() {
  try {
    const cfg = window.TFH_FIREBASE_CONFIG || {};
    if (!cfg.apiKey || !cfg.appId || !cfg.projectId) return false;
    const [appMod, fsMod] = await Promise.all([
      import("https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js"),
      import("https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js")
    ]);
    const app = (appMod.getApps && appMod.getApps().length)
      ? appMod.getApps()[0]
      : appMod.initializeApp({
        apiKey: cfg.apiKey, authDomain: cfg.authDomain, projectId: cfg.projectId,
        storageBucket: cfg.storageBucket, messagingSenderId: cfg.messagingSenderId, appId: cfg.appId
      });
    const db = (cfg.databaseId && cfg.databaseId !== "(default)")
      ? fsMod.getFirestore(app, cfg.databaseId) : fsMod.getFirestore(app);
    fsMod.onSnapshot(fsMod.doc(db, "sharedCatalog", "set19"), snap => {
      if (snap.exists()) applyCatalogVersion(snap.data());
    }, err => {
      console.warn("[live-sync] Firestore listener failed, using 60s polling", err);
    });
    return true;
  } catch (e) {
    console.warn("[live-sync] Firestore listener unavailable, using 60s polling", e);
    return false;
  }
}
async function startLiveSync() {
  if (liveSyncStarted) return;
  liveSyncStarted = true;
  try {
    const r = await fetch("data/catalog_version.json", { cache: "no-store" });
    if (r.ok) {
      const v = await r.json();
      if (typeof v.version === "number") liveSyncVersion = v.version;
      if (v.catalogSha256) liveSyncCatalogSha = v.catalogSha256;
    }
  } catch (e) { /* version file absent on old deploys — listener still works */ }
  startFirestoreListener();
  setInterval(pollCatalogVersion, 60000);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) pollCatalogVersion(); });
}
window.TFH_READY = loadData().then(() => { startLiveSync(); route(); });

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
  clearLocalData: clearLocalData,
  get ready() { return window.TFH_READY || Promise.resolve(); },
  apiNameToDisplay: apiNameToDisplay
};
