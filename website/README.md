# TFT's Helper — website

Unofficial Teamfight Tactics companion, rebuilt as a website from Jordon's
**Tactician's Forge** Android app (repo: https://github.com/JSGamingggg/Tactician-s-Forge).
The APK itself is native Kotlin/Compose and can't convert to a website — this
is a web rebuild using the app's own data and look (dark navy, gold + teal,
tier pills, stat strips, champion detail sheets), laid out as a proper
desktop website (no top nav since 5 Dec 2026 — the header logo links home
and every page has a ← Home link; full-width pages) rather than a
mobile-app UI. Phones keep the bottom nav plus a back button (see below).

## What it includes

- **Home** — logo banner ("Tactician's Forge") over a split screen: **BROWSE**
  (left half) and **COMPOSITIONS** (right half), each a full-height button
  over self-hosted League of Legends splash art. This replaced the old
  Meta snapshot page on 5 Dec 2026 (Meta route removed, `#/meta` redirects
  to the homepage); the meta numbers live on through the Comps and Browse
  pages.
- **Browse** — the category chooser (Champions, Items, Augments), centred
  (max-width 880px) with one wide banner card per category: Jinx splash
  art for Champions, a composite of the site's own item icons for Items,
  a composite of its own augment icons for Augments (built by
  `make_browse_banners.py`, self-hosted in `assets/home/`). Clicking
  a category slides the list to the left side and opens its content on the
  right — both panes stay interactable and scroll on their own sides.
  Detail sheets open in place so the panes never move. On phones the panes
  stack with a back control.
- **Champions** — Set 19 champions grouped by cost, with search, cost +
  trait filters; tap a champion for the detail sheet (ability, traits,
  suggested items)
- **Items / Augments / Traits** — browsable lists with detail sheets.
  Items filter by category (Components 8, Completed Items 36, Spatula &
  Frying Pan Items 5, Radiant Items 0, Artifacts 33, Support Items 0 —
  classified from the catalog's own fields; Radiant/Support are empty in
  the Set 19 catalog, the rules are there for future data). Augments
  filter by tier (Silver 58, Gold 93, Prismatic 65). Both filters combine
  with search and the LIVE/PBE toggle, on the full page and in Browse.
  There is **no S/A/B quality sort on augments**: the catalog carries no
  augment quality rating (fields are bonus/id/name/tier/tierlist, and the
  undocumented `tierlist` 1–4 number does not behave like a quality
  scale), so no ratings are invented — that needs a ratings source first.
- **Comps** — full meta comp lists, LIVE and PBE, with tiers, hex boards,
  level guides, early/final boards, augments, carousel and tips (see Comps)
- **Patches** — LIVE 19.1 / NEXT 19.2 / PBE 19.2-PBE cards with the **full
  official patch notes rendered inline** under each card (expandable), plus
  the Riot source link (see Patch notes)
- **Contact** — feedback form posting to the site's own server endpoint
  (`POST /api/contact` in `server/player_api.py`), which stores each
  message as a JSON line in `CONTACT_MESSAGES_FILE` (default
  `contact-messages.jsonl` in the player-API cache dir) for Jordon to
  read on the server. No email address is assembled or exposed anywhere
  in served code. Plus a **Donate to Jordon**
  button linking to his Buy Me a Coffee page (https://buymeacoffee.com/jsgamingg, verified 5 Dec
  2026 — shows "Jordon"; opens in a new tab, no amount hardcoded, the
  supporter chooses the amount there).
- **Favourites** — star anything; saved in the browser (localStorage).
  Signed-in users sync **all** favourites (comps, champions, items,
  augments) via Firebase (see Sign-in below), with local fallback.
- **Account controls** — the favourites/profile sync card offers
  "Clear data on this device" (local favourites/searches only) and, when
  signed in, "Delete my account and data" (double confirm; deletes
  favourites, preferences, linked account and tracked players from
  Firestore, then the Firebase auth user, then local data).
- **LIVE / PBE toggle** — the same environment switch the app has on its
  comps, champion and patches screens. The app uses one Set 19 catalog for
  both environments, so champions/items/augments/traits are identical in
  both; only comps and patches differ.
- **Desktop website layout**, still fully responsive on phones. No install,
  no account needed to browse anything.
- **Navigation** — desktop has no top nav bar (removed 5 Dec 2026): the
  header logo links home, every page has a ← Home link, and the homepage
  footer links Patches + My favourites. Phones keep the bottom nav
  (Home / Browse / Comps / Patches / Contact) and get a **back button**
  top-left in the sticky header on every page except Home: it goes back
  exactly one step in history, closes an in-place detail sheet first,
  and falls back to Home when the page was opened as a deep link with no
  in-app history to go back to.

## Comps

`fetch_comps.py` builds `data/set19_comps.json` from the same sources the
Android app uses, merged the same way the app does
(`HybridMetaCompsMerger`):

- **LIVE** — Curated guides (public & non-archived only)
  + real-time stat clusters (min 15 games). Guides that match a cluster
  get its stats and a reconciled tier ("Community Data"); unmatched
  clusters are added as "Live Data". Tier from average placement:
  S ≤ 4.15, A ≤ 4.42, B ≤ 4.68, else C.
- **PBE** — PBE stat clusters (min 5 games). The PBE feed
  returns the same boards as LIVE but with PBE-game stats, so PBE comps
  share LIVE's boards with different numbers — that is what the feed
  returns, and the site says so on the PBE page. Mobalytics PBE guides are
  the app's other PBE source, but Mobalytics blocks this server
  (Cloudflare 403), so PBE is stat clusters only for now.
- **Trait counts are always derived from the Set 19 catalog only** — never
  from a synced or older-set catalog. That is the stale-trait fix: the
  app's `MetaRepository` used to merge the stale Set 18 CommunityDragon
  catalog into the live catalog with no set-number guard, which put the
  Set 18 trait "Lunar" on the Heartsteel comp (Alune + Aphelios). The
  website cannot do that (its fetcher only knows the Set 19 file), and the
  app repo was fixed the same day (guarded merge + cache version bump —
  see the repo commit history). `build.sh` asserts no stale Set 18 trait
  appears in the comps JSON.
- `build.sh` re-fetches comps on every build and falls back to the
  committed `data/set19_comps.json` if the APIs are unreachable, so a
  failed fetch never breaks a deploy.
- **Comps refresh automatically, every 5 minutes — and open pages update
  themselves.** `build.sh` only runs when the site rebuilds, and the
  poller only rebuilds on a repo push — so a new comp could sit in the
  feeds for days. `refresh_comps.sh` (cron `*/5 * * * *`, root's crontab)
  re-fetches the comps every 5 minutes and rebuilds ONLY when the data
  actually changed (a comp added, a comp removed, stats moved); it takes
  the same `flock` as `poll.sh` so it never races a poller build (it
  *waits* up to 5 min for the lock). A failed fetch changes nothing; a
  failed build restores the previous comps file so the next run retries.
  Favourites pointing at a deleted comp keep being skipped gracefully (the
  site never breaks on stale favourites). `fetch_comps.py` writes the file
  idempotently: if the fetched comps are identical to the file on disk it
  keeps the old file (its `updatedAt` then means "last real change")
  instead of stamping a fresh timestamp that would force a rebuild every
  5 minutes. Note the live stats (avg placement, top-4 rate) move within
  minutes while games are being played, so during active hours the 5-min
  run usually does find a change and rebuilds — that is the data actually
  changing, and each rebuild is ~80s. **Instant propagation:** when a
  rebuild deploys new data, `build.sh` runs `publish_catalog_ping.py`,
  which bumps `data/catalog_version.json` and pushes the new version to
  Firestore `sharedCatalog/set19`; open website pages hear it in seconds
  via a live listener (see "Shared source of truth + instant updates"
  below) and re-render with no reload. Pages that missed the push poll
  `data/catalog_version.json` every 60s.
- **A stat cluster merged into a guide does not also list standalone**
  (same as the app's merger): when a cluster's stats are consumed by a
  matching guide, only the guide is listed, with the cluster's (better)
  stats. That is why the LIVE count went 68 → 64 on 5 Dec 2026 — four
  clusters (Juggernaut Olaf, KDA Neeko, KDA Ahri, Heartsteel Alune)
  merged into their guides instead of being double-counted. Nothing was
  deleted; the guides got better numbers.
- **Team Planner codes ("Code" button).** Every comp carries a
  `teamPlannerCode` — the exact Riot Team Planner v02 code the app's
  "Code" button copies (`02` + 10 slots × 3 lowercase hex chars +
  `TFTSet19`), generated by a port of the app's
  `TftTeamPlannerCodeEncoder.kt` (`encodeCompWithCatalog`: carry first,
  then hex placements by carry/items/slot/cost, then core units; champion
  codes from the live lookups file — the endpoint lives in
  `fetch_comps.py` only; the provider's teamplanner file only has sets up
  to 18, so it cannot supply Set 19 codes). The resolved code map is committed as
  `data/teamplanner_codes.json` as the offline fallback; `fetch_comps.py`
  re-fetches the lookups on every build. The comp detail page has the
  same "Code" button as the app — it copies the code and shows the app's
  confirmation ("Copied LIVE (TFTSet19) code • 9 units • Paste in TFT").

## Shared source of truth + instant updates (5 Dec 2026)

The website and the Android app used to build their comp data
independently — same feeds, same merge rules, but fetched at different
times with slightly different rules — and they drifted (website 64 LIVE
vs the app's 68 on 5 Dec; the website had no cluster dedupe and a hard
min-games cut, the app dedupes identical boards and falls back to all
clusters when fewer than 4 are credible). The measured divergence on
5 Dec ~15:46: the feeds return 63 LIVE + 63 PBE clusters, of which 6 per
side are the same board under two cluster ids — the app counted 57, the
website counted 63. The feeds themselves also move every few minutes
(clusters merge and expire; LIVE went 64 → 61 in nine minutes), so two
independent fetchers can never agree for long.

Now there is ONE pipeline and ONE file:

- **Single producer:** `fetch_comps.py` (with the app's exact rules —
  min 15 games LIVE / 5 PBE with the <4 credible fallback, dedupe by
  normalized title+units, same tier fallbacks, same guide/cluster match
  scores) builds `data/set19_comps.json`. The catalog it resolves names
  from is the app's repo asset
  (`app/src/main/assets/set19_pbe_catalog_preload.json`, the same file
  `build.sh` serves); `website/data/` holds only the fallback copy, and
  the fetch fails loudly if the two copies' name sets ever differ.
- **The app consumes the same file:** `SharedCatalogSync.kt` downloads
  `https://js-tft.co.uk/data/set19_comps.json`, verifies its SHA-256, and
  `MetaRepository.refreshAndPersistMeta()` uses it as the incoming comps
  (skipping the per-source scrapers that run). Any failure falls back to
  the app's own merger + offline cache exactly as before. **Needs an APK
  rebuild in Android Studio** — the code is in the repo, it is not live
  in the installed app until Jordon rebuilds + installs it.
- **Instant propagation:** `publish_catalog_ping.py` (run by `build.sh`
  after every deploy; retried at the top of every `refresh_comps.sh`
  run) bumps `data/catalog_version.json` and pushes the version to
  Firestore `sharedCatalog/set19`. The website (`app.js` live sync) and
  the app (`MainViewModel` listener) hold live listeners on that
  document; a new version re-fetches the data, verifies its SHA-256, and
  re-renders with no reload. Both also poll `data/catalog_version.json`
  every 60s (website) / on the existing 2-min foreground loop + 15-min
  background worker (app) as fallback. A catalog change (champion/item/
  augment data — icons ship with the build) shows a reload banner on the
  website instead of applying silently. Detection latency is the 5-min
  refresh tick; propagation to open clients is seconds via Firestore,
  ≤60s via polling.
- **Firestore rules:** `firestore.rules` (repo root) gains a
  `sharedCatalog/set19` block — public read, unauthenticated but
  strictly-validated writes (exact field set, increasing version int,
  SHA-256 format, counts in range, exact comps URL). The document is only
  a *signal*; both clients verify the SHA-256 of the re-fetched file
  before applying it, so a forged ping can at most trigger one extra
  re-fetch. **The rules file in the repo is not live until pasted into
  the Firebase console (Firestore → Rules → Publish).** Until then the
  push returns 403 (logged, never fatal) and both surfaces run on the
  60s fallback poll. Favourites / tracked players / preferences stay
  owner-only — the new block changes nothing about them. `firebase-config.js`
  is never touched.

## Patch notes

`fetch_patch_notes.py` fetches the full official patch notes from Riot's
TFT news site **at build time** (same pattern as `fetch_comps.py` — the
client never fetches Riot directly, and the fetch URL lives only in that
script). It parses the article from the page's `__NEXT_DATA__` JSON
(`patchNotesRichText` + `characterChanges` blades), sanitizes the HTML
to a safe subset (paragraphs, lists, emphasis, links — no images, no
scripts, no styles), and writes `data/patch_notes.json` (committed, so
builds work offline). `build.sh` runs it on every build and validates
the result; a failed fetch keeps the committed copy.

The Patches page renders the full notes inline under each patch card
(LIVE 19.1, NEXT 19.2, PBE 19.2-PBE), expandable per patch, with Riot
attribution and the source link kept visible. If a patch's notes aren't
published yet (19.2 and 19.2-PBE both 404 as of 5 Dec 2026), the card
falls back to the Riot link-out instead of an empty section.
- **Icons never go missing.** The catalog's icon keys use the catalog's
  spelling ("KSante", "Dr Mundo", "Kaisa") while comp data uses display
  names ("K'Sante", "Dr. Mundo", "Kai'Sa"), so lookups fall back to a
  punctuation-insensitive match (in `app.js` and in the build-time
  checks). Trait emblems show their trait's icon; Bard's unique item
  shows Bard; anything else with no specific art shows the data's own
  generic placeholder (the Trait Ladder icon). `fetch_comps.py` asserts
  every comp icon resolves, and `build.sh` runs `validate_icons.py`
  against the staged site to prove every referenced icon file exists on
  disk before the atomic swap — a future data refresh fails loudly
  instead of shipping blank icons.

**Old sets are removed when a new set releases — like the APK does.** The
site only ever shows the current live set (and the PBE set while one
actually exists on PBE). Set 18 ("Enchanted Wilds") was dropped on 5 Dec
2026 when the site was Set 19-only. Old `#/champs-18`, `#/items-18`,
`#/comp/*` links redirect to the live pages.

Explicitly OUT: the floating live-match overlay (Android-only), push
notifications, APK self-updates.

## Files

| File | What it is |
|---|---|
| `index.html` | Page shell, header, bottom nav (mobile) |
| `style.css` | Theme + desktop website layout |
| `app.js` | All views, routing, data lookups |
| `auth.js` | Google sign-in + Firestore favourites sync (repo HEAD version + login-stick fix, see Sign-in) |
| `make_browse_banners.py` | Builds the Browse Items/Augments banner images from self-hosted icons into `assets/home/` |
| `firebase-config.js` | Firebase web app config (live values filled in) |
| `data/set19_pbe_catalog_preload.json` | Live Set 19 data, copied from the app repo's `app/src/main/assets/` (the filename still says "pbe" — repo asset name — but the content is the live Set 19 data) |
| `data/set19_comps.json` | LIVE + PBE meta comps, built by `fetch_comps.py` (committed so builds work offline). Each comp with a ranked cluster carries `games` (real sample size), `trend` (avg-place change vs the previous fetch), and top-level `gamesTotal` |
| `data/set19_guides.json` | Phase 2 guide data — 32 unlock conditions, Prismatic quests, Collab, Set 19 shop odds / pool sizes / XP table, econ tables, levelling patterns, 19.1 + 19.1b patch diffs. Hand-built from verified sources (the file's `sources` key); nothing invented |
| `manifest.webmanifest` + `sw.js` | PWA manifest + service worker (offline cache of the current patch's shell + data) |
| `fetch_comps.py` | Fetches curated guides + live stat clusters, merges them like the app, writes `data/set19_comps.json` |
| `icon-192.png`, `icon-512.png`, `apple-touch-icon.png`, `favicon.ico` | Site icon, extracted from the APK's launcher icon |
| `build.sh` | Build + validate + atomic deploy (see below) |
| `fetch_patch_notes.py` | Fetches Riot's official patch notes at build time into `data/patch_notes.json` (see Patch notes) |
| `refresh_comps.sh` | 5-minute comps refresh cron job (see Comps) |
| `data/patch_notes.json` | Official patch notes, fetched at build time (committed so builds work offline) |
| `assets/home/` | Homepage + Browse art (Ahri, Yone, Jinx splash art, ~80 KB each, plus `browse-items.jpg` / `browse-augments.jpg` composites built by `make_browse_banners.py`; binary, NOT in git — synced to the VPS with the site source, like the icon cache, so the poller never wipes it) |
| `localize_images.py` | Downloads the data's icons into `assets/` and rewrites the data JSON to same-origin paths (see Speed) |
| `assets/` | Self-hosted champion/trait/item/augment icons (401 files, ~4.4 MB). **NOT in the git repo** — binary files can't go through the snapshot push, so `build.sh` downloads any missing icons into this cache at build time |
| `check_website.py` | Offline website checks (see Patch 19.2 readiness) |
| `robots.txt` + `sitemap.xml` | Search-engine files (hash routes listed) |
| `poll.sh` | 5-minute auto-update poller (installed in root's crontab, see below) |

## Speed

The page shell, JS, CSS and data are tiny (2–30 KB each). What was slow
was the pictures: the data file used to point every icon at three other
sites (sunderarmor.com, ddragon.leagueoflegends.com,
raw.communitydragon.org), so a phone made 400+ separate cross-origin
requests, each with its own DNS + TLS handshake, with no compression and
no caching. Now:

- **All 401 icons are self-hosted** in `assets/` (champions, traits, items,
  augments) and the data JSON points at same-origin `assets/...` paths, so
  images ride the existing connection. One icon had no working source
  anywhere (`sunderarmor.com/icons/swiftstrike.png` 404s) — the "Swiftstrike"
  trait is a stale name for "Swiftstriker" in the data, so both traits share
  the Swiftstriker icon (`localize_images.py` documents the fallback).
- **Compression on** (Caddy `encode gzip zstd`) for the TFT site, and
  **cache headers**: images `public, max-age=31536000, immutable`, data JSON
  `max-age=300`, HTML/JS/CSS `no-cache` (revalidated by ETag, so deploys
  reach visitors immediately).
- The data JSON is preloaded from `index.html` so the fetch starts with
  the page instead of waiting for `app.js` to run.

No image request goes to any other site on a normal page load (the only
external URL left in the data is the `sourceUrl` field, which is never
rendered).

## Hosting (VPS)

- **LIVE** at https://js-tft.co.uk (the old https://77-216-194-130.nip.io/tft/
  address 301-redirects to it, so there is exactly one login origin)
- Live dir: `/root/tft/` — served by the Caddy container
- **Container-path note:** the Caddy container does NOT have host `/root`
  mounted (only the Caddyfile bind + the caddy-data volume), so the files
  are `docker cp`'d into the container (`docker cp /root/tft/. caddy:/srv/tft/`).
  Same caveat as /terms and /privacy: a container recreate loses the serving
  copy — re-copy from `/root/tft/`. Source of truth stays
  `/root/tft-website/` (host) and `~/workspace/tft-website/` (VM).
- Caddy routes (public — **no auth**, no login, no IP list):
  ```
  js-tft.co.uk {
      root * /srv/tft
      file_server
  }
  www.js-tft.co.uk {
      redir https://js-tft.co.uk{uri} permanent
  }
  handle /tft/* {
      uri strip_prefix /tft
      root * /srv/tft
      file_server
  }
  handle /tft {
      redir /tft/ 301
  }
  ```
  **One login origin (5 Dec 2026):** the nip.io `/tft/*` routes now
  `redir https://js-tft.co.uk{uri} permanent` instead of serving the
  site — Firebase Auth state is per-origin, so a login on nip.io never
  carried to js-tft.co.uk and the site looked logged out. Only `/tft/`
  moves: Postiz at the nip.io root, `/terms`, `/privacy` and the TikTok
  verification file are untouched. The site itself is still served from
  `/srv/tft` at js-tft.co.uk.
  Then `caddy validate` + `caddy reload`. Verify afterwards that Postiz, `/terms`, `/privacy`
  and the TikTok verification file still return 200.
- Site source on the VPS: `/root/tft-website/` (this folder's contents).
- App repo clone on the VPS: `/root/tft-repo/`.
- NEVER touch `/root/js-clips/postiz/docker-compose.override.yml`, the Postiz
  or clipper containers, the cookies file, or the SupoClip backup.

## Repo (GitHub)

The website source lives in this repo under `website/` (added 5 Dec 2026):
https://github.com/JSGamingggg/Tactician-s-Forge/tree/main/website

That folder is the deployable source — `build.sh` takes the site files from
there and only the Set 19 data JSON from `app/src/main/assets/`. The icon
files (PNG/ICO) are NOT in the repo: the GitHub connector only pushes UTF-8
text, so they stay local (`~/workspace/tft-website/`, `/root/tft-website/`)
and are copied to the live site by `build.sh`/deploy. If the repo copy is
ever deployed on its own, the favicon/site icon will be missing (the header
logo falls back to a gold "T") until the icons are added.

## Auto-update (poller)

`poll.sh` runs from root's crontab every 5 minutes:

```
*/5 * * * * /root/tft-website/poll.sh >> /root/tft-website/update.log 2>&1
```

It checks the repo HEAD with `git ls-remote`. On a new commit it pulls the
repo, **syncs the checked-out `website/` into `/root/tft-website/`**
(except `firebase-config.js`, `assets/`, poller state, and `poll.sh`
itself — see `poll.sh` header), and runs `build.sh`, which copies the fresh `app/src/main/assets/`
Set 19 data into a staging dir, validates the JSON (must parse; sane
champion/item/augment counts) and the JS syntax, then atomically swaps the
staging dir into `/root/tft/` (previous version kept at `/root/tft.old/` for
rollback). If the build fails, the live site is untouched and the failure is
logged; that commit is not retried until a newer one appears. Every check
and deploy is logged to `/root/tft-website/update.log`.

> **DEPLOY GAP FIX 5 Dec 2026 (Phase 2):** `poll.sh` used to pull the repo
> and run `build.sh` — but `build.sh` rebuilds from `/root/tft-website/`,
> which the poller never updated, so a push "deployed" while the live site
> kept serving old files. The poller now rsyncs `website/` into the source
> dir (`--checksum --delete`, with the exclusions above) before building.
> The rsync quick check once skipped a changed file whose size and mtime
> happened to match (reproduced locally the same day), hence `--checksum`.
> A `poll.sh` change itself still needs a one-time manual copy to the VPS
> (a running script must not be replaced under its own feet).

### Verify a deploy (after any push)

```bash
# on the VPS:
bash /root/tft-website/poll.sh             # one poller pass (or wait ≤5 min for cron)
tail -20 /root/tft-website/update.log      # expect "website/ synced …" then "deployed <sha>"
# served files must match the local source, byte for byte:
for f in app.js style.css auth.js index.html data/set19_comps.json data/set19_guides.json; do
  echo "$f  $(sha256sum /root/tft/$f | cut -c1-12)  vs  $(curl -s https://js-tft.co.uk/$f | sha256sum | cut -c1-12)"
done
```
If a served SHA differs, the deploy did not land — check `update.log`
for a failed sync/build and that the Caddy `docker cp` step ran.

> **APPROVED + INSTALLED 5 Dec 2026 (Jordon: "Ensure the website updates
> with the github being live sync"):** cron `*/5 * * * *` in root's crontab,
> `poll.sh` + `build.sh` on the VPS. Two fixes landed with the install:
> (1) `poll.sh` takes a single-instance `flock` lock — on 5 Dec a manual
> run overlapping the 12:45 cron tick raced (both builds share
> `/root/tft.new` + `/root/tft`) and left `/root/tft` missing; the lock
> makes the second run log "another poller run in progress, skipping" and
> exit 0. (2) `build.sh` now `docker cp`s the swapped site into the Caddy
> container (`/srv/tft`) — the container has no host `/root` mount, so
> without this the poller would swap `/root/tft` and the served site would
> never change. The first live sync (commit `7472e32`, "sync cloud
> favourites and update hex board UI", pushed after the 09:34 push) deployed
> through the fixed path on 5 Dec.

## Phase 2 (5 Dec 2026) — ranked stats, Set 19 guides, tools, PWA

New pages (all hash routes, all in `app.js`):

- **Comps — real ranked stats:** every comp shows Avg Place, Win %, Top 4 %,
  Pick Rate, **Games (n)** and **trend** (avg-place change vs the last data
  update), with sort by each stat and an "Updated HH:MM · n games counted ·
  Community Data" line. Game counts come from the feeds' own places
  histograms (`fetch_comps.py` used to compute them and throw them away);
  guide-only comps with no cluster behind them carry null stats
  (`statsForming`) and show an honest "stats forming" state — never
  tier-derived placeholder numbers. **Not available:**
  the feeds publish no rank split (Diamond+/Platinum+) or day window
  (3/7/14 days), so no such filter exists — the Comps page says so instead
  of faking one.
- **Guides (`#/guides`):** Unlocks (all 32, condition + level requirement in
  Riot's words, from the patch 19.1 game files), Prismatic Quests (the five
  traits), Collab explainer, levelling guide (Fast 8 / Fast 9 / Standard /
  reroll + XP table + shop odds), econ/streaks + carousel priority. Data in
  `data/set19_guides.json`, validated by `build.sh` (32 unlocks, all names
  resolve to the catalog, no third-party site names).
- **Tools (`#/tools`):** roll calculator (level, gold, target unit/star,
  copies owned/out of pool — from the game's shop odds and pool sizes),
  item builder (pick 2 components → item + best holders from the catalog's
  suggested items), "what do I build with what I have". Only Set 19 items.
- **Player lookup (`#/player`):** built 5 Dec 2026 — search a Riot ID +
  region → rank/LP, last 20 ranked Set 19 placements, comps played and
  augments taken, rendered with the Set 19 catalog's own icons, via the
  server backend (`server/player_api.py`: official Riot API, server-side
  key, cached). **Not deployed yet and no key yet** — the backend needs
  its systemd service + Caddy `/api/` route on the VPS and a Riot API
  key; until then the page shows its "needs a Riot API key" notice and
  searches are saved locally as IDs. No key ever reaches the browser;
  the backend answers 503 `not_configured` / `rate_limited` cleanly.
- **Patch diffs + movers (on `#/patches`):** 19.1 + 19.1b buff/nerf list with
  before → after numbers (from Riot's own notes), trend movers since the
  last update, and a PBE-vs-LIVE diff table computed from the comp data.
  19.2 lands 15 Dec 2026; its notes appear automatically once published.
- **Per comp:** difficulty (from the guides), contestedness band derived
  from pick rate and labelled as such (the feeds carry no lobby count),
  pivot options derived from shared carry / shared core units, early + mid
  boards (already existed), and a prominent Share card (Copy Team Planner
  code + Copy share link).
- **PWA + speed:** `manifest.webmanifest` + `sw.js` cache the current
  patch's shell and data for offline use; "No ads, fast, works offline"
  note on Home/About. No ads, no Overwolf.
- **Augment tier list: deliberately not built.** The catalog carries no
  augment quality rating and no S/A/B grades are invented; the Guides page
  says so, each comp lists its augments, and the Augments browser shows
  full in-game text.
- **Android app overlay promotion: skipped** — Jordon said to leave the
  overlay alone.
- **Patch-notes scrub:** Riot's "3RD PARTY FRIENDS" link list (which names
  feed/tool sites) is dropped in `fetch_patch_notes.py`, and `build.sh`
  fails the build if any feed/tool site name ever appears in the notes —
  the site never shows a third-party feed name in visible text.

## Follow-ups (5 Dec 2026) — Browse Guides, mobile landscape, Guides layout, footer, Riot audit

- **Browse Guides (4th category):** `#/browse/guides` — same two-pane
  pattern as Champions / Items / Augments (list docks left, guide opens
  on the right, both scrollable, phone + desktop). Nine guides:
  Beginner, Econ & streaks, Levelling, Positioning, Unlocks, Prismatic
  Quests, Collab, Roll calculator & item builder, plus Patch diffs and
  Player lookup as plain page links. Beginner + Positioning are new,
  data-driven guides in `data/set19_guides.json` (6 sections each,
  grounded in the catalog's own counts: 94 champions, 47 traits, 82
  items, 216 augments by tier; board geometry from the site's own hex
  boards). `build.sh` asserts both guides exist with ≥4 sections.
  **#\/player is NOT a pane guide** — player lookup is owned by a
  separate builder; the hub only links to it and nothing here touches
  its data wiring.
- **Mobile landscape fix:** `@media (orientation: landscape) and
  (max-height: 500px)` at the end of `style.css` (overrides the portrait
  phone rules; portrait untouched). Comp detail goes two-column and the
  board is sized by viewport height (`.board` max-width from `100dvh`),
  so the whole board + Traits fit in one 844×390 viewport with the
  bottom nav clear. Homepage halves go side by side again at ~140px;
  the four Browse cards go in one row. Verified 844×390: board
  333×188px, fully visible, Traits heading right below it.
- **Guides page layout fix:** the hub cards were `<a class="card">` /
  `<button class="card">` with `.card` an inline element and
  `.meta-grid` only defined at ≥900px, so on phones the card boxes let
  their text escape and clip at the left edge. Fixed: `.card` is now
  `display:block` (width 100%) and `.meta-grid` is a real single-column
  grid on phones (two columns ≥900px). Verified 390×844: all cards
  full-width at x=14, no text clipped, no horizontal overflow.
  **Bug found by verification (fixed same day):** a blanket replace had
  turned `guideBackHtml`'s full-page branch into a call to itself, so
  `#/unlocks`, `#/tools`, `#/beginner`, `#/leveling`, `#/econ`,
  `#/quests` and `#/collab` stack-overflowed and stayed on "Loading…"
  (the Browse pane path, which takes the other branch, still worked —
  that is why it was missed at first). Fixed in `app.js`; all seven
  pages re-verified rendering on 390×844.
- **Portrait Browse fit (4 cards):** chooser banner min-height 84→64px
  so all four cards still fit on one 390×844 screen (last card bottom
  750 vs bottom nav at 786).
- **Footer links removed:** the home-page footer is now plain text
  only ("Unofficial companion — not endorsed by Riot Games. No ads ·
  fast · works offline once installed."). Reachability: Contact and
  Patches are on the bottom nav; Favourites is the header star; Guides /
  Unlocks / Tools / Player lookup are on the Guides hub (and Browse →
  Guides); About was only linked from the footer, so it is now linked
  from the top of the Contact page instead. Nothing is orphaned.
- **Riot audit (5 Dec 2026, against Riot's "Legal Jibber Jabber" fan
  content policy):** free non-commercial fan project, no paywall, no
  ads, no tracking scripts, no Riot logo used as the site's own branding
  (header/PWA mark is an original gold hex badge), no affiliation or
  endorsement claim (site calls itself "unofficial" everywhere), full
  patch notes reproduced with "Notes © Riot Games" + a link to Riot's
  own notes, Data Dragon credited on About, champion/item/augment art
  self-hosted. Two fixes: the About page now also carries the policy's
  required sentence ("created under Riot Games' 'Legal Jibber Jabber'
  policy using assets owned by Riot Games"); the donate block now says
  donations are voluntary, unlock nothing, and no Riot content is ever
  for sale (link unchanged: https://buymeacoffee.com/jsgamingg).
  Grey area flagged, not changed: the policy lists crowdfunded projects
  as commercial, while also permitting personal donations — the tip jar
  is personal support with no paywall and nothing for sale; keeping it
  is Jordon's call. Player lookup: no API key exists and no data is
  fetched, so there is no API-policy exposure yet; the separate lookup
  builder owns the key + backend.

## Profile (5 Dec 2026) — avatar, linked Riot ID, log out

- **Avatar opens the profile:** the top-right avatar (`#authBtn`,
  shows the signed-in user's initial, e.g. "J") now opens `#/profile`.
  Signed out it starts Google sign-in first, then opens the profile.
  Favourites are unaffected — they live on the separate star button.
- **Linked Riot ID (per-account, Firebase):** the profile lets a
  signed-in user save game name + tagline + region, stored as
  `users/{uid}/linkedAccount/profile` (`auth.js`: `getLinkedAccount` /
  `saveLinkedAccount` / `removeLinkedAccount`; validation game name
  3–16, tagline 3–5, one of the 17 platform regions). Never in local
  storage — it follows the account across devices and survives
  sign-out. Edit + two-tap Remove included.
- **Firestore rules (`firestore.rules`, repo root):** new
  `isValidLinkedAccount` + `match /users/{userId}/linkedAccount/{docId}`
  block — owner-only (`request.auth.uid == userId`), doc id must be
  `profile`, exact 6-field set, `createdAt` immutable on update.
  **DEPLOY NOTE: rules are NOT auto-deployed** — paste the file into
  the Firebase console (Firestore → Rules) and Publish; until then a
  profile save returns 403 and the page says so plainly.
- **Recent matches:** the profile calls the lookup backend's
  `GET /api/player?gameName&tagLine&region` (same endpoint + response
  shape as `#/player`, rendered with the same rank/match helpers, first
  5 matches) with a link into the full lookup page. It checks
  `/api/player/status` first so a missing backend reads as "backend
  isn't deployed yet", a backend without a key as "needs a Riot API
  key" — never as "no player found", and never invented data.
- **Log out:** a Log out button on the profile signs out of Firebase;
  the avatar reverts to the signed-out 👤, the profile flips back to
  its sign-in prompt, and the linked Riot ID stays in Firestore — sign
  back in and it is still there (that round trip is the proof it is
  per-account, not per-device).
- **Verification limits (sandbox):** the signed-out prompt, avatar
  tap → sign-in attempt, validator cases, and the matches "backend
  isn't deployed yet" state are all verified on 390×844. The live
  Google sign-in + save/reload + sign-out/sign-in round trip + live
  matches CANNOT run in the sandbox (interactive Google OAuth, and the
  backend has no key / isn't deployed) — they need Jordon on his phone
  once deployed.

## Google sign-in (Firebase)

**DONE 4 Dec 2026.** The project is `gen-lang-client-0508736528` (the long
`ai-studio-android-tacticia-…` value is the Firestore DATABASE ID — a named
database, region europe-west1 — not the project ID). Web app "TFT's Helper
Web" is registered, the Google provider was already Enabled, authorized
domains `77-216-194-130.nip.io` and `js-tft.co.uk` added, and the real
config is filled in `firebase-config.js` (with `databaseId` set to the named
database).

Web equivalent of the app's `GoogleAuthHelper` (Firebase Auth + Google
provider), against the SAME project as the app, so the same Google account
works on app and website.

- Sign-in tries `signInWithPopup` first (reliable under modern
  third-party cookie blocking on custom domains), falling back to
  `signInWithRedirect` if popups are blocked, via the Firebase JS SDK
  loaded from Google's CDN only when configured.
- **Login sticks (fixed 5 Dec 2026):** `auth.js` sets
  `browserLocalPersistence` explicitly at boot and again before every
  sign-in (never relies on the SDK default), and the auth button shows a
  "Restoring session…" state until `onAuthStateChanged` first fires — so
  it never flashes signed-out while the saved session restores on a slow
  phone. Combined with the nip.io → js-tft.co.uk redirect above, there is
  exactly one login origin.
- Signed-out users keep local-only favourites (like the app's Guest Mode).
- On sign-in, **comp** favourites merge both ways with Firestore
  `users/{uid}/favorites` in the exact `FavoriteCompDoc` shape the app's
  `firestore.rules` allows (owner-only; strict field validation).
- Champion / item / augment favourites sync via
  `users/{uid}/favouriteItems/{kind}_{name}`
  (`{userId, kind, name, createdAt, updatedAt}`, kind one of
  champs/items/augments), merging both ways on sign-in with local
  fallback. **RULES CHANGE NEEDED:** the current `firestore.rules` has
  no `favouriteItems` block, so until the block below is added and
  published in the Firebase console those favourites stay local-only
  (the site says so) — comp favourites are unaffected. Owner deletes
  for `favorites`, `preferences`, `tracked_players` and `linkedAccount`
  are already allowed by the current rules, so account deletion works
  for those today.

  ```
  match /users/{userId}/favouriteItems/{docId} {
    allow get, list, delete: if isOwner(userId);
    allow create, update: if isOwner(userId) &&
      incoming().keys().hasOnly(['userId','kind','name','createdAt','updatedAt']) &&
      incoming().userId == userId &&
      incoming().kind in ['champs','items','augments'] &&
      incoming().name is string && incoming().name.size() >= 1 &&
      incoming().name.size() <= 120 &&
      isValidTimestamp(incoming().createdAt) &&
      isValidTimestamp(incoming().updatedAt);
  }
  ```
- Web-written comp docs use the exact Android `HexUnitPlacement.encode()`
  format (`"UnitName@row,col@Item1,Item2,Item3"`, carry first, max 10) so
  web-saved favourites render natively on the app's hex board AND floating
  overlay; updating a favourite preserves the `pinnedToOverlay` state the
  app set. Cloud favourites are matched to web comps by exact id, then by
  source-prefix-stripped key, then by environment + title, so app-saved
  and web-saved favourites for the same comp merge instead of duplicating.
  (5 Dec 2026: the local copy had drifted to a simpler sync that wrote a
  different hex format and skipped the matching — it was replaced with
  the repo HEAD version plus the login-stick fix above; the diff vs HEAD
  is only the persistence / restoring-state additions.)
- If `firebase-config.js` is still a placeholder, the sign-in button shows
  "Google sign-in isn't set up yet" — never a broken error.

## Patch 19.2 readiness (6 Dec 2026)

- **Go-live gate:** 19.2 is scheduled for 15 Dec 2026. Patch notes
  publishing early must not flip the LIVE label: `fetch_patch_notes.py`,
  `fetch_comps.py` and `app.js` all gate the LIVE patch on the scheduled
  go-live date (`PATCH_GO_LIVE`). Unknown patch data shows "patch
  unknown" — there is no hardcoded 19.1 fallback.
- **Catalogue text refresh:** `fetch_catalog.py` no longer no-ops within
  Set 19 — it refreshes ability/item/augment/trait text for existing
  entries (icons, counts and entry sets preserved), and `build.sh`
  prefers the local catalogue when that refresh is newer than the repo
  asset.
- **Parameterised build assertions:** exact trait breakpoints, the
  40 Collab groups, the 32 unlocks and 19.1b patch diffs are asserted
  only for 19.1 data; a correct 19.2 update is validated structurally
  (coverage, resolution, sane ranges) instead of hard-failing.
- **Staleness:** fetch failures log `ALARM:` in `build.sh` /
  `refresh_comps.sh`, `build.sh` serves `data/refresh_status.json`, and
  the site banners comp data older than 2 hours (or a failed refresh)
  as possibly out of date. Trend/movers show an honest "still forming"
  empty state when there is no measured movement.
- **Service worker:** cache version is derived from a hash of the built
  shell+data (`__BUILD_HASH__` substituted by `build.sh`) — never
  hand-bumped.
- **Checks:** `python3 check_website.py .` runs offline (forbidden
  source/feed names, email/assembled-email guard, placeholder-stat
  guard, unlock-count consistency, service-worker version, SEO files,
  catalog-version hashes) and `build.sh` runs it on the staged build.
  `catalog_version.json` hashes are canonical for the catalogue
  (sourceUrl dropped, icon paths reduced to file names) so the version
  file matches both the source and served copies.
- **SEO:** canonical/Open Graph/Twitter meta in `index.html`, plus
  `robots.txt` and `sitemap.xml` (hash routes listed).

## Features bundle (6 Dec 2026) — team builder, comp finder, calculators

- **Team builder (`#/builder`):** pick champions (search + cost/trait
  filters), place them on the 4×7 hex board (tap a unit to select, tap an
  empty hex to move; a champion already on the board is selected, never
  duplicated), set 1–3 stars, attach up to 3 catalogue items per unit.
  Live trait counts with breakpoints from `data/set19_trait_details.json`
  (K/DA counts total star levels; emblem holders count towards the
  emblem's trait per the item text; Collab shows the best-matching
  possible preset group, never as guaranteed; Prismatic tiers are not
  marked active from count alone). Board cost + copies cost (3 copies
  per star-up, labelled). Named teams save to localStorage, the draft
  board persists locally, and share links encode the whole board in the
  URL hash (`#/builder/<payload>`). Team Planner code import/export uses
  the existing `02` + 10×3-hex + `TFTSet19` format and the
  `data/teamplanner_codes.json` table `fetch_comps.py` writes (same
  match/alias rules; champions missing from the table or beyond the
  10-slot code are named as left out). `build.sh` now stages that file
  and `check_website.py` fails if it is missing, malformed, or any
  catalogue champion has no code. Comp pages link in via
  `#/builder/comp/<id>` (and `/early` for the early board).
- **Comp finder (`#/finder`):** tick owned units/items/augments/traits;
  the current environment's comps rank by plain overlap (units, then
  board items, augments, listed traits) with match reasons and
  still-needed units. No hidden score. PBE augment absence is stated
  when the data has no augment lists.
- **Calculators (`#/tools`):** DPS and tank effective-health from
  visitor-entered base stats (the catalogue carries no per-champion
  combat stats, so starting values are labelled examples) plus item
  stat lines summed from the catalogue; augment odds are exact
  hypergeometric per offer from catalogue pool sizes by tier, with
  slots/refreshes/already-out inputs and assumptions labelled.
- **Comp variants:** comp detail gains "Variants & alternatives" —
  catalogue suggested items where they differ from the board, builder
  links for the board/early board, and an honest note that the data
  carries one hex board per comp (early/transition lists and pivot
  comps by shared core units were already shown). Nothing invented.
- **Links:** home tool cards, Browse nav links, comps-page links and
  Guides hub cards point at builder/finder/calculators; sitemap lists
  `#/builder` and `#/finder`.

## Public URL

The site is public by design: the Caddy routes have no auth, and every
page + data file loads with no sign-in. Google sign-in is strictly optional,
only for syncing that person's own favourites. Live at https://js-tft.co.uk
(registered 4 Dec 2026, Cloudflare Registrar, $5.30/yr, auto-renew on).

## Rebuild / update manually

```bash
# on the VPS, after the approval note above is cleared:
bash /root/tft-website/build.sh            # rebuild + redeploy from current repo clone
bash /root/tft-website/poll.sh             # one poller pass (check + rebuild if needed)
tail -50 /root/tft-website/update.log      # what the poller has done
```
