# Play Data Safety declaration — Tactician's Forge (Android)

Updated 7 Dec 2026: **accounts and contact intake removed; no data collected.** The app has no sign-in, no
account system and no Firebase (no Auth, no Firestore, no Cloud
Messaging). Favourites, preferences, overlay settings and the saved
Riot ID are stored only on the device. **Nothing has been submitted**
and no Play submission is planned as part of this change; this is the
list to enter in Play Console (App content → Data safety) if/when the
app is ever submitted, after re-checking each item against the exact
build being uploaded — including that the build files (not in this
mirror) really have the Firebase/Credential Manager dependencies and
`google-services.json` removed.

App: `com.aistudio.tftforge.kxmzpq`, display name "Tactician's Forge".
Privacy policy: https://js-tft.co.uk/#/privacy
There are no ads and no analytics/crash SDKs. Because there is no
account creation, Play's web account-deletion URL requirement does not
apply; there is no account to delete. Local data can be cleared in-app
("Clear Local Data") or by uninstalling.

## Data collected (declare: No, no data is collected)

No personal data is collected by, or transmitted to, the developer.
Everything the user saves — favourite/pinned compositions, alert and
display preferences, overlay settings, cached meta snapshots, and the
optional saved Riot ID (game name + tag line + region, display only) —
stays in the app's private on-device storage and is never sent out.

Content downloads (public data only, no user data sent):

- The comp catalog is polled over HTTPS from js-tft.co.uk
  (`data/catalog_version.json`, then the SHA-256-verified
  `data/set19_comps.json` only when a newer version exists), with the
  bundled/offline cache and the app's own merger as fallback. There is
  no push/listener signal.
- Public game/catalog data is also fetched over HTTPS from
  ddragon.leagueoflegends.com, raw.communitydragon.org, metatft.com,
  tftacademy.com, sunderarmor.com and github.com (update checks).
  As with any HTTPS request, the device IP address is visible to those
  servers; no user account data exists to send to them.
- Notifications are generated locally on the device by background
  polling (`PatchMonitorWorker`); there is no push service and no
  device token.
- The direct/GitHub build's updater optionally accepts a user-entered
  GitHub token for update checks, sent only to github.com; it is not
  an app account. Re-check how to declare this if a Play build ever
  ships the updater (it should not — see below).

## Data NOT collected (declare: No for each)

Name, email address, user IDs, location (precise or approximate),
financial info, health and fitness, messages, photos/videos, audio,
files and documents, calendar, contacts, app activity, web browsing
history, search history, installed apps, advertising ID, device or
other IDs. The manifest requests no location, contacts, camera,
microphone or storage permissions, and no ads/analytics SDK is bundled.

## Security practices (declare)

- Data is encrypted in transit: **Yes** (HTTPS/TLS for all
  content/update endpoints). No user data is transmitted at all.
- Users can request data deletion: not applicable — no data is
  collected and there is no account. On-device data can be cleared
  in-app ("Clear Local Data") or by uninstalling.
- Account creation: **none** — the app is fully usable with no
  sign-in of any kind.

## Permissions declarations that will be needed alongside

Unchanged by the accounts removal:

- `SYSTEM_ALERT_WINDOW` (display over other apps): core, user-activated
  live-match floating overlay (`OverlayService`,
  `TYPE_APPLICATION_OVERLAY`, behind the `Settings.canDrawOverlays` gate).
  Declare as a core feature with a demo video if Play asks.
- `FOREGROUND_SERVICE_SPECIAL_USE`: same overlay; the manifest already
  carries the `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` explanation.
- `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `INTERNET`,
  `ACCESS_NETWORK_STATE`: standard, no special declaration expected.
- **`REQUEST_INSTALL_PACKAGES` must NOT ship in the Play build.** It exists
  for the direct/GitHub-release build's in-app APK updater
  (`GitHubReleaseUpdater`). Before any Play upload: strip the permission
  (manifest merger `tools:node="remove"` in the Play flavor/release
  manifest) and disable the in-app APK installer path, routing updates to
  Google Play (`buildPlayStoreUpdateIntent` already exists).

## Verify before submitting (checklist)

1. Merged manifest of the exact AAB: confirm no Firebase components
   (no `com.google.firebase.MESSAGING_EVENT` service), no `AD_ID` or
   other SDK-merged permissions/data types have appeared.
2. Confirm `app/build.gradle.kts` / version catalog have no Firebase,
   Credential Manager or Google ID dependencies left, the
   google-services Gradle plugin is removed, and `google-services.json`
   is deleted from the repo.
3. Confirm the Play build really has `REQUEST_INSTALL_PACKAGES` removed
   and the APK self-update path disabled.
4. Privacy policy URL (https://js-tft.co.uk/#/privacy) live and matching
   this declaration (no accounts, local-only data).

## Play Store readiness (7 Dec 2026)

See `PLAY_STORE_CHECKLIST.md` in this folder. Headline blockers: Riot
production API key/licence approval before any Play publication or
monetisation, the US$25 Play developer account fee (Jordon's spend
approval required), stripping `REQUEST_INSTALL_PACKAGES` from the Play
build, and a signed release AAB. Making GitHub private comes after a
working Play release and updater migration, not before.
