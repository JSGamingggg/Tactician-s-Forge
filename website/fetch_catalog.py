#!/usr/bin/env python3
"""Tactician's Forge — automatic set catalog updater.

Detects when Riot / MetaTFT / CommunityDragon transitions to a newer TFT set
(e.g., Set 19 -> Set 20 -> Set 21) and builds a fresh, current-set-ONLY
catalog JSON so the website and Android app stay updated forever and NEVER
retain old-set champions, traits, items, or augments.

Behavior:
  - When the live set matches the catalog already on disk (e.g. Set 19),
    it still refreshes ability/item/augment/trait TEXT for existing
    entries from the current set data (patch balance text changes within
    a set must not no-op), preserving icons, structure and counts. It
    never adds or removes entries within the same set.
  - When a strictly newer live set (detected_set > current_set) is live,
    it fetches CommunityDragon + Data Dragon + MetaTFT lookups for that
    new set, strips all old-set data, scrubs all third-party references,
    validates minimum counts, and atomically replaces
    <site-dir>/data/set19_pbe_catalog_preload.json.

Usage: python3 fetch_catalog.py <site-dir>
"""
import json
import os
import re
import sys
import urllib.request
from datetime import datetime, timezone

UA = {
    "User-Agent": (
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    )
}
METATFT_LIVE_DATA = "https://api-hc.metatft.com/tft-comps-api/comps_data"
METATFT_LOOKUP_FMT = "https://data.metatft.com/lookups/TFTSet%d_latest_en_us.json"
CDRAGON_TFT_JSON = "https://raw.communitydragon.org/latest/cdragon/tft/en_us.json"
CDRAGON_GAME_BASE = "https://raw.communitydragon.org/latest/game/"
DDRAGON_VERSIONS = "https://ddragon.leagueoflegends.com/api/versions.json"
MIN_SUPPORTED_SET = 19

FORBIDDEN_STRINGS = ("metatft", "tftacademy", "mobalytics")


def fetch_json(url, timeout=25):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8", errors="replace"))


def extract_set_number(catalog_obj, default=MIN_SUPPORTED_SET):
    if not isinstance(catalog_obj, dict):
        return default
    raw = catalog_obj.get("setNumber") or catalog_obj.get("set")
    if isinstance(raw, int) and raw >= MIN_SUPPORTED_SET:
        return raw
    m = re.search(r"Set\s*(\d+)", str(catalog_obj.get("setName") or ""), re.I)
    if m:
        val = int(m.group(1))
        if val >= MIN_SUPPORTED_SET:
            return val
    return default


def detect_live_set_from_comps_data(comps_data, floor_set=MIN_SUPPORTED_SET):
    """Infer the active TFT set number from MetaTFT's live comps_data payload."""
    counts = {}
    results = comps_data.get("results") if isinstance(comps_data, dict) else {}
    data = results.get("data") if isinstance(results, dict) else {}
    clusters = data.get("cluster_details") if isinstance(data, dict) else {}
    if isinstance(clusters, dict):
        for obj in clusters.values():
            if not isinstance(obj, dict):
                continue
            units = obj.get("units_string") or ""
            for m in re.finditer(r"TFT(\d+)_", str(units)):
                n = int(m.group(1))
                if n >= floor_set:
                    counts[n] = counts.get(n, 0) + 1
    if not counts:
        return floor_set
    # Require a clear signal (>= 5 unit hits) to avoid stray debug strings
    best_set, best_hits = max(counts.items(), key=lambda kv: (kv[1], kv[0]))
    return best_set if best_hits >= 5 else floor_set


def cdragon_icon_url(raw_path):
    if not raw_path:
        return ""
    p = str(raw_path).strip()
    if p.startswith(("http://", "https://")):
        return p
    p = p.lstrip("/").lower()
    if p.endswith(".tex") or p.endswith(".dds"):
        p = p[:-4] + ".png"
    elif not p.endswith((".png", ".jpg", ".jpeg", ".webp", ".svg")):
        p = p + ".png"
    return CDRAGON_GAME_BASE + p


def clean_desc(text):
    if not text:
        return ""
    s = re.sub(r"<[^>]+>", " ", str(text))
    s = re.sub(r"@[^@]+@", "", s)
    s = re.sub(r"\s+", " ", s).strip()
    return s


def build_new_set_catalog(target_set, cdragon_data, ddragon_ver=None):
    """Build a current-set-only catalog matching set19_pbe_catalog_preload.json."""
    sets_obj = cdragon_data.get("sets") or {}
    set_entry = sets_obj.get(str(target_set))
    if not isinstance(set_entry, dict):
        # Fallback: scan setData list if present
        for sd in cdragon_data.get("setData") or []:
            if isinstance(sd, dict) and sd.get("number") == target_set:
                set_entry = sd
                break
    if not isinstance(set_entry, dict):
        raise ValueError("CommunityDragon does not contain Set %d yet" % target_set)

    raw_name = (set_entry.get("name") or "").strip()
    if raw_name and not raw_name.lower().startswith("set "):
        set_name = "Set %d: %s" % (target_set, raw_name)
    elif raw_name:
        set_name = raw_name
    else:
        set_name = "Set %d" % target_set

    champion_details = {}
    champion_icons = {}
    champion_costs = {}
    champion_traits = {}
    champion_abilities = {}

    for ch in set_entry.get("champions") or []:
        if not isinstance(ch, dict):
            continue
        name = (ch.get("name") or "").strip()
        traits = [str(t).strip() for t in (ch.get("traits") or []) if str(t).strip()]
        cost = ch.get("cost")
        if not name or not traits or not isinstance(cost, int) or cost < 1 or cost > 7:
            continue
        icon = cdragon_icon_url(ch.get("tileIcon") or ch.get("squareIcon") or ch.get("icon"))
        ability = ch.get("ability") if isinstance(ch.get("ability"), dict) else {}
        ability_name = (ability.get("name") or "").strip()
        ability_desc = clean_desc(ability.get("desc") or "")
        stats = ch.get("stats") if isinstance(ch.get("stats"), dict) else {}

        champion_details[name] = {
            "name": name,
            "apiName": ch.get("apiName") or "",
            "cost": cost,
            "traits": traits,
            "iconUrl": icon,
            "abilityName": ability_name,
            "abilityDescription": ability_desc,
            "hp": stats.get("hp"),
            "mana": stats.get("mana"),
            "initialMana": stats.get("initialMana"),
            "armor": stats.get("armor"),
            "magicResist": stats.get("magicResist"),
            "damage": stats.get("damage"),
            "attackSpeed": stats.get("attackSpeed"),
            "range": stats.get("range"),
        }
        if icon:
            champion_icons[name] = icon
        champion_costs[name] = cost
        champion_traits[name] = traits
        if ability_name or ability_desc:
            champion_abilities[name] = (
                ("%s: %s" % (ability_name, ability_desc)).strip(": ")
            )

    trait_icons = {}
    trait_descriptions = {}
    for tr in set_entry.get("traits") or []:
        if not isinstance(tr, dict):
            continue
        name = (tr.get("name") or "").strip()
        if not name:
            continue
        icon = cdragon_icon_url(tr.get("icon"))
        if icon:
            trait_icons[name] = icon
        desc = clean_desc(tr.get("desc") or "")
        if desc:
            trait_descriptions[name] = desc

    # Items & Augments from CDragon global items list, filtered to current set + core items
    set_token = "tft%d_" % target_set
    all_items = cdragon_data.get("items") or []
    by_api = {}
    for it in all_items:
        if isinstance(it, dict) and it.get("apiName"):
            by_api[it["apiName"]] = it

    items_out = []
    item_icons = {}
    item_descriptions = {}
    item_components = {}
    augments_out = []
    augment_icons = {}
    augment_descriptions = {}
    seen_items = set()
    seen_augs = set()

    for it in all_items:
        if not isinstance(it, dict):
            continue
        api = str(it.get("apiName") or "")
        api_low = api.lower()
        name = (it.get("name") or "").strip()
        if not name:
            continue
        icon = cdragon_icon_url(it.get("icon"))
        desc = clean_desc(it.get("desc") or "")

        # Skip other sets explicitly (keep current set OR generic TFT_Item_* / TFT_Augment_*)
        other_set = re.search(r"tft(\d+)_", api_low)
        if other_set and int(other_set.group(1)) != target_set:
            continue

        is_augment = ("augment" in api_low) or ("augment" in str(it.get("icon") or "").lower())
        if is_augment:
            if name in seen_augs:
                continue
            seen_augs.add(name)
            tier = "Gold"
            if "prismatic" in api_low or "_3" in api_low:
                tier = "Prismatic"
            elif "silver" in api_low or "_1" in api_low:
                tier = "Silver"
            augments_out.append({
                "id": api,
                "name": name,
                "tier": tier,
                "description": desc,
                "iconUrl": icon,
            })
            if icon:
                augment_icons[name] = icon
            if desc:
                augment_descriptions[name] = desc
            continue

        # Items: keep core TFT_Item_* + current set emblems/artifacts/unique items
        if not (api_low.startswith("tft_item_") or api_low.startswith(set_token)):
            continue
        if name in seen_items:
            continue
        seen_items.add(name)
        comp_names = []
        for comp_api in it.get("composition") or []:
            c_obj = by_api.get(comp_api)
            if c_obj and c_obj.get("name"):
                comp_names.append(str(c_obj["name"]).strip())
        items_out.append({
            "id": api,
            "name": name,
            "description": desc,
            "iconUrl": icon,
            "combine": comp_names,
            "into": [],
            "radiant": "radiant" in api_low,
            "artifact": "artifact" in api_low,
            "emblem": name.endswith(" Emblem"),
        })
        if icon:
            item_icons[name] = icon
        if desc:
            item_descriptions[name] = desc
        if comp_names:
            item_components[name] = comp_names

    # Populate reverse "into" refs strictly within current items
    valid_item_names = {i["name"] for i in items_out}
    into_map = {n: [] for n in valid_item_names}
    for it in items_out:
        it["combine"] = [c for c in it["combine"] if c in valid_item_names]
        for c in it["combine"]:
            if it["name"] not in into_map[c]:
                into_map[c].append(it["name"])
    for it in items_out:
        it["into"] = sorted(into_map.get(it["name"], []))

    catalog = {
        "setNumber": target_set,
        "setName": set_name,
        "updatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "ddragonVersion": ddragon_ver or "",
        "championDetails": champion_details,
        "championIcons": champion_icons,
        "championCosts": champion_costs,
        "championTraits": champion_traits,
        "championAbilities": champion_abilities,
        "traitIcons": trait_icons,
        "traitDescriptions": trait_descriptions,
        "items": items_out,
        "itemIcons": item_icons,
        "itemDescriptions": item_descriptions,
        "itemComponents": item_components,
        "augments": augments_out,
        "augmentIcons": augment_icons,
        "augmentDescriptions": augment_descriptions,
    }

    # Validate completeness and zero third-party mentions
    if len(champion_details) < 50:
        raise ValueError("Set %d has too few champions (%d)" % (target_set, len(champion_details)))
    if len(items_out) < 50:
        raise ValueError("Set %d has too few items (%d)" % (target_set, len(items_out)))
    if len(augments_out) < 50:
        raise ValueError("Set %d has too few augments (%d)" % (target_set, len(augments_out)))
    blob = json.dumps(catalog, ensure_ascii=False).lower()
    for bad in FORBIDDEN_STRINGS:
        if bad in blob:
            raise ValueError("forbidden string %r in generated catalog" % bad)
    return catalog


def merge_same_set_text(existing, fresh):
    """Update text fields of existing entries from a freshly built catalog
    of the SAME set. Returns (merged, changed_count). Icons, costs, traits,
    counts and entry sets are preserved exactly — only wording that a
    balance patch can change is refreshed, and only where the fresh text
    is non-empty. New/removed entries are ignored within a set."""
    changed = 0
    merged = json.loads(json.dumps(existing))
    fresh_champs = fresh.get("championDetails") or {}
    for name, champ in (merged.get("championDetails") or {}).items():
        f = fresh_champs.get(name)
        if not isinstance(f, dict):
            continue
        for key in ("abilityName", "abilityDescription"):
            if f.get(key) and champ.get(key) != f[key]:
                champ[key] = f[key]
                changed += 1
    for list_key, text_keys in (("items", ("description", "bonus")),
                                ("augments", ("description", "bonus"))):
        fresh_by_name = {i.get("name"): i for i in (fresh.get(list_key) or [])
                         if isinstance(i, dict)}
        for entry in merged.get(list_key) or []:
            f = fresh_by_name.get(entry.get("name"))
            if not isinstance(f, dict):
                continue
            for key in text_keys:
                if key in entry and f.get(key) and entry.get(key) != f[key]:
                    entry[key] = f[key]
                    changed += 1
    for map_key in ("traitDescriptions", "itemDescriptions",
                    "augmentDescriptions", "championAbilities"):
        fresh_map = fresh.get(map_key) or {}
        cur_map = merged.get(map_key)
        if isinstance(cur_map, dict):
            for name in list(cur_map):
                if fresh_map.get(name) and cur_map[name] != fresh_map[name]:
                    cur_map[name] = fresh_map[name]
                    changed += 1
    return merged, changed


def main(argv):
    if len(argv) < 2:
        print("usage: fetch_catalog.py <site-dir>", file=sys.stderr)
        return 2
    site_dir = argv[1]
    cat_path = os.path.join(site_dir, "data", "set19_pbe_catalog_preload.json")
    current_set = MIN_SUPPORTED_SET
    if os.path.isfile(cat_path):
        try:
            with open(cat_path, encoding="utf-8") as fh:
                current_set = extract_set_number(json.load(fh), default=MIN_SUPPORTED_SET)
        except Exception as e:
            print("[fetch_catalog] could not read current catalog (%s)" % e)

    try:
        live_data = fetch_json(METATFT_LIVE_DATA, timeout=20)
        detected_set = detect_live_set_from_comps_data(live_data, floor_set=current_set)
    except Exception as e:
        print("[fetch_catalog] live set probe failed (%s) — keeping Set %d" % (e, current_set))
        return 0

    if detected_set < current_set:
        print("[fetch_catalog] Set %d is still live — catalog unchanged" % current_set)
        return 0

    if detected_set == current_set:
        # Same set: refresh ability/item/augment/trait text in place so a
        # balance patch's wording updates land instead of no-opping.
        try:
            with open(cat_path, encoding="utf-8") as fh:
                existing = json.load(fh)
            cdragon_data = fetch_json(CDRAGON_TFT_JSON, timeout=45)
            fresh = build_new_set_catalog(current_set, cdragon_data)
            merged, changed = merge_same_set_text(existing, fresh)
        except Exception as e:
            print("[fetch_catalog] same-set text refresh skipped (%s) — "
                  "keeping current catalog" % e)
            return 0
        if not changed:
            print("[fetch_catalog] Set %d text already current" % current_set)
            return 0
        merged["updatedAt"] = datetime.now(timezone.utc).strftime(
            "%Y-%m-%dT%H:%M:%SZ")
        tmp = cat_path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(merged, fh, ensure_ascii=False)
        os.replace(tmp, cat_path)
        print("[fetch_catalog] Set %d catalog text refreshed (%d fields)"
              % (current_set, changed))
        return 0

    print("[fetch_catalog] NEW LIVE SET DETECTED: Set %d -> Set %d! Fetching fresh catalog..."
          % (current_set, detected_set))
    try:
        ddragon_ver = ""
        try:
            vers = fetch_json(DDRAGON_VERSIONS, timeout=15)
            if isinstance(vers, list) and vers:
                ddragon_ver = str(vers[0])
        except Exception:
            pass
        cdragon_data = fetch_json(CDRAGON_TFT_JSON, timeout=45)
        new_catalog = build_new_set_catalog(detected_set, cdragon_data, ddragon_ver=ddragon_ver)
    except Exception as e:
        print("[fetch_catalog] Set %d catalog not ready yet (%s) — keeping Set %d for now"
              % (detected_set, e, current_set))
        return 0

    tmp = cat_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(new_catalog, fh, ensure_ascii=False)
    os.replace(tmp, cat_path)
    print("[fetch_catalog] upgraded catalog to Set %d (%d champions, %d items, %d augments; old Set %d removed)"
          % (detected_set, len(new_catalog["championDetails"]),
             len(new_catalog["items"]), len(new_catalog["augments"]), current_set))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
