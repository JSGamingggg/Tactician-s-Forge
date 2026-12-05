# TFT's Helper — website

Unofficial Teamfight Tactics companion, rebuilt as a website from Jordon's
**Tactician's Forge** Android app (repo: https://github.com/JSGamingggg/Tactician-s-Forge).
The APK itself is native Kotlin/Compose and can't convert to a website — this
is a web rebuild using the app's own data and look (dark navy, gold + teal,
tier pills, stat strips, champion detail sheets), laid out as a proper
desktop website (top nav, full-width pages) rather than a mobile-app UI.

## What it includes

- **Meta (home)** — Set 19 "Prismatic Tour" LIVE snapshot (patch 19.1, Data
  Dragon 16.23.1), hero banner, live + PBE comp counts
- **Champions** — Set 19 champions grouped by cost, with search, cost +
  trait filters; tap a champion for the detail sheet (ability, traits,
  suggested items)
- **Items / Augments / Traits** — browsable lists with detail sheets
- **Comps** — full meta comp lists, LIVE and PBE, with tiers, hex boards,
  level guides, early/final boards, augments, carousel and tips (see Comps)
- **Patches** — LIVE 19.1 / PBE 19.2-PBE status, link to Riot's patch notes
- **Favorites** — star anything; saved in the browser (localStorage).
  Signed-in users also sync **comp** favorites with the app (see Sign-in
  below).
- **LIVE / PBE toggle** — the same environment switch the app has on its
  comps, champion and patches screens. The app uses one Set 19 catalog for
  both environments, so champions/items/augments/traits are identical in
  both; only comps and patches differ.
- **Desktop website layout**, still fully responsive on phones. No install,
  no account needed to browse anything.

## Comps

`fetch_comps.py` builds `data/set19_comps.json` from the same sources the
Android app uses, merged the same way the app does
(`HybridMetaCompsMerger`):

- **LIVE** — TFT Academy curated guides
  (`tftacademy.com/api/tierlist/comps?set=19`, public & non-archived only)
  + MetaTFT real-time stat clusters
  (`api-hc.metatft.com/tft-comps-api/comps_data` + `comps_stats`, min 15
  games). Guides that match a cluster get its stats and a reconciled tier
  ("MetaTFT + TFTAcademy"); unmatched clusters are added as "MetaTFT Live
  Data". Tier from average placement: S ≤ 4.15, A ≤ 4.42, B ≤ 4.68, else C.
- **PBE** — MetaTFT PBE clusters (`?queue=pbe`, min 5 games). The PBE feed
  returns the same boards as LIVE but with PBE-game stats, so PBE comps
  share LIVE's boards with different numbers — that is what the feed
  returns, and the site says so on the PBE page. Mobalytics PBE guides are
  the app's other PBE source, but Mobalytics blocks this server
  (Cloudflare 403), so PBE is MetaTFT clusters only for now.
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
| `index.html` | Page shell, header, top + bottom nav |
| `style.css` | Theme + desktop website layout |
| `app.js` | All views, routing, data lookups |
| `auth.js` | Google sign-in + Firestore favorites sync |
| `firebase-config.js` | Firebase web app config (live values filled in) |
| `data/set19_pbe_catalog_preload.json` | Live Set 19 data, copied from the app repo's `app/src/main/assets/` (the filename still says "pbe" — repo asset name — but the content is the live Set 19 data) |
| `data/set19_comps.json` | LIVE + PBE meta comps, built by `fetch_comps.py` (committed so builds work offline) |
| `fetch_comps.py` | Fetches TFT Academy + MetaTFT comps, merges them like the app, writes `data/set19_comps.json` |
| `icon-192.png`, `icon-512.png`, `apple-touch-icon.png`, `favicon.ico` | Site icon, extracted from the APK's launcher icon |
| `build.sh` | Build + validate + atomic deploy (see below) |
| `localize_images.py` | Downloads the data's icons into `assets/` and rewrites the data JSON to same-origin paths (see Speed) |
| `assets/` | Self-hosted champion/trait/item/augment icons (401 files, ~4.4 MB). **NOT in the git repo** — binary files can't go through the snapshot push, so `build.sh` downloads any missing icons into this cache at build time |
| `poll.sh` | 5-minute auto-update poller (see below — NOT installed) |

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

- **LIVE** at https://js-tft.co.uk (and https://77-216-194-130.nip.io/tft/)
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
repo and runs `build.sh`, which copies the fresh `app/src/main/assets/`
Set 19 data into a staging dir, validates the JSON (must parse; sane
champion/item/augment counts) and the JS syntax, then atomically swaps the
staging dir into `/root/tft/` (previous version kept at `/root/tft.old/` for
rollback). If the build fails, the live site is untouched and the failure is
logged; that commit is not retried until a newer one appears. Every check
and deploy is logged to `/root/tft-website/update.log`.

> **APPROVAL NOTE (4 Dec 2026):** the poller clones/pulls the GitHub repo.
> A system execution-risk check flagged the repo content, so the poller must
> NOT be installed and no repo polling run until Jordon approves that
> separately. The website files were pushed to the repo on 5 Dec 2026 so
> the sync is ready when he does; nothing on the VPS has been changed
> except the deploys themselves.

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

- Sign-in uses `signInWithRedirect` (phone-friendly) via the Firebase JS SDK
  loaded from Google's CDN only when configured.
- Signed-out users keep local-only favorites (like the app's Guest Mode).
- On sign-in, **comp** favorites merge both ways with Firestore
  `users/{uid}/favorites` in the exact `FavoriteCompDoc` shape the app's
  `firestore.rules` allows (owner-only; strict field validation). Champion /
  item / augment favorites stay local-only — the rules have no collection
  for them.
- Web-written comp docs use `"boardIndex:UnitName"` hex position strings
  (rules-valid); the app lists them fine, but its overlay-pin decoder may
  not understand web-written positions, so `pinnedToOverlay` is always
  false for web-saved comps.
- If `firebase-config.js` is still a placeholder, the sign-in button shows
  "Google sign-in isn't set up yet" — never a broken error.

## Public URL

The site is public by design: the Caddy routes have no auth, and every
page + data file loads with no sign-in. Google sign-in is strictly optional,
only for syncing that person's own favorites. Live at https://js-tft.co.uk
(registered 4 Dec 2026, Cloudflare Registrar, $5.30/yr, auto-renew on).

## Rebuild / update manually

```bash
# on the VPS, after the approval note above is cleared:
bash /root/tft-website/build.sh            # rebuild + redeploy from current repo clone
bash /root/tft-website/poll.sh             # one poller pass (check + rebuild if needed)
tail -50 /root/tft-website/update.log      # what the poller has done
```
