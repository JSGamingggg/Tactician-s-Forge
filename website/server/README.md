# Tactician's Forge — player lookup backend

Server-side proxy for the official Riot Games API. The browser never
talks to Riot directly and never sees the API key.

## What it does

`#/player` on js-tft.co.uk calls `GET /api/player?gameName=…&tagLine=…&region=EUW`.
The backend (`player_api.py`, Python 3 stdlib only — no pip packages)
resolves the Riot ID to a PUUID, fetches rank/LP and the last 20 ranked
Set 19 placements with comps played and augments taken, and returns one
clean JSON object. The browser renders units/augments/traits with the
Set 19 catalog's own icons (`app.js`: `riotDisplay` / `riotCatalogName`
map Riot's API names like `TFT19_Augment_BuriedTreasures` to display
names). This is the same approach the big TFT sites use: official Riot
API, production key held server-side, heavy caching.

Contact form: `POST /api/contact` with JSON `{name, message, website}`
(the last is a honeypot) stores each message as one JSON line in
`CONTACT_MESSAGES_FILE` (default `contact-messages.jsonl` inside
`PLAYER_API_CACHE_DIR`), rate-limited to 5 messages per hour per IP.
No email address is involved or exposed; read messages on the server,
e.g. `cat /root/tft-player-api-cache/contact-messages.jsonl`.

Endpoint map (player lookup `GET`, all server-side, key in the `X-Riot-Token`
header — never in the URL or the browser):

| Step | Endpoint | Routing |
|---|---|---|
| Riot ID → PUUID | `/riot/account/v1/accounts/by-riot-id/{gameName}/{tagLine}` | regional: `americas` / `europe` / `asia` / `sea` (selected region's cluster first, others swept on 404) |
| PUUID → summoner | `/tft/summoner/v1/summoners/by-puuid/{puuid}` | platform: `euw1`, `na1`, `kr`, … |
| Rank + LP | `/tft/league/v1/entries/by-summoner/{summonerId}` | platform (queueType `RANKED_TFT`) |
| Match list | `/tft/match/v1/matches/by-puuid/{puuid}/ids?count=30` | regional |
| Match detail | `/tft/match/v1/matches/{matchId}` | regional (ranked `queue_id` 1100, Set 19 only, first 20) |

Rate limits (Riot docs, developer.riotgames.com/docs/portal — per key,
per region): personal/development key 20 req/s + 100 req/2 min;
production key starts at 500 req/10 s + 30,000 req/10 min. The backend
self-throttles (min 60 ms between calls per routing host) and honours
Riot's 429 `Retry-After` by backing off and answering the browser with
503 `rate_limited` + `retryAfter`. Riot error bodies are never forwarded.

Caching (disk JSON in the cache dir, survives restarts): account 24h,
summoner/league 15 min, match list 5 min, match details 30 days
(a finished match never changes). A repeat search costs zero Riot calls.

## The key — what Jordon needs

There is **no key yet** — nothing here invents one. The backend runs
without it and answers 503 `not_configured`; the site shows its
"needs a Riot API key" notice until a key is added.

1. Go to **developer.riotgames.com**, sign in with a Riot Games account.
   A **development key** is generated automatically on first sign-in.
   It works immediately but **deactivates every 24 hours** (regenerate it
   on the dashboard) and must not run a public product.
2. For a key that does not expire, click **Register Product** on the
   portal and choose **Personal** — same rate limit (20 req/s,
   100 req/2 min), no verification needed, but Riot forbids using it for
   a public product (including open alpha/beta). Good for testing only.
3. js-tft.co.uk is a **public product**, so the live site needs a
   **production key**: Register Product → **Production**. Riot typically
   wants a working prototype first (this site is one), reviews the
   application manually, and the wait varies by project (community
   reports roughly two weeks; Riot gives no fixed time). Starting limit:
   500 req/10 s + 30,000 req/10 min. One product per production key.

Any of the three keys works in the backend the moment it is added — a
development key is enough for the first live search test; swap it for
the production key when Riot approves it. If a development key is
regenerated, the new value must be put in the env file and the service
restarted (below).

## Where the key goes (server only)

`/root/tft-player-api.env` on the VPS (root-owned, `600`):

```
RIOT_API_KEY=RGAPI-xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
```

- Never in the repo, never in `~/workspace/tft-website/` (the poller
  syncs that dir with `--delete` — anything not in the repo is wiped),
  never in the browser, never in a log. The service reads it at startup
  from `EnvironmentFile=`; rotating the key = edit the file + restart.
- Optional overrides in the same file: `PLAYER_API_PORT` (default
  `12776`), `PLAYER_API_CACHE_DIR` (default
  `/root/tft-player-api-cache`).

## How it is wired on the VPS

- **Service:** `tft-player-api.service` (this folder — install once with
  `cp server/tft-player-api.service /etc/systemd/system/ &&
  systemctl daemon-reload && systemctl enable --now tft-player-api`).
  Runs `python3 /root/tft-website/server/player_api.py`, binds
  `0.0.0.0:12776` by default — but the deployed env file overrides
  `PLAYER_API_HOST` to the docker bridge gateway (`172.17.0.1`, the
  address Caddy reaches as `host.docker.internal`), so only Caddy can
  reach it; the public internet and plain localhost cannot. The port is
  not published by any container. `poll.sh` restarts it after
  every successful deploy so a pushed `server/` change takes effect.
- **Caddy** (`/root/caddy/Caddyfile`, `js-tft.co.uk` block — reload with
  `docker exec caddy caddy reload --config /etc/caddy/Caddyfile
  --adapter caddyfile` after validating):
  ```
  handle /api/* {
      reverse_proxy host.docker.internal:12776
  }
  ```
  (before `file_server`; `/api/*` never serves files.)
- **Service worker:** `sw.js` bypasses `/api/*` entirely (live data is
  never cached) and the cache name bumped to `tfh-v4`.

## Checks

- `python3 server/test_player_api.py` — 22 checks against a mock Riot
  API (no real key): not-configured state, full lookup incl. region
  sweep, caching (repeat = zero upstream calls), 429 → clean 503,
  404 → clean 404, no PUUID/key leakage into responses.
- Live, once a key is added:
  `curl https://js-tft.co.uk/api/player/status` →
  `{"configured": true, ...}`, then one search on `#/player`.
- Logs: `journalctl -u tft-player-api -f` (one line per lookup:
  Riot ID, region, outcome, time — no key, no PUUID).
