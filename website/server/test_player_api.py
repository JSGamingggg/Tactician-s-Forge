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
    mock = ThreadingHTTPServer(("127.0.0.1", MOCK_PORT), MockRiot)
    threading.Thread(target=mock.serve_forever, daemon=True).start()
    cache_dir = tempfile.mkdtemp(prefix="player-api-test-")
    base_env = dict(os.environ)
    base_env["PLAYER_API_HOST"] = "127.0.0.1"
    base_env["PLAYER_API_PORT"] = str(API_PORT)
    base_env["PLAYER_API_CACHE_DIR"] = cache_dir
    contact_file = os.path.join(cache_dir, "contact-messages.jsonl")
    base_env["CONTACT_MESSAGES_FILE"] = contact_file
    base_env["RIOT_BASE_OVERRIDE"] = (
        "http://127.0.0.1:%d/{routing}" % MOCK_PORT)
    api = "http://127.0.0.1:%d" % API_PORT
    fails = []

    def check(name, cond, extra=""):
        print(("PASS " if cond else "FAIL ") + name + (" " + str(extra) if extra and not cond else ""))
        if not cond:
            fails.append(name)

    # --- 1. no key -> 503 not_configured, zero Riot calls ---------------
    env = dict(base_env)
    env.pop("RIOT_API_KEY", None)
    proc = subprocess.Popen(
        [sys.executable, os.path.join(HERE, "player_api.py")],
        env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    try:
        for _ in range(50):
            try:
                s, _ = get(api + "/health")
                if s == 200:
                    break
            except Exception:
                pass
            time.sleep(0.1)
        s, body = get(api + "/api/player?gameName=TestPlayer&tagLine=EUW&region=EUW")
        check("not_configured without key", s == 503 and body.get("error") == "not_configured", body)
        check("no Riot calls without key", len(hits) == 0, hits)
        s, body = get(api + "/api/player/status")
        check("status reports unconfigured", s == 200 and body.get("configured") is False, body)
        # --- contact form: stored server-side, no email involved -------
        s, body = post_json(api + "/api/contact",
                            {"name": "Test Visitor", "message": "Hello!",
                             "website": ""})
        check("contact accepted", s == 200 and body.get("ok") is True, body)
        stored = []
        if os.path.isfile(contact_file):
            stored = [json.loads(x) for x in open(contact_file) if x.strip()]
        check("contact stored as JSON line",
              len(stored) == 1 and stored[0].get("name") == "Test Visitor"
              and stored[0].get("message") == "Hello!", stored)
        s, body = post_json(api + "/api/contact",
                            {"name": "Bot", "message": "spam",
                             "website": "http://example.invalid"})
        stored2 = [json.loads(x) for x in open(contact_file) if x.strip()]
        check("honeypot silently dropped",
              s == 200 and len(stored2) == 1, (s, stored2))
        s, body = post_json(api + "/api/contact",
                            {"name": "", "message": "", "website": ""})
        check("empty contact rejected", s == 400, (s, body))
    finally:
        proc.terminate()
        proc.wait(timeout=5)

    # --- 2. full lookup with a (fake) key -------------------------------
    env = dict(base_env)
    env["RIOT_API_KEY"] = "RGAPI-test-key-never-real"
    proc = subprocess.Popen(
        [sys.executable, os.path.join(HERE, "player_api.py")],
        env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    try:
        for _ in range(50):
            try:
                s, _ = get(api + "/health")
                if s == 200:
                    break
            except Exception:
                pass
            time.sleep(0.1)
        hits.clear()
        s, body = get(api + "/api/player?gameName=TestPlayer&tagLine=EUW&region=EUW")
        check("lookup 200", s == 200, body)
        check("rank diamond II 35 LP", body.get("rank") == {
            "tier": "DIAMOND", "division": "II", "lp": 35,
            "wins": 61, "losses": 55}, body.get("rank"))
        ms = body.get("matches") or []
        check("2 ranked matches (normal filtered out)", len(ms) == 2, len(ms))
        check("placements in order 1 then 4",
              [m.get("placement") for m in ms] == [1, 4], ms)
        check("units mapped", ms and ms[0]["units"][0]["characterId"] == "TFT19_Jinx"
              and ms[0]["units"][0]["itemNames"] == [
                  "TFT_Item_InfinityEdge", "TFT_Item_GuinsoosRageblade"], ms)
        check("augments passed through", ms and ms[0]["augments"] == [
            "TFT19_Augment_BuriedTreasures", "TFT19_Augment_JeweledLotus"], ms)
        check("traits passed through", ms and ms[0]["traits"] == [
            {"name": "TFT19_AnimaSquad", "numUnits": 5, "style": 3}], ms)
        check("no puuid leaked to browser", "puuid" not in json.dumps(body), "")
        check("no key leaked to browser", "RGAPI" not in json.dumps(body), "")
        first_hits = len(hits)
        check("region sweep tried europe then americas",
              any("/europe/riot/account" in h for h in hits)
              and any("/americas/riot/account" in h for h in hits), hits)

        # --- 3. caching: repeat lookup costs zero new Riot calls -------
        s, body2 = get(api + "/api/player?gameName=TestPlayer&tagLine=EUW&region=EUW")
        check("repeat lookup 200", s == 200, body2)
        check("repeat lookup fully cached", len(hits) == first_hits,
              (first_hits, len(hits)))
        check("repeat lookup reports cached", body2.get("cached") is True, body2)

        # --- 4. rate limit: 429 -> clean 503 rate_limited --------------
        # Bust the league cache by searching a fresh Riot ID path: use a
        # different tag so account/summoner/league are uncached; the mock
        # answers the same account for any ID on americas.
        mock.fail_league_429 = True
        s, body3 = get(api + "/api/player?gameName=Other&tagLine=EUW&region=EUW")
        check("429 becomes 503 rate_limited",
              s == 503 and body3.get("error") == "rate_limited"
              and body3.get("retryAfter") == 2, (s, body3))
        check("no Riot error body leaked",
              "Rate limit" not in json.dumps(body3), body3)

        # --- 5. unknown player -> 404 not_found -------------------------
        s, body4 = get(api + "/api/player?gameName=Nope&tagLine=EUW&region=NA")
        check("unknown player 404", s == 404 and body4.get("error") == "not_found",
              (s, body4))
    finally:
        proc.terminate()
        out, _ = proc.communicate(timeout=5)
        if fails:
            print("--- backend log ---")
            print(out)
    mock.shutdown()
    print()
    if fails:
        print("FAILED: %s" % ", ".join(fails))
        return 1
    print("ALL CHECKS PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
