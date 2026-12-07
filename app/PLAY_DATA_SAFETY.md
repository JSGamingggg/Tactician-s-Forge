# Play Data Safety declaration — Tactician's Forge (Android)

Prepared 7 Dec 2026 from a code audit of the app at repo HEAD `218324b`.
**Nothing has been submitted.** This is the list to enter in Play Console
(App content → Data safety) when/if the app is submitted, after re-checking
each item against the exact build being uploaded.

App: `com.aistudio.tftforge.kxmzpq`, display name "Tactician's Forge".
Sign-in is optional: the app is fully usable in Guest Mode with no account
and no Firestore access. There are no ads and no analytics/crash SDKs in
`app/build.gradle.kts` (Firebase Auth, Firestore and Messaging only, plus
Credential Manager / Google ID for sign-in).

## Data collected (declare: Yes, data is collected)

All of the following is **optional** (only if the user signs in with Google
or enables notifications), **encrypted in transit** (HTTPS/TLS), and used
for **App functionality** and **Account management** only. None of it is
used for advertising, marketing, or tracking, and none is sold.

| Play category | Data type | What / where it comes from |
|---|---|---|
| Personal info | Name | Google account display name, shown in-app after Google sign-in (Firebase Auth profile). |
| Personal info | Email address | Google account email, shown in-app after Google sign-in (Firebase Auth profile). |
| Personal info | User IDs | Firebase Auth UID (keys all cloud data under `users/{uid}/…` in Firestore). Also the user-entered linked Riot ID (game name + tag line + region) stored at `users/{uid}/linkedAccount/profile` if the user chooses to link it. |
| App activity | Other user-generated content / app interactions | Favourite/pinned compositions (`users/{uid}/favorites`), alert and display preferences (`users/{uid}/preferences/settings`), synced via Cloud Firestore. |
| Device or other IDs | Device or other IDs | Firebase Cloud Messaging registration token / topic subscriptions (`tft_patches`, `tft_trending_comps`, `tft_app_updates`) used to deliver opt-in patch/comp/update notifications. |

Notes for the form:

- **Shared with third parties?** Answer **No**, on the basis that Google
  Firebase (Auth, Firestore, FCM) acts as a service provider processing
  data on the developer's behalf, which Play does not count as "sharing".
  Re-confirm against Play's current service-provider wording at submission.
- **Content fetches:** the app downloads public game/catalog data over
  HTTPS from js-tft.co.uk, ddragon.leagueoflegends.com,
  raw.communitydragon.org, metatft.com, tftacademy.com, sunderarmor.com
  and github.com (update checks). As with any HTTPS request, the device IP
  address is visible to those servers; no user account data is sent to them.
- A `tracked_players` Firestore collection is included in the in-app
  account-deletion sweep, but no Android code was found writing to it
  (it may be website-only). Verify before submission; if the app ever
  writes tracked-player data, add it under Personal info → User IDs /
  App activity as applicable.

## Data NOT collected (declare: No for each)

Location (precise or approximate), financial info, health and fitness,
messages, photos/videos, audio, files and documents, calendar, contacts,
web browsing history, search history, installed apps, advertising ID.
The manifest requests no location, contacts, camera, microphone or storage
permissions, and no ads/analytics SDK is bundled.

## Security practices (declare)

- Data is encrypted in transit: **Yes** (HTTPS/TLS for Firebase and all
  content/update endpoints).
- Users can request data deletion: **Yes** — in-app "Delete Account &
  Cloud Data" deletes every `users/{uid}` collection (favorites,
  tracked_players, preferences, linkedAccount) and then the Firebase Auth
  account itself; local data can be cleared separately in-app.
- Account creation is optional (Guest Mode). Because account creation is
  offered, Play also requires a **web account-deletion URL** and a
  **privacy policy URL** in the store listing — both still need to be
  provided at submission time (not done here).

## Permissions declarations that will be needed alongside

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

1. Merged manifest of the exact AAB: confirm no `AD_ID` or other
   SDK-merged permissions/data types have appeared.
2. Confirm the Play build really has `REQUEST_INSTALL_PACKAGES` removed
   and the APK self-update path disabled.
3. Privacy policy URL + web account-deletion URL live and matching this
   declaration.
4. Re-check Firebase SDK data-collection disclosures (Auth/Firestore/FCM)
   against this list; SDK updates can change what must be declared.
