# Tactician's Forge — website

Unofficial companion for Teamfight Tactics, rebuilt as a website from Jordon's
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
  The catalog itself carries no augment quality rating (fields are
  bonus/id/name/tier/tierlist, and the undocumented `tierlist` 1–4
  number does not behave like a quality scale) — the S/A/B/C grades on
  this site come from the Forge editorial tier list in
  `data/augment_tiers.json` (see "Augment tier list" below), never
  from the catalog's `tierlist` field and never from stats.
- **Champion tier list (`#/tierlist`, 9 Dec 2026)** — every champion in
  S/A/B/C/X rows (plus "Not in a listed comp"), tier = highest tier of
  the comps it appears in, following the LIVE/PBE toggle; linked from
  Home and Champions. Items page gained a **recipe quick-view**: tap a
  component to list everything it builds into with the partner
  component. Team-builder share links use the native share sheet where
  available (copy fallback) and the app now copies/imports the same
  full `https://js-tft.co.uk/#/builder/…` link.

- **Proof-approved upgrades (20 Dec 2026, Jordon approved)** — one bottom
  nav (Home / Comps / Search / Browse / Saved; floating Search/Discord/
  Favourites bar removed, Discord on About/footer, full Riot legal footer
  on every page); Home top search + freshness badges (LIVE/PBE patch,
  updated-ago, games) + Best comps / What do I play? + 2x2 tiles
  (Builder/Browse/Unlocks/Patch) + top comp with honest sample label;
  Comps search + 4 tier chips with the rest behind Filters (active count),
  4-stat cards, in-comp buff/nerf chips from the latest listed patch diff
  only, 🔓 locked units, one Match-sample/Calculated label, empty-state
  clear-filters; comp detail unlock path in every comp (exact quest +
  level gate or no gate, Riot fact; pre-unlock opener plan, Curated),
  Mirror / Carry-left / Carry-right hex variants with plain-English
  why-here reasons, honest-numbers block (Match sample / Calculated /
  Curated / Riot fact; augments carry no win-rates — none invented),
  Team Planner champions-only label; finder why-it-fits, component→item
  fit, contested/pivot and unlock warnings, no fake win %; builder
  plain-English warnings (locked/level-gate/adjacency/front-back line)
  and paste-to-import of planner code OR share link (share image already
  existed); search type chips + 🔓 badges + empty clear; offline banner
  names saved patch/date; 48px minimum tap targets. Android app mirrors
  these natively (patch page stays website-only per earlier decision).
  No accounts/sign-in/contact/ads/analytics added; source notes and
  email stay hidden; own comp/tier data stays parked pending Riot.
- **Smart hex boards (18 Dec 2026)** — comp boards are placed by a
  deterministic trait/unit-aware algorithm in `fetch_comps.py`
  (`place_hexes`): tanks front-centre, bruisers front edge/second row,
  melee and divers second-row flanks, ranged carries back corner,
  supports/enchanters beside the carry. Trait positioning effects from
  the set's own trait text are honoured (Beach Pop adjacency cluster,
  Choreographer front/back halves, Emo isolation, Manager spotlight
  ally, Melodic Heart proximity, vertical-trait clustering). The app
  syncs the same comp data, so boards are identical on website and APK.
  Regression checks: `python3 test_smart_hex.py`.
- **Comps** — full meta comp lists, LIVE and PBE, with tiers, hex boards,
  level guides, early/final boards, augments, carousel and tips (see Comps)
- **Stage boards on comp pages (Lane W3, 31 Dec 2026)** — the comp detail
  Board zone leads with an **Early / Mid / Final** switcher (Final by
  default; the Mirror / Carry-left / Carry-right side variants stay on
  Final). `fetch_comps.py` emits a positioned `stageBoards` board per
  comp: the Early board is the comp's own early unit list (items/stars
  verbatim) and the Mid board is its level guide's second-stage units
  (items/stars from the final board), both placed by the same
  `place_hexes` smart placement as the final board and labelled
  Calculated. Under each stage board sits that stage's own level-guide
  guidance (label, timing, tip, unit list) — no guidance text is
  invented. Until a refreshed comps file lands, `app.js` derives the
  stage boards from the final board's positions and names any stage
  unit it cannot place rather than inventing a hex for it.
  `check_website.py` validates stage-board positions, cell clashes and
  unit sets when the data carries them.
- **Data-trust layer (16 Dec 2026)** — every comp/tier surface (comp cards
  and detail, champion tier list, Champions, comp finder, early boards,
  favourites, search, movers, PBE-vs-LIVE diff, overlay, SEO comp pages,
  and the Android app equivalents) labels patch, environment, sample size
  with a disclosed band (large 10,000+ games / moderate 1,000–9,999 /
  small 100–999 / very small under 100) and the data's last-change date
  and time. Avg/top-4/win/pick show wherever a tier shows. The data
  carries no rank band, so the methodology note says none is shown; feed
  names stay hidden. Comps gained a minimum-sample filter (any / 100+ /
  1,000+ / 10,000+ games) on website and app.
- **Comp overlay (15 Dec 2026)** — the ⧉ Overlay button on a comp opens
  a standalone pop-out window (`overlay.html?comp=<id>`, ~420×640,
  resizable, size/position remembered on the device) on desktop and
  from the installed PWA, so closing the main site tab/window does
  not close it — only closing that window or the whole browser does.
  iOS Safari tabs and phone browsers get the in-page floating window
  instead (Apple gives a tab no way to outlive itself); a blocked
  popup falls back to in-page. Same comp data, auto-refreshing.
  Document Picture-in-Picture was dropped: it dies with its opener.
- **Patches** — LIVE 19.1 / NEXT 19.2 / PBE 19.2-PBE cards with the **full
  official patch notes rendered inline** under each card (expandable), plus
  the Riot source link (see Patch notes)
- **Contact** — page removed entirely 7 Dec 2026 (zero personal
  data). A Discord invite link appears on the About page/footer only
  when `DISCORD_INVITE_URL` in `app.js` is set by Jordon; contact
  then happens on Discord under Discord's terms. No email address is
  assembled or exposed anywhere in served code. No donations or tip
  jar are solicited (removed
  7 Dec 2026 — monetisation is only permitted for an
  Approved/Acknowledged Riot API product, and approval is pending).
- **Favourites** — star anything (comps, champions, items, augments);
  saved in the browser (localStorage) on this device only. There are
  no user accounts (removed 7 Dec 2026 — see "Accounts removed"
  below), so favourites do not follow a visitor to another device.
- **Device data controls** — the favourites page offers "Clear data
  on this device" (favourites, saved searches, saved Riot ID, builder
  boards and finder choices stored in this browser).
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
  S ≤ 4.15, A ≤ 4.42, B ≤ 4.68, else C. A guide tier of X means
  UNRATED (no ranked games behind the guide yet): it is shown as
  UNRATED on guide-only "stats forming" comps and never averaged into
  a merged comp — a comp with real stats takes the tier its avg earns
  (fix 18 Dec 2026: avg 4.73 / 1,719 games was showing X-TIER).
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
  changing — and each rebuild is ~80s. **Propagation:** when a rebuild
  deploys new data, `build.sh` runs `publish_catalog_ping.py`, which
  bumps `data/catalog_version.json`; open website pages poll that file
  every 60s (and on tab-visible) and re-render with no reload (see
  "Shared source of truth + instant updates" below).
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
- **Propagation (polling only since 7 Dec 2026):**
  `publish_catalog_ping.py` (run by `build.sh` on every build) bumps
  `data/catalog_version.json` when the data changed. The website
  (`app.js` live updates) polls that file every 60s and on
  tab-visible; a new version re-fetches the data, verifies its
  SHA-256, and re-renders with no reload. A catalog change
  (champion/item/augment data — icons ship with the build) shows a
  reload banner on the website instead of applying silently.
  Detection latency is the 5-min refresh tick; propagation to open
  pages is ≤60s via polling. The script makes no network calls; its
  old `--push-only` flag is a no-op so an older server refresh script
  cannot break before it is updated.
- **Firestore rules are moot for the website:** accounts were removed
  7 Dec 2026 (see below), so the website no longer reads or writes
  Firestore at all — no sign-in, no synced favourites, no catalog
  ping. `firestore.rules` (repo root) is not touched by the website
  and nothing needs publishing in any console for the site to work.
  (The Android app is a separate surface.)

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

Patch notes are re-checked every 5 minutes by `refresh_comps.sh`
(the same cron tick as comps), so a newly published LIVE or PBE article
lands within about 5 minutes plus the open-page 60s poll. When new notes
publish, the website shows a banner and a dot on the Patches nav item
until viewed/dismissed (seen keys in localStorage on that device only;
first visit seeds silently), and visitors who tap "Notify me" on the
Patches page and grant browser permission also get a browser
notification while the site/installed PWA is open — there is no account,
no push server and no stored subscription. The Android app's
15-minute PatchMonitorWorker posts a phone notification when official
notes newly publish (including LIVE notes published before go-live,
without flipping the LIVE label early), subject to the Android
notification permission and the in-app patch/PBE alert toggles.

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
| `overlay.html` | Standalone comp overlay window (pop-out; same `app.js`/`style.css`) |
| `style.css` | Theme + desktop website layout |
| `app.js` | All views, routing, data lookups |
| `make_browse_banners.py` | Builds the Browse Items/Augments banner images from self-hosted icons into `assets/home/` |
| `publish_catalog_ping.py` | Writes `data/catalog_version.json` when the data changes (open pages poll it every 60s; no network calls) |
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
  **One origin (5 Dec 2026):** the nip.io `/tft/*` routes
  `redir https://js-tft.co.uk{uri} permanent` instead of serving the
  site, so there is exactly one copy of the site (and one set of
  device-saved favourites/settings) at js-tft.co.uk. Only `/tft/`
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
(except `assets/`, poller state, and `poll.sh` itself — see `poll.sh`
header), and runs `build.sh`, which copies the fresh `app/src/main/assets/`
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
for f in app.js style.css index.html sw.js data/set19_comps.json data/set19_guides.json; do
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
- **Item combination explorer (31 Dec 2026):** `#/itemexplorer` is the
  first-class, icon-first form of the Items-page recipe quick-view (which
  still exists, now icon-based, on the Items page and in Browse → Items).
  Two entry points: tap a component to see everything it builds into with
  the partner component, or tap a completed item to see its two components
  plus a short best-use tag. Best-use guidance lives in
  `data/item_best_use.json` — the Forge's own editorial judgement (which
  kinds of comps/carries want the item), written from each item's effect
  text, labelled "Forge editorial item guide — our judgement, not stats";
  NO win rates, percentages or performance numbers for items. Keyed by
  item name, the catalog's own item identifier (catalog items carry no
  numeric id). Shown in the explorer, the quick-view rows and the item
  detail sheet. `check_website.py` fails the build if any craftable item
  is missing, a tag is off-vocabulary, or any stat-like field or number
  appears.
- **Unit ↔ item cross-lookup (31 Dec 2026):** `#/crosslookup` (deep links
  `#/crosslookup/unit/<name>` and `#/crosslookup/item/<name>`) is the full
  form of the two summaries the detail sheets truncate (champion sheet:
  top 6 played items; item sheet: top 8 holders, neither grouped by
  comp). Pick a unit → its catalogue suggested items, EVERY item played
  on it across the listed comps with board counts, and the comps it
  appears in with the items it holds in each. Pick an item → EVERY unit
  holding it with board counts, its Forge best-use tags, and the comps
  that play it grouped by comp with their holders. Aggregated live at
  render time from `playedInComps()` over the currently loaded
  `data/set19_comps.json` boards — no new data file, nothing keyed by
  comp id in stored data (ids are read from the loaded comps, so the
  5-minute comp refresh can rotate them freely). Counts are labelled
  exactly as the sheets label them: counts of the site's own listed
  comp boards, not performance stats; NO win rates. Linked from the
  Champions page, the Items browser, the item combination explorer and
  both detail-sheet summaries. `check_website.py` fails the build if
  the route, the comp-grouping helpers, the sheet deep links or the
  honesty label disappear, or if the render ever switches to the
  truncated `topCounts()` summaries.
- **Augment tier list (31 Dec 2026):** `data/augment_tiers.json` is the
  ratings source the catalog never carried — the Forge's own editorial
  judgement (S/A/B/C + playstyle tags + flexible/comp-specific), rated
  from each augment's actual effect text, relative to its rarity.
  Labelled everywhere as "Forge editorial tier list — our judgement,
  not win-rate stats"; NO win/pick rates or any performance numbers for
  augments. Shown as badges/tags in the Augments browser and detail
  sheets, and as a grouped tier-list view at `#/augtierlist` with
  rarity + tag filters. `check_website.py` fails the build if any
  catalog augment is missing, a tier/tag is off-vocabulary, or any
  non-editorial (stat-like) field appears. The JSON is plain
  id-keyed so the Android app can consume it unchanged.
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

## Accounts removed (7 Dec 2026)

Jordon: "Remove accounts then so we dont need to pay ICO". The website
no longer has user accounts of any kind:

- **Gone:** the header avatar/sign-in button, `auth.js`,
  `firebase-config.js`, the `#/profile` page (old links redirect to
  `#/player`), cloud-synced favourites, the per-account linked Riot
  ID, account deletion, and the Firestore catalog ping + live
  listener. `build.sh` neither requires nor stages the account files,
  so even a stale copy left in a source tree is never served;
  `publish_catalog_ping.py` only writes `data/catalog_version.json`
  (open pages poll it every 60s) and makes no network calls;
  `refresh_comps.sh` no longer retries any push. `check_website.py`
  fails the build if any account remnant reappears in served files
  or the build scripts, or if the privacy/terms text stops matching
  this reality.
- **Kept, device-only:** favourites (comps/champions/items/augments)
  in localStorage exactly as before, plus a "Save my Riot ID" card on
  the player-lookup page (`#/player`) storing game name + tagline +
  region in localStorage with the same validation as the old form,
  one-tap lookup, edit and two-tap remove. "Clear data on this
  device" lives on the favourites page and clears favourites, saved
  searches, the saved Riot ID, builder boards and finder choices.
- **Privacy/terms** were rewritten to match: no user accounts, no
  contact form, player lookup disabled (searches never leave the
  device), local storage + service-worker cache on the device, no
  access logs with IP addresses, takedown via registrar/host abuse
  routes, unofficial disclaimer. Zero personal-data processing so
  no ICO fee position is needed; re-enabling lookup/contact needs
  that decision revisited first.
- **Firestore rules are moot for the website** — nothing to publish
  in any console for the site. The Android app is a separate surface
  and is not covered by this change.
- **Deploy note:** `poll.sh` no longer excludes the old config file
  from its rsync, so a future manual copy of `poll.sh` to the VPS
  also cleans the stale source copy; until then the old poller keeps
  it in the source dir but `build.sh` never stages or serves it.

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

The site is public by design: the Caddy routes have no auth, every
page + data file loads with no sign-in, and there are no user
accounts at all (removed 7 Dec 2026). Live at https://js-tft.co.uk
(registered 4 Dec 2026, Cloudflare Registrar, $5.30/yr, auto-renew on).

## Rebuild / update manually

```bash
# on the VPS, after the approval note above is cleared:
bash /root/tft-website/build.sh            # rebuild + redeploy from current repo clone
bash /root/tft-website/poll.sh             # one poller pass (check + rebuild if needed)
tail -50 /root/tft-website/update.log      # what the poller has done
```

## Feature bundle (15 Dec 2026) — SEO pages, personal bundle, daily game

Approved by Jordon 15 Dec 2026 (feature-gap items 8, 9, 10):

- **SEO static pages (website-only, like `patch.html`):** `generate_seo_pages.py`
  runs in `build.sh` on the staged data and writes `comps/<slug>.html`,
  `champions/<slug>.html`, `items/<slug>.html` plus index pages and a full
  `sitemap.xml` (static pages + hash routes). Each page has meta description,
  canonical, Open Graph/Twitter and JSON-LD, links into the app, and renders
  only existing data — no source notes, stats-forming comps say so. Regenerated
  on every build/refresh, so pages track the live meta.
- **Personal bundle:** favourite patch diffs (Patches + Favourites: patch
  changes naming favourited entities or units/items/augments/traits on
  favourited comps, plus favourite comps' current tier/stats/trend);
  component slam helper in Tools (component counts, slam-now ranked by
  favourite-comp then listed-comp board counts, one-away list); lite
  best-in-slot on champion/item sheets labelled "played in current comps"
  (board counts, not performance stats); playstyle (derived from the comp's
  own playstyle label) and difficulty (only where stated, plus "not stated")
  filters on Comps; early-game stage boards at `#/early` (Stage 2 opener,
  Stage 3/4 cumulative level-guide additions).
- **Daily game + tier builder + export/import:** `#/daily` has two modes
  (champion; item), six guesses, local streak/best and copyable share
  text — answer derived deterministically from the date and set catalogue, no
  backend. `#/tierbuilder` builds S–D lists for champions/items/augments,
  saved on-device, shareable as a link or a PNG image. Favourites page exports
  favourites, saved boards and tier lists as a `TF1.` code or JSON file and
  imports by merging (unknown/current-set-stale entries skipped). No accounts,
  no analytics, nothing uploaded.
