# Tactician's Forge — monetisation (supporter jar, sponsor slot, paid API)

Built 29 Dec 2026 (flag #60: the routes chosen on 22 Dec 2026 were
never on the live site). **Repo-only so far — not deployed.** Read the
deploy section at the bottom before pushing anything.

Standing rules kept throughout: no user accounts, no contact form,
favourites and the Riot ID stay on the device, no analytics or
tracking, no invented stats, and Stripe is the only payment route.
Nothing here paywalls the site: it stays free in full.

## 1. Supporter jar — `#/support`

`renderSupport()` / `supporterJarHtml()` in `app.js`, driven by the
`MONETISATION` config block next to them.

- One Stripe **Payment Link** per amount (£3 / £5 / £10 / choose-your-
  amount). A Payment Link is created in the Stripe dashboard
  (Payments → Payment Links) — no server code, no API key on the site.
  The button is a plain outbound link to Stripe's hosted page; the
  site never sees a card number and keeps no record of who paid.
- An amount whose URL is empty renders no button. With all URLs empty
  the jar card says the links are not live yet — nothing half-set-up
  is ever shown.

**Activate:** create the Payment Links in Stripe, paste each URL into
`MONETISATION.supporterLinks` in `app.js`, commit, deploy (below).

## 2. Sponsor slot

`sponsorSlotHtml()` in `app.js`, rendered on the Tonight home (under
Comp of the Day / top comps) and on About and Support. Config:
`MONETISATION.sponsor` in `app.js`.

- `null` (the shipped default) = no sponsor booked, the slot renders
  nothing at all — no empty box, no placeholder.
- When booked: `{ name, url, blurb, until: "YYYY-MM-DD" }`. One
  sponsor at a time. The card is small, gold-edged, always carries a
  visible **Sponsor** label, and the link is
  `rel="sponsored noopener noreferrer"` (paid link, not an
  endorsement). After `until` the slot hides itself.
- No scripts, pixels or cookies come with it — it is a static link.
  Sponsorship is arranged on the Discord (the site has no contact
  form, and none was added).
- Because a sponsor card now exists as a possibility, the site's
  blanket claim was corrected from "No ads" to **"No ad networks"**
  (index.html, app.js, llms.txt, generated SEO pages, api.html) and
  the privacy/terms pages spell out exactly what the slot is.

**Activate:** fill in `MONETISATION.sponsor`, commit, deploy.

## 3. Paid API tier — `/api/v1/…`

The free public endpoints (`/data/*.json`, see `api.html`) stay free
and unchanged. The paid tier serves the same files through keyed
endpoints with a monthly allowance, via `server/paid_api.py`
(Python stdlib only, same pattern as `player_api.py`).

- Endpoints: `/api/v1/status` (no key), `/api/v1/version`,
  `/api/v1/comps`, `/api/v1/catalog`, `/api/v1/guides`,
  `/api/v1/traits`, `/api/v1/planner-codes`, `/api/v1/patch-notes`.
- Auth: `X-API-Key: tfk_…` header or `Authorization: Bearer tfk_…`.
  Responses carry `X-API-Plan` / `X-Quota-Used` / `X-Quota-Limit`.
  Errors: `401 missing_key|invalid_key`, `429 quota_exceeded`,
  `404 not_found`, `405`, `503 not_configured`. Allowance resets
  monthly (UTC). Keys are re-read from the keys file on every
  request, so issuing/revoking takes effect with no restart.
- **Key issuing is manual, by design** (no accounts, no email
  collection): the buyer pays the plan's Stripe Payment Link
  (`MONETISATION.apiPlanLink` in `app.js`, linked from `#/support`),
  quotes their Stripe payment reference on the Discord, and Jordon
  runs:

  ```
  python3 server/issue_api_key.py --keys-file /root/tft-paid-api-keys.json \
      issue --plan standard --quota 10000 --ref <stripe payment ref>
  ```

  The full key is printed **once**; only its SHA-256 hash is stored
  (entry: id, hash, plan, monthlyQuota, created, revoked, ref — the
  ref is Jordon's own note, never a name or email). `list` shows ids
  only; `revoke --id key_…` kills a key immediately.

### Server setup (one time, on the VPS)

1. Env file `/root/tft-paid-api.env` (root-owned, `600`, OUTSIDE the
   synced site tree — the poller syncs with `--delete`):

   ```
   PAID_API_KEYS_FILE=/root/tft-paid-api-keys.json
   PAID_API_DATA_DIR=/root/tft/data
   PAID_API_STATE_FILE=/root/tft-paid-api-state.json
   PAID_API_HOST=172.17.0.1
   ```

   (`PAID_API_HOST` is the docker bridge gateway, exactly like the
   player API, so only Caddy can reach the port; the code default is
   `0.0.0.0:12778`.)

2. Install the unit: `cp server/tft-paid-api.service
   /etc/systemd/system/ && systemctl daemon-reload && systemctl
   enable --now tft-paid-api`. `poll.sh` restarts it after every
   successful site deploy (same guarded pattern as the player API).
3. **Caddy:** add a `/api/v1/*` handle BEFORE the existing `/api/*`
   handle in the `js-tft.co.uk` block, then reload Caddy:

   ```
   handle /api/v1/* {
       reverse_proxy host.docker.internal:12778
   }
   handle /api/* {
       reverse_proxy host.docker.internal:12776
   }
   ```

   Without this, `/api/v1/*` falls into the player-API proxy and the
   paid tier answers 410/404 — the site itself is unaffected.
4. Smoke test: `curl https://js-tft.co.uk/api/v1/status` →
   `{"configured": true, ...}` once a first key exists
   (`configured:false` until then, keyed routes answer 503 — the
   honest not-open-yet state).

Checks: `python3 server/test_paid_api.py` — 21 checks (auth, quota,
revocation, not-configured state, issue/list/revoke round-trip,
hash-only storage, key never echoed).

## APK parity

The supporter jar, sponsor slot and `#/support` page live in `app.js`,
which the APK runs in its WebView — they arrive in the app with the
next APK build from this tree, no separate app work. The paid API is
server-side plus the website-only `api.html` (same exception class as
`patch.html`).

## Deploy readiness — what a deploy changes, file by file

**Do not push this commit casually: the VPS poller auto-deploys any
new `origin/main` head through `build.sh` within minutes.** Deploy
only as its own verified pass, in this order: (1) server setup above
(env file, unit, Caddy handle) so `/api/v1/*` works the moment the
site lands; (2) push; (3) watch the build log; (4) verify live:
`#/support` renders, Tonight home unchanged (sponsor is null),
`/api/v1/status` answers, `check_website.py` passed in the build.

Changed vs the synced live tree (HEAD `6716edc`):

| File | Change |
|---|---|
| `website/app.js` | `MONETISATION` config + `sponsorActive`/`sponsorSlotHtml`/`supporterJarHtml`/`renderSupport`; `#/support` route + nav map; sponsor slot on Tonight home; Support section + slot on About; Support entry in My Forge hub; privacy + terms additions (payments/sponsor/paid-API paragraphs, dates → 29 Dec 2026); "No ads" → "No ad networks" wording |
| `website/index.html` | "No ad networks" wording (meta, OG, JSON-LD, principles, footer); Support link in footer |
| `website/style.css` | `.sponsor-slot`, `.sponsor-label`, `.support-page code` styles |
| `website/api.html` | Paid-tier section (endpoints, key auth, errors, how to get a key); meta/OG/intro mention the paid tier |
| `website/llms.txt` | "No ad networks" wording; API + Support links |
| `website/generate_seo_pages.py` | "No ad networks" wording in generated comp pages |
| `website/check_website.py` | New regression checks: `#/support` route, `MONETISATION` present, sponsor link stays `rel="sponsored"`, visible Sponsor label present |
| `website/poll.sh` | Guarded restart of `tft-paid-api.service` after a successful deploy (mirrors the player API block) |
| `website/server/paid_api.py` | NEW — keyed `/api/v1` backend |
| `website/server/issue_api_key.py` | NEW — manual key issue/list/revoke CLI |
| `website/server/test_paid_api.py` | NEW — 21-check end-to-end test |
| `website/server/tft-paid-api.service` | NEW — systemd unit |
| `website/server/MONETISATION.md` | NEW — this document |

Nothing else changes: no data files, no sw.js edit (the build hash
covers app.js/api.html automatically; `/api/*` is already
network-only in the service worker), no Discord files, no PoE files.

Rollback: set `MONETISATION.sponsor` back to `null` and the link URLs
to `""` (jar/plan buttons vanish, page stays), or stop the
`tft-paid-api` unit (keyed routes die, free API and site unaffected).
