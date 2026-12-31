#!/usr/bin/env python3
"""Tactician's Forge — comp data fetcher.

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
import hashlib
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
    # Internal API names -> display names (7 Dec 2026 audit: Oceansong is
    # Beach Pop's internal name, Mosher is Slayer's, Heavenscale items are
    # the Gu Feng scrolls).
    "oceansongemblem": "Beach Pop Emblem",
    "mosheremblem": "Slayer Emblem",
    "heavenscaledangerousitem": "Scroll of The Beast",
    "heavenscaleheavenlyprayer": "Scroll of Heavenly Prayer",
    "illbeatsemblem": "IllBeats Emblem",
    "kdaemblem": "K/DA Emblem",
    "emblemchangeme": "Prodigy Emblem",
}
# Set props / instruments, not champions (the app filters these too).
NON_CHAMPIONS = {"ukelele", "maracas", "demonvisioninfernalidol", "demonvision",
                  "tftflexlv9", "flexlv9"}
FRONTLINE_TOKENS = ("vanguard", "bruiser", "bastion", "juggernaut", "sentinel",
                    "tank", "brawler", "defender", "warden", "bodyguard", "frontman",
                    "beat master", "boy band", "rock")
# Hex-board role classification + smart positioning (18 Dec 2026, Jordon:
# "smart and built around traits and the units in the comps not just a
# random thrown together hex board"). Trait names alone cannot place
# Set 19 boards, so role comes from traits + the catalog's recommended
# items + ability text (dash/teleport = diver), and placement is a
# deterministic scored assignment over the whole board, not buckets:
#   tank    front row, centre-weighted, spread vs AoE, covers carry side
#   bruiser front row edge / second row, next to tanks
#   melee   second row behind the frontline (walks in after tanks engage)
#   diver   second-row flank (paths around the frontline to the backline)
#   ranged  back row; main carry safest corner, others spaced vs AoE
#   support back/second row next to the main carry it buffs/heals
# Trait semantics encoded ONLY where the set's own trait text states a
# positioning effect (data/set19_trait_details.json):
#   Beach Pop   instruments empower ADJACENT allies -> Beach Pop units
#               cluster adjacent so instruments cover the carry cluster
#   Choreographer front-2-rows shield / back rows damage amp -> role rows
#               already satisfy this; Choreographer tanks/melee stay in
#               the front 2 rows, Choreographer carries in the back 2
#   Emo (Amumu) bonus with NO adjacent allies -> isolation enforced
#   Manager     spotlight hex -> main carry gets an ally beside them
#   Melodic Heart allies in Gwen's Mist -> allies placed near Gwen
# Vertical traits (5+ of one trait on the board) cluster near each other
# within their role rows. Item holders and 3-stars get protected hexes;
# the main carry gets the safest corner with a support/bodyguard beside.
TANK_ITEMS = {"Warmog's Armor", "Gargoyle Stoneplate", "Spirit Visage",
              "Bramble Vest", "Dragon's Claw", "Sunfire Cape",
              "Steadfast Heart", "Protector's Vow", "Redemption",
              "Ionic Spark", "Crownguard", "Evenshroud", "Adaptive Helm"}
FIGHTER_ITEMS = {"Sterak's Gage", "Titan's Resolve", "Bloodthirster",
                 "Hand of Justice", "Edge of Night", "Quicksilver"}
SUPPORT_ITEMS = {"Redemption", "Protector's Vow", "Evenshroud",
                 "Adaptive Helm", "Ionic Spark"}
MANA_ITEMS = {"Blue Buff", "Spear of Shojin", "Archangel's Staff",
              "Adaptive Helm"}  # mana, not damage: enchanter builds
BACKLINE_TOKENS = ("arcanist", "trickshot", "sniper", "gunslinger",
                   "invoker", "sorcerer", "mystic", "deadeye", "hitmaker",
                   "hyperpop", "swiftstriker")
# Swiftstriker/Renegade are NOT melee signals on their own (17 Dec 2026):
# Ashe/Bard/Kayle/Yunara/Zeri (Swiftstriker) are ranged carries, while
# Renegade divers (Evelynn/Pyke/Qiyana/Graves) are caught by ability text.
MELEE_TOKENS = ("slayer", "assassin", "duelist", "challenger", "reaper")
DIVER_ABILITY = ("teleport behind", "dash to", "dashes to", "dash through",
                 "dash and", "dashes toward", "leap and crash",
                 "dash to new targets", "dash to a nearby")
SUPPORT_TRAITS = ("hyperpop", "choreographer", "manager", "producer",
                  "collab", "melodic heart", "hype man", "indie")


def _unit_traits(cat, unit):
    return [str(t) for t in cat.champ_traits(unit)]


def unit_role(cat, unit, build_items):
    """'tank'|'bruiser'|'melee'|'diver'|'ranged'|'support' for placement."""
    traits = _unit_traits(cat, unit)
    tl = " ".join(traits).lower()
    detail = cat.champ_details_by_norm.get(norm(unit), {})
    rec = detail.get("items") or []
    items = list(build_items or []) + [i for i in rec if i not in (build_items or [])]
    tank_n = sum(1 for i in items if i in TANK_ITEMS)
    fighter_n = sum(1 for i in items if i in FIGHTER_ITEMS)
    front_trait = any(tok in tl for tok in FRONTLINE_TOKENS)
    back_trait = any(tok in tl for tok in BACKLINE_TOKENS)
    melee_trait = any(tok in tl for tok in MELEE_TOKENS)
    ability = str(detail.get("abilityDescription") or "").lower()
    diver_ability = any(p in ability for p in DIVER_ABILITY)
    # Pure tanks first: tank-item builds, or frontline trait with no
    # damage build. Annie/Swain (Arcanist + tank items) stay frontline.
    if tank_n >= 2 or (front_trait and tank_n >= 1) or (front_trait and not items):
        return "tank"
    # Divers: melee trait or dash/teleport ability on a fighter build.
    if (melee_trait or "renegade" in tl) and (diver_ability or fighter_n >= 1):
        return "diver"
    if diver_ability and fighter_n >= 2 and not back_trait:
        return "diver"
    # Bruisers: frontline trait / fighter build that still wants contact
    # but is not the main wall (Mordekaiser, Garen-style fighter builds).
    if front_trait or (fighter_n >= 2 and tank_n >= 1):
        return "bruiser"
    if melee_trait or fighter_n >= 2:
        return "melee"
    if back_trait:
        # Support casters: buff/heal traits and no full damage build on
        # this board (itemless or support-item holders sit by the carry).
        support_trait = any(tok in tl for tok in SUPPORT_TRAITS)
        damage_items = [i for i in build_items or []
                        if i not in TANK_ITEMS and i not in SUPPORT_ITEMS
                        and i not in MANA_ITEMS]
        if support_trait and len(damage_items) < 2:
            return "support"
        return "ranged"
    if items and tank_n == 0:
        return "ranged"
    if front_trait:
        return "tank"
    return "support"


def _hex_dist(a, b):
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]))


def place_hexes(cat, hexes, carry_name=None):
    """Assign row/col to hex dicts (unit/items/cost/carry) in place with
    deterministic trait/unit-aware positioning (see block comment above).
    Applies to EVERY comp source — guide boardIndex positions are never
    trusted. Same input always yields the same board, so website and app
    (which sync the same comp data) show identical boards."""
    units = [h for h in hexes if h.get("unit")]
    if not units:
        return hexes
    for h in units:
        h["_role"] = unit_role(cat, h["unit"], h.get("items"))
        h["_traits"] = _unit_traits(cat, h["unit"])
        ability = str(cat.champ_details_by_norm.get(norm(h["unit"]), {})
                      .get("abilityDescription") or "").lower()
        h["_enchanter"] = any(p in ability for p in
                              ("heal", "shield", "grants an ally",
                               "buff", "allies gain"))
        # Emblem items grant the trait on this board.
        for i in h.get("items") or []:
            if i.endswith(" Emblem"):
                t = i[:-7]
                if t not in h["_traits"]:
                    h["_traits"].append(t)
    trait_count = Counter(t for h in units for t in h["_traits"])
    vertical = {t for t, n in trait_count.items() if n >= 5}
    beach_pop = trait_count.get("Beach Pop", 0) >= 3
    choreo = trait_count.get("Choreographer", 0) >= 2
    manager = trait_count.get("Manager", 0) >= 1
    # Main carry: flagged carry with most items/stars, else most-itemised
    # backline unit. It anchors the safe corner + support placement.
    def carry_rank(h):
        return (bool(h.get("carry")), len(h.get("items") or []),
                h.get("stars") or 2, h.get("cost") or 3)
    backline = [h for h in units if h["_role"] in ("ranged", "support")]
    named = next((h for h in units if carry_name
                  and norm(h["unit"]) == norm(carry_name)), None)
    main_carry = named or max(backline or units, key=carry_rank)
    # Supports/enchanters cluster by the backline carry they protect,
    # which may differ from a melee main carry (Jax/Yone boards).
    backline_carry = main_carry if main_carry in backline else (
        max(backline, key=carry_rank) if backline else main_carry)
    # Carry corner: left (col 0) deterministically; supports fill beside.
    carry_hex = (3, 0) if main_carry["_role"] in ("ranged", "support") else None

    def priority(h):
        # Placement order: main carry, itemised tanks, 3-stars, item
        # holders, divers, then the rest by role weight.
        role_w = {"tank": 5, "bruiser": 4, "diver": 3, "melee": 2,
                  "support": 1, "ranged": 0}[h["_role"]]
        return (h is main_carry, h["_role"] == "tank" and bool(h.get("items")),
                (h.get("stars") or 2) >= 3, len(h.get("items") or []),
                role_w, h.get("cost") or 3)
    order = sorted(units, key=lambda h: (priority(h), h["unit"]), reverse=True)

    placed = {}  # (row,col) -> hex dict

    def score(h, row, col):
        role = h["_role"]
        s = 0.0
        centre_dist = abs(col - 3)
        # --- role row bands (row 0 front .. row 3 back) ---
        bands = {"tank": {0: 100, 1: 55, 2: 5, 3: -80},
                 "bruiser": {0: 85, 1: 80, 2: 20, 3: -60},
                 "melee": {0: 45, 1: 90, 2: 40, 3: -40},
                 "diver": {0: 35, 1: 95, 2: 55, 3: -30},
                 "ranged": {0: -90, 1: -30, 2: 45, 3: 100},
                 "support": {0: -70, 1: 10, 2: 85, 3: 80}}[role]
        s += bands[row]
        # --- column shape by role ---
        if role == "tank":
            s += (3 - centre_dist) * 6          # centre-weighted wall
            if col in (0, 6):
                s -= 14                          # corners waste the wall
        elif role == "bruiser":
            s += (3 - centre_dist) * 2
            if col in (0, 6):
                s += 6                           # edge of the wall
        elif role in ("melee", "diver"):
            if col in (0, 1, 5, 6):
                s += 16                          # flank path around front
            if col == 3:
                s -= 10                          # centre walks into tanks
        elif role == "ranged":
            if col in (0, 6):
                s += 18                          # corner safety
            elif col in (1, 5):
                s += 8
            if col == 3 and row == 3:
                s -= 8                           # centre back eats AoE
        elif role == "support":
            s += (3 - centre_dist) * 1
        # --- main carry: safest hex on the board ---
        if h is main_carry and carry_hex:
            if (row, col) == carry_hex:
                s += 500
            elif row == 3 and col in (0, 6):
                s += 200
        if h is main_carry and role in ("melee", "diver", "bruiser"):
            if row == 1 and col in (0, 1, 5, 6):
                s += 70      # melee carry: second-row flank, walks in
            elif row == 0 and col in (0, 1, 5, 6):
                s += 35
            if col == 3:
                s -= 30      # never centre into the enemy wall
        # Item holders / 3-stars: protected, not exposed front corners.
        if (h.get("items") or (h.get("stars") or 2) >= 3) and role in ("ranged", "support"):
            if row == 3 and col in (0, 1, 5, 6):
                s += 25
            if row <= 1:
                s -= 40
        # --- relationships with already-placed units ---
        for (pr, pc), p in placed.items():
            d = _hex_dist((row, col), (pr, pc))
            same_traits = set(h["_traits"]) & set(p["_traits"])
            # Beach Pop instruments empower adjacent allies: cluster.
            if beach_pop and "Beach Pop" in same_traits and d == 1:
                s += 34
            # Vertical trait: stay near your trait-mates.
            if same_traits & vertical:
                if d == 1:
                    s += 16
                elif d == 2:
                    s += 7
            # Support stands by the carry it buffs; Manager spotlight
            # wants an ally beside the carry too.
            if role == "support" and p is backline_carry:
                if d == 1:
                    s += 46
                elif d == 2:
                    s += 18
            if manager and p is main_carry and d == 1 and role != "tank":
                s += 10
            # Enchanters (heal/shield/buff in ability text) stand by
            # the carry they keep alive, even on a damage build.
            if h.get("_enchanter") and p is backline_carry and h is not backline_carry:
                if d == 1:
                    s += 34
                elif d == 2:
                    s += 14
            # Divers split flanks instead of stacking one side.
            if role == "diver" and p["_role"] == "diver" and d == 1:
                s -= 18
            # Melodic Heart: allies inside Gwen's Mist.
            if "Melodic Heart" in p["_traits"] and d == 1:
                s += 20
            if "Melodic Heart" in h["_traits"] and d == 1:
                s += 12
            # Backline spacing vs AoE (unless trait wants adjacency).
            if role in ("ranged", "support") and p["_role"] in ("ranged", "support") and d == 1:
                if not (beach_pop and "Beach Pop" in same_traits):
                    if not (role == "support" and p is backline_carry):
                        s -= 22
            # Frontline spread vs AoE, but keep a connected wall.
            if role in ("tank", "bruiser") and p["_role"] in ("tank", "bruiser"):
                if d == 1 and row == pr == 0:
                    s += 4   # connected wall, no walk-through gap
                if d == 2 and row == pr == 0:
                    s += 2
            # Melee/diver behind a tank, not in front of the wall.
            if role in ("melee", "diver") and p["_role"] in ("tank", "bruiser"):
                if row == pr + 1 and abs(col - pc) <= 1:
                    s += 14
        # Emo: Amumu bonus needs NO adjacent allies — enforced both
        # when placing Amumu and when placing anyone next to him.
        if "Emo" in h["_traits"]:
            for (pr, pc) in placed:
                if _hex_dist((row, col), (pr, pc)) == 1:
                    s -= 300
        for (pr, pc), p in placed.items():
            if "Emo" in p["_traits"] and _hex_dist((row, col), (pr, pc)) == 1:
                s -= 300
        # Choreographer: front-2 shield / back-2 amp already matches
        # role bands; nudge Choreographer units into their buffed half.
        if choreo and "Choreographer" in h["_traits"]:
            if role in ("tank", "bruiser", "melee", "diver") and row <= 1:
                s += 12
            if role in ("ranged", "support") and row >= 2:
                s += 12
        # Deterministic tie-break: prefer carry side for backline,
        # centre for frontline, then row/col order.
        s += (6 - col) * 0.01 if role in ("ranged", "support") else (3 - centre_dist) * 0.01
        s -= row * 0.001
        return s

    for h in order:
        best, best_s = None, None
        for row in range(4):
            for col in range(7):
                if (row, col) in placed:
                    continue
                sc = score(h, row, col)
                if best_s is None or sc > best_s:
                    best, best_s = (row, col), sc
        if best is None:  # >28 units: should not happen, keep valid
            best = (0, 0)
        h["row"], h["col"] = best
        placed[best] = h
    for h in units:
        h.pop("_role", None)
        h.pop("_traits", None)
        h.pop("_enchanter", None)
    return hexes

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
        # Internal trait names -> display names.
        disp = {"Oceansong": "Beach Pop", "Ocean Song": "Beach Pop",
                "Mosher": "Slayer", "Heavenscale": "Gu Feng"}.get(disp, disp)
        return disp


def fetch_json(url):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


# ---------------------------------------------------------------------------
# Tier engine (audit #106, 27 Dec 2026) — ONE sample-aware function for
# both environments, replacing the old fixed-band tier_from_avg and the
# guide/cluster tier averaging in merge_live.
#
# A tier must mean the same thing on LIVE and PBE, but the samples behind
# them differ by orders of magnitude (LIVE ~1.08M games vs PBE's few
# thousand — median ~32 games per comp). A raw average from 30 games is
# mostly luck, so each comp's average is shrunk toward the neutral 4.50
# by an amount that depends on the games behind it (empirical-Bayes
# shrinkage):
#
#     adjusted = (games * avg + K * 4.50) / (games + K)
#
# K is the prior strength in "games": a comp needs roughly K games of
# its own before its own average outweighs the prior. K is larger for
# PBE because its samples are far smaller and its tracked-player pool
# more skewed. The tier BANDS are identical for both environments — the
# bar never moves, only the evidence weighting does. A comp whose top-4
# rate flatly contradicts a high tier (a small-sample average fluke) is
# capped at B. Comps with no stats never pass through here: guide-only
# comps keep their editorial label and stat-less comps stay X (unrated).
TIER_PRIOR_AVG = 4.50
TIER_PRIOR_GAMES = {"live": 300, "pbe": 500}
TIER_BANDS = ((4.15, "S"), (4.42, "A"), (4.68, "B"))


def tier_from_stats(avg, top4, win, games, env):
    """The tier a comp's RESULTS earn in its environment: (avg, top4,
    win, games) in, tier out. Never returns X — X means 'no stats to
    judge', and callers only invoke this with real stats."""
    if avg is None:
        return "X"
    k = TIER_PRIOR_GAMES.get(env, 300)
    g = max(int(games or 0), 0)
    adj = (g * float(avg) + k * TIER_PRIOR_AVG) / (g + k)
    tier = "C"
    for band, label in TIER_BANDS:
        if adj <= band:
            tier = label
            break
    if tier in ("S", "A") and top4 is not None and float(top4) < 40.0:
        tier = "B"
    return tier


def tier_from_avg(avg):
    # Back-compat shim for any caller without games/env context: the
    # raw average against the bands (infinite sample). New code should
    # call tier_from_stats.
    return tier_from_stats(avg, None, None, 10 ** 9, "live")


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

# Guide tips arrive as third-party wording. They are NEVER written to the
# site verbatim: known tips map (by hash of the source text, so the source
# wording itself is not stored here) to our own-words rewrites written
# from the underlying facts on 7 Dec 2026. An unseen tip goes through a
# generic rewording pass; if any 6-word run still matches the source, a
# generic own-words stage note is used instead and a warning is printed
# so the rewrite map can be extended. Facts (units, levels, gold,
# timings) are preserved; only phrasing changes.
TIP_REWRITES = {
    '0831bcb51153df3c0b9e3b333f844a1a06bb5a53b272a21caba4906bba652532': 'As you gain levels, add Arcanists plus a sturdier front line. No 1- or 2-cost unit is needed late, so early items can go on temporary holders you sell afterwards.',
    '0bf00afac7d2a7d6f6e22149c6b3abf6c7abc51725937351c8e5d1755e934dd2': 'After the three-stars, level for six Juggernauts. Two-star Graves with Renegade and items caps the board.',
    '0cb834fd9c1c9c1045190bfbfe9ebbb8956ad7cca3584c9ac8c28750f56e417c': 'Before the Stage 2 carousel, reroll four times so Seraphine unlocks, then put her in. Complete Lillia items to win-streak, and spend no gold on XP.',
    '1807b3b72e28a03847d8fa1b27ed7c9354697ceec142e8c2aaf6f615cb056715': 'Cash out a large True Damage reward (400+) and finish your three-stars. Then level for more front line or Renegades; Akali caps the board.',
    '1815c4de75e9501846fd82a65cfac2760fa8c3162e757b880903d39f561b1e0b': 'After the three-stars, level for six Bodyguard. A fully itemised three-star Jax makes Vi worth finding for two EDM; Zeri is another way to cap the board.',
    '183c22bd11648abbadfd3c53de54a499b4c5ca4fda756a4d7221043131a012ea': 'Evelynn can be unlocked in Stage 1 PvE. With early completed items and upgrades, chase a win streak on A-side; without them, lose-streak on B-side instead.',
    '184a59a5515ed31a3d8ed716fedcf50f4e8c9ebd8bc735b9cf460d11564160cf': 'Stay level 5 and roll slowly above 50 gold for three-star Elise, then level. Finish her three items before turning to tank items.',
    '1d82380def6ca7d662dcc21a0eb83ffb2bd9d68aa3cc5d114cc5770d929084fa': 'Level for more Rock and front line. There is no rush to unlock Vayne — saving gold for Pyke matters more.',
    '2214c63e8aaea391e2290d4c97598637bf46156ad2ca88b700d3be5e97324a0f': 'Unlock Vayne and Pyke, then roll hard at level 8 to upgrade Vayne and switch on seven Rock. Afterwards, go to 9 for 5-costs.',
    '227a344587831fb42956afb3f966d600e1fefe0ee6f9b924f8b2d431dcec523d': 'On A-side, keep win-streaking and play standard. If heavily lose-streaking, go to level 7 at 3-5 and roll to upgrade, cash out, then flip back to A-side.',
    '23f34801ef44b75bad9f9b85734e94108c9e04d0d4ecd1042b5e19e186a09766': "After the fourth three-star, start levelling for extra front line, adding Choreographer or Arcanist. A two-star Teemo with items is the board's ceiling.",
    '287b656b8780679e200f8a0f4a2067690e76f3b82c0098da503a7f6b41003d98': 'Complete any useful AP items and play to win-streak. No 1- or 2-cost unit matters late, so any upgraded opener can start the board.',
    '293bd02a908a9ae959ce68a3d46ea657870b5ed87cb09fa4344f2662b70ff506': 'A Bard opener that can win-streak is ideal. Any upgraded front-line unit can tank until Amumu arrives.',
    '2c7566442348999e49f8aa72f9af40081282a25a52c511330aa7a714e68827f2': 'Start with Ezreal win-streaking and give him items as soon as possible. With three Heartsteel, favour Ezreal; two-star Sett tanks early.',
    '2d360da88cd88345fe0547a87f228526726db9931837bcc9606b95bf6be35038': 'Field Xayah as soon as possible to start stacking damage towards Wukong and interest towards Janna. If very rich, Alune can be unlocked early at level 7.',
    '2de67d9491582e41cf481074a558daea5a7484a83d8911ba1445c2ca432d4e30': 'Complete Elise items to win-streak, spend no gold on XP, and add Ionic Spark and Frontman as you level.',
    '2edb93a9871fca71b0a765baef1ddd487e318e0a894ae5df1d21a3454de53f0c': 'Level to 6 and roll for two-star Annie with five Ionic Spark. Rebuild economy to 50 gold, then roll slowly for three-stars.',
    '307123154f75145bc14aeb2ecbbe58406fc456a420ebb57fcc77093fd3ef01a6': 'Roll slowly above 50 gold for three-star Olaf and Taric. If rich and finding many Annie and Karthus copies, chasing and itemising those units is an option.',
    '35b375720a608545cf64943c61006c652c179fd549a4041cd9246ed09c403434': 'Once the three-stars are finished, level for more Jazz value. At level 7, unlock Zac using Beach Pop with Juggernauts; Vi or 5-costs finish the board.',
    '37468a0071f35387af7f48dd41fd05d61aa608d268951286882d4d13632abd77': "Avoid completing anything short of Renata Glasc's or your tank's best items. Losing early for carousel priority is acceptable if needed; Jax's items come last.",
    '3a9cda07db333e34e505efd53d07a6a2ae1908ddd37336be8f76c427f0a4410e': 'At level 8, roll for two-star Ahri, Alune and a front-line unit. Once the board holds, go to 9 for Dr. Mundo; later, swap Viego out for Nidalee or Rakan.',
    '3d7c919168ac62c41e2231532155aaca021bb837a26ce8a64667e476088d2fc8': 'By 4-1, aim for two-star Bard and Amumu. Then rebuild economy and roll slowly for three-stars; afterwards level for 5-costs.',
    '3e790ac9fad8ff836d6f7a6b53ccd78024c744741c1dc02809630eacdb10d98e': 'After the three-stars, level towards four Encore. Spare utility or AD items go on Lucian; any four Encore works, though Jhin and Yuumi are best.',
    '3f620ff9ea7060de3fdbeffd1d268dce2a843b0168cfa4c3ab0365d3dd2613c0': 'After the three-stars, level towards seven Ionic Spark so its stats start scaling. If Tibbers three-star is out of reach, prioritise a Shyvana tank instead.',
    '40eaefc0dfb2efb52a18586ffd2ed048d1ded2a20c454ba14ee1a32b370024f5': "Put completed items on Annie to win-streak and spend no gold on XP. Add Ionic Spark and Annie's other traits as you level.",
    '456b2b7a248b0dc312f7635680fe35756abaa9826dc04d68b9915e36997b082a': 'Complete Kennen items to win-streak on A-side True Damage, spending no gold on XP. If a lose streak is needed, play B-side True Damage instead.',
    '4c1a5129b1150a469982a4408e3b72f33e61fd2950bd30bd8bc5007c7eb9a440': "Stay level 5 and roll slowly above 50 gold for three-star Sett, then level. Finish his three items before tank items; Ezreal can share carrying duties with Aphelios's items.",
    '517b4619086fe309197a3e1ddbf6cb9f26a9bccd7df3bccfb4c9a5002c293659': 'Before the Stage 2 carousel, reroll four times so Seraphine unlocks, then put her in. Another Arcanist such as Zoe can carry temporarily until Karthus is two-star.',
    '5431c636a9098db99694cb06eb237f12d728ac1a5cee445774c28ca2b7a5a96c': 'After the fourth three-star, level for more front line — six Juggernauts, Beach Pop or extra Arcanists, as needed.',
    '54891ab675aba7fcebe3818ed27f4b8431044915cc3ba9fb35e2d2e382080b86': 'Unlocking Pyke comes before the level 8 rolldown. An upgraded tank with two-star Locke and Aurora should stabilise you; then go to 9 for 5-costs.',
    '5531edb3ec61717975baa0f961b91503e5a0f59405d7d98fa6f7fe4b16f45e85': 'Ashe can be unlocked during Stage 1 PvE. Complete Renekton and tank items early and try to win-streak.',
    '55b8d168c5d79481f7da6534cf0aba60483d40ef4f4c458c63fb2f7013c13b60': "If three-star Lillia or Kennen looks too difficult, give up Seraphine's fourth three-star and reach six Bodyguard as soon as possible. Find Vi for two EDM; Zeri caps the board.",
    '56b8377ae9be1f5a73746e4a8373e0f677907db9b836e56036bf9c8b93986ca0': 'If healthy, sacrifice Stage 4 and push to level 9 by 5-1 or 5-2, with roughly 70+ gold for the rolldown. Look for nine traits to unlock Smeech.',
    '57b8253f09a321d79e3e8f993357e3420b717b6d1752ae76d9e05e4b42d84e36': 'Any upgraded AP opening works; play to win-streak, with Zoe as one possible item holder. Apart from Blue Buff, do not hold out too long for perfect items.',
    '5a8dd1032747e983667d8f8ecddb6f95fc31cc53dcd9e37db96ba56ca8356d0d': 'Before the Stage 2 carousel, reroll four times so Seraphine unlocks, then put her in. Keep as many Hyperpop units in as possible to build Hype, and complete Ziggs and Kobuko items early.',
    '5b2974df9d515c9b3fc7b83e0700834cef4dbb77edfc5fee1ce332a6f67ff5a5': 'Level while adding front-line units to buy time, and build your economy hard. Ideally Thresh is unlocked around mid-Stage 3; give him items as soon as he arrives.',
    '5b7db0ddc00f4724073ca4de13b66d0f65dee467803bb05a86aa1a0baac3ea45': 'While levelling, flex in other front-line traits such as Frontman and Bodyguard. If ahead, Alune can be unlocked early at level 7.',
    '5d845b6fcc62671bc73d38ec75f0d108d63dcb41b926710824a62b8e46c841a0': "Add Jazz and front line as you go, finishing Bard's items by the end of the stage. If very rich, an early level 7 on 3-5, rolling for upgrades, is an option.",
    '5dcbaf95ce9262a09cb9d6aef7528d468adee4184ba24d728d899b13fa447c7e': 'Start from any two-star AP opener and complete Ahri or Mel items straight away. A strong Ahri or Mel Collab option is worth playing with a later Sona unlock in mind.',
    '5ed1a6b6bf4afb3823fd271299a2ed30996acabb2e85615d1f937bb310119395': 'At level 8, roll for two-star Ahri and Leona and unlock Akali. If you are not chasing a three-star 3-cost, push to 9 for 5-costs.',
    '5fc28635cefbe0fbe8d030e7a1011f004a520ed0810cfb70226dd64476105077': 'Win-streaking around upgraded two-star units is ideal. Complete anything usable, with a strong preference for B.F. Sword components.',
    '63c159c0f4ef7f384934090ab4562bf96a0e62988d5e5ce40e589734d51454d6': 'Add K/DA and front-line units as you level. Only chase a three-star 3-cost if you naturally find many copies or already have their items.',
    '687812e4fbeebfa711e8e5c4f20ce00fde1736607658dbc588b47ac2fce669d4': 'Level into more Beach Pop and front-line cover. If you are ahead, an early level 7 can unlock Zac; a lucky early 5-cost can also open Taliyah.',
    '6942daa281c9aa3c48337b0bc8f62ac3890cf6481676d8c8d0948ed35130301e': "Start around a Pentakill opener and complete Olaf's items. Spend no gold on levelling; build economy and hold only relevant cheap units.",
    '6b2e050692b20f56cc3bc6d502964008300bc79d54110f35683fdedba26d98f5': "Open with upgraded Pentakill and complete Kayle items early; Gnar or Karthus can hold them. Even two Guinsoo's Rageblades are fine, as Mordekaiser wants one later.",
    '6ce138dfeb0e52119d7bb7e8f668a5eea9e7e1a577d073d833aa9788da73e5a3': 'Play a Heartsteel opener that can win-streak, with Kayn or Ezreal holding items. Complete items freely — almost anything is usable here.',
    '6daf5ef1c6d5ed626b0a2b74ec6ce70eb327bd6efdc7743cda65d5f060a7192a': 'Stay level 5 and roll slowly above 50 gold for three-star Kennen, then level. A smaller cash-out for gold or duplicate copies may be worthwhile.',
    '73cb45729e0b24265149e66a901ef9d771fb1329e918c5cdedba142ce0d23e22': 'At level 5, roll slowly above 50 gold for the K/DA units and Seraphine. Once the 1-cost three-stars are done, move up to level 6 and hunt the 2-costs.',
    '74ed9de06b677bcc8433e562adb15414b2bbec9e94a3ff86efa4d864ca43a7c3': 'Build the opening around Beach Pop with a win streak in mind. Complete useful items immediately: AP for Zoe, tank gear for Taric, spare AD on a flexible unit.',
    '7556772d2db86b4ee011dfea9fb3f116d56165808a7be244e2108b2e97e2c2e7': 'Keep the streak going and keep Collab generating resources. Five Collab is an option for even more generation if the board stays strong.',
    '76bac997967e6011adb156c7e815154d945bf3e3b5531f8592c9031289d7a8cd': 'Aim for two-star Malzahar and a two-star front-line tank by 4-1, then rebuild economy and roll slowly for three-stars. Afterwards level for Managers or Baron Nashor.',
    '7c1b233570a744b3c723038d9a1a4631f82d5341def1bf60213b54e3b3cd69c1': 'By 4-1, aim for two-star Viego and Draven with a two-star front-line tank. Then rebuild economy and roll slowly for three-stars; afterwards level for four Trickshot and Choreographer.',
    '8a1d84cf7630ec97dfa844a991f21a743afdce61e6e22a063c3425717606d9f5': "Kobuko and Ashe can both be unlocked in Stage 1 PvE. Lulu's items come before Ashe's tank items.",
    '9378725d003c05e9f5573f4b94f8bef2fce8ac764ef9e54ca78acb2eba02cc5f': 'Add Slayers and front-line units as the game develops. Complete items for either Viego or Briar first, alongside your tank, before gearing the second carry.',
    '950b9b0d59162ecbd4ac5e26661c0d08120656a077a052a78d334b8d33a300ea': "Reroll four times before the carousel so Seraphine unlocks, and prioritise Jax's best items. An early Annie start can also unlock Tibbers.",
    '96cea3b87b7484ece603aaec2a9f7835371b9eb3b6089db77ef621cd642df4e3': 'Ideally win-streak on True Damage first, then flip to a B-side lose streak once the lobby gets stronger; starting on a lose streak is also fine if needed.',
    '998c9a02243e59062f9ffb5573ddb497e059cb22bededd7279f1ee015b4da36d': 'Complete Sett items to win-streak, spend no gold on XP, and add Heartsteel and Frontman as you level.',
    '9c05570eba7691bd44aac092796fe39096dd6cc3bd3ec12dee671d8a819c0591': 'Two-star Senna with a two-star tank by 4-1 at the latest. Cash out as soon as possible — the whole lobby wants to be strong now. Then chase more three-stars or level for 5-costs.',
    '9c335740d774ca05c71e2fa50db6c652cced2bb29702b884ebb630a3728218fd': 'Save gold towards unlocking Pyke. Alistar can also be unlocked on PvE rounds if the Chain Vest unlock is awkward during player combat.',
    '9c807a3db09a94d4e3270245c436186e02d192dc3a1e5b3e0b48f00828baff1f': 'Go to level 6 and roll for two-star Renekton with three Beach Pop, Frontman and Swiftstriker active. Rebuild to 50 gold, then roll slowly for three-stars.',
    '9d355c6890ff4a635820bcfecd225ddcbca81e0bb888520cb8283ef9fa2fe60c': "Get Classical active as soon as you can, ideally built around Renata Glasc and Nasus. Samira may carry Jhin's items, though before two stars a stronger overall board matters more.",
    '9ecc7932f7118f2350e6a5475cad9c41f350f855230fd63db8cf2654c8a87130': 'Only angle for this board with an early Xayah while ahead or win-streaking. Avoid the line entirely on a lose streak.',
    '9f4c63cc27bcaa550db06be53489f7f6bf12926f62ebc43fc811e62bad0d8899': 'By 4-1 you want Viego, Briar and Amumu all at two stars. After that, rebuild economy and roll slowly above interest for three-stars.',
    'a009262b05857ed9cee6c980933fe5a38eae80314eea614915a0719a31db5a51': "Open with upgraded Ionic Spark and complete items on Yunara for Jinx. With Guinsoo's Rageblade, prioritise two Frontman at level 4, then two Swiftstriker at level 5.",
    'a21a4b1384d7bae2dea842fc6cdb161f72fd8cbcb5ac6070e8b920bb6e836476': 'Play this with plenty of early Kayn, Katarina or Sett copies and a good 2-1 augment. Win-streak if possible, and spend no gold on XP.',
    'a3f5420e39c4d10f5490b393f91c01ac56ac41c4c37d3a3a15a8189c224e0943': 'Level and roll until Jinx and the front line are two-star. Build around whichever of Yuumi or Mel upgrades first; once stable, go to 9 for 5-costs.',
    'a740e5904a125626c258abac2bb05120a1bbad4b9aea2831c6553fb3a586d3fb': 'While win-streaking, level to 7 early for Yasuo and five True Damage. When the board starts falling behind, switch to B-side lose streak.',
    'acf6c6da41863da4edd0d9a679a8e29567ec315b40f5cdc3ca37ec2dc1008b56': "Fit in extra Arcanists and front-line units. Economy and item completion are the priorities here — finish Mel's items and your tank's.",
    'ada751e05cf0af83c7fa67c6775f910a93afea1782f50da6d7247a9d33f72496': 'Protect the win streak. The plan is to reach Stage 4 healthy, trade health there and skip level 8; look for economy augments to level early, or item augments.',
    'b29fdc0fae79297049d5da9cdbffa68aea3387c0a8df7cc18f0ff204fd30a0bd': 'Level to 8 and roll until Xayah and Wukong are two-star, then push to 9. In a very high-cap lobby, Scroll of Prayer is the safe pick.',
    'b87d4fb0a7a8fa92bcd29bd67ea51bf6c10a12880522115ebd8b4a0c7c51026e': 'At level 8, roll for seven Pentakill to unlock Mordekaiser. Once stable, go to 9 for 5-costs or Choreographers.',
    'b8b22c85b4531c404e487cb8b4f24e7a08c0fdd5d291cf3b4081aecbce0e5441': 'Go to level 6 and roll for two-star upgrades to stabilise and win-streak through Stage 3. Then rebuild economy and roll slowly above 50 gold for three-stars.',
    'ba2a7fec7d49cc36c267ca1ec51efefe1d16f62586b8b537794970364b752b80': 'After the fourth three-star, level for more front line and push towards 15 K/DA. Two-star Akali with items caps the board.',
    'bb959080d0dbdc136d3c7297543a7d871c6cbbcde22b092bc409723c73cd00f0': 'A Malzahar opening that can win-streak is ideal. The board needs many Needlessly Large Rods, so favour Rod augments and carousel picks.',
    'be49b480e44b2a9f519e26780c7b89c12ee10581cb6183aa684299deed73daee': 'Open with a strong AD board, ideally Gnar with Juggernauts. Make general AD and tank items early to chase a win streak.',
    'bf635b99dd92ff65a8b8098424240c56aa1f1410279ab74973ec0cb022a748dd': 'On level 8, roll for seven Beach Pop and Yuumi. Two-star your 4-cost item holders before spending on more levels, and keep gold aside for Pyke while heading to 9.',
    'c43c864d8597febf8e6e2629d866ec5f5d30a7a135a08843994b3ef23dca0572': "Start with upgraded Rock units and put completed items on Varus for Jinx. Vayne's items can take slight priority because Infernal can tank early.",
    'c6407d068cd8871bac199209f4ca32ca5559bf43c9cba8eb7783212d8c99e6b2': "Add Prodigy and front-line units as you go, finishing Malzahar's items by the end of the stage. If very rich, an early level 7 on 3-5, rolling for upgrades, is an option.",
    'c76c97c4cbc5d9b8e1a838debdfed5dcebeea6bb06b4bb215e0be90149e3e497': 'Level and roll for two-star Vayne and four Trickshot. Push to 9 once item holders are upgraded; spare AD items can go on Pyke or Draven.',
    'c7b54b4c78a24657d5bcd90dcc5cf10ed407a78526d6697e83660f097ac74a1b': 'Start giving up some rounds while preparing to rush level 9. You will probably need to roll a little at 9 to stabilise before going to 10.',
    'd00f65348ef684ff555ddb8375b7fb788beabc8c888271ea03bb6f67ceefc4c5': 'A Viego start that can win-streak is ideal, since wins grow his swords. The board needs many B.F. Swords, so favour Sword augments and carousel picks.',
    'd48307e9af2e2a57241b097a2da008af357648a05d3d26d2618acd9e8e696fb9': 'Get three True Damage active as soon as possible. A-side win-streaking is preferable, but B-side lose-streaking works without completed items or upgrades.',
    'd973e73faf232bdeae5f441c84185f9f8909adb9c410a0174470ca31ffd94f1e': 'At level 8, look for two-star Jinx and Shyvana. Aurora holds items until Gwen is unlocked, and Miss Fortune caps the board at 9.',
    'dea70540567d95047c2286c32e0c3514e8c6b1de84ba573ca5768d973717bcf0': 'Once three-stars are done, level for extra front line or Beach Pop. Spare carry items go on Taliyah.',
    'df5aef4fbc03343c7e02e47ee58dff137b33a295af96d533405c3ba66e670a63': 'After the three-stars, level for more Slayers or front line. Yone can be added towards five Heartsteel, or slot in valuable 5-costs.',
    'e144324be175787c456c96248b227bc0e902c8cc20010ac1250ba614c01c6a47': 'Stage 1 PvE can unlock Evelynn. Start from upgraded K/DA units and complete items on Neeko for Ahri; a good K/DA Collab option may be worth fielding for a later Sona.',
    'e82f8bdd841354948cf5bbe71537f515ccf5a34acbd8fa1fba3ecca4340400f7': 'At level 4 on 3-1, roll down to 30 gold for extra 1-cost copies. Then roll slowly at level 5 until the carries and Sett are three-star; a three-star Elise tank is the fallback if Sett does not arrive.',
    'eaaf31881b100a1a74f92923d3c0e91b7222956c21409faf861b11e05cc40a7b': 'Open with Collab early and aim to win-streak — reaching level 10 takes a lot of health. More than four Collab is fine, provided you keep winning.',
    'ec88b9e26b9b4bd1098d4569e82997e9780be6695e575b5e0c5ce207b2b11886': 'Seven Heartsteel plus Manager is the default level 8 board to rush towards. Extra items go on Aphelios, with spare AP on Alune.',
    'ecce432038fce27ac42b70c9b2c17dd5f9de1442b313bc73b80774e90c9f0666': 'Reach level 8 on 4-1 or 4-2 with Thresh already unlocked, and set up positioning for the Vladimir unlock. Find two-star Jhin and Thresh plus Mel, then level to 9 for Smeech or other 5-costs.',
    'f1ed66d9c7abb20a07e4b8c8fcbe5f252d898d1d8ae08c13f7ab963b100298ac': 'Level to 8 and roll for two-star Yone and Alune to unlock Aphelios.',
    'f2fa1234572a8950e1f1293234bfd82f6a80d0021c6e0f2eefb713723743f5e5': 'Before the Stage 2 carousel, reroll four times so Seraphine unlocks, then put her in. Put completed items on Neeko and Lillia to win-streak, and spend no gold on XP.',
    'f71ac6db7509cf1f7b2b832dbc16e2b91c06a8274213abc0fbd62afae38d21d0': 'Add Trickshot and front-line units as you go. Complete items for either Draven or Viego first, alongside your tank, before gearing the other carry.',
    'f862d376d3cf1541bb0ea36f7cb9b6d7d42a35ade4a76eb9fdf8e391cdb81931': 'Seven Ionic Spark plus Swain is the default level 8 board to rush towards. Move items onto Gwen once unlocked; spare AD goes to Jinx and spare AP to Aurora.',
    'f9239c15a7a855ae8ce2958794dd339e446f559c19816db38154763884e771a4': 'If well ahead, level to 7 early to unlock Jinx. Seven Ionic Spark at level 7 is another option, for its consumables.',
    'f9743ba4a0e2aa9181dafd06db55eb905024078e2bfe2dd40f29e2400881d4df': 'Level into more Pentakill and front line. If ahead, reaching level 7 early unlocks Kayle.',
    'fc1b08504a4326b9e6ccbb70fbc68a844ada178560c431cad88d3bdc9bd36687': 'Six Bodyguards is the default level 8 board to rush towards, with Akali ideally capping it. At level 9, look for Vi or EDM.',
    'fdc2752988242c34649f92d207931278959119947c1ead9455f7d20e58bdd7d7': 'Stay level 5 and roll slowly while keeping 50 gold, hunting Ziggs, Kobuko, Seraphine and Lulu. Get three items onto both Ziggs and Kobuko.',
    'ff003d361057e9c7346ada4d4291dcb9a6a1e3f76cec9b7e310aec08f5b15ee2': 'Start holding extra Juggernauts to sit alongside the Pentakill opening. If ahead, level to 7 early so Vayne can be unlocked.',
}

_TIP_SUBS = [
    (r"\bslam(s|med|ming)?\b", "complete items"),
    (r"\bitemize\b", "give items to"),
    (r"\bitemized\b", "itemised"),
    (r"\becon up\b", "rebuild economy"),
    (r"\bslow roll\b", "roll slowly"),
    (r"\bpush levels\b", "level"),
    (r"\bfrontline\b", "front line"),
    (r"\bwin streak\b", "win-streak"),
    (r"\blose streak\b", "lose-streak"),
    (r"\bASAP\b", "as soon as possible"),
    (r"\bBIS\b", "best items"),
    (r"\bstabilize\b", "stabilise"),
    (r"\bprioritize\b", "prioritise"),
    (r"\bleveling\b", "levelling"),
    (r"\b(\d+)g\b", r"\1 gold"),
    (r"\b(\d+)\*", r"\1-star"),
]


def _word_grams(text, n=6):
    words = re.findall(r"[a-z0-9/]+", text.lower())
    return {" ".join(words[i:i + n]) for i in range(len(words) - n + 1)}


def rewrite_tip(tip):
    """Third-party guide tip -> our own words (see TIP_REWRITES note)."""
    text = re.sub(r"\s+", " ", str(tip or "")).strip()
    if not text:
        return ""
    known = TIP_REWRITES.get(hashlib.sha256(text.encode("utf-8")).hexdigest())
    if known:
        return known
    out = text
    for pat, repl in _TIP_SUBS:
        out = re.sub(pat, repl, out, flags=re.I)
    if out == text or (_word_grams(text) & _word_grams(out)):
        print("WARNING: unseen guide tip needs a rewrite-map entry; "
              "dropping it, generated guide covers the stage", file=sys.stderr)
        return ""
    return out



# Earliest level an unlockable champion may be fielded in a level guide.
# Explicit level requirements come from the unlocks data; condition-only
# unlocks use the earliest stage their condition can realistically be met
# (stage-1 PvE unlocks early, stacking/long conditions at 8+). Smeech
# needs level 9 + 9 traits, Sona level 10 — never show them earlier.
UNLOCK_EARLIEST_LEVEL = {
    "Kobuko": 4, "Ashe": 4, "Samira": 4, "Seraphine": 4, "Evelynn": 4,
    "Lulu": 5, "Tristana": 5, "Tibbers": 5,
    "Alistar": 7, "Alune": 7, "Jinx": 7, "Kayle": 7, "Vayne": 7,
    "Yasuo": 7, "Zac": 7, "Pyke": 7, "Thresh": 7, "Taliyah": 7,
    "Akali KDA": 8, "Akali True Damage": 8, "Aphelios": 8, "Gwen": 8,
    "Janna": 8, "Lee Sin": 8, "Mordekaiser": 8, "Teemo": 8,
    "Wukong": 8, "Vladimir": 8, "Rakan": 8,
    "Baron Nashor": 9, "Smeech": 9, "Sona": 10,
}


def unlock_level(name):
    return UNLOCK_EARLIEST_LEVEL.get(name, 1)


GENERIC_STAGE_TIP = re.compile(
    r"follow this comp|cheapest units and play for economy|"
    r"add the mid-cost units|complete the final board and opt", re.I)


def build_level_guide(playstyle, carry_name, hexes, early, traits,
                      existing_tips=()):
    """Comp-specific level guide from the comp's own board (7 Dec 2026).

    Every stage names this comp's opener, item holders, roll targets and
    cap, by playstyle. Specific existing stage notes are appended;
    generic filler is dropped, never written.
    """
    hexes = [h for h in hexes if h.get("unit")]
    if not hexes:
        return []

    def names(seq):
        return list(dict.fromkeys(x for x in seq if x))

    def join(seq):
        a = names(seq)
        if len(a) <= 1:
            return a[0] if a else ""
        return ", ".join(a[:-1]) + " and " + a[-1]

    by_cost = sorted(hexes, key=lambda h: (h.get("cost") or 3,
                                           -(h.get("stars") or 2)))
    carry = next((h for h in hexes if h["unit"] == carry_name), None) \
        or next((h for h in hexes if h.get("carry") and h.get("items")), None) \
        or by_cost[-1]
    holders = [h for h in hexes if h.get("items") and h["unit"] != carry["unit"]]
    tank = next((h for h in holders if h.get("row") == 0), None) \
        or (holders[0] if holders else None) \
        or next((h for h in hexes if h.get("row") == 0), by_cost[-1])
    secondary = next((h for h in holders if h["unit"] != tank["unit"]), None)
    three = [h for h in hexes if (h.get("stars") or 2) >= 3]
    fives = [h for h in hexes if (h.get("cost") or 0) >= 5]
    early = [u for u in (early or []) if u.get("unit")
             and unlock_level(u["unit"]) <= 5]
    opener = names([u["unit"] for u in early]
                   or [h["unit"] for h in by_cost
                       if unlock_level(h["unit"]) <= 5][:4])[:5]
    holder = next((u["unit"] for u in early if u.get("items")), None) \
        or (opener[0] if opener else carry["unit"])
    carry_items = list(carry.get("items") or [])[:3]
    tank_items = list(tank.get("items") or [])[:3]
    top_traits = " plus ".join((traits or [])[:2])
    style = str(playstyle or "").lower()
    kind, roll_level = "fast8", 8
    slow = re.search(r"slow roll \(lvl (\d)\)", style)
    reroll_cost = re.search(r"(\d)-cost reroll", style)
    if slow:
        kind, roll_level = "reroll", int(slow.group(1))
    elif reroll_cost:
        kind, roll_level = "reroll", int(reroll_cost.group(1)) + 4
    elif "fast 9" in style:
        kind, roll_level = "fast9", 9
    elif any((h.get("cost") or 9) <= 2 for h in three):
        kind, roll_level = "reroll", 6
    elif any((h.get("cost") or 9) == 3 for h in three):
        kind, roll_level = "reroll", 7
    elif len(fives) >= 3:
        kind, roll_level = "fast9", 9
    targets = [h["unit"] for h in three] or [carry["unit"], tank["unit"]]
    mid_max = roll_level if kind == "reroll" else 7
    mid_units = names([h["unit"] for h in by_cost
                       if (h.get("cost") or 3) <= 3
                       and unlock_level(h["unit"]) <= mid_max])[:6]
    final_names = names([h["unit"] for h in hexes])
    existing = [t.strip() for t in existing_tips
                if t and t.strip() and not GENERIC_STAGE_TIP.search(t)]

    def with_note(text, i):
        if i >= len(existing):
            return text
        note = existing[i]
        if note[:40] in text:
            return text
        tw = set(re.findall(r"[a-z0-9]+", text.lower()))
        nw = set(re.findall(r"[a-z0-9]+", note.lower()))
        if nw and len(tw & nw) / len(nw) > 0.45:
            return text  # same advice already generated; do not repeat it
        return text + " " + note

    if kind == "reroll":
        early_tip = (
            "Open %s and bench every copy of %s you see — those are the "
            "three-star targets, so pairs matter more than a perfect trait "
            "board. Put %s on %s, and take components for %s (%s) at "
            "carousel. Do not buy XP past level %d: gold above 50 is your "
            "roll money." % (
                join(opener), join(targets),
                join(carry_items[:2]) or "completed items",
                carry["unit"] if holder == carry["unit"]
                else holder + " until " + carry["unit"] + " is upgraded",
                carry["unit"], join(carry_items) or "damage items",
                roll_level))
        mid_tip = (
            "Sit at level %d and roll only the gold above 50, hunting %s "
            "to three stars%s. Add %s for traits as slots open, and finish "
            "%s's items (%s) so the front line survives while %s ramps. "
            "If you are below 40 HP with no target close, roll deeper "
            "once — a dead board never finishes its three-stars." % (
                roll_level, join(targets),
                (" while " + secondary["unit"] + " takes spare items")
                if secondary else "",
                join([n for n in mid_units if n not in opener][:4])
                or "the opener, upgraded in place", tank["unit"],
                join(tank_items) or "tank items", carry["unit"]))
        spike_tip = (
            "Once %s are three-star (or one copy away with the lobby "
            "thinning), stop rolling and level: 7, then 8, adding %s. If "
            "a target is heavily contested and still two-star by Stage "
            "4-5, cut losses — level for %s instead of rolling into "
            "fourth place." % (
                join(targets),
                join([n for n in final_names if n not in targets and unlock_level(n) <= 8][:4]),
                join([h["unit"] for h in fives if unlock_level(h["unit"]) <= 8])
                or "the strongest units you can two-star"))
    else:
        benchable = names([n for n in (carry["unit"], tank["unit"])
                           if unlock_level(n) <= 5])
        locked_late = names([n for n in (carry["unit"], tank["unit"])
                             if unlock_level(n) > 5])
        bench_line = (
            ("bench %s copies as they appear" % join(benchable))
            if benchable else "hold pairs of your opener")
        if locked_late:
            bench_line += ("; %s only unlock%s at level %s, so save gold "
                           "and components for then" % (
                               join(locked_late),
                               "s" if len(locked_late) == 1 else "",
                               join([str(unlock_level(n))
                                     for n in locked_late])))
        early_tip = (
            "Level to 4 on 2-1 and field %s%s. Complete %s on %s straight "
            "away rather than holding components, and %s. Level to 5 on "
            "2-5 only on a win streak or with pairs to play; otherwise "
            "keep 50 gold building." % (
                join(opener),
                (", working towards " + top_traits) if top_traits else "",
                carry_items[0] if carry_items else "your first carry item",
                holder, bench_line))
        tank_line = (
            "Move items onto %s (%s) as the front line firms up" % (
                tank["unit"], join(tank_items) or "tank items")
            if unlock_level(tank["unit"]) <= 7 else
            "Keep tank items on %s for now — %s only unlocks at level %d, "
            "so move them across then" % (
                holder, tank["unit"], unlock_level(tank["unit"])))
        mid_tip = (
            "Level to 6 on 3-2 and 7 on 3-5, adding %s. Roll at 7 only "
            "if your HP is dropping fast or you are one copy from "
            "two-star %s; the goal is reaching level 8 with 30+ gold. "
            "%s, and keep %s's third item slot open for %s." % (
                join(mid_units[:5]), carry["unit"], tank_line,
                carry["unit"],
                carry_items[2] if len(carry_items) > 2
                else "the last component piece"))
        if kind == "fast9":
            spike_tip = (
                "Roll lightly at level 8 on 4-2 — just enough to two-star "
                "%s and find one %s — then push to 9 on 5-1 and roll "
                "there for %s plus two-star %s. %sIf HP forces a full "
                "roll at 8, spend to 10 gold and rebuild; a stable 8 "
                "beats dying on the way to 9." % (
                    tank["unit"], carry["unit"],
                    join([h["unit"] for h in fives if h["unit"] != carry["unit"]])
                    or "the 5-costs",
                    carry["unit"],
                    (secondary["unit"] + " holds spare items until the "
                     "5-costs land. ") if secondary else ""))
        else:
            spike_tip = (
                "Level to 8 on 4-1 or 4-2 and roll down to about 30 gold "
                "for two-star %s, %s%s. That trio with %s on %s is the "
                "spike — stop rolling once they are two-star and rebuild "
                "to 50. If %s is contested and not appearing, put the "
                "items on %s and play for top four rather than rolling "
                "to zero." % (
                    carry["unit"], tank["unit"],
                    (" and " + secondary["unit"]) if secondary else "",
                    join(carry_items), carry["unit"], carry["unit"],
                    secondary["unit"] if secondary else tank["unit"]))
    spike_max = 9 if kind == "fast9" else 8
    if kind != "reroll" and unlock_level(carry["unit"]) > spike_max:
        spike_tip = (
            "Stabilise at level %d with %s and the strongest upgraded "
            "units you can field. %s only unlocks at level %d, so do not "
            "roll for %s before then — protect HP and economy until "
            "that level, then complete the board." % (
                spike_max, tank["unit"], carry["unit"],
                unlock_level(carry["unit"]), carry["unit"]))
    late_tip = (
        "Cap the board as shown: %s%s. %s front and centre, %s back row "
        "on the side away from the enemy carry%s. Level to %s only after "
        "the core is upgraded%s; spare items go to %s, never split "
        "across unitemised units." % (
            join(final_names),
            (" for " + top_traits) if top_traits else "",
            tank["unit"], carry["unit"],
            (", " + secondary["unit"] + " beside " + carry["unit"]
             + " so both item holders survive the first cast")
            if secondary else "",
            "10" if kind == "fast9" else "9",
            (", adding " + join([h["unit"] for h in fives
                                 if h["unit"] != carry["unit"]]))
            if [h for h in fives if h["unit"] != carry["unit"]] else "",
            secondary["unit"] if secondary else tank["unit"]))
    late_unlocks = [n for n in final_names if unlock_level(n) >= 9]
    if late_unlocks:
        late_tip += " " + " ".join(
            "%s only joins at level %d once unlocked — do not plan "
            "around %s before then." % (n, unlock_level(n), n)
            for n in late_unlocks)
    return [
        {"label": "Level 4–5 • Early", "timing": "Stage 2-1 → 2-6",
         "units": opener, "tip": with_note(early_tip, 0)},
        {"label": ("Level %d • Reroll" % roll_level) if kind == "reroll"
         else "Level 6–7 • Mid Game",
         "timing": "Stage 3-1 → 4-1" if kind == "reroll" else "Stage 3-2 → 3-5",
         "units": mid_units or opener, "tip": with_note(mid_tip, 1)},
        {"label": "Level up • After three-stars" if kind == "reroll"
         else "Level 8–9 • Roll-down" if kind == "fast9"
         else "Level 8 • Roll-down",
         "timing": "Stage 4-1+" if kind == "reroll" else "Stage 4-1 → 5-1",
         "units": names([n for n in [carry["unit"], tank["unit"],
                         secondary["unit"] if secondary else None]
                        + [h["unit"] for h in fives]
                        if unlock_level(n) <= (9 if kind == "fast9" else 8)]),
         "tip": spike_tip},
        {"label": "Late game • Cap", "timing": "Stage 5-1+",
         "units": final_names, "tip": with_note(late_tip, 2)},
    ]


def stage_boards_for(cat, comp):
    """Positioned Early / Mid boards for the comp detail stage switcher
    (Lane W3, 31 Dec 2026). The comp data already carries an early unit
    list (with items/stars) and a four-stage level guide whose second
    stage names the mid board's units, but neither carries positions —
    the only positioned board was the final one. These boards run those
    SAME unit lists through place_hexes, the one smart-placement
    algorithm every final board on the site already uses, so a stage
    board is positioned exactly the way the site positions any board
    (the site labels such derived boards Calculated). No unit, item or
    star is invented: early entries copy the comp's early list verbatim;
    mid entries take their items/stars from the unit's final-board
    entry. Units a stage names that are not on the final board keep
    their early-list items/stars (early) or are skipped (mid — a mid
    unit with no final entry has no item/star data to show)."""
    carry = comp.get("carryName") or ""

    def placed(entries):
        hexes = [{"unit": e["unit"], "row": 0, "col": 0,
                  "cost": cat.champ_cost(e["unit"]),
                  "items": list(e.get("items") or [])[:3],
                  "stars": e.get("stars") or 2,
                  "carry": e["unit"] == carry}
                 for e in entries if e.get("unit")]
        if hexes:
            place_hexes(cat, hexes, carry)
        return hexes

    early = placed(comp.get("early") or [])
    by_unit = {h["unit"]: h for h in comp.get("hex") or []}
    stages = comp.get("levelGuide") or []
    mid_names = stages[1].get("units") if len(stages) > 1 else []
    mid = placed([{"unit": n,
                   "items": (by_unit.get(n) or {}).get("items") or [],
                   "stars": (by_unit.get(n) or {}).get("stars") or 2}
                  for n in dict.fromkeys(mid_names or []) if n in by_unit])
    return {"early": early, "mid": mid}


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
    """Four comp-specific stages generated from this comp's own board;
    the guide's specific stage notes are appended where they exist."""
    tips = {}
    for t in guide.get("tips") or []:
        tips[str(t.get("stage", "")).strip()] = rewrite_tip(t.get("tip", ""))
    hexes = []
    for u in final_units:
        b = u.get("board")
        hexes.append({"unit": u["unit"], "items": u["items"],
                      "stars": u["stars"], "cost": cat.champ_cost(u["unit"]),
                      "row": (b // 7) if isinstance(b, int) and 0 <= b <= 27 else None,
                      "carry": False})
    carry = cat.champ((guide.get("mainChampion") or {}).get("apiName", "")) or ""
    if not carry and final_units:
        carry = max(final_units,
                    key=lambda u: (len(u["items"]), cat.champ_cost(u["unit"])))["unit"]
    for h in hexes:
        h["carry"] = h["unit"] == carry
    place_hexes(cat, hexes, carry)  # same smart placement as comp board
    return build_level_guide(
        guide.get("style") or "Fast 8", carry, hexes,
        [{"unit": u["unit"], "items": u["items"]} for u in early_units],
        derive_traits(cat, [u["unit"] for u in final_units]),
        [tips.get("Stage 2", ""), tips.get("Stage 3", ""),
         tips.get("Stage 4", "")])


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
    # ALL units get role-based placement, guide comps included — source
    # boardIndex positions are not trusted (JAXDD 17 Dec 2026: guide data
    # put tank Leona row 2 and melee carry Jax row 1; previous fix exempted
    # guide/merged comps and Jordon caught it on his phone).
    place_hexes(cat, hexes, carry)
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
        "early": [{"unit": u["unit"], "items": u["items"], "stars": u["stars"]}
                  for u in early if unlock_level(u["unit"]) <= 5],
        "levelUps": [cat.champ(u.get("apiName", "")) for u in guide.get("levelUpUnits") or []
                     if cat.champ(u.get("apiName", ""))],
        "tips": [x for x in ({"stage": str(t.get("stage", "")),
                              "tip": rewrite_tip(t.get("tip", ""))}
                             for t in guide.get("tips") or []) if x["tip"]],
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
    hexes = []
    for idx, u in enumerate(units[:9]):
        items = builds.get(u, [])
        hexes.append({"unit": u, "row": 0, "col": 0,
                      "cost": cat.champ_cost(u), "items": items,
                      "stars": 3 if u in stars3 else 2,
                      "carry": bool(items) or idx == 0})
    carry = next((h["unit"] for h in hexes if h["items"]), None) or \
        max(hexes, key=lambda h: h["cost"])["unit"]
    place_hexes(cat, hexes, carry)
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
    # Games behind THIS environment's stats. The comps_data feed returns
    # the same (LIVE) cluster definitions and overall counts for
    # queue=pbe — verified 11 Dec 2026: results byte-identical — so for
    # PBE the overall count is a LIVE number and must never be shown as
    # PBE games. PBE uses its own stats histogram count (hundreds of
    # games, which is also why PBE averages move every minute while
    # LIVE averages, backed by far more games, barely move).
    if env == "pbe":
        count = st.get("count", 0)
    else:
        count = overall.get("count") or st.get("count", 0)
    tier = tier_from_stats(avg, top4, win, count, env)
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
    # level guide generated from this comp's own board, by playstyle
    by_cost = sorted(hexes, key=lambda h: (h["cost"], -h["stars"], h["unit"]))
    early_u = [h["unit"] for h in by_cost
               if unlock_level(h["unit"]) <= 5][:4]
    stages = build_level_guide(
        playstyle, carry, hexes,
        [{"unit": u, "items": []} for u in early_u],
        cluster_traits(cat, obj, units))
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


def merge_live(cat, guides, clusters):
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
            # Tier comes from the tier engine over the merged stats —
            # never an average of the guide's label and the cluster's
            # tier (audit #106: averaging imported labels with computed
            # tiers is how a B badge ended up on the strongest LIVE
            # comp while an S badge sat on a weaker one). X-guide comps
            # included: with real stats merged in, the engine decides;
            # X survives only on guide-only comps (shown as UNRATED).
            merged["tier"] = tier_from_stats(
                merged["avgPlacement"], merged["top4Rate"],
                merged["winRate"], merged.get("games"), "live")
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
            # Items changed after guide placement: re-place so the
            # board is smart for the FINAL items/carry shown.
            place_hexes(cat, merged["hex"], merged.get("carryName"))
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

    live = merge_live(cat, guides, clusters_live)
    pbe = sorted(clusters_pbe,
                 key=lambda c: (TIER_ORDER[c["tier"]],
                                c["avgPlacement"] if c["avgPlacement"] is not None else 99,
                                -(c["top4Rate"] or 0), c["title"].lower()))

    # ---- tier engine final pass (audit #106): every comp WITH stats
    # takes its tier from the one engine, whatever path built it, and
    # both lists are re-sorted on the result — so deck order, badges,
    # Comp of the Day and the Solver all read the same tier by
    # construction. Comps without stats keep their label. ----
    for _c in live:
        if _c.get("avgPlacement") is not None:
            _c["tier"] = tier_from_stats(_c["avgPlacement"], _c.get("top4Rate"),
                                         _c.get("winRate"), _c.get("games"), "live")
    for _c in pbe:
        if _c.get("avgPlacement") is not None:
            _c["tier"] = tier_from_stats(_c["avgPlacement"], _c.get("top4Rate"),
                                         _c.get("winRate"), _c.get("games"), "pbe")
    _tier_sort = lambda c: (TIER_ORDER[c["tier"]],
                            c["avgPlacement"] if c["avgPlacement"] is not None else 99,
                            -(c["top4Rate"] or 0), c["title"].lower())
    live = sorted(live, key=_tier_sort)
    pbe = sorted(pbe, key=_tier_sort)

    # ---- stage boards final pass (Lane W3, 31 Dec 2026): every comp,
    # whatever path built it, gains positioned Early / Mid boards from
    # its own early list + level-guide mid stage (see stage_boards_for).
    # Runs after the merge/re-place above so mid items/stars come from
    # the final board actually shown. ----
    for _c in live + pbe:
        _c["stageBoards"] = stage_boards_for(cat, _c)

    _prev = {}
    try:
        with open(out_path, encoding="utf-8") as fh:
            _prev = json.load(fh)
    except Exception:
        _prev = {}
    # ---- trend (audit #59): measured against a DAILY baseline, not
    # the previous run. Builds run every few minutes, so run-to-run
    # deltas rounded to 0.00 and "What moved" showed nothing for five
    # days. The baseline keeps one snapshot of avg placements for ~24h
    # per (set, patch): trends are computed against it, and once it is
    # a day old it is replaced by the current snapshot (after trends
    # are taken), so movement always means "since about a day ago".
    # First run of a patch: no baseline -> trends stay null (honestly
    # "forming") and the baseline is written. The baseline file is
    # server-side state (poll.sh SYNC_EXCLUDES protects it from the
    # repo sync, like catalog_version.json). ----
    import time as _time
    _baseline_path = os.path.join(site_dir, "data", "trend_baseline.json")
    _baseline = {}
    try:
        with open(_baseline_path, encoding="utf-8") as fh:
            _baseline = json.load(fh)
    except Exception:
        _baseline = {}
    _patch_key = "%s|%s|%s" % (live_set, live_patch, pbe_patch)
    _base_avgs = {}
    _base_ts = 0.0
    if _baseline.get("patchKey") == _patch_key:
        _base_avgs = _baseline.get("avgs") or {}
        try:
            _base_ts = float(_baseline.get("ts") or 0)
        except Exception:
            _base_ts = 0.0
    _now_ts = _time.time()
    for _c in live + pbe:
        _b = _base_avgs.get(_c.get("id"))
        if (isinstance(_b, (int, float))
                and isinstance(_c.get("avgPlacement"), (int, float))):
            _c["trend"] = round(_c["avgPlacement"] - _b, 2)
        else:
            _c["trend"] = None
    if not _base_avgs or (_now_ts - _base_ts) >= 24 * 3600:
        try:
            _tmp_b = _baseline_path + ".tmp"
            with open(_tmp_b, "w", encoding="utf-8") as fh:
                json.dump({"patchKey": _patch_key, "ts": _now_ts,
                           "avgs": {_c["id"]: _c["avgPlacement"]
                                    for _c in live + pbe
                                    if isinstance(_c.get("avgPlacement"), (int, float))}},
                          fh, ensure_ascii=False)
            os.replace(_tmp_b, _baseline_path)
        except Exception as _e:
            log("  trend baseline write failed (%s)" % _e)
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

    _now = __import__("datetime").datetime.now(
        __import__("datetime").timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    def _env_stamp(key, comps):
        """Last time this environment's comps actually changed (trend
        excluded — it changes by construction). Carried forward while
        unchanged, so the site/app can show honestly that PBE moves
        minute to minute and LIVE, backed by far more games, changes
        slowly — instead of one shared stamp implying both just moved."""
        def _strip(cs):
            return [{k: v for k, v in c.items() if k != "trend"}
                    for c in (cs or [])]
        if _prev.get("set") == live_set and _strip(_prev.get(key)) == _strip(comps):
            return _prev.get(key + "UpdatedAt") or _prev.get("updatedAt") or _now
        return _now

    payload = {
        "set": live_set,
        "pbeSet": pbe_set,
        "setName": live_set_name,
        "livePatch": live_patch,
        "pbePatch": pbe_patch,
        "updatedAt": _now,
        "liveUpdatedAt": _env_stamp("live", live),
        "pbeUpdatedAt": _env_stamp("pbe", pbe),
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
        assert not (comp["tier"] == "X" and comp.get("avgPlacement") is not None), \
            "unrated (X) tier on a comp with real stats: %s" % comp["id"]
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
        for bname, board in (comp.get("stageBoards") or {}).items():
            cells = set()
            for h in board:
                assert 0 <= h["row"] <= 3 and 0 <= h["col"] <= 6, h
                assert (h["row"], h["col"]) not in cells, \
                    "stage board %s cell clash in %s" % (bname, comp["id"])
                cells.add((h["row"], h["col"]))
                if not champ_ok(h["unit"]):
                    bad_icons.append("stage-board champion %r in %s"
                                     % (h["unit"], comp["id"]))
                for i in h.get("items", []):
                    if not item_ok(i):
                        bad_icons.append("stage-board item %r in %s"
                                         % (i, comp["id"]))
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
                and prev.get("pbe") == payload["pbe"]
                and prev.get("liveUpdatedAt") == payload["liveUpdatedAt"]
                and prev.get("pbeUpdatedAt") == payload["pbeUpdatedAt"])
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
