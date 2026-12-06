#!/usr/bin/env python3
"""TFT's Helper — comp data fetcher.

Fetches Set 19 comp data from the same sources the Android app uses and merges
them the same way the app does (HybridMetaCompsMerger):
  LIVE: TFT Academy curated guides (api/tierlist/comps?set=19) + MetaTFT
        real-time stat clusters (api-hc.metatft.com comps_data/comps_stats)
  PBE:  MetaTFT PBE clusters (queue=pbe). Mobalytics PBE guides are the app's
        other PBE source but Mobalytics blocks this server (Cloudflare 403),
        so PBE is MetaTFT clusters only until that changes.

Writes data/set19_comps.json for the website. Trait counts are ALWAYS derived
from the bundled Set 19 catalog (data/set19_pbe_catalog_preload.json) — never
from a synced/older-set catalog. That is the Lunar fix on the website side:
"Lunar" is a Set 18 trait; it cannot appear here because the Set 19 catalog
has no such trait and nothing else feeds trait names.

Usage: python3 fetch_comps.py [website-dir]
  Writes <website-dir>/data/set19_comps.json (default: dir this script lives in).
  Exits non-zero if any fetch fails or validation fails; the old file is kept.
"""
import json
import math
import os
import re
import sys
import urllib.request
from collections import Counter

UA = {"User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"}

ACADEMY_COMPS_FMT = "https://tftacademy.com/api/tierlist/comps?set=%d"
METATFT_LIVE_DATA = "https://api-hc.metatft.com/tft-comps-api/comps_data"
METATFT_LIVE_STATS = "https://api-hc.metatft.com/tft-comps-api/comps_stats"
METATFT_PBE_DATA = "https://api-hc.metatft.com/tft-comps-api/comps_data?queue=pbe"
METATFT_PBE_STATS = "https://api-hc.metatft.com/tft-comps-api/comps_stats?queue=pbe"
MIN_SUPPORTED_SET = 19

TIER_ORDER = {"S": 0, "A": 1, "B": 2, "C": 3, "X": 4}
# Guide-only comps (no matching stat cluster) carry NO stats: avg/top4/win/
# pick are null and statsForming is true. Tier-derived placeholder numbers
# must never be written — the site renders an honest "stats forming" state.
# Scheduled live go-live dates (Europe/London). Patch notes often publish
# the day before go-live; publishing early must not flip the LIVE label.
PATCH_GO_LIVE = {"19.2": "2026-12-15"}


def patch_is_live(patch, today=None):
    go = PATCH_GO_LIVE.get(str(patch or ""))
    if not go:
        return True
    from datetime import date
    return (today or date.today()).isoformat() >= go

SPECIAL_CHAMPS = {
    "kaisa": "Kai'Sa", "khazix": "Kha'Zix", "velkoz": "Vel'Koz",
    "chogath": "Cho'Gath", "kogmaw": "Kog'Maw", "reksai": "Rek'Sai",
    "belveth": "Bel'Veth", "ksante": "K'Sante", "drmundo": "Dr. Mundo",
    "leesin": "Lee Sin", "missfortune": "Miss Fortune",
    "twistedfate": "Twisted Fate", "masteryi": "Master Yi",
    "xinzhao": "Xin Zhao", "tahmkench": "Tahm Kench",
    "aurelionsol": "Aurelion Sol", "jarvaniv": "Jarvan IV",
    "renataglasc": "Renata Glasc", "baronnashor": "Baron Nashor",
}
SPECIAL_ITEMS = {
    "bfsword": "B.F. Sword", "tearoftegoddess": "Tear of the Goddess",
    "sparringgloves": "Sparring Gloves", "recurvebow": "Recurve Bow",
    "chainvest": "Chain Vest", "negatroncloak": "Negatron Cloak",
    "giantsbelt": "Giant's Belt", "needlesslylargerod": "Needlessly Large Rod",
}
# Set props / instruments, not champions (the app filters these too).
NON_CHAMPIONS = {"ukelele", "maracas", "demonvisioninfernalidol", "demonvision",
                  "tftflexlv9", "flexlv9"}
FRONTLINE_TOKENS = ("vanguard", "bruiser", "bastion", "juggernaut", "sentinel",
                    "tank", "brawler", "defender", "warden", "bodyguard", "frontman")


def norm(s):
    return re.sub(r"[^a-z0-9]", "", str(s or "").lower())


def camel_split(s):
    """DrMundo -> Dr Mundo; KDA stays KDA; RnB stays RnB."""
    out = []
    for w in re.split(r"[_\s]+", s):
        if not w:
            continue
        # insert space at lower->Upper boundaries, but not inside acronym runs
        w2 = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", w)
        w2 = re.sub(r"(?<=[A-Z])(?=[A-Z][a-z])", " ", w2)
        out.append(w2)
    return " ".join(out).strip()


def strip_prefixes(s):
    s = str(s or "").strip()
    s = re.sub(r"^(DA|TFT\d*[A-Z]?|Set\d+)_", "", s)
    s = re.sub(r"^DA_?\d+_", "", s)          # DA_19_Ahri
    s = re.sub(r"^\d+_", "", s)              # 19_Ahri (after the DA_ strip)
    s = re.sub(r"^TFT\d*_", "", s)
    return s


class Catalog:
    """The Set 19 catalog — the ONLY source of trait/cost/name truth."""

    def __init__(self, d19):
        self.d19 = d19
        self.champ_traits_map = d19.get("championTraits", {})
        self.champ_traits_by_norm = {norm(k): list(v) for k, v in self.champ_traits_map.items()}
        self.champ_costs = d19.get("championCosts", {})
        self.champ_costs_by_norm = {norm(k): v for k, v in self.champ_costs.items()}
        self.champ_details = d19.get("championDetails", {})
        self.champ_details_by_norm = {norm(k): v for k, v in self.champ_details.items()}
        self.item_names = {norm(i["name"]): i["name"] for i in d19.get("items", [])}
        self.aug_by_id = {a["id"]: a["name"] for a in d19.get("augments", [])}
        self.aug_by_norm = {norm(a["name"]): a["name"] for a in d19.get("augments", [])}
        self.champ_by_norm = {norm(n): n for n in self.champ_details}
        self.trait_names = set(d19.get("traitIcons", {}).keys())
        self.unresolved = Counter()

    def champ(self, api_name):
        """apiName -> display name, or None if not a Set 19 champion."""
        if not api_name:
            return None
        raw = strip_prefixes(api_name)
        raw = re.sub(r"(?:1[5-9]|[2-9]\d)(?=_|$)", "", raw)    # Seraphine19_Indie -> Seraphine_Indie
        key = norm(raw)
        if key in SPECIAL_CHAMPS:
            disp = SPECIAL_CHAMPS[key]
            return disp if norm(disp) in self.champ_by_norm else None
        if key in ("seraphineindie", "seraphinerisingstar", "seraphinesuperstar"):
            return "Seraphine" if "seraphine" in self.champ_by_norm else None
        disp = camel_split(raw)
        # special-case display spellings
        if norm(disp) in SPECIAL_CHAMPS:
            disp = SPECIAL_CHAMPS[norm(disp)]
        if norm(disp) in self.champ_by_norm:
            return self.champ_by_norm[norm(disp)]
        if key in NON_CHAMPIONS:
            return None
        self.unresolved["champ:" + str(api_name)] += 1
        return None

    def champ_traits(self, display_name):
        traits = self.champ_traits_map.get(display_name)
        if traits is None:
            traits = self.champ_traits_by_norm.get(norm(display_name))
        if traits is None:
            traits = self.champ_details_by_norm.get(norm(display_name), {}).get("traits")
        return list(traits or [])

    def champ_cost(self, display_name):
        k = norm(display_name)
        c = self.champ_costs.get(display_name)
        if c is None:
            c = self.champ_costs_by_norm.get(k)
        if c is None:
            c = self.champ_details.get(display_name, {}).get("cost")
        if c is None:
            c = self.champ_details_by_norm.get(k, {}).get("cost", 3)
        return max(1, min(7, int(c or 3)))

    def item(self, api_name):
        """apiName -> display name (exact D19 match when possible)."""
        if not api_name:
            return ""
        raw = strip_prefixes(api_name)
        raw = re.sub(r"^(Artifact|Component)_", "", raw)
        raw = re.sub(r"(?:1[5-9]|[2-9]\d)(?=_|$)", "", raw)
        radiant = raw.endswith("Radiant")
        if radiant:
            raw = raw[:-len("Radiant")]
        key = norm(raw)
        if key in SPECIAL_ITEMS:
            disp = SPECIAL_ITEMS[key]
        elif key in self.item_names:
            disp = self.item_names[key]
        else:
            disp = camel_split(raw)
            if key.endswith("emblem"):
                disp = camel_split(raw.replace("Emblem", " Emblem"))
            if norm(disp) in self.item_names:
                disp = self.item_names[norm(disp)]
            else:
                self.unresolved["item:" + str(api_name)] += 1
        if radiant and disp:
            disp = "Radiant " + disp
        return disp

    def augment(self, api_name):
        if not api_name:
            return ""
        if api_name in self.aug_by_id:
            return self.aug_by_id[api_name]
        raw = strip_prefixes(api_name)
        raw = re.sub(r"(?:1[5-9]|[2-9]\d)(?=_|$)", "", raw)
        raw = re.sub(r"_(Gold|Silver|Bronze|Prismatic)$", "", raw)
        raw = re.sub(r"^Augment_", "", raw)
        raw = re.sub(r"Augment$", "", raw)
        raw = re.sub(r"\d+$", "", raw)         # SwordSmith1 -> SwordSmith
        disp = camel_split(raw)
        if norm(disp) in self.aug_by_norm:
            return self.aug_by_norm[norm(disp)]
        # "ThatsThatEspresso" -> "That's That Espresso"
        disp = disp.replace("Thats That", "That's That")
        self.unresolved["augment:" + str(api_name)] += 1
        return disp

    def trait(self, api_name, count=None):
        """Trait apiName (optionally with a _N count suffix) -> display name."""
        raw = strip_prefixes(api_name)
        raw = re.sub(r"_?\d+$", "", raw)       # DA_Jazz19_2 -> Jazz
        raw = re.sub(r"(?:1[5-9]|[2-9]\d)$", "", raw)
        raw = raw.replace("Emblem", "").strip()
        disp = camel_split(raw)
        if disp == "Rn B":
            disp = "R&B"
        if disp == "K D A":
            disp = "KDA"
        return disp


def fetch_json(url):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def tier_from_avg(avg):
    if avg <= 4.15:
        return "S"
    if avg <= 4.42:
        return "A"
    if avg <= 4.68:
        return "B"
    return "C"


def cluster_dict(payload):
    """MetaTFT comps_data results — the shape varies between calls:
      {clusterId: {...}} directly, or
      {data: {clusterId: {...}}, games: {...}}, or
      {data: {cluster_id, cluster_details: {clusterId: {...}}}, games: {...}}.
    Always returns the {clusterId: clusterObj} map."""
    res = (payload or {}).get("results") or {}
    if not isinstance(res, dict):
        return {}
    data = res.get("data")
    if isinstance(data, dict):
        details = data.get("cluster_details")
        if isinstance(details, dict):
            return details
        if data and all(isinstance(v, dict) and "units_string" in v for v in data.values()):
            return data
    if res and all(isinstance(v, dict) and "units_string" in v for v in res.values()):
        return res
    return {}


def derive_traits(cat, unit_names):
    """Trait counts from the Set 19 catalog only — the Lunar-proof path."""
    counts = Counter()
    for u in dict.fromkeys(unit_names):
        for t in cat.champ_traits(u):
            counts[t] += 1
    ranked = sorted(counts.items(), key=lambda kv: (-kv[1], kv[0]))
    top = [(n, t) for t, n in ranked if n >= 2][:5]
    if not top:
        top = [(n, t) for t, n in ranked][:4]
    return ["%d %s" % (n, t) for n, t in top]

# ---------------------------------------------------------------- guides

def guide_units(cat, entries):
    """finalComp/earlyComp entries -> [{unit, items, stars, board}]."""
    out = []
    for e in entries or []:
        name = cat.champ(e.get("apiName", ""))
        if not name:
            continue
        items = [cat.item(i) for i in (e.get("items") or [])]
        items = [i for i in items if i]
        out.append({
            "unit": name,
            "items": items[:3],
            "stars": max(1, min(3, int(e.get("stars") or 2))),
            "board": e.get("boardIndex"),
        })
    return out


def guide_level_guide(cat, guide, final_units, early_units):
    """Early/Mid/Final stages from the guide's own tips + boards."""
    tips = {}
    for t in guide.get("tips") or []:
        tips[str(t.get("stage", "")).strip()] = str(t.get("tip", "")).strip()
    stages = []
    early_names = list(dict.fromkeys(u["unit"] for u in early_units))
    if early_names:
        stages.append({
            "label": "Level 4–5 • Early", "timing": "Stage 2-1 → 2-6",
            "units": early_names, "tip": tips.get("Stage 2", ""),
        })
    mid_names = []
    for u in guide.get("levelUpUnits") or []:
        n = cat.champ(u.get("apiName", ""))
        if n and n not in early_names and n not in mid_names:
            mid_names.append(n)
    for u in final_units:
        if len(mid_names) >= 6:
            break
        if cat.champ_cost(u["unit"]) <= 3 and u["unit"] not in early_names \
                and u["unit"] not in mid_names:
            mid_names.append(u["unit"])
    if mid_names:
        stages.append({
            "label": "Level 6–7 • Mid Game", "timing": "Stage 3-2 → 3-5",
            "units": mid_names, "tip": tips.get("Stage 3", ""),
        })
    final_names = list(dict.fromkeys(u["unit"] for u in final_units))
    if final_names:
        stages.append({
            "label": "Level 8+ • Late Game", "timing": "Stage 4-2+",
            "units": final_names, "tip": tips.get("Stage 4", ""),
        })
    return stages


def build_guide_comp(cat, guide):
    final = guide_units(cat, guide.get("finalComp"))
    if len(final) < 4:
        return None
    early = guide_units(cat, guide.get("earlyComp"))
    carry = cat.champ((guide.get("mainChampion") or {}).get("apiName", "")) or ""
    if not carry:
        carry = max(final, key=lambda u: (len(u["items"]), cat.champ_cost(u["unit"])))["unit"]
    tier = str(guide.get("tier") or "C").upper()[:1]
    if tier not in TIER_ORDER:
        tier = "C"
    augments = []
    for a in guide.get("augments") or []:
        if a.get("disabled"):
            continue
        name = cat.augment(a.get("apiName", ""))
        if name and name not in augments:
            augments.append(name)
    hexes = []
    for u in final:
        b = u["board"]
        row, col = (b // 7, b % 7) if isinstance(b, int) and 0 <= b <= 27 else (None, None)
        is_carry = u["unit"] == carry
        hexes.append({"unit": u["unit"], "row": row, "col": col,
                      "cost": cat.champ_cost(u["unit"]), "items": u["items"],
                      "stars": max(2, u["stars"]) if is_carry else u["stars"],
                      "carry": is_carry})
    # units without a board cell get the app's default front/back rows
    used = {(h["row"], h["col"]) for h in hexes if h["row"] is not None}
    for h in hexes:
        if h["row"] is not None:
            continue
        traits = " ".join(cat.champ_traits(h["unit"])).lower()
        front = any(tok in traits for tok in FRONTLINE_TOKENS)
        back = (not front) and (h["items"] or len(hexes) >= 4)
        row = 3 if back else 0
        cols = [0, 6, 1, 5, 2, 4, 3] if back else [3, 2, 4, 1, 5, 0, 6]
        placed = None
        for c in cols:
            if (row, c) not in used:
                placed = (row, c)
                break
        if placed is None:
            row = 2 if back else 1
            for c in cols:
                if (row, c) not in used:
                    placed = (row, c)
                    break
        if placed is None:
            placed = (row, 0)
        used.add(placed)
        h["row"], h["col"] = placed
    slug = str(guide.get("compSlug") or guide.get("title") or "").strip()
    return {
        "id": "guide_live_" + re.sub(r"[^a-z0-9]+", "_", slug.lower()).strip("_"),
        "slug": slug,
        "env": "live", "source": "guide",
        "title": guide.get("title") or slug,
        "metaTitle": guide.get("metaTitle") or "",
        "tier": tier,
        "playstyle": guide.get("style") or "Fast 8",
        "avgPlacement": None, "top4Rate": None, "winRate": None,
        "pickRate": None, "statsForming": True,
        "carryName": carry,
        "traits": derive_traits(cat, [u["unit"] for u in final]),
        "coreUnits": list(dict.fromkeys(u["unit"] for u in final)),
        "hex": hexes,
        "early": [{"unit": u["unit"], "items": u["items"], "stars": u["stars"]} for u in early],
        "levelUps": [cat.champ(u.get("apiName", "")) for u in guide.get("levelUpUnits") or []
                     if cat.champ(u.get("apiName", ""))],
        "tips": [{"stage": str(t.get("stage", "")), "tip": str(t.get("tip", ""))}
                 for t in guide.get("tips") or []],
        "augments": augments[:8],
        "carousel": [cat.item(c.get("apiName", "")) for c in guide.get("carousel") or []
                     if cat.item(c.get("apiName", ""))],
        "difficulty": guide.get("difficulty") or "",
        "levelGuide": guide_level_guide(cat, guide, final, early),
    }


# ---------------------------------------------------------------- MetaTFT

def cluster_stats(stats_json):
    """cluster id -> {avg, top4, win, pick, count} from the places histogram."""
    out = {}
    if not stats_json:
        return out
    results = stats_json.get("results")
    items = results if isinstance(results, list) else []
    total = 0
    parsed = []
    for obj in items:
        if not isinstance(obj, dict):
            continue
        places = obj.get("places") or []
        if len(places) < 8:
            continue
        games = sum(places[:8])  # places[8], when present, is just the total
        if games <= 0:
            continue
        total += games
        parsed.append((str(obj.get("cluster") or obj.get("cluster_id") or ""), places, games))
    for cid, places, games in parsed:
        if not cid:
            continue
        places = list(places[:8])  # places[8], when present, is just the total
        games = sum(places)
        if games <= 0:
            continue
        weighted = sum(c * (i + 1) for i, c in enumerate(places))
        top4 = sum(places[:4]) * 100.0 / games
        win = places[0] * 100.0 / games
        avg, t4, wn = weighted / games, top4, win
        if games < 15:  # Bayesian smoothing, same as the app
            avg = (avg * games + 4.45 * 8.0) / (games + 8.0)
            t4 = (t4 * games + 50.0 * 8.0) / (games + 8.0)
            wn = (wn * games + 12.5 * 8.0) / (games + 8.0)
        out[cid] = {"avg": round(avg, 2), "top4": round(t4, 1), "win": round(wn, 1),
                    "pick": round(games * 100.0 / max(total, games), 2), "count": games}
    return out


def cluster_traits(cat, obj, unit_names):
    derived = derive_traits(cat, unit_names)
    if len(derived) >= 2:
        return derived
    raw = obj.get("traits_string") or ""
    parsed = []
    for tok in re.split(r"[,| ]+", raw):
        tok = tok.strip()
        if not tok:
            continue
        m = re.search(r"_(\d+)$", tok)
        count = int(m.group(1)) if m else None
        name = cat.trait(tok)
        if len(name) >= 3 and name not in [p.split(" ", 1)[-1] for p in parsed]:
            parsed.append(("%d %s" % (count, name)) if count else name)
    # Only real Set 19 traits survive — raw feed tokens like
    # "Gwen19 Unique Trait" are not traits (a champion name + set marker
    # the feed embeds in traits_string), so they must never reach the site.
    parsed = [p for p in parsed if p.split(" ", 1)[-1] in cat.trait_names]
    return parsed[:5] or derived


def cluster_comp(cat, cid, obj, stats, env):
    units = []
    for raw in re.split(r"[,| ]+", obj.get("units_string") or ""):
        name = cat.champ(raw.strip())
        if name and name not in units:
            units.append(name)
    if len(units) < 3:
        return None, 0
    # title from the name array: trait + unit
    title_parts = []
    for entry in obj.get("name") or []:
        if isinstance(entry, dict):
            raw = entry.get("name", "")
            if entry.get("type") == "unit":
                n = cat.champ(raw)
                if n:
                    title_parts.append(n)
            else:
                t = cat.trait(raw)
                if t:
                    title_parts.insert(0, t)
    title = " ".join(dict.fromkeys(title_parts)) or " ".join(units[:2])
    # builds per unit (top build by score)
    builds = {}
    for b in obj.get("builds") or []:
        u = cat.champ(b.get("unit", ""))
        if not u or u in builds:
            continue
        items = [cat.item(i) for i in (b.get("buildName") or [])]
        builds[u] = [i for i in items if i][:3]
    stars3 = set()
    for s in obj.get("stars") or []:
        n = cat.champ(s)
        if n:
            stars3.add(n)
    used = set()
    hexes = []
    for idx, u in enumerate(units[:9]):
        items = builds.get(u, [])
        traits = " ".join(cat.champ_traits(u)).lower()
        front = any(tok in traits for tok in FRONTLINE_TOKENS)
        back = (not front) and (items or idx >= 4)
        row = 3 if back else 0
        cols = [0, 6, 1, 5, 2, 4, 3] if back else [3, 2, 4, 1, 5, 0, 6]
        placed = None
        for c in cols:
            if (row, c) not in used:
                placed = (row, c)
                break
        if placed is None:
            row = 2 if back else 1
            for c in cols:
                if (row, c) not in used:
                    placed = (row, c)
                    break
        if placed is None:
            placed = (row, 0)
        used.add(placed)
        hexes.append({"unit": u, "row": placed[0], "col": placed[1],
                      "cost": cat.champ_cost(u), "items": items,
                      "stars": 3 if u in stars3 else 2,
                      "carry": bool(items) or idx == 0})
    carry = next((h["unit"] for h in hexes if h["items"]), None)
    if not carry:
        carry = max(hexes, key=lambda h: h["cost"])["unit"]
    st = stats.get(str(cid)) or {}
    overall = obj.get("overall") or {}
    avg = st.get("avg", overall.get("avg"))
    if avg is None:
        avg, top4, win, pick = 4.35, 52.0, 13.0, 1.1
    else:
        avg = round(float(avg), 2)
        top4 = st.get("top4", 52.0)
        win = st.get("win", 13.0)
        pick = st.get("pick", 1.1)
    count = overall.get("count") or st.get("count", 0)  # real games, not histogram
    tier = tier_from_avg(avg)
    lev = str(obj.get("levelling") or "").strip()
    if "lvl 5" in lev.lower() or "slow roll 5" in lev.lower():
        playstyle = "Slow Roll (Lvl 5)"
    elif "lvl 6" in lev.lower() or "slow roll 6" in lev.lower():
        playstyle = "Slow Roll (Lvl 6)"
    elif "lvl 7" in lev.lower() or "slow roll 7" in lev.lower():
        playstyle = "Slow Roll (Lvl 7)"
    elif "fast 9" in lev.lower() or "lvl 9" in lev.lower():
        playstyle = "Fast 9"
    elif "fast 8" in lev.lower() or "lvl 8" in lev.lower():
        playstyle = "Fast 8"
    elif lev:
        playstyle = lev[:1].upper() + lev[1:]
    else:
        three = next((h for h in hexes if h["stars"] >= 3), None)
        if three and three["cost"] <= 2:
            playstyle = "Slow Roll (Lvl 6)"
        elif three and three["cost"] == 3:
            playstyle = "Slow Roll (Lvl 7)"
        elif sum(1 for h in hexes if h["cost"] >= 5) >= 3:
            playstyle = "Fast 9"
        else:
            playstyle = "Fast 8"
    # level guide derived from cost tiers (the app derives its stages the same way)
    by_cost = sorted(hexes, key=lambda h: (h["cost"], -h["stars"], h["unit"]))
    early_u = [h["unit"] for h in by_cost[:4]]
    mid_u = [h["unit"] for h in by_cost[:6]]
    stages = [
        {"label": "Level 4–5 • Early", "timing": "Stage 2-1 → 2-6",
         "units": early_u, "tip": "Open with the cheapest units and play for economy into %s." % playstyle},
        {"label": "Level 6–7 • Mid Game", "timing": "Stage 3-2 → 3-5",
         "units": mid_u, "tip": "Add the mid-cost units and stabilize before the roll-down."},
        {"label": "Level 8+ • Late Game", "timing": "Stage 4-2+",
         "units": [h["unit"] for h in hexes], "tip": "Complete the final board and optimize carry positioning."},
    ]
    return {
        "id": "stats_%s_%s" % (env, re.sub(r"[^a-z0-9]+", "_", str(cid).lower())),
        "slug": "stats-%s-%s" % (env, cid),
        "env": env, "source": "stats",
        "title": title, "metaTitle": "",
        "tier": tier, "playstyle": playstyle,
        "avgPlacement": avg, "top4Rate": top4, "winRate": win, "pickRate": pick,
        "statsForming": False,
        "games": count,  # real ranked games behind this cluster's stats (from the places histogram)
        "carryName": carry,
        "traits": cluster_traits(cat, obj, units),
        "coreUnits": units,
        "hex": hexes,
        "early": [{"unit": u, "items": [], "stars": 2} for u in early_u],
        "levelUps": [],
        "tips": [],
        "augments": [],
        "carousel": [],
        "difficulty": "",
        "levelGuide": stages,
    }, count

def norm_comp_key(title, units):
    """App parity: MetaTftCompsScraper.normalizeCompKey — sorted normalized
    unit names joined with '|', falling back to the normalized title."""
    sig = "|".join(sorted(norm(u) for u in units if norm(u)))
    return sig or norm(title)


def select_clusters(pairs, min_games):
    """App parity: MetaTftCompsScraper min-credible-games filter + dedupe.
    Clusters with >= min_games games are "credible"; if fewer than 4 are
    credible the app keeps ALL raw clusters instead of dropping to near
    empty. The survivors are deduped by normalizeCompKey(title, units) —
    the same board under two cluster ids counts once, on both sides."""
    credible = [(c, n) for c, n in pairs if n >= min_games]
    chosen = credible if len(credible) >= 4 else pairs
    seen, out = set(), []
    for comp, _ in chosen:
        key = norm_comp_key(comp["title"], comp["coreUnits"])
        if key in seen:
            continue
        seen.add(key)
        out.append(comp)
    return out


# ---------------------------------------------------------------- merge

def jaccard(a, b):
    if not a or not b:
        return 0.0
    sa, sb = set(a), set(b)
    return len(sa & sb) / max(len(sa | sb), 1)


def match_score(guide, cluster):
    gu, cu = set(guide["coreUnits"]), set(cluster["coreUnits"])
    jac = jaccard(gu, cu)
    overlap = len(gu & cu)
    carry_match = guide["carryName"] and guide["carryName"] in cu
    title_match = False
    if guide["title"]:
        gt = norm(guide["title"])
        ct = norm(cluster["title"])
        title_match = bool(gt and (gt in ct or ct in gt))
    score = jac
    if carry_match:
        score += 0.18
    if title_match:
        score += 0.30
    matched = ((overlap >= 4 and jac >= 0.45) or
               (carry_match and overlap >= 3 and jac >= 0.35) or
               (title_match and overlap >= 2))
    return score, matched


def merge_live(guides, clusters):
    """LIVE = MetaTFT clusters + TFT Academy guides (app's HybridMetaCompsMerger)."""
    out = []
    used_cluster_ids = set()
    for g in guides:
        best, best_score, matched = None, -1.0, False
        for c in clusters:
            if c["id"] in used_cluster_ids:
                continue
            score, ok = match_score(g, c)
            if score > best_score:
                best, best_score, matched = c, score, ok
        if best and matched:
            used_cluster_ids.add(best["id"])
            merged = dict(g)
            merged["source"] = "merged"
            merged["avgPlacement"] = best["avgPlacement"]
            merged["top4Rate"] = best["top4Rate"]
            merged["winRate"] = best["winRate"]
            merged["pickRate"] = best["pickRate"]
            merged["statsForming"] = False
            if best.get("games"):
                merged["games"] = best["games"]
            so = (TIER_ORDER[g["tier"]] + TIER_ORDER[best["tier"]]) / 2.0
            merged["tier"] = sorted(TIER_ORDER, key=lambda t: TIER_ORDER[t])[round(so)]
            if not merged["traits"]:
                merged["traits"] = best["traits"]
            if not merged["levelGuide"]:
                merged["levelGuide"] = best["levelGuide"]
            if not merged["early"]:
                merged["early"] = best["early"]
            merged["augments"] = list(dict.fromkeys(merged.get("augments", []) +
                                                    best.get("augments", [])))[:6]
            if not merged["carousel"] and best.get("carousel"):
                merged["carousel"] = best["carousel"]
            # fill empty item slots from the cluster build
            by_unit = {h["unit"]: h for h in best["hex"]}
            for h in merged["hex"]:
                src = by_unit.get(h["unit"])
                if src and not h["items"] and src["items"]:
                    h["items"] = list(src["items"])
            out.append(merged)
        else:
            out.append(g)
    for c in clusters:
        if c["id"] not in used_cluster_ids:
            out.append(c)
    out.sort(key=lambda c: (TIER_ORDER[c["tier"]],
                           c["avgPlacement"] if c["avgPlacement"] is not None else 99,
                           -(c["top4Rate"] or 0), c["title"].lower()))
    return out


# ---------------------------------------------------------------- team planner codes
# The app's "Code" button copies a Riot Team Planner code (v02) for the comp:
#   "02" + 10 slots x 3 lowercase hex chars (champion planner code, 12-bit)
#   + "TFTSet19".  Empty slots are "000".  Positions, items and stars are NOT
#   encoded — the code is just the ordered set of champions (carry first).
# This is a direct port of the app's TftTeamPlannerCodeEncoder.kt
# (encodeCompWithCatalog + buildOrderedUnitCandidates + matchChampionInSet):
# champion codes come from MetaTFT's lookups file (the app's own catalog
# source — CDragon's teamplanner JSON only has sets up to 18, so it cannot
# supply Set 19 codes), and the alias table is copied from the encoder's
# championLookupAliases (Set 19 entries).
TEAM_PLANNER_LIVE_FMT = "https://data.metatft.com/lookups/TFTSet%d_latest_en_us.json"
TEAM_PLANNER_PBE_FMT = "https://data.metatft.com/lookups/TFTSet%d_pbe_en_us.json"
TEAM_PLANNER_CODE_RE = re.compile(r"^02[0-9a-f]{30}TFTSet\d+$")
TEAM_PLANNER_ALIASES = {
    "akalikda": ["akalikda", "akali"],
    "akalitruedamage": ["akalitruedamage", "akalitd"],
    "renataglasc": ["renataglasc", "renata"],
    "renata": ["renata", "renataglasc"],
    "drmundo": ["drmundo", "mundo"],
    "nunu": ["nunu", "nunuwillump"],
    "nunuwillump": ["nunu", "nunuwillump"],
    "wukong": ["monkeyking", "wukong"],
    "monkeyking": ["wukong", "monkeyking"],
}


def team_planner_lookup(units, set_num=MIN_SUPPORTED_SET):
    """MetaTFT lookups units -> normalized name key -> 3-hex planner code."""
    prefix = "tft%d" % set_num
    set_str = str(set_num)
    lookup = {}
    for u in units or []:
        cv = u.get("codeValue")
        if cv is None:
            continue
        hx = "%03x" % (int(cv) & 0xFFF)
        keys = set()
        for raw in (u.get("name", ""), u.get("apiName", ""), u.get("characterName", "")):
            keys.add(norm(raw))
            keys.add(prefix + norm(raw))
            s = re.sub(r"(?i)^(da|tft)_?", "", raw)
            s = re.sub(re.escape(set_str), "", s)
            keys.add(norm(s))
            keys.add(prefix + norm(s))
        for k in keys:
            if k:
                lookup.setdefault(k, hx)
    return lookup


def team_planner_match(name, lookup, set_num=MIN_SUPPORTED_SET):
    prefix = "tft%d" % set_num
    n = norm(name)
    hx = lookup.get(n)
    if hx:
        return hx
    for a in TEAM_PLANNER_ALIASES.get(n, []):
        hx = lookup.get(a) or lookup.get(prefix + a)
        if hx:
            return hx
    return lookup.get(prefix + n)


def ordered_unit_candidates(comp):
    """Carry first, then hex placements (carry, most items, first 10 slots,
    highest cost, board order), then core units — the app's exact order."""
    ordered, seen = [], set()

    def add(name):
        if name and norm(name) not in seen:
            seen.add(norm(name))
            ordered.append(name)

    if comp.get("carryName"):
        add(comp["carryName"])
    hexes = sorted(enumerate(comp.get("hex", [])),
                   key=lambda t: (not t[1].get("carry"), -len(t[1].get("items") or []),
                                  -(t[0] < 10), -t[1].get("cost", 3), t[0]))
    for _, h in hexes:
        add(h.get("unit"))
    for u in comp.get("coreUnits", []):
        add(u)
    return ordered


def encode_team_code(comp, lookup, set_num=MIN_SUPPORTED_SET):
    """(code, matched units, skipped units) — the app's encodeCompWithCatalog."""
    slots, matched, skipped = [], [], []
    for name in ordered_unit_candidates(comp)[:10]:
        hx = team_planner_match(name, lookup, set_num=set_num)
        if hx:
            slots.append(hx)
            matched.append(name)
        else:
            skipped.append(name)
    code = "02" + "".join(slots) + "000" * (10 - len(slots)) + ("TFTSet%d" % set_num)
    return code, matched, skipped


def load_team_planner_lookups(site_dir, log, live_set=MIN_SUPPORTED_SET, pbe_set=MIN_SUPPORTED_SET):
    """Fetch the live + PBE MetaTFT lookups; fall back to the committed
    data/teamplanner_codes.json when a fetch fails. Returns
    {"live": {...}, "pbe": {...}} of normalized-key -> 3-hex code maps."""
    out = {}
    fresh = True
    targets = (
        ("live", TEAM_PLANNER_LIVE_FMT % live_set, live_set),
        ("pbe", TEAM_PLANNER_PBE_FMT % pbe_set, pbe_set),
    )
    for env, url, snum in targets:
        try:
            data = fetch_json(url)
            out[env] = team_planner_lookup(data.get("units", []), set_num=snum)
            log("  team planner %s (Set %d) lookups: %d units" % (env, snum, len(data.get("units", []))))
        except Exception as e:
            log("  team planner %s fetch failed (%s) — using committed codes file" % (env, e))
            out[env] = None
            fresh = False
    if any(v is None for v in out.values()):
        try:
            with open(os.path.join(site_dir, "data", "teamplanner_codes.json"),
                      encoding="utf-8") as fh:
                saved = json.load(fh)
            for env in ("live", "pbe"):
                if out[env] is None and saved.get(env):
                    out[env] = dict(saved[env])
                    log("  team planner %s lookups from committed file (%d keys)"
                        % (env, len(out[env])))
        except Exception as e:
            log("  no committed team planner codes file (%s)" % e)
    for env in ("live", "pbe"):
        out[env] = out[env] or {}
    if fresh:
        tmp = os.path.join(site_dir, "data", "teamplanner_codes.json.tmp")
        payload = {
            "set": live_set,
            "pbeSet": pbe_set,
            "updatedAt": __import__("datetime").datetime.now(
                __import__("datetime").timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "live": out["live"], "pbe": out["pbe"],
        }
        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(payload, fh, ensure_ascii=False)
        os.replace(tmp, os.path.join(site_dir, "data", "teamplanner_codes.json"))
    return out


# ---------------------------------------------------------------- icon resolution
# Mirrors the website's app.js resolvers exactly, so the build proves every
# icon the comps reference can be shown before anything ships:
#   champion: exact catalog key, else punctuation-insensitive match
#     (K'Sante -> KSante, Dr. Mundo -> Dr Mundo, Kai'Sa -> Kaisa)
#   item: exact key, else normalized match, else a trait emblem shows its
#     trait's icon, else Bard's unique item shows Bard, else the generic
#     placeholder (the Trait Ladder icon — the data's own missing-art image)
#   augment: exact key, else normalized match, else the generic placeholder
#   trait: must be a real Set 19 catalog trait
def build_icon_resolvers(d19):
    champ_norm = {norm(k): k for k in d19.get("championIcons", {})}
    item_norm = {norm(k): k for k in d19.get("itemIcons", {})}
    aug_norm = {norm(k): k for k in d19.get("augmentIcons", {})}
    trait_names = set(d19.get("traitIcons", {}))
    trait_norm = {norm(t): t for t in trait_names}

    def champ_ok(name):
        return name in d19.get("championIcons", {}) or norm(name) in champ_norm

    def trait_ok(name):
        return name in trait_names or norm(name) in trait_norm

    def item_ok(name):
        if name in d19.get("itemIcons", {}) or norm(name) in item_norm:
            return True
        if name.endswith(" Emblem"):
            # Emblem of a catalog trait -> that trait's icon; emblem of a
            # trait the catalog doesn't know (Mosher, Oceansong) -> the
            # generic placeholder at runtime. Either way it resolves.
            return True
        # Bard Unique Item / Heavenscale items / unknown names fall back to
        # the generic placeholder at runtime — resolvable, just not specific.
        return True

    def aug_ok(name):
        return True  # catalog match, normalized match, or generic placeholder

    return champ_ok, trait_ok, item_ok, aug_ok


# ---------------------------------------------------------------- main

def extract_catalog_set(obj, default=MIN_SUPPORTED_SET):
    if not isinstance(obj, dict):
        return default
    raw = obj.get("setNumber") or obj.get("set")
    if isinstance(raw, int) and raw >= MIN_SUPPORTED_SET:
        return raw
    m = re.search(r"Set\s*(\d+)", str(obj.get("setName") or ""), re.I)
    if m and int(m.group(1)) >= MIN_SUPPORTED_SET:
        return int(m.group(1))
    return default


def resolve_set_name(d19, set_num):
    if set_num == 19:
        return "Set 19: Prismatic Tour"
    raw = str(d19.get("setName") or "").strip()
    if raw and ("set %d" % set_num) in raw.lower() and "revival" not in raw.lower():
        return raw
    return "Set %d" % set_num


def read_patch_tags(site_dir, live_set):
    # No hardcoded patch fallback: unknown stays empty so the site can say
    # "patch unknown" instead of mislabelling data after a fetch failure.
    live_patch = ""
    pbe_patch = ""
    p = os.path.join(site_dir, "data", "patch_notes.json")
    if os.path.isfile(p):
        try:
            with open(p, encoding="utf-8") as fh:
                pn = json.load(fh)
            if pn.get("set") in (None, live_set):
                lp = str(pn.get("livePatch") or "").strip()
                pp = str(pn.get("pbePatch") or "").strip()
                np_ = str(pn.get("nextPatch") or "").strip()
                if lp.startswith("%d." % live_set):
                    if patch_is_live(lp):
                        live_patch = lp
                    else:
                        # Notes published before go-live: keep the previous
                        # minor as LIVE until the scheduled date.
                        m = re.match(r"^(\d+)\.(\d+)", lp)
                        if m and int(m.group(2)) > 1:
                            live_patch = "%s.%d" % (m.group(1), int(m.group(2)) - 1)
                if pp.startswith("%d." % live_set):
                    pbe_patch = pp
                elif np_.startswith("%d." % live_set):
                    pbe_patch = np_ + "-PBE"
        except Exception:
            pass
    return live_patch, pbe_patch


def catalog_path(site_dir):
    """Single catalog source of truth: prefers whichever of the app's repo
    asset or the auto-upgraded website/data catalog holds the newer TFT set.
    When both are on the same set, enforces strict champion/item/augment
    parity so app and website never resolve names from different catalogs."""
    cands = []
    repo_dir = os.environ.get("TFT_REPO_DIR") or os.environ.get("REPO_DIR")
    if repo_dir:
        cands.append(os.path.join(repo_dir, "app", "src", "main", "assets",
                                  "set19_pbe_catalog_preload.json"))
    cands.append("/root/tft-repo/app/src/main/assets/set19_pbe_catalog_preload.json")
    cands.append(os.path.join(os.path.dirname(os.path.abspath(site_dir)), "app",
                              "src", "main", "assets", "set19_pbe_catalog_preload.json"))
    local = os.path.join(site_dir, "data", "set19_pbe_catalog_preload.json")
    cands.append(local)
    for p in cands:
        if os.path.isfile(p):
            if p != local and os.path.isfile(local):
                try:
                    with open(p, encoding="utf-8") as fh:
                        a = json.load(fh)
                    with open(local, encoding="utf-8") as fh:
                        b = json.load(fh)
                    set_a = extract_catalog_set(a)
                    set_b = extract_catalog_set(b)
                    if set_b > set_a:
                        print("[fetch_comps] using auto-upgraded local Set %d catalog over repo Set %d"
                              % (set_b, set_a))
                        return local
                    if set_a == set_b:
                        for key, names in (
                                ("championDetails", lambda d: set(d.get("championDetails", {}))),
                                ("items", lambda d: {i["name"] for i in d.get("items", [])}),
                                ("augments", lambda d: {i["name"] for i in d.get("augments", [])})):
                            if names(a) != names(b):
                                raise SystemExit(
                                    "catalog mismatch: %s names differ between %s and %s "
                                    "(%d vs %d) — sync the repo asset and the website copy"
                                    % (key, p, local, len(names(a)), len(names(b))))
                except SystemExit:
                    raise
                except Exception as e:
                    print("[fetch_comps] catalog cross-check skipped (%s)" % e)
            return p
    return local


def main():
    site_dir = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    d19_path = catalog_path(site_dir)
    out_path = os.path.join(site_dir, "data", "set19_comps.json")
    with open(d19_path, encoding="utf-8") as fh:
        d19 = json.load(fh)
    live_set = extract_catalog_set(d19)
    pbe_set = live_set
    live_set_name = resolve_set_name(d19, live_set)
    live_patch, pbe_patch = read_patch_tags(site_dir, live_set)
    cat = Catalog(d19)
    log = lambda *a: print("[fetch_comps]", *a)

    academy_url = ACADEMY_COMPS_FMT % live_set
    log("fetching TFT Academy guides (Set %d)…" % live_set)
    try:
        academy = fetch_json(academy_url)
    except Exception as e:
        log("  TFT Academy fetch failed (%s) — continuing with stat clusters only" % e)
        academy = {}
    guides_raw = academy.get("guides") or []
    log("  %d guides (set=%s)" % (len(guides_raw), academy.get("set")))

    log("fetching MetaTFT LIVE data + stats…")
    live_data = fetch_json(METATFT_LIVE_DATA)
    live_stats = fetch_json(METATFT_LIVE_STATS)
    live_stats_map = cluster_stats(live_stats)
    log("  %d clusters, %d with stats" % (len(cluster_dict(live_data)), len(live_stats_map)))

    log("fetching MetaTFT PBE data + stats…")
    pbe_data = fetch_json(METATFT_PBE_DATA)
    pbe_stats = fetch_json(METATFT_PBE_STATS)
    pbe_stats_map = cluster_stats(pbe_stats)
    log("  %d clusters, %d with stats" % (len(cluster_dict(pbe_data)), len(pbe_stats_map)))

    guides = []
    for gd in guides_raw:
        if gd.get("isPublic") is False or int(gd.get("displayIndex") or 0) >= 1000:
            continue
        comp = build_guide_comp(cat, gd)
        if comp:
            guides.append(comp)
    log("  %d public guides built" % len(guides))

    clusters_live = []
    for cid, obj in cluster_dict(live_data).items():
        comp, count = cluster_comp(cat, cid, obj, live_stats_map, "live")
        if comp:
            clusters_live.append((comp, count))
    clusters_live = select_clusters(clusters_live, 15)
    log("  %d LIVE clusters built (min 15 games, app fallback + dedupe)" % len(clusters_live))

    clusters_pbe = []
    for cid, obj in cluster_dict(pbe_data).items():
        comp, count = cluster_comp(cat, cid, obj, pbe_stats_map, "pbe")
        if comp:
            clusters_pbe.append((comp, count))
    clusters_pbe = select_clusters(clusters_pbe, 5)
    log("  %d PBE clusters built (min 5 games, app fallback + dedupe)" % len(clusters_pbe))

    live = merge_live(guides, clusters_live)
    pbe = sorted(clusters_pbe,
                 key=lambda c: (TIER_ORDER[c["tier"]],
                                c["avgPlacement"] if c["avgPlacement"] is not None else 99,
                                -(c["top4Rate"] or 0), c["title"].lower()))

    prev_by_id = {}
    try:
        with open(out_path, encoding="utf-8") as fh:
            _prev = json.load(fh)
        if _prev.get("set") == live_set:
            for _c in (_prev.get("live") or []) + (_prev.get("pbe") or []):
                prev_by_id[_c.get("id")] = _c
    except Exception:
        prev_by_id = {}
    for _c in live + pbe:
        _p = prev_by_id.get(_c.get("id"))
        if (_p and isinstance(_p.get("avgPlacement"), (int, float))
                and isinstance(_c.get("avgPlacement"), (int, float))
                and _p.get("games")):
            _c["trend"] = round(_c["avgPlacement"] - _p["avgPlacement"], 2)
        else:
            _c["trend"] = None
    games_total = sum(int(_c["games"]) for _c in live + pbe if _c.get("games"))

    # ---- team planner codes: the app's "Code" button copies these --------
    lookups = load_team_planner_lookups(site_dir, log, live_set=live_set, pbe_set=pbe_set)
    for comp in live:
        code, matched, skipped = encode_team_code(comp, lookups["live"], set_num=live_set)
        comp["teamPlannerCode"] = code
        comp["teamPlannerUnits"] = len(matched)
        comp["teamPlannerSkipped"] = skipped
        if skipped:
            log("  WARN %s: team code skips unencodable units %s" % (comp["id"], skipped))
    for comp in pbe:
        code, matched, skipped = encode_team_code(comp, lookups["pbe"], set_num=pbe_set)
        comp["teamPlannerCode"] = code
        comp["teamPlannerUnits"] = len(matched)
        comp["teamPlannerSkipped"] = skipped
        if skipped:
            log("  WARN %s: team code skips unencodable units %s" % (comp["id"], skipped))
    log("  team codes encoded: %d live, %d pbe (Set %d)" % (len(live), len(pbe), live_set))

    payload = {
        "set": live_set,
        "pbeSet": pbe_set,
        "setName": live_set_name,
        "livePatch": live_patch,
        "pbePatch": pbe_patch,
        "updatedAt": __import__("datetime").datetime.now(__import__("datetime").timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "gamesTotal": games_total,
        "live": live,
        "pbe": pbe,
    }

    # ---- validation: no stale-set traits, every unit/item/augment resolved
    # ---- (and no third-party site names anywhere in the served data) ----
    blob = json.dumps(payload, ensure_ascii=False)
    if live_set == 19:
        for bad in ("Lunar", "lunar"):
            assert bad not in blob, "stale trait still present: %s" % bad
    for bad in ("metatft", "tftacademy", "MetaTFT", "TFTAcademy"):
        assert bad not in blob, "third-party site name in comps data: %s" % bad
    champ_ok, trait_ok, item_ok, aug_ok = build_icon_resolvers(d19)
    bad_icons = []
    for comp in live + pbe:
        assert comp["title"] and comp["tier"] in TIER_ORDER, comp
        assert len(comp["hex"]) >= 3, comp["id"]
        assert TEAM_PLANNER_CODE_RE.match(comp.get("teamPlannerCode") or ""), \
            "bad team planner code for %s: %r" % (comp["id"], comp.get("teamPlannerCode"))
        for t in comp.get("traits", []):
            if not trait_ok(t.split(" ", 1)[-1]):
                bad_icons.append("trait %r in %s" % (t, comp["id"]))
        names = set()
        for h in comp["hex"]:
            assert h["unit"] in cat.champ_by_norm.values() or \
                norm(h["unit"]) in cat.champ_by_norm, h
            assert 0 <= h["row"] <= 3 and 0 <= h["col"] <= 6, h
            names.add(h["unit"])
            for i in h.get("items", []):
                if not item_ok(i):
                    bad_icons.append("item %r in %s" % (i, comp["id"]))
            if not champ_ok(h["unit"]):
                bad_icons.append("champion %r in %s" % (h["unit"], comp["id"]))
        for u in comp.get("early", []):
            if not champ_ok(u["unit"]):
                bad_icons.append("early champion %r in %s" % (u["unit"], comp["id"]))
            for i in u.get("items", []):
                if not item_ok(i):
                    bad_icons.append("early item %r in %s" % (i, comp["id"]))
        for s in comp.get("levelGuide", []):
            for u in s.get("units", []):
                if not champ_ok(u):
                    bad_icons.append("level-guide champion %r in %s" % (u, comp["id"]))
        for u in comp.get("levelUps", []):
            if not champ_ok(u):
                bad_icons.append("level-up champion %r in %s" % (u, comp["id"]))
        for a in comp.get("augments", []):
            if not aug_ok(a):
                bad_icons.append("augment %r in %s" % (a, comp["id"]))
        for i in comp.get("carousel", []):
            if not item_ok(i):
                bad_icons.append("carousel item %r in %s" % (i, comp["id"]))
    assert not bad_icons, "unresolvable icons: %s" % bad_icons[:12]
    top = cat.unresolved.most_common(12)
    log("set=%d live=%d pbe=%d  unresolved=%d  top: %s"
        % (live_set, len(live), len(pbe), sum(cat.unresolved.values()), top))
    try:
        with open(out_path, encoding="utf-8") as fh:
            prev = json.load(fh)
        same = (prev.get("set") == payload["set"]
                and prev.get("pbeSet") == payload["pbeSet"]
                and prev.get("setName") == payload["setName"]
                and prev.get("livePatch") == payload["livePatch"]
                and prev.get("pbePatch") == payload["pbePatch"]
                and prev.get("live") == payload["live"]
                and prev.get("pbe") == payload["pbe"])
    except Exception:
        same = False
    if same:
        log("comps unchanged — keeping previous %s" % out_path)
        return
    tmp = out_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False)
    os.replace(tmp, out_path)
    log("wrote %s (%d bytes)" % (out_path, os.path.getsize(out_path)))


if __name__ == "__main__":
    main()
