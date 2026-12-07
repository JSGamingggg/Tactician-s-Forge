#!/usr/bin/env python3
"""Tactician's Forge — localize externally-hosted icons.

Downloads every icon URL in the data JSON's icon dicts
(championIcons, traitIcons, itemIcons, augmentIcons) into a local
assets/ folder and rewrites those URLs in the JSON to same-origin
relative paths (assets/<category>/<file>).

Why: the data file pointed at 3 different CDNs (sunderarmor.com,
ddragon.leagueoflegends.com, raw.communitydragon.org), so every page
load made hundreds of separate cross-origin requests, each with its
own DNS + TLS handshake. Same-origin images ride the existing
connection and cache properly.

Idempotent: images already present and valid are kept, only missing
or invalid ones are downloaded. Safe to run on every build.

Usage:
    localize_images.py <data.json> [assets_dir] [--check-only]
    <data.json>   data file to rewrite in place
    [assets_dir]  folder to store images in (default: assets/ next to the json)
    --check-only  verify every icon URL already resolves to a valid local
                  file; download nothing; exit non-zero on any gap

Exit codes: 0 = all icons local + valid; 1 = a download or validation failed.
"""
import hashlib
import json
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor, as_completed

ICON_DICTS = {
    "championIcons": "champions",
    "traitIcons": "traits",
    "itemIcons": "items",
    "augmentIcons": "augments",
}

# Upstream icon URLs that 404, mapped to a working sibling icon.
# "Swiftstrike" is a stale name for the "Swiftstriker" trait in the data
# (both traits exist in championTraits); sunderarmor has no swiftstrike.png,
# so both traits share the Swiftstriker icon instead of a broken image.
FALLBACK_URLS = {
    "https://sunderarmor.com/icons/swiftstrike.png":
        "https://sunderarmor.com/icons/swiftstriker.png",
}

MAGIC = (
    (b"\x89PNG\r\n\x1a\n", "png"),
    (b"\xff\xd8\xff", "jpg"),
    (b"GIF87a", "gif"),
    (b"GIF89a", "gif"),
    (b"RIFF", "webp"),  # + "WEBP" at offset 8, checked below
)


def _tier_suffix(tier):
    return {"Silver": "I", "Gold": "II", "Prismatic": "III"}.get(tier)


def _probe_url(url):
    """True when Data Dragon actually serves this URL (it 403s on missing
       files, so -f failing means "doesn't exist", not a network error)."""
    try:
        r = subprocess.run(
            ["curl", "-fsSL", "--max-time", "10", "-o", os.devnull, url],
            capture_output=True, timeout=20,
        )
        return r.returncode == 0
    except Exception:
        return False


def fix_augment_tier_icons(data):
    """Data Dragon filenames carry the tier suffix (_I/_II/_III), but the
       catalog maps a few augments to the wrong tier's art — e.g. Prismatic
       "Deadlier Caps" -> DeadlierCaps_II.png, gold art. Where the correct
       tier's file exists upstream, point the icon at it (Bonus Gift is the
       only one of the 9 mismatches with a corrected file; the other 8 have
       no tier variant on Data Dragon, so they keep Riot's single-version
       art and the tier frame drawn in CSS carries the tier instead)."""
    augments = data.get("augments") or []
    icons = data.get("augmentIcons") or {}
    fixed = 0
    for a in augments:
        tier, name = a.get("tier"), a.get("name")
        want = _tier_suffix(tier)
        url = icons.get(name)
        if not want or not isinstance(url, str) or not url.startswith("http"):
            continue
        m = re.search(r"(III|II|I|3|2|1)(\.png)$", url)
        if not m:
            continue
        have = {"1": "I", "2": "II", "3": "III"}.get(m.group(1), m.group(1))
        if have == want:
            continue
        fixed_url = url[:m.start(1)] + want + m.group(2)
        if _probe_url(fixed_url):
            icons[name] = fixed_url
            fixed += 1
    if fixed:
        print("augment tier icons fixed: %d" % fixed)
    return fixed


def sniff(data):
    """Return the image type from magic bytes, or None if not an image."""
    if not data or len(data) < 16:
        return None
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    for magic, kind in MAGIC:
        if kind == "webp":
            continue
        if data.startswith(magic):
            return kind
    return None


def safe_name(url, taken):
    """Deterministic local filename for a URL within one category."""
    base = url.split("?", 1)[0].rstrip("/").rsplit("/", 1)[-1]
    base = re.sub(r"[^A-Za-z0-9._-]+", "_", base) or "icon"
    if "." not in base:
        base += ".png"
    name = base
    if name in taken:
        stem, _, ext = name.rpartition(".")
        digest = hashlib.md5(url.encode("utf-8")).hexdigest()[:8]
        name = "%s-%s.%s" % (stem, digest, ext)
    taken.add(name)
    return name


def download(url, dest):
    """Fetch one URL with curl into dest. Returns True on success."""
    tmp = dest + ".tmp"
    try:
        r = subprocess.run(
            ["curl", "-fsSL", "--retry", "2", "--max-time", "30",
             "-A", "Tacticians-Forge-site-build/1.0", "-o", tmp, url],
            capture_output=True, timeout=60,
        )
        if r.returncode != 0:
            return False
        with open(tmp, "rb") as fh:
            data = fh.read()
        if sniff(data) is None:
            return False
        os.replace(tmp, dest)
        return True
    except Exception:
        return False
    finally:
        if os.path.exists(tmp):
            try:
                os.remove(tmp)
            except OSError:
                pass


def valid_image(path):
    try:
        with open(path, "rb") as fh:
            return sniff(fh.read(32)) is not None and os.path.getsize(path) > 100
    except OSError:
        return False


def main(argv):
    if len(argv) < 2:
        print("usage: localize_images.py <data.json> [assets_dir] [--check-only]",
              file=sys.stderr)
        return 2
    json_path = argv[1]
    assets_dir = argv[2] if len(argv) > 2 and not argv[2].startswith("--") else \
        os.path.join(os.path.dirname(os.path.abspath(json_path)), "assets")
    check_only = "--check-only" in argv

    with open(json_path, encoding="utf-8") as fh:
        data = json.load(fh)

    # Correct any augment icon URL whose tier suffix is wrong for the
    # augment's tier (see fix_augment_tier_icons) before downloading.
    fix_augment_tier_icons(data)

    # Collect every icon URL, in sorted order so filenames are deterministic.
    jobs = []  # (dict_name, key, url)
    for dict_name, category in ICON_DICTS.items():
        for key in sorted((data.get(dict_name) or {}).keys()):
            url = data[dict_name][key]
            if isinstance(url, str) and url.startswith("http"):
                url = FALLBACK_URLS.get(url, url)
                jobs.append((dict_name, key, url, category))

    # Map each unique URL to one local file (dedupes shared URLs).
    url_to_file = {}
    taken = {cat: set() for cat in set(ICON_DICTS.values())}
    for _, _, url, category in jobs:
        if url not in url_to_file:
            url_to_file[url] = "assets/%s/%s" % (
                category, safe_name(url, taken[category]))

    # Ensure every file exists and is a valid image.
    downloaded, kept, failed = 0, 0, []
    todo = []
    for url, rel in sorted(url_to_file.items()):
        # rel is assets/<category>/<file>; assets_dir is the on-disk folder.
        dest = os.path.join(assets_dir, rel.split("/", 1)[1])
        if valid_image(dest):
            kept += 1
        else:
            todo.append((url, dest))

    if todo and not check_only:
        for category in set(ICON_DICTS.values()):
            os.makedirs(os.path.join(assets_dir, category), exist_ok=True)
        with ThreadPoolExecutor(max_workers=8) as pool:
            futs = {pool.submit(download, url, dest): (url, dest)
                    for url, dest in todo}
            for fut in as_completed(futs):
                url, dest = futs[fut]
                if fut.result():
                    downloaded += 1
                else:
                    failed.append(url)
    elif todo:
        failed = [url for url, _ in todo]

    if failed:
        print("FAILED %d image(s):" % len(failed))
        for url in failed[:20]:
            print("  " + url)
        return 1

    # Rewrite the JSON in place (only the icon dicts; everything else untouched).
    for dict_name, key, url, _ in jobs:
        data[dict_name][key] = url_to_file[url]
    with open(json_path, "w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, separators=(",", ":"))

    # Verify every local assets/... reference in the (rewritten) JSON
    # actually exists on disk as a valid image — this also covers data
    # that was already localized on a previous run.
    local_refs = set()
    for dict_name in ICON_DICTS:
        for v in (data.get(dict_name) or {}).values():
            if isinstance(v, str) and v.startswith("assets/"):
                local_refs.add(v)
    missing = [r for r in sorted(local_refs)
               if not valid_image(os.path.join(assets_dir,
                                              r.split("/", 1)[1]))]
    if missing:
        print("MISSING %d local image(s):" % len(missing))
        for r in missing[:20]:
            print("  " + r)
        return 1

    total_bytes = 0
    for rel in url_to_file.values():
        total_bytes += os.path.getsize(os.path.join(assets_dir,
                                                   rel.split("/", 1)[1]))
    print("icons: %d unique urls, %d kept, %d downloaded, %d failed, "
          "%.1f MB in %s" % (len(url_to_file), kept, downloaded, len(failed),
                             total_bytes / 1048576.0, assets_dir))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
