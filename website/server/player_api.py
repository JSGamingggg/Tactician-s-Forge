#!/usr/bin/env python3
"""Tactician's Forge — player lookup backend (js-tft.co.uk).

Server-side proxy for the official Riot Games API. The Riot API key lives
only in a server-side env file (see server/README.md) — it is never shipped
to the browser, never logged, and never appears in any response.

Flow (the same approach the big TFT sites use):
  1. Riot ID -> PUUID:  GET {regional}.api.riotgames.com
                          /riot/account/v1/accounts/by-riot-id/{gameName}/{tagLine}
                          Regional routing: americas / europe / asia / sea.
                          An account lives in exactly one cluster, so the
                          cluster for the selected region is tried first and
                          the others are swept on 404.
  2. PUUID -> summoner:  GET {platform}.api.riotgames.com
                          /tft/summoner/v1/summoners/by-puuid/{puuid}
                          Platform routing: euw1, na1, kr, ...
  3. Rank + LP:          GET {platform}.api.riotgames.com
                          /tft/league/v1/entries/by-summoner/{summonerId}
                          (queueType RANKED_TFT)
  4. Last matches:       GET {regional}.api.riotgames.com
                          /tft/match/v1/matches/by-puuid/{puuid}/ids?count=30
                          then GET /tft/match/v1/matches/{matchId} per match
                          (regional routing) until 20 ranked (queue_id 1100)
                          Set 19 games are collected.

Caching (disk JSON, survives restarts — repeat searches cost zero Riot
calls): account 24h, summoner/league 15 min, match list 5 min, match
details 30 days (a finished match never changes).

Rate limits: Riot enforces per-key, per-region limits (personal/dev key:
20 req/s, 100 req/2 min; production key starts at 500 req/10 s,
30,000 req/10 min — see server/README.md). This service self-throttles
(min 60 ms between calls per routing host) and honours Riot's 429
Retry-After by backing off that host and answering 503 rate_limited to
the browser. Riot error bodies are never forwarded — the browser only
ever sees our own small error JSON.

Stdlib only — no pip dependencies. Run via systemd (see
server/tft-player-api.service); Caddy reverse-proxies /api/* to it.

Env:
  RIOT_API_KEY            Riot API key (RGAPI-...). No key -> every lookup
                          answers 503 not_configured; the site shows its
                          "needs a Riot API key" notice.
  PLAYER_API_HOST         bind host (default 0.0.0.0 — Caddy reaches it via
                          host.docker.internal; the port is not published
                          by any container, only the host + docker network
                          can reach it).
  PLAYER_API_PORT         bind port (default 12776).
  PLAYER_API_CACHE_DIR    disk cache dir (default /root/tft-player-api-cache).
  CONTACT_MESSAGES_FILE   contact-form store, one JSON object per line
                          (default: contact-messages.jsonl inside
                          PLAYER_API_CACHE_DIR). No email is involved.
  RIOT_BASE_OVERRIDE      TEST ONLY: base URL template with a {routing}
                          placeholder, e.g. http://127.0.0.1:18991/{routing}
                          — points Riot calls at a mock server. Never set
                          in production.
"""

import hashlib
import json
import os
import re
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# ---------------------------------------------------------------- config

RIOT_API_KEY = os.environ.get("RIOT_API_KEY", "").strip()
HOST = os.environ.get("PLAYER_API_HOST", "0.0.0.0")
PORT = int(os.environ.get("PLAYER_API_PORT", "12776"))
CACHE_DIR = os.environ.get(
    "PLAYER_API_CACHE_DIR", "/root/tft-player-api-cache")
CONTACT_MESSAGES_FILE = os.environ.get(
    "CONTACT_MESSAGES_FILE",
    os.path.join(CACHE_DIR, "contact-messages.jsonl"))
RIOT_BASE_OVERRIDE = os.environ.get("RIOT_BASE_OVERRIDE", "").strip()
RIOT_TIMEOUT = 10  # seconds per Riot call
MIN_INTERVAL = 0.06  # self-throttle: min seconds between calls per host
MAX_MATCHES = 20      # ranked placements returned per lookup
MATCH_ID_COUNT = 30   # ids fetched (ranked filter + Set 19 filter may drop some)
RANKED_QUEUE_ID = 1100
CURRENT_SET = 19

# platform -> (regional routing cluster, platform routing host)
PLATFORMS = {
    "EUW": ("europe", "euw1"), "EUNE": ("europe", "eun1"),
    "NA": ("americas", "na1"), "BR": ("americas", "br1"),
    "LAN": ("americas", "la1"), "LAS": ("americas", "la2"),
    "KR": ("asia", "kr"), "JP": ("asia", "jp1"),
    "OCE": ("sea", "oc1"), "PH": ("sea", "ph2"), "SG": ("sea", "sg2"),
    "TH": ("sea", "th2"), "TW": ("sea", "tw2"), "VN": ("sea", "vn2"),
    "TR": ("europe", "tr1"), "RU": ("europe", "ru"),
    "ME": ("europe", "me1"),
}
REGIONAL_CLUSTERS = ["europe", "americas", "asia", "sea"]

# cache TTLs (seconds)
TTL = {
    "account": 24 * 3600,
    "account_miss": 3600,  # a 404 on one cluster: the account is not there
    "summoner": 15 * 60,
    "league": 15 * 60,
    "match_ids": 5 * 60,
    "match": 30 * 24 * 3600,  # finished matches never change
}

STARTED_AT = time.time()
_lookup_sem = threading.Semaphore(4)  # max 4 concurrent lookups

# per-routing-host throttle + backoff state
_host_lock = threading.Lock()
_host_state = {}  # host -> {"last": float, "backoff_until": float}


# ---------------------------------------------------------------- cache

def _cache_path(kind, key_parts):
    raw = json.dumps([kind] + [str(p) for p in key_parts],
                     ensure_ascii=False).encode("utf-8")
    name = hashlib.sha256(raw).hexdigest() + ".json"
    return os.path.join(CACHE_DIR, name)


def cache_get(kind, key_parts):
    try:
        with open(_cache_path(kind, key_parts), encoding="utf-8") as fh:
            env = json.load(fh)
        if env.get("expires_at", 0) > time.time():
            return env.get("data"), True
    except (OSError, ValueError, KeyError):
        pass
    return None, False


def cache_put(kind, key_parts, data):
    try:
        os.makedirs(CACHE_DIR, exist_ok=True)
        env = {"expires_at": time.time() + TTL[kind], "data": data}
        tmp = _cache_path(kind, key_parts) + ".tmp"
        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(env, fh)
        os.replace(tmp, _cache_path(kind, key_parts))
        _prune_cache()
    except OSError:
        pass  # cache is best-effort; a failed write must not fail a lookup


def _prune_cache():
    try:
        files = [os.path.join(CACHE_DIR, f)
                 for f in os.listdir(CACHE_DIR) if f.endswith(".json")]
        if len(files) <= 2000:
            return
        files.sort(key=lambda p: os.path.getmtime(p))
        for p in files[: len(files) - 1500]:
            try:
                os.remove(p)
            except OSError:
                pass
    except OSError:
        pass


def cache_count():
    try:
        return len([f for f in os.listdir(CACHE_DIR)
                    if f.endswith(".json")])
    except OSError:
        return 0


# ---------------------------------------------------------------- Riot client

class RiotError(Exception):
    """Upstream Riot failure, mapped to one of our own error kinds."""

    def __init__(self, kind, status=None, retry_after=None):
        super().__init__(kind)
        self.kind = kind            # not_found | auth | rate_limited | unavailable
        self.status = status
        self.retry_after = retry_after


def _riot_base(routing):
    if RIOT_BASE_OVERRIDE:
        if "{routing}" in RIOT_BASE_OVERRIDE:
            return RIOT_BASE_OVERRIDE.format(routing=routing).rstrip("/")
        return RIOT_BASE_OVERRIDE.rstrip("/")
    return "https://%s.api.riotgames.com" % routing


def riot_get(routing, path):
    """One Riot call with self-throttle + Retry-After backoff.

    Returns parsed JSON. Raises RiotError; never raises the raw
    urllib error (and never includes Riot's error body anywhere).
    """
    host = _riot_base(routing)
    with _host_lock:
        st = _host_state.setdefault(host, {"last": 0.0, "backoff_until": 0.0})
        now = time.time()
        if st["backoff_until"] > now:
            raise RiotError("rate_limited",
                            retry_after=int(st["backoff_until"] - now))
        wait = MIN_INTERVAL - (now - st["last"])
        if wait > 0:
            time.sleep(wait)
        st["last"] = time.time()
    req = urllib.request.Request(
        host + path,
        headers={"X-Riot-Token": RIOT_API_KEY,
                 "Accept": "application/json",
                 "User-Agent": "js-tft-player-lookup/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=RIOT_TIMEOUT) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            raise RiotError("not_found", status=404)
        if e.code in (401, 403):
            raise RiotError("auth", status=e.code)
        if e.code == 429:
            retry = 10
            try:
                retry = int(e.headers.get("Retry-After", "10"))
            except ValueError:
                pass
            retry = max(1, min(retry, 120))
            with _host_lock:
                _host_state[host]["backoff_until"] = time.time() + retry
            raise RiotError("rate_limited", status=429, retry_after=retry)
        raise RiotError("unavailable", status=e.code)
    except (urllib.error.URLError, TimeoutError, ValueError, OSError):
        raise RiotError("unavailable")


# ---------------------------------------------------------------- lookup

def _q(v):
    return urllib.parse.quote(str(v), safe="")


def resolve_account(game_name, tag_line, primary_cluster):
    """Riot ID -> account dict (puuid, gameName, tagLine).

    Tries the selected region's cluster first, then the other clusters
    on 404 — an account exists in exactly one cluster, and the player
    may have picked the wrong region in the form.
    """
    clusters = [primary_cluster] + [c for c in REGIONAL_CLUSTERS
                                     if c != primary_cluster]
    last_err = None
    for cluster in clusters:
        cached, hit = cache_get("account", [cluster, game_name.lower(),
                                            tag_line.lower()])
        if hit:
            return cached, cluster, True
        # Remember a 404 on this cluster for an hour, so a repeat search
        # does not re-probe a cluster the account is not in.
        _, miss = cache_get("account_miss", [cluster, game_name.lower(),
                                             tag_line.lower()])
        if miss:
            last_err = RiotError("not_found", status=404)
            continue
        path = ("/riot/account/v1/accounts/by-riot-id/%s/%s"
                % (_q(game_name), _q(tag_line)))
        try:
            data = riot_get(cluster, path)
        except RiotError as e:
            if e.kind == "not_found":
                cache_put("account_miss",
                          [cluster, game_name.lower(), tag_line.lower()],
                          {"miss": True})
                last_err = e
                continue
            raise
        cache_put("account", [cluster, game_name.lower(), tag_line.lower()],
                  data)
        return data, cluster, False
    raise last_err or RiotError("not_found")


def lookup_player(game_name, tag_line, region):
    """Full lookup. Returns (payload dict, any_cached bool).

    Raises RiotError with kind not_found/auth/rate_limited/unavailable.
    """
    regional, platform = PLATFORMS[region]
    any_cached = False
    upstream_calls = 0

    account, cluster, hit = resolve_account(game_name, tag_line, regional)
    any_cached = any_cached or hit
    puuid = account["puuid"]

    summoner, hit = cache_get("summoner", [platform, puuid])
    if not hit:
        summoner = riot_get(platform,
                            "/tft/summoner/v1/summoners/by-puuid/%s"
                            % _q(puuid))
        upstream_calls += 1
        cache_put("summoner", [platform, puuid], summoner)
    any_cached = any_cached or hit

    league, hit = cache_get("league", [platform, summoner["id"]])
    if not hit:
        league = riot_get(platform,
                          "/tft/league/v1/entries/by-summoner/%s"
                          % _q(summoner["id"]))
        upstream_calls += 1
        cache_put("league", [platform, summoner["id"]], league)
    any_cached = any_cached or hit

    rank = None
    for entry in league or []:
        if entry.get("queueType") == "RANKED_TFT":
            rank = {
                "tier": entry.get("tier"),
                "division": entry.get("rank"),
                "lp": entry.get("leaguePoints"),
                "wins": entry.get("wins"),
                "losses": entry.get("losses"),
            }
            break

    ids, hit = cache_get("match_ids", [cluster, puuid])
    if not hit:
        ids = riot_get(cluster,
                       "/tft/match/v1/matches/by-puuid/%s/ids?count=%d"
                       % (_q(puuid), MATCH_ID_COUNT))
        upstream_calls += 1
        cache_put("match_ids", [cluster, puuid], ids)
    any_cached = any_cached or hit

    matches = []
    for match_id in ids or []:
        if len(matches) >= MAX_MATCHES:
            break
        detail, hit = cache_get("match", [match_id])
        if not hit:
            try:
                detail = riot_get(cluster,
                                  "/tft/match/v1/matches/%s" % _q(match_id))
            except RiotError:
                continue  # one bad match must not sink the lookup
            upstream_calls += 1
            cache_put("match", [match_id], detail)
        any_cached = any_cached or hit
        info = detail.get("info") or {}
        # Ranked TFT only, current set only (a match detail carries
        # tft_set_number; older-set games are not this site's data).
        queue = info.get("queue_id", info.get("queueId"))
        if queue != RANKED_QUEUE_ID:
            continue
        set_no = info.get("tft_set_number")
        if set_no is not None and set_no != CURRENT_SET:
            continue
        me = None
        for p in info.get("participants") or []:
            if p.get("puuid") == puuid:
                me = p
                break
        if me is None:
            continue
        matches.append({
            "matchId": match_id,
            "date": info.get("game_datetime"),
            "placement": me.get("placement"),
            "level": me.get("level"),
            "units": [
                {"characterId": u.get("character_id"),
                 "tier": u.get("tier"),
                 "itemNames": u.get("itemNames") or []}
                for u in (me.get("units") or [])
                if u.get("character_id")
            ],
            # Raw Riot API names (e.g. TFT19_Augment_...). The browser
            # maps them to display names/icons via the Set 19 catalog.
            "augments": me.get("augments") or [],
            "traits": [
                {"name": t.get("name"), "numUnits": t.get("num_units"),
                 "style": t.get("style")}
                for t in (me.get("traits") or [])
                if t.get("num_units")
            ],
        })

    payload = {
        "riotId": {"gameName": account.get("gameName", game_name),
                   "tagLine": account.get("tagLine", tag_line)},
        "region": region,
        "rank": rank,
        "matches": matches,
        "fetchedAt": int(time.time()),
        "cached": any_cached,
        "upstreamCalls": upstream_calls,
    }
    return payload, any_cached


# ---------------------------------------------------------------- contact
# POST /api/contact {name, message, website(honeypot)}: stores the message
# as one JSON line in CONTACT_MESSAGES_FILE for the site owner to read on
# the server. No email address exists anywhere in this flow.
_contact_lock = threading.Lock()
_contact_hits = {}  # client ip -> [timestamps]
CONTACT_MAX_PER_HOUR = 5


def store_contact_message(name, message):
    record = {"receivedAt": int(time.time()), "name": name,
              "message": message}
    with _contact_lock:
        os.makedirs(os.path.dirname(CONTACT_MESSAGES_FILE) or ".",
                    exist_ok=True)
        with open(CONTACT_MESSAGES_FILE, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(record, ensure_ascii=False) + "\n")
    return record


def contact_rate_limited(ip):
    now = time.time()
    with _contact_lock:
        hits = [x for x in _contact_hits.get(ip, []) if now - x < 3600]
        hits.append(now)
        _contact_hits[ip] = hits
        return len(hits) > CONTACT_MAX_PER_HOUR


# ---------------------------------------------------------------- HTTP

_BAD_CHARS = re.compile(r"[\x00-\x1f\x7f/?#\\]")


def _valid_id(value, max_len):
    return bool(value) and len(value) <= max_len and not _BAD_CHARS.search(value)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):  # keep stdout to one line per lookup
        pass

    def _send(self, status, obj):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        if path != "/api/contact":
            self._send(404, {"error": "not_found",
                             "message": "Unknown endpoint."})
            return
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            length = 0
        if length <= 0 or length > 16384:
            self._send(400, {"error": "bad_request",
                             "message": "Message is empty or too long."})
            return
        try:
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            self._send(400, {"error": "bad_request",
                             "message": "Message could not be read."})
            return
        if not isinstance(payload, dict):
            self._send(400, {"error": "bad_request",
                             "message": "Message could not be read."})
            return
        # Honeypot: bots fill the hidden field; pretend success, store nil.
        if str(payload.get("website") or "").strip():
            self._send(200, {"ok": True})
            return
        name = str(payload.get("name") or "").strip()
        message = str(payload.get("message") or "").strip()
        if not name or len(name) > 80 or not message or len(message) > 4000:
            self._send(400, {"error": "bad_request",
                             "message": "Enter your name and a message "
                                        "(up to 4000 characters)."})
            return
        if any(ord(ch) < 32 and ch not in "\n\t" for ch in name + message):
            self._send(400, {"error": "bad_request",
                             "message": "Message contains invalid "
                                        "characters."})
            return
        ip = self.client_address[0] if self.client_address else "?"
        if contact_rate_limited(ip):
            self._send(429, {"error": "rate_limited",
                             "message": "Too many messages — please try "
                                        "again later."})
            return
        try:
            store_contact_message(name, message)
        except OSError:
            self._send(503, {"error": "unavailable",
                             "message": "Messages cannot be stored right "
                                        "now — please try again later."})
            return
        print("[contact] message stored (%d chars)" % len(message),
              flush=True)
        self._send(200, {"ok": True})

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        if path == "/health":
            self._send(200, {"ok": True, "service": "tft-player-api"})
            return
        if path == "/api/player/status":
            self._send(200, {
                "configured": bool(RIOT_API_KEY),
                "cacheEntries": cache_count(),
                "uptimeSeconds": int(time.time() - STARTED_AT),
            })
            return
        if path != "/api/player":
            self._send(404, {"error": "not_found",
                             "message": "Unknown endpoint."})
            return
        qs = urllib.parse.parse_qs(parsed.query)
        game_name = (qs.get("gameName") or [""])[0].strip()
        tag_line = (qs.get("tagLine") or [""])[0].strip()
        region = ((qs.get("region") or ["EUW"])[0].strip().upper())
        if not _valid_id(game_name, 32) or not _valid_id(tag_line, 16):
            self._send(400, {"error": "bad_request",
                             "message": "Enter a Riot ID as game name + tagline."})
            return
        if region not in PLATFORMS:
            self._send(400, {"error": "bad_request",
                             "message": "Unknown region — pick one from the list."})
            return
        if not RIOT_API_KEY:
            self._send(503, {
                "error": "not_configured",
                "message": "Player lookup is not live yet — no Riot API key "
                           "is configured on the server."})
            return
        started = time.time()
        with _lookup_sem:
            try:
                payload, _ = lookup_player(game_name, tag_line, region)
            except RiotError as e:
                print("[player] %s#%s %s -> %s (%.2fs)"
                      % (game_name, tag_line, region, e.kind,
                         time.time() - started), flush=True)
                if e.kind == "not_found":
                    self._send(404, {
                        "error": "not_found",
                        "message": "No player found with that Riot ID — "
                                   "check the spelling, tagline and region."})
                elif e.kind == "auth":
                    self._send(502, {
                        "error": "riot_auth",
                        "message": "The server's Riot API key was rejected. "
                                   "The site owner needs to check the key."})
                elif e.kind == "rate_limited":
                    self._send(503, {
                        "error": "rate_limited",
                        "retryAfter": e.retry_after or 10,
                        "message": "Riot is rate-limiting lookups right now "
                                   "— try again shortly."})
                else:
                    self._send(502, {
                        "error": "riot_unavailable",
                        "message": "Riot's API did not answer — try again "
                                   "in a moment."})
                return
        print("[player] %s#%s %s -> ok %d matches cached=%s (%.2fs)"
              % (game_name, tag_line, region, len(payload["matches"]),
                 payload["cached"], time.time() - started), flush=True)
        self._send(200, payload)


def main():
    os.makedirs(CACHE_DIR, exist_ok=True)
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    print("[player] listening on %s:%d configured=%s cache=%s"
          % (HOST, PORT, bool(RIOT_API_KEY), CACHE_DIR), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
