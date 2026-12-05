#!/usr/bin/env python3
"""TFT's Helper — fetch official Riot TFT patch notes at build time.

Downloads the official patch-notes article for each patch from Riot's
TFT news site, extracts the article body from the page's __NEXT_DATA__
JSON (patchNotesRichText + characterChanges blades), sanitizes the HTML
to a safe subset (paragraphs, lists, emphasis, links — no images, no
scripts, no styles, no tracking), and writes data/patch_notes.json.

Why build-time: the site is static and the client must never fetch Riot
directly — and the fetch URL must never appear in served files (it lives
only here, like fetch_comps.py). The Patches page renders the stored
notes inline under each patch card; if a patch's notes aren't published
yet (19.2 and 19.2-PBE both 404 as of 5 Dec 2026) the page falls back
to the Riot link-out instead of an empty section.

Usage: fetch_patch_notes.py <site-dir>
  Reads <site-dir>/data/patch_notes.json first (kept as the fallback).
  Writes it atomically (tmp + replace).
  Exit 0 if the file was written (even if some patches are unpublished);
  exit 1 only if nothing could be written — build.sh then keeps the
  committed copy.
"""
import html as html_mod
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timezone
from html.parser import HTMLParser

PATCHES = {
    "19.1": "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-1/",
    "19.2": "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2/",
    "19.2-pbe": "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2-pbe/",
}
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0 Safari/537.36")

ALLOWED_TAGS = {"p", "ul", "ol", "li", "strong", "em", "b", "i", "br",
                "blockquote", "a"}
# Tags whose entire subtree is dropped (no text kept).
DROP_TAGS = {"script", "style", "iframe", "video",
             "audio", "svg", "form", "button", "noscript"}
# Void tags to drop outright — they never get an end tag, so they must
# NOT touch the drop depth (a <meta> inside a paragraph would otherwise
# swallow the rest of the document).
DROP_VOID_TAGS = {"img", "meta", "link", "input", "hr"}


class Sanitizer(HTMLParser):
    """Whitelist HTML sanitizer: keeps safe text tags, drops the rest.

    Unknown tags are unwrapped (their text is kept, the tag is not).
    Only <a href> survives, and only http(s) targets. All other
    attributes are stripped. Empty paragraphs/list items are dropped.
    """

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.out = []
        self.drop_depth = 0

    def handle_starttag(self, tag, attrs):
        if tag in DROP_VOID_TAGS:
            return
        if tag in DROP_TAGS:
            self.drop_depth += 1
            return
        if self.drop_depth:
            return
        if tag not in ALLOWED_TAGS:
            return
        if tag == "a":
            href = dict(attrs).get("href", "")
            if href.startswith(("http://", "https://")):
                self.out.append('<a href="%s" target="_blank" rel="noopener noreferrer">'
                                % html_mod.escape(href, quote=True))
            else:
                self.out.append("<a>")
            return
        if tag == "br":
            self.out.append("<br>")
            return
        self.out.append("<%s>" % tag)

    def handle_endtag(self, tag):
        if tag in DROP_VOID_TAGS:
            return
        if tag in DROP_TAGS:
            self.drop_depth = max(0, self.drop_depth - 1)
            return
        if self.drop_depth:
            return
        if tag in ALLOWED_TAGS and tag not in ("br", "a"):
            self.out.append("</%s>" % tag)
        elif tag == "a":
            self.out.append("</a>")

    def handle_data(self, data):
        if self.drop_depth:
            return
        self.out.append(html_mod.escape(data))

    def result(self):
        s = "".join(self.out)
        # Drop empty paragraphs / list items left behind by stripped tags.
        s = re.sub(r"<p>(\s|&nbsp;|<br>)*</p>", "", s)
        s = re.sub(r"<li>(\s|&nbsp;|<br>)*</li>", "", s)
        s = re.sub(r"<ul>(\s|&nbsp;|<br>)*</ul>", "", s)
        s = re.sub(r"<blockquote>(\s|&nbsp;|<br>)*</blockquote>", "", s)
        s = s.replace("&nbsp;", " ")
        return s.strip()


def sanitize(body):
    if not body:
        return ""
    p = Sanitizer()
    try:
        p.feed(body)
        p.close()
    except Exception:
        return ""
    return p.result()


def fetch_page(url):
    """Return (http_code, html_text). Network errors give (0, '')."""
    try:
        r = subprocess.run(
            ["curl", "-sSL", "--retry", "2", "--max-time", "30",
             "-A", UA, "-w", "\n__CODE__:%{http_code}", url],
            capture_output=True, timeout=60,
        )
    except Exception:
        return 0, ""
    text = r.stdout.decode("utf-8", errors="ignore")
    m = re.search(r"\n__CODE__:(\d+)\s*$", text)
    if not m:
        return 0, ""
    return int(m.group(1)), text[:m.start()]


def parse_notes(html_text, url):
    """Extract the article from a Riot news page's __NEXT_DATA__ JSON."""
    m = re.search(r'<script id="__NEXT_DATA__" type="application/json">(.*?)</script>',
                  html_text, re.S)
    if not m:
        raise ValueError("no __NEXT_DATA__ in page")
    data = json.loads(m.group(1))
    page = data["props"]["pageProps"]["page"]
    blades = page.get("blades", [])
    mast = next((b for b in blades if b.get("type") == "articleMasthead"), {})
    title = mast.get("title") or ""
    published = (mast.get("publishDate") or "")[:10]
    intro = ""
    sections = []
    for blade in blades:
        t = blade.get("type")
        if t == "patchNotesRichText":
            intro = sanitize((blade.get("richText") or {}).get("body") or "")
        elif t == "characterChanges":
            heading = blade.get("title") or ""
            blocks = []
            for ch in blade.get("characters", []):
                for c in ch.get("changes", []):
                    # The site never names third-party feed/tool sites in
                    # visible text (stats are "Community Data"), so Riot's
                    # "3RD PARTY FRIENDS" link list is dropped here — the
                    # rest of the official notes is rendered in full.
                    if (c.get("title") or "").strip().upper() == "3RD PARTY FRIENDS":
                        continue
                    body = sanitize((c.get("description") or {}).get("body") or "")
                    if not body and not c.get("title"):
                        continue
                    blocks.append({"title": c.get("title") or "", "html": body})
            if blocks:
                sections.append({"heading": heading, "blocks": blocks})
    if not title and not sections:
        raise ValueError("no article content in __NEXT_DATA__")
    return {"status": "published", "title": title, "published": published,
            "sourceUrl": url, "intro": intro, "sections": sections}


def main(argv):
    if len(argv) < 2:
        print("usage: fetch_patch_notes.py <site-dir>", file=sys.stderr)
        return 2
    site_dir = argv[1]
    out_path = os.path.join(site_dir, "data", "patch_notes.json")
    old = {}
    if os.path.exists(out_path):
        try:
            with open(out_path, encoding="utf-8") as fh:
                old = json.load(fh).get("patches", {}) or {}
        except Exception:
            old = {}

    patches = {}
    wrote_any = False
    for key, url in PATCHES.items():
        code, html_text = fetch_page(url)
        if code == 404:
            print("  %s: not published yet (404)" % key)
            patches[key] = {"status": "not-published", "sourceUrl": url}
            wrote_any = True
            continue
        if code != 200 or not html_text:
            print("  %s: fetch failed (http %s) — keeping previous entry" % (key, code))
            if key in old:
                patches[key] = old[key]
            else:
                patches[key] = {"status": "not-published", "sourceUrl": url}
            continue
        try:
            patches[key] = parse_notes(html_text, url)
            print("  %s: published (%d sections)" % (key, len(patches[key]["sections"])))
            wrote_any = True
        except Exception as e:
            print("  %s: parse failed (%s) — keeping previous entry" % (key, e))
            if key in old:
                patches[key] = old[key]
            else:
                patches[key] = {"status": "not-published", "sourceUrl": url}

    if not wrote_any and not old:
        print("no patch notes could be fetched and no previous copy exists")
        return 1
    payload = {
        "fetchedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "patches": patches,
    }
    tmp = out_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False)
    os.replace(tmp, out_path)
    print("patch notes written: %s" % out_path)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
