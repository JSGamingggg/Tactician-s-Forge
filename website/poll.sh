#!/bin/bash
# Tactician's Forge — auto-update poller (runs from cron every 5 minutes).
#
#   */5 * * * * /root/tft-website/poll.sh >> /root/tft-website/update.log 2>&1
#
# What it does:
#   1. Checks the GitHub repo HEAD with `git ls-remote` (no clone, no auth —
#      the repo is public). If HEAD is unchanged, it logs one line and exits.
#   2. On a new commit: pulls the repo, syncs the checked-out website/
#      into this source dir (the DEPLOY GAP fix, 5 Dec 2026 — before this,
#      build.sh rebuilt from the stale /root/tft-website source, so a push
#      "deployed" while the live site still served old files), then runs
#      build.sh. The build stages the new site, validates the data + JS,
#      and only then swaps it into the live Caddy directory. If the build
#      fails, the live site is untouched.
#   3. A commit that fails to build is recorded and NOT retried every 5 min
#      (avoids log spam); a newer commit re-triggers the attempt, so a fix
#      pushed by Jordon heals it automatically.
#
# The sync copies website/ over this dir EXCEPT: assets/ (the binary
# icon cache, not in git), the poller's own state (update.log,
# last-commit.txt, last-failed-commit.txt, poll.lock), and poll.sh
# itself (a running script must not be replaced under its own feet —
# a poll.sh change needs a one-time manual copy to the VPS).
# Everything else — index.html, style.css, app.js, build.sh,
# fetch_*.py, data/*.json, manifest.webmanifest, sw.js — deploys from the
# repo on every new commit. Verify after any push: served file SHAs must
# match the local files (see README "Verify a deploy").
# data/catalog_version.json is ALSO excluded (see SYNC_EXCLUDES): it is a
# local monotonic counter owned by publish_catalog_ping.py — the repo copy
# is only the seed for a fresh checkout, and a repo sync must never roll
# the live counter backwards.
# Log: /root/tft-website/update.log (this file).
#
# *** APPROVAL: granted 5 Dec 2026 (Jordon: "Ensure the website updates
# with the github being live sync"). Cron installed 5 Dec 2026; this script
# clones/pulls https://github.com/JSGamingggg/Tactician-s-Forge. ***
set -uo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_URL="https://github.com/JSGamingggg/Tactician-s-Forge"
REPO_DIR="/root/tft-repo"
BRANCH="main"
HEAD_FILE="$SRC_DIR/last-commit.txt"
FAIL_FILE="$SRC_DIR/last-failed-commit.txt"
LOG="$SRC_DIR/update.log"

log() { echo "$(date -u '+%Y-%m-%dT%H:%M:%SZ') [poll] $*" | tee -a "$LOG"; }

# Single-instance lock (added 5 Dec 2026): a build takes ~80s and cron ticks
# every 5 min, so a manual run can overlap a cron run. Two builds share
# /root/tft.new and /root/tft and corrupt each other — on 5 Dec a racing
# pair left /root/tft missing (one build's swap nested the other's live dir
# inside /root/tft.old). flock -n skips the run if another is active.
exec 9>"$SRC_DIR/poll.lock"
# Deploys must not starve behind the 5-minute data refresh: wait for the
# shared lock instead of skipping. The refresh skips when the lock is held
# (it can miss a cycle; a deploy cannot).
if ! flock -w 270 9; then
  log "deploy lock still held after 270s, skipping this cycle"
  exit 0
fi

remote_head="$(git ls-remote "$REPO_URL" HEAD 2>/dev/null | cut -f1 || true)"
if [ -z "$remote_head" ]; then
  log "ERROR: git ls-remote failed (network or repo unavailable); keeping live site"
  exit 1
fi
short="$(echo "$remote_head" | cut -c1-7)"
stored="$(cat "$HEAD_FILE" 2>/dev/null || true)"
failed="$(cat "$FAIL_FILE" 2>/dev/null || true)"

if [ "$remote_head" = "$stored" ]; then
  log "no change ($short); live site already current"
  exit 0
fi
if [ "$remote_head" = "$failed" ]; then
  log "skip previously failed commit $short (will retry on a newer commit)"
  exit 0
fi

log "new commit $short — pulling and rebuilding"
if [ ! -d "$REPO_DIR/.git" ]; then
  git clone --depth 1 --branch "$BRANCH" "$REPO_URL" "$REPO_DIR" >>"$LOG" 2>&1 \
    || { log "ERROR: clone failed"; exit 1; }
else
  git -C "$REPO_DIR" fetch origin "$BRANCH" >>"$LOG" 2>&1 \
    || { log "ERROR: fetch failed"; exit 1; }
  git -C "$REPO_DIR" reset --hard "origin/$BRANCH" >>"$LOG" 2>&1 \
    || { log "ERROR: reset failed"; exit 1; }
fi

# --- DEPLOY GAP FIX (5 Dec 2026) -----------------------------------------
# Before this, build.sh rebuilt from $SRC_DIR (/root/tft-website) while the
# repo checkout sat in $REPO_DIR — so a push changed nothing the site
# served. Sync the checked-out website/ into the source dir FIRST, so the
# build below runs on the pushed code. Exclusions (see header): the
# binary icon cache, poller state, and poll.sh itself.
WEBSITE_DIR="$REPO_DIR/website"
if [ ! -d "$WEBSITE_DIR" ]; then
  log "ERROR: $WEBSITE_DIR missing after pull — live site untouched"
  exit 1
fi
SYNC_EXCLUDES=(poll.sh assets/ update.log last-commit.txt last-failed-commit.txt poll.lock __pycache__/ .muse-github-snapshot-sync.json data/catalog_version.json data/trend_baseline.json)
if command -v rsync >/dev/null 2>&1; then
  # --checksum: rsync's default size+mtime quick check once skipped a
  # changed file whose size and mtime happened to match (reproduced in a
  # local test, 5 Dec 2026) — checksums make the sync exact. The site is
  # small, so the cost every 5 min is negligible.
  RSYNC_ARGS=(-a --checksum --delete)
  for e in "${SYNC_EXCLUDES[@]}"; do RSYNC_ARGS+=(--exclude "$e"); done
  rsync "${RSYNC_ARGS[@]}" "$WEBSITE_DIR/" "$SRC_DIR/" >>"$LOG" 2>&1 \
    || { log "ERROR: website sync (rsync) failed"; exit 1; }
else
  # No rsync on the host: tar pipeline (no deletion of stale files — a
  # file removed from the repo stays until rsync is available or it is
  # removed by hand; the build validates what it copies, so a stale file
  # cannot reach the live site unless build.sh copies it).
  (cd "$WEBSITE_DIR" && tar --exclude='poll.sh' \
      --exclude='assets' --exclude='update.log' --exclude='last-commit.txt' \
      --exclude='last-failed-commit.txt' --exclude='poll.lock' \
      --exclude='__pycache__' --exclude='.muse-github-snapshot-sync.json' \
      --exclude='data/catalog_version.json' \
      -cf - .) | (cd "$SRC_DIR" && tar -xf -) >>"$LOG" 2>&1 \
    || { log "ERROR: website sync (tar) failed"; exit 1; }
fi
log "website/ synced into $SRC_DIR (commit $short)"

# The repo checkout carries no execute bits (snapshot pushes don't
# preserve file modes), so the synced scripts arrive non-executable —
# without this, "$SRC_DIR/build.sh" fails with Permission denied (hit
# 5 Dec 2026 on the first sync deploy). Restore +x on the scripts the
# cron jobs invoke directly; the .py helpers run via python3 and need none.
chmod +x "$SRC_DIR/build.sh" "$SRC_DIR/poll.sh" "$SRC_DIR/refresh_comps.sh" 2>/dev/null \
  || log "WARNING: chmod +x on build scripts failed"

if "$SRC_DIR/build.sh" "$REPO_DIR" /root/tft; then
  echo "$remote_head" > "$HEAD_FILE"
  rm -f "$FAIL_FILE"
  log "deployed $short"
  # Player lookup backend (5 Dec 2026): restart it so a pushed server/
  # change takes effect. Guarded — no-op on hosts without the unit, and
  # a restart failure never marks the deploy failed (live site first).
  if [ -f /etc/systemd/system/tft-player-api.service ]; then
    if systemctl restart tft-player-api.service >>"$LOG" 2>&1; then
      log "player lookup backend restarted"
    else
      log "WARNING: player lookup backend restart failed (live site unaffected)"
    fi
  fi
  # Paid API backend (29 Dec 2026): same guarded pattern — restart so a
  # pushed server/paid_api.py change takes effect; no-op where the unit
  # is not installed, and a failure never marks the deploy failed.
  if [ -f /etc/systemd/system/tft-paid-api.service ]; then
    if systemctl restart tft-paid-api.service >>"$LOG" 2>&1; then
      log "paid API backend restarted"
    else
      log "WARNING: paid API backend restart failed (live site unaffected)"
    fi
  fi
else
  echo "$remote_head" > "$FAIL_FILE"
  log "ERROR: build failed for $short — live site untouched, will retry on a newer commit"
  exit 1
fi
