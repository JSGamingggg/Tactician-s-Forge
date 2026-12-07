#!/usr/bin/env python3
"""Tactician's Forge — catalog version writer.

The shared source of truth for comps is data/set19_comps.json, produced
by the single pipeline fetch_comps.py. Open website pages must pick up
a new version promptly — no hourly wait, no manual refresh.

This script hashes the served data files (set19_comps.json,
patch_notes.json, set19_pbe_catalog_preload.json) and, if anything
changed since the last write, bumps the version and writes
data/catalog_version.json. Open pages poll that file every 60s (plus
on tab-visible) and apply the new data after verifying its SHA-256
against the version file, so a bad signal can at most trigger one
extra re-fetch, never inject data.

Accounts were removed 7 Dec 2026, so there is no external push leg
any more: this script writes the version file and nothing else, and
makes no network calls. The old --push-only flag is accepted as a
no-op so an older refresh script on the server cannot break (or push
anything) before it is updated.

Usage:
  publish_catalog_ping.py [site-dir] [--write-only | --push-only | --force]
  Exits 0 on success.
"""
import hashlib
import json
import os
import sys
from datetime import datetime, timezone

COMPS_URL = "https://js-tft.co.uk/data/set19_comps.json"


def log(*a):
    print("[catalog-ping]", *a)


def catalog_sha256(path):
    """Hash of the catalog's content, canonicalised so the source copy and
    the staged/served copy hash identically: sourceUrl is dropped (build.sh
    scrubs it) and icon locations are reduced to their file name (build.sh
    localises icon URLs to assets/... paths). Without this the version
    file's catalog hash never matched the served catalog."""
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
    if isinstance(data, dict):
        data.pop("sourceUrl", None)

    def norm(v):
        if isinstance(v, dict):
            return {k: norm(x) for k, x in v.items()}
        if isinstance(v, list):
            return [norm(x) for x in v]
        if isinstance(v, str) and (v.startswith(("http://", "https://", "assets/"))):
            return v.rsplit("/", 1)[-1]
        return v

    blob = json.dumps(norm(data), ensure_ascii=False, sort_keys=True,
                      separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(blob).hexdigest()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def build_payload(site_dir):
    comps_path = os.path.join(site_dir, "data", "set19_comps.json")
    notes_path = os.path.join(site_dir, "data", "patch_notes.json")
    catalog_path = os.path.join(site_dir, "data", "set19_pbe_catalog_preload.json")
    for p in (comps_path, notes_path, catalog_path):
        if not os.path.isfile(p):
            raise SystemExit("missing data file: %s" % p)
    with open(comps_path, encoding="utf-8") as fh:
        comps = json.load(fh)
    set_num = comps.get("set")
    if not isinstance(set_num, int) or set_num < 19:
        raise SystemExit("set19_comps.json invalid set: %r" % (set_num,))
    live = comps.get("live") or []
    pbe = comps.get("pbe") or []
    payload = {
        "version": 0,  # filled in by write_version()
        "updatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "compsSha256": sha256_file(comps_path),
        "liveCount": len(live),
        "pbeCount": len(pbe),
        "gamesTotal": int(comps.get("gamesTotal") or 0),
        "livePatch": str(comps.get("livePatch") or ""),
        "pbePatch": str(comps.get("pbePatch") or ""),
        "patchNotesSha256": sha256_file(notes_path),
        "catalogSha256": catalog_sha256(catalog_path),
        "compsUrl": COMPS_URL,
    }
    return payload


def load_version_file(site_dir):
    p = os.path.join(site_dir, "data", "catalog_version.json")
    try:
        with open(p, encoding="utf-8") as fh:
            return json.load(fh)
    except Exception:
        return None


def write_version(site_dir, payload):
    """Bump version only when the data actually changed; return payload."""
    prev = load_version_file(site_dir)
    changed = True
    if prev:
        changed = any(prev.get(k) != payload[k] for k in
                      ("compsSha256", "liveCount", "pbeCount", "gamesTotal", "livePatch", "pbePatch",
                       "patchNotesSha256", "catalogSha256"))
        payload["version"] = int(prev.get("version") or 0) + (1 if changed else 0)
    else:
        payload["version"] = 1
    if not changed:
        log("data unchanged — version stays %d" % payload["version"])
        return payload, False
    tmp = os.path.join(site_dir, "data", "catalog_version.json.tmp")
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    os.replace(tmp, os.path.join(site_dir, "data", "catalog_version.json"))
    log("version %d written (live=%d pbe=%d games=%d)"
        % (payload["version"], payload["liveCount"], payload["pbeCount"],
           payload["gamesTotal"]))
    return payload, True


def main():
    args = sys.argv[1:]
    site_dir = args[0] if args and not args[0].startswith("--") else \
        os.path.dirname(os.path.abspath(__file__))
    flags = set(a for a in args if a.startswith("--"))

    if "--push-only" in flags:
        log("external push removed (accounts removed 7 Dec 2026) — "
            "nothing to push; open pages poll catalog_version.json")
        return 0

    payload = build_payload(site_dir)
    write_version(site_dir, payload)
    return 0


if __name__ == "__main__":
    sys.exit(main())
