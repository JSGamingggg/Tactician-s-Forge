/* Tactician's Forge — web v2. Static SPA. Data: data/*.json.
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
let TEAM_CODES = null; /* data/teamplanner_codes.json: { live: {normKey: "3hex"}, pbe: {...} } */
let AUG_TIERS = null; /* data/augment_tiers.json: Forge editorial tier list (judgement, NOT stats) keyed by augment id */
let ITEM_USE = null; /* data/item_best_use.json: Forge editorial best-use guide (judgement, NOT stats) keyed by item name — the catalog's item identifier */
let COMP_EXPLAINERS = null; /* data/comp_explainers.json: Forge editorial "Why this comp works" panels (our read, NOT stats) keyed by comp id; top comps only — no entry means no panel */
let COMP_DIFFICULTY = null; /* data/comp_difficulty.json: Forge editorial comp difficulty labels (our judgement, NOT stats) keyed by comp id; a comp with no entry carries no label */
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
  /* After a patch goes live, a stale "<live>-PBE" label in the data must
     not linger: PBE is the next patch. (19.2 dry run, 7 Dec 2026.) */
  if (LIVE_PATCH && PBE_PATCH && parseFloat(PBE_PATCH) <= parseFloat(LIVE_PATCH) && NEXT_PATCH_KEY) {
    PBE_PATCH = NEXT_PATCH_KEY + "-PBE";
  }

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
/* Overhaul (22 Dec 2026): ONE global LIVE/PBE state. `env` above is
   the single source of truth, persisted in localStorage; the shell
   switch (top bar on mobile, rail on desktop) is painted from it on
   every route, and every screen reads compsForEnv()/envLabel().
   In-page toggles no longer exist — pages show a mirror line only. */
function paintGlobalPatchSwitch() {
  $$(".global-patch-switch").forEach(el => { el.innerHTML = envToggleHtml(); });
  $$(".global-patch-note").forEach(el => {
    el.textContent = env === "pbe" ? "PBE \u2014 small samples, stats still forming" : "";
    el.hidden = env !== "pbe";
  });
}
function envMirrorLineHtml() {
  /* Removed 27 Dec 2026 (declutter pass): the LIVE/PBE switch is sticky in
     the top bar (and in the desktop rail), so this line repeated it on
     eight pages and pushed real content down. The current environment
     stays visible in the switch itself at all times. */
  return "";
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
   environment choice, saved player searches, saved Riot ID, builder
   and finder choices). Used by the clear-device-data button on the
   favourites page. There are no user accounts: this device storage
   is the only place any of it lives. */
const LOCAL_DATA_KEYS = [FAV_KEY, "tfh-skins-v1", "tfh-env-v1", "tfh-player-searches-v1",
  "tfh-my-riot-id-v1", "tfh-builder-teams-v1", "tfh-builder-draft-v1",
  "tfh-finder-v1", "tfh-patch-notes-seen-v1",
  "tfh-patch-notes-notified-v1", "tf-comp-overlay-geom-v1",
  "tf-comp-overlay-popout-v1", "tfh-daily-v1", "tfh-tierbuilder-v1"];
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
  const r = $("#toastRoot"); if (!r) return; r.innerHTML = `<div class="toast">${esc(msg)}</div>`;
  clearTimeout(toastTimer); toastTimer = setTimeout(() => { r.innerHTML = ""; }, 2200);
}

/* ---------- icon resolvers (URLs come from the data file) ---------- */
/* Champion icon keys use the catalog's spelling ("KSante", "Dr Mundo",
   "Kaisa") while comp data uses display names ("K'Sante", "Dr. Mundo",
   "Kai'Sa") — so lookups fall back to a punctuation-insensitive match. */
/* Champion skins toggle (7 Dec 2026): ON = set skin art (default,
   current look); OFF = base champion icon. TFT-only units with no base
   icon keep their skin art either way. Persisted on this device only. */
const SKINS_KEY = "tfh-skins-v1";
let showSkins = true;
try { showSkins = localStorage.getItem(SKINS_KEY) !== "off"; } catch (e) {}
function setShowSkins(on) {
  showSkins = !!on;
  try { localStorage.setItem(SKINS_KEY, showSkins ? "on" : "off"); } catch (e) {}
}
const BASE_ICON_KEYS = { wukong: "MonkeyKing", renataglasc: "Renata", nunuwillump: "Nunu",
  drmundo: "DrMundo", ksante: "KSante", leesin: "LeeSin", missfortune: "MissFortune",
  twistedfate: "TwistedFate", kaisa: "Kaisa" };
/* TFT-only units: skins-off must show genuinely different art, not the
   same set-skin icon re-cropped. Alune/Kobuko use their older-set art,
   Baron Nashor his previous-set art, Smeech/Tibbers (no older art
   exists) their full splash. Locke is a League champion, so the normal
   base-icon path below already resolves him. */
const TFT_ONLY_ICONS = {
  alune: "14.14.1/img/tft-champion/TFT11_Alune.png",
  smeech: "16.23.1/img/tft-champion/DA_Smeech19_Splash.png",
  tibbers: "16.23.1/img/tft-champion/DA_Tibbers19_Splash.png",
  baronnashor: "16.20.1/img/tft-champion/TFT16_BaronNashor_splash_centered_0.png",
  kobuko: "16.23.1/img/tft-champion/TFT15_Kobuko.png" };
function baseChampIcon19(name) {
  const norm = normKey(name).replace(/kda$|truedamage$/, "");
  if (!norm) return "";
  const host = "https://dd" + "ragon.leagueoflegends.com/cdn/16.23.1/img/";
  if (TFT_ONLY_ICONS[norm]) return "https://dd" + "ragon.leagueoflegends.com/cdn/" + TFT_ONLY_ICONS[norm];
  const key = BASE_ICON_KEYS[norm] || norm.replace(/^./, c => c.toUpperCase());
  return host + "champion/" + key + ".png";
}
function champIcon19(name) {
  if (!showSkins) { const base = baseChampIcon19(name); if (base) return base; }
  if (!D19 || !D19.championIcons) return "";
  if (D19.championIcons[name]) return D19.championIcons[name];
  if (!_champByNorm) _champByNorm = byNorm(D19.championIcons);
  return _champByNorm[normKey(name)] || "";
}
function skinsToggleHtml() {
  return `<button type="button" class="fav-toggle ${showSkins ? "on" : ""}" data-skins-toggle aria-pressed="${showSkins}" title="Show champions with their set skins, or with base icons">🎨 Skins ${showSkins ? "on" : "off"}</button>`;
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
function faceHtml(url, name, extraCls, items, carry) {
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  const safe = safeUrl(url);
  return `<span class="face ${extraCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" decoding="async" onerror="this.remove()">` : ""}${carry ? `<span class="carry-badge" title="Carry" aria-label="Carry">⚔</span>` : ""}${typeof isUnlockable === "function" && isUnlockable(name) ? `<span class="lock-badge" title="Unlockable" aria-label="Unlockable">🔓</span>` : ""}</span>`;
}
function thumbHtml(url, name, extraCls) {
  const safe = safeUrl(url);
  return `<span class="thumb${extraCls ? " " + esc(extraCls) : ""}"><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" decoding="async" onerror="this.remove()">` : ""}</span>`;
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
function ufaceHtml(url, name, costCls, items, carry) {
  const itemsAttr = Array.isArray(items) ? ` data-champ-items="${esc(JSON.stringify(items))}"` : "";
  const safe = safeUrl(url);
  return `<span class="uface ${costCls || ""}" data-champ="${esc(name)}"${itemsAttr}><span class="init">${esc(initials(name))}</span>${safe ? `<img src="${esc(safe)}" alt="${esc(name)}" loading="lazy" decoding="async" onerror="this.remove()">` : ""}${carry ? `<span class="carry-badge" title="Carry" aria-label="Carry">⚔</span>` : ""}${typeof isUnlockable === "function" && isUnlockable(name) ? `<span class="lock-badge" title="Unlockable" aria-label="Unlockable">🔓</span>` : ""}</span>`;
}

const COST = { 1: "c1", 2: "c2", 3: "c3", 4: "c4", 5: "c5", 7: "c7" };
/* Tier helpers — currently unused (Set 19 meta tiers are still forming);
   kept for when the app's Set 19 data update brings tier lists. */
const TIER_ORDER = ["S", "A", "B", "C", "X"];
function tierPill(t) { return `<span class="pill tier-${esc(t || "C")}">${t === "X" ? "UNRATED" : esc(t || "?") + "-TIER"}</span>`; }
function tierText(t) { return t === "X" ? "unrated" : (t || "?") + "-tier"; }
/* X = unrated guide with no ranked stats yet. It must never sit on a comp
   that HAS stats (stale data showed avg 4.73 / 1,719 games as X-TIER,
   18 Dec 2026): derive the tier the avg place earns instead. */
function normalizeCompTiers(data) {
  for (const env of ["live", "pbe"]) for (const c of (data && data[env]) || []) {
    if (c.tier === "X" && hasRealStats(c))
      c.tier = c.avgPlacement <= 4.15 ? "S" : c.avgPlacement <= 4.42 ? "A" : c.avgPlacement <= 4.68 ? "B" : "C";
  }
  return data;
}
function costPill(c) { return `<span class="pill cost-${c}">${c} cost</span>`; }

/* ---------- data load (live set only — old sets are dropped on release) ---------- */
async function loadData() {
  try {
    D19 = await fetch("data/set19_pbe_catalog_preload.json").then(r => { if (!r.ok) throw new Error("set19 " + r.status); return r.json(); });
    loaded = true;
  } catch (e) { loadError = String(e && e.message || e); }
  try {
    COMPS = normalizeCompTiers(await fetch("data/set19_comps.json").then(r => { if (!r.ok) throw new Error("comps " + r.status); return r.json(); }));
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
  /* Team Planner code table (champion -> 3-hex slot), written by
     fetch_comps.py alongside the comps. The builder's code import/export
     reads it; if it is missing the builder says so instead of guessing. */
  try {
    TEAM_CODES = await fetch("data/teamplanner_codes.json").then(r => { if (!r.ok) throw new Error("codes " + r.status); return r.json(); });
  } catch (e) { TEAM_CODES = null; }
  try {
    AUG_TIERS = await fetch("data/augment_tiers.json").then(r => { if (!r.ok) throw new Error("aug tiers " + r.status); return r.json(); });
  } catch (e) { AUG_TIERS = null; }
  try {
    ITEM_USE = await fetch("data/item_best_use.json").then(r => { if (!r.ok) throw new Error("item use " + r.status); return r.json(); });
  } catch (e) { ITEM_USE = null; }
  try {
    COMP_EXPLAINERS = await fetch("data/comp_explainers.json").then(r => { if (!r.ok) throw new Error("comp explainers " + r.status); return r.json(); });
  } catch (e) { COMP_EXPLAINERS = null; }
  try {
    COMP_DIFFICULTY = await fetch("data/comp_difficulty.json").then(r => { if (!r.ok) throw new Error("comp difficulty " + r.status); return r.json(); });
  } catch (e) { COMP_DIFFICULTY = null; }
  try {
    REFRESH_STATUS = await fetch("data/refresh_status.json").then(r => r.ok ? r.json() : null);
  } catch (e) { REFRESH_STATUS = null; }
  syncActiveSetMeta();
  paintStaleBanner(); paintOfflineBanner();
}
/* Staleness alarm: comps refresh every few minutes when the pipeline is
   healthy, so data older than 2 hours means a refresh fell back to the
   previous copy. Say so plainly instead of presenting it as current. */
function paintOfflineBanner() {
  let el = document.getElementById("offlineBanner");
  if (navigator.onLine) { if (el) el.remove(); return; }
  if (!el) {
    el = document.createElement("div");
    el.id = "offlineBanner"; el.className = "stale-banner"; el.setAttribute("role", "status");
    document.body.insertBefore(el, document.querySelector("main"));
  }
  el.textContent = "You are offline — showing the last saved data on this device" + (LIVE_PATCH ? " (LIVE patch " + LIVE_PATCH + (COMPS && COMPS.updatedAt ? ", saved " + fmtStamp(COMPS.updatedAt) : "") + ")" : "") + ". It may be stale until you reconnect.";
}
window.addEventListener("offline", paintOfflineBanner);
window.addEventListener("online", () => { paintOfflineBanner(); paintStaleBanner(); });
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
const NAVPAGE = { home: "tonight", tonight: "tonight", comps: "comps", comp: "comps", champs: "comps", champ: "comps", items: "comps", item: "comps", aug: "comps", trait: "comps", tierlist: "comps", augtierlist: "comps", itemexplorer: "comps", crosslookup: "comps", browse: "comps", early: "comps", finder: "solver", solver: "solver", builder: "forge", favs: "forge", forge: "forge", unlocks: "forge", patches: "forge", guides: "forge", tools: "forge", about: "forge", support: "forge", daily: "forge", tierbuilder: "forge", player: "forge", beginner: "forge", positioning: "forge", leveling: "forge", econ: "forge", quests: "forge", collab: "forge", search: "", privacy: "forge", terms: "forge", compare: "comps", champcompare: "comps", review: "forge", wrapped: "forge" };
function route() {
  const h = (location.hash || "#/").replace(/^#/, "");
  const parts = h.split("/").filter(Boolean);
  let page = parts[0] || "home";
  /* Leaving the builder forgets which share/comp link was applied, so
     opening the same link again reloads that board instead of keeping
     whatever edits (or clear) happened since. */
  if (page !== "builder") builderUI.applied = "";
  /* The Meta page was removed 5 Dec 2026 — the split-screen homepage is
     the home route now. Old #/meta links land on the homepage. */
  if (page === "meta") { history.replaceState(null, "", "#/"); page = "home"; }
  /* Overhaul aliases (22 Dec 2026): Tonight is the home route, Solver
     is the finder route, My Forge is the hub route. */
  if (page === "tonight") { history.replaceState(null, "", "#/"); page = "home"; }
  if (page === "solver") { history.replaceState(null, "", "#/finder"); page = "finder"; }
  /* Accounts were removed 7 Dec 2026; the standalone player page was
     folded into My Forge on 27 Dec 2026 (audit #89) — old #/profile
     and #/player links land on My Forge, where the saved Riot ID now
     lives as a card on this device. Player lookup itself stays off. */
  if (page === "profile") { history.replaceState(null, "", "#/forge"); page = "forge"; }
  if (page === "player") { history.replaceState(null, "", "#/forge"); page = "forge"; }
  /* Old PBE routes now point at the live Set 19 pages (Set 19 is live). */
  if (page === "champs-pbe") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "items-pbe") { history.replaceState(null, "", "#/items"); page = "items"; }
  /* Old Set 18 archive routes now point at the live Set 19 pages — the
     archive was removed when Set 19 released, like the app does. */
  if (page === "champs-18") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "items-18") { history.replaceState(null, "", "#/items"); page = "items"; }
  if (page === "champ-18") { history.replaceState(null, "", "#/champs"); page = "champs"; }
  if (page === "item-18" || page === "aug-18" || page === "trait-18") { history.replaceState(null, "", "#/items"); page = "items"; }
  if (page === "comp" && !parts[1]) { history.replaceState(null, "", "#/comps"); page = "comps"; }
  /* Mobile back button + bottom-nav highlight on every page (comp
     detail included — it used to return before this ran). */
  const _backBtn = document.getElementById("mobileBackBtn");
  /* Audit #19 (27 Dec 2026): ONE back control. The header button is
     for detail pages only — the bottom-nav destinations (Tonight,
     Comps, Solver, My Forge) and the Browse browser are roots, not
     details, so it hides there; the in-content "← Home" links that
     duplicated it are removed. */
  if (_backBtn) _backBtn.classList.toggle("show", !["home", "comps", "finder", "forge", "browse"].includes(page));
  const navPage = NAVPAGE[page] || "";
  paintGlobalPatchSwitch();
  $$("[data-nav]").forEach(a => a.classList.toggle("on", a.dataset.nav === navPage));
  if (page === "comp" && parts[1]) {
    if (!loaded) { $("#view").innerHTML = loadError ? `<div class="empty">Could not load data.<br><span class="small">${esc(loadError)}</span></div>` : `<div class="loading">Loading Tactician's Forge…</div>`; return; }
    return renderCompDetail(decodeURIComponent(parts[1]));
  }
  browseActive = (page === "browse");
  if (page === "privacy") return renderPrivacy();
  if (page === "terms") return renderTerms();
  if (page === "support") return renderSupport();
  if (!loaded) { $("#view").innerHTML = loadError ? `<div class="empty">Could not load data.<br><span class="small">${esc(loadError)}</span></div>` : `<div class="loading">Loading Tactician's Forge…</div>`; return; }
  if (page === "home") return renderHome();
  if (page === "browse") return renderBrowse(parts[1] || null);
  if (page === "champs") return renderChamps19();
  if (page === "tierlist") return renderTierList();
  if (page === "augtierlist") return renderAugTierList();
  if (page === "itemexplorer") return renderItemExplorer();
  if (page === "crosslookup") { crossUI.mode = parts[1] === "item" ? "item" : "unit"; crossUI.sel = parts[2] ? decodeURIComponent(parts[2]) : ""; return renderCrossLookup(); }
  if (page === "items") { item19UI.tab = "items"; return renderItems19(); }
  if (page === "comps") return renderComps();
  if (page === "champ" && parts[1]) { renderChamps19(); return openChamp19Sheet(decodeURIComponent(parts[1]), "#/champs"); }
  if (page === "item" && parts[1]) { renderItems19(null, "items"); return openItem19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "aug" && parts[1]) { renderItems19(null, "augments"); return openAug19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "trait" && parts[1]) { renderItems19(null, "traits"); return openTrait19Sheet(decodeURIComponent(parts[1]), "#/items"); }
  if (page === "patches") return renderPatches();
  if (page === "contact") { location.hash = "#/"; return; } /* contact page removed 7 Dec 2026 */
  if (page === "favs") return renderFavs();
  if (page === "forge") return renderForge();
  if (page === "compare") return renderCompare();
  if (page === "champcompare") return renderChampCompare();
  if (page === "review") return renderReview();
  if (page === "wrapped") return renderWrapped();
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
  if (page === "builder") return renderBuilder(parts.slice(1));
  if (page === "finder") return renderFinder();
  if (page === "search") return renderSearch();
  if (page === "early") return renderEarly();
  if (page === "daily") return renderDaily(parts.slice(1));
  if (page === "tierbuilder") return renderTierBuilder(parts.slice(1));
  renderHome();
}
/* A detail sheet is a modal over the current page: when the user actually
   navigates (hash change — top/bottom nav, back link, comp card), the
   sheet must go with the old page instead of floating over the new one.
   Only the hashchange path clears it: route() is also called after a
   favourite toggle, and a sheet's own "Save favourite" button must not
   close the sheet under the user's finger. */
if ("scrollRestoration" in history) history.scrollRestoration = "manual";
/* Comp navigation scroll (7 Dec 2026): opening a comp detail (card,
   pivot or variant link) starts at the top of the new comp; returning
   to the comps list restores where the list was left. Other pages load
   at the top as before. */
let _lastHash = location.hash || "#/";
let _compsListScrollY = 0;
window.addEventListener("hashchange", () => {
  const prevPage = (_lastHash || "#/").replace(/^#\//, "").split("/")[0];
  const page = (location.hash || "#/").replace(/^#\//, "").split("/")[0];
  if (prevPage === "comps") _compsListScrollY = window.scrollY;
  _lastHash = location.hash || "#/";
  clearSheets(); route();
  if (page === "comps" && prevPage === "comp") {
    requestAnimationFrame(() => window.scrollTo(0, _compsListScrollY));
  } else if (page !== "comps") {
    requestAnimationFrame(() => window.scrollTo(0, 0));
  }
});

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
  route();
});

/* ---------- copy Team Planner code (same code as the app's Code button) ---------- */
/* B: conditional comp logic (21 Dec 2026), parity with the app.
   "If you get X, do Y" from this comp's own listed traits, board items,
   opener and augments plus catalogue trait/artifact facts. No augment
   win-rates, nothing invented. */
function conditionalLogicLines(c) {
  const lines = [];
  const hex = (c.hex || []).filter(h => h && h.unit);
  const carry = hex.find(h => h.carry) || hex.find(h => h.unit === c.carryName) || null;
  const unitTraits = name => {
    const d = champDetails19(name);
    return (d && d.traits) || [];
  };
  const isArtifact = name => {
    const it = (D19.items || []).find(x => x.name === name);
    return !!(it && it.artifact);
  };
  let traitMatch = null;
  for (const raw of c.traits || []) {
    const m = String(raw).trim().match(/^(\d+)\s+(.+)$/);
    if (m) { traitMatch = { count: Number(m[1]), trait: m[2].trim() }; break; }
  }
  if (traitMatch && hex.length) {
    const { count, trait } = traitMatch;
    const holder = hex
      .filter(h => !unitTraits(h.unit).some(t => t.toLowerCase() === trait.toLowerCase()))
      .sort((a, b) =>
        ((b.unit === (carry && carry.unit)) - (a.unit === (carry && carry.unit))) ||
        (((b.items || []).length > 0) - ((a.items || []).length > 0)) ||
        ((b.cost || 0) - (a.cost || 0)))[0];
    lines.push(holder
      ? [`If you get a ${trait} emblem`,
        `Put it on ${holder.unit} — ${holder.unit} does not already count for ${trait}, so the emblem takes the trait from ${count} to ${count + 1} on this board. If ${holder.unit}'s item slots are full, drop the weakest listed item for it. [Calculated]`]
      : [`If you get a ${trait} emblem`,
        `Every unit on this board already counts for ${trait} or the trait list is full, so it adds nothing here — hold it for a splash unit instead of forcing it on. [Calculated]`]);
  }
  const artifactHolder = hex.find(h => (h.items || []).some(isArtifact));
  if (artifactHolder) {
    const artifact = artifactHolder.items.find(isArtifact);
    lines.push([`If an artifact choice offers ${artifact}`,
      `Take it for ${artifactHolder.unit} — it is already the listed item on ${artifactHolder.unit} in this comp, ahead of a generic completed item.`]);
  } else if (carry && (carry.items || []).length) {
    lines.push(["If an artifact choice offers something else",
      `No artifact is listed on this board, so do not force one onto ${carry.unit} — finish the listed items (${carry.items.join(", ")}) first.`]);
  }
  const opener = [...new Set((c.early || []).map(u => u && u.unit).filter(Boolean))].slice(0, 5);
  if (opener.length) {
    const holder = ((c.early || []).find(u => (u.items || []).length) || {}).unit || opener[0];
    const carryItems = carry ? (carry.items || []).slice(0, 2) : [];
    lines.push([`If your opener is ${opener.join(", ")}`,
      `Field it and hold ${carryItems.length ? carryItems.join(" and ") : "completed items"} on ${holder}, then swap the items across when ${carry ? carry.unit : "the carry"} is upgraded. Bench pairs of the opener instead of chasing a perfect trait board early.`]);
  }
  const augments = [...new Set(c.augments || [])].slice(0, 3);
  if (augments.length) {
    lines.push([`If offered ${augments.join(", ")}`,
      "These are this comp's listed augments — pick the one that matches the items and units you actually have, not just the rarest colour. No augment win-rates are shown: that data does not exist in the feed."]);
  }
  return lines;
}

/* Comp-detail conditional section (fix 22 Dec 2026): renderCompDetail
   has called conditionalLogicHtml since the A+B push but the function
   was never defined — every comp page threw and stayed on the loading
   screen. Defined now from conditionalLogicLines, matching the app's
   "If you get it — conditional calls" card and the concept's
   IF YOU GET IT rows. */
function conditionalLogicHtml(c) {
  const lines = conditionalLogicLines(c);
  if (!lines.length) return "";
  return `<section class="conditional-logic">
    <div class="rb-sec-head pink">IF YOU GET IT</div>
    <p class="muted small" style="margin-bottom:8px">Decisions for the emblem, artifact, opener and augment choices this comp actually lists. Built from the board above — nothing invented.</p>
    ${lines.map(([t, b]) => `<div class="card cond-row"><p class="kv"><b>${esc(t)}:</b> ${esc(b)}</p></div>`).join("")}
  </section>`;
}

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
/* One-tap comp code (A, 21 Dec 2026). Use the comp's listed code only
   when it is a well-formed code for this set whose filled slots match
   its stated unit count; otherwise generate one honestly from the
   comp's core units (hex board as fallback) through
   data/teamplanner_codes.json — same "02" + 10 x 3-hex + TFTSetN format
   the builder uses. Units with no code-table entry are named as
   skipped, never silently dropped, and no code is shown at all when
   nothing can be encoded. Codes carry champions only. */
function compCodeFor(c) {
  if (!c) return null;
  const listed = String(c.teamPlannerCode || "").trim();
  const m = new RegExp("^02([0-9a-f]{30})TFTSet" + LIVE_SET_NUM + "$", "i").exec(listed);
  if (m) {
    const filled = (m[1].toLowerCase().match(/.{3}/g) || []).filter(x => x !== "000").length;
    if (filled > 0 && (!c.teamPlannerUnits || filled === c.teamPlannerUnits)) {
      return { code: listed, units: filled, skipped: (c.teamPlannerSkipped || []).slice(), generated: false };
    }
  }
  const names = [];
  const seen = new Set();
  ((c.coreUnits && c.coreUnits.length ? c.coreUnits : (c.hex || []).map(h => h.unit)) || [])
    .forEach(n => { const k = normKey(n); if (n && k && !seen.has(k)) { seen.add(k); names.push(n); } });
  const slots = [], skipped = [];
  names.forEach(n => {
    const hx = teamCodeFor(n, c.env || env);
    if (hx && /^[0-9a-f]{3}$/i.test(hx) && slots.length < 10) slots.push(hx.toLowerCase());
    else skipped.push(n);
  });
  if (!slots.length) return null;
  return {
    code: "02" + slots.join("") + "000".repeat(10 - slots.length) + "TFTSet" + LIVE_SET_NUM,
    units: slots.length, skipped, generated: true
  };
}
function copyCodeBtnHtml(c, cls) {
  const cc = compCodeFor(c);
  if (!cc) return "";
  return `<button type="button" class="btn gold copy-code-btn ${cls || ""}" data-copycode="${esc(c.id)}" aria-label="Copy Team Planner code for ${esc(c.title)}">⧉ Copy comp code · ${cc.units} units</button>`;
}
function compCodePanelHtml(c) {
  const cc = compCodeFor(c);
  if (!cc) return `<div class="card comp-code-panel"><h2>Comp code</h2><p class="muted small">No Team Planner code can be built for this comp yet — its units have no code-table entries, so none is invented.</p></div>`;
  return `<div class="card comp-code-panel">
    <div class="comp-code-head"><h2>Comp code</h2><span class="pill">${cc.generated ? "Built from core units" : "Listed code"}</span></div>
    ${copyCodeBtnHtml(c, "block")}
    <code class="comp-code-text" aria-label="Team Planner code">${esc(cc.code)}</code>
    <p class="muted small">One tap copies it — paste into TFT's Team Planner. Champions only: no items, stars or positions.${cc.skipped.length ? " Skips " + esc(cc.skipped.join(", ")) + " (no code-table entry)." : ""}</p>
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target.closest("[data-copycode]");
  if (!b) return;
  const c = compById(decodeURIComponent(b.dataset.copycode));
  const cc = c && compCodeFor(c);
  if (!cc) { toast("No Team Planner code for this comp yet."); return; }
  const envLabel = c.env === "pbe" ? "PBE" : "LIVE";
  const skipped = cc.skipped.length ? " • Skipped: " + cc.skipped.join(", ") : "";
  const original = b.textContent;
  const done = () => {
    toast(`Copied ${envLabel} (TFTSet${LIVE_SET_NUM}) code • ${cc.units} units${skipped} • Paste in TFT`);
    b.textContent = "✓ Copied — paste in TFT";
    b.classList.add("copied");
    setTimeout(() => { b.textContent = original; b.classList.remove("copied"); }, 2200);
  };
  const fail = () => toast("Copy failed — your browser blocked it. The code is shown on the comp page to copy by hand.");
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(cc.code).then(done, () => fallbackCopy(cc.code, done, fail));
  } else fallbackCopy(cc.code, done, fail);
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
      <span class="face${cost ? " c" + cost : ""}"><span class="init">${esc(initials(displayName))}</span>${iconUrl ? `<img src="${esc(iconUrl)}" alt="${esc(displayName)}" loading="lazy" decoding="async">` : ""}</span>
      <div><b>${esc(displayName)}</b>
      <div class="tag-row" style="margin:4px 0 0">${cost ? costPill(cost) : ""}<span class="pill gold">Set ${LIVE_SET_NUM}</span></div></div>
    </div>
    <div class="champ-pop-label">Traits</div>
    <div class="tag-row">${traitsHtml}</div>
    <div class="champ-pop-label">${esc(itemsLabel)}</div>
    <div class="tag-row">${itemsHtml}</div>${(() => {
      const u = typeof unlockFor === "function" ? unlockFor(name) : null;
      if (!u) return "";
      const cc = currentCompFromHash();
      const inComp = compContainsUnit(cc, name);
      return `<div class="champ-pop-label">Unlock</div>
    <p class="kv" style="margin:0 0 4px">🔓 ${esc(u.condition)} ${u.level ? "Level " + esc(String(u.level)) + " required." : "No level gate."} <span class="pill">Riot fact</span></p>${inComp ? `
    <p class="kv" style="margin:0"><b>Until they unlock:</b> ${esc(untilUnlockAdviceText(cc))}</p>` : ""}`;
    })()}`;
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
/* ---------- Home Reborn (21 Dec 2026) ----------
   Home = today's game, not a menu: a deterministic Comp of the Day
   (the strongest comp on current data — see compOfTheDay), a
   Play Tonight rail (solver / overlay / daily game / beginner path)
   and a patch-diff rail for saved comps. Nothing is personalised or
   tracked — the pick is derived from the date and the public comp
   list only, favourites never leave this device. */
function compOfTheDay() {
  /* Strongest pick of the day (22 Dec 2026, Jordon's call): NOT a
     rotation — the #1 comp on current data for this environment.
     Tier-first (audit #15, 27 Dec 2026): if any S-tier comp has a
     solid sample (>=1,000 games), the pick comes from those, so the
     headline can never again sit on a comp the tier system calls B.
     Otherwise the pool needs real stats AND a solid sample, using
     the site's own sample bands: large (>=10,000 games) first,
     relaxing to moderate (>=1,000), then any real stats, so a
     tiny-sample fluke can never win and the card is never empty
     while stats exist. Ranked by average placement (lowest wins),
     tie-break Top 4 rate, then Win rate. Deterministic for a given
     data snapshot — the pick follows the data. */
  const live = compsForEnv().filter(c => hasRealStats(c));
  if (!live.length) return null;
  const byResults = (a, b) =>
    (a.avgPlacement ?? 99) - (b.avgPlacement ?? 99) ||
    (b.top4Rate ?? 0) - (a.top4Rate ?? 0) ||
    (b.winRate ?? 0) - (a.winRate ?? 0);
  const sPool = live.filter(c => c.tier === "S" && (Number(c.games) || 0) >= 1000);
  if (sPool.length) return sPool.slice().sort(byResults)[0];
  let pool = live;
  for (const floor of [10000, 1000, 0]) {
    const p = live.filter(c => (Number(c.games) || 0) >= floor);
    if (p.length) { pool = p; break; }
  }
  return pool.slice().sort(byResults)[0];
}
/* Patch stamp on the Tonight home (Reborn design, 22 Dec 2026).
   Restored 27 Dec 2026: the definition was dropped from app.js while
   renderHome kept calling it, which threw a ReferenceError and left
   the Tonight page blank on web and in the APK WebView. */
function homePatchStampHtml() {
  const liveGames = ((COMPS && COMPS.live) || []).reduce((s, c) => s + (Number(c.games) || 0), 0);
  return `<div class="rb-stamp">
    <div class="rb-stamp-main">PATCH ${esc(livePatchLabel())} · LIVE</div>
    <div class="rb-stamp-sub">Data ${esc(relAgo(compsStampFor("live")))}${liveGames ? " · " + esc(fmtNum(liveGames)) + " games" : ""} · PBE ${esc(pbePatchLabel())} separate</div>
  </div>`;
}
function homeCotdHtml() {
  const c = compOfTheDay();
  if (!c) return "";
  const r = itemRolesFor(c);
  const carry = r.carry[0], tank = r.tank[0];
  return `<div class="rb-cotd">
    <div class="rb-sec-head gold">★ COMP OF THE DAY</div>
    <p class="rb-sec-sub">The strongest comp on this patch right now — best results of any comp with a solid sample behind it.</p>
    <div class="rb-cotd-top"><span class="rb-tier tier-${esc(c.tier || "C")}">${esc(c.tier || "?")}</span><span class="rb-cotd-title">${esc(c.title)}</span></div>
    <div class="rb-stats">${hasRealStats(c) ? "Avg " + esc(String(c.avgPlacement)) + " · Top4 " + esc(String(c.top4Rate)) + "% · Win " + esc(String(c.winRate)) + "%" : "Stats forming"}${c.playstyle ? " · " + esc(c.playstyle) : ""} · strongest on current data</div>
    ${compRosterHtml(c)}
    ${compUnlocksHtml(c)}
    ${carry ? `<p class="rb-line"><b>⚔ Carry:</b> ${esc(carry.unit)} — ${esc((carry.items || []).join(" / "))}</p>` : ""}
    ${tank ? `<p class="rb-line"><b>🛡 Tank:</b> ${esc(tank.unit)} — ${esc((tank.items || []).join(" / "))}</p>` : ""}
    <div class="rb-actions">
      ${copyCodeBtnHtml(c, "rb-copy")}
      <a class="btn ghost" href="#/comp/${encodeURIComponent(c.id)}">Open the comp</a>
      <button type="button" class="btn ghost" data-discordcopy="${esc(c.id)}">💬 Copy for Discord</button>
    </div>
  </div>`;
}
function homeTopCompsHtml() {
  const top = compsForEnv().filter(c => hasRealStats(c))
    .slice().sort((a, b) => (a.avgPlacement ?? 99) - (b.avgPlacement ?? 99)).slice(0, 4);
  if (!top.length) return "";
  return `<div class="rb-sec-head teal">PLAY TONIGHT \u2014 TOP COMPS \u00b7 ${esc(envLabel())}</div>
  <p class="rb-sec-sub">The best-performing comps on this patch right now, ranked by real results. Pick one and play.</p>
  <div class="rb-rows">${top.map(c => { const r = itemRolesFor(c); const carry = r.carry[0], tank = r.tank[0]; return `<a class="rb-row deckrow" href="#/comp/${encodeURIComponent(c.id)}">
    <span class="rb-tier sm tier-${esc(c.tier || "C")}">${esc(c.tier || "?")}</span>
    <span class="rb-row-main"><b>${esc(c.title)}</b><span class="rb-row-sub stats-line">Avg ${esc(String(c.avgPlacement))} \u00b7 Top4 ${esc(String(c.top4Rate))}% \u00b7 Win ${esc(String(c.winRate))}%${c.playstyle ? " \u00b7 " + esc(c.playstyle) : ""} \u00b7 ${esc(sampleBand(c))}</span>${carry ? `<span class="rb-row-sub">\u2694 Carry: ${esc(carry.unit)} \u2014 ${esc((carry.items || []).join(" / "))}</span>` : ""}${tank ? `<span class="rb-row-sub">🛡 Tank: ${esc(tank.unit)} \u2014 ${esc((tank.items || []).join(" / "))}</span>` : ""}</span>
    <span class="rb-row-faces">${(c.hex || []).slice(0, 5).map(h => faceHtml(champIcon19(h.unit), h.unit, COST[(D19.championCosts && D19.championCosts[h.unit]) || h.cost] || "c1", h.items, h.carry || h.unit === c.carryName)).join("")}</span>
  </a>`; }).join("")}</div>`;
}
function homePlayTonightHtml() {
  const cotd = compOfTheDay();
  const liveN = ((COMPS && COMPS.live) || []).length;
  const row = (href, title, sub, extra) => `<a class="rb-row rb-link-row" href="${href}"${extra || ""}><span class="rb-row-main"><b>»&ensp;${title}</b><span class="rb-row-sub">${sub}</span></span></a>`;
  return `<div class="rb-sec-head teal">PLAY TONIGHT</div>
  <div class="rb-rows">
    ${row("#/finder", "I got… what do I play?", "Tap what you hit — get the comp + the reason")}
    ${row("#/daily", "Daily game", "Six guesses, local streak — no account, nothing uploaded")}
    ${row("#/beginner", "Beginner path + econ trainer", "The first TFT path a new player can actually finish")}
    <div class="rb-row rb-link-row no-link"><span class="rb-row-main"><b>»&ensp;Offline pack ready</b><span class="rb-row-sub">${liveN} comps cached · works with no signal</span></span></div>
  </div>`;
}
function homeFavPatchHtml() {
  const ids = (favs.comps || []).slice(0, 3);
  const comps = ids.map(id => compById(id)).filter(Boolean);
  if (!comps.length) return "";
  return `<div class="rb-sec-head pink">YOUR FAVOURITES — PATCH DIFF</div>
  <div class="rb-rows">${comps.map(c => {
    const chips = patchChangeChipsHtml(c);
    return `<a class="rb-row" href="#/comp/${encodeURIComponent(c.id)}">
    <span class="rb-row-main"><b>${esc(c.title)}</b>${chips ? `<span class="rb-row-sub">${chips}</span>` : ""}</span>
    <span class="rb-fav-side">${esc(c.tier || "?")} · avg ${hasRealStats(c) ? esc(String(c.avgPlacement)) : "—"}${chips ? "" : `<span class="rb-same">— same</span>`}</span>
  </a>`; }).join("")}</div>`;
}
function homeForgeHtml(selfPage) {
  const ids = (favs.comps || []).slice(0, 3);
  const comps = ids.map(id => compById(id)).filter(Boolean);
  const head = `<div class="rb-sec-head pink">YOUR FORGE</div>`;
  if (!comps.length) return selfPage ? "" : head + `<div class="rb-rows"><a class="rb-row rb-link-row" href="#/forge"><span class="rb-row-main"><b>»&ensp;My Forge</b><span class="rb-row-sub">Save a comp and it shows here, patch-checked. Builder, unlocks and patch notes live in My Forge too.</span></span></a></div>`;
  return head + `<div class="rb-rows">${comps.map(c => {
    const chips = patchChangeChipsHtml(c);
    return `<a class="rb-row" href="#/comp/${encodeURIComponent(c.id)}">
    <span class="rb-row-main"><b>${esc(c.title)}</b>${chips ? `<span class="rb-row-sub">${chips}</span>` : ""}</span>
    <span class="rb-fav-side">${esc(c.tier || "?")} · avg ${hasRealStats(c) ? esc(String(c.avgPlacement)) : "—"}${chips ? "" : `<span class="rb-same">— same</span>`}</span>
  </a>`; }).join("")}
  ${selfPage ? "" : `<a class="rb-row rb-link-row" href="#/forge"><span class="rb-row-main"><b>»&ensp;Open My Forge</b><span class="rb-row-sub">Saved, builder, unlocks, patch notes</span></span></a>`}</div>`;
}
function renderHome() {
  $("#view").innerHTML = `
  <section class="home tonight-home">
    <div class="rb-brand">
      <img class="rb-logo" src="logo.svg" width="44" height="44" decoding="async" alt="Tactician's Forge logo" onerror="this.remove()">
      <div class="rb-brand-text"><h1 class="rb-brand-name">TONIGHT</h1>
      <p class="rb-brand-sub">What do I play tonight? One pick, the top of the deck, and your saved comps \u2014 nothing else. Everything else lives in Comps, Solver and My Forge.</p></div>
    </div>
    ${homePatchStampHtml()}
    <div class="rb-grid">
      <div class="rb-col-main">
        ${homeCotdHtml()}
        ${homeTopCompsHtml()}
      </div>
    </div>
    <div class="card movers-card"><h2 class="teal" style="margin-top:0">What moved — trend over the last day</h2>${moversHtml()}</div>
    ${sponsorSlotHtml()}
    <p class="home-foot">Website + APK identical \u00b7 No accounts \u00b7 No ad networks \u00b7 No analytics \u00b7 ${esc(envLabel())} data \u00b7 <a href="#/about">Full legal notice</a></p>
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
    { id: "guides", label: "Guides", desc: `Set ${LIVE_SET_NUM} gameplay guides — beginner, econ, levelling, positioning`, count: GUIDE_HUB_CARDS.length + " guides & tools", banner: "assets/home/browse-guides.jpg", strip: true }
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
      <h1 class="browse-title">Browse the set</h1>
      <p class="browse-sub">Set ${LIVE_SET_NUM} · ${esc(LIVE_SET_LABEL)} · ${envLabel()}</p>
      <div class="browse-cards">
      ${cats.map(c => `<a class="browse-cat ${cat === c.id ? "on" : ""}" data-cat="${c.id}" href="${esc(c.href || ("#/browse/" + c.id))}">
        <span class="browse-cat-banner${c.strip ? " banner-strip" : ""}" style="background-image:url('${esc(c.banner)}')"></span>
        <span class="browse-cat-foot"><span class="browse-cat-body"><b>${esc(c.label)}</b><i>${esc(c.desc)}</i></span>
        <span class="browse-cat-count">${esc(c.count)}</span></span></a>`).join("")}
      </div>
      <p class="browse-nav-note">Tap a category — it slides to the side and the list opens beside it. Both sides stay scrollable.</p>
      <div class="browse-tools"><a href="#/builder">🧩 Team builder</a><a href="#/finder">🎯 Comp finder</a><a href="#/tools">🧮 Calculators</a></div>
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
   (Player lookup is not a guide: it is switched off, and since
   27 Dec 2026 the saved Riot ID lives as a card on My Forge.) */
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
const champ19UI = { q: "", cost: "all", trait: "all", sort: "costAsc" };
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
    
    <h1>Set ${LIVE_SET_NUM} champions — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · ${d19Champs().length} champions · tap a champion for the full detail sheet</p>
    ${envMirrorLineHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set ${LIVE_SET_NUM} catalog as LIVE. Only comps and patches differ between environments.</p>` : ""}
    <input class="search" id="cq" type="search" placeholder="Search champions…" value="${esc(champ19UI.q)}" autocomplete="off">
    <div class="comp-controls">
      <select class="dd-select" id="sortSel" aria-label="Sort champions">
        <option value="costAsc"${champ19UI.sort === "costAsc" ? " selected" : ""}>Cost: low → high</option>
        <option value="costDesc"${champ19UI.sort === "costDesc" ? " selected" : ""}>Cost: high → low</option>
        <option value="name"${champ19UI.sort === "name" ? " selected" : ""}>Name (A–Z)</option>
      </select>
      <select class="dd-select" id="costSel" aria-label="Filter by cost">${costs.map(c => `<option value="${c}"${champ19UI.cost === c ? " selected" : ""}>${c === "all" ? "All costs" : c + "-cost"}</option>`).join("")}</select>
      <select class="dd-select" id="traitSel" aria-label="Filter by trait"><option value="all">All traits</option>${traits.map(t => `<option ${champ19UI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(traitDisplayName(t))}</option>`).join("")}</select>
    </div>
    <p class="muted small" style="margin:0 0 10px"><a href="#/tierlist">🏆 View as a tier list →</a> · <a href="#/champcompare">⚖️ Compare champions side by side →</a> · <a href="#/crosslookup">⇄ Unit ↔ item cross-lookup →</a></p>
    <div id="champList"></div>
    <p class="muted small" style="margin-top:10px">A champion's tier is the highest tier of the comps it appears in (core board) on ${esc(envLabel())} — not a separate champion stat.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""} Sort by cost or name.</p>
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
  const byName = (a, b) => a.name.localeCompare(b.name);
  const unitHtml = c => {
    const tier = champTier19(c.name, tmap);
    return `
      <button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">
        ${faceHtml(champIcon19(c.name), c.name)}
        <span class="nm">${esc(c.name)}</span>
        <span class="sub2">${c.cost} cost${tier ? " · " + tierText(tier) : ""} · ${esc((c.traits || []).map(traitDisplayName).join(" · "))}</span>
      </button>`;
  };
  const gridHtml = group => `<div class="grid">${group.map(unitHtml).join("")}</div>`;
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
/* Champion tier list (9 Dec 2026, parity with the app): same grounded
   tier derivation as the Champions page — highest tier of the comps a
   champion appears in, current env — laid out as tier rows. No invented
   ratings; champions in no listed comp sit in their own row. */
function renderTierList() {
  const tmap = champTierMap19();
  const rankOf = c => { const r = tmap[String(c.name || "").toLowerCase().replace(/[^a-z0-9]/g, "")]; return r == null ? 5 : r; };
  const champs = d19Champs().slice().sort((a, b) => rankOf(a) - rankOf(b) || a.cost - b.cost || a.name.localeCompare(b.name));
  const rows = [0, 1, 2, 3, 4, 5].map(r => {
    const group = champs.filter(c => rankOf(c) === r);
    if (!group.length) return "";
    const head = r < 5
      ? `<div class="tier-head">${tierPill(CHAMP_TIER_LETTER[r])}<span class="bar"></span><span class="muted small">${group.length}</span></div>`
      : `<div class="tier-head"><b>Not in a listed comp</b><span class="bar"></span><span class="muted small">${group.length}</span></div>`;
    return head + `<div class="grid">${group.map(c => `
      <button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">
        ${faceHtml(champIcon19(c.name), c.name)}
        <span class="nm">${esc(c.name)}</span>
        <span class="sub2">${c.cost} cost · ${esc((c.traits || []).map(traitDisplayName).join(" · "))}</span>
      </button>`).join("")}</div>`;
  }).join("");
  $("#view").innerHTML = `
  <section>
    <p><a href="#/champs">Champions</a> · <a href="#/comps">Comps</a></p>
    <h1>Champion tier list — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap a champion for the full detail sheet${compsUpdatedLine() ? " · " + esc(compsUpdatedLine()) : ""}</p>
    ${envMirrorLineHtml()}
    ${rows || `<div class="empty">No champions in the data.</div>`}
    <p class="muted small" style="margin-top:10px">A champion's tier is the highest tier of the comps it appears in (core board), so it moves with the comps and the LIVE/PBE toggle. It is not a separate champion stat: open a comp to see the games behind its tier. ${esc(dataTrustNoteText())}</p>
  </section>`;
}
function openChamp19Sheet(name, returnTo) {
  const c = D19.championDetails && D19.championDetails[name];
  if (!c) return;
  /* Unlock condition (full text, never truncated) for the locked
     champions — shown in the sheet as well as on the Unlocks page. */
  const _unlock = (typeof GUIDES !== "undefined" && GUIDES && GUIDES.unlocks || []).find(u => u.name === name);
  const _ccSheet = _unlock ? currentCompFromHash() : null;
  const _unlockHtml = _unlock ? `
    <h2>Unlock</h2>
    <p class="kv">🔓 ${esc(_unlock.condition)} ${_unlock.level ? "Level " + _unlock.level + " required." : "No level requirement."}</p>${compContainsUnit(_ccSheet, name) ? `
    <p class="kv"><b>Until they unlock:</b> ${esc(untilUnlockAdviceText(_ccSheet))}</p>` : ""}` : "";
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
    ${bisChampHtml(c.name)}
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
    ${itemUseHtml(it.name)}
    ${bisItemHtml(it.name)}
    <div style="margin-top:14px">${favStarBtn("items", it.name, "Save item")}</div>`, returnTo);
}

/* ---------- FORGE EDITORIAL AUGMENT TIERS (data/augment_tiers.json) ----------
   Our own editorial judgement, rated from each augment's actual effect text.
   This is NOT a statistic: no win rates, pick rates or sample sizes are used
   or shown for augments, ever. If the data file is missing, nothing renders. */
const AUG_TIER_LABEL = "Forge editorial tier list — our judgement, not win-rate stats";
function augForgeEntry(a) {
  if (!a || !AUG_TIERS || !AUG_TIERS.augments) return null;
  return AUG_TIERS.augments[a.id] || null;
}
function augForgeBadgeHtml(a) {
  const e = augForgeEntry(a);
  if (!e) return "";
  return `<span class="pill tier-${esc(e.tier)}" title="${esc(AUG_TIER_LABEL)}">Forge ${esc(e.tier)}</span>`;
}
function augForgeTagsHtml(a) {
  const e = augForgeEntry(a);
  if (!e) return "";
  const tags = (e.tags || []).map(t => `<span class="pill aug-tag">${esc(t)}</span>`).join("");
  return tags + `<span class="pill aug-tag">${esc(e.flex === "comp-specific" ? "Comp-specific" : "Flexible")}</span>`;
}
function augForgeNoteHtml() {
  if (!AUG_TIERS) return "";
  return `<p class="muted small forge-tier-note"><b>${esc(AUG_TIER_LABEL)}.</b> ${esc(AUG_TIERS.methodology || "")} <a href="#/augtierlist">See the full Forge augment tier list</a>.</p>`;
}
const augTierUI = { rarity: "all", tag: "all", q: "" };
function renderAugTierList() {
  const view = $("#view");
  const all = (D19.augments || []).slice();
  const tagsVocab = (AUG_TIERS && AUG_TIERS.tagsVocabulary) || [];
  let list = all.filter(a => augForgeEntry(a));
  if (augTierUI.rarity !== "all") list = list.filter(a => a.tier === augTierUI.rarity);
  if (augTierUI.tag !== "all") list = list.filter(a => (augForgeEntry(a).tags || []).includes(augTierUI.tag));
  if (augTierUI.q) { const q = augTierUI.q.trim().toLowerCase(); list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q)); }
  const groups = ["S", "A", "B", "C"].map(t => [t, list.filter(a => augForgeEntry(a).tier === t).sort((x, y) => x.name.localeCompare(y.name))]).filter(([, g]) => g.length);
  view.innerHTML = `<section>
    <p><a href="#/">← Home</a> · <a href="#/items">Augments browser</a></p>
    <h1>Forge augment tier list — Set ${LIVE_SET_NUM}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()}</p>
    ${envToggleHtml()}
    <div class="notice"><b>${esc(AUG_TIER_LABEL)}.</b> ${esc((AUG_TIERS && AUG_TIERS.methodology) || "")}</div>
    <div class="chips" role="group" aria-label="Filter by rarity">${[["all", "All rarities"], ["Silver", "Silver"], ["Gold", "Gold"], ["Prismatic", "Prismatic"]].map(([k, l]) => `<button type="button" class="chip${augTierUI.rarity === k ? " on teal-on" : ""}" data-augrarity="${k}">${l}</button>`).join("")}</div>
    <div class="chips" role="group" aria-label="Filter by playstyle tag">${[["all", "All tags"]].concat(tagsVocab.map(t => [t, t])).map(([k, l]) => `<button type="button" class="chip${augTierUI.tag === k ? " on" : ""}" data-augtag="${esc(k)}">${esc(l)}</button>`).join("")}</div>
    <input class="search" id="augTierQ" type="search" placeholder="Search augments…" value="${esc(augTierUI.q)}" autocomplete="off" aria-label="Search augments">
    <div id="augTierGroups">${groups.length ? groups.map(([t, g]) => `<h2 style="margin-top:18px"><span class="pill tier-${t}">Forge ${t}</span> <span class="muted small">${g.length} augment${g.length === 1 ? "" : "s"}</span></h2><div class="list-2col">${g.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc((augForgeEntry(a).tags || []).join(" · "))} · ${esc(augForgeEntry(a).flex === "comp-specific" ? "Comp-specific" : "Flexible")} · ${esc((a.bonus || "").slice(0, 60))}</span></span><span class="chev">›</span></button>`).join("")}</div>`).join("") : `<div class="empty">No augments match those filters.</div>`}</div>
    ${augForgeNoteHtml()}
  </section>`;
  $$("[data-augrarity]", view).forEach(b => b.addEventListener("click", () => { augTierUI.rarity = b.dataset.augrarity; renderAugTierList(); }));
  $$("[data-augtag]", view).forEach(b => b.addEventListener("click", () => { augTierUI.tag = b.dataset.augtag; renderAugTierList(); }));
  const q = view.querySelector("#augTierQ");
  if (q) q.addEventListener("input", e => { augTierUI.q = e.target.value; renderAugTierList(); const nq = view.querySelector("#augTierQ"); if (nq) { nq.focus(); nq.setSelectionRange(nq.value.length, nq.value.length); } });
}
/* ---------- FORGE EDITORIAL ITEM BEST-USE (data/item_best_use.json) ----------
   Our own editorial judgement, written from each completed item's actual
   effect text: which kinds of comps/carries want it. NOT a statistic: no
   win rates, pick rates or performance numbers for items, ever. If the
   data file is missing, nothing renders. */
const ITEM_USE_LABEL = "Forge editorial item guide — our judgement, not stats";
function itemUseEntry(name) {
  if (!name || !ITEM_USE || !ITEM_USE.items) return null;
  return ITEM_USE.items[name] || null;
}
function itemUseHtml(name) {
  const e = itemUseEntry(name);
  if (!e) return "";
  return `<h2>Best use</h2><p class="kv">${esc(e.bestUse || "")}</p><div class="tag-row">${(e.tags || []).map(t => `<span class="pill aug-tag">${esc(t)}</span>`).join("")}</div><p class="muted small forge-tier-note"><b>${esc(ITEM_USE_LABEL)}.</b></p>`;
}
/* ---------- FORGE EDITORIAL COMP EXPLAINERS (data/comp_explainers.json) ----------
   "Why this comp works": our own editorial read of a comp, written only
   from that comp's own page data (units/carries/items, traits, level-guide
   timing, final-board hex positions). NOT stats: no win rates, percentages
   or matchup claims. Ships for the top comps only — a comp with no entry
   shows no panel at all, never a placeholder. */
const COMP_EXPLAINER_LABEL = "Forge editorial — our read of the comp, not stats";
function compExplainerEntry(c) {
  if (!c || !COMP_EXPLAINERS || !COMP_EXPLAINERS.comps) return null;
  return COMP_EXPLAINERS.comps[c.id] || null;
}
function compExplainerHtml(c) {
  const e = compExplainerEntry(c);
  if (!e) return "";
  const rows = [["Win condition", e.winCondition], ["Power spikes", e.powerSpikes], ["Weaknesses", e.weaknesses], ["Positioning", e.positioning]]
    .filter(([, v]) => v).map(([k, v]) => `<p class="kv" style="margin:4px 0"><b>${esc(k)}:</b> ${esc(v)}</p>`).join("");
  if (!rows) return "";
  const body = `${rows}<p class="muted small forge-tier-note"><b>${esc(COMP_EXPLAINER_LABEL)}.</b></p>`;
  return detailSectionHtml("Why this comp works", "win condition, spikes, weaknesses, positioning", body, `<h2>Why this comp works</h2>${body}`);
}
/* ---------- FORGE EDITORIAL COMP DIFFICULTY LABELS (data/comp_difficulty.json) ----------
   Editorial labels per comp (beginner-friendly / flexible / item-dependent /
   augment-dependent), derived only from each comp's own shape — its own
   difficulty field, trait lines, final-board items and listed augments.
   NOT stats: no win rates, placements or performance numbers are used or
   shown. A comp with no entry carries no label, never a guessed one. */
const COMP_DIFFICULTY_LABEL = "Forge editorial — our judgement, not stats";
const COMP_DIFFICULTY_DISPLAY = { "beginner-friendly": "Beginner-friendly", "flexible": "Flexible", "item-dependent": "Item-dependent", "augment-dependent": "Augment-dependent" };
function compDifficultyLabels(c) {
  if (!c || !COMP_DIFFICULTY || !COMP_DIFFICULTY.comps) return [];
  const e = COMP_DIFFICULTY.comps[c.id];
  return (e && e.labels) || [];
}
function compDifficultyHtml(c) {
  const labels = compDifficultyLabels(c);
  if (!labels.length) return "";
  return `<div class="comp-meta tag-line" title="${esc(COMP_DIFFICULTY_LABEL)}">${labels.map(l => `<span class="pill diff-label-pill">${esc(COMP_DIFFICULTY_DISPLAY[l] || l)}</span>`).join(" ")} <span class="muted small">${esc(COMP_DIFFICULTY_LABEL)}</span></div>`;
}
function compDifficultyDetailHtml(c) {
  const labels = compDifficultyLabels(c);
  if (!labels.length) return "";
  return `<p class="kv" style="margin:4px 0"><b>Difficulty labels:</b> ${labels.map(l => `<span class="pill diff-label-pill">${esc(COMP_DIFFICULTY_DISPLAY[l] || l)}</span>`).join(" ")}<br><span class="muted small"><b>${esc(COMP_DIFFICULTY_LABEL)}.</b> ${esc((COMP_DIFFICULTY && COMP_DIFFICULTY.methodology) || "")}</span></p>`;
}
/* ---------- ITEM COMBINATION EXPLORER (#/itemexplorer) ----------
   First-class, icon-first explorer with two entry points: tap a component
   to see everything it builds into (partner component shown), or tap a
   completed item to see its two components plus its Forge best-use tag.
   Recipes come straight from the catalog's into/combine fields. */
const explorerUI = { mode: "component", sel: "" };
function explorerCompletedItems() {
  return (D19.items || []).filter(i => knownItems19(i.combine).length)
    .sort((a, b) => a.name.localeCompare(b.name));
}
function renderItemExplorer() {
  const view = $("#view");
  const comps = recipeComponents19();
  const completed = explorerCompletedItems();
  const isComp = explorerUI.mode === "component";
  const pool = isComp ? comps : completed;
  if (explorerUI.sel && !pool.some(i => i.name === explorerUI.sel)) explorerUI.sel = "";
  const sel = pool.find(i => i.name === explorerUI.sel) || null;
  let detail = "";
  if (sel && isComp) {
    const into = knownItems19(sel.into).slice().sort();
    detail = `<h2 style="margin-top:16px">${esc(sel.name)} builds into</h2><div class="list-2col">${into.map(n => {
      const it = (D19.items || []).find(x => x.name === n) || {};
      const partner = knownItems19(it.combine).filter(x => x !== sel.name)[0] || sel.name;
      const e = itemUseEntry(n);
      return `<button type="button" class="row" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}<span class="body"><b>${esc(n)}</b><span>${esc(sel.name)} + ${esc(partner)}${e ? " · " + esc((e.tags || []).join(" · ")) : ""}</span></span><span class="chev">›</span></button>`;
    }).join("")}</div>`;
  } else if (sel) {
    const parts = knownItems19(sel.combine);
    detail = `<h2 style="margin-top:16px">${esc(sel.name)}</h2>
      <p class="muted small" style="margin:0 0 6px">Built from:</p>
      <div class="tag-row">${parts.map(n => `<button type="button" class="item-chip" data-explore-done="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>
      ${itemUseHtml(sel.name)}
      <p style="margin-top:12px"><button type="button" class="btn teal-o" data-pop="item:${esc(sel.name)}">Full item details</button></p>`;
  }
  view.innerHTML = `<section>
    <p><a href="#/">← Home</a> · <a href="#/items">Items browser</a> · <a href="#/crosslookup">Unit ↔ item cross-lookup</a></p>
    <h1>Item combination explorer — Set ${LIVE_SET_NUM}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap an icon to explore its recipes</p>
    <div class="chips" role="group" aria-label="Explorer entry point">
      <button type="button" class="chip${isComp ? " on teal-on" : ""}" data-exmode="component">Start from a component</button>
      <button type="button" class="chip${!isComp ? " on teal-on" : ""}" data-exmode="completed">Start from a completed item</button>
    </div>
    <div class="explorer-grid" role="group" aria-label="${isComp ? "Components" : "Completed items"}">${pool.map(i => `<button type="button" class="explorer-icon${sel && sel.name === i.name ? " on" : ""}" data-explore="${esc(i.name)}" aria-pressed="${sel && sel.name === i.name ? "true" : "false"}" title="${esc(i.name)}">${thumbHtml(itemIcon19(i.name), i.name)}<span>${esc(i.name)}</span></button>`).join("")}</div>
    <div id="explorerDetail">${detail}</div>
    ${ITEM_USE ? `<p class="muted small forge-tier-note" style="margin-top:14px"><b>${esc(ITEM_USE_LABEL)}.</b> ${esc(ITEM_USE.methodology || "")}</p>` : ""}
  </section>`;
  $$("[data-exmode]", view).forEach(b => b.addEventListener("click", () => { explorerUI.mode = b.dataset.exmode; explorerUI.sel = ""; renderItemExplorer(); }));
  $$("[data-explore]", view).forEach(b => b.addEventListener("click", () => { explorerUI.sel = explorerUI.sel === b.dataset.explore ? "" : b.dataset.explore; renderItemExplorer(); }));
  $$("[data-explore-done]", view).forEach(b => b.addEventListener("click", () => { explorerUI.mode = "component"; explorerUI.sel = b.dataset.exploreDone; renderItemExplorer(); }));
}
/* ---------- UNIT ↔ ITEM CROSS-LOOKUP (#/crosslookup) ----------
   The two discovery flows the detail sheets only summarise: the champion
   sheet caps its played-items list at 6 and the item sheet caps its
   holders at 8, neither grouped by comp. This page is the full version,
   aggregated live from the SAME real comp boards (playedInComps over
   compsForEnv()): pick a unit → every item played on it across the listed
   comps with board counts, its catalogue suggested items, and the comps
   it appears in with the items it holds in each; pick an item → every
   unit holding it, and the comps that play it grouped by comp with their
   holders. Counts are counts of the site's own listed comp boards — the
   same labelling as bisChampHtml/bisItemHtml — never performance stats,
   never win rates. Nothing is keyed by comp id in stored data: comp ids
   are read from the currently loaded comps at render time, so the 5-min
   comp refresh can rotate ids freely. No new data file: everything comes
   from data/set19_comps.json + the catalogue, already loaded. */
const crossUI = { mode: "unit", sel: "", q: "" };
function crossCounts(map) {
  return Object.entries(map || {}).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
}
function crossCompSort(a, b) {
  return (TIER_ORDER.indexOf(a.tier) - TIER_ORDER.indexOf(b.tier)) || String(a.title || "").localeCompare(String(b.title || ""));
}
function crossUnitCompRows(name) {
  return compsForEnv().filter(c => (c.hex || []).some(h => h.unit === name)).slice().sort(crossCompSort)
    .map(c => { const h = (c.hex || []).find(x => x.unit === name); return { c, items: knownItems19(h.items || []), carry: !!h.carry }; });
}
function crossItemCompRows(name) {
  return compsForEnv().map(c => {
    const holders = (c.hex || []).filter(h => knownItems19(h.items || []).includes(name));
    return holders.length ? { c, holders } : null;
  }).filter(Boolean).sort((a, b) => crossCompSort(a.c, b.c));
}
function renderCrossLookup() {
  const view = $("#view");
  const played = playedInComps();
  const isUnit = crossUI.mode !== "item";
  const unitPool = d19Champs().slice().sort((a, b) => a.name.localeCompare(b.name));
  const itemPool = crossCounts(played.itemCompCount).map(([n]) => (D19.items || []).find(i => i.name === n)).filter(Boolean);
  const pool = isUnit ? unitPool : itemPool;
  if (crossUI.sel && !pool.some(i => i.name === crossUI.sel)) crossUI.sel = "";
  const sel = pool.find(i => i.name === crossUI.sel) || null;
  const q = crossUI.q.trim().toLowerCase();
  const shownPool = q ? pool.filter(i => i.name.toLowerCase().includes(q)) : pool;
  const honesty = `Counts below are counts of boards among the ${compsForEnv().length} listed ${esc(envLabel())} comps — a count of boards, not a performance stat.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""}`;
  let detail = "";
  if (sel && isUnit) {
    const d = champDetails19(sel.name);
    const suggested = knownItems19((d && d.items) || []);
    const playedRows = crossCounts(played.champItems[sel.name]);
    const compRows = crossUnitCompRows(sel.name);
    detail = `<h2 style="margin-top:16px">${esc(sel.name)} — items</h2>
      <p class="muted small" style="margin:0 0 6px">Catalogue suggested items:</p>
      <div class="tag-row">${suggested.length ? suggested.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("") : `<span class="muted">No suggested items in the catalogue.</span>`}</div>
      <h3 style="margin:14px 0 6px">Played in current comps — all of them</h3>
      <p class="muted small" style="margin:0 0 6px">${honesty}</p>
      <div class="tag-row">${playedRows.length ? playedRows.map(([it, n]) => `<button type="button" class="item-chip" data-pop="item:${esc(it)}">${thumbHtml(itemIcon19(it), it)}${esc(it)} · ${n} board${n === 1 ? "" : "s"}</button>`).join("") : `<span class="muted">Not played with items on any listed comp board.</span>`}</div>
      <h3 style="margin:14px 0 6px">Comps ${esc(sel.name)} appears in (${compRows.length})</h3>
      ${compRows.length ? `<div class="list-2col">${compRows.map(({ c, items, carry }) => `<div class="row"><span class="body"><b><a href="#/comp/${encodeURIComponent(c.id)}">${esc(c.title)}</a></b><span>${esc(tierText(c.tier))}${carry ? " · Carry" : ""} · ${items.length ? "holds " + esc(items.join(" · ")) : "no items on this board"}</span></span><span class="chev">›</span></div>`).join("")}</div>` : `<p class="muted">Not on any listed comp board on this environment.</p>`}`;
  } else if (sel) {
    const holderRows = crossCounts(played.itemHolders[sel.name]);
    const compRows = crossItemCompRows(sel.name);
    detail = `<h2 style="margin-top:16px">${esc(sel.name)} — who plays it</h2>
      ${itemUseHtml(sel.name)}
      <h3 style="margin:14px 0 6px">Played on — all holders</h3>
      <p class="muted small" style="margin:0 0 6px">${honesty}</p>
      <div class="tag-row">${holderRows.length ? holderRows.map(([u, n]) => `<button type="button" class="item-chip" data-pop="champ:${esc(u)}">${thumbHtml(champIcon19(u), u)}${esc(u)} · ${n} board${n === 1 ? "" : "s"}</button>`).join("") : `<span class="muted">Not played on any listed comp board.</span>`}</div>
      <h3 style="margin:14px 0 6px">Comps that play ${esc(sel.name)} (${compRows.length})</h3>
      ${compRows.length ? `<div class="list-2col">${compRows.map(({ c, holders }) => `<div class="row"><span class="body"><b><a href="#/comp/${encodeURIComponent(c.id)}">${esc(c.title)}</a></b><span>${esc(tierText(c.tier))} · held by ${holders.map(h => esc(h.unit) + (h.carry ? " (carry)" : "")).join(" · ")}</span></span><span class="chev">›</span></div>`).join("")}</div>` : `<p class="muted">No listed comp plays this item on this environment.</p>`}
      <p style="margin-top:12px"><button type="button" class="btn teal-o" data-pop="item:${esc(sel.name)}">Full item details</button></p>`;
  }
  view.innerHTML = `<section>
    <p><a href="#/">← Home</a> · <a href="#/itemexplorer">Item combination explorer</a> · <a href="#/champs">Champions</a> · <a href="#/items">Items browser</a></p>
    <h1>Unit ↔ item cross-lookup — Set ${LIVE_SET_NUM}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · pick a unit to see its items, or pick an item to see the units that play it — from the site's real listed comp boards only</p>
    <div class="chips" role="group" aria-label="Cross-lookup direction">
      <button type="button" class="chip${isUnit ? " on teal-on" : ""}" data-crossmode="unit">Pick a unit → its items</button>
      <button type="button" class="chip${!isUnit ? " on teal-on" : ""}" data-crossmode="item">Pick an item → its units</button>
    </div>
    <input class="search" id="crossQ" type="search" placeholder="Search ${isUnit ? "units" : "items"}…" value="${esc(crossUI.q)}" autocomplete="off" aria-label="Search ${isUnit ? "units" : "items"}">
    <div class="explorer-grid" role="group" aria-label="${isUnit ? "Units" : "Items played in listed comps"}">${shownPool.map(i => `<button type="button" class="explorer-icon${sel && sel.name === i.name ? " on" : ""}" data-cross="${esc(i.name)}" aria-pressed="${sel && sel.name === i.name ? "true" : "false"}" title="${esc(i.name)}">${thumbHtml(isUnit ? champIcon19(i.name) : itemIcon19(i.name), i.name)}<span>${esc(i.name)}</span></button>`).join("") || `<p class="muted">No ${isUnit ? "units" : "items"} match that search.</p>`}</div>
    <div id="crossDetail">${detail}</div>
  </section>`;
  $$("[data-crossmode]", view).forEach(b => b.addEventListener("click", () => { location.hash = "#/crosslookup/" + b.dataset.crossmode; }));
  $$("[data-cross]", view).forEach(b => b.addEventListener("click", () => { const target = b.dataset.cross === crossUI.sel ? "" : b.dataset.cross; location.hash = "#/crosslookup/" + (isUnit ? "unit" : "item") + (target ? "/" + encodeURIComponent(target) : ""); if (!target) { crossUI.sel = ""; renderCrossLookup(); } }));
  const qEl = $("#crossQ", view);
  if (qEl) qEl.addEventListener("input", e => { crossUI.q = e.target.value; const pos = e.target.selectionStart; renderCrossLookup(); const nq = $("#crossQ"); if (nq) { nq.focus(); try { nq.setSelectionRange(pos, pos); } catch (err) {} } });
}
function openAug19Sheet(name, returnTo) {
  const a = (D19.augments || []).find(x => x.name === name);
  if (!a) return;
  openSheet(`
    <div class="detail-head">${augThumbHtml(a.name)}
      <div><h2 style="margin:0">${esc(a.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${esc(livePatchLabel())}</span><span class="pill">${esc(a.tier || "")}</span>${augForgeBadgeHtml(a)}</div></div>
    </div>
    <p class="kv">${esc(a.bonus || "")}</p>
    ${augForgeEntry(a) ? `<div class="tag-row" style="margin-top:8px">${augForgeTagsHtml(a)}</div>${augForgeNoteHtml()}` : ""}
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
const item19UI = { tab: "items", q: "", cat: "all", augTier: "all", augSort: "tierDesc", recipe: "" };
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
/* Item recipe quick-view (9 Dec 2026): tap a component to see everything
   it builds into, with the partner component — straight from the
   catalog's into/combine fields, stale refs filtered by knownItems19. */
function recipeComponents19() {
  return (D19.items || []).filter(i => !(i.combine || []).length && knownItems19(i.into).length)
    .sort((a, b) => a.name.localeCompare(b.name));
}
function recipeQuickHtml() {
  const comps = recipeComponents19();
  if (!comps.length) return "";
  const sel = comps.find(c => c.name === item19UI.recipe) || null;
  let results = "";
  if (sel) {
    const into = knownItems19(sel.into).slice().sort();
    results = `<div class="list-2col" style="margin-top:8px">${into.map(n => {
      const it = (D19.items || []).find(x => x.name === n) || {};
      const partner = knownItems19(it.combine).filter(x => x !== sel.name)[0] || sel.name;
      const e = itemUseEntry(n);
      return `<button type="button" class="row" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}<span class="body"><b>${esc(n)}</b><span>${esc(sel.name)} + ${esc(partner)}${e ? " · " + esc((e.tags || []).join(" · ")) : ""}</span></span><span class="chev">›</span></button>`;
    }).join("")}</div>`;
  }
  return `<div class="recipe-quick">
    <p class="muted small" style="margin:0 0 6px">Recipe quick-view — tap a component to see what it builds into, or open the <a href="#/itemexplorer">full item combination explorer</a>:</p>
    <div class="explorer-grid" style="margin-bottom:0">${comps.map(c => `<button type="button" class="explorer-icon${sel && sel.name === c.name ? " on" : ""}" data-recipe="${esc(c.name)}" aria-pressed="${sel && sel.name === c.name ? "true" : "false"}" title="${esc(c.name)}">${thumbHtml(itemIcon19(c.name), c.name)}<span>${esc(c.name)}</span></button>`).join("")}</div>
    ${results}
  </div>`;
}
function renderItems19(root, tab) {
  if (typeof root === "string") { tab = root; root = null; }
  const view = root || $("#view");
  if (tab) item19UI.tab = tab;
  view.innerHTML = `
  <section>
    
    <h1>Set ${LIVE_SET_NUM} items, augments &amp; traits — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · tap any row for details</p>
    ${envMirrorLineHtml()}
    ${env === "pbe" ? `<p class="muted small" style="margin-bottom:10px">PBE uses the same Set ${LIVE_SET_NUM} catalog as LIVE. Only comps and patches differ between environments.</p>` : ""}
    <div class="chips">
      <a class="chip on" href="#/items">Set ${LIVE_SET_NUM} ${env === "pbe" ? "PBE" : "LIVE"}</a>
    </div>
    <div class="chips" id="itemTabs">
      ${[["items", "Items"], ["augments", "Augments"], ["traits", "Traits"]].map(([k, l]) => `<button class="chip ${item19UI.tab === k ? "on teal-on" : ""}" data-tab="${k}">${l}</button>`).join("")}
    </div>
    ${item19UI.tab === "items" ? `<select class="dd-select" id="itemCatSel" aria-label="Filter by category" style="margin-bottom:10px">${(() => { const counts = itemCatCounts(); return ITEM_CATS.filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<option value="${k}"${item19UI.cat === k ? " selected" : ""}>${esc(l)} · ${counts[k] || 0}</option>`).join(""); })()}</select>` : ""}
    ${item19UI.tab === "augments" ? `<select class="dd-select" id="augTierSel" aria-label="Filter by tier" style="margin-bottom:10px">${(() => { const counts = { all: (D19.augments || []).length, Silver: 0, Gold: 0, Prismatic: 0 }; (D19.augments || []).forEach(a => { if (counts[a.tier] != null) counts[a.tier]++; }); return [["all", "All"], ["Silver", "Silver"], ["Gold", "Gold"], ["Prismatic", "Prismatic"]].filter(([k]) => k === "all" || (counts[k] || 0) > 0).map(([k, l]) => `<option value="${k}"${item19UI.augTier === k ? " selected" : ""}>${esc(l)} · ${counts[k] || 0}</option>`).join(""); })()}</select>` : ""}
    ${item19UI.tab === "augments" ? `<p style="margin-bottom:10px"><a class="btn teal-o" href="#/augtierlist">✦ Forge augment tier list — our judgement, not win-rate stats</a></p>` : ""}
    ${item19UI.tab === "augments" ? `<select class="dd-select" id="augSortSel" aria-label="Sort augments" style="margin-bottom:10px">${[["tierDesc", "Tier (Prismatic → Silver)"], ["tierAsc", "Tier (Silver → Prismatic)"], ["name", "Name (A–Z)"], ["listed", "Most listed by comps"]].map(([k, l]) => `<option value="${k}"${item19UI.augSort === k ? " selected" : ""}>${esc(l)}</option>`).join("")}</select>` : ""}
    ${item19UI.tab === "items" ? `<p style="margin-bottom:10px"><a class="btn teal-o" href="#/itemexplorer">⧉ Item combination explorer — tap an item, see what it builds and what it is for</a> <a class="btn teal-o" href="#/crosslookup/item">⇄ Cross-lookup — pick an item, see the units that play it</a></p>` : ""}
    ${item19UI.tab === "items" ? `<div id="recipeQuick">${recipeQuickHtml()}</div>` : ""}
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
  const rq = view.querySelector("#recipeQuick");
  if (rq) rq.addEventListener("click", e => {
    const b = e.target.closest ? e.target.closest("[data-recipe]") : null;
    if (!b) return;
    item19UI.recipe = item19UI.recipe === b.dataset.recipe ? "" : b.dataset.recipe;
    rq.innerHTML = recipeQuickHtml();
  });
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
    /* "Most listed by comps" (competitor-improvement pass, 22 Dec 2026):
       a usage ranking from the comp data itself — how many of this
       environment's comps list the augment. It is NOT a win rate or an
       average placement (Riot policy prohibits publishing those for
       augments, and this data does not carry them anyway); the row text
       says exactly what the number is. */
    let listedCounts = null;
    if (item19UI.augSort === "listed") {
      listedCounts = {};
      compsForEnv().forEach(c => [...new Set(c.augments || [])].forEach(a => { listedCounts[a] = (listedCounts[a] || 0) + 1; }));
      list.sort((a, b) => ((listedCounts[b.name] || 0) - (listedCounts[a.name] || 0)) || a.name.localeCompare(b.name));
    } else if (item19UI.augSort === "tierAsc") list.sort((a, b) => augTierRank(b) - augTierRank(a) || a.name.localeCompare(b.name));
    else if (item19UI.augSort === "name") list.sort((a, b) => a.name.localeCompare(b.name));
    else list.sort((a, b) => augTierRank(a) - augTierRank(b) || a.name.localeCompare(b.name));
    if (item19UI.augTier && item19UI.augTier !== "all") list = list.filter(a => a.tier === item19UI.augTier);
    if (q) list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q));
    L.innerHTML = (list.length && augForgeEntry(list[0]) ? augForgeNoteHtml() : "") + `<div class="list-2col">${list.length ? list.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")}${listedCounts ? " · listed by " + (listedCounts[a.name] || 0) + " comps" : ""}${augForgeEntry(a) ? " · Forge " + esc(augForgeEntry(a).tier) + " · " + esc((augForgeEntry(a).tags || []).join(" · ")) : ""} · ${esc((a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></button>`).join("") : `<div class="empty">No augments match.</div>`}</div>`;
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
/* Desktop comp detail (24 Dec 2026, Jordon): on PC every content
   section under the hex board starts collapsed behind the same
   toggle header and opens on click. Below the desktop breakpoint
   the plain HTML is used, so phones render exactly as before. */
function detailDesktop() {
  return typeof window !== "undefined" && !!window.matchMedia && window.matchMedia("(min-width:1100px)").matches;
}
function detailSectionHtml(title, meta, bodyHtml, plainHtml) {
  return detailDesktop() ? collapsibleHtml(title, meta, bodyHtml) : plainHtml;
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
const compUI = { q: "", tier: "all", favOnly: false, lockedOnly: false, beginner: false, sort: "tier", style: "all", difficulty: "all", minGames: 0 };
let compFiltersOpen = false;
function compActiveFilterCount() {
  return (compUI.sort !== "tier") + (compUI.style !== "all") + (compUI.difficulty !== "all") +
    (compUI.minGames > 0) + (compUI.favOnly ? 1 : 0) + (compUI.lockedOnly ? 1 : 0);
}
function clearCompFilters() {
  compUI.q = ""; compUI.tier = "all"; compUI.style = "all"; compUI.difficulty = "all";
  compUI.minGames = 0; compUI.favOnly = false; compUI.lockedOnly = false; compUI.beginner = false; compUI.sort = "tier";
}
/* "Updated HH:MM · n games" line for the Comps page. The time is the
   comps file's last real change (fetch_comps.py keeps the previous file
   when nothing changed, so the stamp means "last real change", not "last
   fetch"). gamesTotal is the sum of the real game counts behind the
   comps that carry one — guide-only comps contribute no games. */
function fmtNum(n) { return Number(n || 0).toLocaleString("en-GB"); }
/* ---- Data-trust layer (16 Dec 2026) ----------------------------------
   Every comp/tier surface states patch, environment, sample size and
   freshness from the data itself. Feed/source names stay hidden (5 Dec
   rule), so the label describes WHAT the numbers are — ranked-game
   stats, games behind the comp, when they last changed — never where
   they came from. The data carries no rank band, so none is shown or
   implied; the methodology note says so plainly. Sample bands are a
   reading aid over the real games count, disclosed wherever used:
   large >= 10,000 games, moderate 1,000-9,999, small 100-999,
   very small under 100 (tier can swing on a handful of games). */
function compsStampFor(envName) {
  if (!COMPS) return "";
  return (envName === "pbe" ? COMPS.pbeUpdatedAt : COMPS.liveUpdatedAt) || COMPS.updatedAt || "";
}
function fmtStamp(stamp) {
  const d = new Date(stamp);
  if (!stamp || isNaN(d.getTime())) return "";
  /* Date AND time: a time alone made stale data look fresh. */
  return d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }) +
    ", " + d.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
}
function compsUpdatedLine(envName) {
  const e = envName || env;
  const stamp = compsStampFor(e);
  if (!stamp) return "";
  const games = ((COMPS && COMPS[e]) || []).reduce((sum, c) => sum + (Number(c.games) || 0), 0);
  const g = games ? " · " + fmtNum(games) + " games behind listed comps" : "";
  return (e === "pbe" ? "PBE" : "LIVE") + " data updated " + fmtStamp(stamp) + g;
}
function sampleBand(c) {
  if (!hasRealStats(c)) return "no sample yet";
  const g = Number(c.games) || 0;
  if (g >= 10000) return "large sample";
  if (g >= 1000) return "moderate sample";
  if (g >= 100) return "small sample — tier can move";
  return "very small sample — tier can swing";
}
function compPatchLabel(c) {
  return c && c.env === "pbe" ? "PBE · " + pbePatchLabel() : "LIVE · " + livePatchLabel();
}
/* One-line trust label for a comp card/row: patch, sample, freshness. */
function compTrustText(c) {
  const stamp = fmtStamp(compsStampFor(c && c.env));
  const sample = hasRealStats(c)
    ? fmtNum(c.games) + " games (" + sampleBand(c) + ")"
    : "stats forming — no games behind this guide yet";
  return compPatchLabel(c) + " · " + sample + (stamp ? " · data updated " + stamp : " · update time unknown");
}
function dataTrustNoteText() {
  return "How to read these numbers: Avg Place, Win %, Top 4 % and Pick Rate are ranked-game stats for the patch shown; Games is the sample behind that comp (large sample = 10,000+ games, moderate = 1,000–9,999, small = 100–999, very small = under 100, where a tier can swing on a handful of games). Guide-only comps show \u201cstats forming\u201d and no figures. The data does not carry a rank band, so no rank band is shown — do not read these as Challenger-only or any single rank. Tiers come from avg place adjusted for the sample behind the comp (S \u2264 4.15 · A \u2264 4.42 · B \u2264 4.68 · else C, on the adjusted figure \u2014 a comp with few games is pulled toward the 4.50 average, so a tier cannot be won or lost on a handful of games); UNRATED means a guide with no ranked games behind it yet (stats forming). Trend is avg-place change vs about a day ago. PBE numbers come from far fewer games and move minute to minute; LIVE numbers change slowly.";
}

/* ---- Proof-approved upgrades (20 Dec 2026) ---------------------------
   Surfacing/joining-up layer: unlock path inside comps, freshness and
   in-comp buff/nerf chips, mirror/carry hex variants with plain reasons,
   honest-numbers labels. Everything below reads data already loaded
   (guides unlocks + patch diffs, comp hex/early boards); nothing is
   invented and no augment win-rate or fake win % is ever shown. */
function unlockFor(name) {
  return ((GUIDES && GUIDES.unlocks) || []).find(u => u.name === name) || null;
}
function isUnlockable(name) { return !!unlockFor(name); }
/* The comp currently open (comp detail route), if any — lets the
   champion popup/sheet add this comp's until-they-unlock advice. */
function currentCompFromHash() {
  const m = String(location.hash || "").match(/^#\/comp\/(.+)$/);
  if (!m) return null;
  try { return compById(decodeURIComponent(m[1])) || null; } catch (e) { return null; }
}
function compContainsUnit(c, name) {
  if (!c) return false;
  return [...(c.hex || []).map(h => h.unit), ...(c.coreUnits || [])].includes(name);
}
/* Same wording as the Unlock path panel's advice line. */
function untilUnlockAdviceText(c) {
  const subs = [...new Set((c.early || []).map(u => u.unit).filter(n => n && !isUnlockable(n)))];
  return subs.length
    ? "field the opener — " + subs.join(", ") + " — and hold items on the opener holder, then swap across."
    : "field your strongest shop units and hold items on a temporary holder, then swap across.";
}
function relAgo(stamp) {
  const t = Date.parse(stamp || "");
  if (!isFinite(t)) return "update time unknown";
  const mins = Math.max(0, Math.round((Date.now() - t) / 60000));
  if (mins < 2) return "updated just now";
  if (mins < 60) return "updated " + mins + " min ago";
  const hrs = Math.round(mins / 60);
  if (hrs < 48) return "updated " + hrs + " hr ago";
  return "updated " + Math.round(hrs / 24) + " days ago";
}
function freshnessBadgeHtml(envName) {
  const e = envName || env;
  const stamp = compsStampFor(e);
  const games = ((COMPS && COMPS[e]) || []).reduce((s, c) => s + (Number(c.games) || 0), 0);
  return `<span class="pill ${e === "pbe" ? "teal" : "gold"}" title="${esc(fmtStamp(stamp))}">${e === "pbe" ? "PBE" : "LIVE"} patch ${esc(e === "pbe" ? pbePatchLabel() : livePatchLabel())} · ${esc(relAgo(stamp))}${games ? " · " + esc(fmtNum(games)) + " games" : ""}</span>`;
}
/* Buff/nerf chips ONLY for units/items/augments actually in this comp,
   and only when the latest listed patch diff names them. */
function patchChangeChipsHtml(c) {
  const diffs = (GUIDES && GUIDES.patchDiffs) || {};
  const keys = Object.keys(diffs);
  if (!keys.length) return "";
  const key = keys[keys.length - 1];
  const inComp = new Set([
    ...(c.hex || []).map(h => h.unit), ...(c.coreUnits || []),
    ...(c.hex || []).flatMap(h => h.items || []), ...(c.augments || []), ...(c.carousel || [])
  ]);
  const seen = new Set(); const chips = [];
  for (const ch of (diffs[key].changes || [])) {
    if (ch.dir !== "buff" && ch.dir !== "nerf") continue;
    const subject = String(ch.what || "").split(" — ")[0].trim();
    if (!inComp.has(subject)) continue;
    // Show WHICH stat moved: one patch can buff an item's Health and
    // nerf its AP in the same patch (Crownguard, 19.1b: Health
    // 100→150, AP 20→10) — a bare "Buffed: Crownguard" chip next to
    // "Nerfed: Crownguard" reads as a contradiction (Jordon, 27 Dec).
    const label = String(ch.what || "").replace(" — ", ": ");
    const id = String(ch.what || "") + "|" + ch.dir;
    if (seen.has(id)) continue;
    seen.add(id);
    chips.push(ch.dir === "buff"
      ? `<span class="pill buff-chip" title="${esc(ch.what)}: ${esc(ch.before)} → ${esc(ch.after)}">▲ Buffed: ${esc(label)}</span>`
      : `<span class="pill nerf-chip" title="${esc(ch.what)}: ${esc(ch.before)} → ${esc(ch.after)}">▼ Nerfed: ${esc(label)}</span>`);
  }
  return chips.length ? `<span class="patch-chips" aria-label="Patch ${esc(key)} changes in this comp">${chips.join("")}<span class="muted small">${esc(key)} balance</span></span>` : "";
}
function unlockPathHtml(c) {
  const names = [...new Set([...(c.hex || []).map(h => h.unit), ...(c.coreUnits || [])])];
  const locked = names.map(n => unlockFor(n)).filter(Boolean);
  if (!locked.length)
    return `<div class="card unlock-path"><h3>🔓 Unlock path</h3><p class="meta">No unlockable units in this comp — every unit can be bought from the shop as normal. <span class="pill">Riot fact</span></p></div>`;
  const subs = [...new Set((c.early || []).map(u => u.unit).filter(n => n && !isUnlockable(n)))];
  const rows = locked.map(u => `<div class="urow"><div class="ubody"><b>🔓 ${esc(u.name)}</b>
    <span>${esc(u.condition)} ${u.level ? "Level " + esc(String(u.level)) + " required." : "No level gate."} <span class="pill">Riot fact</span></span></div></div>`).join("");
  return `<div class="card unlock-path"><h3>🔓 Unlock path — ${locked.length} locked unit${locked.length === 1 ? "" : "s"}</h3>
    <p class="meta" style="margin-bottom:8px">Exact quest for each locked unit in this board, in board order. Plan the quest before you need the unit.</p>
    ${rows}
    <p class="kv" style="margin-top:8px"><b>Until they unlock:</b> ${subs.length ? "field the opener — " + esc(subs.join(", ")) + " — and hold items on the opener holder, then swap across." : "field your strongest shop units and hold items on a temporary holder, then swap across."}</p></div>`;
}
function honestNumbersHtml(c, bare) {
  const sample = hasRealStats(c)
    ? fmtNum(c.games) + " games (" + sampleBand(c) + "), patch " + (c.env === "pbe" ? pbePatchLabel() : livePatchLabel())
    : "no ranked games behind this guide yet — stats forming, so no figures are shown";
  return `<div class="card honest-numbers">${bare ? "" : "<h3>Honest numbers</h3>"}
    <p class="kv"><span class="pill">Match sample</span> Avg / top 4 / win / pick: ${esc(sample)}.</p>
    <p class="kv"><span class="pill">Calculated</span> Tier is calculated from avg place (S ≤ 4.15 · A ≤ 4.42 · B ≤ 4.68 · else C); contested band is calculated from pick rate.</p>
    <p class="kv">Board, items, augments and level guide are curated guidance, not measured results.</p>
    <p class="kv"><span class="pill">Riot fact</span> Unlock quests, level gates and patch changes are Riot's stated facts.</p>
    <p class="kv">Augments carry no win-rates here — that data does not exist in the feed, so none is invented.</p></div>`;
}
/* Plain-English hex reasons from the board itself: row = role band,
   carry/items = why protected, neighbours = adjacency. Deterministic. */
function hexWhyHtml(c, mirrored) {
  const hex = (c.hex || []).filter(h => h.row != null && h.col != null);
  if (!hex.length) return "";
  const pos = h => ({ row: h.row, col: mirrored ? 6 - h.col : h.col });
  const band = r => r === 0 ? "front line — soaks damage first" : r === 1 ? "second row — fights early, screened by the front line" : r === 2 ? "third row — mid-board, reaches the fight while staying covered" : "back line — furthest from enemy melee, casts/shoots safely";
  const rows = hex.map(h => {
    const p = pos(h);
    const side = p.col <= 1 ? "left side" : p.col >= 5 ? "right side" : "centre";
    const near = hex.filter(o => o !== h && Math.abs(pos(o).row - p.row) <= 1 && Math.abs(pos(o).col - p.col) <= 1).map(o => o.unit);
    const why = [band(p.row), side,
      h.carry ? "carry — corner/edge keeps it alive longest" : "",
      (h.items || []).length ? "holds " + h.items.join(", ") : "",
      near.length ? "next to " + near.slice(0, 3).join(", ") + " (adjacency)" : "isolated — no adjacency needed"
    ].filter(Boolean).join(" · ");
    return `<p class="kv" style="margin:4px 0"><b>${esc(h.unit)}:</b> ${esc(why)}.</p>`;
  }).join("");
  return `<div class="card hex-why"><h3>Why here? — plain-English positioning</h3>
    <p class="meta" style="margin-bottom:6px">${mirrored ? "Mirrored board: left and right are swapped — use this side when the enemy carry sits opposite your carry, so yours is not focused first." : "Frontline top, backline bottom. Mirror the board when the enemy carry is on the same side as yours."} <span class="pill">Calculated</span></p>${rows}</div>`;
}
let compHexView = { id: "", mode: "normal" }; /* normal | mirror | carry-left | carry-right */
function hexMirroredFor(c) {
  if (compHexView.id !== c.id) return false;
  if (compHexView.mode === "mirror") return true;
  const carry = (c.hex || []).find(h => h.carry) || (c.hex || []).find(h => h.unit === c.carryName);
  if (!carry || carry.col == null) return false;
  if (compHexView.mode === "carry-left") return carry.col > 3;
  if (compHexView.mode === "carry-right") return carry.col < 3;
  return false;
}
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-hexview]") : null;
  if (!b) return;
  const [id, mode] = String(b.dataset.hexview).split("|");
  compHexView = { id, mode };
  const y = window.scrollY;
  renderCompDetail(id);
  requestAnimationFrame(() => window.scrollTo(0, y));
});
/* Stage boards (Lane W3, 31 Dec 2026): Early / Mid / Final switcher on
   the comp detail Board zone. fetch_comps.py now emits positioned
   stageBoards (early + mid) for every comp — the comp's own early unit
   list and its level guide's mid-stage units run through the same
   place_hexes placement as the final board. Until a refreshed comps
   file lands (and for any comp missing them), the fallback below
   derives the stage boards from the final board's own positions: a
   stage unit that is on the final board shows in its final position,
   with the early list's items/stars for the Early stage; stage units
   with no final-board position are NOT placed — they are named under
   the board instead (partial flag), never given an invented hex. */
let compStageView = { id: "", stage: "final" }; /* early | mid | final */
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-stageview]") : null;
  if (!b) return;
  const [id, stage] = String(b.dataset.stageview).split("|");
  compStageView = { id, stage };
  const y = window.scrollY;
  renderCompDetail(id);
  requestAnimationFrame(() => window.scrollTo(0, y));
});
function stageBoardsFor(c) {
  const stages = levelGuideFor(c);
  const byUnit = {};
  (c.hex || []).forEach(h => { if (h && h.unit && !byUnit[h.unit]) byUnit[h.unit] = h; });
  const data = c.stageBoards || {};
  const earlySrc = {};
  (c.early || []).forEach(u => { if (u && u.unit && !earlySrc[u.unit]) earlySrc[u.unit] = u; });
  const earlyNames = [...new Set((c.early || []).map(u => u && u.unit).filter(Boolean))];
  const early = (data.early && data.early.length) ? data.early
    : earlyNames.map(n => byUnit[n]).filter(Boolean).map(h => ({
        unit: h.unit, row: h.row, col: h.col, cost: h.cost,
        items: (earlySrc[h.unit] && earlySrc[h.unit].items) || h.items || [],
        stars: (earlySrc[h.unit] && earlySrc[h.unit].stars) || h.stars,
        carry: h.unit === c.carryName }));
  const midGuide = stages[1] || null;
  const midNames = [...new Set((midGuide && midGuide.units) || [])];
  const mid = (data.mid && data.mid.length) ? data.mid
    : midNames.map(n => byUnit[n]).filter(Boolean);
  return {
    early: { board: early, guide: stages[0] || null, names: earlyNames,
             partial: early.length < earlyNames.length },
    mid: { board: mid, guide: midGuide, names: midNames,
           partial: mid.length < midNames.length },
    final: { board: c.hex || [], guide: stages[stages.length - 1] || null,
             names: (c.hex || []).map(h => h.unit), partial: false }
  };
}
function stageGuideHtml(info, stageLabel) {
  const g = info.guide;
  if (!g) return "";
  const missing = info.names.filter(n => !info.board.some(h => h.unit === n));
  return `<div class="card stage-guide" style="margin-top:10px">
    <h3 style="margin-bottom:4px">${esc(stageLabel)} stage — ${esc(g.label || "")}</h3>
    ${g.timing ? `<p class="meta" style="margin-bottom:6px">${esc(g.timing)}</p>` : ""}
    ${g.tip ? `<p class="kv">${esc(g.tip)}</p>` : ""}
    ${info.names.length ? `<p class="muted small" style="margin-top:6px">Stage units: ${esc(info.names.join(", "))}</p>` : ""}
    ${info.partial && missing.length ? `<p class="muted small" style="margin-top:4px">Not placed on the board above: ${esc(missing.join(", "))} — the data carries no final-board position for them at this stage, so no hex is invented for them.</p>` : ""}
  </div>`;
}

function trendHtml(c) {
  if (!hasRealStats(c)) return `<span class="muted">trend — stats forming</span>`;
  if (c.trend == null || trendDataForming()) return `<span class="muted">trend — forming</span>`;
  const d = Number(c.trend);
  if (Math.abs(d) < 0.005) return `<span class="muted">trend — steady</span>`;
  /* Trend is avg-placement change vs about a day ago: negative is
     better (placing higher). Plain words, no arrows — arrows read as
     inverted because a lower place is better (Jordon, 14 Dec 2026). */
  return d < 0
    ? `<span style="color:var(--teal)">${Math.abs(d).toFixed(2)} better avg place</span>`
    : `<span style="color:#f472b6">${d.toFixed(2)} worse avg place</span>`;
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
  return Math.abs(d).toFixed(2) + (d < 0 ? " better" : " worse");
}
/* Full army roster icons for a comp card/row (hex board, else core units). */
function compRosterHtml(c, labelled) {
  const hex = (c.hex || []).slice(0, 9);
  const units = hex.length
    ? hex.map(h => ({ unit: h.unit, cost: (D19.championCosts && D19.championCosts[h.unit]) || h.cost, items: h.items || [], carry: h.carry || h.unit === c.carryName, stars: h.stars || 0 }))
    : (c.coreUnits || []).slice(0, 9).map(u => ({ unit: u, cost: (D19.championCosts || {})[u], items: [], carry: u === c.carryName, stars: 0 }));
  if (!units.length) return "";
  const label = units.map(u => u.unit).join(", ");
  if (!labelled) {
    const faces = units.map(u => faceHtml(champIcon19(u.unit), u.unit, COST[u.cost] || "c1", u.items.length ? u.items : undefined, u.carry));
    return `<span class="roster comp-roster" aria-label="Units: ${esc(label)}">${faces.join("")}</span>`;
  }
  /* Labelled roster (comp list cards, 27 Dec 2026): portrait with the
     unit's name underneath, its items and star level — the team reads at
     a glance instead of as a row of anonymous faces. */
  const cells = units.map(u => `<span class="unit-cell${u.carry ? " carry" : ""}">${faceHtml(champIcon19(u.unit), u.unit, COST[u.cost] || "c1", u.items.length ? u.items : undefined, u.carry)}<span class="unit-stars" aria-hidden="true">${u.stars >= 2 ? "★".repeat(Math.min(u.stars, 3)) : ""}</span><span class="unit-items">${u.items.slice(0, 3).map(n => `<img src="${esc(safeUrl(itemIcon19(n)))}" alt="${esc(n)}" title="${esc(n)}" loading="lazy" decoding="async" onerror="this.remove()">`).join("")}</span><span class="unit-name">${esc(u.unit)}</span></span>`).join("");
  return `<span class="roster comp-roster labelled" aria-label="Units: ${esc(label)}">${cells}</span>`;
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
  const body = `
    <p class="muted small" style="margin-bottom:8px">Comps that share this carry or most of this board, so the switch costs the fewest units:</p>
    ${scored.map(({ o, shared, sameCarry }) => `<a class="row comp-row" href="#/comp/${encodeURIComponent(o.id)}" aria-label="Open ${esc(o.title)}"><span class="body"><b>${esc(o.title)} <span class="chev">›</span></b><span>${esc(tierText(o.tier))} · ${hasRealStats(o) ? "avg " + esc(String(o.avgPlacement)) + " · " + esc(fmtNum(o.games)) + " games (" + esc(sampleBand(o)) + ")" : "stats forming"} · ${sameCarry ? "same carry (" + esc(o.carryName) + ")" : shared + " shared units"}</span>${compRosterHtml(o)}</span></a>`).join("")}`;
  return detailSectionHtml("Pivot options — if this comp is taken", "cheapest switches", body, `<h2>Pivot options — if this comp is taken</h2>${body}`);
}
/* root: optional container (Browse right pane does not use comps, but the
   same pattern keeps the full-page and pane renders identical). */

/* ---------- SHARE CARDS, GAME PLAN, FIRST-10, POSITIONING TRAINER ----------
   16 Dec 2026 £0 list. All local/manual-input only: no live reading, no
   accounts, no invented stats. Share cards carry the board, the Team
   Planner code and the comp/builder link so they work in Discord. */
function copyTextWithToast(text, okMsg) {
  const done = () => toast(okMsg);
  const fail = () => toast("Copy failed — your browser blocked it.");
  if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).then(done, () => fallbackCopy(text, done, fail));
  else fallbackCopy(text, done, fail);
}
function shareCardFromComp(c) {
  return {
    title: c.title,
    sub: [c.tier ? tierText(c.tier) : "", c.playstyle || "", compPatchLabel(c),
      hasRealStats(c) ? "avg " + c.avgPlacement + " · " + fmtNum(c.games) + " games (" + sampleBand(c) + ")" : "stats forming"]
      .filter(Boolean).join(" · "),
    units: (c.hex || []).map(h => h.unit + ((h.items || []).length ? " (" + h.items.join(", ") + ")" : "")),
    traits: (c.traits || []).slice(),
    code: (compCodeFor(c) || {}).code || "",
    url: "https://js-tft.co.uk/#/comp/" + encodeURIComponent(c.id)
  };
}
function shareCardFromBuilder() {
  const units = builderUnits();
  const code = teamCodeLookup() && units.length ? builderTeamCode().code : "";
  return {
    title: (builderName || "").trim() || "My Tactician's Forge board",
    sub: LIVE_SET_LABEL + " · " + envLabel() + " · " + units.length + " units",
    units: units.map(u => u.name + (u.stars > 1 ? " " + u.stars + "★" : "") +
      ((u.items || []).length ? " (" + u.items.join(", ") + ")" : "")),
    traits: [],
    code,
    url: units.length ? "https://js-tft.co.uk/#/builder/" + builderSharePayload() : "https://js-tft.co.uk/#/builder"
  };
}
function discordShareText(card) {
  return ["**" + card.title + "**", card.sub,
    card.units.length ? "Units: " + card.units.join(" · ") : "",
    card.traits.length ? "Traits: " + card.traits.join(" · ") : "",
    card.code ? "Team Planner code: `" + card.code + "`" : "",
    card.url].filter(Boolean).join("\n");
}
function shareBoardImage(card) {
  const W = 1080;
  const lines = [];
  const wrap = (text, max) => {
    const out = []; let line = "";
    String(text || "").split(" ").forEach(w => {
      if ((line + " " + w).trim().length > max && line) { out.push(line); line = w; }
      else line = line ? line + " " + w : w;
    });
    if (line) out.push(line);
    return out;
  };
  wrap(card.units.join(" · "), 52).forEach(l => lines.push(["Units", l]));
  if (card.traits.length) wrap(card.traits.join(" · "), 52).forEach(l => lines.push(["Traits", l]));
  const H = 250 + lines.length * 46 + (card.code ? 90 : 30) + 80;
  const canvas = document.createElement("canvas"); canvas.width = W; canvas.height = H;
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#0a1128"; ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = "#f5c451"; ctx.font = "bold 50px system-ui, sans-serif";
  wrap(card.title, 34).slice(0, 2).forEach((l, i) => ctx.fillText(l, 48, 82 + i * 56));
  ctx.fillStyle = "#aebadd"; ctx.font = "30px system-ui, sans-serif";
  ctx.fillText(card.sub.slice(0, 64), 48, 196);
  let y = 262;
  lines.forEach(([label, l]) => {
    ctx.fillStyle = "#2dd4bf"; ctx.font = "bold 28px system-ui, sans-serif";
    ctx.fillText(label, 48, y);
    ctx.fillStyle = "#eef2ff"; ctx.font = "30px system-ui, sans-serif";
    ctx.fillText(l, 190, y);
    y += 46;
  });
  if (card.code) {
    ctx.fillStyle = "#aebadd"; ctx.font = "26px system-ui, sans-serif";
    ctx.fillText("Team Planner code — paste in TFT:", 48, y + 24);
    ctx.fillStyle = "#f5c451"; ctx.font = "bold 30px ui-monospace, monospace";
    ctx.fillText(card.code, 48, y + 66);
    y += 90;
  }
  ctx.fillStyle = "#aebadd"; ctx.font = "28px system-ui, sans-serif";
  ctx.fillText("Tactician's Forge · js-tft.co.uk · no ads, no account", 48, H - 36);
  canvas.toBlob(blob => {
    if (!blob) { toast("Image could not be made on this device"); return; }
    const file = new File([blob], "tacticians-forge-board.png", { type: "image/png" });
    if (navigator.canShare && navigator.canShare({ files: [file] })) {
      navigator.share({ files: [file], title: card.title, text: discordShareText(card) }).catch(() => {});
    } else {
      const a = document.createElement("a");
      a.href = URL.createObjectURL(blob); a.download = file.name; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 4000);
      toast("Board image downloaded — drop it in Discord with the code.");
    }
  }, "image/png");
}
document.addEventListener("click", e => {
  const imgBtn = e.target && e.target.closest ? e.target.closest("[data-shareimage]") : null;
  const disBtn = e.target && e.target.closest ? e.target.closest("[data-discordcopy]") : null;
  const btn = imgBtn || disBtn;
  if (!btn) return;
  const which = (imgBtn ? imgBtn.dataset.shareimage : disBtn.dataset.discordcopy) || "";
  let card = null;
  if (which === "builder") {
    if (!builderUnits().length) { toast("Add at least one champion first."); return; }
    card = shareCardFromBuilder();
  } else {
    const c = compById(which);
    if (!c) { toast("That comp could not be found."); return; }
    card = shareCardFromComp(c);
  }
  if (imgBtn) shareBoardImage(card);
  else copyTextWithToast(discordShareText(card), "Copied for Discord — paste it in your server.");
});
/* Game plan at a glance: only fields the comp data already carries
   (opener/holder, carry + tank items, listed augments, carousel,
   contested band from pick rate, pivot comps by shared units). */
function pivotCompList(c) {
  const mine = new Set(c.coreUnits || []);
  return compsForEnv().filter(o => o.id !== c.id).map(o => ({
    o, shared: (o.coreUnits || []).filter(u => mine.has(u)).length,
    sameCarry: !!(o.carryName && c.carryName && o.carryName === c.carryName)
  })).filter(x => x.sameCarry || x.shared >= 4)
    .sort((a, b) => (b.shared - a.shared) || ((a.o.avgPlacement ?? 99) - (b.o.avgPlacement ?? 99)))
    .slice(0, 3);
}
/* Gameplan line for the desktop stats stack (Jordon 27 Dec 2026):
   the comp's own plan text — the first sentence of its first listed
   tip, else the first sentence of its first level-guide stage tip,
   else nothing (the caller then shows the playstyle label alone).
   Verbatim data only: nothing is summarised or invented here. */
function gameplanLineText(c) {
  const firstSentence = t => {
    const txt = String(t || "").trim();
    if (!txt) return "";
    const m = txt.match(/^[^.!?]+[.!?]/);
    return (m ? m[0] : txt).trim();
  };
  const tip = (c.tips || []).map(t => t && t.tip).find(Boolean);
  if (tip) return firstSentence(tip);
  const stage = (c.levelGuide || []).map(s2 => s2 && s2.tip).find(Boolean);
  if (stage) return firstSentence(stage);
  return "";
}
/* The detail-page stats strip with the gameplan line sitting
   directly under the WIN cell (desktop layout stacks the stats
   vertically; the line is desktop-only CSS, phones keep the plain
   strip they have always had). */
function compDetailStatsHtml(c) {
  const cell = (label, val, cls) => `<div><label>${esc(label)}</label><b class="${cls || ""}">${esc(val)}</b></div>`;
  const plan = gameplanLineText(c);
  const planCell = (plan || c.playstyle)
    ? `<div class="gameplan-cell"><label>Gameplan</label><p>${c.playstyle ? `<b>${esc(c.playstyle)}</b>` : ""}${plan ? `${c.playstyle ? " — " : ""}${esc(plan)}` : ""}</p></div>`
    : "";
  return `<div class="stats">${cell("AVG", String(c.avgPlacement))}${cell("TOP 4", String(c.top4Rate) + "%", "gold")}${cell("WIN", String(c.winRate) + "%", "purple")}${planCell}${cell("GAMES", fmtNum(c.games))}</div>`;
}
/* Carousel priority, derived (Jordon 27 Dec 2026): component
   frequency across the carry's and tank's listed items — the same
   carry/tank the game plan names — using the catalog's own combine
   recipes. Most-needed component first; ties keep first-seen order.
   Labelled Calculated like every other derived figure on the site.
   Renders nothing when the comp's items cannot support it. */
function carouselDerivedHtml(c) {
  const hex = c.hex || [];
  const carry = hex.find(h => h.unit === c.carryName) || hex.find(h => h.carry) || null;
  const tank = hex.filter(h => h !== carry && (h.items || []).length)
    .sort((a, b) => (a.row ?? 9) - (b.row ?? 9))[0] || null;
  const holders = [carry, tank].filter(Boolean);
  if (!holders.length) return "";
  const counts = new Map();
  let resolved = 0;
  holders.forEach(h => (h.items || []).forEach(name => {
    const it = (D19.items || []).find(x => x.name === name);
    const parts = (it && it.combine) || [];
    if (parts.length) resolved++;
    parts.forEach(p => counts.set(p, (counts.get(p) || 0) + 1));
  }));
  if (!resolved || !counts.size) return "";
  const order = [...counts.entries()].sort((a, b) => b[1] - a[1]);
  return `<div class="card carousel-derived desktop-only">
    <h3>🎠 Carousel priority <span class="pill">Calculated</span></h3>
    <p class="muted small" style="margin-bottom:8px">The components this comp's carry and tank items are built from, most-needed first — counted from the listed items above, not an outside tier list.</p>
    <div class="tag-row">${order.map(([n, k]) => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}${k > 1 ? " ×" + k : ""}</button>`).join("")}</div>
  </div>`;
}
function gamePlanHtml(c, progression) {
  const hex = c.hex || [];
  const carry = hex.find(h => h.unit === c.carryName) || hex.find(h => h.carry) || null;
  const tank = hex.filter(h => h !== carry && (h.items || []).length)
    .sort((a, b) => (a.row ?? 9) - (b.row ?? 9))[0] || null;
  const holder = ((c.early || []).find(u => (u.items || []).length) || (c.early || [])[0] || {}).unit || "";
  const pivots = pivotCompList(c);
  const row = (label, text) => text ? `<p class="kv" style="margin:4px 0"><b>${esc(label)}:</b> ${esc(text)}</p>` : "";
  const stages = (progression || []).map(s2 => s2.label + " (" + s2.timing + ")").join(" → ");
  return `<div class="card game-plan">
    <h3 style="margin-bottom:6px">🎯 Game plan at a glance</h3>
    ${row("Early board", (c.early || []).map(u => u.unit).join(", "))}
    ${row("Item holder", holder ? holder + " holds items until the carry lands" : "")}
    ${row("Carry", carry ? carry.unit + ((carry.items || []).length ? " — " + carry.items.join(", ") : "") : "")}
    ${row("Tank", tank ? tank.unit + ((tank.items || []).length ? " — " + tank.items.join(", ") : "") : "")}
    ${row("Augments listed", (c.augments || []).join(", "))}
    ${row("Carousel first", (c.carousel || []).slice(0, 3).join(", "))}
    ${row("Stages", stages)}
    <p class="kv" style="margin:4px 0"><b>If contested:</b> ${esc(contestedBand(c) + (hasRealStats(c) ? " (pick rate " + c.pickRate + "%)" : ""))}${pivots.length ? " — pivot to " + pivots.map(x => `<a href="#/comp/${encodeURIComponent(x.o.id)}">${esc(x.o.title)}</a>`).join(", ") + " (same carry or most of this board)" : " — no close pivot listed; play for top four rather than rolling to zero"}</p>
    <p class="muted small" style="margin-top:6px">Full stage-by-stage keep / add / remove is in the levelling guide below. Nothing here is a live read of your game — it is this comp's listed plan.</p>
  </div>`;
}
/* Beginner first-10-games path: one system per game, local tick-off. */
const FIRST10 = [
  ["Game 1 — Gold first", "Hold gold to earn interest and do not roll every round. Mistake to avoid: spending below interest for a unit that does not make a pair.", "Econ & streaks", "#/econ"],
  ["Game 2 — Pairs before traits", "Buy pairs of the same champion; a two-star unit beats a weak trait. Mistake to avoid: fielding five one-stars for a trait bonus.", "Browse comps", "#/comps"],
  ["Game 3 — Slam items", "Combine two components into a finished item early instead of waiting for a perfect one. Mistake to avoid: holding components all game.", "Item slam helper", "#/tools"],
  ["Game 4 — One carry, one tank", "Put damage items on one carry and tank items on one frontline unit. Mistake to avoid: spreading items across the whole board.", "What do I play?", "#/finder"],
  ["Game 5 — Augments set direction", "Read all three augment choices and pick the one that fits your items and units, not just the rarest colour.", "Items & augments", "#/items"],
  ["Game 6 — Level on time", "Level at the usual timings for your comp style instead of rolling at a low level. Mistake to avoid: levelling late with a weak board.", "Levelling guide", "#/leveling"],
  ["Game 7 — Position on purpose", "Tanks in front, carry behind, and move the carry away from the enemy carry's side.", "Positioning trainer", "#/positioning"],
  ["Game 8 — Scout the lobby", "Check who else is buying your units. If your line is contested, plan a pivot early instead of forcing it.", "What do I play?", "#/finder"],
  ["Game 9 — Pivot, do not force", "If your items or units point at a different comp, switch. Several good lines beat one forced line.", "Browse comps", "#/comps"],
  ["Game 10 — One lesson per game", "After the game, name one decision you would change — gold, items, levelling or positioning — and fix only that next game.", "Early-game boards", "#/early"]
];
const FIRST10_KEY = "tfh-first10-v1";
function first10Done() {
  try { const v = JSON.parse(localStorage.getItem(FIRST10_KEY) || "[]"); return Array.isArray(v) ? v : []; }
  catch (e) { return []; }
}
function first10Html() {
  const done = first10Done();
  return `<div class="card first10">
    <h3 style="margin-bottom:6px">🔰 Your first 10 games — one lesson per game</h3>
    <p class="meta">Tick each game off as you play it. Progress is saved on this device only — no account. ${done.length} of 10 done.</p>
    ${FIRST10.map(([title, body, label, href], i) => `
      <div class="row" style="cursor:default;align-items:flex-start">
        <button type="button" class="btn ${done.includes(i) ? "gold" : "ghost"}" data-first10="${i}" aria-pressed="${done.includes(i)}">${done.includes(i) ? "✓ Done" : "Tick off"}</button>
        <span class="body"><b>${esc(title)}</b><span>${esc(body)}</span>
        <span><a href="${esc(href)}">${esc(label)} →</a></span></span>
      </div>`).join("")}
  </div>`;
}
document.addEventListener("click", e => {
  const b = e.target && e.target.closest ? e.target.closest("[data-first10]") : null;
  if (!b) return;
  const i = parseInt(b.dataset.first10, 10);
  let done = first10Done();
  done = done.includes(i) ? done.filter(x => x !== i) : done.concat(i);
  try { localStorage.setItem(FIRST10_KEY, JSON.stringify(done)); } catch (err) {}
  const box = b.closest(".first10");
  if (box) box.outerHTML = first10Html();
});
/* Positioning trainer: static scenarios, tap the better spot, local score.
   No opponent-board reading — generic rules only. */
const POS_QUIZ = [
  ["The enemy carry is in their bottom-left corner. Where does your carry go?",
   ["Bottom-left, same side", "Bottom-right, opposite side"], 1,
   "Opposite side: your carry targets their frontline first and stays out of the enemy carry's opening damage."],
  ["The enemy team deals heavy area damage. How should your frontline stand?",
   ["Clumped in the centre", "Spread across the front row"], 1,
   "Spread out so one area spell cannot hit every tank at once."],
  ["An enemy diver jumps to your backline every fight. Where does your carry stand?",
   ["Alone in the far corner", "One hex in, with a tank beside them"], 1,
   "A bodyguard next to the carry gives the diver a second target and buys your carry time."],
  ["Where does your main tank belong?",
   ["Front row, centre", "Back row, protecting the carry"], 0,
   "Front and centre: the tank takes the first hits so the carry can deal damage."],
  ["You have five seconds before the fight. What is the best use of them?",
   ["Roll once for luck", "Scout the next opponent and move your carry"], 1,
   "Scouting and moving the carry opposite their carry wins more fights than one hopeful roll."],
  ["Your carry keeps dying to a single-target backline threat. What helps most?",
   ["More damage items on the carry", "Move the carry and put a cheap unit where it stood"], 1,
   "Bait the threat onto a cheap unit and keep the carry out of its line."]
];
const POS_KEY = "tfh-pos-trainer-v1";
function posAnswers() {
  try { const v = JSON.parse(localStorage.getItem(POS_KEY) || "{}"); return v && typeof v === "object" ? v : {}; }
  catch (e) { return {}; }
}
function positioningTrainerHtml() {
  const ans = posAnswers();
  const answered = Object.keys(ans).length;
  const score = POS_QUIZ.filter((q, i) => ans[i] === q[2]).length;
  return `<div class="card pos-trainer">
    <h3 style="margin-bottom:6px">🧭 Positioning trainer — tap the better spot</h3>
    <p class="meta">Six static scenarios. Score is saved on this device only. ${answered ? "Score: " + score + " of " + answered + " answered." : "Not started yet."}</p>
    ${POS_QUIZ.map(([q, opts, correct, why], i) => `
      <div style="margin-top:12px">
        <p class="kv"><b>${i + 1}. ${esc(q)}</b></p>
        <div class="btn-row">
          ${opts.map((o, j) => `<button type="button" class="btn ${ans[i] == null ? "ghost" : j === correct ? "gold" : ans[i] === j ? "teal-o" : "ghost"}" data-posq="${i}" data-posa="${j}">${esc(o)}</button>`).join("")}
        </div>
        ${ans[i] != null ? `<p class="muted small">${ans[i] === correct ? "✓ Correct. " : "✗ Not quite. "}${esc(why)}</p>` : ""}
      </div>`).join("")}
    ${answered ? `<button type="button" class="btn ghost" data-posreset="1" style="margin-top:12px">Reset trainer</button>` : ""}
    <h3 style="margin-top:16px">60-second scouting checklist</h3>
    <ul class="tips">
      <li>Which side is the enemy carry on? Move yours opposite.</li>
      <li>Is anyone diving or sniping your backline? Add a bodyguard or bait unit.</li>
      <li>Heavy area damage opposite? Spread the frontline.</li>
      <li>Is your line contested? Check who is buying your units before you roll.</li>
    </ul>
  </div>`;
}
document.addEventListener("click", e => {
  const reset = e.target && e.target.closest ? e.target.closest("[data-posreset]") : null;
  const b = e.target && e.target.closest ? e.target.closest("[data-posq]") : null;
  if (!reset && !b) return;
  let ans = posAnswers();
  if (reset) ans = {};
  else ans[b.dataset.posq] = parseInt(b.dataset.posa, 10);
  try { localStorage.setItem(POS_KEY, JSON.stringify(ans)); } catch (err) {}
  const box = (reset || b).closest(".pos-trainer");
  if (box) box.outerHTML = positioningTrainerHtml();
});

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
    
    <h1>Meta comps — ${env === "pbe" ? "PBE" : "LIVE"}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${list.length} comps</p>
    <div class="tag-row" style="margin:0 0 10px">${freshnessBadgeHtml(env)}</div>
    <div id="compareBarSlot">${compareBarHtml()}</div>
    ${envMirrorLineHtml()}
    <details class="comps-note"><summary>About these stats</summary>
      <p class="muted small">Got units or items already? <a href="#/finder">Comp finder</a> ranks comps by overlap. Building your own? <a href="#/builder">Team builder</a>.${env === "pbe" ? " PBE comps carry PBE stats — boards are the same as LIVE." : ""} ${esc(dataTrustNoteText())}</p>
    </details>
    <div class="search-panel">
      <input class="search" id="compq" type="search" placeholder="Search comps, units or traits…" value="${esc(compUI.q)}" autocomplete="off" aria-label="Search comps, units or traits">
      <button type="button" class="btn ghost" id="compClearSearch" ${compUI.q ? "" : "hidden"}>✕ Clear</button>
    </div>
    <div class="tier-rail" role="group" aria-label="Tier deck \u2014 tap a tier to filter">
      ${["all", "S", "A", "B", "C", "X"].filter(t => t === "all" || (tierCounts[t] || 0) > 0).map(t => `<button type="button" class="tier-chip tier-${t === "all" ? "all" : t}${compUI.tier === t ? " on" : ""}" data-comptier="${t}" aria-pressed="${compUI.tier === t}">${t === "all" ? "All" : t === "X" ? "X \u00b7 New / unrated" : t} <b>${t === "all" ? list.length : tierCounts[t] || 0}</b></button>`).join("")}
    </div>
    <details class="card comp-filters" ${compFiltersOpen ? "open" : ""}>
      <summary>Filters${compActiveFilterCount() ? " (" + compActiveFilterCount() + " active)" : ""}</summary>
      <div class="comp-controls" style="margin-top:10px">
      <select class="dd-select" id="compSortSel" aria-label="Sort comps">
        ${[["tier", "Tier (S → C)"], ["avg", "Avg place"], ["win", "Win %"], ["top4", "Top 4 %"], ["pick", "Pick rate"], ["games", "Games"]].map(([k, l]) => `<option value="${k}"${compUI.sort === k ? " selected" : ""}>${l}</option>`).join("")}
      </select>
      <select class="dd-select" id="compTierSel" aria-label="Filter by tier">
        <option value="all"${compUI.tier === "all" ? " selected" : ""}>All tiers</option>
        ${tiers.map(t => `<option value="${t}"${compUI.tier === t ? " selected" : ""}>${t}-tier</option>`).join("")}
      </select>
      <select class="dd-select" id="compStyleSel" aria-label="Filter by playstyle">
        <option value="all"${compUI.style === "all" ? " selected" : ""}>All playstyles</option>
        ${[...new Set(list.map(playstyleCategory))].sort().map(s => `<option value="${esc(s)}"${compUI.style === s ? " selected" : ""}>${esc(s)}</option>`).join("")}
      </select>
      <select class="dd-select" id="compDiffSel" aria-label="Filter by difficulty">
        <option value="all"${compUI.difficulty === "all" ? " selected" : ""}>Any difficulty</option>
        ${["EASY", "MEDIUM", "HARD"].filter(d => list.some(c => c.difficulty === d)).map(d => `<option value="${d}"${compUI.difficulty === d ? " selected" : ""}>${d.charAt(0) + d.slice(1).toLowerCase()}</option>`).join("")}
        ${list.some(c => !c.difficulty) ? `<option value="none"${compUI.difficulty === "none" ? " selected" : ""}>Difficulty not stated</option>` : ""}
      </select>
      <select class="dd-select" id="compMinGamesSel" aria-label="Filter by sample size">
        ${[[0, "Any sample size"], [100, "100+ games"], [1000, "1,000+ games"], [10000, "10,000+ games (large sample)"]].map(([k, l]) => `<option value="${k}"${compUI.minGames === k ? " selected" : ""}>${l}</option>`).join("")}
      </select>
      </div>
      <div class="toggle-row"><button type="button" class="fav-toggle ${compUI.favOnly ? "on" : ""}" id="compFavToggle" aria-pressed="${compUI.favOnly}">\u2605 Favourites only</button><button type="button" class="fav-toggle ${compUI.lockedOnly ? "on" : ""}" id="compLockedToggle" aria-pressed="${compUI.lockedOnly}">🔓 With locked units only</button><button type="button" class="fav-toggle ${compUI.beginner ? "on" : ""}" id="compBeginnerToggle" aria-pressed="${compUI.beginner}">🌱 Beginner friendly (Easy only)</button>${skinsToggleHtml()}</div>
    </details>
    <div id="compList"></div>
    <p class="muted small" style="margin-top:10px">Tiers: S ≤ 4.15 avg · A ≤ 4.42 · B ≤ 4.68 · else C · UNRATED = stats forming, no games yet. Tap a comp for the hex board, level guide and items.</p>
  </section>`;
  $$("[data-comptier]", view).forEach(b => b.addEventListener("click", () => { compUI.tier = b.dataset.comptier; renderComps(root); }));
  const filtersBox = view.querySelector(".comp-filters");
  if (filtersBox) filtersBox.addEventListener("toggle", () => { compFiltersOpen = filtersBox.open; });
  const searchInput = view.querySelector("#compq");
  if (searchInput) {
    searchInput.addEventListener("input", e => {
      compUI.q = e.target.value;
      const clr = view.querySelector("#compClearSearch");
      if (clr) clr.hidden = !compUI.q;
      renderCompList(view);
    });
    searchInput.addEventListener("keydown", e => {
      if (e.key === "Escape") { compUI.q = ""; renderComps(root); }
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
  const styleSel = view.querySelector("#compStyleSel");
  if (styleSel) styleSel.addEventListener("change", e => { compUI.style = e.target.value; renderComps(root); });
  const diffSel = view.querySelector("#compDiffSel");
  if (diffSel) diffSel.addEventListener("change", e => { compUI.difficulty = e.target.value; renderComps(root); });
  const minGamesSel = view.querySelector("#compMinGamesSel");
  if (minGamesSel) minGamesSel.addEventListener("change", e => { compUI.minGames = Number(e.target.value) || 0; renderComps(root); });
  const favToggle = view.querySelector("#compFavToggle");
  if (favToggle) favToggle.addEventListener("click", () => { compUI.favOnly = !compUI.favOnly; renderComps(root); });
  const lockedToggle = view.querySelector("#compLockedToggle");
  if (lockedToggle) lockedToggle.addEventListener("click", () => { compUI.lockedOnly = !compUI.lockedOnly; renderComps(root); });
  const beginnerToggle = view.querySelector("#compBeginnerToggle");
  if (beginnerToggle) beginnerToggle.addEventListener("click", () => { compUI.beginner = !compUI.beginner; renderComps(root); });
  const skinToggle = view.querySelector("[data-skins-toggle]");
  if (skinToggle) skinToggle.addEventListener("click", () => { setShowSkins(!showSkins); renderComps(root); });
  renderCompList(view);
}
document.addEventListener("click", e => {
  if (e.target && e.target.closest && e.target.closest("[data-clearcompfilters]")) { clearCompFilters(); renderComps(); }
  if (e.target && e.target.closest && e.target.closest("[data-clearsearch]")) { globalSearchQ = ""; renderSearch(); }
});
/* Plain-language tags calculated from the comp's own printed stats —
   one-row judgement in the style of the clearest rival decks.
   Thresholds are presentation of the numbers on the same card, never
   a separate hidden score. */
function compTagsHtml(c) {
  if (!hasRealStats(c)) return "";
  const tags = [];
  if (Number(c.top4Rate) >= 57) tags.push("Consistent top 4");
  if (Number(c.winRate) >= 13) tags.push("High win %");
  else if (Number(c.winRate) >= 11 && Number(c.top4Rate) < 52) tags.push("Top-heavy — plays for first");
  const band = contestedBand(c);
  if (band === "Very contested" || band === "Contested") tags.push(band);
  if (c.difficulty === "EASY") tags.push("Beginner friendly");
  if (!tags.length) return "";
  return `<div class="comp-meta tag-line" title="Calculated from this comp's stats above">${tags.slice(0, 3).map(t => `<span class="pill tagpill">${esc(t)}</span>`).join(" ")} <span class="pill">Calculated</span></div>`;
}
/* Core / flex split for the deck row: core = the comp's listed core
   units; flex adds = the units it adds as it levels that are not already
   on the board or in the core. Data only — nothing derived beyond set
   difference. */
function compCoreFlexHtml(c) {
  const core = (c.coreUnits || []).slice(0, 7);
  if (!core.length) return "";
  const onBoard = new Set([...(c.hex || []).map(h => h.unit), ...core]);
  const flex = [...new Set((c.levelUps || []).filter(u => u && !onBoard.has(u)))].slice(0, 4);
  return `<div class="comp-meta coreflex"><b>Core:</b> ${esc(core.join(", "))}${flex.length ? ` · <b>Flex adds:</b> ${esc(flex.join(", "))}` : ""}</div>`;
}
function renderCompList(scope) {
  const q = compUI.q.trim().toLowerCase();
  let list = compsForEnv().slice();
  if (compUI.tier !== "all") list = list.filter(c => c.tier === compUI.tier);
  if (compUI.style !== "all") list = list.filter(c => playstyleCategory(c) === compUI.style);
  if (compUI.difficulty === "none") list = list.filter(c => !c.difficulty);
  else if (compUI.difficulty !== "all") list = list.filter(c => c.difficulty === compUI.difficulty);
  if (compUI.minGames > 0) list = list.filter(c => hasRealStats(c) && Number(c.games) >= compUI.minGames);
  if (compUI.favOnly) list = list.filter(c => isFav("comps", c.id));
  if (compUI.lockedOnly) list = list.filter(c => (c.hex || []).some(h => isUnlockable(h.unit)) || (c.coreUnits || []).some(u => isUnlockable(u)));
  if (compUI.beginner) list = list.filter(c => c.difficulty === "EASY");
  if (q) list = list.filter(c =>
    c.title.toLowerCase().includes(q) ||
    (c.coreUnits || []).some(u => u.toLowerCase().includes(q)) ||
    (c.traits || []).some(t => t.toLowerCase().includes(q)) ||
    (c.playstyle || "").toLowerCase().includes(q));
  const el = (scope || document).querySelector("#compList");
  if (!list.length) { el.innerHTML = `<div class="empty">${compsForEnv().length ? `No comps match — <button type="button" class="btn gold" data-clearcompfilters style="width:auto;margin-top:10px">Clear filters</button>` : "Comp data has not loaded yet — check back after the next site build."}</div>`; return; }
  const cardHtml = c => { const chips = patchChangeChipsHtml(c); const lockedNames = [...new Set([...(c.hex || []).map(h => h.unit), ...(c.coreUnits || [])])].map(n => unlockFor(n)).filter(Boolean).map(u => u.name); return `
      <div class="comp-card-wrap"><a class="comp-card deckrow" href="#/comp/${encodeURIComponent(c.id)}">
        <div class="comp-top"><span class="comp-badge tier-${esc(c.tier || "C")}">${esc(c.tier || "?")}</span><span class="comp-tblock"><b>${esc(c.title)}</b><span class="comp-ptag">${esc(c.playstyle || "")}</span></span>${isFav("comps", c.id) ? `<span class="comp-saved" title="Saved to My Forge">★</span>` : ""}</div>
        <div class="comp-meta stats-line">${hasRealStats(c) ? `Avg ${esc(String(c.avgPlacement))} · Top 4 ${esc(String(c.top4Rate))}% · Win ${esc(String(c.winRate))}% · ${esc(fmtNum(c.games))} games (${esc(sampleBand(c))})` : "Stats forming — no games yet"}${c.difficulty ? ` <span class="pill diff-pill">${esc(c.difficulty)}</span>` : ""}</div>
        ${compRosterHtml(c, true)}
        ${chips ? `<div class="comp-chips">${chips}</div>` : ""}
        ${compDifficultyHtml(c)}
        ${lockedNames.length ? `<div class="comp-meta unlock-line">🔓 Unlocks: ${lockedNames.map(n => `<b>${esc(n)}</b>`).join(", ")}</div>` : ""}
      </a>${copyCodeBtnHtml(c, "comp-card-copy")}<button type="button" class="btn ghost comp-card-copy${compareIds.includes(c.id) ? " on" : ""}" data-compare="${esc(c.id)}" aria-pressed="${compareIds.includes(c.id)}" title="Compare this comp side by side">⚖️ ${compareIds.includes(c.id) ? "In compare" : "Compare"}</button></div>`; };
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
function hexBoardHtml(comp, mirrored) {
  const cells = Array.from({ length: 28 }, () => null);
  (comp.hex || []).forEach(h => {
    const col = mirrored ? 6 - h.col : h.col;
    if (h.row != null && h.col != null && h.row >= 0 && h.row < 4 && col >= 0 && col < 7) cells[h.row * 7 + col] = h;
  });
  return `<div class="board comp-board">${cells.map(h => {
    if (!h) return `<div class="cell"></div>`;
    const cost = (D19.championCosts && D19.championCosts[h.unit]) || h.cost || 3;
    const items = (h.items || []).slice(0, 3);
    return `<div class="cell filled ${COST[cost] || "c1"}" title="${esc(h.unit)} · ${cost} cost${h.carry ? " · carry" : ""}${items.length ? " · " + esc(items.join(", ")) : ""}">${faceHtml(champIcon19(h.unit), h.unit, COST[cost] || "c1", h.items, h.carry)}${h.stars >= 3 ? `<span class="hex-stars">★★★</span>` : ""}${items.length ? `<span class="cell-items">${items.map(n => `<img src="${esc(safeUrl(itemIcon19(n)))}" alt="${esc(n)}" title="${esc(n)}" loading="lazy" decoding="async" onerror="this.remove()">`).join("")}</span>` : ""}<span class="cell-name${h.unit.length > 9 ? " long" : ""}">${esc(h.unit)}</span></div>`;
  }).join("")}</div>`;
}
/* ---------- Items by role (Reborn, 21 Dec 2026) ----------
   The comp data always carried tank items (e.g. Ashe Lulu: Taric with
   Gargoyle Stoneplate / Spirit Visage / Warmog's Armor, Annie with
   Gargoyle Stoneplate / Crownguard) but the page only headlined the
   carry, so tanks looked itemless. Group every item holder by role:
   carry (flagged / carryName), tank & frontline (front row, row 0,
   non-carry holders), other holders (backline non-carry holders).
   Data only — a group with no holders is not shown. */
function itemRolesFor(c) {
  const hex = (c.hex || []).filter(h => h && h.unit);
  const carry = hex.find(h => h.carry) || hex.find(h => h.unit === c.carryName) || null;
  const holders = hex.filter(h => (h.items || []).length);
  const nonCarry = holders.filter(h => h !== carry);
  /* Tank = the frontmost non-carry holders (row 0, or row 1 when a
     comp fields its front line there) — never a backline holder. */
  const frontRow = nonCarry.length ? Math.min(...nonCarry.map(h => h.row || 0)) : 99;
  const tank = frontRow <= 1 ? nonCarry.filter(h => (h.row || 0) === frontRow) : [];
  return {
    carry: carry && (carry.items || []).length ? [carry] : [],
    tank,
    other: nonCarry.filter(h => !tank.includes(h))
  };
}
/* Unlock line for comp list cards (21 Dec 2026): the comp detail page
   already carries the full Unlock path panel, but the list cards only
   showed the small 🔓 badge on faces, so Jordon could not see a comp's
   unlocks without opening it. Same data (guides unlocks), same wording
   as the detail panel. No locked units = no line. */
function compUnlocksHtml(c) {
  const names = [...new Set([...(c.hex || []).map(h => h.unit), ...(c.coreUnits || [])])];
  const locked = names.map(n => unlockFor(n)).filter(Boolean);
  if (!locked.length) return "";
  return `<div class="comp-meta">🔓 Unlocks in this comp: ${locked.map(u => `<b>${esc(u.name)}</b> — ${esc(u.condition)}${u.level ? " · Level " + esc(String(u.level)) + " required" : ""}`).join(" · ")}</div>`;
}
function itemsByRoleHtml(c, bare) {
  const r = itemRolesFor(c);
  const group = (label, cls, list, note) => list.length ? `
    <div class="role-group">
      <h3><span class="pill ${cls}">${label}</span> ${note}</h3>
      ${list.map(h => unitRowHtml(h, c)).join("")}
    </div>` : "";
  const body = group("⚔ Carry items", "gold", r.carry, "— your damage dealer, finish these first")
    + group("🛡 Tank & frontline items", "teal", r.tank, "— front row holders; these keep the carry alive")
    + group("✦ Other item holders", "", r.other, "— spare completed items sit here, never split them");
  if (!body) return "";
  return `<section class="items-by-role" aria-label="Items by role">
    ${bare ? "" : "<h2>Items by role — carry, tank &amp; holders</h2>"}
    <p class="muted small" style="margin-bottom:8px">Every item on this board, grouped by who holds it. Tank items are part of the comp — slam them on the frontline holders, do not leave them on the bench.</p>
    ${body}
  </section>`;
}
function unitRowHtml(h, comp) {
  const cost = (D19.championCosts && D19.championCosts[h.unit]) || h.cost || 3;
  const isTank = comp && !h.carry && h.unit !== comp.carryName && h.row === 0 && (h.items || []).length;
  const items = h.items || [];
  /* Roster declutter (22 Dec 2026, Jordon): item names live ONLY in
     the pills on the right — the text line is cost alone, and a
     champion with no items gets no item area and no "no items"
     text at all, just face + name + cost (+ badges). */
  return `<div class="urow${items.length ? "" : " noitems"}">
    <button type="button" class="face-btn" data-pop="champ:${esc(h.unit)}" aria-label="${esc(h.unit)}">${ufaceHtml(champIcon19(h.unit), h.unit, COST[cost] || "c1", h.items, h.carry)}</button>
    <div class="ubody"><b><button type="button" class="linklike" data-pop="champ:${esc(h.unit)}">${esc(h.unit)}</button>${h.carry ? ` <span class="pill gold">Carry</span>` : ""}${isTank ? ` <span class="pill teal">Tank</span>` : ""}${h.stars >= 3 ? ` <span class="pill">3★</span>` : ""}</b>
    <span>${cost} cost</span></div>
    ${items.length ? `<div class="uitems">${items.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}" title="${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>` : ""}
  </div>`;
}
/* Variants & alternatives, only where the data already carries them:
   the comp's own stage boards and level-guide stages (shown above), the
   catalogue's suggested items where they differ from this board's items,
   and pivot comps derived by shared core units (pivotOptions). */
function compVariantsHtml(c) {
  const altRows = (c.hex || []).map(h => {
    const d = champDetails19(h.unit);
    const suggested = knownItems19((d && d.items) || []);
    const board = knownItems19(h.items || []);
    if (!suggested.length) return "";
    if (suggested.slice().sort().join("|") === board.slice().sort().join("|")) return "";
    if (!board.length && !h.carry) return "";
    return `<div class="urow">
      <button type="button" class="face-btn" data-pop="champ:${esc(h.unit)}" aria-label="${esc(h.unit)}">${ufaceHtml(champIcon19(h.unit), h.unit, COST[(d && d.cost) || h.cost || 3] || "c1", h.items, h.carry)}</button>
      <div class="ubody"><b>${esc(h.unit)}${h.carry ? ` <span class="pill gold">Carry</span>` : ""}</b>
      <span>On this board: ${board.length ? esc(board.join(" · ")) : "no items"}</span>
      <span>Catalogue suggested: ${esc(suggested.join(" · "))}</span></div>
    </div>`;
  }).filter(Boolean).join("");
  const body = `
    <p class="muted small" style="margin-bottom:8px">The Early / Mid / Final stage boards above are this comp's listed progression. For your own positioning, open the board in the builder to move units yourself.</p>
    <div class="btn-row" style="margin-top:0">
      <a class="btn teal-o" href="#/builder/comp/${encodeURIComponent(c.id)}">🧩 Open board in builder</a>
      ${(c.early || []).length ? `<a class="btn ghost" href="#/builder/comp/${encodeURIComponent(c.id)}/early">Open early board</a>` : ""}
    </div>
    ${altRows ? `<h3 style="margin:12px 0 8px">Item alternatives from the champion catalogue</h3>
    <p class="muted small" style="margin-bottom:8px">Where the catalogue's suggested items for a unit differ from the items on this board. These are catalogue suggestions, not ranked stats for this comp.</p>
    ${altRows}` : `<p class="muted small">No catalogue item alternatives differ from this board.</p>`}`;
  return collapsibleHtml("Variants & alternatives", "from the comp data", body);
}
/* Level guide generated from this comp's own board (7 Dec 2026): every
   stage names the actual opener, item holders, roll targets and cap for
   this comp, by playstyle. Existing specific stage notes are kept and
   appended; generic filler notes are dropped, never shown. */
const GENERIC_STAGE_TIP = /follow this comp|cheapest units and play for economy|add the mid-cost units|complete the final board and opt/i;
/* Earliest level an unlockable champion may be fielded in a level guide
   (mirrors fetch_comps.py): explicit level requirements plus the earliest
   stage condition-only unlocks can realistically be met. Smeech needs
   level 9, Sona level 10 — never show them in earlier stages. */
const UNLOCK_EARLIEST_LEVEL = {
  Kobuko: 4, Ashe: 4, Samira: 4, Seraphine: 4, Evelynn: 4,
  Lulu: 5, Tristana: 5, Tibbers: 5,
  Alistar: 7, Alune: 7, Jinx: 7, Kayle: 7, Vayne: 7, Yasuo: 7, Zac: 7,
  Pyke: 7, Thresh: 7, Taliyah: 7,
  "Akali KDA": 8, "Akali True Damage": 8, Aphelios: 8, Gwen: 8, Janna: 8,
  "Lee Sin": 8, Mordekaiser: 8, Teemo: 8, Wukong: 8, Vladimir: 8, Rakan: 8,
  "Baron Nashor": 9, Smeech: 9, Sona: 10,
};
const unlockLevel = name => UNLOCK_EARLIEST_LEVEL[name] || 1;
function levelGuideFor(c) {
  const hex = (c.hex || []).filter(h => h && h.unit);
  if (!hex.length) return c.levelGuide || [];
  const names = list => [...new Set(list.filter(Boolean))];
  const join = list => { const a = names(list); return a.length <= 1 ? (a[0] || "") : a.slice(0, -1).join(", ") + " and " + a[a.length - 1]; };
  const byCost = [...hex].sort((a, b) => (a.cost || 3) - (b.cost || 3) || (b.stars || 2) - (a.stars || 2));
  const carry = hex.find(h => h.unit === c.carryName) || hex.find(h => h.carry && (h.items || []).length) || byCost[byCost.length - 1];
  const holders = hex.filter(h => (h.items || []).length && h.unit !== carry.unit);
  const tank = holders.find(h => h.row === 0) || holders[0] || hex.find(h => h.row === 0) || byCost[byCost.length - 1];
  const secondary = holders.find(h => h.unit !== tank.unit) || null;
  const threeStars = hex.filter(h => (h.stars || 2) >= 3);
  const fiveCosts = hex.filter(h => (h.cost || 0) >= 5);
  const early = (c.early || []).filter(u => u && u.unit && unlockLevel(u.unit) <= 5);
  const opener = names((early.length ? early.map(u => u.unit) : byCost.filter(h => unlockLevel(h.unit) <= 5).slice(0, 4).map(h => h.unit))).slice(0, 5);
  const holder = (early.find(u => (u.items || []).length) || {}).unit || opener[0] || carry.unit;
  const carryItems = (carry.items || []).slice(0, 3);
  const tankItems = (tank.items || []).slice(0, 3);
  const topTraits = (c.traits || []).slice(0, 2).join(" plus ");
  const style = String(c.playstyle || "").toLowerCase();
  let kind = "fast8", rollLevel = 8;
  const slow = style.match(/slow roll \(lvl (\d)\)/);
  const rerollCost = style.match(/(\d)-cost reroll/);
  if (slow) { kind = "reroll"; rollLevel = Number(slow[1]); }
  else if (rerollCost) { kind = "reroll"; rollLevel = Number(rerollCost[1]) + 4; }
  else if (style.includes("fast 9")) { kind = "fast9"; rollLevel = 9; }
  else if (threeStars.some(h => (h.cost || 9) <= 2)) { kind = "reroll"; rollLevel = 6; }
  else if (threeStars.some(h => (h.cost || 9) === 3)) { kind = "reroll"; rollLevel = 7; }
  else if (fiveCosts.length >= 3) { kind = "fast9"; rollLevel = 9; }
  const targets = threeStars.length ? threeStars.map(h => h.unit) : [carry.unit, tank.unit];
  const midMax = kind === "reroll" ? rollLevel : 7;
  const midUnits = names([...(c.levelUps || []), ...byCost.filter(h => (h.cost || 3) <= 3).map(h => h.unit)].filter(n => unlockLevel(n) <= midMax)).slice(0, 6);
  const finalNames = names(hex.map(h => h.unit));
  const existing = (c.levelGuide || []).map(s => String(s.tip || "").trim()).filter(t => t && !GENERIC_STAGE_TIP.test(t));
  const withNote = (text, i) => {
    const note = existing[i];
    if (!note || text.includes(note.slice(0, 40))) return text;
    const tw = new Set(text.toLowerCase().match(/[a-z0-9]+/g) || []);
    const nw = new Set(note.toLowerCase().match(/[a-z0-9]+/g) || []);
    if (nw.size && [...nw].filter(w => tw.has(w)).length / nw.size > 0.45) return text;
    return text + " " + note;
  };

  let earlyTip = kind === "reroll"
    ? `Open ${join(opener)} and bench every copy of ${join(targets)} you see — those are the three-star targets, so pairs matter more than a perfect trait board. Put ${carryItems.length ? join(carryItems.slice(0, 2)) : "completed items"} on ${holder === carry.unit ? carry.unit : holder + " until " + carry.unit + " is upgraded"}, and take components for ${carry.unit} (${join(carryItems) || "damage items"}) at carousel. Do not buy XP past level ${rollLevel}: gold above 50 is your roll money.`
    : `Level to 4 on 2-1 and field ${join(opener)}${topTraits ? ", working towards " + topTraits : ""}. Complete ${carryItems.length ? carryItems[0] : "your first carry item"} on ${holder} straight away rather than holding components, and ${[carry.unit, tank.unit].filter(n => unlockLevel(n) <= 5).length ? "bench " + join([carry.unit, tank.unit].filter(n => unlockLevel(n) <= 5)) + " copies as they appear" : "hold pairs of your opener"}${[carry.unit, tank.unit].filter(n => unlockLevel(n) > 5).length ? "; " + join([carry.unit, tank.unit].filter(n => unlockLevel(n) > 5)) + " only unlock at level " + join([carry.unit, tank.unit].filter(n => unlockLevel(n) > 5).map(n => String(unlockLevel(n)))) + ", so save gold and components for then" : ""}. Level to 5 on 2-5 only on a win streak or with pairs to play; otherwise keep 50 gold building.`;
  let midTip = kind === "reroll"
    ? `Sit at level ${rollLevel} and roll only the gold above 50, hunting ${join(targets)} to three stars${secondary ? " while " + secondary.unit + " takes spare items" : ""}. ${midUnits.filter(n => !opener.includes(n)).length ? "Add " + join(midUnits.filter(n => !opener.includes(n)).slice(0, 4)) + " for traits as slots open" : "Keep the opener fielded and upgrade it in place"}, and finish ${tank.unit}'s items (${join(tankItems) || "tank items"}) so the front line survives while ${carry.unit} ramps. If you are below 40 HP with no target close, roll deeper once — a dead board never finishes its three-stars.`
    : `Level to 6 on 3-2 and 7 on 3-5, adding ${join(midUnits.slice(0, 5))}. Roll at 7 only if your HP is dropping fast or you are one copy from two-star ${carry.unit}; the goal is reaching level 8 with 30+ gold. ${unlockLevel(tank.unit) <= 7 ? "Move items onto " + tank.unit + " (" + (join(tankItems) || "tank items") + ") as the front line firms up" : "Keep tank items on " + holder + " for now — " + tank.unit + " only unlocks at level " + unlockLevel(tank.unit) + ", so move them across then"}, and keep ${carry.unit}'s third item slot open for ${carryItems[2] || "the last component piece"}.`;
  let spikeTip = kind === "reroll"
    ? `Once ${join(targets)} are three-star (or one copy away with the lobby thinning), stop rolling and level: 7, then 8, adding ${join(finalNames.filter(n => !targets.includes(n)).slice(0, 4))}. If a target is heavily contested and still two-star by Stage 4-5, cut losses — level for ${fiveCosts.length ? join(fiveCosts.map(h => h.unit)) : "the strongest units you can two-star"} instead of rolling into fourth place.`
    : kind === "fast9"
    ? `Roll lightly at level 8 on 4-2 — just enough to two-star ${tank.unit} and find one ${carry.unit} — then push to 9 on 5-1 and roll there for ${join(fiveCosts.filter(h => h.unit !== carry.unit).map(h => h.unit)) || "the 5-costs"} plus two-star ${carry.unit}. ${secondary ? secondary.unit + " holds spare items until the 5-costs land. " : ""}If HP forces a full roll at 8, spend to 10 gold and rebuild; a stable 8 beats dying on the way to 9.`
    : `Level to 8 on 4-1 or 4-2 and roll down to about 30 gold for two-star ${carry.unit}, ${tank.unit}${secondary ? " and " + secondary.unit : ""}. That trio with ${join(carryItems)} on ${carry.unit} is the spike — stop rolling once they are two-star and rebuild to 50. If ${carry.unit} is contested and not appearing, put the items on ${secondary ? secondary.unit : tank.unit} and play for top four rather than rolling to zero.`;
  let lateTip = `Cap the board as shown: ${join(finalNames)}${topTraits ? " for " + topTraits : ""}. ${tank.unit} front and centre, ${carry.unit} back row on the side away from the enemy carry, ${secondary ? secondary.unit + " beside " + carry.unit + " so both item holders survive the first cast. " : ""}Level to ${kind === "fast9" ? "10" : "9"} only after the core is upgraded${fiveCosts.filter(h => h.unit !== carry.unit).length ? ", adding " + join(fiveCosts.filter(h => h.unit !== carry.unit).map(h => h.unit)) : ""}; spare items go to ${secondary ? secondary.unit : tank.unit}, never split across unitemised units.`;

  const spikeMax = kind === "fast9" ? 9 : 8;
  if (kind !== "reroll" && unlockLevel(carry.unit) > spikeMax) {
    spikeTip = `Stabilise at level ${spikeMax} with ${tank.unit} and the strongest upgraded units you can field. ${carry.unit} only unlocks at level ${unlockLevel(carry.unit)}, so do not roll for ${carry.unit} before then — protect HP and economy until that level, then complete the board.`;
  }
  const lateUnlocks = finalNames.filter(n => unlockLevel(n) >= 9);
  if (lateUnlocks.length) lateTip += " " + lateUnlocks.map(n => `${n} only joins at level ${unlockLevel(n)} once unlocked — do not plan around ${n} before then.`).join(" ");
  return [
    { label: "Level 4–5 • Early", timing: "Stage 2-1 → 2-6", units: opener, tip: withNote(earlyTip, 0) },
    { label: kind === "reroll" ? `Level ${rollLevel} • Reroll` : "Level 6–7 • Mid Game", timing: kind === "reroll" ? "Stage 3-1 → 4-1" : "Stage 3-2 → 3-5", units: midUnits.length ? midUnits : opener, tip: withNote(midTip, 1) },
    { label: kind === "reroll" ? "Level up • After three-stars" : kind === "fast9" ? "Level 8–9 • Roll-down" : "Level 8 • Roll-down", timing: kind === "reroll" ? "Stage 4-1+" : "Stage 4-1 → 5-1", units: names([carry.unit, tank.unit, secondary && secondary.unit, ...fiveCosts.map(h => h.unit)].filter(n => n && unlockLevel(n) <= spikeMax)), tip: spikeTip },
    { label: "Late game • Cap", timing: "Stage 5-1+", units: finalNames, tip: withNote(lateTip, 2) },
  ];
}
/* Per-level progression (12 Dec 2026): one step per level with explicit
   Keep / Add / Remove unit rows, derived deterministically from the
   comp's opener, final board, level-up units, costs and unlock levels.
   Temporary opener/bridge units are swapped out for final units at the
   roll/spike level; unlock units never appear before their level. */
function levelProgressionFor(c) {
  const hexByUnit = {};
  (c.hex || []).forEach(h => { if (h && h.unit && !hexByUnit[h.unit]) hexByUnit[h.unit] = h; });
  const final = Object.values(hexByUnit);
  if (!final.length) return [];
  const finalNames = final.map(h => h.unit);
  const style = String(c.playstyle || "").toLowerCase();
  const threeStars = final.filter(h => (h.stars || 2) >= 3);
  const fiveCosts = final.filter(h => (h.cost || 0) >= 5);
  let kind = "fast8", rollLevel = 8;
  const slow = style.match(/slow roll \(lvl (\d)\)/);
  const rerollCost = style.match(/(\d)-cost reroll/);
  if (slow) { kind = "reroll"; rollLevel = Number(slow[1]); }
  else if (rerollCost) { kind = "reroll"; rollLevel = Number(rerollCost[1]) + 4; }
  else if (style.includes("fast 9")) { kind = "fast9"; rollLevel = 9; }
  else if (threeStars.some(h => (h.cost || 9) <= 2)) { kind = "reroll"; rollLevel = 6; }
  else if (threeStars.some(h => (h.cost || 9) === 3)) { kind = "reroll"; rollLevel = 7; }
  else if (fiveCosts.length >= 3) { kind = "fast9"; rollLevel = 9; }
  else if (style === "standard") { kind = "standard"; rollLevel = 7; }
  const earliest = h => {
    const cost = h.cost || 3;
    let base = cost <= 2 ? 4 : cost === 3 ? 5
      : cost === 4 ? (kind === "fast8" || kind === "fast9" ? 8 : 7)
      : cost === 5 ? (kind === "fast9" ? 9 : 8) : 9;
    if (kind === "reroll" && cost >= 4) base = Math.max(base, rollLevel + 1);
    return Math.max(base, unlockLevel(h.unit));
  };
  const candOrder = level => (a, b) =>
    ((earliest(a) === level ? 0 : 1) - (earliest(b) === level ? 0 : 1)) ||
    (((a.stars || 2) >= 3 ? 0 : 1) - ((b.stars || 2) >= 3 ? 0 : 1)) ||
    ((a.unit === c.carryName ? 0 : 1) - (b.unit === c.carryName ? 0 : 1)) ||
    ((b.items || []).length - (a.items || []).length) ||
    ((a.cost || 3) - (b.cost || 3)) || a.unit.localeCompare(b.unit);
  let early = [...new Set((c.early || []).map(u => u && u.unit).filter(u => u && unlockLevel(u) <= 5))];
  if (!early.length) early = final.filter(h => unlockLevel(h.unit) <= 5).sort((a, b) => (a.cost || 3) - (b.cost || 3)).slice(0, 4).map(h => h.unit);
  const temps = early.filter(u => !finalNames.includes(u));
  const holder = ((c.early || []).find(u => u && (u.items || []).length) || {}).unit || "";
  const ups = [...new Set(c.levelUps || [])].filter(u => u && !finalNames.includes(u));
  const spike = kind === "reroll" ? rollLevel : kind === "standard" ? 7 : 8;
  const compTraits = new Set((c.traits || []).map(t => t.replace(/^\d+\s+/, "")));
  const bridgeFor = (level, board, removed) => {
    const costs = (D19 && D19.championCosts) || {};
    const traits = (D19 && D19.championTraits) || {};
    const boardTraits = new Set(board.flatMap(u => traits[u] || []));
    let best = null;
    Object.keys(costs).forEach(name => {
      const cost = costs[name];
      if (finalNames.includes(name) || board.includes(name) || removed.has(name) || early.includes(name)) return;
      if (cost > (level <= 5 ? 2 : 3) || unlockLevel(name) > level) return;
      const tr = traits[name] || [];
      const score = 4 * tr.filter(t => compTraits.has(t)).length
        + 3 * tr.filter(t => boardTraits.has(t)).length
        + (cost === 3 && level >= 6 ? 2 : 0);
      if (!best || score > best.score || (score === best.score && (cost > best.cost || (cost === best.cost && name < best.name))))
        best = { name, score, cost };
    });
    return best ? best.name : null;
  };
  const stageTips = levelGuideFor(c).map(s => s.tip || "");
  const timing = { 4: "Stage 2-1", 5: "Stage 2-5", 6: "Stage 3-2", 7: "Stage 3-5", 8: "Stage 4-1 → 4-2", 9: "Stage 5-1", 10: "Late game" };
  const steps = [];
  let board = [];
  const removedTemps = new Set();
  for (let level = 4; level <= 10; level++) {
    const prev = [...board];
    if (level === 4) {
      board = early.filter(u => unlockLevel(u) <= 4).slice(0, 4);
      final.filter(h => earliest(h) <= 4 && !board.includes(h.unit)).sort(candOrder(4))
        .forEach(h => { if (board.length < 4) board.push(h.unit); });
      while (board.length < 4) {
        const b = bridgeFor(4, board, removedTemps);
        if (!b) break;
        board.push(b); temps.push(b);
      }
    } else {
      const target = Math.min(level, finalNames.length + ups.length, 10);
      let cand = final.filter(h => !board.includes(h.unit) && earliest(h) <= level).sort(candOrder(level)).map(h => h.unit);
      cand = cand.filter(u => { if (board.length < target) { board.push(u); return false; } return true; });
      if (finalNames.every(u => board.includes(u)))
        ups.forEach(u => { if (board.length < target && !board.includes(u) && unlockLevel(u) <= level) board.push(u); });
      temps.forEach(u => {
        if (board.length < target && !board.includes(u) && !removedTemps.has(u) && unlockLevel(u) <= level) board.push(u);
      });
      while (board.length < target) {
        const b = bridgeFor(level, board, removedTemps);
        if (!b) break;
        board.push(b); temps.push(b);
      }
      if (level >= spike) {
        cand.forEach(u => {
          const onBoardTemps = board.filter(x => temps.includes(x))
            .sort((a, b) => ((a === holder ? 1 : 0) - (b === holder ? 1 : 0)) || (temps.indexOf(b) - temps.indexOf(a)));
          if (!onBoardTemps.length) return;
          board = board.filter(x => x !== onBoardTemps[0]);
          removedTemps.add(onBoardTemps[0]);
          board.push(u);
        });
        if (finalNames.every(u => board.includes(u)))
          ups.forEach(u => { if (board.length < target && !board.includes(u) && unlockLevel(u) <= level) board.push(u); });
      }
    }
    const keep = board.filter(u => prev.includes(u));
    const add = board.filter(u => !prev.includes(u));
    const remove = prev.filter(u => !board.includes(u));
    const isFinal = finalNames.every(u => board.includes(u));
    let tip = "";
    if (level === 4) tip = stageTips[0] || "";
    else if (kind === "reroll" && level === rollLevel) tip = stageTips[1] || "";
    else if (kind !== "reroll" && level === 6) tip = stageTips[1] || "";
    else if (kind !== "reroll" && level === 8) tip = stageTips[2] || "";
    if (isFinal && (level >= 9 || !ups.length || ups.every(u => board.includes(u)))) tip = stageTips[3] || tip;
    if (!tip) {
      if (kind === "reroll" && level < rollLevel) tip = `Level to ${level} and keep collecting your reroll targets — do not roll yet, build towards 50 gold.`;
      else if (kind === "reroll" && level > rollLevel) tip = `Only level to ${level} once your three-stars are done (or one copy away) — add ${add.join(", ") || "the next unit"} and keep the core fielded.`;
      else if (remove.length) tip = `Swap out ${remove.join(", ")} for ${add.join(", ")} and move any items across.`;
      else if (add.length) tip = `Level to ${level} and add ${add.join(", ")} — keep everything else fielded.`;
      else tip = `Level to ${level}, keep the board as it is and bench pairs for the next swap.`;
    }
    const phase = level <= 5 ? "Early" : kind === "reroll" && level === rollLevel ? "Reroll — stay and roll"
      : kind === "reroll" && level > rollLevel ? "After three-stars"
      : level === 8 && kind !== "reroll" ? "Roll-down" : isFinal ? "Cap board" : "Mid game";
    steps.push({ level, label: `Level ${level} • ${phase}`, timing: timing[level] || "", board: [...board], keep, add, remove, tip });
    if (isFinal && (!ups.length || ups.every(u => board.includes(u)) || level >= 9)) break;
  }
  return steps;
}
function renderCompDetail(id) {
  const c = compById(id);
  if (!c) { renderComps(); return; }
  const favd = isFav("comps", c.id);
  const lvlUnit = (u, cls, sign) => `<span class="lvl-unit ${cls}">${faceHtml(champIcon19(u), u, COST[(D19.championCosts && D19.championCosts[u]) || 3] || "c1")}<span class="lvl-sign">${sign}</span><span class="lvl-name">${esc(u)}</span></span>`;
  const lvlRow = (label, units, cls, sign) => `<div class="lvl-row"><span class="lvl-row-label ${cls}">${label}</span><span class="lvl-units">${units.length ? units.map(u => lvlUnit(u, cls, sign)).join("") : `<span class="muted small">—</span>`}</span></div>`;
  const progression = levelProgressionFor(c);
  const stageHtml = progression.map(s => `
    <div class="stage">
      <div class="stage-head"><b>${esc(s.label)}</b><span class="muted small">${esc(s.timing || "")} · Board ${s.board.length}/${s.level}</span></div>
      ${lvlRow("Board", s.board, "board", "")}
      ${lvlRow("Keep", s.keep, "keep", "✓")}
      ${lvlRow("Add", s.add, "add", "+")}
      ${lvlRow("Remove", s.remove, "remove", "−")}
      ${s.tip ? `<p class="kv" style="margin-top:6px">${esc(s.tip)}</p>` : ""}
    </div>`).join("");
  const carries = (c.hex || []).filter(h => h.carry);
  /* Declutter (22 Dec 2026, Jordon): big text sits behind
     collapsed-by-default expand tabs — the page shows faces, items,
     stats and the unlock path; long explanations open on tap only. */
  const hexWhy = hexWhyHtml(c, hexMirroredFor(c));
  const condLogic = conditionalLogicHtml(c);
  /* Cockpit zones (22 Dec 2026 overhaul). Every section the old long
     page had lives in exactly one zone:
       Board = hex board + side variants + why-here + comp variants
       Items = items-by-role + carry rows + units & items + augments + carousel
       Plan  = game plan + stage-by-stage boards + opener + level-up units
               + conditional logic + pivot options
       More  = honest numbers + trust/contested lines + patch chips +
               overlay + share card + save actions */
  /* Desktop-collapsed sections (24 Dec 2026, Jordon): on PC the
     long sections under the hex board sit behind the standard
     toggle headers and start collapsed; phones keep the plain
     rendering they have always had inside the zone tabs. */
  const openerBody = `
        <p class="muted small" style="margin-bottom:6px">Early holders only — these are swapped out for the final board above, they are not part of the finished army.</p>
        <div class="roster">${(c.early || []).filter(u => unlockLevel(u.unit) <= 5).map(u => faceHtml(champIcon19(u.unit), u.unit, COST[(D19.championCosts && D19.championCosts[u.unit]) || 3] || "c1", u.items)).join("") || `<span class="muted">—</span>`}</div>
        ${(c.early || []).some(u => (u.items || []).length) ? `<p class="muted small" style="margin-top:6px">${(c.early || []).filter(u => (u.items || []).length).map(u => esc(u.unit) + ": " + esc(u.items.join(", "))).join(" · ")}</p>` : ""}`;
  const openerHtml = detailSectionHtml("Opener — temporary units", "early holders", openerBody, `<h2>Opener — temporary units</h2>${openerBody}`);
  const levelUpsBody = c.levelUps && c.levelUps.length ? `<div class="roster">${c.levelUps.map(u => faceHtml(champIcon19(u), u, COST[(D19.championCosts && D19.championCosts[u]) || 3] || "c1")).join("")}</div>` : "";
  const levelUpsHtml = c.levelUps && c.levelUps.length ? detailSectionHtml("Level-up units", c.levelUps.length + " units", levelUpsBody, `<h2>Level-up units</h2>${levelUpsBody}`) : "";
  const patchChips = patchChangeChipsHtml(c);
  const patchHtml = patchChips ? detailSectionHtml("Patch changes", "", `<p style="margin-bottom:10px">${patchChips}</p>`, `<h2>Patch changes</h2><p style="margin-bottom:10px">${patchChips}</p>`) : "";
  const shareInner = `
          <p class="meta" style="margin-bottom:10px">Copy the Team Planner code to paste in TFT, share the board as an image, or copy a ready-made Discord post with the code and link. Codes carry champions only — no items, stars or positions.</p>
          ${copyCodeBtnHtml(c)}
          <button class="btn teal-o block" data-sharelink="${esc(c.id)}" style="margin-bottom:8px">🔗 Copy share link</button>
          <button class="btn teal-o block" data-shareimage="${esc(c.id)}" style="margin-bottom:8px">🖼️ Share board image</button>
          <button class="btn ghost block" data-discordcopy="${esc(c.id)}">💬 Copy for Discord</button>
          <p class="muted small" style="margin-top:8px; overflow-wrap:anywhere">https://js-tft.co.uk/#/comp/${esc(c.id)}</p>`;
  const shareHtml = detailSectionHtml("Share this comp", "code, image & Discord post", `<div class="card share-card">${shareInner}\n        </div>`, `<div class="card share-card">\n          <h3 style="margin-bottom:6px">Share this comp</h3>${shareInner}\n        </div>`);
  const stageBoards = stageBoardsFor(c);
  const curStage = compStageView.id === c.id ? compStageView.stage : "final";
  const stageInfo = stageBoards[curStage] || stageBoards.final;
  const stageLabel = curStage === "early" ? "Early" : curStage === "mid" ? "Mid" : "Final";
  const boardZone = `
        <h2>Hex board — frontline top, backline bottom${curStage === "final" && hexMirroredFor(c) ? " (mirrored)" : ""}</h2>
        <div class="chips hex-view-chips" role="group" aria-label="Board stage">
          ${[["early", "Early"], ["mid", "Mid"], ["final", "Final"]].map(([s, l]) => `<button type="button" class="chip${curStage === s ? " on" : ""}" data-stageview="${esc(c.id)}|${s}" aria-pressed="${curStage === s}">${l}</button>`).join("")}
        </div>
        ${curStage === "final" ? `
        <div class="chips hex-view-chips" role="group" aria-label="Board side variants">
          ${[["normal", "Standard"], ["mirror", "Mirror board"], ["carry-left", "Carry left"], ["carry-right", "Carry right"]].map(([m, l]) => `<button type="button" class="chip${(compHexView.id === c.id ? compHexView.mode : "normal") === m ? " on" : ""}" data-hexview="${esc(c.id)}|${m}" aria-pressed="${(compHexView.id === c.id ? compHexView.mode : "normal") === m}">${l}</button>`).join("")}
        </div>
        <p class="muted small">Mirror / carry-side variants swap left and right only — same units, same rows. Use the side that puts your carry away from the enemy carry. <span class="pill">Calculated</span></p>` : `
        <p class="muted small">${stageLabel} board — this comp's ${stageLabel === "Early" ? "opener" : "mid-game stage"} from its own level guide, positioned by the same smart placement as the final board. Switch to Final for the side variants. <span class="pill">Calculated</span></p>`}
        ${hexBoardHtml({ hex: stageInfo.board }, curStage === "final" ? hexMirroredFor(c) : false)}
        ${stageGuideHtml(stageInfo, stageLabel)}
        ${hexWhy ? collapsibleHtml("Why here? — positioning", "plain-English reasons", hexWhy) : ""}
        ${compVariantsHtml(c)}`;
  const itemsZone = `
        ${itemsByRoleHtml(c) ? detailSectionHtml("Items by role — carry, tank & holders", "grouped by who holds them", itemsByRoleHtml(c, true), itemsByRoleHtml(c)) : ""}
        ${carries.length ? detailSectionHtml("Carry", carries.length + (carries.length === 1 ? " carry" : " carries"), carries.map(h => unitRowHtml(h, c)).join(""), `<h2>Carry</h2>${carries.map(h => unitRowHtml(h, c)).join("")}`) : ""}
        ${collapsibleHtml("Units & items", (c.hex || []).length + " units", (c.hex || []).map(h => unitRowHtml(h, c)).join(""))}
        ${(c.augments || []).length ? collapsibleHtml("Augments", c.augments.length + " augments", `<p class="muted small" style="margin-bottom:8px">Listed augments for this comp. No augment win-rates are shown — that data does not exist in the feed.</p><div class="tag-row">${c.augments.map(n => `<button type="button" class="item-chip" data-pop="aug:${esc(n)}">${augThumbHtml(n)}${esc(n)}</button>`).join("")}</div>`) : ""}
        ${(c.carousel || []).length ? collapsibleHtml("Carousel priority", c.carousel.length + " items", `<div class="tag-row">${c.carousel.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>`) : ""}`;
  const planZone = `
        ${compExplainerHtml(c)}
        ${compDifficultyDetailHtml(c)}
        ${collapsibleHtml("Game plan", "how this comp plays", gamePlanHtml(c, progression))}
        ${collapsibleHtml("Stage-by-stage boards", progression.length + " stages", `<p class="muted small">The board to aim for at each level — keep, add and remove from the level before. Built from this comp's own opener, final board and level-up units. <span class="pill">Calculated</span></p>${stageHtml || `<p class="muted">No level guide for this comp yet.</p>`}`)}
        ${openerHtml}
        ${levelUpsHtml}
        ${condLogic ? collapsibleHtml("If you get it", "emblem, artifact, opener & augment calls", condLogic) : ""}
        ${pivotOptions(c)}`;
  const moreZone = `
        ${detailSectionHtml("Honest numbers", "", honestNumbersHtml(c, true), honestNumbersHtml(c))}
        <p class="muted small trust-line" style="margin-bottom:6px">${esc(compTrustText(c))}. ${hasRealStats(c) ? "Trend is avg-place change vs about a day ago (lower avg place is better)." : "Stats will appear here once ranked games back this comp."} The data does not carry a rank band, so none is shown.</p>
        <p class="muted small" style="margin-bottom:10px">Contested: <b>${esc(contestedBand(c))}</b>${hasRealStats(c) ? " (from pick rate " + esc(String(c.pickRate)) + "%)" : ""} · Difficulty: <b>${esc(c.difficulty || "Not stated")}</b></p>
        ${patchHtml}
        <p class="comp-actions"><button class="btn ${favd ? "gold" : "ghost"}" data-fav="comps:${esc(c.id)}">${favd ? "★ Saved" : "☆ Save comp"}</button> <button class="btn ghost" data-compare="${esc(c.id)}">⚖️ ${compareIds.includes(c.id) ? "In compare" : "Compare"}</button> <button class="btn ghost" data-copylink="${esc(c.id)}">🔗 Copy link</button></p>
        ${shareHtml}
        <div style="margin-top:14px">${favStarBtn("comps", c.id, "Save comp")}</div>
        <p class="muted small" style="margin-top:12px">Set ${LIVE_SET_NUM} · ${esc(c.env === "pbe" ? "PBE" : "LIVE")}<br>Made By JS96 + MK</p>`;
  $("#view").innerHTML = `
  <section class="comp-cockpit">
    <p class="comp-actions"><a href="#/comps">← All comps</a> ${skinsToggleHtml()}</p>
    <div class="cockpit-head">
      <span class="tierbox ${esc(c.tier || "C")}">${esc(c.tier === "X" ? "X" : c.tier || "?")}</span>
      <div class="cockpit-title">
        <h1>${esc(c.title)}</h1>
        <p class="sub">${esc(c.metaTitle || "")}</p>
        <div class="tag-row">${tierPill(c.tier)}<span class="pill ${c.env === "pbe" ? "teal" : "gold"}">${esc(c.env === "pbe" ? "PBE · " + pbePatchLabel() : "LIVE · " + livePatchLabel())}</span><span class="pill">${esc(c.playstyle || "")}</span>${c.difficulty ? `<span class="pill">${esc(c.difficulty)}</span>` : ""}</div>
        <div class="tag-row">${(c.traits || []).map(t => {
          const name = t.replace(/^\d+\s+/, "");
          const count = (t.match(/^\d+\s+/) || [""])[0];
          return `<button type="button" class="item-chip" data-pop="trait:${esc(name)}">${thumbHtml(traitIcon19(name), traitDisplayName(name))}${esc(count + traitDisplayName(name))}</button>`;
        }).join("") || `<span class="muted">—</span>`}</div>
      </div>
    </div>
    ${hasRealStats(c) ? compDetailStatsHtml(c)
      : `<div class="notice">Stats forming — no ranked games back this guide yet, so no average, top-4, win or pick rate is shown.</div>`}
    <div class="left-rail">${unlockPathHtml(c)}${carouselDerivedHtml(c)}</div>
    ${compCodePanelHtml(c)}
    <div class="zones" role="tablist" aria-label="Comp sections">
      ${[["board", "Board"], ["items", "Items"], ["plan", "Plan"], ["more", "More"]].map(([z, l]) => `<button type="button" role="tab" class="zone-tab${z === "board" ? " on" : ""}" data-zone="${z}" aria-selected="${z === "board"}">${l}</button>`).join("")}
    </div>
    <div class="cockpit">
      <div class="zone-panel zone-board on" data-zone-panel="board">${boardZone}</div>
      <div class="zone-panel zone-items" data-zone-panel="items">${itemsZone}</div>
      <div class="zone-panel zone-plan" data-zone-panel="plan">${planZone}</div>
      <div class="zone-panel zone-more" data-zone-panel="more">${moreZone}</div>
    </div>
  </section>`;
  const skinToggle = $("#view [data-skins-toggle]");
  if (skinToggle) skinToggle.addEventListener("click", () => { setShowSkins(!showSkins); renderCompDetail(id); });
  $$("#view [data-zone]").forEach(b => b.addEventListener("click", () => {
    $$("#view [data-zone]").forEach(x => { x.classList.toggle("on", x === b); x.setAttribute("aria-selected", String(x === b)); });
    $$("#view [data-zone-panel]").forEach(p => p.classList.toggle("on", p.dataset.zonePanel === b.dataset.zone));
  }));
  /* Collapsed by default at every width (22 Dec 2026, Jordon):
     big text opens only when the reader taps its expand tab. */
}
/* ---------- patch-notes alerts (device-only, no account/push server) ----------
   Published patch keys are remembered in localStorage. First visit seeds
   the current notes silently; a later newly-published LIVE or PBE patch
   (detected on load and by the 20s live-sync poll) shows a banner + a dot
   on the Patches nav item until viewed/dismissed. If the visitor opts in
   on the Patches page and grants browser notification permission, the
   same detection also shows a browser notification while the site/PWA is
   open. There is no push server and no subscription is stored anywhere. */
const PATCH_SEEN_KEY = "tfh-patch-notes-seen-v1";
const PATCH_NOTIFIED_KEY = "tfh-patch-notes-notified-v1";
function publishedPatchKeys() {
  return Object.keys((PATCH_NOTES && PATCH_NOTES.patches) || {})
    .filter(k => PATCH_NOTES.patches[k] && PATCH_NOTES.patches[k].status === "published")
    .sort();
}
function patchKeyLabel(k) {
  return (/ -pbe$/i.test(k) || /-pbe$/i.test(k) ? "PBE " : "LIVE ") + k.replace(/-pbe$/i, "");
}
function readPatchKeySet(key) {
  try { const v = JSON.parse(localStorage.getItem(key) || "null"); return Array.isArray(v) ? new Set(v) : null; }
  catch (e) { return null; }
}
function writePatchKeySet(key, set) {
  try { localStorage.setItem(key, JSON.stringify([...set].slice(-50))); } catch (e) {}
}
function markPatchNotesSeen() {
  const seen = readPatchKeySet(PATCH_SEEN_KEY) || new Set();
  publishedPatchKeys().forEach(k => seen.add(k));
  writePatchKeySet(PATCH_SEEN_KEY, seen);
  const b = document.getElementById("patchBanner"); if (b) b.remove();
  document.querySelectorAll(".nav-badge").forEach(el => el.remove());
}
function showBrowserPatchNotification(keys) {
  if (!("Notification" in window) || Notification.permission !== "granted") return;
  const notified = readPatchKeySet(PATCH_NOTIFIED_KEY) || new Set();
  const fresh = keys.filter(k => !notified.has(k));
  if (!fresh.length) return;
  fresh.forEach(k => notified.add(k));
  writePatchKeySet(PATCH_NOTIFIED_KEY, notified);
  const title = "New TFT patch notes: " + fresh.map(patchKeyLabel).join(", ");
  const opts = { body: "Official patch notes are published — open Patches to read them.", tag: "tfh-patch-" + fresh.join("-"), icon: "icon-192.png" };
  try {
    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.getRegistration().then(reg => {
        if (reg && reg.showNotification) reg.showNotification(title, opts);
        else new Notification(title, opts);
      }).catch(() => { try { new Notification(title, opts); } catch (e) {} });
    } else new Notification(title, opts);
  } catch (e) {}
}
function checkPatchAlerts() {
  const published = publishedPatchKeys();
  if (!published.length) return;
  const seen = readPatchKeySet(PATCH_SEEN_KEY);
  if (!seen) { writePatchKeySet(PATCH_SEEN_KEY, new Set(published)); return; }
  const unseen = published.filter(k => !seen.has(k));
  if (!unseen.length) return;
  showBrowserPatchNotification(unseen);
  const nav = document.querySelector('[data-nav="patches"]');
  if (nav && !nav.querySelector(".nav-badge")) {
    const dot = document.createElement("span");
    dot.className = "nav-badge"; dot.setAttribute("aria-label", "New patch notes");
    nav.appendChild(dot);
  }
  if (document.getElementById("patchBanner")) return;
  const d = document.createElement("div");
  d.id = "patchBanner"; d.className = "catalog-banner"; d.setAttribute("role", "status");
  d.innerHTML = `New TFT patch notes published: <b>${esc(unseen.map(patchKeyLabel).join(", "))}</b> ` +
    `<button id="patchBannerView" type="button">View</button><button id="patchBannerDismiss" type="button">Dismiss</button>`;
  document.body.appendChild(d);
  d.querySelector("#patchBannerView").addEventListener("click", () => { markPatchNotesSeen(); location.hash = "#/patches"; });
  d.querySelector("#patchBannerDismiss").addEventListener("click", markPatchNotesSeen);
}
function patchNotifyButtonHtml() {
  if (!("Notification" in window)) return "";
  if (Notification.permission === "granted")
    return `<p class="muted small">Browser patch notifications are on for this device (they show while the site or installed app is open; there is no account or push server).</p>`;
  if (Notification.permission === "denied")
    return `<p class="muted small">Browser patch notifications are blocked in this browser's site settings. The in-site banner and Patches dot still appear here.</p>`;
  return `<p class="muted small">Get a browser notification on this device when new patch notes publish (while the site or installed app is open). <button class="btn gold" data-patch-notify type="button">Notify me</button></p>`;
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
  /* Link out instead of reproducing the full official notes text:
     the notes are Riot's copyrighted writing, so this site shows the
     title/date and sends readers to the original. */
  return `<p class="muted small">${esc(p.title || ("TFT patch " + label))}${p.published ? " · published " + esc(p.published) : ""} — <a href="${esc(url)}" target="_blank" rel="noopener">read the full notes on Riot's site</a>.</p>`;
}
function renderPatches() {
  const isPbe = env === "pbe";
  const pbeKey = String(PBE_PATCH || (NEXT_PATCH_KEY + "-pbe")).toLowerCase();
  const champCount = d19Champs().length;
  /* LIVE shows only live patches, PBE only PBE patches: a "-pbe" key
     must never render under LIVE (and vice versa). */
  const extraPublished = Object.keys((PATCH_NOTES && PATCH_NOTES.patches) || {})
    .filter(k => k !== LIVE_PATCH && k !== NEXT_PATCH_KEY && k !== pbeKey &&
      PATCH_NOTES.patches[k] && PATCH_NOTES.patches[k].status === "published" &&
      (/-pbe$/i.test(k) === isPbe))
    .sort().reverse();
  const liveCards = isPbe ? "" : `
      <div class="card gold-border">
        <div class="tag-row"><span class="pill gold">LIVE · ${esc(livePatchLabel())}</span>${LIVE_LAUNCH ? `<span class="pill">Published ${esc(LIVE_LAUNCH)}</span>` : ""}</div>
        <p class="meta" style="margin-top:8px">${esc(LIVE_SET_LABEL)} is live — ${champCount} champions in the current set catalog. Older sets are automatically removed.</p>
        ${patchNotesHtml(LIVE_PATCH, LIVE_PATCH, riotPatchUrlFor(LIVE_PATCH))}
      </div>
      <div class="card teal-border">
        <div class="tag-row"><span class="pill teal">NEXT · ${esc(NEXT_PATCH_KEY || "to be confirmed")}</span><span class="pill">Upcoming ${esc(NEXT_PATCH_LABEL)}</span></div>
        <p class="meta" style="margin-top:8px">Next scheduled live balance patch for ${esc(LIVE_SET_LABEL)}. Full notes appear here automatically once Riot publishes them.</p>
        ${patchNotesHtml(NEXT_PATCH_KEY, NEXT_PATCH_KEY, riotPatchUrlFor(NEXT_PATCH_KEY))}
      </div>`;
  const pbeCards = !isPbe ? "" : `
      <div class="card gold-border">
        <div class="tag-row"><span class="pill teal">PBE · ${esc(pbePatchLabel().replace(/-PBE$/i, ""))}</span><span class="pill">Upcoming ${esc(NEXT_PATCH_LABEL)}</span></div>
        <p class="meta" style="margin-top:8px">Preview patch on the Public Beta Environment for ${esc(LIVE_SET_LABEL)}.</p>
        <p class="meta">PBE comps: <a href="#/comps">Meta comps — PBE</a> (${(COMPS && COMPS.pbe || []).length} comps with PBE stats).</p>
        ${patchNotesHtml(pbeKey, PBE_PATCH, riotPatchUrlFor(pbeKey))}
      </div>`;
  $("#view").innerHTML = `
  <section>
    <h1>Patches — ${isPbe ? "PBE" : "LIVE"}</h1>
    <p class="sub">Live and upcoming patch status for ${esc(LIVE_SET_LABEL)} — official notes linked, updated automatically</p>
    ${envMirrorLineHtml()}
    <div class="meta-grid">${liveCards}${pbeCards}
      ${extraPublished.map(k => `<div class="card">
        <div class="tag-row"><span class="pill">${isPbe ? "PBE" : "LIVE"} · ${esc(k.replace(/-pbe$/i, ""))}</span><span class="pill">Set ${LIVE_SET_NUM}</span></div>
        ${patchNotesHtml(k, k.replace(/-pbe$/i, ""), riotPatchUrlFor(k))}
      </div>`).join("")}
    </div>
    <div class="notice">Patch notes are checked every few minutes and this page updates itself. A banner and a dot on Patches appear here when new notes publish; the Android app also sends a phone notification.${patchNotifyButtonHtml()}</div>
    ${favouritePatchDiffHtml()}
    <h2 class="teal">What changed — buffs &amp; nerfs with before → after</h2>
    ${patchDiffHtml()}
    <h2 class="teal">What moved — trend over the last day</h2>
    ${moversHtml()}
    <h2 class="teal">PBE vs LIVE — same comp, both environments</h2>
    ${pbeLiveDiffHtml()}
    <p class="muted small">New patches and sets appear here automatically once Riot publishes them — old sets and retired comps are removed automatically.</p>
  </section>`;
  markPatchNotesSeen();
}

/* ---------- DISCORD ----------
   No contact page, form or message intake: the site collects no
   personal data. DISCORD_INVITE_URL is set by Jordon; while empty
   no link (and no placeholder) is shown. When set it appears on
   the About page/footer as a plain outbound link. */
const DISCORD_INVITE_URL = "https://discord.gg/umsXNkMbSe";
function discordLinkHtml() {
  if (!DISCORD_INVITE_URL) return "";
  return ` · <a href="${esc(DISCORD_INVITE_URL)}" target="_blank" rel="noopener noreferrer">Discord</a>`;
}

/* ---------- MY FORGE (hub destination, 22 Dec 2026 overhaul) ----------
   One destination for the player's own stuff: Saved (favourites),
   Builder, Unlocks and Patch as hub entries opening the existing
   views, with the guides / calculators / about content reachable from
   the same hub. Favourites and the Riot ID stay on this device only. */
function renderForge() {
  const unlockN = ((GUIDES && GUIDES.unlocks) || []).length;
  const savedN = (favs.comps || []).length;
  const entry = (href, icon, title, sub) => `<a class="rb-row rb-link-row" href="${href}"><span class="rb-row-main"><b>${icon}&ensp;${esc(title)}</b><span class="rb-row-sub">${esc(sub)}</span></span></a>`;
  $("#view").innerHTML = `
  <section class="forge-home">
    <h1>My Forge</h1>
    <p class="sub">Your stuff, on this device only — saved comps, the builder, every unlock quest and the patch notes. No accounts: favourites and your Riot ID never leave this device.</p>
    ${homeForgeHtml(true)}
    <div class="rb-sec-head teal">IN MY FORGE</div>
    <div class="rb-rows">
      ${entry("#/favs", "★", "Saved", savedN ? savedN + " saved comp" + (savedN === 1 ? "" : "s") + ", plus saved champions, items and augments" : "Favourites — comps, champions, items and augments, saved on this device only")}
      ${entry("#/builder", "🧩", "Builder", "Build a board, copy a Team Planner code")}
      ${entry("#/unlocks", "🔓", "Unlocks", unlockN ? unlockN + " locked champions — every exact quest and level gate" : "Every locked champion's exact quest")}
      ${entry("#/patches", "▤", "Patch", "Patch notes, the LIVE / PBE diff and what changed")}
    </div>
    <div id="myRiotBox" style="margin-top:12px"></div>
    <div class="rb-sec-head teal">BROWSE, GUIDES & TOOLS</div>
    <div class="rb-rows">
      ${entry("#/champs", "♛", "Champions", "Every Set " + LIVE_SET_NUM + " champion, with tiers")}
      ${entry("#/items", "⚔", "Items & augments", "Items, augments and traits in one place")}
      ${entry("#/tierlist", "≣", "Tier list", "Champion tiers from the comp data")}
      ${entry("#/browse", "▦", "Browse all", "Champions, items, augments, guides and tools")}
      ${entry("#/guides", "📖", "Guides", "Beginner path, positioning, levelling and econ")}
      ${entry("#/tools", "🧮", "Calculators & tools", "Roll odds, shop pool and augment calculators")}
      ${entry("#/daily", "🎲", "Daily game", "Six guesses, local streak — nothing uploaded")}
      ${entry("#/tierbuilder", "🏗", "Tier-list builder", "Build and share your own tier list")}
      ${entry("#/early", "🌅", "Early boards", "Openers and the first boards to aim for")}
      ${entry("#/about", "ℹ", "About & Discord", "What this is, the principles and the legal notice")}
      ${entry("#/support", "♥", "Support the Forge", "Supporter jar, the sponsor slot and the paid API tier — all optional")}
    </div>
    <div class="rb-sec-head teal">COMPARE, REVIEW & DISPLAY</div>
    <div class="rb-rows">
      ${entry("#/compare", "⚖️", "Compare comps", compareIds.length ? compareIds.length + " comp" + (compareIds.length === 1 ? "" : "s") + " picked — open the side-by-side" : "Side-by-side lines, picked with the ⚖️ button on deck cards")}
      ${entry("#/review", "📝", "Post-game review", "30-second manual checklist, scored against the plan")}
      ${entry("#/wrapped", "🎁", "Your Forge Wrapped", "Your set so far, built from this device only")}
      <button type="button" class="rb-row rb-link-row" id="bigTextToggle" aria-pressed="${bigText}"><span class="rb-row-main"><b>🔠&ensp;Large text</b><span class="rb-row-sub">${bigText ? "On — everything is scaled up. Tap to turn off." : "Off — tap to scale the whole app up. Same content, easier reading."}</span></span></button>
    </div>
  </section>`;
  renderMyRiotId(false);
  const bt = $("#bigTextToggle");
  if (bt) bt.addEventListener("click", () => { setBigText(!bigText); renderForge(); });
}
/* ---------- Competitor-improvement pass (22 Dec 2026) ----------------
   Compare (#8), post-game self-review (#11), Your Forge Wrapped (#20),
   large-text toggle (#23) and comp copy-link (#16). All state is
   device-local (localStorage), exactly like favourites — nothing is
   uploaded, no accounts, no analytics. Every number shown is the comp
   data's own, with its match-sample label. Nothing here reads the game
   screen or the player's live game (Riot third-party policy: overlays
   and tools may only use static data available before the game, and
   must offer choices rather than dictate decisions). */

/* ----- Compare up to 3 comps side by side (#8) ----- */
let compareIds = [];
try { const v = JSON.parse(localStorage.getItem("tfh-compare-v1") || "[]"); if (Array.isArray(v)) compareIds = v.filter(x => typeof x === "string").slice(0, 3); } catch (e) {}
function compareSave() { try { localStorage.setItem("tfh-compare-v1", JSON.stringify(compareIds)); } catch (e) {} }
function toggleCompare(id) {
  if (compareIds.includes(id)) compareIds = compareIds.filter(x => x !== id);
  else {
    if (compareIds.length >= 3) { toast("Compare holds 3 comps — take one out first."); return; }
    compareIds.push(id);
  }
  compareSave();
}
function compareBarHtml() {
  if (!compareIds.length) return "";
  const names = compareIds.map(id => (compById(id) || {}).title || id);
  return `<div class="notice compare-bar">⚖️ Comparing: <b>${esc(names.join(" · "))}</b> — <a href="#/compare">open the comparison</a> · <button type="button" class="linklike" data-compareclear>clear</button></div>`;
}
document.addEventListener("click", e => {
  if (!e.target || !e.target.closest) return;
  const t = e.target.closest("[data-compare]");
  if (t) {
    e.preventDefault();
    toggleCompare(t.dataset.compare);
    const slot = document.querySelector("#compareBarSlot");
    if (slot) slot.innerHTML = compareBarHtml();
    if (document.querySelector("#compList")) renderCompList();
    else if ((location.hash || "").startsWith("#/comp/")) route();
    return;
  }
  if (e.target.closest("[data-compareclear]")) { compareIds = []; compareSave(); route(); return; }
  const cl = e.target.closest("[data-copylink]");
  if (cl) copyTextWithToast("https://js-tft.co.uk/#/comp/" + encodeURIComponent(cl.dataset.copylink), "Link copied — it opens this comp in any browser, no install, no account.");
});
function renderCompare() {
  const comps = compareIds.map(id => compById(id)).filter(Boolean);
  const view = $("#view");
  if (comps.length < 2) {
    view.innerHTML = `<section>
    <p><a href="#/comps">← Comps</a></p>
    <h1>Compare comps</h1>
    <p class="sub">Pick 2 or 3 comps from the deck (the ⚖️ button on a card) and they are laid side by side — board, carry and tank lines, stats with their samples, unlocks. A pre-game decision surface: several lines, your call.</p>
    ${comps.length ? `<p class="meta">So far: <b>${esc(comps[0].title)}</b> — add ${2 - comps.length} more from <a href="#/comps">the deck</a>.</p>` : `<p class="meta">Nothing picked yet — open <a href="#/comps">the deck</a> and tap ⚖️ on two or three comps.</p>`}
  </section>`;
    return;
  }
  const row = (label, fn) => `<div class="compare-row"><div class="compare-label">${esc(label)}</div>${comps.map(c => `<div class="compare-cell">${fn(c)}</div>`).join("")}</div>`;
  view.innerHTML = `<section>
    <p><a href="#/comps">← Comps</a></p>
    <h1>Compare — ${comps.map(c => esc(c.title)).join(" vs ")}</h1>
    <p class="sub">Side by side from the same data as the deck. Stats keep their match-sample labels — a bigger sample beats a prettier number.</p>
    <div class="compare-wrap">
      ${row("Comp", c => `<b><a href="#/comp/${encodeURIComponent(c.id)}">${esc(c.title)}</a></b> ${tierPill(c.tier)}<br><span class="muted small">${esc(compPatchLabel(c))} · ${esc(c.playstyle || "")}</span>`)}
      ${row("Numbers", c => hasRealStats(c) ? `avg ${esc(String(c.avgPlacement))} · top 4 ${esc(String(c.top4Rate))}% · win ${esc(String(c.winRate))}% · pick ${esc(String(c.pickRate))}%<br><span class="muted small">${esc(fmtNum(c.games))} games (${esc(sampleBand(c))}) · trend ${esc(trendText(c))}</span>` : "stats forming — no games behind this guide yet")}
      ${row("Carry", c => { const r = itemRolesFor(c).carry[0]; return r ? `${esc(r.unit)} — ${esc((r.items || []).join(" / "))}` : "no item holder listed"; })}
      ${row("Tank", c => { const r = itemRolesFor(c).tank[0]; return r ? `${esc(r.unit)} — ${esc((r.items || []).join(" / "))}` : "no tank holder listed"; })}
      ${row("Traits", c => (c.traits || []).map(t => esc(t)).join(" · "))}
      ${row("Board", c => compRosterHtml(c))}
      ${row("Unlocks", c => { const names = [...new Set([...(c.hex || []).map(h => h.unit), ...(c.coreUnits || [])])]; const locked = names.map(n => unlockFor(n)).filter(Boolean); return locked.length ? locked.map(u => "🔓 " + esc(u.name)).join(" · ") : "none — every unit buys from the shop"; })}
      ${row("First step", c => { const lg = levelGuideFor(c) || []; const first = lg[0]; return first ? `<b>${esc(first.label)}</b> — ${esc((first.tip || "").slice(0, 160))}…` : "no level guide in the data"; })}
      ${row("Actions", c => `<a class="btn teal-o" href="#/comp/${encodeURIComponent(c.id)}">Open comp</a> ${copyCodeBtnHtml(c, "")}`)}
    </div>
    <p style="margin-top:12px"><button type="button" class="btn ghost" data-compareclear>Clear comparison</button></p>
  </section>`;
}

/* ----- Champion comparison (#/champcompare) -----
   Side-by-side composition of the existing champion detail data only:
   cost, traits, ability name and text, and the catalogue's suggested
   items for each champion (de-duplicated, in catalogue order). The
   comp tier shown is the same derived tier as the Champions page
   (highest tier of the comps the champion appears in) — no new data,
   no invented stats. #/compare stays the comp comparison. */
let champCompareNames = [];
try { const v = JSON.parse(localStorage.getItem("tfh-champcompare-v1") || "[]"); if (Array.isArray(v)) champCompareNames = v.filter(x => typeof x === "string").slice(0, 3); } catch (e) {}
function champCompareSave() { try { localStorage.setItem("tfh-champcompare-v1", JSON.stringify(champCompareNames)); } catch (e) {} }
function renderChampCompare() {
  const view = $("#view");
  const all = d19Champs().slice().sort((a, b) => a.name.localeCompare(b.name));
  const picked = champCompareNames.map(n => champDetails19(n)).filter(Boolean);
  const tmap = champTierMap19();
  const slot = i => `<select class="dd-select" data-champcompare="${i}" aria-label="Champion ${i + 1} to compare"><option value="">— pick a champion —</option>${all.map(c => `<option value="${esc(c.name)}"${picked[i] && picked[i].name === c.name ? " selected" : ""}>${esc(c.name)} (${c.cost} cost)</option>`).join("")}</select>`;
  const row = (label, fn) => `<div class="compare-row"><div class="compare-label">${esc(label)}</div>${picked.map(c => `<div class="compare-cell">${fn(c)}</div>`).join("")}</div>`;
  view.innerHTML = `<section>
    <p><a href="#/champs">← Champions</a> · <a href="#/compare">Compare comps instead</a></p>
    <h1>Compare champions</h1>
    <p class="sub">Pick 2 or 3 champions and see them side by side — cost, traits, ability and the catalogue's suggested items, from the same detail data as the champion sheets.</p>
    <div class="comp-controls">${slot(0)}${slot(1)}${slot(2)}</div>
    ${picked.length < 2 ? `<p class="meta">Pick ${2 - picked.length} more champion${picked.length === 1 ? "" : "s"} above to lay them side by side.</p>` : `
    <div class="compare-wrap">
      ${row("Champion", c => `${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")} <b>${esc(c.name)}</b>`)}
      ${row("Cost", c => `${c.cost} cost`)}
      ${row("Traits", c => (c.traits || []).map(t => esc(traitDisplayName(t))).join(" · ") || "—")}
      ${row("Comp tier", c => { const t = champTier19(c.name, tmap); return t ? tierText(t) + " — highest tier of the listed comps this champion appears in" : "not in a listed comp on this environment"; })}
      ${row("Ability", c => `<b>${esc(c.abilityName || "")}</b><br><span class="small">${esc(c.abilityDescription || "No ability text in the data.")}</span>`)}
      ${row("Suggested items", c => { const items = [...new Set(knownItems19(c.items || []))]; return items.length ? items.map(n => `<button type="button" class="item-chip" data-pop="item:${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join(" ") : "No suggested items in the catalogue."; })}
      ${row("Listed comps", c => { const inComps = compsForEnv().filter(x => (x.coreUnits || []).includes(c.name) || (x.hex || []).some(h => h.unit === c.name)); return inComps.length ? inComps.slice(0, 3).map(x => `<a href="#/comp/${encodeURIComponent(x.id)}">${esc(x.title)}</a>`).join(" · ") + (inComps.length > 3 ? ` · +${inComps.length - 3} more` : "") : "no listed comp on this environment"; })}
    </div>`}
  </section>`;
  $$("[data-champcompare]", view).forEach(sel => sel.addEventListener("change", e => {
    const i = Number(e.target.dataset.champcompare);
    const name = e.target.value;
    const next = champCompareNames.slice();
    while (next.length < 3) next.push("");
    if (name && next.some((n, j) => j !== i && n === name)) { toast(name + " is already in the comparison."); renderChampCompare(); return; }
    next[i] = name;
    champCompareNames = next.filter(Boolean);
    champCompareSave();
    renderChampCompare();
  }));
}

/* ----- Post-game self-review checklist (#11) -----
   The manual version of a coach report: match data would need the Riot
   key, so the player scores the game they just played against the plan.
   Saved on this device only. */
const REVIEW_KEY = "tfh-review-v1";
const REVIEW_ITEMS = [
  ["econ", "Economy: I stayed above 50 gold except when stabilising on purpose"],
  ["levels", "Levels: my level-ups matched the comp's level-guide timings"],
  ["carry", "Carry items: I finished the carry's items before spreading items around"],
  ["tank", "Tank items: slammed on the frontline holder, never left on the bench"],
  ["scout", "Awareness: I checked who else was on my line before committing"],
  ["position", "Positioning: my carry was placed away from the biggest threat"]
];
function reviewLoad() { try { const v = JSON.parse(localStorage.getItem(REVIEW_KEY) || "{}"); return v && typeof v === "object" ? v : {}; } catch (e) { return {}; } }
function renderReview() {
  const history = (reviewLoad().history || []);
  const comps = compsForEnv();
  $("#view").innerHTML = `<section>
    <p><a href="#/forge">← My Forge</a></p>
    <h1>Post-game review — 30 seconds, honestly</h1>
    <p class="sub">The manual coach. Match data would need the Riot API key, so nothing is read from your games — you score the game you just played against the plan, on this device only. The pattern across games is the coaching.</p>
    <div class="card">
      <label>Comp you played (optional)
        <select class="sel" id="reviewComp"><option value="">— no specific comp —</option>${comps.map(c => `<option value="${esc(c.id)}">${esc(c.title)} (${esc(tierText(c.tier))})</option>`).join("")}</select>
      </label>
      <div id="reviewPlan" class="meta" style="margin:8px 0"></div>
      ${REVIEW_ITEMS.map(([id, label]) => `<label class="review-item"><input type="checkbox" data-review="${id}"> <span>${esc(label)}</span></label>`).join("")}
      <button type="button" class="btn gold block" id="reviewSave" style="margin-top:12px">Save this review</button>
      <div id="reviewResult" style="margin-top:10px"></div>
    </div>
    ${history.length ? `<h2 class="teal">Your last reviews</h2><div class="rb-rows">${history.slice(0, 8).map(h => `<div class="rb-row"><span class="rb-row-main"><b>${esc(h.date)} — ${esc(h.comp || "no comp picked")}</b><span class="rb-row-sub">${h.score} of ${h.total} · missed: ${esc((h.missed || []).join("; ") || "nothing — clean game")}</span></span></div>`).join("")}</div>` : `<p class="muted small">No reviews saved yet — they stack up here, on this device only.</p>`}
  </section>`;
  const sel = $("#reviewComp");
  const plan = $("#reviewPlan");
  const paintPlan = () => {
    const c = sel.value ? compById(sel.value) : null;
    if (!c) { plan.innerHTML = ""; return; }
    const lg = levelGuideFor(c) || [];
    const last = lg[lg.length - 1];
    plan.innerHTML = `The plan for <b>${esc(c.title)}</b>: ${last ? esc(last.label) + " — " + esc((last.tip || "").slice(0, 200)) : "open the comp for its level guide."} <a href="#/comp/${encodeURIComponent(c.id)}">Open comp</a>`;
  };
  sel.addEventListener("change", paintPlan);
  $("#reviewSave").addEventListener("click", () => {
    const boxes = $$("[data-review]");
    const missed = boxes.filter(b => !b.checked).map(b => (REVIEW_ITEMS.find(([id]) => id === b.dataset.review) || [])[1] || b.dataset.review);
    const score = boxes.filter(b => b.checked).length;
    const c = sel.value ? compById(sel.value) : null;
    const st = reviewLoad();
    st.history = [{ date: new Date().toLocaleDateString("en-GB"), comp: c ? c.title : "", score, total: boxes.length, missed }, ...(st.history || [])].slice(0, 20);
    try { localStorage.setItem(REVIEW_KEY, JSON.stringify(st)); } catch (e) {}
    $("#reviewResult").innerHTML = `<div class="notice">${score} of ${boxes.length}.${missed.length ? " First thing to work on: " + esc(missed[0]) : " Clean game — every box ticked."} Saved on this device — see it in the list next visit.</div>`;
  });
}

/* ----- Your Forge Wrapped (#20) -----
   A per-set summary built only from what is already saved on this
   device (favourites, builder teams, daily-game state). Nothing is
   tracked or uploaded to build it. */
function renderWrapped() {
  const compFavs = (favs.comps || []).map(id => compById(id)).filter(Boolean);
  const tierCount = {};
  compFavs.forEach(c => { tierCount[c.tier] = (tierCount[c.tier] || 0) + 1; });
  const traitCount = {};
  compFavs.forEach(c => (c.traits || []).forEach(t => { const n = t.replace(/^\d+\s+/, ""); traitCount[n] = (traitCount[n] || 0) + 1; }));
  const topTraits = Object.entries(traitCount).sort((a, b) => b[1] - a[1]).slice(0, 5);
  const teams = builderSavedTeams();
  const dailyBits = [];
  try {
    const ds = JSON.parse(localStorage.getItem(DAILY_KEY) || "{}");
    Object.entries(ds || {}).forEach(([mode, v]) => { if (v && typeof v === "object" && v.streak) dailyBits.push(mode + " streak " + v.streak); });
  } catch (e) {}
  const unlockN = ((GUIDES && GUIDES.unlocks) || []).length;
  const tierSummary = ["S", "A", "B", "C", "X"].filter(t => tierCount[t]).map(t => tierCount[t] + " " + (t === "X" ? "unrated" : t + "-tier")).join(" · ");
  const shareText = `My Tactician's Forge Wrapped — Set ${LIVE_SET_NUM} so far: ${compFavs.length} saved comps${tierSummary ? " (" + tierSummary + ")" : ""}${topTraits.length ? ", top traits " + topTraits.map(([n]) => n).join(", ") : ""}, ${teams.length} saved builder teams${dailyBits.length ? ", daily game " + dailyBits.join(", ") : ""}. Built from my device only — no account. https://js-tft.co.uk/#/wrapped`;
  $("#view").innerHTML = `<section>
    <p><a href="#/forge">← My Forge</a></p>
    <h1>Your Forge Wrapped — Set ${LIVE_SET_NUM} so far</h1>
    <p class="sub">Built only from what is saved on this device — favourites, builder teams and the daily game. Nothing is uploaded to make this; clear your saved data and it starts again.</p>
    ${statStrip([["SAVED COMPS", String(compFavs.length), ""], ["SAVED TEAMS", String(teams.length), ""], ["FAV CHAMPIONS", String((favs.champs || []).length), ""], ["UNLOCK QUESTS TRACKED", String(unlockN), ""]])}
    ${compFavs.length ? `<div class="card"><h3>Your saved deck</h3>
      ${tierSummary ? `<p class="kv">Tiers: ${esc(tierSummary)}</p>` : ""}
      ${topTraits.length ? `<p class="kv">Traits you lean on: ${topTraits.map(([n, k]) => esc(n) + " (" + k + " comp" + (k === 1 ? "" : "s") + ")").join(" · ")}</p>` : ""}
      <div class="rb-rows">${compFavs.slice(0, 10).map(c => `<a class="rb-row rb-link-row" href="#/comp/${encodeURIComponent(c.id)}"><span class="rb-row-main"><b>${esc(c.title)}</b><span class="rb-row-sub">${esc(tierText(c.tier))} · ${esc(c.playstyle || "")}${hasRealStats(c) ? " · avg " + esc(String(c.avgPlacement)) + " · " + esc(fmtNum(c.games)) + " games (" + esc(sampleBand(c)) + ")" : " · stats forming"}</span></span></a>`).join("")}</div>
    </div>` : `<div class="empty">No saved comps yet — star a comp and your Wrapped starts filling in.</div>`}
    ${dailyBits.length ? `<p class="meta">Daily game: ${esc(dailyBits.join(" · "))}</p>` : ""}
    <p><button type="button" class="btn gold" id="wrappedCopy">⧉ Copy my Wrapped</button></p>
    <p class="muted small">Share it anywhere — it is a summary of your saves, not a ranking and not a stat about your games (match data would need the Riot key).</p>
  </section>`;
  const btn = $("#wrappedCopy");
  if (btn) btn.addEventListener("click", () => copyTextWithToast(shareText, "Wrapped copied — paste it anywhere."));
}

/* ----- Large text (#23) -----
   The CSS is px-based, so the toggle scales the whole app via zoom on
   the root element. Tier and trend meanings are never colour-only
   anywhere in the app (tier letters, ▲/▼ + words, labelled chips) —
   this toggle is the remaining piece: raw readability. */
let bigText = false;
try { bigText = localStorage.getItem("tfh-bigtext-v1") === "1"; } catch (e) {}
function applyBigText() { document.documentElement.classList.toggle("bigtext", bigText); }
function setBigText(on) { bigText = !!on; try { localStorage.setItem("tfh-bigtext-v1", bigText ? "1" : "0"); } catch (e) {} applyBigText(); }
applyBigText();

/* ----- Loaded Dice pool (#21) -----
   Every champion sharing at least one trait with the target, from the
   catalogue, grouped by cost with the shop pool size for that cost
   (the same published pool figures the roll calculator uses). */
function diceResultHtml(name) {
  const target = champDetails19(name);
  if (!target) return `<p class="muted small">Pick a champion above.</p>`;
  const traits = target.traits || [];
  const pool = d19Champs().filter(c => c.name !== target.name && (c.traits || []).some(t => traits.includes(t)));
  if (!pool.length) return `<p class="muted small">No other champion in the catalogue shares a trait with ${esc(target.name)}.</p>`;
  const byCost = [1, 2, 3, 4, 5].map(cost => ({ cost, units: pool.filter(c => c.cost === cost) })).filter(g => g.units.length);
  const poolSizes = (GUIDES && GUIDES.shopOdds && GUIDES.shopOdds.poolSizes) || {};
  return `<p class="kv"><b>${esc(target.name)}</b> — traits: ${traits.map(t => esc(traitDisplayName(t))).join(" · ")}. The dice can offer <b>${pool.length} different champions</b>:</p>
  ${byCost.map(g => `<p class="kv"><span class="pill cost-${g.cost}">${g.cost} cost</span> pool of ${esc(String(poolSizes[String(g.cost)] || "?"))} copies each — ${g.units.map(u => esc(u.name)).join(", ")}</p>`).join("")}
  <p class="muted small">Every unit listed shares at least one trait with ${esc(target.name)}. Pool sizes are the game's published per-cost champion pools (same figures as the roll calculator). Which units you are offered is chance — this table is the pool, not a prediction.</p>`;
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
    <h1>My favourites</h1>
    <p class="sub">Favourites — comps, champions, items and augments — are saved on this device only. There are no user accounts, so they do not follow you to another device or browser.</p>
    ${empty ? `<div class="empty">Nothing saved yet.<br><span class="small">Tap ☆ on any champion, item, augment or comp to save it here.</span></div>` : `
    ${compFavs.length ? `<h2>Comps</h2>${compFavs.map(c => `<a class="row comp-row" href="#/comp/${encodeURIComponent(c.id)}" aria-label="Open ${esc(c.title)}"><span class="body"><b>${esc(c.title)} <span class="chev">›</span></b><span>${esc(tierText(c.tier))} · ${esc(c.playstyle || "")} · ${esc(compTrustText(c))}${hasRealStats(c) ? " · avg " + esc(String(c.avgPlacement)) : ""}</span>${compRosterHtml(c)}</span></a>`).join("")}` : ""}
    ${champ19Favs.length ? `<h2>Set ${LIVE_SET_NUM} champions</h2><div class="grid">${champ19Favs.map(c => `<button type="button" class="unit ${COST[c.cost] || "c1"}" data-pop="champ:${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name)}<span class="nm">${esc(c.name)}</span></button>`).join("")}</div>` : ""}
    ${item19Favs.length ? `<h2>Set ${LIVE_SET_NUM} items</h2>${item19Favs.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>Set ${LIVE_SET_NUM}</span></span></button>`).join("")}` : ""}
    ${aug19Favs.length ? `<h2>Set ${LIVE_SET_NUM} augments</h2>${aug19Favs.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>Set ${LIVE_SET_NUM}</span></span></button>`).join("")}` : ""}`}
    ${favouritePatchDiffHtml()}
    ${exportImportHtml()}
    <div class="card">
      <h3>Data on this device</h3>
      <p class="meta">Favourites, saved player searches, your saved Riot ID, team-builder boards and finder choices are stored in this browser only.</p>
      <div class="btn-row"><button class="btn ghost" id="clearDeviceData">Clear data on this device</button></div>
    </div>
  </section>`;
  wireExportImport();
  $("#clearDeviceData").addEventListener("click", () => {
    if (!window.confirm("Clear Tactician's Forge data stored on this device? Favourites, saved searches and your saved Riot ID on this device will be removed.")) return;
    clearLocalData();
    toast("Data on this device cleared.");
    route();
  });
}
/* ---------- SUPPORT, SPONSOR & PAID API (29 Dec 2026) ---------------
   The three monetisation routes chosen on 22 Dec 2026, built
   account-free, as flagged missing from live on 29 Dec 2026 (flag #60):
   a Stripe supporter jar, one small sponsor slot, and a paid tier of
   the data API. None of them adds accounts, a contact form, analytics
   or tracking:
   - Payments happen on Stripe's own hosted pages (outbound links,
     exactly like the Discord link): this site never sees a card
     number, never learns who paid, and keeps no payment record.
   - The sponsor slot is a single static, clearly labelled card
     rendered from the config below — a plain outbound link with
     rel="sponsored", no scripts, no pixels, no cookies.
   - Paid API keys are random tokens checked server-side by
     server/paid_api.py (hashes only — see server/MONETISATION.md).
   ACTIVATION: create Stripe Payment Links in the Stripe dashboard and
   paste the URLs into MONETISATION below. An empty URL hides its
   button; a null sponsor renders nothing. Nothing shows half-set-up. */
const MONETISATION = {
  /* Supporter jar: one Stripe Payment Link per amount (a link can also
     let the payer choose the amount). Empty string = button hidden. */
  supporterLinks: [
    { label: "£3", url: "" },
    { label: "£5", url: "" },
    { label: "£10", url: "" },
    { label: "Choose your amount", url: "" },
  ],
  /* Paid API tier: one Stripe Payment Link for the API plan. The key
     itself is issued by hand after payment (see renderSupport). */
  apiPlanLink: "",
  /* Sponsor slot: null = no sponsor booked, the slot renders nothing.
     { name, url, blurb, until: "YYYY-MM-DD" } — one sponsor at a time;
     after `until` the slot hides itself. Always labelled "Sponsor". */
  sponsor: null,
};
function sponsorActive() {
  const s = MONETISATION.sponsor;
  if (!s || !s.name || !s.url) return null;
  if (s.until && new Date().toISOString().slice(0, 10) > s.until) return null;
  return s;
}
function sponsorSlotHtml() {
  const s = sponsorActive();
  if (!s) return "";
  return `<div class="card sponsor-slot">
    <span class="sponsor-label">Sponsor</span>
    <p class="kv"><a href="${esc(s.url)}" target="_blank" rel="sponsored noopener noreferrer"><b>${esc(s.name)}</b></a>${s.blurb ? " — " + esc(s.blurb) : ""}</p>
  </div>`;
}
function supporterJarHtml() {
  const links = (MONETISATION.supporterLinks || []).filter(l => l && l.url);
  if (!links.length) {
    return `<div class="card"><h3>Supporter jar</h3>
      <p class="kv">The jar is being set up — the payment links are not live yet, so there is nothing to tap. Everything on the site stays free either way.</p></div>`;
  }
  return `<div class="card"><h3>Supporter jar</h3>
    <p class="kv">Tactician's Forge is free and stays free. If it has won you games, you can chip in toward the server it runs on. Payments are taken by Stripe on Stripe's own page — this site never sees your card details and keeps no record of who paid.</p>
    <div class="btn-row">${links.map(l => `<a class="btn gold" href="${esc(l.url)}" target="_blank" rel="noopener noreferrer">${esc(l.label)}</a>`).join("")}</div>
  </div>`;
}
function renderSupport() {
  const apiLink = MONETISATION.apiPlanLink;
  $("#view").innerHTML = `
  <section class="support-page">
    <h1>Support the Forge</h1>
    <p class="sub">Tactician's Forge is free, with no accounts and no ad networks. It runs on a paid server, and these are the only ways money comes in — all of them optional, none of them a paywall.</p>
    ${supporterJarHtml()}
    <h2 class="teal">Sponsor slot</h2>
    ${sponsorSlotHtml() || `<div class="card"><p class="kv">One small sponsor card can appear on the Tonight page and here. It is always labelled “Sponsor”, it is a plain link with no tracking, and there is only ever one at a time. No sponsor is booked right now.</p></div>`}
    <div class="card"><p class="kv">Want the slot for your TFT-friendly product or stream? Sponsorship is arranged on the Discord — this site has no contact form and takes in no messages.</p>
    ${DISCORD_INVITE_URL ? `<div class="btn-row"><a class="btn discord-cta" href="${esc(DISCORD_INVITE_URL)}" target="_blank" rel="noopener noreferrer">Join the Discord</a></div>` : ""}</div>
    <h2 class="teal">Paid API tier</h2>
    <div class="card">
      <p class="kv">The public data API stays free for personal and community use. The paid tier is for heavier or commercial use: the same data through keyed endpoints (<code>/api/v1/…</code>) with a monthly request allowance and no fair-use guessing. Full details are on the <a href="api.html">API page</a>.</p>
      <p class="kv">How a key works: pay for the plan on Stripe, then message on the Discord with your Stripe payment reference. Your key — a random token, shown once — is issued by hand and checked by our server as a hash; we store the hash, the plan and a monthly request count, never your card details. There is still no account: the key is the whole credential, so keep it like a password.</p>
      ${apiLink ? `<div class="btn-row"><a class="btn gold" href="${esc(apiLink)}" target="_blank" rel="noopener noreferrer">Get the paid API plan</a></div>` : `<p class="kv">The paid tier is being set up — the plan link is not live yet.</p>`}
    </div>
    <div class="footer">© 2026 Tactician's Forge. All rights reserved. · <a href="#/privacy">Privacy</a> · <a href="#/terms">Terms</a>${discordLinkHtml()}</div>
  </section>`;
}

function renderAbout() {
  const feature = (title, text) => `<div class="card about-feature"><h3>${title}</h3><p class="meta">${text}</p></div>`;
  $("#view").innerHTML = `
  <section class="about-page">
    <div class="card about-hero">
      <img class="about-logo" src="icon-192.png" alt="Tactician's Forge logo" width="96" height="96" loading="lazy" decoding="async">
      <div class="about-hero-text">
        <h1>About Tactician's Forge</h1>
        <p class="about-tagline">An unofficial companion for Teamfight Tactics — meta comps, team builder, comp finder and a full champion, item, augment and trait reference, on web and Android.</p>
        <div class="about-chips">
          <span class="pill gold">Web v2</span>
          <span class="pill">Set ${LIVE_SET_NUM} LIVE · patch ${esc(livePatchLabel())}</span>
          <span class="pill">PBE · patch ${esc(pbePatchLabel())}</span>
          <span class="pill">No accounts · No ad networks · No tracking</span>
        </div>
        ${DISCORD_INVITE_URL ? `<div class="btn-row about-actions"><a class="btn discord-cta" href="${esc(DISCORD_INVITE_URL)}" target="_blank" rel="noopener noreferrer">Join the Discord</a><a class="btn ghost" href="#/comps">Browse comps</a></div>
        <p class="meta">Questions, feedback, bug reports and live updates happen on Discord, a separate service handled under Discord's own terms and privacy policy — not by this site.</p>` : ""}
      </div>
    </div>

    <div class="card"><div class="btn-row"><button class="btn ghost" data-check-comp-update type="button">Check for comp updates</button> <button class="btn ghost" data-check-app-update type="button"${window.TacticiansForgeApp && window.TacticiansForgeApp.checkForUpdates ? "" : " hidden"}>Check for app updates</button></div></div>

    <h2 class="teal">What you can do here</h2>
    <div class="about-grid">
      ${feature("Meta comps", "LIVE and PBE compositions with tiers, hex boards, early and final boards, level guides, augments, carousel picks and tips.")}
      ${feature("Team builder", "Build a board from the full roster, star units, equip items and watch traits and breakpoints update live. Save, share and use Team Planner codes.")}
      ${feature("Comp finder", "Enter the units, items, augments and traits you have and get ranked comps that fit, with the reasons shown.")}
      ${feature("Full reference", "Searchable champions, items, augments and traits with detail sheets, filters and trait tiers — plus guides, calculators and augment odds.")}
      ${feature("Patch notes", "Current and upcoming patch cards linking to the official notes, updated as new patches and sets arrive.")}
      ${feature("Favourites, on your device", "Star comps, champions, items and augments. Everything you save stays in your browser or on your device — there are no accounts.")}
    </div>

    <h2 class="teal">Private by design</h2>
    <div class="card">
      <p class="kv">No accounts, no contact form, no ads, no analytics and no tracking cookies. Favourites, saved boards and settings are stored on your device only. The site is a PWA: install it from your browser (Add to Home screen / Install) and the current patch keeps working offline. <button class="btn gold" data-install-app type="button">Install the app</button></p>
      <p class="kv" style="margin-top:10px">Read-only reference companion: zero memory reading, zero game hooks, zero screen scraping, zero input automation.</p>
    </div>

    <h2 class="teal">Support the Forge</h2>
    <div class="card">
      <p class="kv">The site is free and stays free. It is funded, if at all, by an optional supporter jar, one small labelled sponsor slot and a paid tier of the data API — no ad networks, no analytics, no paywall. <a href="#/support">See how it works</a></p>
    </div>
    ${sponsorSlotHtml()}

    <h2 class="teal">Copyright and unofficial status</h2>
    <div class="card">
      <p class="kv"><b>© 2026 Tactician's Forge. All rights reserved.</b> The Tactician's Forge name, logo, original text, design and code may not be copied, redistributed or reused without written permission.</p>
      <p class="kv" style="margin-top:10px">Tactician's Forge isn't endorsed by Riot Games and doesn't reflect the views or opinions of Riot Games or anyone officially involved in producing or managing Riot Games properties. Riot Games, and all associated properties are trademarks or registered trademarks of Riot Games, Inc. Tactician's Forge was created under Riot Games' "Legal Jibber Jabber" policy using assets owned by Riot Games. Riot Games does not endorse or sponsor this project. Teamfight Tactics artwork, names and other Riot material belong to Riot Games, Inc.</p>
    </div>
    <div class="footer">© 2026 Tactician's Forge. All rights reserved. · Web v2 · Set ${LIVE_SET_NUM} live (patch ${esc(livePatchLabel())}) · <a href="#/privacy">Privacy</a> · <a href="#/terms">Terms</a>${discordLinkHtml()}</div>
  </section>`;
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
function renderBeginner(root) {
  renderTextGuide(root, "beginner", "Beginner guide — Set 19: Prismatic Tour", "Set 19 · New to TFT? Start here.");
  const view = root || $("#view");
  const sec = view.querySelector("section");
  if (sec) sec.insertAdjacentHTML("beforeend", first10Html());
}
function renderPositioning(root) {
  renderTextGuide(root, "positioning", "Positioning guide", "Set 19 · Where to stand your units — and why.");
  const view = root || $("#view");
  const sec = view.querySelector("section");
  if (sec) sec.insertAdjacentHTML("beforeend", positioningTrainerHtml());
}
/* The Guides hub. "pane" cards open inside the Browse right pane; the
   "href" cards (patches) are normal pages. (The old player-lookup card
   was removed 27 Dec 2026, audit #89: lookup is off, and the saved
   Riot ID now lives as a card on My Forge.) */
const GUIDE_HUB_CARDS = [
  { id: "beginner", icon: "🔰", title: "Beginner guide", desc: "New to TFT? How a game works, plus your first-10-games path with a local tick-off list.", pane: true, route: "#/beginner" },
  { id: "econ", icon: "💰", title: "Econ & streaks", desc: "Interest breakpoints, streak gold, base income, and carousel priority — the economy rules in one place.", pane: true, route: "#/econ" },
  { id: "leveling", icon: "📈", title: "Levelling guide", desc: "Fast 8, Fast 9, Standard and reroll — when to level, what each level costs, and the shop odds at every level.", pane: true, route: "#/leveling" },
  { id: "positioning", icon: "🧭", title: "Positioning guide", desc: "Frontline and backline, protecting the carry, plus a tap-the-better-spot trainer and scouting checklist.", pane: true, route: "#/positioning" },
  { id: "unlocks", icon: "🔓", title: "Unlocks guide", desc: "Every unlockable champion — the exact unlock condition and level requirement for each.", pane: true, route: "#/unlocks" },
  { id: "quests", icon: "✦", title: "Prismatic Quests", desc: "The five traits whose Prismatic breakpoint only opens through a Prismatic quest augment.", pane: true, route: "#/quests" },
  { id: "collab", icon: "🎵", title: "Collab explainer", desc: "The trait that lands on a different set of champions every game — what it does and how it ties to Sona.", pane: true, route: "#/collab" },
  { id: "builder", icon: "🧩", title: "Team builder", desc: "Place champions on the hex board, set stars and items, watch trait breakpoints update live, then save, share or copy a Team Planner code.", pane: false, href: "#/builder" },
  { id: "finder", icon: "🎯", title: "Comp finder", desc: "What do I play? Tick your units, components, items and augments — lines ranked by plain overlap, with contested warnings.", pane: false, href: "#/finder" },
  { id: "tools", icon: "🎲", title: "Calculators & item builder", desc: "Roll odds for the gold you have, DPS and tankiness from your own numbers, augment odds, what two components build, and what to build with what you have.", pane: true, route: "#/tools" },
  { id: "patches", icon: "🩹", title: "Patch diffs & movers", desc: "What changed in the latest patch with before → after numbers, which comps rose and fell, and LIVE vs PBE.", pane: false, href: "#/patches" },
  { id: "early", icon: "🌱", title: "Early-game boards", desc: "What to play at Stage 2, 3 and 4, taken from each comp's own early board and level guide.", pane: false, href: "#/early" },
  { id: "daily", icon: "🗓️", title: "Daily game", desc: "Guess today's champion and today's item in six tries. Local streak and share text, no account.", pane: false, href: "#/daily" },
  { id: "tierbuilder", icon: "📋", title: "Tier-list builder", desc: "Build your own S–D list for champions, items or augments and share it as a link or image.", pane: false, href: "#/tierbuilder" },
];
function renderGuides(root) {
  const inPane = !!root;
  const view = root || $("#view");
  view.innerHTML = `
  <section>
    
    <h1>Guides — Set 19: Prismatic Tour</h1>
    <p class="sub">The Set 19 questions players actually search for, answered in one place. No ad networks, no invented numbers.</p>
    <div class="meta-grid">
      ${GUIDE_HUB_CARDS.map(c => c.pane && inPane
        ? `<button type="button" class="card" data-guide="${c.id}"><h3>${c.icon} ${esc(c.title)}</h3><p class="meta">${esc(c.desc)}</p></button>`
        : `<a class="card" href="${esc(c.pane ? c.route : c.href)}"><h3>${c.icon} ${esc(c.title)}</h3><p class="meta">${esc(c.desc)}</p></a>`).join("")}
    </div>
    <div class="notice">Augment guidance: the <a href="#/augtierlist">Forge augment tier list</a> ranks every Set ${LIVE_SET_NUM} augment S/A/B/C with playstyle tags — that is our own editorial judgement, not win-rate stats (no augment win rates exist here and none are invented). Each comp page also lists the augments that fit that comp, and the Augments browser shows every augment's full in-game text.</div>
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
    <details class="guide-rules"><summary>How unlocks work</summary><p class="kv">${esc(g.unlockRules)}</p></details>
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
/* --- DPS / tank / augment-odds calculators (tools page) ---
   The catalogue carries no per-champion combat stats, so base stats are
   visitor inputs with example starting values, labelled as such. What
   the catalogue does carry is item stat lines and the augment list, so
   item bonuses and augment pool sizes are summed/counted from data. */
function calcItemOptionsHtml() {
  const counts = itemCatCounts();
  const groups = ITEM_CATS.filter(([k]) => k !== "all" && (counts[k] || 0) > 0)
    .map(([k, label]) => {
      const items = (D19.items || []).filter(it => itemCategory19(it) === k)
        .sort((a, b) => a.name.localeCompare(b.name));
      return `<optgroup label="${esc(label)}">${items.map(it => `<option value="${esc(it.name)}">${esc(it.name)}</option>`).join("")}</optgroup>`;
    }).join("");
  return `<option value="">No item</option>` + groups;
}
/* Sum catalogue item stat lines. Percent stats (ad/as/cr/da/dr/sv) only
   count values the data writes with a % sign — a flat "ad 40" line is
   not a percentage and is left out rather than guessed at. */
function itemStatSums(names) {
  const s = { ad: 0, as: 0, cr: 0, da: 0, ap: 0, hp: 0, ar: 0, mr: 0, dr: 0 };
  (names || []).forEach(n => {
    const it = (D19.items || []).find(x => x.name === n);
    ((it && it.stats) || []).forEach(st => {
      if (s[st.name] == null) return;
      const raw = String(st.value);
      if (["ad", "as", "cr", "da", "dr"].includes(st.name) && !raw.includes("%")) return;
      const v = parseFloat(raw);
      if (isFinite(v)) s[st.name] += v;
    });
  });
  return s;
}
function augPoolSize(tier) {
  return (D19.augments || []).filter(a => a.tier === tier).length;
}
function augPoolSummaryHtml() {
  const total = (D19.augments || []).length;
  return `${total} augments (${["Silver", "Gold", "Prismatic"].map(t => augPoolSize(t) + " " + t).join(", ")})`;
}
/* P(at least one target in one offer): slots drawn without replacement
   from a pool of N containing K targets — 1 - C(N-K, slots)/C(N, slots),
   computed as a stable product. */
function hyperAtLeastOne(N, K, slots) {
  if (K <= 0 || slots <= 0 || N <= 0) return 0;
  if (K >= N) return 1;
  let miss = 1;
  for (let i = 0; i < slots; i++) {
    if (N - K - i <= 0) return 1;
    miss *= (N - K - i) / (N - i);
  }
  return Math.min(1, Math.max(0, 1 - miss));
}
function calcNum(id, fallback) {
  const el = document.getElementById(id);
  const v = el ? parseFloat(el.value) : NaN;
  return isFinite(v) ? v : fallback;
}
function wireCalculators() {
  const dpsCalc = () => {
    const items = ["dpsItem1", "dpsItem2", "dpsItem3"].map(id => document.getElementById(id).value).filter(Boolean);
    const s = itemStatSums(items);
    const baseAd = Math.max(0, calcNum("dpsAd", 0));
    const adPct = calcNum("dpsAdPct", 0) + s.ad;
    const baseAs = Math.max(0, calcNum("dpsAs", 0));
    const asPct = calcNum("dpsAsPct", 0) + s.as;
    const critRaw = Math.max(0, calcNum("dpsCrit", 0)) + s.cr;
    const crit = Math.min(100, critRaw);
    const critDmg = Math.max(0, calcNum("dpsCritDmg", 100));
    const amp = calcNum("dpsAmp", 0) + s.da;
    const totalAd = baseAd * (1 + adPct / 100);
    const totalAs = baseAs * (1 + asPct / 100);
    const critMult = 1 + (crit / 100) * (critDmg / 100 - 1);
    const dps = totalAd * totalAs * critMult * (1 + amp / 100);
    $("#dpsResult").innerHTML = `
      ${statStrip([["DPS", dps.toFixed(1), "gold"], ["TOTAL AD", totalAd.toFixed(1), ""], ["ATTACKS / SEC", totalAs.toFixed(2), ""], ["CRIT", crit.toFixed(0) + "%", ""]])}
      <p class="muted small">Item stat lines counted: +${s.ad}% AD, +${s.as}% attack speed, +${s.cr}% crit chance, +${s.da}% damage amp${items.length ? " (" + esc(items.join(", ")) + ")" : " (no items picked)"}.${critRaw > 100 ? " Crit chance over 100% is capped at 100% here." : ""} Auto-attack DPS only — abilities and item passives are not included.</p>`;
  };
  const tankCalc = () => {
    const items = ["tankItem1", "tankItem2", "tankItem3"].map(id => document.getElementById(id).value).filter(Boolean);
    const s = itemStatSums(items);
    const hp = Math.max(0, calcNum("tankHp", 0)) + s.hp;
    const ar = calcNum("tankAr", 0) + s.ar;
    const mr = calcNum("tankMr", 0) + s.mr;
    const dur = Math.min(99, Math.max(0, calcNum("tankDur", 0) + s.dr));
    const div = Math.max(1, calcNum("tankDiv", 100));
    const durMult = 1 / (1 - dur / 100);
    const ehpPhys = hp * (1 + ar / div) * durMult;
    const ehpMagic = hp * (1 + mr / div) * durMult;
    const mit = r => (r / (r + div) * 100).toFixed(1) + "%";
    $("#tankResult").innerHTML = `
      ${statStrip([["EHP vs PHYSICAL", fmtNum(Math.round(ehpPhys)), "gold"], ["EHP vs MAGIC", fmtNum(Math.round(ehpMagic)), ""], ["HEALTH", fmtNum(Math.round(hp)), ""], ["ARMOUR / MR", Math.round(ar) + " / " + Math.round(mr), ""]])}
      <p class="muted small">Mitigation at divisor ${div}: ${mit(ar)} physical, ${mit(mr)} magic.${dur ? " Durability " + dur.toFixed(0) + "% applied on top." : ""} Item stat lines counted: +${s.hp} health, +${s.ar} armour, +${s.mr} magic resist${s.dr ? ", +" + s.dr + "% durability" : ""}${items.length ? " (" + esc(items.join(", ")) + ")" : " (no items picked)"}.</p>`;
  };
  const augCalc = () => {
    const tier = document.getElementById("augOddsTier").value;
    const pool = augPoolSize(tier);
    const out = Math.max(0, Math.floor(calcNum("augOddsOut", 0)));
    const N = Math.max(0, pool - out);
    const K = Math.max(0, Math.min(N, Math.floor(calcNum("augOddsTargets", 0))));
    const slots = Math.max(1, Math.floor(calcNum("augOddsSlots", 3)));
    const refreshes = Math.max(0, Math.floor(calcNum("augOddsRefresh", 0)));
    const offers = 1 + refreshes;
    const pOne = hyperAtLeastOne(N, K, slots);
    const pAll = 1 - Math.pow(1 - pOne, offers);
    $("#augOddsResult").innerHTML = N <= 0 || K <= 0
      ? `<p class="kv">Set at least one target augment in a pool that still has augments left.</p>`
      : `${statStrip([["ONE OFFER", (pOne * 100).toFixed(1) + "%", ""], ["WITH " + refreshes + " REFRESH" + (refreshes === 1 ? "" : "ES"), (pAll * 100).toFixed(1) + "%", "gold"], ["POOL", K + " of " + N, ""], ["OFFERS", String(offers), ""]])}
      <p class="muted small">Chance at least one of your ${K} ${esc(tier)} target${K === 1 ? "" : "s"} appears in a ${slots}-choice offer from a pool of ${N}: ${(pOne * 100).toFixed(1)}%. Across ${offers} offer${offers === 1 ? "" : "s"} (the first plus ${refreshes} refresh${refreshes === 1 ? "" : "es"}): ${(pAll * 100).toFixed(1)}%.${pOne > 0 ? " On average you would need about " + (1 / pOne).toFixed(1) + " offers to see one." : ""}</p>`;
  };
  ["dpsAd", "dpsAdPct", "dpsAs", "dpsAsPct", "dpsCrit", "dpsCritDmg", "dpsAmp", "dpsItem1", "dpsItem2", "dpsItem3"]
    .forEach(id => { const el = document.getElementById(id); if (el) el.addEventListener("input", dpsCalc); });
  ["tankHp", "tankAr", "tankMr", "tankDur", "tankDiv", "tankItem1", "tankItem2", "tankItem3"]
    .forEach(id => { const el = document.getElementById(id); if (el) el.addEventListener("input", tankCalc); });
  ["augOddsTier", "augOddsTargets", "augOddsSlots", "augOddsRefresh", "augOddsOut"]
    .forEach(id => { const el = document.getElementById(id); if (el) el.addEventListener("input", augCalc); });
  dpsCalc();
  tankCalc();
  augCalc();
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
    <h1>Tools — calculators &amp; item builder</h1>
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
      <h3>🧰 Component slam helper — what do I build with what I have?</h3>
      <p class="meta">Set how many of each component you hold. Items you can slam now come first, ranked by how many of your favourite comps play them, then by how many listed comps play them. “Flexible slam” = played in 5+ listed comps, safe to build early; “comp-specific” = played in one listed comp, hold the components unless you are on that line. Counts are boards, not performance stats.</p>
      <div class="tag-row" id="haveChips">${comps.map(n => { const count = toolsUI.have.filter(x => x === n).length; return `<span class="item-chip${count ? " have-on" : ""}">${thumbHtml(itemIcon19(n), n)}${esc(n)} <button type="button" class="slam-step" data-have-minus="${esc(n)}" aria-label="One fewer ${esc(n)}">−</button><b>${count}</b><button type="button" class="slam-step" data-have-plus="${esc(n)}" aria-label="One more ${esc(n)}">+</button></span>`; }).join("")}</div>
      <div id="haveResult" style="margin-top:12px"></div>
    </div>
    <div class="card">
      <h3>⚔️ DPS calculator — your numbers, item stats from the catalogue</h3>
      <p class="meta">The catalogue carries no champion combat stats (no attack damage, attack speed, health, armour or magic resist per champion), so every base number below is yours to set — the starting values are examples only, not a champion's stats. Item stat lines are summed from the catalogue; item passives and actives are not included.</p>
      <div class="tool-grid">
        <label>Base attack damage
          <input class="search" id="dpsAd" type="number" min="0" step="any" value="60" style="margin-bottom:0">
        </label>
        <label>Bonus attack damage %
          <input class="search" id="dpsAdPct" type="number" step="any" value="0" style="margin-bottom:0">
        </label>
        <label>Base attack speed (attacks per second)
          <input class="search" id="dpsAs" type="number" min="0" step="any" value="0.8" style="margin-bottom:0">
        </label>
        <label>Bonus attack speed %
          <input class="search" id="dpsAsPct" type="number" step="any" value="0" style="margin-bottom:0">
        </label>
        <label>Critical strike chance %
          <input class="search" id="dpsCrit" type="number" min="0" step="any" value="25" style="margin-bottom:0">
        </label>
        <label>Critical strike damage % (a crit deals this % of a normal hit)
          <input class="search" id="dpsCritDmg" type="number" min="0" step="any" value="140" style="margin-bottom:0">
        </label>
        <label>Damage amp %
          <input class="search" id="dpsAmp" type="number" step="any" value="0" style="margin-bottom:0">
        </label>
        <label>Item 1
          <select class="sel" id="dpsItem1">${calcItemOptionsHtml()}</select>
        </label>
        <label>Item 2
          <select class="sel" id="dpsItem2">${calcItemOptionsHtml()}</select>
        </label>
        <label>Item 3
          <select class="sel" id="dpsItem3">${calcItemOptionsHtml()}</select>
        </label>
      </div>
      <div id="dpsResult" style="margin-top:12px"></div>
      <p class="muted small" style="margin-top:8px">Assumptions, all adjustable above: total AD = base AD × (1 + bonus AD%); total attack speed = base × (1 + bonus AS%); crits average out to 1 + crit chance × (crit damage − 100%); damage amp multiplies the result. Ability damage, on-hit effects and item passives are not included. Only % attack-damage stat lines from items are counted.</p>
    </div>
    <div class="card">
      <h3>🛡️ Tank calculator — effective health</h3>
      <p class="meta">How much raw physical or magic damage a unit soaks before dying, from your health, armour and magic resist numbers. Item health, armour and magic resist are summed from the catalogue stat lines; shields, healing and item passives are not included.</p>
      <div class="tool-grid">
        <label>Health
          <input class="search" id="tankHp" type="number" min="0" step="any" value="1000" style="margin-bottom:0">
        </label>
        <label>Armour
          <input class="search" id="tankAr" type="number" step="any" value="50" style="margin-bottom:0">
        </label>
        <label>Magic resist
          <input class="search" id="tankMr" type="number" step="any" value="50" style="margin-bottom:0">
        </label>
        <label>Durability % (damage reduced by this %)
          <input class="search" id="tankDur" type="number" step="any" value="0" style="margin-bottom:0">
        </label>
        <label>Mitigation divisor (assumption: reduction = resist ÷ (resist + divisor))
          <input class="search" id="tankDiv" type="number" min="1" step="any" value="100" style="margin-bottom:0">
        </label>
        <label>Item 1
          <select class="sel" id="tankItem1">${calcItemOptionsHtml()}</select>
        </label>
        <label>Item 2
          <select class="sel" id="tankItem2">${calcItemOptionsHtml()}</select>
        </label>
        <label>Item 3
          <select class="sel" id="tankItem3">${calcItemOptionsHtml()}</select>
        </label>
      </div>
      <div id="tankResult" style="margin-top:12px"></div>
      <p class="muted small" style="margin-top:8px">Effective health = health × (1 + resist ÷ divisor), then divided by (1 − durability%) when durability is set. The divisor is an assumption you can change; true damage ignores armour and magic resist, so effective health against it is just health (before durability).</p>
    </div>
    <div class="card">
      <h3>🎰 Augment odds — hitting an augment you want</h3>
      <p class="meta">Pool sizes come from the catalogue: ${augPoolSummaryHtml()}. Pick a tier, say how many different augments in that tier you would happily take, and get the exact chance at least one of them is offered.</p>
      <div class="tool-grid">
        <label>Augment tier
          <select class="sel" id="augOddsTier">${["Silver", "Gold", "Prismatic"].map(t => `<option value="${t}"${t === "Gold" ? " selected" : ""}>${t} · ${augPoolSize(t)} in the catalogue</option>`).join("")}</select>
        </label>
        <label>Augments you would take (targets in that tier)
          <input class="search" id="augOddsTargets" type="number" min="1" step="1" value="5" style="margin-bottom:0">
        </label>
        <label>Choices per offer (slots)
          <input class="search" id="augOddsSlots" type="number" min="1" step="1" value="3" style="margin-bottom:0">
        </label>
        <label>Refreshes (rerolls of the offer)
          <input class="search" id="augOddsRefresh" type="number" min="0" step="1" value="1" style="margin-bottom:0">
        </label>
        <label>Other augments of this tier already out of the pool
          <input class="search" id="augOddsOut" type="number" min="0" step="1" value="0" style="margin-bottom:0">
        </label>
      </div>
      <div id="augOddsResult" style="margin-top:12px"></div>
      <p class="muted small" style="margin-top:8px">Assumptions, all adjustable above: each offer draws its slots without replacement from that tier's pool (hypergeometric), and each refresh is a fresh independent draw from the same pool — augments you have already seen can come back. If the game removes seen augments from your pool, add them to "already out of the pool" instead. Augments locked behind conditions are counted in the catalogue pool; reduce the targets or raise "already out" if some cannot be offered to you.</p>
    </div>
    <div class="card">
      <h3>🎲 Loaded Dice — what can it give you?</h3>
      <p class="meta">A Loaded Dice is used on a champion and offers units that share a trait with it. This is the full pool it can draw from: every other champion sharing at least one trait with your target, grouped by cost, with that cost's shop pool size. Static catalogue data — known before the game starts, no game state read.</p>
      <div class="tool-grid">
        <label>Use the dice on
          <select class="sel" id="diceChamp">${champs.map(c => `<option value="${esc(c.name)}">${esc(c.name)} (${c.cost}-cost)</option>`).join("")}</select>
        </label>
      </div>
      <div id="diceResult" style="margin-top:12px"></div>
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
      <p class="muted small">Chance of at least one copy in a single 5-slot roll: ${(pOneRoll * 100).toFixed(1)}%. Chance of ${need} more ${need === 1 ? "copy" : "copies"} in ${rolls} rolls (${slots} slots): ${(pHit * 100).toFixed(1)}%. Rerolls cost 2 gold each.${(() => {
        if (pSlot <= 0) return " No copies are left in the pool at these odds, so rolling cannot hit — pivot or level instead.";
        const goldFor = target => { let lo = 0, hi = 400; while (lo < hi) { const mid = (lo + hi) >> 1; if (binomAtLeast(mid * 5, pSlot, need) >= target) hi = mid; else lo = mid + 1; } return lo * 2; };
        return " About " + goldFor(0.5) + " gold of rolls for a 50% chance and " + goldFor(0.8) + " gold for 80% (contested copies out of the pool are already counted above).";
      })()}</p>`}`;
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
    const played = playedInComps();
    const rank = it => [-(played.itemFavCount[it.name] || 0), -(played.itemCompCount[it.name] || 0), it.name];
    const byRank = (a, b) => { const ra = rank(a.it || a), rb = rank(b.it || b); return ra[0] - rb[0] || ra[1] - rb[1] || ra[2].localeCompare(rb[2]); };
    can.sort(byRank); oneAway.sort(byRank);
    const note = it => {
      const fav = played.itemFavCount[it.name] || 0, total = played.itemCompCount[it.name] || 0;
      const flex = total >= 5 ? " · flexible slam" : total === 1 ? " · comp-specific — hold unless you are on that line" : "";
      return (fav ? ` · ★ ${fav} favourite comp${fav === 1 ? "" : "s"}` : total ? ` · ${total} listed comp${total === 1 ? "" : "s"}` : "") + flex;
    };
    $("#haveResult").innerHTML = `
      ${can.length ? `<p class="kv" style="margin-bottom:6px"><b>Slam now:</b></p><div class="tag-row">${can.map(it => `<button type="button" class="item-chip" data-pop="item:${esc(it.name)}">${thumbHtml(itemIcon19(it.name), it.name)}${esc(it.name)}${esc(note(it))}</button>`).join("")}</div>` : `<p class="muted small">Nothing completable yet — add two components that pair up.</p>`}
      ${oneAway.length ? `<p class="kv" style="margin:10px 0 6px"><b>One component away:</b></p><div class="tag-row">${oneAway.slice(0, 12).map(({ it, missingName }) => `<button type="button" class="item-chip" data-pop="item:${esc(it.name)}" title="Needs ${esc(missingName)}">${thumbHtml(itemIcon19(it.name), it.name)}${esc(it.name)} · +${esc(missingName)}${esc(note(it))}</button>`).join("")}</div>` : ""}`;
  };
  $$("#haveChips [data-have-plus]").forEach(b => b.addEventListener("click", () => {
    if (toolsUI.have.length < 20) toolsUI.have.push(b.dataset.havePlus);
    renderTools(root);
  }));
  $$("#haveChips [data-have-minus]").forEach(b => b.addEventListener("click", () => {
    const i = toolsUI.have.indexOf(b.dataset.haveMinus);
    if (i >= 0) toolsUI.have.splice(i, 1);
    renderTools(root);
  }));
  haveCalc();
  calc();
  wireCalculators();
  const diceSel = $("#diceChamp");
  if (diceSel) {
    const paintDice = () => { const el = $("#diceResult"); if (el) el.innerHTML = diceResultHtml(diceSel.value); };
    diceSel.addEventListener("change", paintDice);
    paintDice();
  }
}



/* ---------- PRIVACY + TERMS ----------
   Plain-English pages describing what the site actually does.
   Checked against the code 7 Dec 2026: no user accounts, no
   contact form or message intake, player lookup disabled and
   sends nothing to the server, favourites/settings in local
   storage on the device, service-worker cache, no access logs
   with IP addresses retained. No ads, analytics or tracking. */
function renderPrivacy() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/terms">Terms of use</a></p>
    <h1>Privacy policy</h1>
    <p class="sub">Last updated 29 December 2026. Tactician's Forge is run by Jordon as an unofficial fan project.</p>
    <div class="card">
      <h3>We collect no personal data</h3>
      <p class="kv"><b>No user accounts:</b> there are no user accounts on this site, and nothing you save here is sent to us or stored on our server.</p>
      <p class="kv"><b>No contact form:</b> this site takes in no messages. If a Discord link is shown on the About page, contact happens on Discord, a separate service handled under Discord's own terms and privacy policy — not by this site.</p>
      <p class="kv"><b>Browsing and device storage:</b> the site sets no advertising or tracking cookies and runs no analytics. It stores settings on your device only — favourites, your saved Riot ID, saved player searches, team-builder boards, finder choices and the live/PBE choice — using local storage, and caches pages and data in a service worker so the site works offline. This storage is strictly necessary for those features and never leaves your device. Clearing your browser data removes it, and the favourites page has a clear-device-data option.</p>
      <p class="kv"><b>Player lookup:</b> player lookup is switched off. Searches are saved on your device only and are not sent to this site's server or to Riot. It will only be switched on if the data-protection position is revisited first.</p>
      <p class="kv"><b>Server logs:</b> the hosting server does not keep access logs with IP addresses for this site.</p>
      <h3>Sharing</h3>
      <p class="kv">We do not sell or share personal data, because we do not collect any. The site carries no ad-network advertising and no analytics, and is served from its own server. The only promotion ever shown is the single labelled sponsor card described below.</p>
      <h3>Payments, sponsors and the paid API</h3>
      <p class="kv"><b>Payments:</b> the supporter jar and the paid API plan are paid through Stripe on Stripe's own pages. This site never sees or stores card details and keeps no record of who paid; Stripe handles payment data under its own privacy policy.</p>
      <p class="kv"><b>Sponsor slot:</b> if a sponsor card is shown, it is a single static link labelled “Sponsor”. It carries no tracking, no cookies and no analytics, and clicking it takes you to the sponsor's own site, under their policy.</p>
      <p class="kv"><b>Paid API keys:</b> a paid API key is a random token. Our server stores only a hash of the key, its plan and a monthly request count, so the allowance can be enforced — no name, no email address and no payment details are stored with it.</p>
      <h3>Your rights</h3>
      <p class="kv">Because we hold no personal data about you, there is nothing to access, correct or delete on our side; device data is removed by clearing your browser data. You can complain to the Information Commissioner's Office (ICO) if you are unhappy with how data is handled.</p>
    </div>
  </section>`;
}
function renderTerms() {
  $("#view").innerHTML = `
  <section>
    <p><a href="#/privacy">Privacy policy</a></p>
    <h1>Terms of use</h1>
    <p class="sub">Last updated 29 December 2026.</p>
    <div class="card">
      <p class="kv">Tactician's Forge is a free, unofficial fan-made companion for Teamfight Tactics. It is not endorsed by or affiliated with Riot Games. Teamfight Tactics, League of Legends, Riot Games and all associated properties, champion/item artwork and names are trademarks or copyrighted material of Riot Games, Inc. Tactician's Forge was created under Riot Games' "Legal Jibber Jabber" policy using assets owned by Riot Games. Riot Games does not endorse or sponsor this project.</p>
      <p class="kv"><b>Copyright:</b> © 2026 Tactician's Forge. All rights reserved. The Tactician's Forge name, logo, original text, design and code may not be copied, redistributed, sold or reused without written permission. Riot Games material belongs to Riot Games, Inc. and is used under its Legal Jibber Jabber policy.</p>
      <p class="kv"><b>Use of the site:</b> for personal, non-commercial reference only. Do not scrape, resell, or present this site's content as your own or as official. Statistics and guides are provided as-is, may be out of date, and are not guaranteed accurate.</p>
      <p class="kv"><b>No user accounts:</b> there are no user accounts on this site. Favourites, your saved Riot ID and other settings are stored on your own device only, so clearing your browser data removes them and they do not follow you to another device.</p>
      <p class="kv"><b>Supporter jar and sponsors:</b> payments toward the site are voluntary and do not buy features — the site stays free in full. A sponsor card, when shown, is labelled “Sponsor”; Tactician's Forge does not endorse a sponsor's products, and Riot Games does not endorse or sponsor this project or any sponsor shown on it.</p>
      <p class="kv"><b>Paid API:</b> paid API keys are for the holder's own use — do not share or resell a key, and do not republish the data as your own feed. A key may be revoked if it is shared, resold or used to hammer the endpoints; the monthly allowance is stated when the key is issued. The free public endpoints stay free under the fair-use terms on the API page.</p>
      <p class="kv"><b>Copyright / takedown:</b> this site has no contact form and collects no personal data. If you believe anything here infringes your rights, please use the abuse process of the domain registrar or hosting provider for this site's domain, with details of the material and where it appears.</p>
      <p class="kv"><b>Liability:</b> to the extent permitted by law, the site is provided without warranties and Jordon is not liable for losses from using it. Nothing here limits liability that cannot be limited by law.</p>
      <p class="kv"><b>Changes:</b> these terms may be updated; the date above shows the current version.</p>
    </div>
  </section>`;
}

/* ---------- GLOBAL SEARCH (#/search) ----------
   One box across champions, items, augments and comps. Matches names
   first, then traits (champions), bonus text (items/augments) and
   carry/core units (comps). Results open the same pop-ups and comp
   pages as everywhere else; nothing new is invented. */
/* Intent-aware search helpers (Lane W5): synonym + pattern layer added
   ON TOP of the original matching below — the original hit() filters are
   unchanged, so a plain query returns exactly what it returned before;
   synonyms and intent patterns only ADD results (appended after the
   original hits, de-duplicated) or, for an explicit comp pattern, route
   straight to the comps that match the pattern. */
const SEARCH_SYNONYMS = { ad: "attack damage", ap: "ability power", mr: "magic resist", as: "attack speed", hp: "health", crit: "critical strike chance" };
function searchTraitAliasTerms(token) {
  const out = [];
  const seen = new Set();
  d19Champs().forEach(c => (c.traits || []).forEach(t => {
    const disp = traitDisplayName(t).toLowerCase();
    const squash = disp.replace(/[^a-z0-9]/g, "");
    if (!seen.has(squash)) { seen.add(squash); if (token === squash && squash !== disp) out.push(disp); }
  }));
  return out;
}
function searchExpandedTerms(q) {
  const terms = [];
  q.split(/[^a-z0-9]+/).filter(Boolean).forEach(tok => {
    if (SEARCH_SYNONYMS[tok]) terms.push(SEARCH_SYNONYMS[tok]);
    searchTraitAliasTerms(tok).forEach(t => terms.push(t));
  });
  return [...new Set(terms)];
}
function searchResolveChampion(term) {
  return d19Champs().find(c => c.name.toLowerCase() === term) || null;
}
function searchResolveTrait(term) {
  const names = new Set();
  d19Champs().forEach(c => (c.traits || []).forEach(t => names.add(traitDisplayName(t))));
  for (const n of names) if (n.toLowerCase() === term) return n;
  for (const n of names) if (n.toLowerCase().replace(/[^a-z0-9]/g, "") === term.replace(/[^a-z0-9]/g, "")) return n;
  return null;
}
function searchIntent(q) {
  let m = q.match(/^(?:comps?|teams?) with (.+)$/);
  if (m) { const c = searchResolveChampion(m[1].trim()); if (c) return { kind: "champ", name: c.name }; }
  m = q.match(/^(.+?) comps?$/);
  if (m) {
    const term = m[1].trim();
    const trait = searchResolveTrait(term);
    if (trait) return { kind: "trait", name: trait };
    const c = searchResolveChampion(term);
    if (c) return { kind: "champ", name: c.name };
  }
  return null;
}
function searchIntentComps(intent) {
  if (!intent) return [];
  if (intent.kind === "champ") return compsForEnv().filter(c => (c.coreUnits || []).includes(intent.name) || (c.hex || []).some(h => h.unit === intent.name) || c.carryName === intent.name);
  return compsForEnv().filter(c => (c.traits || []).some(t => t.replace(/^\d+\s+/, "") === intent.name));
}
let globalSearchQ = "";
let globalSearchType = "all"; /* all | champs | items | augs | comps */
function globalSearchResultsHtml() {
  const q = globalSearchQ.trim().toLowerCase();
  if (!q) return `<p class="muted">Start typing to search ${d19Champs().length} champions, ${(D19.items || []).length} items, ${(D19.augments || []).length} augments and ${compsForEnv().length} comps.</p>
    <div class="search-quick">
      <a class="card" href="#/comps"><h3>♛ Comps</h3><p class="meta">${compsForEnv().length} meta comps with tiers and stats</p></a>
      <a class="card" href="#/champs"><h3>▦ Champions</h3><p class="meta">${d19Champs().length} champions, costs and traits</p></a>
      <a class="card" href="#/items"><h3>◆ Items &amp; augments</h3><p class="meta">${(D19.items || []).length} items · ${(D19.augments || []).length} augments</p></a>
      <a class="card" href="#/builder"><h3>🧩 Team builder</h3><p class="meta">Build a board and copy a Team Planner code</p></a>
    </div>`;
  const intent = (globalSearchType === "all" || globalSearchType === "comps") ? searchIntent(q) : null;
  if (intent) {
    const icomps = searchIntentComps(intent).slice(0, 12);
    const what = intent.kind === "champ" ? `comps with ${intent.name}` : `${intent.name} comps`;
    if (!icomps.length) return `<div class="empty">No ${esc(envLabel())} comps match “${esc(what)}” yet.</div>`;
    return `<p class="muted small">Showing ${esc(what)} — search understood the pattern; <button type="button" class="linklike" data-clearsearch>clear</button> to search everything.</p><h2>Comps</h2>${icomps.map(c => `<a class="row comp-row" href="#/comp/${encodeURIComponent(c.id)}" aria-label="Open ${esc(c.title)}"><span class="body"><b>${esc(c.title)} <span class="chev">›</span></b><span>${esc(tierText(c.tier))} · ${hasRealStats(c) ? "avg " + esc(String(c.avgPlacement)) + " · top 4 " + esc(String(c.top4Rate)) + "%" : "stats forming"} · ${esc(compTrustText(c))}</span>${compRosterHtml(c)}</span></a>`).join("")}`;
  }
  const hit = (...fields) => fields.some(f => String(f || "").toLowerCase().includes(q));
  const champs = d19Champs().filter(c => hit(c.name, ...(c.traits || []).map(traitDisplayName)))
    .sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name)).slice(0, 12);
  const items = (D19.items || []).filter(i => hit(i.name, ...(i.bonus || []))).slice(0, 12);
  const augs = (D19.augments || []).filter(a => hit(a.name, a.bonus)).slice(0, 12);
  const comps = compsForEnv().filter(c => hit(c.title, c.carryName, ...(c.coreUnits || []))).slice(0, 12);
  /* Synonym expansion: extra hits are appended after the original hits
     above, de-duplicated by name, with the same 12-result cap — plain
     queries (no synonym token, no trait alias) skip this entirely. */
  const extraTerms = searchExpandedTerms(q);
  if (extraTerms.length) {
    const hitX = (...fields) => fields.some(f => extraTerms.some(t => String(f || "").toLowerCase().includes(t)));
    const merge = (list, extra, key) => { const seen = new Set(list.map(key)); return list.concat(extra.filter(x => !seen.has(key(x)))).slice(0, 12); };
    const xChamps = d19Champs().filter(c => hitX(c.name, c.abilityName, c.abilityDescription, ...(c.traits || []).map(traitDisplayName))).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
    const xItems = (D19.items || []).filter(i => hitX(i.name, ...(i.bonus || [])));
    const xAugs = (D19.augments || []).filter(a => hitX(a.name, a.bonus));
    champs.splice(0, champs.length, ...merge(champs, xChamps, c => c.name));
    items.splice(0, items.length, ...merge(items, xItems, i => i.name));
    augs.splice(0, augs.length, ...merge(augs, xAugs, a => a.name));
  }
  if (!champs.length && !items.length && !augs.length && !comps.length) {
    return `<div class="empty">Nothing matches “${esc(globalSearchQ.trim())}”. Try a champion, item, augment or comp name.<br><button type="button" class="btn gold" data-clearsearch style="width:auto;margin-top:10px">Clear search</button></div>`;
  }
  let html = "";
  if (champs.length && (globalSearchType === "all" || globalSearchType === "champs")) html += `<h2>Champions</h2>${champs.map(c => `<button type="button" class="row" data-pop="champ:${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")}<span class="body"><b>${esc(c.name)}</b><span>${c.cost} cost · ${esc((c.traits || []).map(traitDisplayName).join(" · "))}${isUnlockable(c.name) ? " · 🔓 Unlockable" : ""}</span></span><span class="chev">›</span></button>`).join("")}`;
  if (items.length && (globalSearchType === "all" || globalSearchType === "items")) html += `<h2>Items</h2>${items.map(i => `<button type="button" class="row" data-pop="item:${esc(i.name)}">${thumbHtml(itemIcon19(i.name), i.name)}<span class="body"><b>${esc(i.name)}</b><span>${esc((i.bonus || [])[0] || "")}</span></span><span class="chev">›</span></button>`).join("")}`;
  if (augs.length && (globalSearchType === "all" || globalSearchType === "augs")) html += `<h2>Augments</h2>${augs.map(a => `<button type="button" class="row" data-pop="aug:${esc(a.name)}">${augThumbHtml(a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc(String(a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></button>`).join("")}`;
  if (comps.length && (globalSearchType === "all" || globalSearchType === "comps")) html += `<h2>Comps</h2>${comps.map(c => `<a class="row comp-row" href="#/comp/${encodeURIComponent(c.id)}" aria-label="Open ${esc(c.title)}"><span class="body"><b>${esc(c.title)} <span class="chev">›</span></b><span>${esc(tierText(c.tier))} · ${hasRealStats(c) ? "avg " + esc(String(c.avgPlacement)) + " · top 4 " + esc(String(c.top4Rate)) + "%" : "stats forming"} · ${esc(compTrustText(c))}</span>${compRosterHtml(c)}</span></a>`).join("")}`;
  return html;
}
function renderSearch() {
  $("#view").innerHTML = `
  <section>
    <h1>Search</h1>
    <p class="sub">Champions, items, augments and comps in one box. It also understands “comps with Draven”, “KDA comps”, and short forms like AD, AP and MR.</p>
    <input class="search" id="globalSearchQ" type="search" placeholder="Search champions, items, augments, comps…" value="${esc(globalSearchQ)}" autocomplete="off" aria-label="Search champions, items, augments and comps">
    <div class="chips" role="group" aria-label="Search type">${[["all", "All"], ["champs", "Champions"], ["items", "Items"], ["augs", "Augments"], ["comps", "Comps"]].map(([t, l]) => `<button type="button" class="chip${globalSearchType === t ? " on" : ""}" data-searchtype="${t}" aria-pressed="${globalSearchType === t}">${l}</button>`).join("")}</div>
    <div id="globalSearchResults">${globalSearchResultsHtml()}</div>
  </section>`;
  $$("[data-searchtype]").forEach(b => b.addEventListener("click", () => { globalSearchType = b.dataset.searchtype; renderSearch(); }));
  const input = $("#globalSearchQ");
  input.addEventListener("input", e => {
    globalSearchQ = e.target.value;
    const box = $("#globalSearchResults");
    if (box) box.innerHTML = globalSearchResultsHtml();
  });
  input.focus();
}

/* ---------- TEAM BUILDER (#/builder) + COMP FINDER (#/finder) ----------
   Builder: champions, costs, traits and items come from the Set 19
   catalog; trait breakpoints from data/set19_trait_details.json; Team
   Planner codes from data/teamplanner_codes.json (the same table and
   "02" + 10 x 3-hex + "TFTSet19" format fetch_comps.py encodes comp
   codes with). Saved teams and the draft board live in localStorage
   only. Share links encode the board in the URL hash.
   Finder: ranks the current environment's comps by plain overlap with
   what the visitor ticks — units, then items, augments, traits. No
   hidden score is invented; every count shown is the overlap itself. */
const BUILDER_TEAMS_KEY = "tfh-builder-teams-v1";
const BUILDER_DRAFT_KEY = "tfh-builder-draft-v1";
const FINDER_KEY = "tfh-finder-v1";
const builderUI = { q: "", cost: "all", trait: "all", sel: null, applied: "", clearArm: false, delArm: "", itemQ: "" };
let builderBoard = {}; /* cell index (row * 7 + col) -> { name, stars, items: [] } */
let builderName = "";
try {
  const d = JSON.parse(localStorage.getItem(BUILDER_DRAFT_KEY) || "null");
  if (d && d.board) { builderBoard = d.board; builderName = d.name || ""; }
} catch (e) {}
function builderUnits() {
  return Object.keys(builderBoard).map(Number).sort((a, b) => a - b)
    .map(cell => ({ cell, name: builderBoard[cell].name, stars: builderBoard[cell].stars, items: builderBoard[cell].items || [] }));
}
function builderSaveDraft() {
  try { localStorage.setItem(BUILDER_DRAFT_KEY, JSON.stringify({ board: builderBoard, name: builderName })); } catch (e) {}
}
/* Any board from outside (share link, saved team, draft) is rebuilt
   against the catalog: unknown champions/items drop out, duplicates
   keep their first cell, stars clamp to 1-3, items cap at 3. */
function builderSanitizeBoard(raw) {
  const out = {}, seen = new Set();
  if (!raw || typeof raw !== "object") return out;
  Object.keys(raw).forEach(k => {
    const cell = parseInt(k, 10), u = raw[k] || {};
    const d = champDetails19(u.name);
    if (!(cell >= 0 && cell < 28) || !d || seen.has(d.name)) return;
    seen.add(d.name);
    out[cell] = {
      name: d.name,
      stars: Math.min(3, Math.max(1, parseInt(u.stars, 10) || 1)),
      items: knownItems19(u.items || []).slice(0, 3)
    };
  });
  return out;
}
function builderFaceHtml(name, items) {
  const url = safeUrl(champIcon19(name));
  const itemIcons = (items || []).slice(0, 3).map(n => {
    const iu = safeUrl(itemIcon19(n));
    return iu ? `<img src="${esc(iu)}" alt="" loading="lazy" decoding="async" onerror="this.remove()">` : "";
  }).join("");
  return `<span class="face"><span class="init">${esc(initials(name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(name)}" loading="lazy" decoding="async" onerror="this.remove()">` : ""}</span>${itemIcons ? `<span class="cell-items">${itemIcons}</span>` : ""}`;
}
/* --- Team Planner code table (same match rules as fetch_comps.py) --- */
const TEAM_CODE_ALIASES = {
  akalikda: ["akalikda", "akali"], akalitruedamage: ["akalitruedamage", "akalitd"],
  renataglasc: ["renataglasc", "renata"], renata: ["renata", "renataglasc"],
  drmundo: ["drmundo", "mundo"], nunu: ["nunu", "nunuwillump"],
  nunuwillump: ["nunu", "nunuwillump"], wukong: ["monkeyking", "wukong"],
  monkeyking: ["wukong", "monkeyking"]
};
function teamCodeLookup(forEnv) { return (TEAM_CODES && TEAM_CODES[forEnv || env]) || null; }
function teamCodeFor(name, forEnv) {
  const lookup = teamCodeLookup(forEnv);
  if (!lookup) return "";
  const n = normKey(name);
  if (lookup[n]) return lookup[n];
  const aliases = TEAM_CODE_ALIASES[n] || [];
  for (const a of aliases) {
    if (lookup[a]) return lookup[a];
    if (lookup["tft" + LIVE_SET_NUM + a]) return lookup["tft" + LIVE_SET_NUM + a];
  }
  return lookup["tft" + LIVE_SET_NUM + n] || "";
}
function builderTeamCode() {
  const slots = [], skipped = [];
  builderUnits().forEach(u => {
    const hx = teamCodeFor(u.name);
    if (hx && slots.length < 10) slots.push(hx);
    else skipped.push(u.name);
  });
  return {
    code: "02" + slots.join("") + "000".repeat(10 - slots.length) + "TFTSet" + LIVE_SET_NUM,
    included: slots.length, skipped
  };
}
function builderImportTeamCode(text) {
  const m = new RegExp("02([0-9a-f]{30})TFTSet" + LIVE_SET_NUM, "i").exec(String(text || "").trim());
  if (!m) return { error: "That does not look like a Set " + LIVE_SET_NUM + " Team Planner code (02 + 10 champion slots + TFTSet" + LIVE_SET_NUM + ")." };
  const rev = {};
  d19Champs().forEach(c => { const hx = teamCodeFor(c.name); if (hx) rev[hx] = c.name; });
  const names = [];
  let unknown = 0;
  (m[1].toLowerCase().match(/.{3}/g) || []).forEach(slot => {
    if (slot === "000") return;
    const n = rev[slot];
    if (n && !names.includes(n)) names.push(n);
    else unknown++;
  });
  if (!names.length) return { error: "No champions in that code match the Set " + LIVE_SET_NUM + " catalogue." };
  const board = {};
  names.forEach((n, i) => { board[i] = { name: n, stars: 1, items: [] }; });
  return { board, names, unknown };
}
/* --- share link: the whole board in the URL hash --- */
function builderSharePayload() {
  const data = { v: 1, n: builderName || "", u: builderUnits().map(u => [u.cell, u.name, u.stars, u.items]) };
  const bytes = new TextEncoder().encode(JSON.stringify(data));
  let bin = "";
  bytes.forEach(b => { bin += String.fromCharCode(b); });
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
function builderLoadShare(payload) {
  try {
    const b64 = String(payload || "").replace(/-/g, "+").replace(/_/g, "/");
    const bytes = Uint8Array.from(atob(b64), ch => ch.charCodeAt(0));
    const data = JSON.parse(new TextDecoder().decode(bytes));
    if (!data || !Array.isArray(data.u)) return false;
    const raw = {};
    data.u.forEach(row => {
      if (Array.isArray(row)) raw[row[0]] = { name: row[1], stars: row[2], items: row[3] };
    });
    builderBoard = builderSanitizeBoard(raw);
    builderName = typeof data.n === "string" ? data.n.slice(0, 60) : "";
    return true;
  } catch (e) { return false; }
}
function builderLoadComp(compId, early) {
  const c = compById(compId);
  if (!c) return false;
  const raw = {};
  if (early) {
    (c.early || []).forEach((u, i) => {
      const cell = (3 - Math.floor(i / 7)) * 7 + (i % 7);
      raw[cell] = { name: u.unit, stars: u.stars || 1, items: u.items || [] };
    });
    builderName = c.title + " — early board";
  } else {
    (c.hex || []).forEach(h => {
      if (h.row != null && h.col != null) raw[h.row * 7 + h.col] = { name: h.unit, stars: h.stars || 1, items: h.items || [] };
    });
    builderName = c.title;
  }
  builderBoard = builderSanitizeBoard(raw);
  return true;
}
/* --- live trait counts with breakpoints from the trait data --- */
function builderTraitCounts() {
  const counts = {};
  const allTraits = d19Traits();
  builderUnits().forEach(u => {
    const d = champDetails19(u.name);
    if (!d) return;
    const traits = new Set(d.traits || []);
    /* Emblems grant their trait — the item text in the catalogue says so. */
    (u.items || []).forEach(it => {
      if (it.endsWith(" Emblem")) {
        const t = resolveTraitName(it.slice(0, -" Emblem".length));
        if (allTraits.includes(t)) traits.add(t);
      }
    });
    traits.forEach(t => {
      if (!counts[t]) counts[t] = { count: 0, units: [] };
      /* K/DA breakpoints count total star levels (trait data "unit"). */
      counts[t].count += t === "KDA" ? u.stars : 1;
      counts[t].units.push(u.name);
    });
  });
  return counts;
}
function builderTraitRowHtml(name, info) {
  const detail = traitDetail19(name);
  const tiers = detail ? (detail.tiers || (detail.groups || []).flatMap(g => g.tiers || [])) : [];
  const plain = tiers.filter(t => !t.prismatic).slice().sort((a, b) => a.at - b.at);
  const active = plain.filter(t => info.count >= t.at).pop() || null;
  const next = plain.find(t => info.count < t.at) || null;
  const summary = traitBreakpointSummary(name);
  const state = active
    ? `active ${traitTierLabel(active)}${next ? ` · next at ${next.at}` : ""}`
    : next ? `next at ${next.at}` : "";
  return `<div class="trait-count-row${active ? " active" : ""}">
    ${thumbHtml(traitIcon19(name), traitDisplayName(name))}
    <span class="body"><b>${esc(info.count)}${name === "KDA" ? "★" : ""} ${esc(traitDisplayName(name))}</b>
    <span>${summary ? "Tiers " + esc(summary) + " · " : ""}${esc(state)} · ${esc(info.units.join(", "))}</span></span>
  </div>`;
}
function builderTraitsHtml() {
  const counts = builderTraitCounts();
  const names = Object.keys(counts);
  if (!names.length) return `<p class="muted small">No units yet — trait counts and breakpoints appear here as you add champions.</p>`;
  const rank = n => {
    const detail = traitDetail19(n);
    const tiers = detail ? (detail.tiers || (detail.groups || []).flatMap(g => g.tiers || [])) : [];
    const first = tiers.filter(t => !t.prismatic).sort((a, b) => a.at - b.at)[0];
    return first && counts[n].count >= first.at ? 0 : 1;
  };
  names.sort((a, b) => (rank(a) - rank(b)) || (counts[b].count - counts[a].count) || a.localeCompare(b));
  let html = names.map(n => builderTraitRowHtml(n, counts[n])).join("");
  /* Collab: one preset group per game gains the trait, so a board can
     only ever be a possible match — never shown as guaranteed. */
  const collab = traitDetail19("Collab");
  const groups = (collab && collab.combinations) || [];
  if (groups.length) {
    const onBoard = new Set(builderUnits().map(u => normKey(u.name)));
    let best = null;
    groups.forEach(g => {
      const hit = g.filter(n => onBoard.has(normKey(n)));
      if (!best || hit.length > best.hit.length) best = { group: g, hit };
    });
    if (best && best.hit.length >= 3) {
      html += `<p class="muted small" style="margin-top:8px">Possible Collab group: ${best.hit.length} of ${best.group.length} fielded (${esc(best.hit.join(", "))}). One of the ${groups.length} preset groups is picked each game, so Collab tiers 3 and 5 are never guaranteed by this board${counts.Collab ? "; Sona always has Collab once unlocked" : ""}.</p>`;
    } else if (counts.Collab) {
      html += `<p class="muted small" style="margin-top:8px">Collab comes from that game's preset group of 5–6 champions; Sona always has it once unlocked. Tiers are 3 and 5.</p>`;
    }
  }
  if (builderUnits().some(u => (u.items || []).some(i => i.endsWith(" Emblem")))) {
    html += `<p class="muted small" style="margin-top:8px">Emblem holders count towards the emblem's trait, as the item text states.</p>`;
  }
  return html;
}
function builderCostHtml() {
  const units = builderUnits();
  if (!units.length) return "";
  const boardCost = units.reduce((s, u) => s + ((champDetails19(u.name) || {}).cost || 0), 0);
  const copiesCost = units.reduce((s, u) => s + ((champDetails19(u.name) || {}).cost || 0) * [0, 1, 3, 9][u.stars], 0);
  return statStrip([
    ["UNITS", String(units.length), ""],
    ["BOARD COST", boardCost + "g", "gold"],
    ["COPIES COST", copiesCost + "g", ""]
  ]) + `<p class="muted small">Board cost sums each unit's shop cost once. Copies cost counts every copy behind the star levels, assuming 3 copies per star-up (2★ = 3 copies, 3★ = 9).</p>`;
}
function builderBoardHtml() {
  const cells = Array.from({ length: 28 }, (_, i) => builderBoard[i] || null);
  return `<div class="board builder-board">${cells.map((u, i) => {
    const row = Math.floor(i / 7) + 1, col = (i % 7) + 1;
    if (!u) return `<button type="button" class="cell builder-cell" data-cell="${i}" aria-label="Empty hex, row ${row} column ${col}"></button>`;
    const d = champDetails19(u.name) || {};
    return `<button type="button" class="cell builder-cell filled${builderUI.sel === i ? " sel" : ""}" data-cell="${i}" title="${esc(u.name)} · ${d.cost || "?"} cost · ${u.stars}★" aria-label="${esc(u.name)}, ${u.stars} star, row ${row} column ${col}">${builderFaceHtml(u.name, u.items)}${u.stars > 1 ? `<span class="hex-stars">${"★".repeat(u.stars)}</span>` : ""}</button>`;
  }).join("")}</div>
  <p class="muted small">Frontline top, backline bottom. Tap a unit to edit it; tap an empty hex to move the selected unit there — or drag units onto hexes (drag onto an occupied hex to swap).</p>`;
}
function builderItemListHtml(u) {
  const d = champDetails19(u.name) || {};
  const q = builderUI.itemQ.trim().toLowerCase();
  let list, label;
  if (!q) {
    list = knownItems19(d.items || []);
    label = list.length ? "Catalogue suggested items — search to add any other Set " + LIVE_SET_NUM + " item:" : "Search to add an item:";
  } else {
    list = (D19.items || []).filter(it => it.name.toLowerCase().includes(q)).map(it => it.name).sort().slice(0, 30);
    label = list.length ? "" : "No items match that search.";
  }
  return `${label ? `<p class="muted small" style="margin:8px 0 6px">${esc(label)}</p>` : ""}
    <div class="tag-row">${list.map(n => `<button type="button" class="item-chip" data-additem="${esc(n)}" title="Add ${esc(n)}">${thumbHtml(itemIcon19(n), n)}${esc(n)}</button>`).join("")}</div>`;
}
function builderSelHtml() {
  const u = builderUI.sel != null ? builderBoard[builderUI.sel] : null;
  if (!u) return `<p class="muted small">No unit selected. Add champions from the picker, then tap one on the board to set its star level and items.</p>`;
  const d = champDetails19(u.name) || {};
  return `<div class="builder-sel-head">
      ${ufaceHtml(champIcon19(u.name), u.name, COST[d.cost] || "c1", u.items)}
      <div><b>${esc(u.name)}</b> ${costPill(d.cost || 0)}
      <div class="tag-row" style="margin:4px 0 0">${(d.traits || []).map(t => `<button type="button" class="item-chip" data-pop="trait:${esc(t)}">${thumbHtml(traitIcon19(t), traitDisplayName(t))}${esc(traitDisplayName(t))}</button>`).join("")}</div></div>
    </div>
    <div class="builder-sel-row"><span class="muted small">Star level</span>
      ${[1, 2, 3].map(s => `<button type="button" class="chip${u.stars === s ? " on" : ""}" data-star="${s}">${s}★</button>`).join("")}
      <button type="button" class="btn ghost builder-remove" data-removeunit>Remove unit</button>
    </div>
    <div class="builder-sel-row"><span class="muted small">Items (${(u.items || []).length}/3)</span>
      ${(u.items || []).map((n, i) => `<span class="item-chip">${thumbHtml(itemIcon19(n), n)}${esc(n)}<button type="button" class="chip-x" data-rmitem="${i}" aria-label="Remove ${esc(n)}">✕</button></span>`).join("") || `<span class="muted small">none</span>`}
    </div>
    ${(u.items || []).length < 3 ? `<input class="search" id="builderItemQ" type="search" placeholder="Search items to add…" value="${esc(builderUI.itemQ)}" autocomplete="off" style="margin-top:8px">
    <div id="builderItemList">${builderItemListHtml(u)}</div>` : `<p class="muted small" style="margin-top:8px">Three items held — remove one to add another.</p>`}`;
}
function builderPickerListHtml() {
  const q = builderUI.q.trim().toLowerCase();
  const onBoard = new Map(builderUnits().map(u => [u.name, u.cell]));
  let list = d19Champs().slice().sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  if (builderUI.cost !== "all") list = list.filter(c => String(c.cost) === builderUI.cost);
  if (builderUI.trait !== "all") list = list.filter(c => (c.traits || []).includes(builderUI.trait));
  if (q) list = list.filter(c => c.name.toLowerCase().includes(q) || (c.traits || []).some(t => t.toLowerCase().includes(q) || traitDisplayName(t).toLowerCase().includes(q)));
  if (!list.length) return `<div class="empty">No champions match that filter.</div>`;
  return `<div class="grid builder-grid">${list.map(c => {
    const cell = onBoard.get(c.name);
    const url = safeUrl(champIcon19(c.name));
    return `<button type="button" class="unit builder-pick ${COST[c.cost] || "c1"}${cell != null ? " on-board" : ""}${builderUI.sel === cell && cell != null ? " sel" : ""}" data-pick="${esc(c.name)}" title="${esc(c.name)} · ${c.cost} cost${cell != null ? " · on board" : ""}">
      <span class="face"><span class="init">${esc(initials(c.name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(c.name)}" loading="lazy" decoding="async" onerror="this.remove()">` : ""}</span>
      ${cell != null ? `<span class="pick-badge">On board</span>` : ""}
      <span class="nm">${esc(c.name)}</span>
      <span class="sub2">${c.cost} cost · ${esc((c.traits || []).map(traitDisplayName).join(" · "))}</span>
    </button>`;
  }).join("")}</div>`;
}
function builderSavedTeams() {
  try {
    const t = JSON.parse(localStorage.getItem(BUILDER_TEAMS_KEY) || "[]");
    return Array.isArray(t) ? t : [];
  } catch (e) { return []; }
}
function builderSavedHtml() {
  const teams = builderSavedTeams();
  if (!teams.length) return `<p class="muted small">No saved teams yet. Name this board and tap Save team — saved teams stay on this device.</p>`;
  return teams.map(t => `<div class="row" style="cursor:default">
    <span class="body"><b>${esc(t.name)}</b><span>${Object.keys(t.board || {}).length} units${t.savedAt ? " · saved " + esc(new Date(t.savedAt).toLocaleDateString("en-GB")) : ""}</span></span>
    <button type="button" class="btn ghost builder-row-btn" data-loadteam="${esc(t.name)}">Load</button>
    <button type="button" class="btn ghost builder-row-btn" data-delteam="${esc(t.name)}">${builderUI.delArm === t.name ? "Tap again to delete" : "Delete"}</button>
  </div>`).join("");
}
function builderCodeNoteHtml() {
  if (!teamCodeLookup()) return `<p class="muted small" style="margin-top:6px">The Team Planner code table has not loaded, so code export and import are unavailable right now. Saving and share links still work.</p>`;
  const { included, skipped } = builderTeamCode();
  const units = builderUnits().length;
  if (!units) return `<p class="muted small" style="margin-top:6px">Add units and the Team Planner code appears here, in board order. A code holds up to 10 champions.</p>`;
  return `<p class="muted small" style="margin-top:6px">${included} of ${units} units in the code, in board order${skipped.length ? ` — left out: ${esc(skipped.join(", "))} (a code holds 10 champions, and any champion missing from the code table is skipped)` : ""}. Codes carry champions only, not positions, stars or items.</p>`;
}
function builderWarningsHtml() {
  const units = builderUnits();
  if (!units.length) return `<p class="muted small">Warnings appear here: locked units you place, level gates and adjacency hints, in plain English.</p>`;
  const locked = units.map(u => unlockFor(u.name)).filter(Boolean);
  const cells = new Set(units.map(u => u.cell));
  const isolated = units.filter(u => {
    const r = Math.floor(u.cell / 7), col = u.cell % 7;
    return ![[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]].some(([dr, dc]) => cells.has((r + dr) * 7 + (col + dc)) && col + dc >= 0 && col + dc < 7);
  });
  const backline = units.filter(u => Math.floor(u.cell / 7) === 3);
  const frontline = units.filter(u => Math.floor(u.cell / 7) === 0);
  return [
    locked.length ? locked.map(u => `<p class="kv">🔓 <b>${esc(u.name)}</b> is locked — ${esc(u.condition)} ${u.level ? "Level " + esc(String(u.level)) + " required, so do not plan around it before then." : "No level gate."} Field a shop unit in its hex and hold its items on a temporary holder meanwhile. <span class="pill">Riot fact</span></p>`).join("") : `<p class="kv">No locked units on this board.</p>`,
    isolated.length && units.length > 1 ? `<p class="kv">Adjacency hint: ${esc(isolated.map(u => u.name).join(", "))} ${isolated.length === 1 ? "has" : "have"} no neighbour — fine for isolation traits, wasted if a trait wants units next to each other. <span class="pill">Calculated</span></p>` : "",
    units.length && !frontline.length ? `<p class="kv">⚠️ No front line — nothing in the top row to soak damage for the back line.</p>` : "",
    units.length && !backline.length ? `<p class="kv">No back line — ranged/caster units usually survive longer in the bottom row, away from enemy melee.</p>` : ""
  ].filter(Boolean).join("");
}
function builderPaint() {
  const board = $("#builderBoard"); if (board) board.innerHTML = builderBoardHtml();
  const sel = $("#builderSel"); if (sel) sel.innerHTML = builderSelHtml();
  const traits = $("#builderTraits"); if (traits) traits.innerHTML = builderTraitsHtml();
  const cost = $("#builderCost"); if (cost) cost.innerHTML = builderCostHtml();
  const picker = $("#builderPickerList"); if (picker) picker.innerHTML = builderPickerListHtml();
  const codeOut = $("#builderCodeOut");
  if (codeOut) codeOut.value = teamCodeLookup() && builderUnits().length ? builderTeamCode().code : "";
  const note = $("#builderCodeNote"); if (note) note.innerHTML = builderCodeNoteHtml();
  const saved = $("#builderSaved"); if (saved) saved.innerHTML = builderSavedHtml();
  const warn = $("#builderWarnings"); if (warn) warn.innerHTML = builderWarningsHtml();
  builderSaveDraft();
}
function renderBuilder(parts) {
  parts = parts || [];
  const key = parts.join("/");
  if (!key) builderUI.applied = "";
  else if (key !== builderUI.applied) {
    builderUI.applied = key;
    builderUI.sel = null;
    if (parts[0] === "comp" && parts[1]) {
      if (!builderLoadComp(decodeURIComponent(parts[1]), parts[2] === "early")) toast("That comp could not be found — your current board is unchanged.");
    } else if (!builderLoadShare(parts[0])) {
      toast("That share link could not be read — your current board is unchanged.");
    }
    builderBoard = builderSanitizeBoard(builderBoard);
    builderSaveDraft();
  }
  const costs = ["all", "1", "2", "3", "4", "5", "7"].filter(c => c === "all" || d19Champs().some(x => String(x.cost) === c));
  $("#view").innerHTML = `
  <section class="builder-view">
    <p><a href="#/comps">Comps</a> · <a href="#/finder">Comp finder</a></p>
    <h1>Team builder — Set ${LIVE_SET_NUM}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · Build a board, watch traits and breakpoints update live, then save it, share it, or copy a Team Planner code.</p>
    ${envMirrorLineHtml()}
    <div class="builder-layout">
      <div>
        <div class="card">
          <h3>Hex board</h3>
          <div id="builderBoard">${builderBoardHtml()}</div>
          <div id="builderCost">${builderCostHtml()}</div>
        </div>
        <div class="card">
          <h3>Board warnings — plain English</h3>
          <div id="builderWarnings">${builderWarningsHtml()}</div>
          <p class="muted small" style="margin-top:6px">Saves on this device only, works offline, no account.</p>
        </div>
        <div class="card">
          <h3>Selected unit</h3>
          <div id="builderSel">${builderSelHtml()}</div>
        </div>
        <div class="card">
          <h3>Traits</h3>
          <div id="builderTraits">${builderTraitsHtml()}</div>
        </div>
      </div>
      <div>
        <div class="card">
          <h3>Add champions</h3>
          <p class="meta">Tap a champion to place it in the first empty hex. A champion already on the board is selected instead of duplicated.</p>
          <input class="search" id="builderQ" type="search" placeholder="Search champions or traits…" value="${esc(builderUI.q)}" autocomplete="off" style="margin-top:10px">
          <div class="dd-row">
            <select class="dd-select" id="builderCostSel" aria-label="Filter by cost">
              ${costs.map(c => `<option value="${c}"${builderUI.cost === c ? " selected" : ""}>${c === "all" ? "All costs" : c + "-cost"}</option>`).join("")}
            </select>
            <select class="dd-select" id="builderTraitSel" aria-label="Filter by trait">
              <option value="all"${builderUI.trait === "all" ? " selected" : ""}>All traits</option>
              ${d19Traits().map(t => `<option value="${esc(t)}"${builderUI.trait === t ? " selected" : ""}>${esc(traitDisplayName(t))}</option>`).join("")}
            </select>
          </div>
          <div id="builderPickerList">${builderPickerListHtml()}</div>
        </div>
        <div class="card">
          <h3>Save, share &amp; Team Planner code</h3>
          <div class="tool-grid">
            <label>Team name
              <input class="search" id="builderTeamName" type="text" maxlength="60" placeholder="e.g. My K/DA board" value="${esc(builderName)}" autocomplete="off" style="margin-bottom:0">
            </label>
            <label>Team Planner code
              <input class="search" id="builderCodeOut" type="text" readonly value="${teamCodeLookup() && builderUnits().length ? esc(builderTeamCode().code) : ""}" style="margin-bottom:0">
            </label>
          </div>
          <div id="builderCodeNote">${builderCodeNoteHtml()}</div>
          <div class="btn-row">
            <button type="button" class="btn gold" id="builderSaveBtn">Save team</button>
            <button type="button" class="btn teal-o" id="builderShareBtn">🔗 Copy share link</button>
          </div>
          <div class="btn-row">
            <button type="button" class="btn teal-o" data-shareimage="builder">🖼️ Share board image</button>
            <button type="button" class="btn ghost" data-discordcopy="builder">💬 Copy for Discord</button>
          </div>
          <div class="btn-row">
            <button type="button" class="btn teal-o" id="builderCopyCodeBtn">⧉ Copy code</button>
            <button type="button" class="btn ghost" id="builderClearBtn">${builderUI.clearArm ? "Tap again to clear" : "Clear board"}</button>
          </div>
          <p class="muted small" id="builderShareUrl" style="overflow-wrap:anywhere"></p>
          <div class="tool-grid">
            <label>Import a Team Planner code or share link
              <input class="search" id="builderCodeIn" type="text" placeholder="02…TFTSet${LIVE_SET_NUM} or paste a builder share link" autocomplete="off" style="margin-bottom:0">
            </label>
            <label>&nbsp;
              <button type="button" class="btn ghost block" id="builderImportBtn">Import code</button>
            </label>
          </div>
          <p class="muted small" style="margin-top:6px">Importing replaces the board. A code carries champions only, so imported units arrive at 1★ with no items, placed in board order.</p>
          <h3 style="margin-top:14px">Saved teams</h3>
          <div id="builderSaved">${builderSavedHtml()}</div>
        </div>
      </div>
    </div>
  </section>`;
  const view = $("#view");
  view.querySelector("#builderQ").addEventListener("input", e => {
    builderUI.q = e.target.value;
    const picker = $("#builderPickerList"); if (picker) picker.innerHTML = builderPickerListHtml();
  });
  view.querySelector("#builderCostSel").addEventListener("change", e => { builderUI.cost = e.target.value; builderPaint(); });
  view.querySelector("#builderTraitSel").addEventListener("change", e => { builderUI.trait = e.target.value; builderPaint(); });
  view.querySelector("#builderTeamName").addEventListener("input", e => { builderName = e.target.value; builderSaveDraft(); });
  view.querySelector("#builderSaveBtn").addEventListener("click", () => {
    if (!builderUnits().length) { toast("Add at least one champion before saving."); return; }
    const name = (builderName || "").trim() || "Unnamed team";
    builderName = name;
    const teams = builderSavedTeams().filter(t => t.name !== name);
    teams.unshift({ name, board: builderBoard, savedAt: Date.now() });
    try { localStorage.setItem(BUILDER_TEAMS_KEY, JSON.stringify(teams.slice(0, 50))); } catch (e) {}
    builderPaint();
    toast("Saved “" + name + "” on this device.");
  });
  view.querySelector("#builderShareBtn").addEventListener("click", () => {
    if (!builderUnits().length) { toast("Add at least one champion before sharing."); return; }
    const payload = builderSharePayload();
    builderUI.applied = payload;
    history.replaceState(null, "", "#/builder/" + payload);
    const url = "https://js-tft.co.uk/#/builder/" + payload;
    const urlEl = $("#builderShareUrl"); if (urlEl) urlEl.textContent = url;
    const done = () => toast("Share link copied — it carries this exact board.");
    const fail = () => toast("Copy failed — the link is shown below the buttons.");
    const copy = () => {
      if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(url).then(done, () => fallbackCopy(url, done, fail));
      else fallbackCopy(url, done, fail);
    };
    if (navigator.share) navigator.share({ title: "Tactician's Forge team", text: builderName || "My Tactician's Forge board", url }).catch(err => { if (!err || err.name !== "AbortError") copy(); });
    else copy();
  });
  view.querySelector("#builderCopyCodeBtn").addEventListener("click", () => {
    if (!teamCodeLookup()) { toast("The Team Planner code table has not loaded yet."); return; }
    if (!builderUnits().length) { toast("Add at least one champion first."); return; }
    const { code, included, skipped } = builderTeamCode();
    const done = () => toast(`Copied ${env === "pbe" ? "PBE" : "LIVE"} (TFTSet${LIVE_SET_NUM}) code • ${included} units${skipped.length ? " • Left out: " + skipped.join(", ") : ""} • Paste in TFT`);
    const fail = () => toast("Copy failed — your browser blocked it.");
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(code).then(done, () => fallbackCopy(code, done, fail));
    else fallbackCopy(code, done, fail);
  });
  view.querySelector("#builderClearBtn").addEventListener("click", e => {
    if (!builderUnits().length) { toast("The board is already empty."); return; }
    if (!builderUI.clearArm) {
      builderUI.clearArm = true;
      e.currentTarget.textContent = "Tap again to clear";
      setTimeout(() => { builderUI.clearArm = false; const b = $("#builderClearBtn"); if (b) b.textContent = "Clear board"; }, 3000);
      return;
    }
    builderUI.clearArm = false;
    builderBoard = {};
    builderUI.sel = null;
    builderPaint();
    const b = $("#builderClearBtn"); if (b) b.textContent = "Clear board";
    toast("Board cleared.");
  });
  view.querySelector("#builderImportBtn").addEventListener("click", () => {
    if (!teamCodeLookup()) { toast("The Team Planner code table has not loaded yet."); return; }
    const rawIn = view.querySelector("#builderCodeIn").value.trim();
    const linkMatch = rawIn.match(/#\/builder\/(.+)$/);
    if (linkMatch && !/^02[0-9a-f]+TFTSet/i.test(rawIn)) {
      if (builderLoadShare(decodeURIComponent(linkMatch[1]))) {
        builderBoard = builderSanitizeBoard(builderBoard); builderUI.sel = null; builderPaint();
        toast("Imported board from share link — exact positions, stars and items.");
      } else toast("That share link could not be read — your current board is unchanged.");
      return;
    }
    const res = builderImportTeamCode(rawIn);
    if (res.error) { toast(res.error); return; }
    builderBoard = builderSanitizeBoard(res.board);
    builderUI.sel = null;
    builderPaint();
    toast("Imported " + res.names.length + " champions" + (res.unknown ? " (" + res.unknown + " slot" + (res.unknown === 1 ? "" : "s") + " not in the catalogue, skipped)" : "") + ".");
  });
}
/* Builder taps are delegated once: the board, picker and selected-unit
   panel re-render in place, so their buttons carry data attributes
   instead of per-render listeners. Builder faces deliberately carry no
   data-champ, so the champion hover pop-up never hijacks a board tap. */
document.addEventListener("click", e => {
  if (!e.target.closest) return;
  const pick = e.target.closest("[data-pick]");
  if (pick) {
    if (Date.now() - __builderDragAt < 300) return;
    const name = pick.dataset.pick;
    const existing = builderUnits().find(u => u.name === name);
    if (existing) { builderUI.sel = existing.cell; builderPaint(); return; }
    const empty = Array.from({ length: 28 }, (_, i) => i).find(i => !builderBoard[i]);
    if (empty == null) { toast("The board is full — remove a unit first."); return; }
    builderBoard[empty] = { name, stars: 1, items: [] };
    builderUI.sel = empty;
    builderPaint();
    return;
  }
  const cellBtn = e.target.closest("[data-cell]");
  if (cellBtn && cellBtn.closest(".builder-board")) {
    if (Date.now() - __builderDragAt < 300) return;
    const cell = parseInt(cellBtn.dataset.cell, 10);
    if (builderBoard[cell]) { builderUI.sel = cell; builderPaint(); return; }
    if (builderUI.sel != null && builderBoard[builderUI.sel]) {
      builderBoard[cell] = builderBoard[builderUI.sel];
      delete builderBoard[builderUI.sel];
      builderUI.sel = cell;
      builderPaint();
    } else toast("Tap a champion in the picker to add it, or tap a unit on the board first.");
    return;
  }
  const star = e.target.closest("[data-star]");
  if (star && builderUI.sel != null && builderBoard[builderUI.sel]) {
    builderBoard[builderUI.sel].stars = parseInt(star.dataset.star, 10) || 1;
    builderPaint();
    return;
  }
  if (e.target.closest("[data-removeunit]") && builderUI.sel != null) {
    delete builderBoard[builderUI.sel];
    builderUI.sel = null;
    builderPaint();
    return;
  }
  const rmItem = e.target.closest("[data-rmitem]");
  if (rmItem && builderUI.sel != null && builderBoard[builderUI.sel]) {
    builderBoard[builderUI.sel].items.splice(parseInt(rmItem.dataset.rmitem, 10), 1);
    builderPaint();
    return;
  }
  const addItem = e.target.closest("[data-additem]");
  if (addItem && builderUI.sel != null && builderBoard[builderUI.sel]) {
    const u = builderBoard[builderUI.sel];
    if ((u.items || []).length >= 3) { toast("That unit already holds three items."); return; }
    u.items = (u.items || []).concat(addItem.dataset.additem);
    builderPaint();
    return;
  }
  const loadTeam = e.target.closest("[data-loadteam]");
  if (loadTeam) {
    const t = builderSavedTeams().find(x => x.name === loadTeam.dataset.loadteam);
    if (t) {
      builderBoard = builderSanitizeBoard(t.board);
      builderName = t.name;
      builderUI.sel = null;
      const nameInput = $("#builderTeamName"); if (nameInput) nameInput.value = builderName;
      builderPaint();
      toast("Loaded “" + t.name + "”.");
    }
    return;
  }
  const delTeam = e.target.closest("[data-delteam]");
  if (delTeam) {
    const name = delTeam.dataset.delteam;
    if (builderUI.delArm !== name) { builderUI.delArm = name; builderPaint(); return; }
    builderUI.delArm = "";
    try { localStorage.setItem(BUILDER_TEAMS_KEY, JSON.stringify(builderSavedTeams().filter(t => t.name !== name))); } catch (e2) {}
    builderPaint();
    toast("Deleted “" + name + "”.");
  }
});
document.addEventListener("input", e => {
  if (e.target && e.target.id === "builderItemQ") {
    builderUI.itemQ = e.target.value;
    const u = builderUI.sel != null ? builderBoard[builderUI.sel] : null;
    const list = $("#builderItemList");
    if (u && list) list.innerHTML = builderItemListHtml(u);
  }
});

/* Builder drag-place (competitor-improvement pass, 22 Dec 2026):
   pointer drag mirrors the tap semantics exactly — drag a picker unit
   onto an empty hex to place it there; drag a board unit onto an empty
   hex to move it, onto an occupied hex to swap. A plain tap still does
   what it always did: the drag only engages after a real move (>10px),
   and the click that follows a drag is swallowed for the pick/cell
   branches via __builderDragAt. */
let __builderDragAt = 0;
(function builderDragInit() {
  let cand = null, ghost = null, dragging = false;
  const cleanup = () => { if (ghost) ghost.remove(); ghost = null; cand = null; dragging = false; };
  document.addEventListener("pointerdown", e => {
    if (!e.target || !e.target.closest) return;
    const pick = e.target.closest("[data-pick]");
    const cellBtn = e.target.closest(".builder-board [data-cell]");
    if (pick) cand = { kind: "pick", name: pick.dataset.pick, x: e.clientX, y: e.clientY };
    else if (cellBtn && builderBoard[parseInt(cellBtn.dataset.cell, 10)]) cand = { kind: "cell", cell: parseInt(cellBtn.dataset.cell, 10), x: e.clientX, y: e.clientY };
    else cand = null;
  });
  document.addEventListener("pointermove", e => {
    if (!cand) return;
    if (!dragging) {
      if (Math.hypot(e.clientX - cand.x, e.clientY - cand.y) < 10) return;
      dragging = true;
      const name = cand.kind === "pick" ? cand.name : (builderBoard[cand.cell] || {}).name;
      if (!name) { cleanup(); return; }
      ghost = document.createElement("div");
      ghost.className = "drag-ghost";
      const url = safeUrl(champIcon19(name));
      ghost.innerHTML = `${url ? `<img src="${esc(url)}" alt="" width="28" height="28">` : ""}<span>${esc(name)}</span>`;
      document.body.appendChild(ghost);
    }
    ghost.style.left = e.clientX + "px";
    ghost.style.top = e.clientY + "px";
  });
  document.addEventListener("pointerup", e => {
    if (!cand) return;
    const wasDragging = dragging, c = cand;
    cleanup();
    if (!wasDragging) return;
    __builderDragAt = Date.now();
    const el = document.elementFromPoint(e.clientX, e.clientY);
    const cellBtn = el && el.closest ? el.closest(".builder-board [data-cell]") : null;
    if (!cellBtn) return;
    const target = parseInt(cellBtn.dataset.cell, 10);
    if (c.kind === "pick") {
      const existing = builderUnits().find(u => u.name === c.name);
      if (existing) {
        if (existing.cell === target) { builderUI.sel = target; builderPaint(); return; }
        const occ = builderBoard[target];
        builderBoard[target] = builderBoard[existing.cell];
        if (occ) builderBoard[existing.cell] = occ; else delete builderBoard[existing.cell];
        builderUI.sel = target; builderPaint(); return;
      }
      if (builderBoard[target]) { toast("That hex is taken — drag onto an empty hex, or tap the picker to use the first free one."); return; }
      builderBoard[target] = { name: c.name, stars: 1, items: [] };
      builderUI.sel = target; builderPaint(); return;
    }
    if (target === c.cell) { builderUI.sel = target; builderPaint(); return; }
    const occ = builderBoard[target];
    builderBoard[target] = builderBoard[c.cell];
    if (occ) builderBoard[c.cell] = occ; else delete builderBoard[c.cell];
    builderUI.sel = target; builderPaint();
  });
  document.addEventListener("pointercancel", cleanup);
})();

/* ---------- CONDITIONAL LOGIC (B, 21 Dec 2026) ----------
   "I got X — what do I play?" Tap an emblem, artifact, opener unit,
   augment, or the comp that is contested in your lobby, and get the
   comps that fit, with the reason on every card. Everything is derived
   from real comp/catalogue data only: board and carousel items, listed
   traits and augments, early boards, playstyle, pick rate, and the
   catalogue's item stat lines. No invented stats, no augment
   win-rates (that data does not exist), no hidden score — cards are
   ordered by match strength, then the comp's real average placement. */
const COND_KINDS = [
  ["emblem", "🏅 Emblem", "Tap the emblem you got. Comps that already run it come first, then comps listing its trait, then boards with several units of that trait. An emblem holder counts towards the trait."],
  ["artifact", "🗡️ Artifact", "Tap the artifact you got. Artifacts are not listed on comp boards, so matches are calculated from the catalogue stat lines: comps whose carry (or tank) items share the artifact's stats. That is a fit signal, not a measured result."],
  ["components", "🧩 Components", "Tap a component you are holding. Comps whose board or carousel items build from it come first, and each card names the finished item your component makes there. Holding several components? The full Solver below matches them together."],
  ["opener", "🌱 Opener", "Tap a unit your opener is built around. Comps listing it on their early board come first, then comps that only field it on the final board."],
  ["augment", "✨ Augment", "Tap an augment you were offered. Only comps that list that augment are shown — no augment win-rates are shown, because that data does not exist here."],
  ["contested", "⚠️ Contested", "Tap the comp someone else is forcing. You get pivot lines that share its carry or most of its board, so switching costs the fewest units — and a warning when a pivot is contested too."]
];
let condUI = { kind: "emblem", value: "", q: "" };
const COND_STAT_LABEL = { ad: "Attack Damage", ap: "Ability Power", as: "Attack Speed", cr: "Crit Chance", hp: "Health", ar: "Armour", mr: "Magic Resist", mana: "Mana", sv: "Omnivamp", da: "Damage Amp", dr: "Durability" };
function condOptions(kind) {
  const comps = compsForEnv();
  if (kind === "emblem") return (D19.items || []).filter(i => / Emblem$/.test(i.name || ""))
    .map(i => ({ value: i.name, label: i.name, sub: traitDisplayName(resolveTraitName(i.name.replace(/ Emblem$/, ""))) + " trait", icon: itemIcon19(i.name) }))
    .sort((a, b) => a.label.localeCompare(b.label));
  /* No stat lines = no honest fit signal, so those catalogue entries
     are not offered here rather than matched by guessing. */
  if (kind === "artifact") return (D19.items || []).filter(i => itemCategory19(i) === "artifact" && (i.stats || []).length)
    .map(i => ({ value: i.name, label: i.name, sub: (i.stats || []).map(s => COND_STAT_LABEL[s.name] || s.name).join(" · "), icon: itemIcon19(i.name) }))
    .sort((a, b) => a.label.localeCompare(b.label));
  if (kind === "opener") {
    const counts = {};
    comps.forEach(c => [...new Set((c.early || []).map(u => u.unit).filter(Boolean))].forEach(u => { counts[u] = (counts[u] || 0) + 1; }));
    return Object.keys(counts).map(u => ({ value: u, label: u, sub: "opener in " + counts[u] + " comp" + (counts[u] === 1 ? "" : "s"), icon: champIcon19(u), n: counts[u] }))
      .sort((a, b) => (b.n - a.n) || a.label.localeCompare(b.label));
  }
  if (kind === "augment") {
    const counts = {};
    comps.forEach(c => [...new Set(c.augments || [])].forEach(a => { counts[a] = (counts[a] || 0) + 1; }));
    return Object.keys(counts).map(a => ({ value: a, label: a, sub: (augTier19(a) ? augTier19(a) + " · " : "") + "listed by " + counts[a] + " comp" + (counts[a] === 1 ? "" : "s"), aug: true, n: counts[a] }))
      .sort((a, b) => (b.n - a.n) || a.label.localeCompare(b.label));
  }
  if (kind === "components") return components19().map(n => {
    const it = (D19.items || []).find(i => i.name === n);
    return { value: n, label: n, sub: "builds into " + ((it && it.into) || []).slice(0, 3).join(", "), icon: itemIcon19(n) };
  }).sort((a, b) => a.label.localeCompare(b.label));
  return comps.slice()
    .sort((a, b) => ((b.pickRate ?? -1) - (a.pickRate ?? -1)) || a.title.localeCompare(b.title))
    .map(c => ({ value: c.id, label: c.title, sub: hasRealStats(c) ? "pick " + c.pickRate + "% · " + contestedBand(c) : "stats forming", icon: champIcon19(c.carryName || ((c.hex || [])[0] || {}).unit || "") }));
}
function condBoardItems(c) { return [...new Set((c.hex || []).flatMap(h => h.items || []))]; }
function condResults(kind, value) {
  const comps = compsForEnv();
  const out = [];
  if (kind === "contested") {
    const target = comps.find(c => c.id === value) || compById(value);
    if (!target) return out;
    let pivots = pivotCompList(target);
    if (!pivots.length) {
      const mine = new Set(target.coreUnits || []);
      pivots = comps.filter(o => o.id !== target.id)
        .map(o => ({ o, shared: (o.coreUnits || []).filter(u => mine.has(u)).length, sameCarry: !!(o.carryName && o.carryName === target.carryName) }))
        .filter(x => x.shared >= 2)
        .sort((a, b) => (b.shared - a.shared) || ((a.o.avgPlacement ?? 99) - (b.o.avgPlacement ?? 99)))
        .slice(0, 6);
    }
    pivots.forEach(({ o, shared, sameCarry }) => out.push({
      c: o, strength: shared + (sameCarry ? 3 : 0),
      reasons: [sameCarry ? "same carry (" + o.carryName + ") — your items still fit" : shared + " shared core units with " + target.title]
    }));
    return out.sort((a, b) => (b.strength - a.strength) || ((a.c.avgPlacement ?? 99) - (b.c.avgPlacement ?? 99)));
  }
  comps.forEach(c => {
    const boardItems = condBoardItems(c);
    const reasons = [];
    let strength = 0;
    if (kind === "emblem") {
      const trait = resolveTraitName(value.replace(/ Emblem$/, ""));
      const listed = (c.traits || []).find(t => normKey(t.replace(/^\d+\s+/, "")) === normKey(trait));
      const traitUnits = (c.hex || []).filter(h => ((champDetails19(h.unit) || {}).traits || []).some(t => normKey(t) === normKey(trait))).map(h => h.unit);
      if (boardItems.includes(value)) { strength = 4; reasons.push(value + " is already on this board"); }
      else if ((c.carousel || []).includes(value)) { strength = 3; reasons.push(value + " is in its carousel priority"); }
      else if (listed) { strength = 2; reasons.push("lists " + listed.replace(/^\d+\s+/, m => m) + " — an emblem holder counts towards it"); }
      else if (traitUnits.length >= 2) { strength = 1; reasons.push(traitUnits.length + " board units have " + traitDisplayName(trait) + " (" + traitUnits.join(", ") + ")"); }
      if (strength && traitUnits.length) reasons.push(traitUnits.length + " " + traitDisplayName(trait) + " unit" + (traitUnits.length === 1 ? "" : "s") + " on the board");
    } else if (kind === "artifact") {
      const art = (D19.items || []).find(i => i.name === value);
      const artStats = new Set(((art && art.stats) || []).map(s => s.name));
      if (boardItems.includes(value)) { strength = 99; reasons.push(value + " is on this board"); }
      else if ((c.carousel || []).includes(value)) { strength = 98; reasons.push(value + " is in its carousel priority"); }
      else if (artStats.size) {
        const offensive = ["ad", "ap", "as", "cr", "mana"].some(s => artStats.has(s));
        const defensive = ["hp", "ar", "mr", "dr"].some(s => artStats.has(s));
        const holders = (c.hex || []).filter(h => (h.items || []).length)
          .map(h => {
            const stats = new Set((h.items || []).flatMap(n => (((D19.items || []).find(i => i.name === n) || {}).stats || []).map(s => s.name)));
            const shared = [...artStats].filter(s => stats.has(s));
            const isCarry = !!(h.carry || h.unit === c.carryName);
            const isTank = !isCarry && (h.row ?? 9) <= 1;
            return { h, shared, isCarry, holderStats: stats.size, fitsRole: (offensive && isCarry) || (defensive && isTank) };
          })
          .filter(x => x.shared.length && x.fitsRole)
          .sort((a, b) => ((b.isCarry - a.isCarry) || (b.shared.length - a.shared.length) || ((b.shared.length / b.holderStats) - (a.shared.length / a.holderStats))));
        const best = holders[0];
        if (best) {
          /* Ordering only (never shown as a score): more shared stats,
             on the carry, covering more of that holder's item profile. */
          strength = best.shared.length * 10 + (best.isCarry ? 5 : 0) + Math.round(10 * best.shared.length / Math.max(1, best.holderStats));
          reasons.push("shares " + best.shared.map(s => COND_STAT_LABEL[s] || s).join(" + ") + " with " + best.h.unit + "'s board items (" + (best.h.items || []).join(", ") + ")");
        }
      }
    } else if (kind === "opener") {
      const early = (c.early || []).map(u => u.unit);
      if (early.includes(value)) { strength = 3; reasons.push("listed opener — early board: " + [...new Set(early)].join(", ")); }
      else if ((c.coreUnits || []).includes(value) || (c.hex || []).some(h => h.unit === value)) { strength = 1; reasons.push("fields " + value + " on the final board (not a listed opener)"); }
      if (strength) reasons.push(c.playstyle || "playstyle not stated");
    } else if (kind === "augment") {
      if ((c.augments || []).includes(value)) { strength = 1; reasons.push("lists " + value + " among its augments"); }
    } else if (kind === "components") {
      const buildable = [...new Set([...condBoardItems(c), ...(c.carousel || [])].filter(n => {
        const it = (D19.items || []).find(i => i.name === n);
        return it && (it.combine || []).includes(value);
      }))];
      if (buildable.length) { strength = buildable.length; reasons.push("your " + value + " builds " + buildable.join(", ") + " here"); }
    }
    if (strength > 0) out.push({ c, strength, reasons });
  });
  return out.sort((a, b) => (b.strength - a.strength) || ((a.c.avgPlacement ?? 99) - (b.c.avgPlacement ?? 99)) || a.c.title.localeCompare(b.c.title));
}
function condCardHtml({ c, reasons }) {
  const band = contestedBand(c);
  const pivots = (band === "Very contested" || band === "Contested") ? pivotCompList(c) : [];
  return `<div class="comp-card cond-card">
    <div class="comp-top"><b><a href="#/comp/${encodeURIComponent(c.id)}" style="color:var(--text)">${esc(c.title)}</a></b>${tierPill(c.tier)}</div>
    <div class="comp-meta">${esc(c.playstyle || "")} · ${hasRealStats(c) ? "avg " + esc(String(c.avgPlacement)) + " · top 4 " + esc(String(c.top4Rate)) + "% · pick " + esc(String(c.pickRate)) + "% · " + esc(fmtNum(c.games)) + " games (" + esc(sampleBand(c)) + ") · " + esc(compPatchLabel(c)) : "stats forming"}</div>
    <div class="comp-meta"><b>Why:</b> ${esc(reasons.join(" · "))} <span class="pill">Calculated</span></div>
    ${band === "Very contested" || band === "Contested"
      ? `<div class="comp-meta cond-warn">⚠️ ${esc(band)} (from pick rate)${pivots.length ? " — avoid forcing it; pivot: " + esc(pivots.map(x => x.o.title).join(" · ")) : " — no close pivot listed; play for top four rather than rolling to zero"}</div>`
      : `<div class="comp-meta">Contested: ${esc(band)}</div>`}
    ${compRosterHtml(c)}
    <div class="btn-row" style="margin-bottom:0"><a class="btn teal-o" href="#/comp/${encodeURIComponent(c.id)}">Open comp</a></div>
    ${copyCodeBtnHtml(c, "finder-copy")}
  </div>`;
}
function condResultsHtml() {
  const { kind, value } = condUI;
  if (!value) return `<p class="muted small">Tap one above and the fitting comps appear here, best fit first.</p>`;
  const label = kind === "contested" ? ((compById(value) || {}).title || value) : value;
  const results = condResults(kind, value);
  let head = "";
  if (kind === "contested") {
    const t = compById(value);
    head = `<div class="notice cond-avoid">⚠️ Avoid forcing <b>${esc(label)}</b>${t && hasRealStats(t) ? " — " + esc(contestedBand(t).toLowerCase()) + " at " + esc(String(t.pickRate)) + "% pick rate" : ""}. Pivot to a line below instead; they share its carry or most of its board.</div>`;
  }
  if (kind === "opener") {
    head += `<div class="notice">Framed for your opener: these lines field <b>${esc(label)}</b> early. The stats on each card are the comp's overall ranked numbers for the patch shown — the data does not split stats by game phase, so no opener-only figures are invented.</div>`;
  }
  if (kind === "components") {
    head += `<div class="notice">Framed for your bench: each card names the finished item your <b>${esc(label)}</b> builds on that board. Ordered by how many of the comp's items it makes, then real average placement.</div>`;
  }
  if (!results.length) {
    return head + `<div class="empty">No ${env === "pbe" ? "PBE" : "LIVE"} comp in the data fits ${esc(label)} yet${kind === "augment" && env === "pbe" ? " — PBE comps carry no augment lists, so augment matches cannot show here" : ""}. Nothing is invented to fill the gap — try another tab, or tick everything you have below.</div>`;
  }
  const shown = results.slice(0, 12);
  return head + `<p class="muted small" style="margin-bottom:10px">${kind === "artifact" ? "Best fits for" : results.length + " comp" + (results.length === 1 ? "" : "s") + " fit"} <b>${esc(label)}</b>${results.length > shown.length ? " — showing the best " + shown.length : ""}, ordered by match strength then real average placement (${env === "pbe" ? "PBE" : "LIVE"}).</p>
  <div class="comp-grid">${shown.map(condCardHtml).join("")}</div>`;
}
function condOptionsHtml() {
  const q = condUI.q.trim().toLowerCase();
  let list = condOptions(condUI.kind);
  if (q) list = list.filter(o => o.label.toLowerCase().includes(q) || (o.sub || "").toLowerCase().includes(q));
  list = list.slice().sort((a, b) => ((b.value === condUI.value) - (a.value === condUI.value)));
  const shown = list.slice(0, 60);
  if (!shown.length) return `<p class="muted small">${condUI.kind === "augment" && env === "pbe" ? "PBE comps carry no augment lists, so there is nothing to tap here yet." : "Nothing matches that search."}</p>`;
  return `<div class="tag-row finder-chips cond-chips">${shown.map(o => `<button type="button" class="item-chip${o.value === condUI.value ? " have-on" : ""}" data-condvalue="${esc(o.value)}" aria-pressed="${o.value === condUI.value}" title="${esc(o.label)}${o.sub ? " · " + esc(o.sub) : ""}">${o.aug ? augThumbHtml(o.label) : thumbHtml(o.icon, o.label)}${esc(o.label)}${o.sub ? `<span class="cond-sub">${esc(o.sub)}</span>` : ""}</button>`).join("")}</div>
  ${list.length > shown.length ? `<p class="muted small">Showing ${shown.length} of ${list.length} — search to narrow the list.</p>` : ""}`;
}
function condHtml() {
  const kindMeta = COND_KINDS.find(k => k[0] === condUI.kind) || COND_KINDS[0];
  return `<section class="card cond-box" id="condBox" aria-label="Conditional comp logic">
    <h2 style="margin-top:0">🎯 I got… what do I play?</h2>
    <div class="chips cond-tabs" role="tablist" aria-label="What did you get?">
      ${COND_KINDS.map(([k, label]) => `<button type="button" class="chip${condUI.kind === k ? " on" : ""}" data-condkind="${k}" aria-pressed="${condUI.kind === k}">${label}</button>`).join("")}
    </div>
    <p class="muted small">${esc(kindMeta[2])}</p>
    <input class="search" type="search" id="condQ" placeholder="Search…" value="${esc(condUI.q)}" autocomplete="off" aria-label="Search options">
    <div id="condOptions">${condOptionsHtml()}</div>
    <div id="condResults">${condResultsHtml()}</div>
  </section>`;
}
function condPaint() {
  const box = $("#condBox");
  if (!box) return;
  box.outerHTML = condHtml();
  condBindSearch();
}
function condBindSearch() {
  const input = $("#condQ");
  if (!input) return;
  input.addEventListener("input", e => {
    condUI.q = e.target.value;
    const list = $("#condOptions");
    if (list) list.innerHTML = condOptionsHtml();
  });
}
document.addEventListener("click", e => {
  const tab = e.target && e.target.closest ? e.target.closest("[data-condkind]") : null;
  if (tab) { condUI.kind = tab.dataset.condkind; condUI.value = ""; condUI.q = ""; condPaint(); return; }
  const chip = e.target && e.target.closest ? e.target.closest("[data-condvalue]") : null;
  if (chip) { condUI.value = condUI.value === chip.dataset.condvalue ? "" : chip.dataset.condvalue; condPaint(); }
});

/* ---------- COMP FINDER ---------- */
let finderUI = { units: [], items: [], augs: [], traits: [], comps: [], contested: false, q: { units: "", items: "", augs: "", traits: "", comps: "" } };
try {
  const f = JSON.parse(localStorage.getItem(FINDER_KEY) || "null");
  if (f) { ["units", "items", "augs", "traits", "comps"].forEach(k => { if (Array.isArray(f[k])) finderUI[k] = f[k]; }); finderUI.contested = !!f.contested; }
} catch (e) {}
function finderSave() {
  try {
    localStorage.setItem(FINDER_KEY, JSON.stringify({ units: finderUI.units, items: finderUI.items, augs: finderUI.augs, traits: finderUI.traits, comps: finderUI.comps, contested: finderUI.contested }));
  } catch (e) {}
}
function finderOptions(kind) {
  if (kind === "units") return d19Champs().slice().sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name))
    .map(c => ({ name: c.name, sub: c.cost + "-cost", icon: champIcon19(c.name) }));
  if (kind === "items") return (D19.items || []).slice().sort((a, b) => a.name.localeCompare(b.name))
    .map(it => ({ name: it.name, sub: ITEM_CAT_LABEL[itemCategory19(it)] || "", icon: itemIcon19(it.name) }));
  if (kind === "augs") return (D19.augments || []).slice().sort((a, b) => a.name.localeCompare(b.name))
    .map(a => ({ name: a.name, sub: a.tier || "", icon: augIcon19(a.name), aug: true }));
  if (kind === "comps") return components19().slice().sort().map(n => ({ name: n, sub: "component", icon: itemIcon19(n) }));
  return d19Traits().map(t => ({ name: t, label: traitDisplayName(t), sub: traitBreakpointSummary(t), icon: traitIcon19(t) }));
}
function finderListHtml(kind) {
  const q = (finderUI.q[kind] || "").trim().toLowerCase();
  const selected = new Set(finderUI[kind]);
  let list = finderOptions(kind);
  if (q) list = list.filter(o => o.name.toLowerCase().includes(q) || (o.label || "").toLowerCase().includes(q));
  list.sort((a, b) => (selected.has(b.name) - selected.has(a.name)) || a.name.localeCompare(b.name));
  const shown = list.slice(0, 60);
  if (!shown.length) return `<p class="muted small">Nothing matches that search.</p>`;
  return `<div class="tag-row finder-chips">${shown.map(o => `<button type="button" class="item-chip${selected.has(o.name) ? " have-on" : ""}" data-fkind="${kind}" data-fname="${esc(o.name)}" aria-pressed="${selected.has(o.name)}" title="${esc(o.name)}${o.sub ? " · " + esc(o.sub) : ""}">${o.aug ? augThumbHtml(o.name) : thumbHtml(o.icon, o.name)}${esc(o.label || o.name)}</button>`).join("")}</div>
    ${list.length > shown.length ? `<p class="muted small">Showing ${shown.length} of ${list.length} — search to narrow the list. Selected ones always come first.</p>` : ""}`;
}
function finderSelectorHtml(kind, title, desc, placeholder) {
  /* Every option section starts collapsed; tap the heading to open it.
     The finder-sec-<kind> class lets the phone layout re-order the
     sections by usefulness (units, components, items, augments, traits)
     without touching the desktop two-column DOM order. */
  return `<details class="card finder-section finder-sec-${kind}">
    <summary>${esc(title)} <span class="pill" id="finderCount-${kind}">${finderUI[kind].length} selected</span></summary>
    <p class="meta">${esc(desc)}</p>
    <input class="search" type="search" data-fq="${kind}" placeholder="${esc(placeholder)}" value="${esc(finderUI.q[kind])}" autocomplete="off" style="margin-top:10px">
    <div id="finderList-${kind}">${finderListHtml(kind)}</div>
  </details>`;
}
/* The Solver ranking, shared by the results list and the phone
   jump bar (finderJumpPaint). Same overlap order as always — this
   extraction changes no ranking, it just lets both surfaces read
   one computation. finderLastSummary is refreshed on every call. */
let finderLastSummary = { total: 0, count: 0, top: null };
function finderScored() {
  const owned = {
    units: new Set(finderUI.units), items: new Set(finderUI.items),
    augs: new Set(finderUI.augs), traits: new Set(finderUI.traits),
    comps: new Set(finderUI.comps || [])
  };
  const total = owned.units.size + owned.items.size + owned.augs.size + owned.traits.size + owned.comps.size;
  if (!total) return { total: 0, scored: [] };
  const scored = compsForEnv().map(c => {
    const boardUnits = (c.hex || []).map(h => h.unit);
    const boardItems = Array.from(new Set((c.hex || []).flatMap(h => h.items || [])));
    const compTraits = (c.traits || []).map(t => resolveTraitName(t.replace(/^\d+\s+/, "")));
    const mUnits = boardUnits.filter(u => owned.units.has(u) || owned.units.has((champDetails19(u) || {}).name));
    const mItems = boardItems.filter(i => owned.items.has(i));
    const mCarousel = (c.carousel || []).filter(i => owned.items.has(i));
    const mAugs = (c.augments || []).filter(a => owned.augs.has(a));
    const mTraits = compTraits.filter(t => owned.traits.has(t));
    const compRecipes = boardItems.concat(c.carousel || []).flatMap(n => {
      const it = (D19.items || []).find(x => x.name === n);
      return it ? (it.combine || []) : [];
    });
    const mCompItems = [...new Set(boardItems.concat(c.carousel || []).filter(n => {
      const it = (D19.items || []).find(x => x.name === n);
      return it && (it.combine || []).some(x => owned.comps.has(x));
    }))];
    const mComps = Array.from(new Set(compRecipes.filter(n => owned.comps.has(n))));
    const need = (c.coreUnits || boardUnits).filter(u => !owned.units.has(u) && !owned.units.has((champDetails19(u) || {}).name));
    return { c, boardUnits, boardItems, mUnits, mItems, mCarousel, mAugs, mTraits, mComps, mCompItems, need };
  }).filter(x => x.mUnits.length + x.mItems.length + x.mAugs.length + x.mTraits.length + x.mComps.length > 0)
    .sort((a, b) =>
      (finderUI.contested ? ((contestedBand(a.c) === "Very contested") - (contestedBand(b.c) === "Very contested")) : 0) ||
      (b.mUnits.length - a.mUnits.length) ||
      (b.mComps.length - a.mComps.length) ||
      (b.mItems.length - a.mItems.length) ||
      (b.mAugs.length - a.mAugs.length) ||
      (b.mTraits.length - a.mTraits.length) ||
      ((a.c.avgPlacement ?? 99) - (b.c.avgPlacement ?? 99)) ||
      a.c.title.localeCompare(b.c.title));
  return { total, scored };
}
function finderResultsHtml() {
  const { total, scored } = finderScored();
  finderLastSummary = { total, count: scored.length, top: scored.length ? scored[0].c.title : null };
  if (!total) return `<div class="empty">What do I play? Tick what your spot already has — early units, components, items or augments — and several lines will be ranked by overlap, never one dictated answer.</div>`;
  if (!scored.length) return `<div class="empty">No ${env === "pbe" ? "PBE" : "LIVE"} comp overlaps with that selection yet.</div>`;
  const shown = scored.slice(0, 20);
  const augDataMissing = !compsForEnv().some(c => (c.augments || []).length);
  return `<p class="muted small" style="margin-bottom:10px">Several lines to consider, ranked by units matched, then components that build into the board, board items, augments and listed traits — plain overlap counts, no hidden score and no fake win % (overlap is Calculated; comp stats keep their Match sample label).${finderUI.contested ? " Very contested lines are pushed down because you said your line is taken." : ""} Showing ${shown.length} of ${scored.length} comps with at least one match (${env === "pbe" ? "PBE" : "LIVE"}).${augDataMissing ? " Augment lists are not in this environment's comp data, so augment matches cannot show here." : ""}</p>
  <div class="comp-grid">${shown.map(({ c, boardUnits, boardItems, mUnits, mItems, mCarousel, mAugs, mTraits, mComps, mCompItems, need }, idx) => `
    <div class="comp-card${idx === 0 ? " rb-best-fit" : ""}">
      <div class="comp-top"><b><a href="#/comp/${encodeURIComponent(c.id)}" style="color:var(--text)">${esc(c.title)}</a></b>${tierPill(c.tier)}</div>
      <div class="rb-fit-row">${finderFitBadge(c, idx)}</div>
      <div class="comp-meta">${esc(c.playstyle || "")} · ${hasRealStats(c) ? `avg ${esc(String(c.avgPlacement))} · top 4 ${esc(String(c.top4Rate))}% · win ${esc(String(c.winRate))}% · pick ${esc(String(c.pickRate))}%` : "stats forming"}</div>
      <div class="comp-meta trust-line">${esc(compTrustText(c))}</div>
      <div class="comp-meta"><b style="color:var(--gold)">${mUnits.length} of ${boardUnits.length} units</b> · ${mComps.length} component${mComps.length === 1 ? "" : "s"} that build in · ${mItems.length} of ${boardItems.length} board items · ${mAugs.length} augment${mAugs.length === 1 ? "" : "s"} · ${mTraits.length} listed trait${mTraits.length === 1 ? "" : "s"} · Contested: ${esc(contestedBand(c))}</div>
      <div class="comp-meta"><b>Why it fits:</b> ${esc([mUnits.length ? "you own " + mUnits.length + " of its units" : "", mCompItems.length ? "your components build " + mCompItems.join(", ") : "", mItems.length ? "you hold " + mItems.length + " board item" + (mItems.length === 1 ? "" : "s") : "", mAugs.length ? "augment match" : ""].filter(Boolean).join(" · ") || "trait overlap")} <span class="pill">Calculated</span></div>
      ${mComps.length ? `<div class="comp-meta">Your components (${esc(mComps.join(", "))}) build into: ${esc(mCompItems.join(", ") || "this board")}</div>` : ""}
      ${need.filter(n => isUnlockable(n)).length ? `<div class="comp-meta">🔓 Unlock warning: ${esc(need.filter(n => isUnlockable(n)).map(n => { const u = unlockFor(n); return n + " (" + u.condition + (u.level ? " Level " + u.level + " required." : " No level gate.") + ")"; }).join(" · "))}</div>` : ""}
      ${contestedBand(c) === "Very contested" || contestedBand(c) === "Contested" ? `<div class="comp-meta">⚠️ Contested (${esc(contestedBand(c).toLowerCase())}, from pick rate)${pivotCompList(c).length ? " — pivot: " + esc(pivotCompList(c).map(x => x.o.title).join(" · ")) : ""}</div>` : (pivotCompList(c).length ? `<div class="comp-meta">Pivot if taken: ${esc(pivotCompList(c).map(x => x.o.title).join(" · "))}</div>` : "")}
      ${mUnits.length ? `<div class="comp-meta">Units you have: ${esc(mUnits.join(", "))}</div>` : ""}
      ${mItems.length ? `<div class="comp-meta">Board items you have: ${esc(mItems.join(", "))}</div>` : ""}
      ${mCarousel.length ? `<div class="comp-meta">Carousel priority you have: ${esc(mCarousel.join(", "))}</div>` : ""}
      ${mAugs.length ? `<div class="comp-meta">Augments you have: ${esc(mAugs.join(", "))}</div>` : ""}
      ${mTraits.length ? `<div class="comp-meta">Listed traits you picked: ${esc(mTraits.map(traitDisplayName).join(", "))}</div>` : ""}
      ${need.length ? `<div class="comp-meta">Still need: ${esc(need.join(", "))}</div>` : `<div class="comp-meta">You have every core unit.</div>`}
      ${compRosterHtml(c)}
      <div class="btn-row" style="margin-bottom:0">
        <a class="btn teal-o" href="#/comp/${encodeURIComponent(c.id)}">Open comp</a>
        <a class="btn ghost" href="#/builder/comp/${encodeURIComponent(c.id)}">🧩 Builder</a>
      </div>
      ${copyCodeBtnHtml(c, "finder-copy")}
    </div>`).join("")}</div>`;
}
/* Solver verdicts (22 Dec 2026): rank 1 is BEST FIT; a comp whose real
   avg placement sits past the site's own B/C band (> 4.68, the C-tier
   line used on the Comps page) is AVOID with the number as the reason;
   very contested lines are AVOID too. Everything else shown is
   ALSO WORKS. No invented scores — overlap order + real stats only. */
function finderFitBadge(c, idx) {
  if (contestedBand(c) === "Very contested") return `<span class="rb-fit avoid">⚠ AVOID — very contested (pick ${esc(String(c.pickRate))}%)</span>`;
  if (idx === 0) return `<span class="rb-fit best">★ BEST FIT</span>`;
  if (hasRealStats(c) && Number(c.avgPlacement) > 4.68) return `<span class="rb-fit avoid">⚠ AVOID — weaker board, avg ${esc(String(c.avgPlacement))}</span>`;
  return idx < 3 ? `<span class="rb-fit also">ALSO WORKS</span>` : "";
}
/* Picked strip: what the player has tapped, with locked units flagged
   with their exact quest so a locked pick is never a surprise. */
function finderPickedHtml() {
  const picks = []
    .concat(finderUI.units.map(n => ({ n, kind: "unit" })))
    .concat(finderUI.comps.map(n => ({ n, kind: "component" })))
    .concat(finderUI.items.map(n => ({ n, kind: "item" })))
    .concat(finderUI.augs.map(n => ({ n, kind: "augment" })))
    .concat(finderUI.traits.map(n => ({ n, kind: "trait" })));
  if (!picks.length) return `<div class="picked"><span class="muted small">Nothing picked yet — tap units and components below.</span></div>`;
  return `<div class="picked" aria-label="Your picks">${picks.map(p => {
    const u = p.kind === "unit" ? unlockFor(p.n) : null;
    return `<span class="pickslot filled" title="${esc(p.n)}${u ? " — locked: " + esc(u.condition) : ""}">${p.kind === "unit" ? faceHtml(champIcon19(p.n), p.n, COST[(D19.championCosts && D19.championCosts[p.n]) || 3] || "c1") : thumbHtml(p.kind === "augment" ? augIcon19(p.n) : itemIcon19(p.n), p.n)}${u ? `<span class="pick-lock" title="Locked — quest: ${esc(u.condition)}${u.level ? " · Level " + esc(String(u.level)) + " required" : ""}">🔓</span>` : ""}<span class="pick-name">${esc(p.n)}</span></span>`;
  }).join("")}</div>
  ${picks.filter(p => p.kind === "unit" && unlockFor(p.n)).map(p => { const u = unlockFor(p.n); return `<p class="comp-meta">🔓 <b>${esc(p.n)}</b> is locked — ${esc(u.condition)}${u.level ? " Level " + esc(String(u.level)) + " required." : " No level gate."}</p>`; }).join("")}`;
}
function finderPaint() {
  ["units", "items", "augs", "traits", "comps"].forEach(kind => {
    const list = $("#finderList-" + kind);
    if (list) list.innerHTML = finderListHtml(kind);
    const count = $("#finderCount-" + kind);
    if (count) count.textContent = finderUI[kind].length + " selected";
  });
  const results = $("#finderResults");
  if (results) results.innerHTML = finderResultsHtml();
  const picked = $("#finderPicked");
  if (picked) picked.innerHTML = finderPickedHtml();
  finderJumpPaint();
  finderSave();
}
/* Phone jump bar (22 Dec 2026): on a phone the ranked results sit far
   below the pickers, so picking gave no visible feedback. This slim
   bar floats above the bottom nav once anything is picked and names
   the current best fit; its button jumps straight to the results.
   It is display:none at desktop widths (CSS), so desktop is untouched. */
function finderJumpPaint() {
  const bar = $("#finderJump");
  if (!bar) return;
  const s = finderLastSummary;
  if (s.total > 0 && s.count > 0 && s.top) {
    bar.innerHTML = `<span class="fj-text">★ <b>${esc(s.top)}</b> · ${s.count} match${s.count === 1 ? "" : "es"} · ${s.total} pick${s.total === 1 ? "" : "s"}</span><button type="button" class="fj-btn" data-fjump>Best matches ↓</button>`;
    bar.hidden = false;
  } else {
    bar.hidden = true;
    bar.innerHTML = "";
  }
}
/* On phones the "I got…" quick picker is a whole second tool stacked
   above the Solver — it pushed the picked strip and the first picker
   past the first screen. There it starts collapsed behind its own
   heading (the site's collapsed-by-default rule); desktop renders it
   open exactly as before. Decided at render time from the width. */
function condWrappedHtml() {
  const inner = condHtml();
  if (window.matchMedia && window.matchMedia("(max-width: 899px)").matches) {
    return `<details class="card cond-details"><summary>🎯 I got… what do I play? <span class="muted small">— quick pick</span></summary>${inner}</details>`;
  }
  return inner;
}
function renderFinder() {
  $("#view").innerHTML = `
  <section class="finder-view">
    <p><a href="#/comps">Comps</a> · <a href="#/builder">Team builder</a></p>
    <h1>Solver — what do I play?</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · Tick your early units, components, items and augments and several lines are ranked by plain overlap — units first, then components that build into the board. You choose; nothing here reads your live game.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""}</p>
    ${envMirrorLineHtml()}
    ${condWrappedHtml()}
    <div id="finderPicked">${finderPickedHtml()}</div>
    <div id="finderJump" class="finder-jump" hidden></div>
    <h2>Fine-tune with everything you have</h2>
    <p class="muted small">Tick units, components, items, augments and traits together for a full overlap ranking.</p>
    <p><button type="button" class="fav-toggle" id="finderClear">✕ Clear selection</button>
    <button type="button" class="fav-toggle${finderUI.contested ? " on" : ""}" id="finderContested" aria-pressed="${!!finderUI.contested}">${finderUI.contested ? "✓ " : ""}Someone else is playing my line</button></p>
    <div class="builder-layout">
      <div>
        ${finderSelectorHtml("units", "Units you own", "Champions on your board or bench.", "Search champions…")}
        ${finderSelectorHtml("traits", "Traits you are aiming for", "Matched against the traits each comp lists.", "Search traits…")}
      </div>
      <div>
        ${finderSelectorHtml("comps", "Components you hold", "Matched against the recipes of each comp's board and carousel items — your components are the direction signal.", "Search components…")}
        ${finderSelectorHtml("items", "Items you own", "Completed items count; board items and carousel priority are reported separately.", "Search items…")}
        ${finderSelectorHtml("augs", "Augments you have", "Matched against each comp's listed augments.", "Search augments…")}
      </div>
    </div>
    <h2>Best matches</h2>
    <div id="finderResults">${finderResultsHtml()}</div>
  </section>`;
  $$("[data-fq]").forEach(input => input.addEventListener("input", e => {
    const kind = e.target.dataset.fq;
    finderUI.q[kind] = e.target.value;
    const list = $("#finderList-" + kind);
    if (list) list.innerHTML = finderListHtml(kind);
  }));
  condBindSearch();
  finderJumpPaint();
  $("#finderClear").addEventListener("click", () => {
    finderUI.units = []; finderUI.items = []; finderUI.augs = []; finderUI.traits = []; finderUI.comps = []; finderUI.contested = false;
    renderFinder();
  });
  $("#finderContested").addEventListener("click", () => {
    finderUI.contested = !finderUI.contested;
    renderFinder();
  });
}
document.addEventListener("click", e => {
  const chip = e.target && e.target.closest ? e.target.closest("[data-fkind]") : null;
  if (!chip) return;
  const kind = chip.dataset.fkind, name = chip.dataset.fname;
  const arr = finderUI[kind];
  if (!arr) return;
  const i = arr.indexOf(name);
  if (i >= 0) arr.splice(i, 1); else arr.push(name);
  finderPaint();
});
document.addEventListener("click", e => {
  const btn = e.target && e.target.closest ? e.target.closest("[data-fjump]") : null;
  if (!btn) return;
  const r = $("#finderResults");
  if (r) r.scrollIntoView({ behavior: "smooth", block: "start" });
});

/* ---------- PLAYER LOOKUP (Riot ID) ----------
   Live lookups go through our own server backend (server/player_api.py),
   which calls the official Riot API with a server-side key and caches
   aggressively — the key never reaches the browser. When no key is
   configured on the server the backend answers 503 not_configured and
   this page shows the notice below instead of any player data. Nothing
   here is faked: no rank, placements or comps are shown unless the
   backend returned them. */
/* Saved Riot ID ("my Riot ID") — local storage on this device only.
   There are no user accounts, so it never leaves the browser except
   when the visitor runs a lookup with it. Same validation the old
   per-account form used: game name 3-16 letters/numbers/spaces,
   tagline 3-5 letters/numbers, one of the known regions. */
const MY_RIOT_KEY = "tfh-my-riot-id-v1";
function myRiotId() {
  try {
    const v = JSON.parse(localStorage.getItem(MY_RIOT_KEY) || "null");
    if (v && v.gameName && v.tagLine && PLAYER_REGIONS.includes(v.region)) return v;
  } catch (e) {}
  return null;
}
function validateRiotId(gameName, tagLine, region) {
  const g = String(gameName || "").trim();
  const tg = String(tagLine || "").trim();
  const r = String(region || "").trim().toUpperCase();
  if (g.length < 3 || g.length > 16) return "Game name must be 3–16 characters.";
  if (!/^[A-Za-z0-9 ]+$/.test(g)) return "Game name may only use letters, numbers and spaces.";
  if (tg.length < 3 || tg.length > 5 || !/^[A-Za-z0-9]+$/.test(tg)) return "Tagline must be 3–5 letters or numbers (the part after the #).";
  if (!PLAYER_REGIONS.includes(r)) return "Pick a region.";
  return null;
}
function myRiotFormHtml(acct) {
  return `<div class="card"><h3>${acct ? "Edit my Riot ID" : "Save my Riot ID"}</h3>
  <form id="myRiotForm" class="contact-form">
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
    ${acct ? `<button class="btn ghost" type="button" id="myRiotCancel">Cancel</button>` : ""}
    <p class="muted small">Saved on this device only — there are no user accounts, so it does not follow you to another device or browser.</p>
    <div id="myRiotError"></div>
  </form></div>`;
}
function renderMyRiotId(editing) {
  const host = $("#myRiotBox");
  if (!host) return;
  const acct = myRiotId();
  if (!acct || editing) {
    host.innerHTML = myRiotFormHtml(editing ? acct : null);
    $("#myRiotForm").addEventListener("submit", e => {
      e.preventDefault();
      const fd = new FormData(e.target);
      const g = (fd.get("gameName") || "").toString().trim();
      const tg = (fd.get("tag") || "").toString().trim();
      const r = (fd.get("region") || "EUW").toString().trim().toUpperCase();
      const err = validateRiotId(g, tg, r);
      if (err) { $("#myRiotError").innerHTML = `<div class="notice">${esc(err)}</div>`; return; }
      try { localStorage.setItem(MY_RIOT_KEY, JSON.stringify({ gameName: g, tagLine: tg, region: r })); } catch (e2) {}
      toast("Riot ID saved on this device");
      renderMyRiotId(false);
    });
    const cancel = $("#myRiotCancel");
    if (cancel) cancel.addEventListener("click", () => renderMyRiotId(false));
    return;
  }
  host.innerHTML = `<div class="card teal-border"><h3>🔗 My Riot ID</h3>
    <p class="kv"><b>${esc(acct.gameName)}#${esc(acct.tagLine)}</b> · ${esc(acct.region)}</p>
    <p class="meta">Your Riot ID is saved on this device only. Player lookup is switched off, so it is never sent anywhere.</p>
    <div class="btn-row"><button class="btn ghost" id="myRiotEdit">Edit</button><button class="btn ghost" id="myRiotRemove">Remove</button></div></div>`;
  $("#myRiotEdit").addEventListener("click", () => renderMyRiotId(true));
  let armed = false;
  const rm = $("#myRiotRemove");
  rm.addEventListener("click", () => {
    if (!armed) { armed = true; rm.textContent = "Tap again to confirm removal"; return; }
    try { localStorage.removeItem(MY_RIOT_KEY); } catch (e) {}
    toast("Saved Riot ID removed from this device");
    renderMyRiotId(false);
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
    return { title: p.title, live: l.avgPlacement, pbe: p.avgPlacement, liveGames: l.games, pbeGames: p.games, delta: +(p.avgPlacement - l.avgPlacement).toFixed(2) };
  }).filter(Boolean).sort((a, b) => Math.abs(b.delta) - Math.abs(a.delta));
  if (!rows.length) return `<p class="muted small">No comp appears in both LIVE and PBE yet, so no diff can be computed.</p>`;
  return `<table class="dtable"><thead><tr><th>Comp</th><th>LIVE avg (games)</th><th>PBE avg (games)</th><th>Difference</th></tr></thead><tbody>
    ${rows.slice(0, 12).map(r => `<tr><td><b>${esc(r.title)}</b></td><td>${r.live} (${esc(fmtNum(r.liveGames))})</td><td>${r.pbe} (${esc(fmtNum(r.pbeGames))})</td><td>${r.delta < 0 ? Math.abs(r.delta).toFixed(2) + " better avg place on PBE" : r.delta > 0 ? r.delta.toFixed(2) + " worse avg place on PBE" : "Same"}</td></tr>`).join("")}
  </tbody></table>
  <p class="muted small" style="margin-top:8px">PBE numbers come from PBE games; LIVE numbers from ranked games. A comp can look stronger on PBE simply because PBE lobbies play differently — treat the diff as a signal, not a verdict.</p>`;
}
function moversHtml() {
  if (!COMPS) return "";
  const all = (COMPS.live || []).concat(COMPS.pbe || []).filter(c => c.trend != null && Math.abs(c.trend) >= 0.05);
  if (!all.length) return `<p class="muted small">${trendDataForming()
    ? "Trend data is still forming — there is no measured movement to show yet. Movers will appear here once comps have moved between data updates."
    : "No comp has moved by 0.05 avg place or more over the last day. Movers appear here automatically after the next refresh."}${compsUpdatedLine() ? " (" + esc(compsUpdatedLine()) + ")" : ""}</p>`;
  const risers = all.filter(c => c.trend < 0).sort((a, b) => a.trend - b.trend).slice(0, 5);
  const fallers = all.filter(c => c.trend > 0).sort((a, b) => b.trend - a.trend).slice(0, 5);
  const row = c => `<tr><td><b>${esc(c.title)}</b></td><td>${esc(compPatchLabel(c))}</td><td>${c.avgPlacement}</td><td>${esc(fmtNum(c.games))} (${esc(sampleBand(c))})</td><td>${trendHtml(c)}</td></tr>`;
  return `<div class="meta-grid">
    <div><h3 style="color:var(--teal)">Rising</h3><table class="dtable"><thead><tr><th>Comp</th><th>Patch</th><th>Avg</th><th>Games</th><th>Trend</th></tr></thead><tbody>${risers.map(row).join("") || `<tr><td colspan="5">None</td></tr>`}</tbody></table></div>
    <div><h3 style="color:#f472b6">Falling</h3><table class="dtable"><thead><tr><th>Comp</th><th>Patch</th><th>Avg</th><th>Games</th><th>Trend</th></tr></thead><tbody>${fallers.map(row).join("") || `<tr><td colspan="5">None</td></tr>`}</tbody></table></div>
  </div>
  <p class="muted small" style="margin-top:8px">Trend is avg-place change vs about a day ago. ${compsUpdatedLine() ? esc(compsUpdatedLine()) + "." : ""}</p>`;
}


/* ---------- PERSONAL BUNDLE + DAILY GAME + TIER BUILDER (15 Dec 2026) ----------
   Everything here is derived from data already in the app or stored on
   this device only: no accounts, no backend, no invented stats. Counts
   labelled "played in comps" are board counts, not performance figures. */
const DAILY_KEY = "tfh-daily-v1";
const TIERBUILDER_KEY = "tfh-tierbuilder-v1";

function playedInComps() {
  const champItems = {}, itemHolders = {}, itemCompCount = {}, itemFavCount = {};
  const favCompIds = new Set(favs.comps || []);
  compsForEnv().forEach(c => {
    const seenItem = new Set();
    (c.hex || []).forEach(h => {
      (h.items || []).forEach(it => {
        if (!knownItems19([it]).length) return;
        (champItems[h.unit] = champItems[h.unit] || {})[it] = ((champItems[h.unit] || {})[it] || 0) + 1;
        (itemHolders[it] = itemHolders[it] || {})[h.unit] = ((itemHolders[it] || {})[h.unit] || 0) + 1;
        if (!seenItem.has(it)) {
          seenItem.add(it);
          itemCompCount[it] = (itemCompCount[it] || 0) + 1;
          if (favCompIds.has(c.id)) itemFavCount[it] = (itemFavCount[it] || 0) + 1;
        }
      });
    });
  });
  return { champItems, itemHolders, itemCompCount, itemFavCount };
}
function topCounts(map, n) {
  return Object.entries(map || {}).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0])).slice(0, n || 6);
}
function bisChampHtml(name) {
  const rows = topCounts(playedInComps().champItems[name], 6);
  if (!rows.length) return "";
  return `<h2>Played in current comps</h2>
  <p class="muted small">Items actually played on ${esc(name)} across the ${compsForEnv().length} listed ${esc(envLabel())} comp boards — a count of boards, not a performance stat.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""}</p>
  <div class="tag-row">${rows.map(([it, n]) => `<button type="button" class="item-chip" data-pop="item:${esc(it)}">${thumbHtml(itemIcon19(it), it)}${esc(it)} · ${n} board${n === 1 ? "" : "s"}</button>`).join("")}</div>
  <p class="muted small" style="margin-top:6px"><a href="#/crosslookup/unit/${encodeURIComponent(name)}">Full cross-lookup for ${esc(name)} — every item and comp →</a></p>`;
}
function bisItemHtml(name) {
  const rows = topCounts(playedInComps().itemHolders[name], 8);
  if (!rows.length) return "";
  return `<h2>Played on, in current comps</h2>
  <p class="muted small">Champions holding ${esc(name)} across the ${compsForEnv().length} listed ${esc(envLabel())} comp boards — a count of boards, not a performance stat.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""}</p>
  <div class="tag-row">${rows.map(([u, n]) => `<button type="button" class="item-chip" data-pop="champ:${esc(u)}">${thumbHtml(champIcon19(u), u)}${esc(u)} · ${n} board${n === 1 ? "" : "s"}</button>`).join("")}</div>
  <p class="muted small" style="margin-top:6px"><a href="#/crosslookup/item/${encodeURIComponent(name)}">Full cross-lookup for ${esc(name)} — every holder and comp →</a></p>`;
}
/* Playstyle category is read off the comp's own playstyle label only. */
function playstyleCategory(c) {
  const s = String((c && c.playstyle) || "").toLowerCase();
  if (/reroll|slow roll/.test(s)) return "Reroll";
  if (/fast 9/.test(s)) return "Fast 9";
  if (/fast 8/.test(s)) return "Fast 8";
  if (/standard/.test(s)) return "Standard";
  return c && c.playstyle ? c.playstyle : "Not stated";
}
/* What changed for my favourites: patch-diff rows whose subject is a
   favourited champion/item/augment, or a unit/item/augment/trait on a
   favourited comp, plus each favourite comp's current tier/stats/trend.
   Factual matching only — no invented impact score. */
function favouritePatchDiffHtml() {
  const favComps = (favs.comps || []).map(id => compById(id)).filter(Boolean);
  const entities = new Set([...(favs.champs || []), ...(favs.items || []), ...(favs.augments || [])]);
  favComps.forEach(c => {
    (c.coreUnits || []).forEach(u => entities.add(u));
    (c.hex || []).forEach(h => { entities.add(h.unit); (h.items || []).forEach(i => entities.add(i)); });
    (c.augments || []).forEach(a => entities.add(a));
    (c.traits || []).forEach(t => entities.add(t.replace(/^\d+\s+/, "")));
  });
  if (!entities.size) {
    return `<div class="card"><h3>What changed for my favourites</h3>
    <p class="meta">Star a comp, champion, item or augment and patch changes that touch it will be listed here. Favourites stay on this device.</p></div>`;
  }
  const diffs = (GUIDES && GUIDES.patchDiffs) || {};
  const keys = Object.keys(diffs).sort();
  const latest = keys[keys.length - 1];
  const matches = [];
  keys.forEach(k => {
    ((diffs[k] || {}).changes || []).forEach(ch => {
      const what = String(ch.what || "");
      const subject = what.split("—")[0].trim();
      if (entities.has(subject) || [...entities].some(e => e && what.toLowerCase().startsWith(String(e).toLowerCase()))) {
        matches.push({ patch: k, ...ch });
      }
    });
  });
  const compRows = favComps.map(c => `<li><a href="#/comp/${encodeURIComponent(c.id)}"><b>${esc(c.title)}</b></a> — ${esc(tierText(c.tier))} · ${esc(c.playstyle || "")} · ${hasRealStats(c) ? "avg " + esc(String(c.avgPlacement)) + " · " + esc(trendText(c)) : "stats forming"} · ${esc(compTrustText(c))}</li>`).join("");
  return `<div class="card"><h3>What changed for my favourites</h3>
  <p class="meta">Matched against the patch changes listed here${latest ? " (latest listed: " + esc((diffs[latest] || {}).label || latest) + ")" : ""}. Only changes naming something you favourited, or a unit, item, augment or trait on a favourited comp.</p>
  ${matches.length ? `<table class="dtable"><thead><tr><th>Patch</th><th>What</th><th>Before</th><th>After</th></tr></thead><tbody>
    ${matches.map(m => `<tr><td>${esc(m.patch)}</td><td>${esc(m.what)}</td><td>${esc(m.before)}</td><td><b>${esc(m.after)}</b></td></tr>`).join("")}
    </tbody></table>` : `<p class="kv">No listed patch change names anything in your favourites.</p>`}
  ${compRows ? `<h3 style="margin-top:12px">Your favourite comps right now</h3><ul class="plain-list">${compRows}</ul>` : ""}
  </div>`;
}
/* Early-game stage boards: re-sliced from each comp's own early board and
   level guide. Stage 2 = early board; Stage 3/4 = the level-guide stage
   whose timing names that stage, else the final core units. */
const earlyUI = { stage: "2", style: "all" };
function stageUnitsFor(c, stage) {
  const early = (c.early || []).map(u => u.unit).filter(Boolean);
  if (stage === "2") return early;
  /* Level-guide stages name the units added at that stage, so a stage
     board is the opener plus every addition named up to that stage. */
  const guide = levelGuideFor(c) || [];
  const units = [...early];
  let matched = false;
  guide.forEach(g => {
    const m = /Stage (\d)/.exec(String(g.timing || ""));
    if (m && Number(m[1]) >= 3 && Number(m[1]) <= Number(stage)) {
      matched = true;
      (g.units || []).forEach(u => { if (!units.includes(u)) units.push(u); });
    }
  });
  if (matched && units.length) return units.slice(0, 10);
  return (c.coreUnits || []).slice(0, stage === "3" ? 6 : 8);
}
function renderEarly() {
  const styles = ["all", ...new Set(compsForEnv().map(playstyleCategory))];
  let list = compsForEnv().filter(c => stageUnitsFor(c, earlyUI.stage).length);
  if (earlyUI.style !== "all") list = list.filter(c => playstyleCategory(c) === earlyUI.style);
  list = list.slice().sort((a, b) =>
    (TIER_ORDER.indexOf(a.tier) - TIER_ORDER.indexOf(b.tier)) ||
    ((a.avgPlacement ?? 99) - (b.avgPlacement ?? 99)));
  $("#view").innerHTML = `
  <section>
    <p><a href="#/comps">Comps</a></p>
    <h1>Early-game boards — Stage ${esc(earlyUI.stage)}</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · ${envLabel()} · What to play at each stage, taken from each comp's own early board and level guide.${compsUpdatedLine() ? " " + esc(compsUpdatedLine()) + "." : ""}</p>
    ${envMirrorLineHtml()}
    <div class="comp-controls">
      <select class="dd-select" id="earlyStage" aria-label="Stage">
        ${[["2", "Stage 2 — opener"], ["3", "Stage 3 — stabilise"], ["4", "Stage 4 — roll / level"]].map(([k, l]) => `<option value="${k}"${earlyUI.stage === k ? " selected" : ""}>${l}</option>`).join("")}
      </select>
      <select class="dd-select" id="earlyStyle" aria-label="Playstyle">
        ${styles.map(s => `<option value="${esc(s)}"${earlyUI.style === s ? " selected" : ""}>${s === "all" ? "All playstyles" : esc(s)}</option>`).join("")}
      </select>
    </div>
    ${list.length ? `<div class="comp-grid">${list.map(c => `
      <div class="comp-card-wrap"><a class="comp-card" href="#/comp/${encodeURIComponent(c.id)}">
        <div class="comp-top"><b>${esc(c.title)}</b>${tierPill(c.tier)}</div>
        <div class="comp-meta">${esc(playstyleCategory(c))} · ${esc(c.playstyle || "")}${hasRealStats(c) ? " · avg " + esc(String(c.avgPlacement)) + " · top 4 " + esc(String(c.top4Rate)) + "%" : " · stats forming"}</div>
        <div class="comp-meta trust-line">${esc(compTrustText(c))}</div>
        <div class="roster">${stageUnitsFor(c, earlyUI.stage).slice(0, 9).map(u => faceHtml(champIcon19(u), u, COST[(D19.championCosts || {})[u]] || "c1")).join("")}</div>
        <div class="comp-meta">${esc(stageUnitsFor(c, earlyUI.stage).join(" · "))}</div>
      </a></div>`).join("")}</div>`
    : `<div class="empty">No comps match that stage and playstyle.</div>`}
    <p class="muted small" style="margin-top:10px">Stage 2 boards are each comp's listed early board. Stage 3 and 4 boards come from the comp's level guide. Tap a comp for the full board and items.</p>
  </section>`;
  $("#earlyStage").addEventListener("change", e => { earlyUI.stage = e.target.value; renderEarly(); });
  $("#earlyStyle").addEventListener("change", e => { earlyUI.style = e.target.value; renderEarly(); });
}

/* ---------- DAILY GAME (two modes, local streak, share text) ---------- */
function dailyHash(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); }
  return h >>> 0;
}
function todayKey(offsetDays) {
  const d = new Date(); d.setDate(d.getDate() + (offsetDays || 0));
  return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0");
}
function dailyPool(mode) {
  if (mode === "champ") return d19Champs().slice().sort((a, b) => a.name.localeCompare(b.name));
  return (D19.items || []).filter(i => (i.combine || []).length === 2 || i.artifact)
    .map(i => ({ name: i.name, kind: "Item", tier: i.artifact ? "Artifact" : "Completed item", combine: i.combine || [], bonus: (i.bonus || []).join(" ") }))
    .sort((a, b) => a.name.localeCompare(b.name));
}
function dailyAnswer(mode, dateKey) {
  const pool = dailyPool(mode);
  if (!pool.length) return null;
  return pool[dailyHash("tf-daily-" + mode + "-" + LIVE_SET_NUM + "-" + dateKey) % pool.length];
}
function dailyLoad() {
  try { return JSON.parse(localStorage.getItem(DAILY_KEY) || "null") || {}; } catch (e) { return {}; }
}
function dailySave(state) { try { localStorage.setItem(DAILY_KEY, JSON.stringify(state)); } catch (e) {} }
function dailyModeState(state, mode) {
  const today = todayKey();
  if (!state[mode] || state[mode].date !== today) {
    state[mode] = { date: today, guesses: [], done: false, won: false,
      streak: (state[mode] && state[mode].streak) || 0,
      best: (state[mode] && state[mode].best) || 0,
      lastWin: (state[mode] && state[mode].lastWin) || "" };
  }
  return state[mode];
}
const dailyUI = { mode: "champ" };
function dailyFeedback(mode, guessName, answer) {
  if (mode === "champ") {
    const g = champDetails19(guessName);
    if (!g) return null;
    const shared = (g.traits || []).filter(t => (answer.traits || []).includes(t));
    return { name: g.name, correct: g.name === answer.name,
      cost: g.cost, costHint: g.cost === answer.cost ? "same cost" : (answer.cost > g.cost ? "answer costs more" : "answer costs less"),
      shared, partial: shared.length > 0 || g.cost === answer.cost };
  }
  const g = dailyPool("gear").find(x => x.name === guessName);
  if (!g) return null;
  const sharedComp = (g.combine || []).filter(n => (answer.combine || []).includes(n));
  return { name: g.name, correct: g.name === answer.name, kind: g.kind, tier: g.tier,
    kindMatch: g.kind === answer.kind, tierMatch: g.tier === answer.tier, sharedComp,
    partial: g.tier === answer.tier || sharedComp.length > 0 };
}
function dailyShareText(mode, ms) {
  const answer = dailyAnswer(mode, ms.date);
  const squares = ms.guesses.map(name => {
    const f = dailyFeedback(mode, name, answer);
    return !f ? "⬛" : f.correct ? "🟩" : f.partial ? "🟨" : "⬛";
  }).join("");
  return `Tactician's Forge Daily ${mode === "champ" ? "Champion" : "Item"} ${ms.date} — ${ms.won ? ms.guesses.length : "X"}/6 ${squares} · streak ${ms.streak} · https://js-tft.co.uk/#/daily`;
}
function renderDaily(parts) {
  const mode = (parts && parts[0] === "gear") ? "gear" : (parts && parts[0] === "champ" ? "champ" : dailyUI.mode);
  dailyUI.mode = mode;
  const state = dailyLoad();
  const ms = dailyModeState(state, mode);
  dailySave(state);
  const answer = dailyAnswer(mode, ms.date);
  const pool = dailyPool(mode);
  const rows = ms.guesses.map(name => {
    const f = dailyFeedback(mode, name, answer);
    if (!f) return "";
    if (mode === "champ") {
      return `<div class="row" style="cursor:default">${faceHtml(champIcon19(f.name), f.name)}<span class="body"><b>${esc(f.name)} ${f.correct ? "🟩" : f.partial ? "🟨" : "⬛"}</b><span>${f.cost} cost · ${esc(f.costHint)}${f.shared.length ? " · shared traits: " + esc(f.shared.map(traitDisplayName).join(", ")) : " · no shared traits"}</span></span></div>`;
    }
    return `<div class="row" style="cursor:default">${thumbHtml(itemIcon19(f.name), f.name)}<span class="body"><b>${esc(f.name)} ${f.correct ? "🟩" : f.partial ? "🟨" : "⬛"}</b><span>${esc(f.tier)}${f.tierMatch ? " · same tier" : " · different tier"}${f.sharedComp.length ? " · shared component: " + esc(f.sharedComp.join(", ")) : ""}</span></span></div>`;
  }).join("");
  $("#view").innerHTML = `
  <section>
    <h1>Daily game</h1>
    <p class="sub">One champion and one item a day, from the current set. Six guesses each. Streaks stay on this device — no account.</p>
    <div class="env-toggle" role="tablist" aria-label="Daily mode">
      <button class="${mode === "champ" ? "on" : ""}" data-daily-mode="champ">Champion</button>
      <button class="${mode === "gear" ? "on" : ""}" data-daily-mode="gear">Item</button>
    </div>
    <div class="card">
      <p class="kv"><b>${mode === "champ" ? "Guess today's champion" : "Guess today's item"}</b> · ${esc(ms.date)} · Guess ${Math.min(ms.guesses.length + (ms.done ? 0 : 1), 6)} of 6 · Streak ${ms.streak} · Best ${ms.best}</p>
      ${mode === "champ"
        ? `<p class="meta">Each guess tells you the cost direction and any shared traits.</p>`
        : `<p class="meta">Each guess tells you whether the tier matches, and any shared recipe component.</p>`}
      ${rows}
      ${ms.done
        ? `<p class="kv" style="margin-top:10px">${ms.won ? "🎉 Got it in " + ms.guesses.length + "!" : "Out of guesses."} Today's answer was <b>${esc(answer ? answer.name : "")}</b>. Come back tomorrow for a new one.</p>
           <div class="btn-row"><button type="button" class="btn gold" id="dailyShare">Copy share text</button></div>
           <p class="muted small">${esc(dailyShareText(mode, ms))}</p>`
        : `<form id="dailyForm" style="margin-top:10px">
             <input class="search" id="dailyGuess" list="dailyPool" placeholder="${mode === "champ" ? "Champion name…" : "Item name…"}" autocomplete="off" aria-label="Your guess">
             <datalist id="dailyPool">${pool.map(x => `<option value="${esc(x.name)}"></option>`).join("")}</datalist>
             <button class="btn gold block" type="submit">Guess</button>
           </form>`}
    </div>
    <p class="muted small">The daily answer is picked from the current set catalogue and changes at midnight on your device. Nothing is sent anywhere.</p>
  </section>`;
  $$("[data-daily-mode]").forEach(b => b.addEventListener("click", () => { location.hash = "#/daily/" + b.dataset.dailyMode; }));
  const shareBtn = $("#dailyShare");
  if (shareBtn) shareBtn.addEventListener("click", () => copyText(dailyShareText(mode, ms), "Share text copied"));
  const form = $("#dailyForm");
  if (form) form.addEventListener("submit", e => {
    e.preventDefault();
    const raw = $("#dailyGuess").value.trim();
    const hit = pool.find(x => x.name.toLowerCase() === raw.toLowerCase());
    if (!hit) { toast("Pick a name from the current set list"); return; }
    if (ms.guesses.includes(hit.name)) { toast("Already guessed that one"); return; }
    ms.guesses.push(hit.name);
    if (answer && hit.name === answer.name) {
      ms.done = true; ms.won = true;
      ms.streak = ms.lastWin === todayKey(-1) ? ms.streak + 1 : 1;
      ms.lastWin = ms.date; ms.best = Math.max(ms.best, ms.streak);
    } else if (ms.guesses.length >= 6) {
      ms.done = true; ms.won = false; ms.streak = 0;
    }
    dailySave(state);
    renderDaily([mode]);
  });
}
function copyText(text, doneMsg) {
  const done = () => toast(doneMsg || "Copied");
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(text).then(done).catch(() => fallbackCopy(text, done, () => toast("Copy failed — select and copy manually")));
  } else fallbackCopy(text, done, () => toast("Copy failed — select and copy manually"));
}

/* ---------- TIER-LIST BUILDER (local, share link + share image) ---------- */
const TIER_ROWS = ["S", "A", "B", "C", "D"];
const tierBuilderUI = { type: "champs", q: "", sel: "", applied: "" };
function tierBuilderPool(type) {
  if (type === "items") return (D19.items || []).map(i => i.name).sort();
  if (type === "augments") return (D19.augments || []).map(a => a.name).sort();
  return d19Champs().map(c => c.name).sort();
}
function tierBuilderLoad() {
  try { return JSON.parse(localStorage.getItem(TIERBUILDER_KEY) || "null") || {}; } catch (e) { return {}; }
}
function tierBuilderSave(all) { try { localStorage.setItem(TIERBUILDER_KEY, JSON.stringify(all)); } catch (e) {} }
function tierBuilderState() {
  const all = tierBuilderLoad();
  const type = tierBuilderUI.type;
  if (!all[type]) all[type] = { S: [], A: [], B: [], C: [], D: [] };
  const pool = new Set(tierBuilderPool(type));
  TIER_ROWS.forEach(t => { all[type][t] = (all[type][t] || []).filter(n => pool.has(n)); });
  return { all, state: all[type] };
}
function b64urlEncode(obj) {
  const bytes = new TextEncoder().encode(JSON.stringify(obj));
  let bin = ""; bytes.forEach(b => { bin += String.fromCharCode(b); });
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
function b64urlDecode(text) {
  const b64 = String(text || "").replace(/-/g, "+").replace(/_/g, "/");
  const bytes = Uint8Array.from(atob(b64), ch => ch.charCodeAt(0));
  return JSON.parse(new TextDecoder().decode(bytes));
}
function renderTierBuilder(parts) {
  parts = parts || [];
  if (parts[0] && parts[0] !== tierBuilderUI.applied) {
    try {
      const data = b64urlDecode(parts[0]);
      if (data && ["champs", "items", "augments"].includes(data.type)) {
        tierBuilderUI.type = data.type;
        const all = tierBuilderLoad();
        all[data.type] = data.tiers || {};
        tierBuilderSave(all);
        tierBuilderUI.applied = parts[0];
      }
    } catch (e) { toast("That tier-list link could not be read"); }
  }
  const { all, state } = tierBuilderState();
  const pool = tierBuilderPool(tierBuilderUI.type);
  const placed = new Set(TIER_ROWS.flatMap(t => state[t]));
  const q = tierBuilderUI.q.trim().toLowerCase();
  const unranked = pool.filter(n => !placed.has(n) && (!q || n.toLowerCase().includes(q)));
  const chip = n => {
    const icon = tierBuilderUI.type === "champs" ? champIcon19(n)
      : tierBuilderUI.type === "items" ? itemIcon19(n) : augIcon19(n);
    return `<button type="button" class="item-chip${tierBuilderUI.sel === n ? " have-on" : ""}" data-tier-pick="${esc(n)}">${thumbHtml(icon, n)}${esc(n)}</button>`;
  };
  $("#view").innerHTML = `
  <section>
    <p><a href="#/tierlist">Champion tier list</a></p>
    <h1>Tier-list builder</h1>
    <p class="sub">Your own S–D list for champions, items or augments. Tap a name, then tap a tier. Saved on this device — share it as a link or an image, no account.</p>
    <div class="comp-controls">
      <select class="dd-select" id="tbType" aria-label="List type">
        ${[["champs", "Champions"], ["items", "Items"], ["augments", "Augments"]].map(([k, l]) => `<option value="${k}"${tierBuilderUI.type === k ? " selected" : ""}>${l}</option>`).join("")}
      </select>
      <input class="search" id="tbQ" type="search" placeholder="Search unranked…" value="${esc(tierBuilderUI.q)}" autocomplete="off" style="margin-bottom:0">
    </div>
    ${tierBuilderUI.sel ? `<p class="kv">Placing <b>${esc(tierBuilderUI.sel)}</b> — tap a tier row, or tap the name again to cancel.</p>` : `<p class="muted small">Tap a name below (or in a tier) to pick it up.</p>`}
    ${TIER_ROWS.map(t => `
      <div class="tier-builder-row" data-tier-row="${t}" role="button" tabindex="0" aria-label="Put selected in ${t} tier">
        <span class="tier-builder-label tier-${t}">${t}</span>
        <span class="tag-row" style="margin:0">${state[t].length ? state[t].map(chip).join("") : `<span class="muted small">Empty — tap here to place the selected name</span>`}</span>
      </div>`).join("")}
    <div class="btn-row">
      <button type="button" class="btn ghost" id="tbUnrank" ${tierBuilderUI.sel ? "" : "disabled"}>Remove selected from tiers</button>
      <button type="button" class="btn ghost" id="tbClear">Clear this list</button>
      <button type="button" class="btn gold" id="tbShareLink">Copy share link</button>
      <button type="button" class="btn gold" id="tbShareImage">Share image</button>
    </div>
    <h2>Unranked (${unranked.length})</h2>
    <div class="tag-row">${unranked.slice(0, 160).map(chip).join("") || `<span class="muted small">Everything is placed, or nothing matches that search.</span>`}</div>
    ${unranked.length > 160 ? `<p class="muted small">Showing the first 160 — search to narrow it down.</p>` : ""}
  </section>`;
  $("#tbType").addEventListener("change", e => { tierBuilderUI.type = e.target.value; tierBuilderUI.sel = ""; tierBuilderUI.applied = ""; renderTierBuilder([]); });
  $("#tbQ").addEventListener("input", e => { tierBuilderUI.q = e.target.value; const v = e.target.value; renderTierBuilder([]); const el = $("#tbQ"); el.focus(); el.setSelectionRange(v.length, v.length); });
  $$("[data-tier-pick]").forEach(b => b.addEventListener("click", e => {
    e.stopPropagation();
    tierBuilderUI.sel = tierBuilderUI.sel === b.dataset.tierPick ? "" : b.dataset.tierPick;
    renderTierBuilder([]);
  }));
  $$("[data-tier-row]").forEach(row => row.addEventListener("click", () => {
    if (!tierBuilderUI.sel) return;
    TIER_ROWS.forEach(t => { state[t] = state[t].filter(n => n !== tierBuilderUI.sel); });
    state[row.dataset.tierRow].push(tierBuilderUI.sel);
    tierBuilderUI.sel = "";
    tierBuilderSave(all);
    renderTierBuilder([]);
  }));
  $("#tbUnrank").addEventListener("click", () => {
    TIER_ROWS.forEach(t => { state[t] = state[t].filter(n => n !== tierBuilderUI.sel); });
    tierBuilderUI.sel = ""; tierBuilderSave(all); renderTierBuilder([]);
  });
  $("#tbClear").addEventListener("click", () => {
    if (!window.confirm("Clear this tier list on this device?")) return;
    TIER_ROWS.forEach(t => { state[t] = []; });
    tierBuilderUI.sel = ""; tierBuilderSave(all); renderTierBuilder([]);
  });
  $("#tbShareLink").addEventListener("click", () => {
    const payload = b64urlEncode({ type: tierBuilderUI.type, tiers: state });
    copyText(location.origin + location.pathname + "#/tierbuilder/" + payload, "Tier-list link copied");
  });
  $("#tbShareImage").addEventListener("click", () => shareTierImage(state));
}
function shareTierImage(state) {
  const typeLabel = { champs: "Champions", items: "Items", augments: "Augments" }[tierBuilderUI.type];
  const W = 1080, rowH = 150, H = 180 + TIER_ROWS.length * rowH + 70;
  const canvas = document.createElement("canvas"); canvas.width = W; canvas.height = H;
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#0a1128"; ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = "#f5c451"; ctx.font = "bold 52px system-ui, sans-serif";
  ctx.fillText("My TFT " + typeLabel + " tier list", 48, 84);
  ctx.fillStyle = "#aebadd"; ctx.font = "32px system-ui, sans-serif";
  ctx.fillText(LIVE_SET_LABEL + " · Tactician's Forge · js-tft.co.uk", 48, 136);
  const colours = { S: "#f5c451", A: "#2dd4bf", B: "#60a5fa", C: "#a78bfa", D: "#f472b6" };
  TIER_ROWS.forEach((t, i) => {
    const y = 180 + i * rowH;
    ctx.fillStyle = colours[t]; ctx.fillRect(48, y, 110, rowH - 18);
    ctx.fillStyle = "#0a1128"; ctx.font = "bold 64px system-ui, sans-serif";
    ctx.fillText(t, 82, y + 88);
    ctx.fillStyle = "#131f42"; ctx.fillRect(174, y, W - 222, rowH - 18);
    ctx.fillStyle = "#eef2ff"; ctx.font = "30px system-ui, sans-serif";
    const names = state[t].join(" · ") || "—";
    const words = names.split(" "); let line = "", ly = y + 48;
    words.forEach(w => {
      if (ctx.measureText(line + " " + w).width > W - 280 && line) { ctx.fillText(line, 198, ly); ly += 40; line = w; }
      else line = line ? line + " " + w : w;
      if (ly > y + rowH - 30) return;
    });
    if (line && ly <= y + rowH - 20) ctx.fillText(line, 198, ly);
  });
  ctx.fillStyle = "#aebadd"; ctx.font = "28px system-ui, sans-serif";
  ctx.fillText("Unofficial companion — no ads, no account.", 48, H - 28);
  canvas.toBlob(blob => {
    if (!blob) { toast("Image could not be made on this device"); return; }
    const file = new File([blob], "tacticians-forge-tier-list.png", { type: "image/png" });
    if (navigator.canShare && navigator.canShare({ files: [file] })) {
      navigator.share({ files: [file], title: "My TFT tier list" }).catch(() => {});
    } else {
      const a = document.createElement("a");
      a.href = URL.createObjectURL(blob); a.download = file.name; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 4000);
      toast("Tier-list image downloaded");
    }
  }, "image/png");
}

/* ---------- LOCAL EXPORT / IMPORT (favourites + boards, no backend) ---------- */
function exportBundle() {
  return { app: "tacticians-forge", v: 1, exportedAt: new Date().toISOString(),
    favs, builderTeams: builderSavedTeams(),
    builderDraft: { board: builderBoard, name: builderName },
    tierBuilder: tierBuilderLoad(), daily: dailyLoad() };
}
function exportCode() { return "TF1." + b64urlEncode(exportBundle()); }
function importBundle(data) {
  if (!data || data.app !== "tacticians-forge") throw new Error("not a Tactician's Forge export");
  let addedFavs = 0, addedTeams = 0;
  const valid = {
    champs: new Set(d19Champs().map(c => c.name)),
    items: new Set((D19.items || []).map(i => i.name)),
    augments: new Set((D19.augments || []).map(a => a.name)),
    comps: new Set(((COMPS.live || []).concat(COMPS.pbe || [])).map(c => c.id))
  };
  ["champs", "items", "augments", "comps"].forEach(kind => {
    ((data.favs || {})[kind] || []).forEach(id => {
      if (valid[kind].has(id) && !favs[kind].includes(id)) { favs[kind].push(id); addedFavs++; }
    });
  });
  saveFavs();
  const teams = builderSavedTeams();
  (data.builderTeams || []).forEach(t => {
    if (!t || !t.name || teams.some(x => x.name === t.name)) return;
    const board = builderSanitizeBoard(t.board || {});
    if (!Object.keys(board).length) return;
    teams.push({ name: String(t.name).slice(0, 60), board, savedAt: t.savedAt || Date.now() });
    addedTeams++;
  });
  try { localStorage.setItem(BUILDER_TEAMS_KEY, JSON.stringify(teams.slice(0, 50))); } catch (e) {}
  if (data.tierBuilder && typeof data.tierBuilder === "object") {
    const all = tierBuilderLoad();
    ["champs", "items", "augments"].forEach(type => {
      if (!data.tierBuilder[type]) return;
      const pool = new Set(tierBuilderPool(type));
      all[type] = all[type] || { S: [], A: [], B: [], C: [], D: [] };
      TIER_ROWS.forEach(t => {
        (data.tierBuilder[type][t] || []).forEach(n => {
          if (pool.has(n) && !TIER_ROWS.some(r => all[type][r].includes(n))) all[type][t].push(n);
        });
      });
    });
    tierBuilderSave(all);
  }
  return { addedFavs, addedTeams };
}
function exportImportHtml() {
  return `<div class="card">
    <h3>Back up or move your data</h3>
    <p class="meta">Export your favourites, saved boards and tier lists as a code or a file, then import it on another device. Nothing is uploaded — the code is the data.</p>
    <textarea class="search" id="exportCode" rows="3" readonly aria-label="Export code">${esc(exportCode())}</textarea>
    <div class="btn-row">
      <button type="button" class="btn gold" id="exportCopy">Copy export code</button>
      <button type="button" class="btn ghost" id="exportFile">Download file</button>
    </div>
    <textarea class="search" id="importCode" rows="3" placeholder="Paste an export code here to import…" aria-label="Import code"></textarea>
    <div class="btn-row">
      <button type="button" class="btn gold" id="importBtn">Import code</button>
      <label class="btn ghost" style="cursor:pointer">Import file<input type="file" id="importFile" accept=".json,.txt,application/json,text/plain" hidden></label>
    </div>
    <p class="muted small">Import merges: favourites and boards you already have are kept, and anything that no longer exists in the current set is skipped.</p>
  </div>`;
}
function wireExportImport() {
  const copyBtn = $("#exportCopy"); if (!copyBtn) return;
  copyBtn.addEventListener("click", () => copyText($("#exportCode").value, "Export code copied"));
  $("#exportFile").addEventListener("click", () => {
    const blob = new Blob([JSON.stringify(exportBundle(), null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob); a.download = "tacticians-forge-export.json"; a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 4000);
  });
  const doImport = text => {
    try {
      const trimmed = String(text || "").trim();
      const data = trimmed.startsWith("TF1.") ? b64urlDecode(trimmed.slice(4)) : JSON.parse(trimmed);
      const r = importBundle(data);
      toast("Imported: " + r.addedFavs + " favourites, " + r.addedTeams + " boards added");
      route();
    } catch (e) { toast("That import could not be read — check the code or file"); }
  };
  $("#importBtn").addEventListener("click", () => doImport($("#importCode").value));
  $("#importFile").addEventListener("change", e => {
    const f = e.target.files && e.target.files[0];
    if (f) f.text().then(doImport).catch(() => toast("That file could not be read"));
  });
}

/* ---------- boot ---------- */
/* Header Discord button follows DISCORD_INVITE_URL; hidden while unset. */
const _backBtn = $("#mobileBackBtn"); if (_backBtn) _backBtn.addEventListener("click", goMobileBack);
/* PWA: installable, offline cache of the current patch's data (sw.js).
   Guarded — a failed registration (e.g. plain http preview) must never
   break the site. No ads, no Overwolf, nothing else bundled. */
let _installEvt = null;
window.addEventListener("beforeinstallprompt", e => { e.preventDefault(); _installEvt = e; });
/* Android app bridge: manual update buttons (no auto prompt on launch). */
function syncAppUpdateButton() {
  const hasBridge = !!(window.TacticiansForgeApp && window.TacticiansForgeApp.checkForUpdates);
  document.querySelectorAll("[data-check-app-update]").forEach(b => { b.hidden = !hasBridge; });
}
/* Comp update button: fetch live comp data fresh, bypassing caches. */
window.__tfRefreshComps = async function () {
  try {
    toast("Checking for comp updates…");
    const bust = "?t=" + Date.now();
    const fresh = await fetch("data/set19_comps.json" + bust, { cache: "no-store" }).then(r => { if (!r.ok) throw new Error("comps " + r.status); return r.json(); });
    COMPS = normalizeCompTiers(fresh);
    try { REFRESH_STATUS = await fetch("data/refresh_status.json" + bust, { cache: "no-store" }).then(r => r.ok ? r.json() : null); } catch (e) {}
    syncActiveSetMeta(); paintStaleBanner(); route();
    toast("Comps updated — " + ((COMPS.live || []).length) + " live comps.");
    return true;
  } catch (e) { toast("Comp update failed — check your connection."); return false; }
};
document.addEventListener("click", e => {
  const c = e.target && e.target.closest ? e.target.closest("[data-check-comp-update]") : null;
  if (c) { window.__tfRefreshComps(); return; }
  const pn = e.target && e.target.closest ? e.target.closest("[data-patch-notify]") : null;
  if (pn && "Notification" in window) {
    Notification.requestPermission().then(perm => {
      toast(perm === "granted" ? "Patch notifications on for this device." : "Patch notifications not enabled.");
      route();
    }).catch(() => toast("Patch notifications could not be enabled."));
    return;
  }
  const u = e.target && e.target.closest ? e.target.closest("[data-check-app-update]") : null;
  if (u && window.TacticiansForgeApp && window.TacticiansForgeApp.checkForUpdates) {
    window.TacticiansForgeApp.checkForUpdates();
    return;
  }
  const b = e.target && e.target.closest ? e.target.closest("[data-install-app]") : null;
  if (!b) return;
  if (_installEvt) { _installEvt.prompt(); _installEvt = null; }
  else toast("Use your browser's Install / Add to Home screen — the site works offline once installed.");
});
/* No service worker inside the Android app: its cache left the APK
   running stale shell code (blank comp detail) while the website was
   fine. Unregister any existing one there; browsers keep offline. */
if (window.TacticiansForgeApp) {
  if ("serviceWorker" in navigator) navigator.serviceWorker.getRegistrations().then(rs => rs.forEach(r => r.unregister())).catch(() => {});
  if (window.caches) caches.keys().then(ks => ks.forEach(k => caches.delete(k))).catch(() => {});
} else if ("serviceWorker" in navigator && /^https?:/.test(location.protocol)) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("sw.js").catch(() => { /* offline cache is a bonus, not a requirement */ });
  });
}
/* Compact app buttons in the header (APK only — no dedicated row):
   comp updates, app updates, overlay. */
if (window.TacticiansForgeApp) {
  const head = document.querySelector(".header-in");
  if (head) {
    const mk = (label, title, fn) => { const b = document.createElement("button"); b.className = "icon-btn app-icon-btn"; b.textContent = label; b.title = title; b.setAttribute("aria-label", title); b.addEventListener("click", fn); head.appendChild(b); };
    mk("↻", "Check for comp updates", () => window.__tfRefreshComps && window.__tfRefreshComps());
    mk("⬇", "Check for app updates", () => window.TacticiansForgeApp.checkForUpdates && window.TacticiansForgeApp.checkForUpdates());
    mk("◉", "Overlay", () => window.TacticiansForgeApp.toggleOverlay && window.TacticiansForgeApp.toggleOverlay());
  }
}
/* ---------- live catalog updates (shared source of truth) ----------
   The comps on this site come from ONE pipeline (fetch_comps.py ->
   data/set19_comps.json). When that data changes, this page picks it
   up on its own — no reload, no button, no hourly wait: it polls
   data/catalog_version.json every 20s (same-origin, network-first
   through the service worker), plus an immediate check whenever the
   tab becomes visible again. The announced version is only a
   *signal*: the new comps file is re-fetched over HTTPS and its
   SHA-256 is verified against the announcement before anything is
   applied, so a bad/forged signal can never inject data — at worst
   it triggers one wasted re-fetch. Comps + patch notes apply live
   (current page re-renders). A catalog change (champion/item/
   augment data — icons ship with the build) shows a reload banner
   instead: the new icons only exist after the deploy that published
   the new catalog, so a reload is the honest path. */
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
    COMPS = normalizeCompTiers(next);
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
    checkPatchAlerts();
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
  } catch (e) { /* version file absent on old deploys — polling still works */ }
  setInterval(pollCatalogVersion, 20000);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) pollCatalogVersion(); });
}
window.TFH_READY = loadData().then(() => { checkPatchAlerts(); startLiveSync(); route(); });


/* iOS install hint (15 Dec 2026): Safari never offers an install prompt,
   so iPhone/iPad visitors get one small dismissible line. Shown only on
   iOS/iPadOS Safari when not already installed; dismissal is remembered
   in localStorage and it never nags again. Never in the Android app. */
(function iosInstallHint() {
  try {
    if (window.TacticiansForgeApp) return;
    const ua = navigator.userAgent || "";
    const isIOS = /iPhone|iPad|iPod/.test(ua) ||
      (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
    if (!isIOS) return;
    /* Safari only: other iOS browsers can't Add to Home Screen. */
    if (!/Safari/.test(ua) || /CriOS|FxiOS|EdgiOS|OPiOS/.test(ua)) return;
    const installed = navigator.standalone === true ||
      (window.matchMedia && window.matchMedia("(display-mode: standalone)").matches);
    if (installed) return;
    const KEY = "tf-ios-install-hint-dismissed";
    if (localStorage.getItem(KEY) === "1") return;
    const bar = document.createElement("div");
    bar.className = "ios-install-hint";
    bar.setAttribute("role", "note");
    const text = document.createElement("span");
    text.textContent = "Install: tap Share, then Add to Home Screen";
    const close = document.createElement("button");
    close.type = "button";
    close.className = "ios-install-hint-close";
    close.setAttribute("aria-label", "Dismiss install hint");
    close.textContent = "×";
    close.addEventListener("click", () => {
      try { localStorage.setItem(KEY, "1"); } catch (e) {}
      bar.remove();
    });
    bar.appendChild(text);
    bar.appendChild(close);
    document.body.appendChild(bar);
  } catch (e) { /* hint must never break the site */ }
})();
