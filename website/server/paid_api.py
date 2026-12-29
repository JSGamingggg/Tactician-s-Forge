#!/usr/bin/env python3
"""Tactician's Forge — paid API tier backend (js-tft.co.uk).

Serves the site's own public data files through keyed endpoints under
/api/v1/, for the paid API tier described on api.html and #/support.
The free public endpoints (/data/*.json) are untouched by this service.

Design constraints (the site's standing rules):
  * No accounts. A key is a random token and the whole credential:
    the server stores only its SHA-256 hash, a plan name, a monthly
    request allowance and a usage count. No name, no email address,
    no payment details are stored or logged — payments happen on
    Stripe's own pages and keys are issued by hand with
    server/issue_api_key.py (see server/MONETISATION.md).
  * Keys are never logged and never appear in any response. Log lines
    carry the key's short id only.
  * Stdlib only — no pip dependencies (same as player_api.py).

Endpoints (GET only):
  GET /api/v1/status         no key: {"configured": bool, ...}
  GET /api/v1/version        data/catalog_version.json
  GET /api/v1/comps          data/set19_comps.json
  GET /api/v1/catalog        data/set19_pbe_catalog_preload.json
  GET /api/v1/guides         data/set19_guides.json
  GET /api/v1/traits         data/set19_trait_details.json
  GET /api/v1/planner-codes  data/teamplanner_codes.json
  GET /api/v1/patch-notes    data/patch_notes.json

Auth: header "X-API-Key: tfk_..." or "Authorization: Bearer tfk_...".
Errors are small JSON objects: 401 missing_key / invalid_key, 429
quota_exceeded (with plan, quota, used, month), 404 not_found,
405 method_not_allowed, 503 not_configured (no keys file yet).
Successful responses carry X-API-Plan, X-Quota-Used and
X-Quota-Limit headers (limit omitted on unlimited plans).

Env:
  PAID_API_KEYS_FILE   JSON keys file written by issue_api_key.py.
                       Unset/missing -> keyed endpoints answer 503
                       not_configured and /api/v1/status reports
                       configured:false. Lives OUTSIDE the synced site
                       tree (the poller syncs with --delete).
  PAID_API_DATA_DIR    directory holding the data/*.json files
                       (default /root/tft/data — the live site dir).
  PAID_API_STATE_FILE  monthly usage counts (default
                       /root/tft-paid-api-state.json).
  PAID_API_HOST        bind host (default 0.0.0.0 — Caddy reaches it
                       via host.docker.internal; the port is not
                       published by any container).
  PAID_API_PORT        bind port (default 12778).
"""

import hashlib
import hmac
import json
import os
import threading
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

KEYS_FILE = os.environ.get("PAID_API_KEYS_FILE", "").strip()
STATE_FILE = os.environ.get(
    "PAID_API_STATE_FILE", "/root/tft-paid-api-state.json")
DATA_DIR = os.environ.get("PAID_API_DATA_DIR", "/root/tft/data")
HOST = os.environ.get("PAID_API_HOST", "0.0.0.0")
PORT = int(os.environ.get("PAID_API_PORT", "12778"))

ENDPOINTS = {
    "/api/v1/version": "catalog_version.json",
    "/api/v1/comps": "set19_comps.json",
    "/api/v1/catalog": "set19_pbe_catalog_preload.json",
    "/api/v1/guides": "set19_guides.json",
    "/api/v1/traits": "set19_trait_details.json",
    "/api/v1/planner-codes": "teamplanner_codes.json",
    "/api/v1/patch-notes": "patch_notes.json",
}

_lock = threading.Lock()


def _month(now=None):
    return (now or datetime.now(timezone.utc)).strftime("%Y-%m")


def _load_keys():
    """Return the list of key entries, or None when not configured.
    Re-read on every request (the file is tiny) so issuing or revoking
    a key takes effect without a restart."""
    if not KEYS_FILE or not os.path.isfile(KEYS_FILE):
        return None
    try:
        with open(KEYS_FILE, encoding="utf-8") as fh:
            data = json.load(fh)
        keys = data.get("keys")
        return keys if isinstance(keys, list) else None
    except (OSError, ValueError):
        return None


def _load_state():
    try:
        with open(STATE_FILE, encoding="utf-8") as fh:
            data = json.load(fh)
        return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def _save_state(state):
    tmp = STATE_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(state, fh)
    os.replace(tmp, STATE_FILE)


def _usage(key_id, month):
    with _lock:
        return int((_load_state().get(month) or {}).get(key_id) or 0)


def _record_use(key_id, month):
    with _lock:
        state = _load_state()
        bucket = state.setdefault(month, {})
        bucket[key_id] = int(bucket.get(key_id) or 0) + 1
        _save_state(state)
        return bucket[key_id]


def _find_key(presented):
    """Match a presented key against stored hashes (constant-time)."""
    if not presented:
        return None
    digest = hashlib.sha256(presented.encode("utf-8")).hexdigest()
    for entry in _load_keys() or []:
        if entry.get("revoked"):
            continue
        stored = str(entry.get("sha256") or "")
        if stored and hmac.compare_digest(stored, digest):
            return entry
    return None


class Handler(BaseHTTPRequestHandler):
    server_version = "TFTPaidAPI/1.0"

    def log_message(self, fmt, *args):  # keep journald clean; we log our own lines
        pass

    def _send_json(self, status, obj, extra=None):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        if extra:
            for k, v in extra.items():
                self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _presented_key(self):
        key = self.headers.get("X-API-Key") or ""
        if not key:
            auth = self.headers.get("Authorization") or ""
            if auth.lower().startswith("bearer "):
                key = auth[7:]
        return key.strip()

    def do_GET(self):
        path = urlparse(self.path).path
        if path == "/api/v1/status":
            keys = _load_keys()
            self._send_json(200, {
                "configured": bool(keys),
                "endpoints": sorted(ENDPOINTS),
                "auth": "X-API-Key header or Authorization: Bearer",
            })
            return
        if path not in ENDPOINTS:
            self._send_json(404, {"error": "not_found"})
            return
        if _load_keys() is None:
            self._send_json(503, {"error": "not_configured"})
            return
        presented = self._presented_key()
        if not presented:
            self._send_json(401, {"error": "missing_key"})
            return
        entry = _find_key(presented)
        if entry is None:
            self._send_json(401, {"error": "invalid_key"})
            return
        key_id = str(entry.get("id") or "?")
        plan = str(entry.get("plan") or "standard")
        quota = entry.get("monthlyQuota")
        quota = int(quota) if isinstance(quota, int) else 0  # 0/absent = unlimited
        month = _month()
        used = _usage(key_id, month)
        if quota and used >= quota:
            print("paid-api 429 key=%s plan=%s used=%d quota=%d path=%s"
                  % (key_id, plan, used, quota, path), flush=True)
            self._send_json(429, {
                "error": "quota_exceeded", "plan": plan,
                "quota": quota, "used": used, "month": month,
            })
            return
        fpath = os.path.join(DATA_DIR, ENDPOINTS[path])
        try:
            with open(fpath, "rb") as fh:
                body = fh.read()
        except OSError:
            self._send_json(500, {"error": "data_unavailable"})
            return
        used = _record_use(key_id, month)
        headers = {"X-API-Plan": plan, "X-Quota-Used": str(used)}
        if quota:
            headers["X-Quota-Limit"] = str(quota)
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        for k, v in headers.items():
            self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)
        print("paid-api 200 key=%s plan=%s used=%d path=%s"
              % (key_id, plan, used, path), flush=True)

    def _method_not_allowed(self):
        self._send_json(405, {"error": "method_not_allowed"})

    do_POST = _method_not_allowed
    do_PUT = _method_not_allowed
    do_DELETE = _method_not_allowed
    do_PATCH = _method_not_allowed


def main():
    srv = ThreadingHTTPServer((HOST, PORT), Handler)
    print("paid-api listening on %s:%d (keys file %s, data dir %s)"
          % (HOST, PORT, KEYS_FILE or "<unset>", DATA_DIR), flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
