#!/usr/bin/env python3
"""Tactician's Forge — shared-catalog ping publisher.

The shared source of truth for comps is data/set19_comps.json, produced by
the single pipeline fetch_comps.py. The website and the Android app must
pick up a new version promptly — no hourly wait, no manual refresh.

This script is the *signal* leg of that update path:

  1. --write-only (default part 1): hash the served data files
     (set19_comps.json, patch_notes.json, set19_pbe_catalog_preload.json),
     and if anything changed since the last write, bump the version and
     write data/catalog_version.json. The website polls that file every
     60s as a fallback, and the app fetches it before deciding to
     download the comps file.
  2. --push-only (default part 2): PATCH the same version payload into
     Firestore document sharedCatalog/set19 (project
     gen-lang-client-0508736528, named database
     ai-studio-android-tacticia-aee1379b-6eb2-44fc-ba55-fc27371f70f9) via
     the public REST API, unauthenticated. The website and the app hold a
     live Firestore listener on that document, so a new version reaches
     open clients in seconds.

Security: the Firestore rules for sharedCatalog/set19 allow public READ
and only strictly-validated writes (exact field set, version int in
range and increasing, both SHAs ^[0-9a-f]{64}$, counts in range, exact
compsUrl). The document is only a *signal*: both clients re-fetch the
real data over HTTPS from js-tft.co.uk and verify its SHA-256 before
applying it, so a forged ping can at most trigger one extra re-fetch,
never inject data. Favorites stay owner-only (untouched).

The API key is the public browser key from firebase-config.js (it only
identifies the project); it is read from that file and never printed.

State: the last pushed version is kept in ~/.cache/tft-catalog-ping-state.json
(outside the repo-synced tree, so poll.sh's rsync --delete can't wipe it).
A push is skipped when the version was already pushed — the call is
idempotent, so a failed push self-heals on the next build/refresh run.

Usage:
  publish_catalog_ping.py [site-dir] [--write-only | --push-only | --force]
  Exits 0 on success, 2 if the Firestore push failed (the version file is
  still written, so the 60s fallback pollers still see the new version).
  build.sh treats a push failure as a warning, never a deploy failure.
"""
import hashlib
import json
import os
import re
import sys
import urllib.error
import urllib.request
from datetime import datetime, timezone

FIRESTORE_API = "https://firestore.googleapis.com/v1"
COMPS_URL = "https://js-tft.co.uk/data/set19_comps.json"
DOC_PATH = "sharedCatalog/set19"
STATE_FILE = os.path.expanduser("~/.cache/tft-catalog-ping-state.json")

SHA_RE = re.compile(r"^[0-9a-f]{64}$")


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


def read_firebase_config(site_dir):
    """apiKey / projectId / databaseId from firebase-config.js (never printed)."""
    p = os.path.join(site_dir, "firebase-config.js")
    with open(p, encoding="utf-8") as fh:
        txt = fh.read()
    out = {}
    for key in ("apiKey", "projectId", "databaseId"):
        m = re.search(r"%s\s*:\s*\"([^\"]+)\"" % key, txt)
        if not m:
            raise SystemExit("firebase-config.js has no %s" % key)
        out[key] = m.group(1)
    return out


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
                      ("compsSha256", "liveCount", "pbeCount", "gamesTotal",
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


def load_state():
    try:
        with open(STATE_FILE, encoding="utf-8") as fh:
            return json.load(fh)
    except Exception:
        return {}


def save_state(state):
    try:
        os.makedirs(os.path.dirname(STATE_FILE), exist_ok=True)
        tmp = STATE_FILE + ".tmp"
        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(state, fh)
        os.replace(tmp, STATE_FILE)
    except Exception as e:
        log("WARNING: could not save push state (%s)" % e)


def firestore_fields(payload):
    def s(v):
        return {"stringValue": v}
    def i(v):
        return {"integerValue": str(int(v))}
    return {
        "version": i(payload["version"]),
        "updatedAt": {"timestampValue": payload["updatedAt"]},
        "compsSha256": s(payload["compsSha256"]),
        "liveCount": i(payload["liveCount"]),
        "pbeCount": i(payload["pbeCount"]),
        "gamesTotal": i(payload["gamesTotal"]),
        "patchNotesSha256": s(payload["patchNotesSha256"]),
        "catalogSha256": s(payload["catalogSha256"]),
        "compsUrl": s(payload["compsUrl"]),
    }


def push_to_firestore(site_dir, payload, force=False):
    state = load_state()
    if not force and int(state.get("pushedVersion") or 0) >= int(payload["version"]):
        log("version %d already pushed — skipping" % payload["version"])
        return True
    cfg = read_firebase_config(site_dir)
    url = ("%s/projects/%s/databases/%s/documents/%s?key=%s"
           % (FIRESTORE_API, cfg["projectId"], cfg["databaseId"], DOC_PATH,
              cfg["apiKey"]))
    body = json.dumps({"fields": firestore_fields(payload)}).encode("utf-8")
    req = urllib.request.Request(url, data=body, method="PATCH",
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            resp = json.load(r)
        log("pushed version %d to Firestore %s" % (payload["version"], DOC_PATH))
        state["pushedVersion"] = int(payload["version"])
        state["pushedAt"] = payload["updatedAt"]
        save_state(state)
        return True
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:400]
        log("ERROR: Firestore push failed (HTTP %d): %s" % (e.code, detail))
        if e.code == 403:
            log("  403 = the sharedCatalog rules are not live yet: paste the "
                "sharedCatalog block from firestore.rules into the Firebase "
                "console (Firestore -> Rules) and re-run; until then the "
                "website/app 60s fallback polling still picks up changes.")
        return False
    except Exception as e:
        log("ERROR: Firestore push failed (%s)" % e)
        return False


def main():
    args = sys.argv[1:]
    site_dir = args[0] if args and not args[0].startswith("--") else \
        os.path.dirname(os.path.abspath(__file__))
    flags = set(a for a in args if a.startswith("--"))
    write_only = "--write-only" in flags
    push_only = "--push-only" in flags
    force = "--force" in flags

    if push_only:
        payload = load_version_file(site_dir)
        if not payload or not payload.get("version"):
            log("no catalog_version.json yet — nothing to push")
            return 0
        return 0 if push_to_firestore(site_dir, payload, force=force) else 2

    payload = build_payload(site_dir)
    payload, changed = write_version(site_dir, payload)
    if write_only:
        return 0
    # Push even when the version file didn't change: a previous push may
    # have failed, and the state file says whether this version went out.
    return 0 if push_to_firestore(site_dir, payload, force=force) else 2


if __name__ == "__main__":
    sys.exit(main())
