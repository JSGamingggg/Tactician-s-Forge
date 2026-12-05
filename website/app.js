/* TFT's Helper — web v2. Static SPA. Data: data/*.json (from the app repo).
   LIVE: Set 19 "Prismatic Tour", patch 19.1 (launched 2 Dec 2026 — verified
   against Riot's 19.1 notes and Data Dragon 16.23.1, whose tft-champion.json
   carries the same 94-champion Set 19 roster as the D19 file below).
   OLD SETS ARE REMOVED when a new set releases — like the APK, the site
   shows only the current live set (and a PBE set only while one actually
   exists on PBE; right now there is none). Set 18 was dropped 5 Dec 2026.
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
const NEXT_PATCH_LABEL = "19.2 · 15 Dec 2026";
const DD_VERSION = "16.23.1"; /* Data Dragon version the Set 19 data was verified against */
const OFFICIAL_191_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-1";
const TFTACADEMY_19_URL = "https://tftacademy.com/tierlist/comps/set19";

let D19 = null;
let loaded = false, loadError = null;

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

/* ---------- icon resolvers (sunderarmor for Set 19) ---------- */
function champIcon19(name) { return (D19 && D19.championIcons && D19.championIcons[name]) || ""; }
/* Data Dragon / TFT Academy apiNames carry the set marker ("DA_18_Ornn",
   "DA_Elderwood18_Protector", "DA_Fiddlesticks18") and camelCase
   ("DA_DragonsClaw"). Display names must strip all of that. */
function apiNameToDisplay(apiName) {
  if (!apiName) return "";
  let s = String(apiName).replace(/^(DA|TFT\d*)_/, "").replace(/_/g, " ");
  s = s.replace(/([a-z])([A-Z])/g, "$1 $2");
  s = s.split(" ").map(w => w.replace(/^\d+/, "").replace(/\d+$/, "")).filter(Boolean).join(" ").replace(/\s+/g, " ").trim();
  return s || String(apiName);
}
/* face/thumb html: initials show through if the icon fails to load */
function faceHtml(url, name, extraCls) {
  return `<span class="face ${extraCls || ""}"><span class="init">${esc(initials(name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
function thumbHtml(url, name) {
  return `<span class="thumb"><span class="init">${esc(initials(name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
}
/* 56px square face for comp-detail unit rows (was unstyled -> 1024px blow-up) */
function ufaceHtml(url, name, costCls) {
  return `<span class="uface ${costCls || ""}"><span class="init">${esc(initials(name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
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
}

/* ---------- router ---------- */
const NAVPAGE = { meta: "meta", champs: "champs", champ: "champs", items: "items", item: "items", aug: "items", trait: "items", comps: "comps", patches: "patches" };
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
    return `<span class="hero-face c${c.cost || 1}"><span class="init">${esc(initials(c.name))}</span>${url ? `<img src="${esc(url)}" alt="${esc(c.name)}" loading="lazy" onerror="this.remove()">` : ""}</span>`;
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
        <h3>Set 19 comps — tiers forming</h3>
        <p class="meta">Patch ${LIVE_PATCH} launched ${LIVE_LAUNCH}. Ranked comp tier lists need games before they settle, so this site does not have Set 19 comp boards yet — they arrive with the app's Set 19 data update. Until then, the live Set 19 tier list is on <a href="${TFTACADEMY_19_URL}" target="_blank" rel="noopener">TFT Academy</a>.</p>
        <div class="btn-row"><a class="btn teal-o" href="#/comps">Comps</a><a class="btn ghost" href="${TFTACADEMY_19_URL}" target="_blank" rel="noopener">TFT Academy Set 19 tier list</a></div>
      </div>
    </div>
    <div class="notice">Set 19 comp tiers are still forming — patch ${LIVE_PATCH} launched ${LIVE_LAUNCH}, so ranked tier lists are being built from the first games. The live Set 19 tier list is on <a href="${TFTACADEMY_19_URL}" target="_blank" rel="noopener">TFT Academy</a> until the app repo carries Set 19 comps. Full patch notes: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">Riot — TFT patch ${LIVE_PATCH}</a>.</div>
    <div class="notice">Unofficial companion — not endorsed by Riot Games. Champion &amp; item art © Riot Games, served from Data Dragon and sunderarmor.com. <a href="#/about">About this site</a></div>
  </section>`;
}
/* ---------- CHAMPIONS — SET 19 LIVE ---------- */
const champ19UI = { q: "", cost: "all", trait: "all" };
function renderChamps19() {
  const traits = d19Traits();
  $("#view").innerHTML = `
  <section>
    <h1>Set 19 champions — LIVE</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · patch ${LIVE_PATCH} · ${d19Champs().length} champions · tap a champion for the full detail sheet</p>
    <div class="champ-tools">
      <input class="search" id="cq" type="search" placeholder="Search champions…" value="${esc(champ19UI.q)}" autocomplete="off">
      <select class="sel" id="traitSel" style="margin-bottom:10px"><option value="all">All traits</option>${traits.map(t => `<option ${champ19UI.trait === t ? "selected" : ""} value="${esc(t)}">${esc(t)}</option>`).join("")}</select>
    </div>
    <div class="chips" id="costChips">${["all", "1", "2", "3", "4", "5", "7"].map(c => `<button class="chip ${champ19UI.cost === c ? "on" : ""}" data-cost="${c}">${c === "all" ? "All costs" : c + " cost"}</button>`).join("")}</div>
    <div id="champList"></div>
    <p class="muted small" style="margin-top:10px">Meta tiers for Set 19 are still forming after the ${LIVE_LAUNCH} launch — champions are grouped by cost, not tier, until ranked data settles. Champion art: sunderarmor.com.</p>
  </section>`;
  $("#cq").addEventListener("input", e => { champ19UI.q = e.target.value; renderChamp19List(); });
  $$("#costChips .chip").forEach(b => b.addEventListener("click", () => { champ19UI.cost = b.dataset.cost; renderChamps19(); }));
  $("#traitSel").addEventListener("change", e => { champ19UI.trait = e.target.value; renderChamp19List(); });
  renderChamp19List();
}
function renderChamp19List() {
  const q = champ19UI.q.trim().toLowerCase();
  let list = d19Champs().slice();
  if (q) list = list.filter(c => c.name.toLowerCase().includes(q) || (c.traits || []).some(t => t.toLowerCase().includes(q)));
  if (champ19UI.cost !== "all") list = list.filter(c => String(c.cost) === champ19UI.cost);
  if (champ19UI.trait !== "all") list = list.filter(c => (c.traits || []).includes(champ19UI.trait));
  const el = $("#champList");
  if (!list.length) { el.innerHTML = `<div class="empty">No champions match that filter.</div>`; return; }
  el.innerHTML = [1, 2, 3, 4, 5, 7].map(cost => {
    const group = list.filter(c => c.cost === cost).sort((a, b) => a.name.localeCompare(b.name));
    if (!group.length) return "";
    return `<div class="cost-head"><b class="c${cost}">${cost}-cost</b><span class="bar"></span><span class="muted small">${group.length}</span></div>
    <div class="grid">${group.map(c => `
      <a class="unit ${COST[c.cost] || "c1"}" href="#/champ/${encodeURIComponent(c.name)}">
        ${faceHtml(champIcon19(c.name), c.name)}
        <span class="nm">${esc(c.name)}</span>
        <span class="sub2">${c.cost} cost · ${esc((c.traits || []).join(" · "))}</span>
      </a>`).join("")}</div>`;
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
    <div class="tag-row">${(c.traits || []).map(t => `<a class="item-chip" href="#/trait/${encodeURIComponent(t)}">${thumbHtml((D19.traitIcons || {})[t], t)}${esc(t)}</a>`).join("") || `<span class="muted">—</span>`}</div>
    <h2>Ability — ${esc(c.abilityName || "")}</h2>
    <p class="kv">${esc(c.abilityDescription || "No ability text in the data.")}</p>
    <h2>Suggested items</h2>
    <div class="tag-row">${(c.items || []).map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</a>`).join("") || `<span class="muted">—</span>`}</div>
    <p class="muted small" style="margin-top:10px">Set 19 · patch ${LIVE_PATCH} — meta tiers are still forming, treat this as early-patch data.</p>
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
  const it = (D19.items || []).find(x => x.name === name);
  if (!it) return;
  const icon = (D19.itemIcons || {})[name] || "";
  const into = it.into || [], combine = it.combine || [];
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, it.name)}
      <div><h2 style="margin:0">${esc(it.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span>${it.radiant ? `<span class="pill">Radiant</span>` : ""}${it.artifact ? `<span class="pill">Artifact</span>` : ""}</div></div>
    </div>
    ${(it.bonus || []).map(b => `<p class="kv">${esc(b)}</p>`).join("")}
    <h2>Built from</h2>
    <div class="tag-row">${combine.length ? combine.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</a>`).join("") : `<span class="muted">Base component — not crafted.</span>`}</div>
    <h2>Builds into</h2>
    <div class="tag-row">${into.length ? into.map(n => `<a class="item-chip" href="#/item/${encodeURIComponent(n)}">${thumbHtml((D19.itemIcons || {})[n], n)}${esc(n)}</a>`).join("") : `<span class="muted">—</span>`}</div>
    <div style="margin-top:14px">${favStarBtn("items", it.name, "Save item")}</div>`, returnTo);
}
function openAug19Sheet(name, returnTo) {
  const a = (D19.augments || []).find(x => x.name === name);
  if (!a) return;
  const icon = (D19.augmentIcons || {})[name] || "";
  openSheet(`
    <div class="detail-head">${thumbHtml(icon, a.name)}
      <div><h2 style="margin:0">${esc(a.name)}</h2>
      <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span><span class="pill">${esc(a.tier || "")}</span></div></div>
    </div>
    <p class="kv">${esc(a.bonus || "")}</p>
    <div style="margin-top:14px">${favStarBtn("augments", a.name, "Save augment")}</div>`, returnTo);
}
function openTrait19Sheet(name, returnTo) {
  const holders = d19Champs().filter(c => (c.traits || []).includes(name)).sort((a, b) => a.cost - b.cost || a.name.localeCompare(b.name));
  if (!holders.length && !d19Traits().includes(name)) return;
  openSheet(`
    <div class="detail-head">${thumbHtml((D19.traitIcons || {})[name], name)}
      <div><h2 style="margin:0">${esc(name)}</h2><p class="meta">${holders.length} champions · Set 19 · LIVE</p></div>
    </div>
    <h2>Champions</h2>
    <div class="roster">${holders.map(c => `<a href="#/champ/${encodeURIComponent(c.name)}" title="${esc(c.name)}">${faceHtml(champIcon19(c.name), c.name, COST[c.cost] || "c1")}</a>`).join("")}</div>
    <p class="muted small" style="margin-top:10px">Set 19 · patch ${LIVE_PATCH}. Trait breakpoints come with the app's Set 19 data update.</p>`, returnTo);
}

/* ---------- ITEMS / AUGMENTS / TRAITS — SET 19 LIVE ---------- */
const item19UI = { tab: "items", q: "" };
function renderItems19(tab) {
  if (tab) item19UI.tab = tab;
  $("#view").innerHTML = `
  <section>
    <h1>Set 19 items, augments &amp; traits — LIVE</h1>
    <p class="sub">${esc(LIVE_SET_LABEL)} · patch ${LIVE_PATCH} · tap any row for details</p>
    <div class="chips">
      <a class="chip on" href="#/items">Set 19 LIVE</a>
    </div>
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
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(i => `<a class="row" href="#/item/${encodeURIComponent(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>${esc((i.bonus || [])[0] || "")}${(i.into || []).length ? " · builds into " + i.into.length : ""}</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No items match.</div>`}</div>`;
  } else if (item19UI.tab === "augments") {
    let list = (D19.augments || []).slice().sort((a, b) => a.name.localeCompare(b.name));
    if (q) list = list.filter(a => a.name.toLowerCase().includes(q) || (a.bonus || "").toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(a => `<a class="row" href="#/aug/${encodeURIComponent(a.name)}">${thumbHtml((D19.augmentIcons || {})[a.name], a.name)}<span class="body"><b>${esc(a.name)}</b><span>${esc(a.tier || "")} · ${esc((a.bonus || "").slice(0, 70))}</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No augments match.</div>`}</div>`;
  } else {
    let list = d19Traits();
    if (q) list = list.filter(t => t.toLowerCase().includes(q));
    L.innerHTML = `<div class="list-2col">${list.length ? list.map(t => `<a class="row" href="#/trait/${encodeURIComponent(t)}">${thumbHtml((D19.traitIcons || {})[t], t)}<span class="body"><b>${esc(t)}</b><span>${d19TraitCount(t)} champions</span></span><span class="chev">›</span></a>`).join("") : `<div class="empty">No traits match.</div>`}</div>`;
  }
}

/* ---------- COMPS ---------- */
function renderComps() {
  $("#view").innerHTML = `
  <section>
    <h1>Meta comps</h1>
    <p class="sub">Set 19 is live — its comp tiers are still forming.</p>
    <div class="card gold-border">
      <h3>Set 19 comps — tiers forming</h3>
      <p class="meta">Patch ${LIVE_PATCH} launched ${LIVE_LAUNCH}. Ranked tier lists need games before they settle, so this site does not have Set 19 comp boards yet — they arrive with the app's Set 19 data update. Until then, the live Set 19 tier list is on <a href="${TFTACADEMY_19_URL}" target="_blank" rel="noopener">TFT Academy</a>, and the official notes are on <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">Riot's patch ${LIVE_PATCH} page</a>.</p>
      <div class="btn-row"><a class="btn teal-o" href="${TFTACADEMY_19_URL}" target="_blank" rel="noopener">TFT Academy Set 19 tier list</a></div>
    </div>
  </section>`;
}
/* ---------- PATCHES ---------- */
function renderPatches() {
  $("#view").innerHTML = `
  <section>
    <h1>Patches</h1>
    <p class="sub">Live and upcoming patch status for TFT</p>
    <div class="meta-grid">
      <div class="card gold-border">
        <div class="tag-row"><span class="pill gold">LIVE · ${LIVE_PATCH}</span><span class="pill">Launched ${LIVE_LAUNCH}</span></div>
        <p class="meta" style="margin-top:8px">Set 19 “Prismatic Tour” is live — 94 champions, unlockable champions, 7-cost units, music band traits (K/DA, Pentakill, Heartsteel, True Damage, 8-Bit, Hyperpop) and reworked core items.</p>
        <p class="meta">Champion/item data: Data Dragon ${DD_VERSION}.</p>
        <p class="meta">Full notes: <a href="${OFFICIAL_191_URL}" target="_blank" rel="noopener">Riot — TFT patch ${LIVE_PATCH}</a></p>
      </div>
      <div class="card teal-border">
        <div class="tag-row"><span class="pill teal">NEXT · ${NEXT_PATCH_LABEL}</span></div>
        <p class="meta" style="margin-top:8px">First balance patch for Prismatic Tour, scheduled 15 Dec 2026 (Riot patch calendar).</p>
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
  const champ19Favs = (favs.champs || []).map(id => { const c = D19.championDetails && D19.championDetails[id]; return c ? { name: c.name, cost: c.cost } : null; }).filter(Boolean);
  const item19Favs = (favs.items || []).map(id => { const it = (D19.items || []).find(i => i.name === id); return it ? { name: it.name } : null; }).filter(Boolean);
  const aug19Favs = (favs.augments || []).map(id => { const a = (D19.augments || []).find(x => x.name === id); return a ? { name: a.name } : null; }).filter(Boolean);
  const empty = !champ19Favs.length && !item19Favs.length && !aug19Favs.length;
  $("#view").innerHTML = `
  <section>
    <h1>My favorites</h1>
    <p class="sub">Champions, items and augments save on this device only. Comps will sync with the app again once Set 19 comps arrive — see below.</p>
    <div id="syncCard"></div>
    ${empty ? `<div class="empty">Nothing saved yet.<br><span class="small">Tap ☆ on any champion, item or augment to save it here.</span></div>` : `
    ${champ19Favs.length ? `<h2>Set 19 champions</h2><div class="grid">${champ19Favs.map(c => `<a class="unit ${COST[c.cost] || "c1"}" href="#/champ/${encodeURIComponent(c.name)}">${faceHtml(champIcon19(c.name), c.name)}<span class="nm">${esc(c.name)}</span></a>`).join("")}</div>` : ""}
    ${item19Favs.length ? `<h2>Set 19 items</h2>${item19Favs.map(i => `<a class="row" href="#/item/${encodeURIComponent(i.name)}">${thumbHtml((D19.itemIcons || {})[i.name], i.name)}<span class="body"><b>${esc(i.name)}</b><span>Set 19</span></span></a>`).join("")}` : ""}
    ${aug19Favs.length ? `<h2>Set 19 augments</h2>${aug19Favs.map(a => `<a class="row" href="#/aug/${encodeURIComponent(a.name)}">${thumbHtml((D19.augmentIcons || {})[a.name], a.name)}<span class="body"><b>${esc(a.name)}</b><span>Set 19</span></span></a>`).join("")}` : ""}`}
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
      • Meta comps — TFT Academy (Set 19 comp tiers still forming)<br>
      • Set 19 champion art — sunderarmor.com<br>
      • Old sets are removed when a new set releases, like the app does — this site only ever shows the current live set.<br>
      • Data on this site updates when the site is rebuilt from the app repo — there is no live auto-update on the website yet.</p>
    </div>
    <h2 class="teal">What's in v2 — and what isn't</h2>
    <div class="card">
      <p class="kv">In: Set 19 live (patch ${LIVE_PATCH}), champion/item/augment/trait browsers, patches, on-device favorites, Google sign-in with cloud-synced comp favorites, and a proper desktop website layout.<br><br>
      Not in v2: Set 19 comp tier lists and boards (arrive with the app's Set 19 data update), the floating live-match overlay (Android-only), push notifications, APK self-updates.</p>
    </div>
    <div class="footer">TFT's Helper web v2 · Set 19 live (patch ${LIVE_PATCH}) · Data Dragon ${DD_VERSION}</div>
  </section>`;
  if (window.TFHAuth) window.TFHAuth.paintSyncCard();
}

/* ---------- boot ---------- */
$("#favBtn").addEventListener("click", () => { location.hash = "#/favs"; });
loadData().then(route);

/* Bridge for auth.js (classic scripts: top-level let/const are not on window). */
window.TFH = {
  get favs() { return favs; },
  /* No comp data on the site right now (Set 18 guides were removed with
     the old set; Set 19 comps arrive with the app's Set 19 data update).
     guides stays as an empty array so auth.js comp sync degrades safely:
     cloud comps are not re-added locally and nothing uploads. */
  get guides() { return []; },
  get d19() { return D19; },
  route: route,
  toast: toast,
  toggleFav: toggleFav,
  isFav: isFav,
  saveFavs: saveFavs,
  apiNameToDisplay: apiNameToDisplay
};
