#!/bin/bash
# Tactician's Forge — site build.
# Builds the static site into a staging directory, validates it, then swaps it
# into the live Caddy directory ATOMICALLY. If any validation fails, the live
# site is left untouched and the build exits non-zero.
#
# Layout on the VPS:
#   /root/tft-website/   this script + site source (index.html, style.css,
#                         app.js, build.sh, poll.sh, localize_images.py)
#                         and the image cache assets/
#   /root/tft-repo/      git clone of https://github.com/JSGamingggg/Tactician-s-Forge
#   /root/tft/           live site, served by Caddy at the root of
#                         js-tft.co.uk and at https://77-216-194-130.nip.io/tft/
#   /root/tft.new/       staging dir (removed after a successful swap)
#   /root/tft.old/       previous live version (kept for one-step rollback)
#
# Data: only the CURRENT set's catalog is copied from the repo (old sets are
# dropped when a new set releases, like the APK does). Right now that is
# set19_pbe_catalog_preload.json — the filename still says "pbe" (repo asset
# name) but the content is the live Set 19 data.
#
# Images: the repo data points its icons at 3 CDNs (sunderarmor.com,
# ddragon.leagueoflegends.com, raw.communitydragon.org). localize_images.py
# downloads every icon into assets/ (the cache in $SRC_DIR, kept between
# builds so only NEW icons are fetched) and rewrites the staged data JSON to
# same-origin assets/... paths. The live site therefore loads no images from
# any other site — same connection, HTTP/2 multiplexing, long cache headers.
# The assets/ cache is NOT in the git repo (binary files can't go through the
# snapshot push); a fresh checkout re-downloads the icons on first build.
#
# Usage:  build.sh [REPO_DIR] [LIVE_DIR]
# Defaults: REPO_DIR=/root/tft-repo  LIVE_DIR=/root/tft
# Env: SRC_DIR (site source, default: dir this script lives in)
#      LOG (default: $SRC_DIR/update.log)
set -euo pipefail

SRC_DIR="${SRC_DIR:-$(cd "$(dirname "$0")" && pwd)}"
REPO_DIR="${1:-/root/tft-repo}"
LIVE_DIR="${2:-/root/tft}"
STAGE="${LIVE_DIR}.new"
OLD="${LIVE_DIR}.old"
LOG="${LOG:-$SRC_DIR/update.log}"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [build] $*" | tee -a "$LOG"; }
fail() { log "FAIL: $*"; exit 1; }

log "starting (repo=$REPO_DIR live=$LIVE_DIR)"
for f in index.html patch.html api.html style.css app.js localize_images.py fetch_catalog.py fetch_comps.py fetch_patch_notes.py publish_catalog_ping.py validate_icons.py check_website.py generate_seo_pages.py robots.txt llms.txt sitemap.xml icon-192.png icon-512.png apple-touch-icon.png favicon.ico manifest.webmanifest sw.js logo.svg data/set19_guides.json data/set19_trait_details.json; do
  [ -s "$SRC_DIR/$f" ] || fail "site source missing/empty: $SRC_DIR/$f"
done
# Browse banners: regenerate the Items/Augments icon strips from the
# current icons so the strip sits inside the card bounds (best-effort —
# a missing PIL on the build host keeps the previous banners and only
# logs; the card CSS also contains the strip, so the live banners are
# correct either way).
if python3 "$SRC_DIR/make_browse_banners.py" >>"$LOG" 2>&1; then
  log "browse banners regenerated"
else
  log "banner regen skipped (keeping existing banners)"
fi
# Homepage + Browse art (self-hosted, binary, NOT in git — synced with the
# site source). The Browse banners are built by make_browse_banners.py.
for f in assets/home/Ahri_0.jpg assets/home/Yone_0.jpg assets/home/Jinx_0.jpg assets/home/browse-items.jpg assets/home/browse-augments.jpg assets/home/browse-guides.jpg; do
  [ -s "$SRC_DIR/$f" ] || fail "homepage/browse art missing/empty: $SRC_DIR/$f"
done

rm -rf "$STAGE"
mkdir -p "$STAGE/data"

cp "$SRC_DIR/index.html" "$SRC_DIR/patch.html" "$SRC_DIR/api.html" "$SRC_DIR/style.css" "$SRC_DIR/app.js" \
   "$SRC_DIR/manifest.webmanifest" "$SRC_DIR/sw.js" "$SRC_DIR/robots.txt" "$SRC_DIR/llms.txt" "$SRC_DIR/sitemap.xml" \
   "$SRC_DIR/icon-192.png" "$SRC_DIR/icon-512.png" "$SRC_DIR/apple-touch-icon.png" "$SRC_DIR/favicon.ico" "$SRC_DIR/logo.svg" "$STAGE/"
cp "$SRC_DIR/data/set19_guides.json" "$STAGE/data/"
cp "$SRC_DIR/data/set19_trait_details.json" "$STAGE/data/"

FAILED_FETCHES=""
# --- catalog auto-upgrade / same-set text refresh ---
if python3 "$SRC_DIR/fetch_catalog.py" "$SRC_DIR" >>"$LOG" 2>&1; then
  log "catalog set check OK"
else
  log "ALARM: catalog fetch failed — keeping current catalog (stale)"
  FAILED_FETCHES="$FAILED_FETCHES catalog"
fi

# --- patch notes: fetch Riot's official notes first so fetch_comps.py can
#     stamp the current live/PBE patch versions into set19_comps.json ---
if python3 "$SRC_DIR/fetch_patch_notes.py" "$SRC_DIR" >>"$LOG" 2>&1; then
  log "patch notes fetch OK"
else
  log "ALARM: patch notes fetch failed — keeping committed patch_notes.json (stale)"
  FAILED_FETCHES="$FAILED_FETCHES patch-notes"
fi
if [ -s "$SRC_DIR/data/patch_notes.json" ]; then
  cp "$SRC_DIR/data/patch_notes.json" "$STAGE/data/"
  log "patch notes staged"
else
  log "no patch_notes.json — Patches page falls back to Riot links"
fi

# --- comps: re-fetch live data, fall back to the committed copy ---
# fetch_comps.py pulls curated guides + live/PBE stat clusters and
# merges them the way the app does. If the fetch fails (APIs down), the
# build keeps the last committed set19_comps.json instead of breaking.
if python3 "$SRC_DIR/fetch_comps.py" "$SRC_DIR" >>"$LOG" 2>&1; then
  log "comps re-fetched OK"
else
  log "ALARM: comps fetch failed — keeping committed set19_comps.json (stale)"
  FAILED_FETCHES="$FAILED_FETCHES comps"
fi
if [ -s "$SRC_DIR/data/set19_comps.json" ]; then
  cp "$SRC_DIR/data/set19_comps.json" "$STAGE/data/"
  log "comps data staged"
else
  fail "no comps json in local copy (fetch failed and no committed copy)"
fi

# --- team planner code table: fetch_comps.py writes it next to the comps
#     (fresh lookup, or the committed fallback). The team builder's code
#     import/export reads it; check_website.py fails the build if it is
#     missing or a catalog champion has no code. ---
# --- Forge editorial augment tier list: static editorial data (judgement,
#     not stats). check_website.py validates it against the catalog. ---
if [ -s "$SRC_DIR/data/augment_tiers.json" ]; then
  cp "$SRC_DIR/data/augment_tiers.json" "$STAGE/data/"
  log "augment tiers staged"
else
  fail "no augment_tiers.json (Forge editorial augment tier list needs it)"
fi
if [ -s "$SRC_DIR/data/item_best_use.json" ]; then
  cp "$SRC_DIR/data/item_best_use.json" "$STAGE/data/"
  log "item best-use guide staged"
else
  fail "no item_best_use.json (Forge editorial item guide needs it)"
fi
if [ -s "$SRC_DIR/data/comp_explainers.json" ]; then
  cp "$SRC_DIR/data/comp_explainers.json" "$STAGE/data/"
  log "comp explainers staged"
else
  fail "no comp_explainers.json (Forge editorial comp explainer panels need it)"
fi
if [ -s "$SRC_DIR/data/comp_difficulty.json" ]; then
  cp "$SRC_DIR/data/comp_difficulty.json" "$STAGE/data/"
  log "comp difficulty labels staged"
else
  fail "no comp_difficulty.json (Forge editorial comp difficulty labels need it)"
fi
if [ -s "$SRC_DIR/data/teamplanner_codes.json" ]; then
  cp "$SRC_DIR/data/teamplanner_codes.json" "$STAGE/data/"
  log "team planner codes staged"
else
  fail "no teamplanner_codes.json (builder code import/export needs it)"
fi

# --- trend history (22 Dec 2026): per-env trend snapshots written by
#     the refresh pipeline next to the comps. Optional — the Tonight
#     movers strip reads trend fields inside the comps file itself;
#     this file serves future trend surfaces, so a missing copy must
#     never fail the build. ---
if [ -s "$SRC_DIR/data/set19_trend_history.json" ]; then
  cp "$SRC_DIR/data/set19_trend_history.json" "$STAGE/data/"
  log "trend history staged"
else
  log "no set19_trend_history.json — trend history surfaces stay empty"
fi

# --- catalog version (see publish_catalog_ping.py). Hash the served
#     data files; if anything changed, bump the version in
#     data/catalog_version.json BEFORE staging, so the staged copy is
#     the new version. Runs after the comps + patch-notes fetches
#     above, so the version covers exactly what this build deploys.
#     Open pages poll this file every 60s and apply new data live;
#     there is no external push any more (accounts removed
#     7 Dec 2026). ---
if python3 "$SRC_DIR/publish_catalog_ping.py" "$SRC_DIR" --write-only >>"$LOG" 2>&1; then
  log "catalog version updated"
else
  log "WARNING: catalog version write failed — live sync falls back to data timestamps"
fi
if [ -s "$SRC_DIR/data/catalog_version.json" ]; then
  cp "$SRC_DIR/data/catalog_version.json" "$STAGE/data/"
  log "catalog version staged"
else
  log "no catalog_version.json — live sync starts on the next build"
fi

# --- staleness status: served so the site can banner stale data instead
#     of presenting a fallback copy as current. ---
python3 - "$STAGE/data/refresh_status.json" "$FAILED_FETCHES" <<'PYEOF'
import json, sys
from datetime import datetime, timezone
failed = sys.argv[2].split()
with open(sys.argv[1], "w", encoding="utf-8") as fh:
    json.dump({"stale": bool(failed), "failed": failed,
               "checkedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")}, fh)
print("refresh status: stale=%s failed=%s" % (bool(failed), failed))
PYEOF

# --- data: pick whichever of repo assets or auto-upgraded local catalog has
#     the higher TFT set (so an auto-fetched Set 20+ catalog is never
#     overwritten by an older Set 19 repo asset) ---
REPO_JSON="$REPO_DIR/app/src/main/assets/set19_pbe_catalog_preload.json"
LOCAL_JSON="$SRC_DIR/data/set19_pbe_catalog_preload.json"
CHOSEN_CATALOG="$(python3 - "$REPO_JSON" "$LOCAL_JSON" <<'PYEOF'
import json, os, re, sys
def set_num(p):
    if not os.path.isfile(p) or os.path.getsize(p) == 0:
        return -1
    try:
        with open(p, encoding="utf-8") as fh:
            d = json.load(fh)
        raw = d.get("setNumber") or d.get("set")
        if isinstance(raw, int):
            return raw
        m = re.search(r"Set\s*(\d+)", str(d.get("setName") or ""), re.I)
        return int(m.group(1)) if m else 19
    except Exception:
        return -1
r, l = sys.argv[1], sys.argv[2]
rs, ls = set_num(r), set_num(l)
def updated(p):
    try:
        with open(p, encoding="utf-8") as fh:
            return str(json.load(fh).get("updatedAt") or "")
    except Exception:
        return ""
if ls > rs and ls >= 19:
    print(l)
elif ls == rs and ls >= 19 and updated(l) > updated(r):
    print(l)  # same-set text refresh is newer than the repo asset
elif rs >= 19:
    print(r)
elif ls >= 19:
    print(l)
PYEOF
)"
if [ -n "$CHOSEN_CATALOG" ] && [ -s "$CHOSEN_CATALOG" ]; then
  cp "$CHOSEN_CATALOG" "$STAGE/data/set19_pbe_catalog_preload.json"
  log "catalog staged from $CHOSEN_CATALOG"
else
  fail "no data json in repo assets or local copy"
fi

# --- scrub: the catalog carries a sourceUrl naming a third-party site,
#     which the site never renders — drop it from the staged copy so the
#     served data never names it (whichever copy the data came from) ---
python3 - "$STAGE/data/set19_pbe_catalog_preload.json" <<'PYEOF'
import json, sys
p = sys.argv[1]
with open(p, encoding="utf-8") as fh:
    d = json.load(fh)
d.pop("sourceUrl", None)
# Drop "Builds into"/"Built from" refs that are not items in this set
# (stale refs from older sets, e.g. Guardbreaker/Redemption on Giant's
# Belt, Runaan's Hurricane on Negatron Cloak/Recurve Bow) so pop-ups never
# show an item that doesn't exist in the current set.
_names = {i.get("name") for i in d.get("items", [])}
_dropped = 0
for _it in d.get("items", []):
    for _k in ("into", "combine"):
        _v = _it.get(_k)
        if isinstance(_v, list):
            _kept = [n for n in _v if n in _names]
            _dropped += len(_v) - len(_kept)
            _it[_k] = _kept
with open(p, "w", encoding="utf-8") as fh:
    json.dump(d, fh, ensure_ascii=False)
print("catalog scrubbed (sourceUrl removed, %d stale item refs dropped)" % _dropped)
PYEOF

# --- validation (any failure aborts before the live dir is touched) ---
if python3 - "$STAGE" <<'PYEOF'
import json, sys, os, hashlib
stage = sys.argv[1]
p = os.path.join(stage, "data", "set19_pbe_catalog_preload.json")
with open(p, encoding="utf-8") as fh:
    d19 = json.load(fh)
assert d19, "set19 parsed to an empty value"
assert len(d19.get("championDetails", {})) >= 50, "set19 champions suspiciously few"
assert len(d19.get("items", [])) >= 50, "set19 items suspiciously few"
assert len(d19.get("augments", [])) >= 50, "set19 augments suspiciously few"
assert "sourceUrl" not in d19, "sourceUrl still in staged catalog"
_item_names = {i.get("name") for i in d19.get("items", [])}
assert all(n in _item_names for it in d19.get("items", [])
           for n in (it.get("into", []) + it.get("combine", []))), \
    "stale item ref in staged catalog (into/combine outside Set 19)"
print("data OK: %d champions, %d items, %d augments" % (
    len(d19["championDetails"]), len(d19["items"]), len(d19["augments"])))
c = os.path.join(stage, "data", "set19_comps.json")
with open(c, encoding="utf-8") as fh:
    comps = json.load(fh)
assert isinstance(comps.get("set"), int) and comps["set"] >= 19, "comps set < 19: %r" % (comps.get("set"),)
assert len(comps.get("live", [])) >= 10, "too few LIVE comps"
assert len(comps.get("pbe", [])) >= 10, "too few PBE comps"
if comps["set"] == 19:
    assert "lunar" not in json.dumps(comps).lower(), "stale Lunar trait in comps"
for _bad in ("metatft", "tftacademy"):
    assert _bad not in json.dumps(comps).lower(), "third-party site name in comps: %s" % _bad
    assert _bad not in json.dumps(d19).lower(), "third-party site name in catalog: %s" % _bad
for comp in comps["live"] + comps["pbe"]:
    assert comp["tier"] in "SABCX" and len(comp["hex"]) >= 3, comp.get("id")
    for h in comp["hex"]:
        assert 0 <= h["row"] <= 3 and 0 <= h["col"] <= 6, h
print("comps OK: set=%d %d live, %d pbe" % (comps["set"], len(comps["live"]), len(comps["pbe"])))
# Stats must actually carry sample sizes: at least 50 comps with a real
# games count (or 100+ normally), and a gamesTotal that matches the sum.
for _c in comps["live"] + comps["pbe"]:
    if _c.get("statsForming") or not _c.get("games"):
        assert all(_c.get(_k) is None for _k in
                   ("avgPlacement", "top4Rate", "winRate", "pickRate")), \
            "placeholder stats on stats-forming comp %s" % _c.get("id")
_with_games = [c for c in comps["live"] + comps["pbe"] if isinstance(c.get("games"), int) and c["games"] > 0]
# Parameterised for a new patch, when ranked sample sizes reset small:
# require a sane floor, not the mature-patch 50.
assert len(_with_games) >= min(50, max(10, len(comps["live"] + comps["pbe"]) // 4)), \
    "too few comps carry a games count: %d" % len(_with_games)
assert isinstance(comps.get("gamesTotal"), int) and comps["gamesTotal"] == sum(c["games"] for c in _with_games), \
    "gamesTotal does not match the sum of per-comp games"
print("stats OK: %d comps with games, %d games counted" % (len(_with_games), comps["gamesTotal"]))
_vp = os.path.join(stage, "data", "catalog_version.json")
if os.path.exists(_vp):
    with open(_vp, encoding="utf-8") as fh:
        _ver = json.load(fh)
    _ver_ok = (
        _ver.get("liveCount") == len(comps["live"]) and
        _ver.get("pbeCount") == len(comps["pbe"]) and
        _ver.get("gamesTotal") == comps["gamesTotal"])
    with open(c, "rb") as fh:
        _sha = hashlib.sha256(fh.read()).hexdigest()
    _ver_ok = _ver_ok and _ver.get("compsSha256") == _sha
    assert _ver_ok, "catalog_version.json does not match staged comps"
    print("catalog version OK: v%s live=%d pbe=%d" % (
        _ver.get("version"), _ver["liveCount"], _ver["pbeCount"]))
# --- trait tiers: every held Set 19 trait must carry its description and
#     the exact breakpoint sequence shown in its pop-up. This is a hard
#     gate: a missing trait or wrong tier fails the build instead of
#     silently shipping an incomplete trait sheet.
td = os.path.join(stage, "data", "set19_trait_details.json")
with open(td, encoding="utf-8") as fh:
    trait_details = json.load(fh)
if comps.get("set") == 19:
    assert trait_details.get("set") == 19, "trait details set != 19"
    _held_traits = sorted({t for c in d19.get("championDetails", {}).values()
                           for t in c.get("traits", [])})
    _detail_traits = trait_details.get("traits", {})
    assert sorted(_detail_traits) == _held_traits, (
        "trait details do not exactly cover held traits: missing=%s extra=%s" % (
            sorted(set(_held_traits) - set(_detail_traits)),
            sorted(set(_detail_traits) - set(_held_traits))))
    _expected_tiers = {
        "8-Bit": ["1"], "Arcanist": ["2", "4", "6"],
        "Beach Pop": ["3", "5", "7"], "Beat Master": ["1"],
        "Bodyguard": ["2", "4", "6"], "Boy Band": ["1"],
        "Choreographer": ["2", "3", "4", "5"],
        "Classical": ["2", "4", "6"], "Collab": ["3", "5"],
        "Composer": ["1"], "Country": ["1"], "Disco": ["1"],
        "EDM": ["2"], "Emo": ["1"], "Encore": ["2", "4"],
        "Freestyle": ["1"], "Frontman": ["2", "4", "6"], "Goth": ["1"],
        "Gu Feng": ["2", "3", "4"],
        "Heartsteel": ["1", "3", "5", "7", "Prismatic 7"],
        "Hitmaker": ["2", "4"], "Hype Man": ["1"],
        "Hyperpop": ["2", "3", "4", "5"], "Illbeats": ["2", "3", "4"],
        "Indie": ["1"],
        "Ionic Spark": ["3", "5", "7", "Prismatic 10"],
        "Jazz": ["2", "3", "4"], "Juggernaut": ["2", "4", "6"],
        "KDA": ["3★", "5★", "7★", "10★", "13★", "15★", "Prismatic 21★"],
        "Manager": ["2", "3", "4"], "Mariachi": ["1"],
        "Melodic Heart": ["1"], "One Monster Band": ["1"],
        "Pentakill": ["3", "5", "7", "Prismatic 7"],
        "Prodigy": ["2", "3", "4", "5"], "Producer": ["1"],
        "R&B": ["1", "2"], "Record Mogul": ["1"],
        "Renegade": ["2", "3", "4", "5"],
        "Rock": ["3", "4", "5", "7"], "Slayer": ["2", "4", "6"],
        "Swiftstriker": ["2", "3", "4", "5"], "Synthwave": ["1"],
        "Tango": ["1"], "Trickshot": ["2", "3", "4"],
        "True Damage": ["3", "5", "Prismatic 5", "3", "5", "Prismatic 5"],
        "Windblessed": ["1"],
    }
    _exact_tiers = str(trait_details.get("patch") or "").startswith("19.1")
    for _name in _held_traits:
        _detail = _detail_traits[_name]
        _tiers = _detail.get("tiers") or [
            tier for group in _detail.get("groups", [])
            for tier in group.get("tiers", [])]
        _labels = [str(tier.get("label") or tier.get("at")) for tier in _tiers]
        assert _labels and all(_labels), "trait tiers empty for %s" % _name
        if _exact_tiers:
            assert _labels == _expected_tiers[_name], (
                "trait tiers wrong for %s: %s != %s" % (
                    _name, _labels, _expected_tiers[_name]))
        assert all(isinstance(tier.get("at"), int) and tier.get("text")
                   for tier in _tiers), "trait tier missing at/text: %s" % _name
    for _bad in ("metatft", "tftacademy", "mobalytics", "blitz.gg",
                 "lolchess", "tactics.tools", "op.gg", "communitydragon"):
        assert _bad not in json.dumps(trait_details).lower(), (
            "third-party site name in trait details: %s" % _bad)
    _collab_groups = _detail_traits["Collab"].get("combinations") or []
    if str(trait_details.get("patch") or "").startswith("19.1"):
        assert len(_collab_groups) == 40, "Collab groups != 40"
    else:
        assert len(_collab_groups) >= 1, "Collab groups missing"
    assert all(5 <= len(_group) <= 6 for _group in _collab_groups), (
        "Collab group size outside 5-6")
    def _norm_champ(_n):
        return "".join(ch for ch in _n.lower().replace("& willump", "")
                       if ch.isalnum())
    _catalog_names = {_norm_champ(_n) for _n in d19.get("championDetails", {})}
    assert all(_norm_champ(_n) in _catalog_names
               for _group in _collab_groups for _n in _group), (
        "Collab group champion not in catalog")
    print("trait tiers OK: %d traits, %d Collab groups" % (
        len(_held_traits), len(_collab_groups)))
# --- guides: unlocks / quests / shop odds / patch diffs -----------------
g = os.path.join(stage, "data", "set19_guides.json")
with open(g, encoding="utf-8") as fh:
    guides = json.load(fh)
for _gk in ("beginner", "positioning"):
    assert guides.get(_gk, {}).get("sections"), "guides %s missing sections" % _gk
    assert len(guides[_gk]["sections"]) >= 4, "guides %s too short" % _gk
    assert guides[_gk].get("intro"), "guides %s missing intro" % _gk
assert len(guides.get("shopOdds", {}).get("levels", [])) >= 10, "guides shop odds incomplete"
if guides.get("set") == comps.get("set"):
    # Unlock count is data-driven (32 in 19.1; a balance patch may change
    # it) — assert a sane range and catalog resolution, not a fixed number.
    assert 1 <= len(guides.get("unlocks", [])) <= 80, \
        "guides unlocks out of range: %d" % len(guides.get("unlocks", []))
    if str(guides.get("patch") or "").startswith("19.1"):
        assert len(guides.get("unlocks", [])) == 32, "guides unlocks != 32 for 19.1"
    _champ_names = {n.lower().replace("'", "").replace(".", "").replace(" ", "") for n in d19.get("championDetails", {})}
    for _u in guides["unlocks"]:
        _k = _u["name"].lower().replace("'", "").replace(".", "").replace(" ", "")
        assert _k in _champ_names, "unlock name not in catalog: %s" % _u["name"]
        assert _u.get("condition"), "unlock without condition: %s" % _u["name"]
    if str(guides.get("patch") or "").startswith("19.1"):
        assert guides.get("patchDiffs", {}).get("19.1b", {}).get("changes"), "guides patch diffs missing"
    else:
        assert guides.get("patchDiffs"), "guides patch diffs missing"
for _bad in ("metatft", "tftacademy", "mobalytics"):
    assert _bad not in json.dumps(guides).lower(), "third-party site name in guides: %s" % _bad
print("guides OK: set=%s, %d shop-odds levels" % (
    guides.get("set"), len(guides["shopOdds"]["levels"])))
pn = os.path.join(stage, "data", "patch_notes.json")
if os.path.exists(pn):
    with open(pn, encoding="utf-8") as fh:
        notes = json.load(fh)
    assert isinstance(notes.get("patches"), dict) and len(notes["patches"]) >= 1, "patch notes missing patches"
    blob = json.dumps(notes)
    for _bad in ("<script", "<img", "javascript:", "onerror"):
        assert _bad not in blob.lower(), "unsafe content in patch notes: %s" % _bad
    for _bad in ("metatft", "tftacademy", "mobalytics", "blitz.gg", "lolchess", "tactics.tools", "op.gg"):
        assert _bad not in blob.lower(), "third-party site name in patch notes: %s" % _bad
    print("patch notes OK: %s" % ", ".join(
        "%s=%s" % (k, v.get("status")) for k, v in notes["patches"].items()))
else:
    print("patch notes absent (Patches page falls back to Riot links)")
PYEOF
then
  log "data validation OK"
else
  fail "data validation failed"
fi

if command -v node >/dev/null 2>&1; then
  node --check "$STAGE/app.js" || fail "app.js syntax check failed"
  node --check "$STAGE/sw.js" || fail "sw.js syntax check failed"
  node -e "JSON.parse(require('fs').readFileSync(process.argv[1],'utf8'))" "$STAGE/manifest.webmanifest" || fail "manifest.webmanifest is not valid JSON"
  log "js syntax OK"
fi

# --- localize images: download any missing icons into the cache, rewrite
#     the staged data JSON to same-origin assets/... paths, verify all ---
python3 "$SRC_DIR/localize_images.py" \
  "$STAGE/data/set19_pbe_catalog_preload.json" "$SRC_DIR/assets" \
  | tee -a "$LOG" || fail "image localization failed"
cp -r "$SRC_DIR/assets" "$STAGE/assets"
python3 "$SRC_DIR/localize_images.py" \
  "$STAGE/data/set19_pbe_catalog_preload.json" "$STAGE/assets" --check-only \
  | tee -a "$LOG" || fail "localized image check failed"
log "images localized OK"

# --- SEO static pages (15 Dec 2026, website-only exception like patch.html):
#     per-comp / per-champion / per-item pages + sitemap, generated from the
#     staged data so every refresh rebuild regenerates them from fresh comps.
python3 "$SRC_DIR/generate_seo_pages.py" "$STAGE" | tee -a "$LOG" \
  || fail "SEO page generation failed"
log "SEO pages generated"

# --- icon validation: every icon the comps reference must resolve to a
#     local file that exists (same rules as app.js: normalized champion
#     match, emblem -> trait icon, generic placeholder for the rest) ---
python3 "$SRC_DIR/validate_icons.py" "$STAGE" \
  | tee -a "$LOG" || fail "icon validation failed"
log "icon validation OK"

# --- service worker cache version: derived from the built shell+data
#     hash, never hand-bumped. ---
BUILD_HASH="$(cat "$STAGE/index.html" "$STAGE/api.html" "$STAGE/style.css" "$STAGE/app.js" \
  "$STAGE/data/set19_comps.json" "$STAGE/data/set19_pbe_catalog_preload.json" \
  "$STAGE/data/set19_guides.json" "$STAGE/data/patch_notes.json" 2>/dev/null \
  | sha256sum | cut -c1-16)"
[ -n "$BUILD_HASH" ] || fail "could not derive service worker build hash"
sed -i "s/__BUILD_HASH__/$BUILD_HASH/g" "$STAGE/sw.js"
grep -q "tfh-$BUILD_HASH" "$STAGE/sw.js" || fail "service worker hash substitution failed"
log "service worker cache tfh-$BUILD_HASH"

# --- offline website checks on the staged build ---
python3 "$SRC_DIR/check_website.py" "$STAGE" | tee -a "$LOG" \
  || fail "website checks failed"
log "website checks OK"

# --- atomic swap ---
rm -rf "$OLD"
[ -d "$LIVE_DIR" ] && mv "$LIVE_DIR" "$OLD"
mv "$STAGE" "$LIVE_DIR"
log "deployed OK (previous version kept at $OLD)"

# --- sync into the Caddy container: the container has no host /root mount,
#     so the served copy at /srv/tft only changes via docker cp (see README
#     "Hosting (VPS)"). Without this the poller would swap /root/tft and the
#     live site would never change. A failed copy fails the build, so the
#     commit is recorded as failed and the next commit re-syncs. ---
docker cp "$LIVE_DIR/." caddy:/srv/tft/ || fail "docker cp into Caddy container failed"
log "container sync OK (js-tft.co.uk now serves the new version)"

