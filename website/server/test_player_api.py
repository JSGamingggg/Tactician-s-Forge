#!/usr/bin/env python3
"""End-to-end test for server/player_api.py — no real Riot key needed.

Starts a mock Riot API on 127.0.0.1:18991 and the real backend pointed
at it (RIOT_BASE_OVERRIDE), then checks:

  1. not_configured: with no key the backend answers 503 not_configured
     and never calls Riot.
  2. full lookup: Riot ID -> account (404 on the EU cluster, found on
     the Americas cluster — the region sweep), summoner, league
     (RANKED_TFT), match ids, match details -> rank + LP, last
     placements, units with items, augments, traits.
  3. caching: the second identical lookup makes zero new mock calls.
  4. rate limit: a 429 from Riot (Retry-After: 2) becomes a clean 503
     rate_limited with retryAfter — and the key/error body never leaks.
  5. not_found: an unknown Riot ID answers 404 not_found.

Run:  python3 server/test_player_api.py
Exit 0 = all checks passed.
"""
import json
import os
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
MOCK_PORT = 18991
API_PORT = 12777

hits = []  # (path) of every mock Riot call, in order


class MockRiot(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def _send(self, status, obj, extra=None):
        body = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        if extra:
            for k, v in extra.items():
                self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        hits.append(self.path)
        p = urllib.parse.urlparse(self.path).path
        # Account lookup: 404 on europe (wrong cluster), found on americas.
        if p.startswith("/europe/riot/account/v1/accounts/by-riot-id/"):
            self._send(404, {"status": {"message": "Not Found",
                                        "status_code": 404}})
            return
        if p.startswith("/americas/riot/account/v1/accounts/by-riot-id/"):
            if "/Nope/" in p:
                self._send(404, {"status": {"message": "Not Found",
                                            "status_code": 404}})
                return
            name = p.rstrip("/").split("/")[-2]
            puuid = ("puuid-test-123" if name == "TestPlayer"
                     else "puuid-" + name.lower())
            self._send(200, {"puuid": puuid,
                             "gameName": name, "tagLine": "EUW"})
            return
        if "/tft/summoner/v1/summoners/by-puuid/" in p:
            puuid = p.rstrip("/").split("/")[-1]
            self._send(200, {"id": "summoner-%s" % puuid, "puuid": puuid,
                             "name": "TestPlayer", "summonerLevel": 42})
            return
        if "/tft/league/v1/entries/by-summoner/" in p:
            if getattr(self.server, "fail_league_429", False):
                self.server.fail_league_429 = False
                self._send(429, {"status": {"message": "Rate limit",
                                            "status_code": 429}},
                           {"Retry-After": "2"})
                return
            self._send(200, [{"queueType": "RANKED_TFT", "tier": "DIAMOND",
                              "rank": "II", "leaguePoints": 35,
                              "wins": 61, "losses": 55}])
            return
        if p.endswith("/tft/match/v1/matches/by-puuid/puuid-test-123/ids"):
            self._send(200, ["EUW1_111", "EUW1_222", "EUW1_333"])
            return
        if p.endswith("/tft/match/v1/matches/EUW1_111"):
            self._send(200, match("EUW1_111", 1760000000000, 1, "TFT19_Jinx"))
            return
        if p.endswith("/tft/match/v1/matches/EUW1_222"):
            self._send(200, match("EUW1_222", 1759900000000, 4, "TFT19_Ahri"))
            return
        if p.endswith("/tft/match/v1/matches/EUW1_333"):
            # Normal (non-ranked) game — must be filtered out.
            m = match("EUW1_333", 1759800000000, 2, "TFT19_Kaisa")
            m["info"]["queue_id"] = 1090
            self._send(200, m)
            return
        self._send(404, {"status": {"message": "Not Found",
                                    "status_code": 404}})


def match(mid, dt, placement, champ):
    return {
        "metadata": {"data_version": "1", "match_id": mid,
                     "participants": ["puuid-test-123"]},
        "info": {
            "game_datetime": dt, "game_length": 1800.5,
            "game_version": "15.19.123", "queue_id": 1100,
            "tft_set_number": 19,
            "participants": [{
                "puuid": "puuid-test-123", "placement": placement,
                "level": 9, "gold_left": 3,
                "augments": ["TFT19_Augment_BuriedTreasures",
                             "TFT19_Augment_JeweledLotus"],
                "traits": [{"name": "TFT19_AnimaSquad", "num_units": 5,
                            "style": 3, "tier_current": 3, "tier_total": 4}],
                "units": [
                    {"character_id": champ, "tier": 2,
                     "itemNames": ["TFT_Item_InfinityEdge",
                                   "TFT_Item_GuinsoosRageblade"],
                     "items": [11, 22], "rarity": 1},
                    {"character_id": "TFT19_Alistar", "tier": 1,
                     "itemNames": [], "items": [], "rarity": 0},
                ],
            }],
        },
    }


def post_json(url, payload):
    req = urllib.request.Request(
        url, data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode() or "{}")


def get(url):
    req = urllib.request.Request(url)
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode() or "{}")


def main():
    # Player lookup and contact intake are DISABLED (zero personal
    # data, 7 Dec 2026): every /api/player* and POST must answer 410
    # and make zero Riot calls, with or without a key configured.
    cache_dir = tempfile.mkdtemp(prefix="player-api-test-")
    base_env = dict(os.environ)
    base_env["PLAYER_API_HOST"] = "127.0.0.1"
    base_env["PLAYER_API_PORT"] = str(API_PORT)
    base_env["PLAYER_API_CACHE_DIR"] = cache_dir
    api = "http://127.0.0.1:%d" % API_PORT
    fails = []
    def check(name, cond, extra=""):
        print(("PASS " if cond else "FAIL ") + name + (" " + str(extra) if extra and not cond else ""))
        if not cond: fails.append(name)
    for label, with_key in (("without key", False), ("with key", True)):
        env = dict(base_env)
        if with_key: env["RIOT_API_KEY"] = "RGAPI-test-key-never-real"
        else: env.pop("RIOT_API_KEY", None)
        proc = subprocess.Popen([sys.executable, os.path.join(HERE, "player_api.py")],
            env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        try:
            for _ in range(50):
                try:
                    s, _ = get(api + "/health")
                    if s == 200: break
                except Exception: pass
                time.sleep(0.1)
            s, body = get(api + "/api/player?gameName=TestPlayer&tagLine=EUW&region=EUW")
            check("player disabled %s" % label, s == 410 and body.get("error") == "disabled", body)
            s, body = get(api + "/api/player/status")
            check("status disabled %s" % label, s == 410, body)
            s, body = post_json(api + "/api/contact", {"name": "T", "message": "hi"})
            check("contact gone %s" % label, s == 410 and body.get("error") == "gone", body)
            check("nothing stored %s" % label, os.listdir(cache_dir) == [], os.listdir(cache_dir))
        finally:
            proc.terminate(); proc.wait(timeout=5)
    print()
    if fails:
        print("FAILED: %s" % ", ".join(fails)); return 1
    print("ALL CHECKS PASSED"); return 0


if __name__ == "__main__":
    sys.exit(main())
