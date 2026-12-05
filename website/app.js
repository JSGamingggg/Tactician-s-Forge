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
let loaded = false, loadError = null;

/* ---------- environment (LIVE / PBE) — same toggle the app has on its
   comps, champion and patches screens. The app uses one Set 19 catalog
   for both environments; only comps and patches differ between them. */
const ENV_KEY = "tfh-env-v1";
let env = "live";
try { const e = localStorage.getItem(ENV_KEY); if (e === "pbe" || e === "live") env = e; } catch (err) {}
function setEnv(e, skipRoute) {
  if (e !== "live" && e !== "pbe") return;
  env = e;
  try { localStorage.setItem(ENV_KEY, e); } catch (err) {}
  if (!skipRoute) route();
}
function envToggleHtml() {
  return `<div class="env-toggle" role="tablist" aria-label="Environment">
    <button class="${env === "live" ? "on" : ""}" data-env="live">LIVE · ${LIVE_PATCH}</button>
    <button class="${env === "pbe" ? "on" : ""}" data-env="pbe">PBE · ${PBE_PATCH}</button>
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-env]");
  if (b) { setEnv(b.dataset.env); return; }
  const linkEnv = e.target.closest("[data-set-env]");
  if (linkEnv) { setEnv(linkEnv.dataset.setEnv, true); }
});
function envLabel() { return env === "pbe" ? "PBE · " + PBE_PATCH : "LIVE · " + LIVE_PATCH; }
function compsForEnv() { return (COMPS && COMPS[env]) || []; }
function compById(id) {
  const all = ((COMPS && COMPS.live) || []).concat((COMPS && COMPS.pbe) || []);
  return all.find(c => c.id === id) || null;
}
function normKey(s) { return String(s || "").toLowerCase().replace(/[^a-z0-9]/g, ""); }
function byNorm(map) { const o = {}; for (const k in map) o[normKey(k)] = map[k]; return o; }
function safeUrl(u) {
  const s = String(u || "").trim();
  if (!s) return "";
  if (/^(assets\/|https?:\/\/)/i.test(s)) return s;
  return "";
}
let _champByNorm = null, _itemByNorm = null, _augByNorm = null, _traitByNorm = null, _costByNorm = null;
/* The data's own missing-art image (Trait Ladder icon) — the fallback for
   any name with no specific icon, so nothing ever renders blank. */
function genericIcon() { return safeUrl((D19 && D19.augmentIcons && D19.augmentIcons["Trait Ladder"]) || ""); }
function itemIcon19(name) {
  if (!D19 || !D19.itemIcons) return "";
  if (D19.itemIcons[name]) return safeUrl(D19.itemIcons[name]);
  if (!_itemByNorm) _itemByNorm = byNorm(D19.itemIcons);
  const byN = _itemByNorm[normKey(name)];
  if (byN) return safeUrl(byN);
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
  if (D19.augmentIcons[name]) return safeUrl(D19.augmentIcons[name]);
  if (!_augByNorm) _augByNorm = byNorm(D19.augmentIcons);
  return safeUrl(_augByNorm[normKey(name)]) || genericIcon();
}
function traitIcon19(name) {
  if (!D19 || !D19.traitIcons) return "";
  if (D19.traitIcons[name]) return safeUrl(D19.traitIcons[name]);
  if (!_traitByNorm) _traitByNorm = byNorm(D19.traitIcons);
  return safeUrl(_traitByNorm[normKey(name)] || "");
}
function champCost19(name, fallback) {
  if (D19 && D19.championCosts) {
    if (D19.championCosts[name] != null) return D19.championCosts[name];
    if (!_costByNorm) _costByNorm = byNorm(D19.championCosts);
    if (_costByNorm[normKey(name)] != null) return _costByNorm[normKey(name)];
  }
  const d = champDetails19(name);
  return (d && d.cost) || fallback || 3;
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
  if (D19.championIcons[name]) return safeUrl(D19.championIcons[name]);
  if (!_champByNorm) _champByNorm = byNorm(D19.championIcons);
  return safeUrl(_champByNorm[normKey(name)] || "");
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
function faceHtml(url, name, extraCls, items) {
  const safe = safeUrl(url);
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  return `<span class="face ${extraCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
function thumbHtml(url, name) {
  const safe = safeUrl(url);
  return `<span class="thumb"><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
/* 56px square face for comp-detail unit rows */
function ufaceHtml(url, name, costCls, items) {
  const safe = safeUrl(url);
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  return `<span class="uface ${costCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}

const COST = { 1: "c1", 2: "c2", 3: "c3", 4: "c4", 5: "c5", 7: "c7" };
const TIER_ORDER = ["S", "A", "B", "C", "X"];
const TIER_IDX = { S: 0, A: 1, B: 2, C: 3, X: 4 };
function tierPill(t) { return `<span class="pill tier-${esc(t || "C")}">${esc(t || "?")}-TIER</span>`; }
function costPill(c) { return `<span class="pill cost-${c}">${c} cost</span>`; }
function tierFromAvg(avg) {
  if (avg <= 4.15) return "S";
  if (avg <= 4.42) return "A";
  if (avg <= 4.68) return "B";
  return "C";
}

/* ---------- Live/PBE Meta Stats Derivation (mirrors Android HybridMetaCompsMerger) ---------- */
const _metaCache = {};
function getEnvMetaStats(targetEnv) {
  const e = targetEnv || env;
  if (_metaCache[e]) return _metaCache[e];
  const comps = (COMPS && COMPS[e]) || [];
  const champAgg = {};
  const traitAgg = {};

  comps.forEach(comp => {
    const avg = Number(comp.avgPlacement) || 4.35;
    const top4 = Number(comp.top4Rate) || 52.0;
    const seenU = new Set();
    (comp.hex || []).forEach(h => {
      const k = normKey(h.unit);
      if (!k) return;
      const entry = champAgg[k] || (champAgg[k] = { avgs: [], top4s: [], items: {}, comps: [] });
      if (!seenU.has(k)) {
        seenU.add(k);
        entry.avgs.push(avg);
        entry.top4s.push(top4);
        entry.comps.push({ id: comp.id, title: comp.title, tier: comp.tier });
      }
      (h.items || []).forEach((it, idx) => {
        if (!it) return;
        entry.items[it] = (entry.items[it] || 0) + Math.max(1, 4 - idx) * 2;
      });
    });
    const seenT = new Set();
    (comp.traits || []).forEach(rawT => {
      const tName = String(rawT || "").replace(/^\d+\s+/, "").trim();
      const tk = normKey(tName);
      if (!tk || seenT.has(tk)) return;
      seenT.add(tk);
      const te = traitAgg[tk] || (traitAgg[tk] = { avgs: [], top4s: [], comps: [] });
      te.avgs.push(avg);
      te.top4s.push(top4);
      te.comps.push({ id: comp.id, title: comp.title, tier: comp.tier });
    });
  });

  const champions = {};
  Object.keys(champAgg).forEach(k => {
    const a = champAgg[k];
    const avg = Math.round((a.avgs.reduce((s, v) => s + v, 0) / a.avgs.length) * 100) / 100;
    const top4 = Math.round((a.top4s.reduce((s, v) => s + v, 0) / a.top4s.length) * 10) / 10;
    const topItems = Object.entries(a.items).sort((x, y) => y[1] - x[1]).map(x => x[0]).slice(0, 5);
    champions[k] = { tier: tierFromAvg(avg), avgPlacement: avg, top4Rate: top4, items: topItems, comps: a.comps.slice(0, 5) };
  });

  const traits = {};
  Object.keys(traitAgg).forEach(k => {
    const a = traitAgg[k];
    const avg = Math.round((a.avgs.reduce((s, v) => s + v, 0) / a.avgs.length) * 100) / 100;
    const top4 = Math.round((a.top4s.reduce((s, v) => s + v, 0) / a.top4s.length) * 10) / 10;
    traits[k] = { tier: tierFromAvg(avg), avgPlacement: avg, top4Rate: top4, comps: a.comps.slice(0, 5) };
  });

  _metaCache[e] = { champions, traits };
  return _metaCache[e];
}
function champMeta19(c) {
  const stats = getEnvMetaStats(env).champions[normKey(c.name)];
  if (stats) return stats;
  const fallbackTier = c.tier <= 1 ? "S" : (c.tier === 2 || (c.cost || 1) >= 5 ? "A" : ((c.cost || 1) === 4 ? "B" : "C"));
  return { tier: fallbackTier, avgPlacement: null, top4Rate: null, items: c.items || [], comps: [] };
}
function traitMeta19(name) {
  return getEnvMetaStats(env).traits[normKey(name)] || null;
}

/* ---------- data load (live set only — old sets are dropped on release) ---------- */
async function loadData() {
  try {
    D19 = await fetch("data/set19_pbe_catalog_preload.json").then(r => { if (!r.ok) throw new Error("set19 " + r.status); return r.json(); });
    loaded = true;
  } catch (e) { loadError = String(e && e.message || e); }
  try {
    COMPS = await fetch("data/set19_comps.json").then(r => { if (!r.ok) throw new Error("comps " + r.status); return r.json(); });
  } catch (e) { COMPS = { live: [], pbe: [] }; }
}

/* ---------- router ---------- */
const NAVPAGE = { meta: "meta", champs: "champs", champ: "champs", items: "items", item: "items", aug: "items", trait: "items", comps: "comps", comp: "comps", patches: "patches" };
function route() {
  const h = (location.hash || "#/meta").replace(/^#/, "");
  const parts = h.split("/").filter(Boolean);
  let page = parts[0] || "meta";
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
  const navPage = NAVPAGE[page] || "meta";
  $$("#nav a").forEach(a => a.classList.toggle("on", a.dataset.nav === navPage));
  $$("#topnav a").forEach(a => a.classList.toggle("on", a.dataset.nav === navPage));
  $("#favBtn").classList.toggle("on", page === "favs");
  if (!loaded) { $("#view").innerHTML = loadError ? `<div class="empty">Could not load data.<br><span class="small">${esc(loadError)}</span></div>` : `<div class="loading">Loading meta data…</div>`; return; }
  if (page === "meta") return renderMeta();
  if (page === "champs") return renderChamps19();
  if (page === "items") return renderItems19();
  if (page === "comps") return renderComps();
  if (page === "champ" && parts[1]) { renderChamps19(); return openChamp19Sheet(decodeURIComponent(parts[1]), "#/champs"); }
  if (page === "item" && parts[1]) { renderItems19("items"); return openItem19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "aug" && parts[1]) { renderItems19("augments"); return openAug19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "trait" && parts[1]) { renderItems19("traits"); return openTrait19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "patches") return renderPatches();
  if (page === "favs") return renderFavs();
  if (page === "about") return renderAbout();
  renderMeta();
}
window.addEventListener("hashchange", route);

/* ---------- shared bits ---------- */
function statStrip(cells) {
  return `<div class="stats">${cells.map(c => `<div><label>${esc(c[0])}</label><b class="${c[2] || ""}">${esc(c[1])}</b></div>`).join("")}</div>`;
}
function favStarBtn(kind, id, label) {
  const on = isFav(kind, id);
  return `<button class="btn ${on ? "gold" : "ghost"} block" data-fav="${esc(kind)}:${esc(encodeURIComponent(id))}">${on ? "★" : "☆"} ${on ? "Saved" : esc(label || "Save favorite")}</button>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-fav]");
  if (!b) return;
  const idx = b.dataset.fav.indexOf(":");
  if (idx < 0) return;
  const kind = b.dataset.fav.slice(0, idx);
  let id = b.dataset.fav.slice(idx + 1);
  try { id = decodeURIComponent(id); } catch (err) {}
  toggleFav(kind, id);
  toast(isFav(kind, id) ? "Saved to favorites" : "Removed from favorites");
  if (window.TFHAuth) window.TFHAuth.onLocalFavChange(kind, id);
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
  let compId = b.dataset.copycode;
  try { compId = decodeURIComponent(compId); } catch (err) {}
  const c = compById(compId);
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
    ? traits.map(t => `<span class="item-chip">${thumbHtml(traitIcon19(t), t)}${esc(t)}</span>`).join("")
    : `<span class="muted small">No traits in the data.</span>`;
  const itemsHtml = items.length
    ? items.map(n => `<span class="item-chip" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</span>`).join("")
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
  if (!_champPopTouch) {
    /* Desktop: hover owns the popup; a click elsewhere dismisses a pinned one. */
    if (!t && _champPopEl && !_champPopEl.contains(e.target)) hideChampPopup();
    return;
  }
  if (t) {
    /* Let interactive hex board handle its own touch taps cleanly */
    if (t.closest && t.closest(".hex-slot")) return;
    if (_champPopPinned && _champPopName === t.dataset.champ) return; /* 2nd tap: let the link work */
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

/* ---------- META (home) ---------- */
function renderMeta() {
  const heroChamps = d19Champs().sort((a, b) => (b.cost || 0) - (a.cost || 0) || a.name.localeCompare(b.name)).slice(0, 6);
  const heroFaces = heroChamps.map(c => {
    const url = champIcon19(c.name);
    return `<span class="hero-face c${c.cost || 1}" data-champ="${esc(c.name)}"><span class="init">${esc(initials(c.name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(c.name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
  }).join("");
  const n19Items = (D19.items || []).length, n19Augs = (D19.augments || []).length;
  $("#view").innerHTML = `
  <section>
    <div class="hero">
      <div class="hero-eyebrow">TACTICIAN'S FORGE</div>
      <h1>TFT's <em>Helper</em></h1>
      <p class="tag">LIVE meta, champion tier lists and comps — the whole set, on the big screen.</p>
      <div class="pills"><span class="pill gold">Set 19 · LIVE · Patch ${LIVE_PATCH}</span></div>
      <div class="hero-faces">${heroFaces}</div>
    </div>
    <h1>Meta snapshot</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} live since ${LIVE_LAUNCH} · patch ${LIVE_PATCH} · Data Dragon ${DD_VERSION}</p>
    <div class="meta-grid">
      <div class="card gold-border">
        <h3>Set 19 — LIVE</h3>
        <p class="meta">Prismatic Tour, the current ranked set. ${d19Champs().length} champions · ${n19Items} items · ${n19Augs} augments · ${d19Traits().length} traits</p>
        ${statStrip([["CHAMPIONS", String(d19Champs().length), ""], ["ITEMS", String(n19Items), ""], ["AUGMENTS", String(n19Augs), ""], ["TRAITS", String(d19Traits().length), "gold"]])}
        <div class="btn-row"><a class="btn gold" href="#/champs">Set 19 champions</a><a class="btn teal-o" href="#/items">Set 19 items &amp; augments</a></div>
      </div>
      <div class="card teal-border">
        <h3>Set 19 comps — ${env === "pbe" ? "PBE" : "LIVE"}</h3>
        <p class="meta">${(COMPS && COMPS.live || []).length} live comps · ${(COMPS && COMPS.pbe || []).length} PBE comps · tiers from ranked games, updated ${COMPS && COMPS.updatedAt ? esc(COMPS.updatedAt.slice(0, 10)) : "recently"}</p>
        ${statStrip([["LIVE COMPS", String((COMPS && COMPS.live || []).length), ""], ["PBE COMPS", String((COMPS && COMPS.pbe || []).length), ""], ["S-TIER LIVE", String(((COMPS && COMPS.live) || []).filter(c => c.tier === "S").length), "gold"], ["UPDATED", COMPS && COMPS.updatedAt ? esc(COMPS.updatedAt.slice(5, 10)) : "—", ""]])}
        <div class="btn-row"><a class="btn gold" href="#/comps" data-set-env="live">Live comps</a><a class="btn teal-o" href="#/comps" data-set-env="pbe">PBE comps</a></div>
      </div>
    </div>
    <div class="notice">Comps come from the same sources as the app — curated guides plus ranked-game stats, merged the same way. Full patch notes: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">Riot — TFT patch ${LIVE_PATCH}</a>.</div>
    <div class="notice">Unofficial companion — not endorsed by Riot Games. Champion &amp; item art © Riot Games, served from Data Dragon. <a href="#/about">About this site</a></div>
  </section>`;
}
/* ---------- CHAMPIONS — SET 19 LIVE / PBE ---------- */
const champ19UI = { q: "", cost: "all", trait: "all", tier: "all", groupBy: "tier" };
function renderChamps19() {
  const traits = d19Traits();
  $("#view").innerHTML = `
  <section>
    <h1>Set 19 champions — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${d19Champs().length} champions · live meta tiers &amp; tap any champion for details</p>
    ${envToggleHtml()}
    <div class="champ-tools">
      <input class="search" id="cq" type="search" placeholder="Search champions or traits…" value="${esc(champ19UI.q)}" autocomplete="off">
      <select class="sel" id="traitSel" style="margin-bottom:10px"><option value="all">All traits</option>${traits.map(t => `<option ${champ19UI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(t)}</option>`).join("")}</select>
      <select class="sel" id="groupSel" style="margin-bottom:10px">
        <option value="tier" ${champ19UI.groupBy === "tier" ? "selected" : ""}>Group by Tier</option>
        <option value="cost" ${champ19UI.groupBy === "cost" ? "selected" : ""}>Group by Cost</option>
      </select>
    </div>
    <div class="chips" id="tierChips">${["all", "S", "A", "B", "C"].map(t => `<button class="chip ${champ19UI.tier === t ? "on teal-on" : ""}" data-tier="${t}">${t === "all" ? "All tiers" : t + "-tier"}</button>`).join("")}</div>
    <div class="chips" id="costChips">${["all", "1", "2", "3", "4", "5", "7"].map(c => `<button class="chip ${champ19UI.cost === c ? "on" : ""}" data-cost="${c}">${c === "all" ? "All costs" : c + " cost"}</button>`).join("")}</div>
    <div id="champList"></div>
  </section>`;
  $("#cq").addEventListener("input", e => { champ19UI.q = e.target.value; renderChamp19List(); });
  $$("#tierChips .chip").forEach(b => b.addEventListener("click", () => { champ19UI.tier = b.dataset.tier; renderChamps19(); }));
  $$("#costChips .chip").forEach(b => b.addEventListener("click", () => { champ19UI.cost = b.dataset.cost; renderChamps19(); }));
  $("#traitSel").addEventListener("change", e => { champ19UI.trait = e.target.value; renderChamp19List(); });
  $("#groupSel").addEventListener("change", e => { champ19UI.groupBy = e.target.value; renderChamp19List(); });
  renderChamp19List();
}
function champCardHtml(c, meta) {
  const avgStr = meta.avgPlacement != null ? ` · ${meta.avgPlacement.toFixed(2)} avg` : "";
  return `<a class="unit ${COST[c.cost] || "c1"}" href="#/champ/${encodeURIComponent(c.name)}">
    <span class="utier tier-${esc(meta.tier)}">${esc(meta.tier)}</span>
    ${faceHtml(champIcon19(c.name), c.name, "", meta.items)}
    <span class="nm">${esc(c.name)}</span>
    <span class="sub2">${c.cost} cost${avgStr}</span>
  </a>`;
}
function renderChamp19List() {
  const q = champ19UI.q.trim().toLowerCase();
  let list = d19Champs().map(c => ({ c, meta: champMeta19(c) }));
  if (q) list = list.filter(({ c }) => c.name.toLowerCase().includes(q) || (c.traits || []).some(t => t.toLowerCase().includes(q)));
  if (champ19UI.cost !== "all") list = list.filter(({ c }) => String(c.cost) === champ19UI.cost);
  if (champ19UI.trait !== "all") list = list.filter(({ c }) => (c.traits || []).includes(champ19UI.trait));
  if (champ19UI.tier !== "all") list = list.filter(({ meta }) => meta.tier === champ19UI.tier);
  const el = $("#champList");
  if (!list.length) { el.innerHTML = `<div class="empty">No champions match that filter.</div>`; return; }
  if (champ19UI.groupBy === "tier") {
    el.innerHTML = ["S", "A", "B", "C"].map(tier => {
      const group = list.filter(x => x.meta.tier === tier).sort((a, b) =>
        (a.meta.avgPlacement != null ? a.meta.avgPlacement : 9) - (b.meta.avgPlacement != null ? b.meta.avgPlacement : 9) ||
        (b.c.cost || 0) - (a.c.cost || 0) || a.c.name.localeCompare(b.c.name));
      if (!group.length) return "";
      return `<div class="tier-head">${tierPill(tier)}<span class="bar"></span><span class="muted small">${group.length}</span></div>
      <div class="grid">${group.map(({ c, meta }) => champCardHtml(c, meta)).join("")}</div>`;
    }).join("");
  } else {
    el.innerHTML = [1, 2, 3, 4, 5, 7].map(cost => {
      const group = list.filter(x => x.c.cost === cost).sort((a, b) =>
        (TIER_IDX[a.meta.tier] ?? 9) - (TIER_IDX[b.meta.tier] ?? 9) || a.c.name.localeCompare(b.c.name));
      if (!group.length) return "";
      return `<div class="cost-head"><b class="c${cost}">${cost}-cost</b><span class="bar"></span><span class="muted small">${group.length}</span></div>
      <div class="grid">${group.map(({ c, meta }) => champCardHtml(c, meta)).join("")}</div>`;
    }).join("");
  }
}
function openChamp19Sheet(name, returnTo) {
  const c = champDetails19(name);
  if (!c) return;
  const meta = champMeta19(c);
  const bestItems = (meta.items && meta.items.length) ? meta.items : (c.items || []);
  openSheet(`
    <div class="detail-head ${COST[c.cost] || "c1"}">${faceHtml(champIcon19(c.name), c.name)}
      <div><h2 style="margin:0">${esc(c.name)}</h2>
      <div class="tag-row">${tierPill(meta.tier)}${costPill(c.cost)}<span class="pill ${env === "pbe" ? "teal" : "gold"}">${esc(envLabel())}</span></div></div>
    </div>
    ${meta.avgPlacement != null ? statStrip([["AVG", meta.avgPlacement.toFixed(2), ""], ["TOP 4", meta.top4Rate.toFixed(1) + "%", "gold"], ["COMPS", String(meta.comps.length), "purple"]]) : ""}
    <h2>Traits</h2>
    <div class="tag-row">${(c.traits || []).map(t => `<a class="item-chip" href="#/trait/${encodeURIComponent(t)}">${thumbHtml(traitIcon19(t), t)}${esc(t)}</a>`).join("") || `<span class="muted">—</span>`}</div>
    <h2>Ability — ${esc(c.abilityName || "")}</h2>
    <p class="kv">${esc(c.abilityDescription || "No ability text in the data.")}</p>
    <h2>Best items</h2>
    <div class="tag-row">${bestItems.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("") || `<span class="muted">—</span>`}</div>
    ${meta.comps.length ? `<h2>Best comps (${env === "pbe" ? "PBE" : "LIVE"})</h2><div class="tag-row">${meta.comps.map(mc => `<a class="item-chip" href="#/comp/${encodeURIComponent(mc.id)}">${tierPill(mc.tier)} ${esc(mc.title)}</a>`).join("")}</div>` : ""}
    <div style="margin-top:14px">${favStarBtn("champs", c.name, "Save champion")}</div>`, returnTo);
}

/* ---------- SHEETS (bottom sheets on phones, centred modal on PC) ---------- */
function openSheet(html, returnTo) {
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
  const it = (D19.items || []).find(x => x.name === name) || (D19.items || []).find(x => normKey(x.name) === normKey(name));
  if (!it) return;
  const icon = itemIcon19(it.name);
  const into = it.into || [], combine = it.combine || [];
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, it.name)}
      <div><h2 style="margin:0">${esc(it.name)}</h2>
      <div class="tag-row"><span class="pill ${env === "pbe" ? "teal" : "gold"}">${esc(envLabel())}</span>${it.radiant ? `<span class="pill">Radiant</span>` : ""}${it.artifact ? `<span class="pill">Artifact</span>` : ""}</div></div>
    </div>
    ${(it.bonus || []).map(b => `<p class="kv">${esc(b)}</p>`).join("")}
    <h2>Built from</h2>
    <div class="tag-row">${combine.length ? combine.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("") : `<span class="muted">Base component — not crafted.</span>`}</div>
    <h2>Builds into</h2>
    <div class="tag-row">${into.length ? into.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("") : `<span class="muted">—</span>`}</div>
    <div style="margin-top:14px">${favStarBtn("items", it.name, "Save item")}</div>`, returnTo);
}
function openAug19Sheet(name, returnTo) {
  const a = (D19.augments || []).find(x => x.name === name) || (D19.augments || []).find(x => normKey(x.name) === normKey(name));
  if (!a) return;
  const icon = augIcon19(a.name);
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, a.name)}
      <div><h2 style="margin:0">${esc(a.name)}</h2>
      <div class="tag-row"><span class="pill ${env === "pbe" ? "teal" : "gold"}">${esc(envLabel())}</span><span class="pill">${esc(a.tier || "")}</span></div></div>
    </div>
    <p class="kv">${esc(a.bonus || "")}</p>
    <div style="margin-top:14px">${favStarBtn("augments", a.name, "Save augment")}</div>`, returnTo);
}
function openTrait19Sheet(name, returnTo) {
  const canonical = d19Traits().find(t => t === name || normKey(t) === normKey(name)) || name;
  const holders = d19Champs().filter(c => (c.traits || []).includes(canonical)).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  if (!holders.length && !d19Traits().includes(canonical)) return;
  const tm = traitMeta19(canonical);
  openSheet(`
    <div class="detail-head">${thumbHtml(traitIcon19(canonical), canonical)}
      <div><h2 style="margin:0">${esc(canonical)}</h2>
      <div class="tag-row">${tm ? tierPill(tm.tier) : ""}<span class="pill ${env === "pbe" ? "teal" : "gold"}">${esc(envLabel())}</span><span class="pill">${holders.length} champions</span></div></div>
    </div>
    ${tm ? statStrip([["AVG", tm.avgPlacement.toFixed(2), ""], ["TOP 4", tm.top4Rate.toFixed(1) + "%", "gold"], ["COMPS", String(tm.comps.length), "purple"]]) : ""}
    <h2>Champions</h2>
    <div class="roster">${holders.map(c => `<a href="#/champ/${encodeURIComponent(c.name)}" title="${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")}</a>`).join("")}</div>
    ${tm && tm.comps.length ? `<h2>Top comps (${env === "pbe" ? "PBE" : "LIVE"})</h2><div class="tag-row">${tm.comps.map(mc => `<a class="item-chip" href="#/comp/${encodeURIComponent(mc.id)}">${tierPill(mc.tier)} ${esc(mc.title)}</a>`).join("")}</div>` : ""}`, returnTo);
}

/* ---------- ITEMS / AUGMENTS / TRAITS — SET 19 LIVE / PBE ---------- */
const item19UI = { tab: "items", q: "" };
function renderItems19(tab) {
  if (tab) item19UI.tab = tab;
  $("#view").innerHTML = `
  <section>
    <h1>Set 19 items, augments &amp; traits — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap any row for details</p>
    ${envToggleHtml()}
    <div class="chips" id="itemTabs">
      ${[["items", "Items"], ["augments", "Augments"], ["traits", "Traits"]].map(([k, l]) => `<button class="chip ${item19UI.tab === k ? "on teal-on" : ""}" data-tab="${k}">${l}</button>`).join("")}
    </div>
    <input class="search" id="iq" type="search" placeholder="Search…" value="${esc(item19UI.q)}" autocomplete="off">
    <div id="itemList"></div>
  </section>`;
  $$("#itemTabs .chip").forEach(b => b.addEventListener("click", () => { item19UI.tab = b.dataset.tab; renderItems19(); }));
  $("#iq").addEventListener("input", e => { item19UI.q = e.target.value; renderItem19List(); });
  renderItem19List();
}
function renderItem19List() {
  const q = item19UI.q.trim().toLowerCase();
  const L = $("#itemList");
  if (item19UI.tab === "items") {
    let list = (D19.items || []).slice().sort((a, b) => a.name.localeCompare(b.name));
    if (q) list = list.filter(i => i.name.toLowerCase().includes(q) || (i.bonus || []).join(" ").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(i => `<a class="row" href="#/item/${encodeURIComponent(i.name)}">${thumbHtml(itemIcon19(i.name), i.name)}<span class="body"><b>${esc(i.name)}</b><span>${esc((i.bonus || [])[0] || "")}${(i.into || []).length ? " · builds into " + i.into.length : ""}</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No items match.</div>`}</div>`;
  } else if (item19UI.tab === "augments") {
    let list = (D19.augments || []).slice().sort((a, b) => a.name.localeCompare(b.name));
    if (q) list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(a => `<a class="row" href="#/aug/${encodeURIComponent(a.name)}">${thumbHtml(augIcon19(a.name), a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc((a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No augments match.</div>`}</div>`;
  } else {
    let list = d19Traits().map(t => ({ name: t, meta: traitMeta19(t) }));
    if (q) list = list.filter(x => x.name.toLowerCase().includes(q));
    list.sort((a, b) => {
      const ta = a.meta ? (TIER_IDX[a.meta.tier] ?? 9) : 9;
      const tb = b.meta ? (TIER_IDX[b.meta.tier] ?? 9) : 9;
      if (ta !== tb) return ta - tb;
      const aa = a.meta ? a.meta.avgPlacement : 9;
      const ab = b.meta ? b.meta.avgPlacement : 9;
      return aa - ab || a.name.localeCompare(b.name);
    });
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(({ name: t, meta }) => `<a class="row" href="#/trait/${encodeURIComponent(t)}">${thumbHtml(traitIcon19(t), t)}<span class="body"><b>${esc(t)}${meta ? ` <span class="pill tier-${esc(meta.tier)}" style="font-size:10px;padding:1px 6px">${esc(meta.tier)}</span>` : ""}</b><span>${d19TraitCount(t)} champions${meta ? ` · avg ${meta.avgPlacement.toFixed(2)} · top 4 ${meta.top4Rate.toFixed(1)}%` : ""}</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No traits match.</div>`}</div>`;
  }
}

/* ---------- COMPS ---------- */
const compUI = { q: "", tier: "all", trait: "all", sort: "tier", favOnly: false };
function compTraitsForEnv() {
  const s = new Set();
  compsForEnv().forEach(c => (c.traits || []).forEach(t => {
    const clean = String(t || "").replace(/^\d+\s+/, "").trim();
    if (clean) s.add(clean);
  }));
  return Array.from(s).sort();
}
function renderComps() {
  const list = compsForEnv();
  const tiers = ["S", "A", "B", "C", "X"];
  const traits = compTraitsForEnv();
  $("#view").innerHTML = `
  <section>
    <h1>Meta comps — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${list.length} comps · tiers from ranked games · updated ${COMPS && COMPS.updatedAt ? esc(COMPS.updatedAt.slice(0, 10)) : "recently"}</p>
    ${envToggleHtml()}
    <div class="comp-tools">
      <input class="search" id="compq" type="search" placeholder="Search comps, units or traits…" value="${esc(compUI.q)}" autocomplete="off">
      <select class="sel" id="compTraitSel"><option value="all">All traits</option>${traits.map(t => `<option ${compUI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(t)}</option>`).join("")}</select>
      <select class="sel" id="compSortSel">
        <option value="tier" ${compUI.sort === "tier" ? "selected" : ""}>Sort: Tier</option>
        <option value="avg" ${compUI.sort === "avg" ? "selected" : ""}>Sort: Avg Place</option>
        <option value="top4" ${compUI.sort === "top4" ? "selected" : ""}>Sort: Top 4%</option>
        <option value="win" ${compUI.sort === "win" ? "selected" : ""}>Sort: Win%</option>
        <option value="pick" ${compUI.sort === "pick" ? "selected" : ""}>Sort: Pick%</option>
      </select>
    </div>
    <div class="chips" id="compTierChips">
      <button class="chip ${compUI.tier === "all" ? "on" : ""}" data-tier="all">All tiers</button>
      ${tiers.map(t => `<button class="chip ${compUI.tier === t ? "on" : ""}" data-tier="${t}">${t}-tier</button>`).join("")}
      <button class="chip ${compUI.favOnly ? "on" : ""}" data-favonly="1">★ Favorites</button>
    </div>
    <div id="compList"></div>
    <p class="muted small" style="margin-top:10px">Comp data: curated guides + ranked-game stats, merged the same way as the app. Tiers: S ≤ 4.15 avg · A ≤ 4.42 · B ≤ 4.68 · else C. Tap a comp for the interactive hex board, level guide and items.</p>
  </section>`;
  $("#compq").addEventListener("input", e => { compUI.q = e.target.value; renderCompList(); });
  $("#compTraitSel").addEventListener("change", e => { compUI.trait = e.target.value; renderCompList(); });
  $("#compSortSel").addEventListener("change", e => { compUI.sort = e.target.value; renderCompList(); });
  $$("#compTierChips .chip").forEach(b => b.addEventListener("click", () => {
    if (b.dataset.favonly) { compUI.favOnly = !compUI.favOnly; }
    else { compUI.tier = b.dataset.tier; }
    renderComps();
  }));
  renderCompList();
}
function compCardHtml(c) {
  return `<a class="comp-card" href="#/comp/${encodeURIComponent(c.id)}">
    <div class="comp-top"><b>${esc(c.title)}</b>${tierPill(c.tier)}</div>
    <div class="comp-meta">${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")} · avg ${esc(String(c.avgPlacement))} · top 4 ${esc(String(c.top4Rate))}% · win ${esc(String(c.winRate))}%</div>
    <div class="comp-traits">${(c.traits || []).slice(0, 4).map(t => `<span class="pill">${esc(t)}</span>`).join("")}</div>
    <div class="roster">${(c.hex || []).slice(0, 9).map(h => faceHtml(champIcon19(h.unit), h.unit, COST[champCost19(h.unit, h.cost)] || "c1", h.items)).join("")}</div>
    <div class="comp-src">${isFav("comps", c.id) ? "★ Saved · " : ""}${esc(c.sourceLabel || "")}</div>
  </a>`;
}
function renderCompList() {
  const q = compUI.q.trim().toLowerCase();
  let list = compsForEnv().slice();
  if (compUI.tier !== "all") list = list.filter(c => c.tier === compUI.tier);
  if (compUI.trait !== "all") list = list.filter(c => (c.traits || []).some(t => t.replace(/^\d+\s+/, "").trim() === compUI.trait));
  if (compUI.favOnly) list = list.filter(c => isFav("comps", c.id));
  if (q) list = list.filter(c =>
    c.title.toLowerCase().includes(q) ||
    (c.coreUnits || []).some(u => u.toLowerCase().includes(q)) ||
    (c.traits || []).some(t => t.toLowerCase().includes(q)) ||
    (c.playstyle || "").toLowerCase().includes(q));
  const el = $("#compList");
  if (!list.length) { el.innerHTML = `<div class="empty">${compsForEnv().length ? "No comps match that filter." : "Comp data has not loaded yet — check back after the next site build."}</div>`; return; }

  const cmp = (a, b) => {
    if (compUI.sort === "avg") return (a.avgPlacement || 9) - (b.avgPlacement || 9);
    if (compUI.sort === "top4") return (b.top4Rate || 0) - (a.top4Rate || 0);
    if (compUI.sort === "win") return (b.winRate || 0) - (a.winRate || 0);
    if (compUI.sort === "pick") return (b.pickRate || 0) - (a.pickRate || 0);
    return (TIER_IDX[a.tier] ?? 9) - (TIER_IDX[b.tier] ?? 9) || (a.avgPlacement || 9) - (b.avgPlacement || 9);
  };

  if (compUI.sort !== "tier") {
    list.sort(cmp);
    el.innerHTML = `<div class="comp-grid">${list.map(compCardHtml).join("")}</div>`;
    return;
  }
  el.innerHTML = ["S", "A", "B", "C", "X"].map(tier => {
    const group = list.filter(c => c.tier === tier).sort(cmp);
    if (!group.length) return "";
    return `<div class="tier-head">${tierPill(tier)}<span class="bar"></span><span class="muted small">${group.length}</span></div>
    <div class="comp-grid">${group.map(compCardHtml).join("")}</div>`;
  }).join("");
}

/* ---------- Interactive Staggered Hex Board (matches Android TftHexBoard.kt) ---------- */
let _boardState = null;
function initBoardState(comp) {
  if (_boardState && _boardState.compId === comp.id) return _boardState;
  _boardState = {
    compId: comp.id,
    mirrored: false,
    modified: false,
    selectedSlot: null,
    units: (comp.hex || []).map(h => Object.assign({}, h, { items: (h.items || []).slice() }))
  };
  return _boardState;
}
function hexBoardSectionHtml(comp) {
  const st = initBoardState(comp);
  const grid = Array.from({ length: 28 }, () => null);
  st.units.forEach(h => {
    if (h.row != null && h.col != null && h.row >= 0 && h.row < 4 && h.col >= 0 && h.col < 7) {
      grid[h.row * 7 + h.col] = h;
    }
  });
  let rowsHtml = "";
  for (let r = 0; r < 4; r++) {
    let rowCells = "";
    for (let c = 0; c < 7; c++) {
      const idx = r * 7 + c;
      const h = grid[idx];
      const isSel = st.selectedSlot === idx;
      const isDrop = st.selectedSlot !== null && !isSel;
      if (h) {
        const cost = champCost19(h.unit, h.cost);
        const stars = Math.max(1, Math.min(3, h.stars || 2));
        const starStr = "★".repeat(stars);
        const items = (h.items || []).slice(0, 3);
        const itemsHtml = items.length
          ? `<div class="hex-items">${items.map(it => {
              const u = itemIcon19(it);
              return u ? `<img src="${esc(u)}" alt="${esc(it)}" title="${esc(it)}">` : "";
            }).join("")}</div>` : "";
        rowCells += `<div class="hex-slot filled ${COST[cost] || "c1"}${h.carry ? " carry" : ""}${isSel ? " selected" : ""}${isDrop ? " drop-target" : ""}" data-hex-slot="${idx}" role="button" tabindex="0" aria-label="${esc(h.unit)}${items.length ? " — " + esc(items.join(", ")) : ""}">
          <span class="hex-stars${stars >= 3 ? " s3" : ""}">${starStr}</span>
          <div class="hex-frame"><div class="hex-inner">${faceHtml(champIcon19(h.unit), h.unit, "", items)}</div></div>
          ${itemsHtml}
          <span class="hex-name">${esc(h.unit)}</span>
        </div>`;
      } else {
        rowCells += `<div class="hex-slot${isDrop ? " drop-target" : ""}" data-hex-slot="${idx}" role="button" tabindex="0" aria-label="Empty hex row ${r + 1} column ${c + 1}">
          <div class="hex-frame"><div class="hex-inner"></div></div>
        </div>`;
      }
    }
    rowsHtml += `<div class="hex-row${r % 2 === 1 ? " odd" : ""}">${rowCells}</div>`;
  }

  let selBarHtml = "";
  if (st.selectedSlot !== null && grid[st.selectedSlot]) {
    const h = grid[st.selectedSlot];
    const cost = champCost19(h.unit, h.cost);
    const det = champDetails19(h.unit);
    const traits = (det && det.traits) || [];
    const items = h.items || [];
    selBarHtml = `<div class="hex-sel-bar">
      ${faceHtml(champIcon19(h.unit), h.unit, COST[cost] || "c1", items)}
      <div class="hex-sel-info">
        <b><a href="#/champ/${encodeURIComponent(h.unit)}">${esc(h.unit)}</a>${h.carry ? ` <span class="pill gold" style="font-size:10px;padding:1px 6px">Carry</span>` : ""}</b>
        <span class="small">${cost} cost${traits.length ? " · " + esc(traits.join(" · ")) : ""} · tap any hex to move or swap</span>
      </div>
      <div class="hex-sel-items">${items.length
        ? items.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("")
        : `<span class="muted small">No items</span>`}</div>
    </div>`;
  }

  return `<div class="board-card" id="hexBoardCard">
    <div class="board-head">
      <div>
        <h2>Hex Board Positioning</h2>
        <p class="sub">Frontline (top) → Backline (bottom) · Tap unit to inspect or move</p>
      </div>
      <div class="board-actions">
        ${st.modified || st.mirrored ? `<button class="mini-btn ghost" id="boardResetBtn" type="button">↺ Reset</button>` : ""}
        <button class="mini-btn" id="boardMirrorBtn" type="button">⇄ Mirror</button>
      </div>
    </div>
    <div class="hex-arena"><div class="hex-rows">${rowsHtml}</div></div>
    ${selBarHtml}
  </div>`;
}
function bindHexBoardEvents(comp) {
  const card = $("#hexBoardCard");
  if (!card) return;
  const rerenderBoard = () => {
    const wrap = $("#hexBoardWrap");
    if (!wrap) return;
    wrap.innerHTML = hexBoardSectionHtml(comp);
    bindHexBoardEvents(comp);
  };
  const mirrorBtn = $("#boardMirrorBtn", card);
  if (mirrorBtn) mirrorBtn.addEventListener("click", () => {
    const st = initBoardState(comp);
    st.mirrored = !st.mirrored;
    st.selectedSlot = null;
    st.units.forEach(u => { if (u.col != null) u.col = 6 - u.col; });
    rerenderBoard();
  });
  const resetBtn = $("#boardResetBtn", card);
  if (resetBtn) resetBtn.addEventListener("click", () => {
    _boardState = null;
    initBoardState(comp);
    rerenderBoard();
  });
  $$("[data-hex-slot]", card).forEach(el => {
    el.addEventListener("click", () => {
      const idx = Number(el.dataset.hexSlot);
      const r = Math.floor(idx / 7), c = idx % 7;
      const st = initBoardState(comp);
      const atTarget = st.units.find(u => u.row === r && u.col === c);
      if (st.selectedSlot === null) {
        if (atTarget) { st.selectedSlot = idx; rerenderBoard(); }
        return;
      }
      if (st.selectedSlot === idx) {
        st.selectedSlot = null;
        rerenderBoard();
        return;
      }
      const sr = Math.floor(st.selectedSlot / 7), sc = st.selectedSlot % 7;
      const moving = st.units.find(u => u.row === sr && u.col === sc);
      if (moving) {
        if (atTarget) { atTarget.row = sr; atTarget.col = sc; }
        moving.row = r; moving.col = c;
        st.modified = true;
      }
      st.selectedSlot = null;
      rerenderBoard();
    });
  });
}

function unitRowHtml(h) {
  const cost = champCost19(h.unit, h.cost);
  const items = h.items || [];
  return `<div class="urow${h.carry ? " carry-row" : ""}">
    <a href="#/champ/${encodeURIComponent(h.unit)}">${ufaceHtml(champIcon19(h.unit), h.unit, COST[cost] || "c1", items)}</a>
    <div class="ubody"><b><a href="#/champ/${encodeURIComponent(h.unit)}">${esc(h.unit)}</a>${h.carry ? ` <span class="pill gold">Carry</span>` : ""}${h.stars >= 3 ? ` <span class="pill">3★</span>` : ""}</b>
    <span>${cost} cost${items.length ? " · " + esc(items.join(" · ")) : " · no items"}</span></div>
    <div class="uitems">${items.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("")}</div>
  </div>`;
}
function renderCompDetail(id) {
  const c = compById(id);
  if (!c) { renderComps(); return; }
  if (_boardState && _boardState.compId !== c.id) _boardState = null;
  const sortedUnits = (c.hex || []).slice().sort((a, b) =>
    (!!b.carry - !!a.carry) || ((b.items || []).length - (a.items || []).length) || (champCost19(b.unit, b.cost) - champCost19(a.unit, a.cost)));
  const stageHtml = (c.levelGuide || []).map(s => `
    <div class="stage">
      <div class="stage-head"><b>${esc(s.label)}</b><span class="muted small">${esc(s.timing || "")}</span></div>
      <div class="roster">${(s.units || []).map(u => faceHtml(champIcon19(u), u, COST[champCost19(u)] || "c1")).join("")}</div>
      ${s.tip ? `<p class="kv" style="margin-top:6px">${esc(s.tip)}</p>` : ""}
    </div>`).join("");
  $("#view").innerHTML = `
  <section>
    <p><a href="#/comps">← All comps</a></p>
    <h1>${esc(c.title)}</h1>
    <p class="sub">${esc(c.metaTitle || "")}</p>
    <div class="tag-row">${tierPill(c.tier)}<span class="pill ${c.env === "pbe" ? "teal" : "gold"}">${esc(c.env === "pbe" ? "PBE · " + PBE_PATCH : "LIVE · " + LIVE_PATCH)}</span><span class="pill">${esc(c.playstyle || "")}</span>${c.difficulty ? `<span class="pill">${esc(c.difficulty)}</span>` : ""}</div>
    ${statStrip([["AVG", String(c.avgPlacement), ""], ["TOP 4", String(c.top4Rate) + "%", "gold"], ["WIN", String(c.winRate) + "%", "purple"], ["PICK", String(c.pickRate) + "%", ""]])}
    <div class="btn-row">
      ${favStarBtn("comps", c.id, "Save Favorite")}
      ${c.teamPlannerCode ? `<button class="btn teal-o" data-copycode="${esc(encodeURIComponent(c.id))}">⧉ Copy Team Planner Code</button>` : ""}
    </div>
    <div class="comp-layout">
      <div>
        <div id="hexBoardWrap">${hexBoardSectionHtml(c)}</div>
        <h2>Active Synergies &amp; Traits</h2>
        <div class="tag-row">${(c.traits || []).map(t => {
          const name = t.replace(/^\d+\s+/, "");
          return `<a class="item-chip" href="#/trait/${encodeURIComponent(name)}">${thumbHtml(traitIcon19(name), name)}${esc(t)}</a>`;
        }).join("") || `<span class="muted">—</span>`}</div>
        <h2>Full Board Roster &amp; Unit Items (${sortedUnits.length} Units)</h2>
        ${sortedUnits.map(unitRowHtml).join("")}
      </div>
      <div>
        <h2>Level guide &amp; transitions</h2>
        ${stageHtml || `<p class="muted">No level guide in the source data.</p>`}
        <h2>Early board</h2>
        <div class="roster">${(c.early || []).map(u => faceHtml(champIcon19(u.unit), u.unit, COST[champCost19(u.unit)] || "c1", u.items)).join("") || `<span class="muted">—</span>`}</div>
        ${(c.early || []).some(u => (u.items || []).length) ? `<p class="muted small" style="margin-top:6px">${(c.early || []).filter(u => (u.items || []).length).map(u => esc(u.unit) + ": " + esc(u.items.join(", "))).join(" · ")}</p>` : ""}
        ${c.levelUps && c.levelUps.length ? `<h2>Level-up units</h2><div class="roster">${c.levelUps.map(u => faceHtml(champIcon19(u), u, COST[champCost19(u)] || "c1")).join("")}</div>` : ""}
        ${(c.augments || []).length ? `<h2>Augments</h2><div class="tag-row">${c.augments.map(n => `<a class="item-chip" href="#/aug/${encodeURIComponent(n)}">${thumbHtml(augIcon19(n), n)}${esc(n)}</a>`).join("")}</div>` : ""}
        ${(c.carousel || []).length ? `<h2>Carousel priority</h2><div class="tag-row">${c.carousel.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</a>`).join("")}</div>` : ""}
        ${(c.tips || []).length ? `<h2>Tips</h2><ul class="tips">${c.tips.map(t => `<li><b>${esc(t.stage)}:</b> ${esc(t.tip)}</li>`).join("")}</ul>` : ""}
        <p class="muted small" style="margin-top:12px">Source: ${esc(c.sourceLabel || "")} · Set 19 · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}<br>Made By JS96 + MK</p>
      </div>
    </div>
  </section>`;
  bindHexBoardEvents(c);
}
/* ---------- PATCHES ---------- */
function renderPatches() {
  const isPbe = env === "pbe";
  $("#view").innerHTML = `
  <section>
    <h1>Patches — ${isPbe ? "PBE" : "LIVE"}</h1>
    <p class="sub">Live and upcoming patch status for TFT</p>
    ${envToggleHtml()}
    <div class="meta-grid">
      <div class="card ${isPbe ? "" : "gold-border"}">
        <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span><span class="pill">Launched ${LIVE_LAUNCH}</span></div>
        <p class="meta" style="margin-top:8px">Set 19 “Prismatic Tour” is live — 94 champions, unlockable champions, 7-cost units, music band traits (K/DA, Pentakill, Heartsteel, True Damage, 8-Bit, Hyperpop) and reworked core items.</p>
        <p class="meta">Champion/item data: Data Dragon ${DD_VERSION}.</p>
        <p class="meta">Full notes: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">Riot — TFT patch ${LIVE_PATCH}</a></p>
      </div>
      <div class="card ${isPbe ? "gold-border" : "teal-border"}">
        <div class="tag-row"><span class="pill teal">PBE · ${PBE_PATCH}</span><span class="pill">Live patch ${NEXT_PATCH_LABEL}</span></div>
        <p class="meta" style="margin-top:8px">First balance patch for Prismatic Tour, on the Public Beta Environment now, scheduled live ${NEXT_PATCH_LABEL} (Riot patch calendar).</p>
        <p class="meta">PBE comps: <a href="#/comps" data-set-env="pbe">Meta comps — PBE</a> (${(COMPS && COMPS.pbe || []).length} comps with PBE stats).</p>
      </div>
    </div>
    <div class="notice">Patch alerts (push notifications when a new patch ships) are an Android-only feature in the app and are <b>not</b> in this web v2. Patch info here is updated when the site is rebuilt from the app repo.</div>
    <h2 class="teal">Official patch notes</h2>
    <p class="kv">Full notes live on Riot's site: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">teamfighttactics.leagueoflegends.com — TFT patch ${LIVE_PATCH}</a> · <a href="https://www.leagueoflegends.com/en-gb/news/tags/patch-notes/" target="_blank" rel="noopener">leagueoflegends.com — patch notes</a></p>
  </section>`;
}

/* ---------- FAVORITES / ABOUT ---------- */
function renderFavs() {
  /* Favorites are resolved against the CURRENT set only. Anything saved
     from a removed set simply doesn't resolve and is skipped — the page
     never breaks on stale favorites. */
  const champ19Favs = (favs.champs || []).map(id => { const c = champDetails19(id); return c ? { name: c.name, cost: c.cost } : null; }).filter(Boolean);
  const item19Favs = (favs.items || []).map(id => { const it = (D19.items || []).find(i => i.name === id || normKey(i.name) === normKey(id)); return it ? { name: it.name } : null; }).filter(Boolean);
  const aug19Favs = (favs.augments || []).map(id => { const a = (D19.augments || []).find(x => x.name === id || normKey(x.name) === normKey(id)); return a ? { name: a.name } : null; }).filter(Boolean);
  const compFavs = (favs.comps || []).map(id => compById(id)).filter(Boolean);
  const empty = !champ19Favs.length && !item19Favs.length && !aug19Favs.length && !compFavs.length;
  $("#view").innerHTML = `
  <section>
    <h1>My favorites</h1>
    <p class="sub">Champions, items and augments save on this device only. Comp favorites sync with the app when signed in with Google.</p>
    <div id="syncCard"></div>
    ${empty ? `<div class="empty">Nothing saved yet.<br><span class="small">Tap ☆ on any champion, item, augment or comp to save it here.</span></div>` : `
    ${compFavs.length ? `<h2>Comps</h2>${compFavs.map(c => `<a class="row" href="#/comp/${encodeURIComponent(c.id)}">${faceHtml(champIcon19(c.carryName || (c.coreUnits || [])[0]), c.title)}<span class="body"><b>${esc(c.title)}</b><span>${esc(c.tier)}-tier · ${esc(c.playstyle || "")} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}</span></span><span class="chev">›</span></a>`).join("")}` : ""}
    ${champ19Favs.length ? `<h2>Set 19 champions</h2><div class="grid">${champ19Favs.map(c => `<a class="unit ${COST[c.cost] || "c1"}" href="#/champ/${encodeURIComponent(c.name)}">${faceHtml(champIcon19(c.name), c.name)}<span class="nm">${esc(c.name)}</span></a>`).join("")}</div>` : ""}
    ${item19Favs.length ? `<h2>Set 19 items</h2>${item19Favs.map(i => `<a class="row" href="#/item/${encodeURIComponent(i.name)}">${thumbHtml(itemIcon19(i.name), i.name)}<span class="body"><b>${esc(i.name)}</b><span>Set 19</span></span></a>`).join("")}` : ""}
    ${aug19Favs.length ? `<h2>Set 19 augments</h2>${aug19Favs.map(a => `<a class="row" href="#/aug/${encodeURIComponent(a.name)}">${thumbHtml(augIcon19(a.name), a.name)}<span class="body"><b>${esc(a.name)}</b><span>Set 19</span></span></a>`).join("")}` : ""}`}
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}
function renderAbout() {
  $("#view").innerHTML = `
  <section>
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
      • Meta comps — curated guides plus ranked-game stats (LIVE) and PBE stats, merged the same way as the app; rebuilt by fetch_comps.py on every site build.<br>
      • Old sets are removed when a new set releases, like the app does — this site only ever shows the current live set.<br>
      • Data on this site updates when the site is rebuilt from the app repo — there is no live auto-update on the website yet.</p>
    </div>
    <h2 class="teal">What's in v2 — and what isn't</h2>
    <div class="card">
      <p class="kv">In: Set 19 live (patch ${LIVE_PATCH}) and PBE (${PBE_PATCH}), champion/item/augment/trait tier browsers, meta comps with interactive hex boards, Mirror &amp; tap-to-move positioning, Team Planner codes, level guides, patches, on-device favorites, Google sign-in with cloud-synced comp favorites, and a proper desktop website layout.<br><br>
      Not in v2: the floating live-match overlay (Android-only), push notifications, APK self-updates.</p>
    </div>
    <div class="footer">TFT's Helper web v2 · Set 19 live (patch ${LIVE_PATCH}) · Data Dragon ${DD_VERSION}</div>
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}

/* ---------- boot ---------- */
$("#favBtn").addEventListener("click", () => { location.hash = "#/favs"; });
const dataReadyPromise = loadData().then(() => { route(); });

/* Bridge for auth.js (classic scripts: top-level let/const are not on window). */
window.TFH = {
  ready: dataReadyPromise,
  get favs() { return favs; },
  get guides() {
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
