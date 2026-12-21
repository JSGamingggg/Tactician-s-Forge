#!/usr/bin/env python3
"""Tactician's Forge — privacy-respecting traffic report (Reborn, 21 Dec 2026).

WHY THIS EXISTS, AND WHAT IT IS NOT
Jordon asked "can we monitor traffic of people using it?" The site's
standing rule — printed in the footer of the site AND the app — is
"No accounts · No ads · No analytics". Adding Google Analytics,
Plausible, Umami or any JS beacon / cookie tracker would break that
promise and needs Jordon to lift the rule first. This script is the
part that does NOT break it:

  1. APK downloads: counted from the GitHub Releases API. GitHub
     already counts asset downloads itself; this only reads the
     public totals. No user data is collected by us.
  2. Website hits (ONLY when run on the VPS with --log): aggregates
     the Caddy access log the server already writes. Output is daily
     totals per page path — IP addresses and user agents are read
     only to be discarded, never printed, stored or exported.

No third party receives anything. No cookies. No per-visitor data.

Usage:
  python3 traffic_report.py                 # GitHub release downloads
  python3 traffic_report.py --log /var/log/caddy/js-tft.log --days 7
"""
import argparse
import json
import re
import sys
import urllib.request
from collections import Counter
from datetime import datetime, timedelta, timezone

REPO = "JSGamingggg/Tactician-s-Forge"


def github_downloads():
    url = f"https://api.github.com/repos/{REPO}/releases?per_page=30"
    req = urllib.request.Request(url, headers={"User-Agent": "tf-traffic-report"})
    with urllib.request.urlopen(req, timeout=20) as r:
        releases = json.load(r)
    rows = []
    total = 0
    for rel in releases:
        for asset in rel.get("assets", []):
            n = asset.get("download_count", 0)
            total += n
            rows.append((rel.get("tag_name") or rel.get("name") or "?", asset["name"], n))
    return rows, total


def log_report(path, days):
    cutoff = datetime.now(timezone.utc) - timedelta(days=days)
    per_day = Counter()
    per_page = Counter()
    total = 0
    with open(path, errors="replace") as f:
        for line in f:
            ts = None
            page = None
            try:
                e = json.loads(line)  # Caddy JSON log format
                ts = datetime.fromtimestamp(e["ts"], timezone.utc)
                uri = e["request"]["uri"]
                status = e.get("status", 0)
                if status >= 400:
                    continue
                page = uri.split("?")[0]
            except Exception:
                m = re.search(r"\[(\d{2}/[A-Za-z]{3}/\d{4})[^\]]*\]\s+\"\w+\s+(\S+)", line)
                if not m:
                    continue
                ts = datetime.strptime(m.group(1), "%d/%b/%Y").replace(tzinfo=timezone.utc)
                page = m.group(2).split("?")[0]
            if ts < cutoff:
                continue
            # Only real page/asset views of the site itself.
            if page.endswith((".map", ".ico")) or page.startswith("/data/"):
                continue
            total += 1
            per_day[ts.strftime("%Y-%m-%d")] += 1
            per_page[page] += 1
    return total, per_day, per_page


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--log", help="Path to the Caddy access log (VPS only)")
    ap.add_argument("--days", type=int, default=7)
    args = ap.parse_args()

    print("== APK downloads (GitHub Releases, public totals) ==")
    try:
        rows, total = github_downloads()
        for tag, name, n in rows[:15]:
            print(f"  {tag:14} {name:45} {n}")
        print(f"  TOTAL downloads: {total}")
    except Exception as e:
        print(f"  unavailable: {e}", file=sys.stderr)

    if args.log:
        print(f"\n== Website hits, last {args.days} days (aggregate only, no IPs kept) ==")
        total, per_day, per_page = log_report(args.log, args.days)
        for day in sorted(per_day):
            print(f"  {day}: {per_day[day]}")
        print(f"  TOTAL: {total}")
        for page, n in per_page.most_common(15):
            print(f"  {n:6}  {page}")
    else:
        print("\n(website hits: run on the VPS with --log <caddy access log>)")


if __name__ == "__main__":
    main()
