#!/bin/bash
# TFT's Helper — 5-minute comps refresh (cron).
#
#   */5 * * * * /root/tft-website/refresh_comps.sh >> /root/tft-website/update.log 2>&1
#
# The gap it closes: build.sh re-fetches comps from the feeds on every
# build, but the poller only builds when the repo HEAD changes — so a new
# comp could sit in the feeds for days and an old one stay listed. This
# job re-fetches the comps every 5 minutes and rebuilds ONLY when the data
# actually changed (a comp added, a comp removed, stats moved). It takes
# the same flock as poll.sh, so it never races a poller build.
#
# Every 5 minutes, not hourly: the feeds move constantly (clusters merge
# and expire within minutes — the LIVE count moved 64 -> 61 in nine
# minutes on 5 Dec), and Jordon asked for updates with no waiting for an
# hourly job. The fetch is idempotent (fetch_comps.py keeps the old file
# when nothing changed) and a no-change run costs one small API round-trip,
# so 288 runs a day cost nothing. A failed fetch changes nothing and
# exits 0 — the next run retries. A failed build restores the previous
# comps file, so the next run re-detects the change and retries the build
# instead of going quiet.
#
# Instant propagation: when a rebuild deploys new data, build.sh pushes
# the new version to Firestore (sharedCatalog/set19) so open website/app
# clients update in seconds via their live listeners; clients that missed
# the push poll data/catalog_version.json every 60s. This job also retries
# any unpushed version at the top of every run (cheap, idempotent), so a
# single failed push self-heals within 5 minutes.
set -uo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
LOG="$SRC_DIR/update.log"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [refresh] $*" | tee -a "$LOG"; }

exec 9>"$SRC_DIR/poll.lock"
# Wait up to 5 min for the lock instead of skipping: the 5-min poller tick
# at :00 collides with this 5-min run almost every cycle, and a skipped run
# delays comps updates. A poller run is seconds when nothing changed,
# ~80s for a full build, so 300s always covers it.
if ! flock -w 300 9; then
  log "lock still held after 5 min, skipping"
  exit 0
fi

# Retry any catalog-ping version that hasn't reached Firestore yet (a
# build.sh push can fail on network/rules; the push is idempotent and the
# script remembers the last pushed version, so this is a no-op normally).
python3 "$SRC_DIR/publish_catalog_ping.py" "$SRC_DIR" --push-only >>"$LOG" 2>&1 \
  || log "catalog ping push failed — will retry next run"

BEFORE="$SRC_DIR/data/set19_comps.json"
TMP_BEFORE="$(mktemp)"
cp "$BEFORE" "$TMP_BEFORE" 2>/dev/null || { log "ERROR: no current comps file"; rm -f "$TMP_BEFORE"; exit 1; }

if ! python3 "$SRC_DIR/fetch_comps.py" "$SRC_DIR" >>"$LOG" 2>&1; then
  log "comps fetch failed — keeping current comps"
  rm -f "$TMP_BEFORE"
  exit 0
fi

if cmp -s "$TMP_BEFORE" "$BEFORE"; then
  log "comps unchanged — no rebuild"
  rm -f "$TMP_BEFORE"
  exit 0
fi

log "comps changed — rebuilding"
if "$SRC_DIR/build.sh" /root/tft-repo /root/tft >>"$LOG" 2>&1; then
  log "redeployed with new comps"
  rm -f "$TMP_BEFORE"
else
  # Build failed: put the old comps back so the next run re-detects the
  # change and retries, instead of the live site silently going stale.
  cp "$TMP_BEFORE" "$BEFORE"
  rm -f "$TMP_BEFORE"
  log "ERROR: build failed — live site untouched, will retry next run"
  exit 1
fi
