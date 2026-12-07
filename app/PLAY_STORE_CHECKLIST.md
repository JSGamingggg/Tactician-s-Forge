# Google Play readiness — Tactician's Forge

Status 7 Dec 2026: **not submitted, not ready to submit.** This is the
preparation list only. Nothing here authorises publishing, spending, or
making the GitHub repository private.

## Blockers (must clear first)

1. **Riot production API key / licence approval.** The production
   application is pending. Do not publish on Play, monetise, or present
   the app as an approved Riot product until Riot approves it and the
   product terms (free tier, transformative content, no betting, no
   Riot trademarks in name/domain) are met. Aggregate stats and player
   lookup also wait for that approval.
2. **Google Play developer account:** one-off US$25 registration fee.
   This is Jordon's spend decision; do not pay without his explicit
   approval. Identity verification will also be required by Google.
3. **Play build flavour:** strip `REQUEST_INSTALL_PACKAGES` and disable
   the GitHub APK self-updater in the Play build; route updates to
   Google Play. Review `SYSTEM_ALERT_WINDOW` /
   `FOREGROUND_SERVICE_SPECIAL_USE` overlay declarations and prepare a
   demo video if Play asks.
4. **Signed release AAB:** Play requires an Android App Bundle signed
   with an upload key, enrolled in Play App Signing. Keep the keystore
   backed up privately; losing it blocks updates.
5. **Target API level:** confirm compile/target SDK meets Play's
   current requirement at submission time (targetSdk 36 in the repo at
   last check).

## Store listing preparation

- Privacy policy URL: https://js-tft.co.uk/#/privacy (live, no
  accounts, no data collected — keep in sync with the build).
- Data safety form: declare **no data collected**, per
  `PLAY_DATA_SAFETY.md`; re-verify against the exact AAB merged
  manifest and bundled SDKs before submitting.
- Assets: 512x512 icon, 1024x500 feature graphic, phone screenshots
  (Meta comps, hex board, tiers, patches, about), short + full
  description with the unofficial-companion disclaimer, no Riot logos
  as branding, no source/feed names, no personal email/address.
- Content rating questionnaire, target audience, ads declaration
  (no ads), app access (no login needed), news/finance/health
  declarations as applicable.
- Closed testing track first; check overlay permission flow, update
  flow, offline cache and sync on a real device before production.

## After Play launch: making GitHub private

Jordon's plan is Play first, then make the repository private so the
code cannot be copied. Order matters:

1. Ship on Play and confirm Play updates work end to end.
2. Migrate the in-app updater fully to Play; the GitHub-releases
   updater and public release assets stop working once the repo is
   private, so no installed build may depend on them.
3. Confirm the website deploy pipeline (VPS poller pulling the repo)
   still works with a private repo — it will need authenticated
   access (deploy key/token held server-side only), or move deploys to
   a private mirror/CI artefact before flipping visibility.
4. Only then make the repository private. Note forks/clones made while
   public cannot be recalled; the proprietary licence and copyright
   notices remain the legal protection for those.
