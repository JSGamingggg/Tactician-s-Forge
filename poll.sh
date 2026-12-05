#!/bin/bash
# TFT's Helper — auto-update poller (runs from cron every 5 minutes).
#
#   */5 * * * * /root/tft-website/poll.sh >> /root/tft-website/update.log 2>&1
#
# What it does:
#   1. Checks the GitHub repo HEAD with `git ls-remote` (no clone, no auth —
#      the repo is public). If HEAD is unchanged, it logs one line and exits.
#   2. On a new commit: pulls the repo, then runs build.sh. The build stages
#      the new site, validates the data + JS, and only then swaps it into the
#      live Caddy directory. If the build fails, the live site is untouched.
#   3. A commit that fails to build is recorded and NOT retried every 5 min
#      (avoids log spam); a newer commit re-triggers the attempt, so a fix
#      pushed by Jordon heals it automatically.
#
# It NEVER touches Postiz, the clipper, or any Caddy route outside /tft/.
# It never changes the site code — only the data JSONs come from the repo.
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
if ! flock -n 9; then
  log "another poller run in progress, skipping"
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

if "$SRC_DIR/build.sh" "$REPO_DIR" /root/tft; then
  echo "$remote_head" > "$HEAD_FILE"
  rm -f "$FAIL_FILE"
  log "deployed $short"
else
  echo "$remote_head" > "$FAIL_FILE"
  log "ERROR: build failed for $short — live site untouched, will retry on a newer commit"
  exit 1
fi
