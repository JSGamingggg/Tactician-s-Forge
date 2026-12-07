#!/bin/bash
# Tactician's Forge — 5-minute automatic refresh (cron).
#
#   */5 * * * * /root/tft-website/refresh_comps.sh >> /root/tft-website/update.log 2>&1
#
# Keeps the live website AND the Android app (via sharedCatalog/set19 +
# set19_comps.json) permanently up to date without manual commits:
#   1. Checks for a brand-new TFT set (fetch_catalog.py) and automatically
#      upgrades the catalog while dropping all old-set champions/traits/items.
#   2. Refreshes Riot patch notes every 30 min (or immediately on set change)
#      via fetch_patch_notes.py, dropping old-set patches automatically.
#   3. Refreshes LIVE + PBE comps every 5 min via fetch_comps.py, adding new
#      compositions and removing dropped ones automatically.
#   4. Rebuilds & deploys atomically + pings Firestore ONLY when catalog,
#      patch notes, or comps actually changed.
set -uo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
LOG="$SRC_DIR/update.log"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [refresh] $*" | tee -a "$LOG"; }

exec 9>"$SRC_DIR/poll.lock"
# Never queue behind a deploy or another refresh: queueing here starved
# the poller indefinitely when a refresh overran its 5-minute slot.
# A skipped refresh simply runs again on the next cron tick.
if ! flock -n 9; then
  log "deploy/refresh lock held, skipping this cycle"
  exit 0
fi

# Retry any catalog-ping version that hasn't reached Firestore yet.
python3 "$SRC_DIR/publish_catalog_ping.py" "$SRC_DIR" --push-only >>"$LOG" 2>&1 \
  || log "catalog ping push failed — will retry next run"

COMPS_FILE="$SRC_DIR/data/set19_comps.json"
CATALOG_FILE="$SRC_DIR/data/set19_pbe_catalog_preload.json"
NOTES_FILE="$SRC_DIR/data/patch_notes.json"
NOTES_STAMP="$SRC_DIR/.last_patch_notes_check"

TMP_COMPS="$(mktemp)"
TMP_CATALOG="$(mktemp)"
TMP_NOTES="$(mktemp)"
cleanup() { rm -f "$TMP_COMPS" "$TMP_CATALOG" "$TMP_NOTES"; }
trap cleanup EXIT

cp "$COMPS_FILE" "$TMP_COMPS" 2>/dev/null || { log "ERROR: no current comps file"; exit 1; }
[ -f "$CATALOG_FILE" ] && cp "$CATALOG_FILE" "$TMP_CATALOG" 2>/dev/null || true
[ -f "$NOTES_FILE" ] && cp "$NOTES_FILE" "$TMP_NOTES" 2>/dev/null || true

# 1. Check for a new live TFT set (fast no-op when same set)
python3 "$SRC_DIR/fetch_catalog.py" "$SRC_DIR" >>"$LOG" 2>&1 \
  || log "ALARM: catalog check failed — keeping current catalog (stale)"

CATALOG_CHANGED=0
if [ -f "$CATALOG_FILE" ] && ! cmp -s "$TMP_CATALOG" "$CATALOG_FILE"; then
  CATALOG_CHANGED=1
  log "catalog upgraded to a new set!"
fi

# 2. Check official Riot patch notes every 30 min (or immediately if set changed)
NOW_EPOCH="$(date +%s)"
LAST_NOTES="$(cat "$NOTES_STAMP" 2>/dev/null || echo 0)"
NOTES_CHANGED=0
if [ "$CATALOG_CHANGED" -eq 1 ] || [ $((NOW_EPOCH - LAST_NOTES)) -ge 1800 ]; then
  if python3 "$SRC_DIR/fetch_patch_notes.py" "$SRC_DIR" >>"$LOG" 2>&1; then
    echo "$NOW_EPOCH" > "$NOTES_STAMP"
  else
    log "ALARM: patch notes fetch failed — keeping current patch notes (stale)"
  fi
  if [ -f "$NOTES_FILE" ] && ! cmp -s "$TMP_NOTES" "$NOTES_FILE"; then
    NOTES_CHANGED=1
    log "patch notes changed!"
  fi
fi

# 3. Fetch latest LIVE + PBE comps (every 5 minutes)
if ! python3 "$SRC_DIR/fetch_comps.py" "$SRC_DIR" >>"$LOG" 2>&1; then
  log "ALARM: comps fetch failed — keeping current comps (stale; site banner shows data age)"
  if [ "$CATALOG_CHANGED" -eq 0 ] && [ "$NOTES_CHANGED" -eq 0 ]; then
    exit 0
  fi
fi

COMPS_CHANGED=0
if ! cmp -s "$TMP_COMPS" "$COMPS_FILE"; then
  COMPS_CHANGED=1
fi

if [ "$COMPS_CHANGED" -eq 0 ] && [ "$CATALOG_CHANGED" -eq 0 ] && [ "$NOTES_CHANGED" -eq 0 ]; then
  log "comps, patches, and catalog unchanged — no rebuild"
  exit 0
fi

log "data changed (comps=$COMPS_CHANGED patches=$NOTES_CHANGED catalog=$CATALOG_CHANGED) — rebuilding"
if "$SRC_DIR/build.sh" /root/tft-repo /root/tft >>"$LOG" 2>&1; then
  log "redeployed with updated data"
else
  # Build failed: restore previous data so the next run re-detects and retries.
  cp "$TMP_COMPS" "$COMPS_FILE" 2>/dev/null || true
  [ -s "$TMP_CATALOG" ] && cp "$TMP_CATALOG" "$CATALOG_FILE" 2>/dev/null || true
  [ -s "$TMP_NOTES" ] && cp "$TMP_NOTES" "$NOTES_FILE" 2>/dev/null || true
  log "ERROR: build failed — live site untouched, will retry next run"
  exit 1
fi
