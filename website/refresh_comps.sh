#!/bin/bash
# Tactician's Forge — automatic refresh (cron every 5 minutes; the script
# then loops internally, re-checking LIVE + PBE comps every 60 seconds
# until just before the next cron tick, so a comp change at the source is
# live on the website and in the app within about a minute).
#
#   */5 * * * * /root/tft-website/refresh_comps.sh >> /root/tft-website/update.log 2>&1
#
# Keeps the live website (via set19_comps.json + catalog_version.json
# polling) permanently up to date without manual commits:
#   1. Checks for a brand-new TFT set (fetch_catalog.py) and automatically
#      upgrades the catalog while dropping all old-set champions/traits/items.
#   2. Refreshes Riot patch notes every 5 min (or immediately on set change)
#      via fetch_patch_notes.py, dropping old-set patches automatically.
#   3. Refreshes LIVE + PBE comps every 60s via fetch_comps.py, adding new
#      compositions and removing dropped ones automatically.
#   4. Comps-only changes publish fast (comps + version file copied into
#      the live dir and Caddy container, no full rebuild); catalog or
#      patch-notes changes rebuild & deploy atomically as before.
set -uo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
LOG="$SRC_DIR/update.log"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [refresh] $*" | tee -a "$LOG"; }

# Cron only fires every 5 minutes, so loop inside the slot: run one
# refresh cycle, then repeat every 60s until ~4m30s have passed. Each
# cycle takes the shared lock itself, so a GitHub deploy (poll.sh) can
# still interleave between cycles. TF_REFRESH_SINGLE=1 runs one cycle.
if [ "${TF_REFRESH_SINGLE:-0}" != "1" ]; then
  LOOP_START=$(date +%s)
  while :; do
    CYCLE_START=$(date +%s)
    TF_REFRESH_SINGLE=1 "$0" || true
    ELAPSED=$(( $(date +%s) - LOOP_START ))
    [ "$ELAPSED" -ge 270 ] && break
    WAIT=$(( 60 - ( $(date +%s) - CYCLE_START ) ))
    [ "$WAIT" -gt 0 ] && sleep "$WAIT"
    [ $(( $(date +%s) - LOOP_START )) -ge 270 ] && break
  done
  exit 0
fi

exec 9>"$SRC_DIR/poll.lock"
# Never queue behind a deploy or another refresh: queueing here starved
# the poller indefinitely when a refresh overran its 5-minute slot.
# A skipped refresh simply runs again on the next cron tick.
if ! flock -n 9; then
  log "deploy/refresh lock held, skipping this cycle"
  exit 0
fi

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

# 1. Check for a new live TFT set at most every 5 min (the 60s loop
#    cycles only re-check comps, so sources are not hammered).
CATALOG_STAMP="$SRC_DIR/.last_catalog_check"
LAST_CATALOG="$(cat "$CATALOG_STAMP" 2>/dev/null || echo 0)"
if [ $(( $(date +%s) - LAST_CATALOG )) -ge 300 ]; then
  if python3 "$SRC_DIR/fetch_catalog.py" "$SRC_DIR" >>"$LOG" 2>&1; then
    date +%s > "$CATALOG_STAMP"
  else
    log "ALARM: catalog check failed — keeping current catalog (stale)"
  fi
fi

CATALOG_CHANGED=0
if [ -f "$CATALOG_FILE" ] && ! cmp -s "$TMP_CATALOG" "$CATALOG_FILE"; then
  CATALOG_CHANGED=1
  log "catalog upgraded to a new set!"
fi

# 2. Check official Riot patch notes every 5 min (or immediately if set changed)
NOW_EPOCH="$(date +%s)"
LAST_NOTES="$(cat "$NOTES_STAMP" 2>/dev/null || echo 0)"
NOTES_CHANGED=0
if [ "$CATALOG_CHANGED" -eq 1 ] || [ $((NOW_EPOCH - LAST_NOTES)) -ge 300 ]; then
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

# 3. Fetch latest LIVE + PBE comps (every 60s loop cycle)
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

# Fast path: only comps changed. Publish the comps + version files
# straight into the live dir and Caddy container — seconds, no rebuild.
# Any failure falls through to the full atomic rebuild below.
if [ "$COMPS_CHANGED" -eq 1 ] && [ "$CATALOG_CHANGED" -eq 0 ] && [ "$NOTES_CHANGED" -eq 0 ] \
   && [ -d /root/tft/data ]; then
  if python3 "$SRC_DIR/publish_catalog_ping.py" "$SRC_DIR" --write-only >>"$LOG" 2>&1 \
     && cp "$COMPS_FILE" /root/tft/data/set19_comps.json \
     && cp "$SRC_DIR/data/catalog_version.json" /root/tft/data/catalog_version.json \
     && cp "$SRC_DIR/data/teamplanner_codes.json" /root/tft/data/teamplanner_codes.json 2>/dev/null \
     && cp "$SRC_DIR/data/set19_trend_history.json" /root/tft/data/set19_trend_history.json 2>/dev/null \
     && docker cp /root/tft/data/set19_comps.json caddy:/srv/tft/data/set19_comps.json >>"$LOG" 2>&1 \
     && docker cp /root/tft/data/teamplanner_codes.json caddy:/srv/tft/data/teamplanner_codes.json >>"$LOG" 2>&1 \
     && docker cp /root/tft/data/catalog_version.json caddy:/srv/tft/data/catalog_version.json >>"$LOG" 2>&1 \
     && docker cp /root/tft/data/set19_trend_history.json caddy:/srv/tft/data/set19_trend_history.json >>"$LOG" 2>&1; then
    log "comps fast-published (LIVE+PBE) without rebuild"
    exit 0
  fi
  log "fast publish failed — falling back to full rebuild"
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
