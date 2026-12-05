#!/bin/bash
# TFT's Helper — hourly comps refresh (cron).
#
#   0 * * * * /root/tft-website/refresh_comps.sh >> /root/tft-website/update.log 2>&1
#
# The gap it closes: build.sh re-fetches comps from the feeds on every
# build, but the poller only builds when the repo HEAD changes — so a new
# comp could sit in the feeds for days and an old one stay listed. This
# job re-fetches the comps every hour and rebuilds ONLY when the data
# actually changed (a comp added, a comp removed, stats moved). It takes
# the same flock as poll.sh, so it never races a poller build.
#
# Hourly, because the feeds are two small API calls and a build takes
# ~80s: frequent enough that comps feel live (within an hour of the feeds
# changing), light enough that 24 runs a day cost nothing. A failed fetch
# changes nothing and exits 0 — the next hour retries. A failed build
# restores the previous comps file, so the next hour re-detects the
# change and retries the build instead of going quiet.
set -uo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
LOG="$SRC_DIR/update.log"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [refresh] $*" | tee -a "$LOG"; }

exec 9>"$SRC_DIR/poll.lock"
# Wait up to 5 min for the lock instead of skipping: the 5-min poller tick
# at :00 collides with this hourly run almost every hour (it skipped at
# 14:00 on 5 Dec for exactly that reason), and a skipped run delays comps
# updates by a full hour. A poller run is seconds when nothing changed,
# ~80s for a full build, so 300s always covers it.
if ! flock -w 300 9; then
  log "lock still held after 5 min, skipping"
  exit 0
fi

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
  # Build failed: put the old comps back so the next hour re-detects the
  # change and retries, instead of the live site silently going stale.
  cp "$TMP_BEFORE" "$BEFORE"
  rm -f "$TMP_BEFORE"
  log "ERROR: build failed — live site untouched, will retry next hour"
  exit 1
fi
