<p align="center">
  <img src="website/icon-512.png" alt="Tactician's Forge logo" width="160" />
</p>

<h1 align="center">Tactician's Forge</h1>

<p align="center">
  <strong>An unofficial companion for Teamfight Tactics</strong><br />
  Meta comps, team builder, comp finder and full champion, item and augment
  reference — on the web and Android, with no account and no tracking.
</p>

<p align="center">
  <a href="https://github.com/JSGamingggg/Tactician-s-Forge/actions/workflows/build-apk.yml">
    <img src="https://github.com/JSGamingggg/Tactician-s-Forge/actions/workflows/build-apk.yml/badge.svg" alt="Build Android APK status" />
  </a>
  <a href="https://js-tft.co.uk">
    <img src="https://img.shields.io/badge/website-js--tft.co.uk-0b7285" alt="Website" />
  </a>
  <a href="https://discord.gg/umsXNkMbSe">
    <img src="https://img.shields.io/badge/Discord-join%20the%20community-5865F2" alt="Discord" />
  </a>
  <img src="https://img.shields.io/badge/platform-Web%20%7C%20Android-2f9e44" alt="Platforms: Web and Android" />
</p>

<p align="center">
  <a href="https://js-tft.co.uk"><strong>🌐 Open the website</strong></a>
  ·
  <a href="https://discord.gg/umsXNkMbSe"><strong>💬 Join the Discord</strong></a>
  ·
  <a href="https://github.com/JSGamingggg/Tactician-s-Forge/releases"><strong>📱 Android releases</strong></a>
</p>

---

## About

Tactician's Forge helps you plan and learn Teamfight Tactics: browse the
current meta, build your own boards, and look up any champion, item, augment
or trait in seconds. It runs as a full website for PC and phone, and as a
native Android app with the same content.

There are **no accounts, no ads and no analytics**. Favourites and saved
boards stay on your own device.

## Features

- **Meta comps** — LIVE and PBE composition lists with tiers, hex boards,
  early and final boards, level guides, recommended augments, carousel picks
  and tips for every comp.
- **Team builder** — build a board from the full champion roster, star units,
  equip up to three items each, and watch traits and breakpoints update live.
  Save and share boards by link, or import and export Team Planner codes.
- **Comp finder** — tell it which units, items, augments and traits you have,
  and it ranks the comps that fit what you're holding, with the reasons shown.
- **Champions, items, augments and traits** — complete, searchable reference
  with detail sheets, filters and trait tiers.
- **Patch notes** — current and upcoming patch cards linking to the official
  notes.
- **Tools** — DPS and tank calculators plus exact augment odds from live pool
  counts.
- **Favourites** — star comps, champions, items and augments; saved locally
  on your device only, with a one-tap "clear data on this device" control.
- **Global search** — one search box across champions, items, augments and
  comps.
- **Works everywhere** — responsive layout for phone portrait, phone
  landscape and desktop.

## Android app

The Android app is native Kotlin with Jetpack Compose and mirrors the
website's content and features, including the Discord community button on
the About screen.

- Download builds from the
  [Releases page](https://github.com/JSGamingggg/Tactician-s-Forge/releases).
- Every push to `main` builds the APK automatically with GitHub Actions
  ([Build Android APK](https://github.com/JSGamingggg/Tactician-s-Forge/actions/workflows/build-apk.yml)).

## Community

Questions, bug reports, suggestions and comp discussion live in the
[Tactician's Forge Discord](https://discord.gg/umsXNkMbSe) — including
live update announcements and a music room.

## Privacy and terms

- [Privacy policy](https://js-tft.co.uk/#/privacy)
- [Terms](https://js-tft.co.uk/#/terms)

The website and app collect no personal data: no accounts, no contact form,
no analytics or tracking cookies, and server logs are anonymised. Anything
you save stays in your browser or on your device.

## Repository layout

| Path | What it is |
| --- | --- |
| `website/` | The js-tft.co.uk website (HTML, CSS and JavaScript) |
| `app/` | The Android app (Kotlin / Jetpack Compose) |
| `.github/workflows/` | CI, including the Android APK build |

## Disclaimer

Tactician's Forge is an unofficial fan project. It isn't endorsed by Riot
Games and doesn't reflect the views or opinions of Riot Games or anyone
officially involved in producing or managing Riot Games properties. Riot
Games, and all associated properties are trademarks or registered trademarks
of Riot Games, Inc.

## Copyright and licence

© 2026 Tactician's Forge. All rights reserved.

This is a proprietary project, not open source. No permission is granted
to copy, modify, redistribute, sell or reuse the code, design, original
text, logo or name in this repository, the website or the app without
prior written permission. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Teamfight Tactics artwork, names and other Riot material belong to Riot
Games, Inc. and are used under Riot's "Legal Jibber Jabber" policy; this
project claims no ownership of Riot material.
