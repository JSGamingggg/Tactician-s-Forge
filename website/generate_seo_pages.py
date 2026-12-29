#!/usr/bin/env python3
"""Generate static SEO pages for Tactician's Forge (website-only, like patch.html).

Usage: python3 generate_seo_pages.py <site-dir>
Reads <site-dir>/data/set19_comps.json + set19_pbe_catalog_preload.json
(+ set19_guides.json for unlocks) and writes:
  comps/<slug>.html, comps/index.html
  champions/<slug>.html, champions/index.html
  items/<slug>.html, items/index.html
  sitemap.xml (hash routes + every static page)
Only existing data is rendered. No source/feed names, no invented stats:
stats-forming comps say so. Deterministic output for identical input.
"""
import html, json, os, re, sys
from urllib.parse import quote
from collections import Counter, defaultdict

BASE = "https://js-tft.co.uk"
FORBIDDEN = ("metatft","tftacademy","mobalytics","blitz.gg","lolchess",
             "tactics.tools","op.gg","communitydragon","data dragon",
             "ddragon","sunderarmor","sourceurl")

def esc(s): return html.escape(str(s if s is not None else ""), quote=True)
def slugify(name):
    s = str(name).lower().replace("&"," and ").replace("'","")
    s = re.sub(r"[^a-z0-9]+","-",s).strip("-")
    return s or "page"
def clean(text):
    t = str(text or "")
    for bad in FORBIDDEN:
        t = re.sub(re.escape(bad), "", t, flags=re.I)
    return re.sub(r"\s+"," ",t).strip()
def trunc(text, n=155):
    t = clean(text)
    return t if len(t) <= n else t[:n-1].rsplit(" ",1)[0] + "…"

CSS = """:root{color-scheme:dark}*{box-sizing:border-box}
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;background:#0a1128;color:#eef2ff;line-height:1.55}
main{max-width:760px;margin:0 auto;padding:24px 18px 48px}h1{font-size:1.7rem;line-height:1.2;margin:.4em 0}
h2{font-size:1.15rem;margin:1.4em 0 .4em}a{color:#f5c451}.muted{color:#aebadd;font-size:.92rem}
.card{background:#131f42;border:1px solid #26366b;border-radius:14px;padding:16px;margin:14px 0}
.btn{display:inline-block;background:#f5c451;color:#0a1128;font-weight:700;text-decoration:none;border-radius:10px;padding:12px 18px;margin:6px 8px 6px 0}
.pill{display:inline-block;background:#26366b;border-radius:999px;padding:2px 10px;margin:2px 4px 2px 0;font-size:.88rem}
ul{padding-left:1.2em}img.icon{width:40px;height:40px;vertical-align:middle;border-radius:8px;margin-right:8px}
.unit{display:inline-block;margin:4px 10px 4px 0}.unit img{width:36px;height:36px;border-radius:8px;vertical-align:middle;margin-right:6px}"""

def page(title, desc, canonical, body, jsonld, image=None):
    img = image or (BASE + "/icon-512.png")
    return f"""<!DOCTYPE html>
<html lang="en-GB">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="description" content="{esc(trunc(desc))}">
<meta name="theme-color" content="#0a1128">
<title>{esc(title)}</title>
<link rel="canonical" href="{esc(canonical)}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Tactician's Forge">
<meta property="og:title" content="{esc(title)}">
<meta property="og:description" content="{esc(trunc(desc))}">
<meta property="og:url" content="{esc(canonical)}">
<meta property="og:image" content="{esc(img)}">
<meta property="og:locale" content="en_GB">
<meta name="twitter:card" content="summary">
<meta name="twitter:title" content="{esc(title)}">
<meta name="twitter:description" content="{esc(trunc(desc))}">
<meta name="twitter:image" content="{esc(img)}">
<link rel="icon" type="image/x-icon" href="/favicon.ico">
<link rel="icon" type="image/png" sizes="192x192" href="/icon-192.png">
<link rel="apple-touch-icon" href="/apple-touch-icon.png">
<script type="application/ld+json">{json.dumps(jsonld, ensure_ascii=False)}</script>
<style>{CSS}</style>
</head>
<body><main>
<p class="muted"><a href="/">Tactician's Forge</a> — unofficial companion for Teamfight Tactics · no ads · no account</p>
{body}
<p class="muted">Unofficial companion — not endorsed by Riot Games. Teamfight Tactics is a trademark of Riot Games, Inc. No accounts, no ads, no analytics; favourites stay on your device.</p>
</main></body></html>
"""

def ld(name, desc, url, about=None):
    d = {"@context":"https://schema.org","@type":"WebPage","name":name,"url":url,
         "description":trunc(desc,300),"inLanguage":"en-GB",
         "isPartOf":{"@type":"WebSite","name":"Tactician's Forge","url":BASE+"/"},
         "about":about or {"@type":"VideoGame","name":"Teamfight Tactics"}}
    return d

def icon_url(path):
    p = str(path or "")
    if p.startswith("assets/"): return "/" + p
    return None  # never hotlink / never expose external icon hosts

def main(argv):
    site = argv[1] if len(argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    def load(rel):
        with open(os.path.join(site, rel), encoding="utf-8") as fh: return json.load(fh)
    comps_data = load("data/set19_comps.json")
    cat = load("data/set19_pbe_catalog_preload.json")
    try: guides = load("data/set19_guides.json")
    except Exception: guides = {}
    set_label = comps_data.get("setName") or "Set 19"
    # Data-trust labels (16 Dec 2026): patch/updated/sample from the data
    # itself; unknown stays unknown, no rank band is carried or implied.
    live_patch = comps_data.get("livePatch") or "patch unknown"
    updated_raw = comps_data.get("liveUpdatedAt") or comps_data.get("updatedAt") or ""
    updated_label = updated_raw.replace("T", " ").replace("Z", " UTC") if updated_raw else "update time unknown"
    def sample_band(games, has_stats):
        if not has_stats: return "no sample yet"
        g = int(games or 0)
        return ("large sample" if g >= 10000 else "moderate sample" if g >= 1000
                else "small sample — tier can move" if g >= 100
                else "very small sample — tier can swing")
    trust_note = ("Ranked-game stats for the patch shown. Sample bands: large = 10,000+ games, "
                  "moderate = 1,000-9,999, small = 100-999, very small = under 100. "
                  "The data does not carry a rank band, so none is shown. "
                  "Tiers come from avg place (S <= 4.15, A <= 4.42, B <= 4.68, else C).")
    live = comps_data.get("live") or []
    champs = cat.get("championDetails") or {}
    champ_icons = cat.get("championIcons") or {}
    item_icons = cat.get("itemIcons") or {}
    items = cat.get("items") or []
    item_names = {i.get("name") for i in items}
    unlocks = {u.get("name"): u for u in (guides.get("unlocks") or [])}

    def norm(s): return re.sub(r"[^a-z0-9]","",str(s).lower())
    champ_by_norm = {norm(k): v for k, v in champs.items()}
    def champ_detail(name): return champs.get(name) or champ_by_norm.get(norm(name))
    icon_by_norm = {norm(k): v for k, v in champ_icons.items()}
    def champ_icon(name): return icon_url(champ_icons.get(name) or icon_by_norm.get(norm(name)))
    def item_icon(name): return icon_url(item_icons.get(name))

    # played-in-comps counts (existing comp boards only)
    champ_items = defaultdict(Counter); item_holders = defaultdict(Counter)
    champ_comps = defaultdict(list); item_comps = defaultdict(list)
    for c in live:
        for h in c.get("hex") or []:
            champ_comps[h.get("unit")].append(c)
            for it in h.get("items") or []:
                if it in item_names:
                    champ_items[h.get("unit")][it] += 1
                    item_holders[it][h.get("unit")] += 1
                    item_comps[it].append(c)

    urls = ["/", "/patch.html"]
    hash_routes = ["#/browse","#/comps","#/builder","#/finder","#/champs","#/tierlist",
                   "#/items","#/patches","#/guides","#/unlocks","#/quests","#/collab",
                   "#/leveling","#/econ","#/tools","#/beginner","#/positioning",
                   "#/player","#/favs","#/about","#/daily","#/tierbuilder","#/early"]
    written = []
    def write(rel, content):
        p = os.path.join(site, rel)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        low = content.lower()
        for bad in FORBIDDEN:
            assert bad not in low, f"forbidden {bad} in {rel}"
        with open(p, "w", encoding="utf-8") as fh: fh.write(content)
        written.append(rel)

    def unit_link(name):
        d = champ_detail(name)
        label = esc(name)
        ic = champ_icon(name)
        img = f'<img src="{esc(ic)}" alt="" loading="lazy">' if ic else ""
        if d: return f'<span class="unit">{img}<a href="/champions/{slugify(d.get("name") or name)}.html">{label}</a></span>'
        return f'<span class="unit">{img}{label}</span>'
    def item_link(name):
        ic = item_icon(name)
        img = f'<img src="{esc(ic)}" alt="" loading="lazy">' if ic else ""
        if name in item_names:
            return f'<span class="unit">{img}<a href="/items/{slugify(name)}.html">{esc(name)}</a></span>'
        return f'<span class="unit">{img}{esc(name)}</span>'

    # ---- comps (LIVE; PBE boards duplicate LIVE, so one canonical page each) ----
    comp_links = []
    seen = set()
    for c in sorted(live, key=lambda x: (x.get("tier") or "Z", x.get("avgPlacement") or 99, x.get("title") or "")):
        slug = slugify(c.get("slug") or c.get("title") or c.get("id"))
        if slug in seen: slug = slug + "-" + slugify(c.get("id"))[-8:]
        seen.add(slug)
        url = f"{BASE}/comps/{slug}.html"; urls.append(f"/comps/{slug}.html")
        title = clean(c.get("title")); tier = c.get("tier") or "?"
        tier_label = "unrated (stats forming)" if tier == "X" else tier + "-tier"
        has_stats = bool(c.get("games")) and c.get("avgPlacement") is not None and not c.get("statsForming")
        stats = (f"Avg place {c['avgPlacement']} · Top 4 {c.get('top4Rate')}% · Win {c.get('winRate')}% · "
                 f"Pick rate {c.get('pickRate')}% · {int(c['games']):,} games ({sample_band(c.get('games'), True)})"
                 if has_stats else "Stats forming — no ranked figures yet for this comp (no sample yet).")
        trust = f"LIVE · {live_patch} · {sample_band(c.get('games'), has_stats)} · data updated {updated_label}"
        desc = f"{title} TFT comp ({set_label}): {tier_label}, {clean(c.get('playstyle'))}. {stats}. Board, items, early game and augments."
        board = "".join(
            f'<li>{unit_link(h.get("unit"))} — {esc(h.get("cost"))} cost'
            + (" · carry" if h.get("carry") else "") + (" · 3★" if (h.get("stars") or 0) >= 3 else "")
            + (": " + ", ".join(esc(i) for i in h.get("items") or []) if h.get("items") else "") + "</li>"
            for h in c.get("hex") or [])
        early = "".join(f"<li>{unit_link(u.get('unit'))}</li>" for u in c.get("early") or [])
        tips = "".join(f"<li><b>{esc(clean(t.get('stage')))}:</b> {esc(clean(t.get('tip')))}</li>" for t in c.get("tips") or [])
        augs = "".join(f'<span class="pill">{esc(a)}</span>' for a in c.get("augments") or [])
        traits = "".join(f'<span class="pill">{esc(t)}</span>' for t in c.get("traits") or [])
        body = f"""<h1>{esc(title)} — TFT comp</h1>
<p><span class="pill">{esc(tier_label)}</span><span class="pill">{esc(clean(c.get('playstyle')))}</span>{f'<span class="pill">Difficulty: {esc(c["difficulty"].title())}</span>' if c.get('difficulty') else ''}<span class="pill">{esc(set_label)} · LIVE · {esc(live_patch)}</span></p>
<div class="card"><h2>Ranked stats</h2><p>{esc(stats)}</p><p class="muted">{esc(trust)}. {esc(trust_note)}</p>
<p><a class="btn" href="/#/comp/{esc(quote(str(c.get('id'))))}">Open this comp in the app</a> <a class="btn" href="/comps/">All meta comps</a></p></div>
<h2>Traits</h2><p>{traits or '—'}</p>
<h2>Final board</h2><ul>{board}</ul>
{f'<h2>Early game</h2><ul>{early}</ul>' if early else ''}
{f'<h2>Augments that fit</h2><p>{augs}</p>' if augs else ''}
{f'<h2>Stage tips</h2><ul>{tips}</ul>' if tips else ''}
<p class="muted">Board, items and stats update automatically with the live meta. Open the comp above for the hex board, levelling guide and Team Planner code.</p>"""
        write(f"comps/{slug}.html", page(f"{title} TFT Comp — {tier_label} {set_label} | Tactician's Forge",
              desc, url, body, ld(f"{title} TFT comp", desc, url),
              (BASE + champ_icon(c.get("carryName"))) if c.get("carryName") and champ_icon(c.get("carryName")) else None))
        comp_links.append((tier_label, title, slug, stats, c.get("playstyle") or ""))
    body = ("<h1>TFT meta comps — " + esc(set_label) + "</h1><p>Every live comp with its tier, board, items and ranked stats. No ad networks, no account.</p>"
            + f"<p class=\"muted\">LIVE · {esc(live_patch)} · data updated {esc(updated_label)}. {esc(trust_note)}</p>") + "".join(
        f'<div class="card"><h2><a href="/comps/{s}.html">{esc(t)}</a> <span class="pill">{esc(tier)}</span><span class="pill">{esc(clean(ps))}</span></h2><p class="muted">{esc(st)}</p></div>'
        for tier, t, s, st, ps in comp_links)
    write("comps/index.html", page(f"TFT Meta Comps — {set_label} Tier List | Tactician's Forge",
          f"All {len(comp_links)} live TFT comps for {set_label} with tiers, boards, items and ranked stats.",
          BASE + "/comps/", body, ld("TFT meta comps", "Live TFT comps with tiers and ranked stats.", BASE + "/comps/")))
    urls.append("/comps/")

    # ---- champions ----
    champ_links = []
    for name in sorted(champs, key=lambda n: ((champs[n].get("cost") or 9), n)):
        d = champs[name]; slug = slugify(d.get("name") or name)
        url = f"{BASE}/champions/{slug}.html"; urls.append(f"/champions/{slug}.html")
        traits = d.get("traits") or []
        desc = f"{name} in TFT {set_label}: {d.get('cost')}-cost, {' · '.join(traits)}. Ability {clean(d.get('abilityName'))}, suggested items and comps that play {name}."
        played = champ_items.get(name) or champ_items.get(d.get("name")) or Counter()
        played_html = "".join(f"<li>{item_link(i)} — played in {n} listed comp board{'s' if n != 1 else ''}</li>"
                              for i, n in played.most_common(6))
        my_comps = champ_comps.get(name) or champ_comps.get(d.get("name")) or []
        seen_c, comp_rows = set(), []
        for c in my_comps:
            if c.get("id") in seen_c: continue
            seen_c.add(c.get("id"))
            _hs = bool(c.get("games")) and c.get("avgPlacement") is not None and not c.get("statsForming")
            comp_rows.append(f'<li><a href="/comps/{slugify(c.get("slug") or c.get("title"))}.html">{esc(clean(c.get("title")))}</a> — {esc("unrated (stats forming)" if c.get("tier") == "X" else str(c.get("tier")) + "-tier")}'
                             + (f' · avg {esc(c.get("avgPlacement"))} · {int(c["games"]):,} games ({sample_band(c.get("games"), True)})' if _hs else ' · stats forming')
                             + f' · LIVE · {esc(live_patch)} · data updated {esc(updated_label)}</li>')
        unlock = unlocks.get(name) or unlocks.get(d.get("name"))
        ic = champ_icon(name)
        body = f"""<h1>{f'<img class="icon" src="{esc(ic)}" alt="">' if ic else ''}{esc(name)} — TFT champion</h1>
<p><span class="pill">{esc(d.get('cost'))} cost</span>{''.join(f'<span class="pill">{esc(t)}</span>' for t in traits)}<span class="pill">{esc(set_label)}</span></p>
<div class="card"><h2>Ability — {esc(clean(d.get('abilityName')))}</h2><p>{esc(clean(d.get('abilityDescription')))}</p>
<p><a class="btn" href="/#/champ/{esc(quote(name))}">Open {esc(name)} in the app</a> <a class="btn" href="/champions/">All champions</a></p></div>
{f'<h2>Unlock</h2><p>{esc(clean(unlock.get("condition")))}{" Level " + esc(unlock["level"]) + " required." if unlock.get("level") else ""}</p>' if unlock else ''}
<h2>Suggested items</h2><p>{''.join(item_link(i) for i in (d.get('items') or []) if i in item_names) or '—'}</p>
{f'<h2>Played in current comps</h2><p class="muted">Items actually played on {esc(name)} across the {len(live)} listed live comp boards (LIVE · {esc(live_patch)} · data updated {esc(updated_label)}) — a count of boards, not a performance stat.</p><ul>{played_html}</ul>' if played_html else ''}
{f'<h2>Comps that play {esc(name)}</h2><ul>{"".join(comp_rows[:12])}</ul>' if comp_rows else '<p class="muted">Not in a listed live comp board right now.</p>'}"""
        write(f"champions/{slug}.html", page(f"{name} TFT — {d.get('cost')}-Cost {' · '.join(traits)} | Tactician's Forge",
              desc, url, body, ld(f"{name} TFT champion", desc, url), (BASE + ic) if ic else None))
        champ_links.append((d.get("cost"), name, slug, traits))
    body = "<h1>TFT champions — " + esc(set_label) + "</h1><p>Every champion by cost, with traits, ability, suggested items and the comps that play them.</p>" + "".join(
        f'<div class="card"><h2><a href="/champions/{s}.html">{esc(n)}</a> <span class="pill">{esc(cost)} cost</span></h2><p class="muted">{esc(" · ".join(tr))}</p></div>'
        for cost, n, s, tr in champ_links)
    write("champions/index.html", page(f"TFT Champions — {set_label} Roster by Cost | Tactician's Forge",
          f"All {len(champ_links)} TFT champions in {set_label} by cost, with traits, abilities and suggested items.",
          BASE + "/champions/", body, ld("TFT champions", "Champion roster by cost.", BASE + "/champions/")))
    urls.append("/champions/")

    # ---- items ----
    item_links = []
    for it in sorted(items, key=lambda i: i.get("name") or ""):
        name = it.get("name"); slug = slugify(name)
        url = f"{BASE}/items/{slug}.html"; urls.append(f"/items/{slug}.html")
        bonus = " ".join(clean(b) for b in it.get("bonus") or [])
        combine = [n for n in it.get("combine") or [] if n in item_names]
        into = [n for n in it.get("into") or [] if n in item_names]
        kind = "Artifact" if it.get("artifact") else ("Radiant item" if it.get("radiant") else
               ("Component" if not combine and into else ("Completed item" if combine else "Item")))
        desc = f"{name} in TFT {set_label} ({kind.lower()}): {bonus} Recipe, builds-into and champions who play it in current comps."
        holders = item_holders.get(name) or Counter()
        holders_html = "".join(f"<li>{unit_link(u)} — {n} listed comp board{'s' if n != 1 else ''}</li>"
                               for u, n in holders.most_common(8))
        ic = item_icon(name)
        body = f"""<h1>{f'<img class="icon" src="{esc(ic)}" alt="">' if ic else ''}{esc(name)} — TFT item</h1>
<p><span class="pill">{esc(kind)}</span><span class="pill">{esc(set_label)}</span></p>
<div class="card"><h2>What it does</h2><p>{esc(bonus) or '—'}</p>
<p><a class="btn" href="/#/item/{esc(quote(name))}">Open {esc(name)} in the app</a> <a class="btn" href="/items/">All items</a></p></div>
<h2>Built from</h2><p>{''.join(item_link(n) for n in combine) if combine else ('Not craftable.' if name.endswith(' Emblem') else 'Base component — not crafted.')}</p>
<h2>Builds into</h2><p>{''.join(item_link(n) for n in into) if into else '—'}</p>
{f'<h2>Played on, in current comps</h2><p class="muted">Champions holding {esc(name)} across the {len(live)} listed live comp boards (LIVE · {esc(live_patch)} · data updated {esc(updated_label)}) — a count of boards, not a performance stat.</p><ul>{holders_html}</ul>' if holders_html else ''}"""
        write(f"items/{slug}.html", page(f"{name} TFT Item — Recipe & Best Holders | Tactician's Forge",
              desc, url, body, ld(f"{name} TFT item", desc, url), (BASE + ic) if ic else None))
        item_links.append((name, slug, kind, bonus))
    body = "<h1>TFT items — " + esc(set_label) + "</h1><p>Components, completed items, emblems and artifacts with recipes and what they build into.</p>" + "".join(
        f'<div class="card"><h2><a href="/items/{s}.html">{esc(n)}</a> <span class="pill">{esc(k)}</span></h2><p class="muted">{esc(trunc(b,140))}</p></div>'
        for n, s, k, b in item_links)
    write("items/index.html", page(f"TFT Items — {set_label} Recipes & Components | Tactician's Forge",
          f"All {len(item_links)} TFT items in {set_label} with recipes, effects and builds-into.",
          BASE + "/items/", body, ld("TFT items", "Items with recipes and effects.", BASE + "/items/")))
    urls.append("/items/")

    # ---- sitemap: static pages first, hash routes kept for the app shell ----
    # Audit #63 (27 Dec 2026): fragment URLs (#/...) are stripped by
    # crawlers, so the 23 hash-route entries were dead weight that made
    # SEO coverage look bigger than it is. The sitemap lists only real,
    # crawlable URLs; the hash routes stay reachable in the app itself.
    locs = [BASE + u for u in urls]
    sitemap = '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' + \
        "".join(f"  <url><loc>{esc(u)}</loc></url>\n" for u in locs) + "</urlset>\n"
    with open(os.path.join(site, "sitemap.xml"), "w", encoding="utf-8") as fh: fh.write(sitemap)
    print(f"seo pages OK: {len(comp_links)} comps, {len(champ_links)} champions, "
          f"{len(item_links)} items, {len(locs)} sitemap urls")
    return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv))
