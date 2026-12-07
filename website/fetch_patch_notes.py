#!/usr/bin/env python3
"""Tactician's Forge — fetch official Riot TFT patch notes at build time.

Automatically discovers the active TFT set's live and PBE patch-notes
articles from Riot's TFT game-updates index AND probes the current/next
minor versions for the active set, dropping older-set patches once a new
set is live.

Downloads each article, extracts the body from __NEXT_DATA__ JSON,
sanitizes the HTML to a safe subset (no images, scripts, styles, or
third-party site lists), and writes data/patch_notes.json atomically
(idempotently — only rewritten when patch content or versions change).

Usage: fetch_patch_notes.py <site-dir>
"""
import html as html_mod
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timezone
from html.parser import HTMLParser

NEWS_INDEX_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/"
PATCH_URL_FMT = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-%d-%d%s/"
MIN_SUPPORTED_SET = 19

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0 Safari/537.36")

ALLOWED_TAGS = {"p", "ul", "ol", "li", "strong", "em", "b", "i", "br",
                "blockquote", "a"}
DROP_TAGS = {"script", "style", "iframe", "video",
             "audio", "svg", "form", "button", "noscript"}
DROP_VOID_TAGS = {"img", "meta", "link", "input", "hr"}

# Scheduled live go-live dates. Notes publishing early (usually the day
# before) must NOT flip the LIVE patch label before this date.
PATCH_GO_LIVE = {"19.2": "2026-12-15"}


def patch_is_live(patch, today=None):
    go = PATCH_GO_LIVE.get(str(patch or ""))
    if not go:
        return True
    from datetime import date
    return (today or date.today()).isoformat() >= go


PATCH_SLUG_RE = re.compile(
    r"/en-us/news/game-updates/teamfight-tactics-patch-(\d+)-(\d+)([a-z]?)(?:-pbe)?/?",
    re.I,
)


class Sanitizer(HTMLParser):
    """Whitelist HTML sanitizer: keeps safe text tags, drops the rest."""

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


def parse_patch_key(key):
    """Parse '19.2b-pbe' -> (major:int, minor:int, letter:str, is_pbe:bool)."""
    m = re.match(r"^(\d+)\.(\d+)([a-z]?)(-pbe)?$", str(key or "").strip().lower())
    if not m:
        return (0, 0, "", False)
    return (int(m.group(1)), int(m.group(2)), m.group(3) or "", bool(m.group(4)))


def detect_active_set(site_dir):
    best = MIN_SUPPORTED_SET
    for fname in ("set19_comps.json", "set19_pbe_catalog_preload.json"):
        p = os.path.join(site_dir, "data", fname)
        if not os.path.isfile(p):
            continue
        try:
            with open(p, encoding="utf-8") as fh:
                obj = json.load(fh)
            for k in ("set", "setNumber"):
                v = obj.get(k)
                if isinstance(v, int) and v > best:
                    best = v
            m = re.search(r"Set\s*(\d+)", str(obj.get("setName") or ""), re.I)
            if m and int(m.group(1)) > best:
                best = int(m.group(1))
        except Exception:
            pass
    return best


def discover_patch_candidates(active_set, old_patches):
    """Discover patch URLs for the active set from Riot's news index + probes.

    Returns (target_set, {patch_key: url}) containing ONLY the target set's
    live + next + PBE patches (older sets are dropped automatically).
    """
    found = {}
    code, index_html = fetch_page(NEWS_INDEX_URL)
    if code == 200 and index_html:
        for m in PATCH_SLUG_RE.finditer(index_html):
            maj = int(m.group(1))
            min_v = int(m.group(2))
            letter = (m.group(3) or "").lower()
            slug = m.group(0).rstrip("/")
            is_pbe = slug.lower().endswith("-pbe")
            if maj < active_set or min_v > 30:
                continue
            key = "%d.%d%s%s" % (maj, min_v, letter, "-pbe" if is_pbe else "")
            found[key] = "https://teamfighttactics.leagueoflegends.com" + slug + "/"

    # Include existing published current-set keys so a transient index
    # failure keeps tracking them. Never carry forward old not-published
    # probes: doing so ratcheted the "highest minor" upward on every run
    # (19.2 -> 19.3 -> ... -> 19.118), making each build probe over a
    # hundred dead URLs while holding the deploy lock.
    for k, v in (old_patches or {}).items():
        maj, minor, _, _ = parse_patch_key(k)
        if (maj >= active_set and minor <= 30 and isinstance(v, dict)
                and v.get("status") == "published" and v.get("sourceUrl")):
            found.setdefault(k, v["sourceUrl"])

    # Determine the highest set that has a live or discovered patch
    target_set = active_set
    live_minors = []
    for k in found:
        maj, min_v, _, is_pbe = parse_patch_key(k)
        if maj == target_set and not is_pbe:
            live_minors.append(min_v)

    highest_minor = max(live_minors) if live_minors else 1
    # Always probe current minor, next minor, and next minor PBE for target_set
    for minor in sorted({1, highest_minor, highest_minor + 1}):
        live_k = "%d.%d" % (target_set, minor)
        found.setdefault(live_k, PATCH_URL_FMT % (target_set, minor, ""))
    pbe_minor = highest_minor + 1
    pbe_k = "%d.%d-pbe" % (target_set, pbe_minor)
    found.setdefault(pbe_k, PATCH_URL_FMT % (target_set, pbe_minor, "-pbe"))

    # Keep strictly target_set patches (older sets dropped)
    filtered = {
        k: u for k, u in found.items()
        if parse_patch_key(k)[0] == target_set
    }
    return target_set, filtered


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


def compute_patch_summary(target_set, patches):
    """Derive livePatch, nextPatch, and pbePatch strings from fetched patches."""
    live_published = []
    live_all = []
    pbe_keys = []
    for k, v in patches.items():
        maj, min_v, letter, is_pbe = parse_patch_key(k)
        if maj != target_set:
            continue
        if is_pbe:
            pbe_keys.append((min_v, letter, k, v.get("status") == "published"))
        else:
            live_all.append((min_v, letter, k))
            if v.get("status") == "published":
                live_published.append((min_v, letter, k))

    # Only patches whose scheduled go-live date has arrived count as LIVE,
    # even if their notes are already published.
    live_now = [x for x in live_published if patch_is_live(x[2])]
    if live_now:
        live_now.sort()
        live_min, _, live_key = live_now[-1]
    elif live_published:
        # Every published patch is still pre-go-live (notes out early):
        # LIVE is the minor before the earliest of them, if that exists.
        live_published.sort()
        first_min = live_published[0][0]
        if first_min > 1:
            live_min = first_min - 1
            live_key = "%d.%d" % (target_set, live_min)
        else:
            live_min, live_key = first_min, ""
    elif live_all:
        live_all.sort()
        live_min, _, live_key = live_all[0][0], ""
    else:
        live_min, live_key = 1, ""
    if not live_key:
        # Unknown LIVE patch: say so (empty) rather than guessing 19.1.
        next_key = "%d.%d" % (target_set, live_min)
        pbe_key = "%d.%d-pbe" % (target_set, live_min)
        return live_key, next_key, re.sub(r"-pbe$", "-PBE", pbe_key, flags=re.I)

    next_key = "%d.%d" % (target_set, live_min + 1)
    # Pick matching PBE key (prefer next minor's PBE)
    pbe_key = "%d.%d-pbe" % (target_set, live_min + 1)
    if pbe_keys:
        published_pbes = [p for p in pbe_keys if p[3] and p[0] > live_min]  # PBE is the NEXT patch; after go-live the old <live>-pbe must not linger
        if published_pbes:
            published_pbes.sort()
            pbe_key = published_pbes[-1][2]
    pbe_display = re.sub(r"-pbe$", "-PBE", pbe_key, flags=re.I)
    return live_key, next_key, pbe_display


def main(argv):
    if len(argv) < 2:
        print("usage: fetch_patch_notes.py <site-dir>", file=sys.stderr)
        return 2
    site_dir = argv[1]
    out_path = os.path.join(site_dir, "data", "patch_notes.json")
    old_doc = {}
    old_patches = {}
    if os.path.exists(out_path):
        try:
            with open(out_path, encoding="utf-8") as fh:
                old_doc = json.load(fh)
                old_patches = old_doc.get("patches", {}) or {}
        except Exception:
            old_doc, old_patches = {}, {}

    active_set = detect_active_set(site_dir)
    target_set, candidates = discover_patch_candidates(active_set, old_patches)

    # Sort keys deterministically (oldest minor to newest minor, live before pbe)
    ordered_keys = sorted(
        candidates.keys(),
        key=lambda k: (parse_patch_key(k)[0], parse_patch_key(k)[1], parse_patch_key(k)[3], parse_patch_key(k)[2]),
    )

    patches = {}
    wrote_any = False
    for key in ordered_keys:
        url = candidates[key]
        code, html_text = fetch_page(url)
        if code == 404:
            print("  %s: not published yet (404)" % key)
            patches[key] = {"status": "not-published", "sourceUrl": url}
            wrote_any = True
            continue
        if code != 200 or not html_text:
            print("  %s: fetch failed (http %s) — keeping previous entry" % (key, code))
            if key in old_patches:
                patches[key] = old_patches[key]
            else:
                patches[key] = {"status": "not-published", "sourceUrl": url}
            continue
        try:
            patches[key] = parse_notes(html_text, url)
            print("  %s: published (%d sections)" % (key, len(patches[key]["sections"])))
            wrote_any = True
        except Exception as e:
            print("  %s: parse failed (%s) — keeping previous entry" % (key, e))
            if key in old_patches:
                patches[key] = old_patches[key]
            else:
                patches[key] = {"status": "not-published", "sourceUrl": url}

    if not wrote_any and not old_patches:
        print("no patch notes could be fetched and no previous copy exists")
        return 1

    # Copyright: never store/serve the full reproduced notes text.
    # Keep only status/title/date/link; readers go to the original.
    for _k, _v in list(patches.items()):
        if isinstance(_v, dict):
            patches[_k] = {kk: _v[kk] for kk in ("status", "title", "published", "sourceUrl") if kk in _v}

    # Ensure the derived nextPatch and pbePatch keys exist in patches
    live_patch, next_patch, pbe_patch = compute_patch_summary(target_set, patches)
    pbe_key = pbe_patch.lower()
    if next_patch not in patches:
        maj, mn, _, _ = parse_patch_key(next_patch)
        patches[next_patch] = {"status": "not-published", "sourceUrl": PATCH_URL_FMT % (maj, mn, "")}
    if pbe_key not in patches:
        maj, mn, _, _ = parse_patch_key(pbe_key)
        patches[pbe_key] = {"status": "not-published", "sourceUrl": PATCH_URL_FMT % (maj, mn, "-pbe")}

    # Idempotent check: skip rewrite if nothing materially changed
    same = (
        old_doc.get("set") == target_set
        and old_doc.get("livePatch") == live_patch
        and old_doc.get("nextPatch") == next_patch
        and old_doc.get("pbePatch") == pbe_patch
        and old_doc.get("patches") == patches
    )
    if same:
        print("patch notes unchanged (set=%d live=%s pbe=%s)" % (target_set, live_patch, pbe_patch))
        return 0

    payload = {
        "set": target_set,
        "livePatch": live_patch,
        "nextPatch": next_patch,
        "pbePatch": pbe_patch,
        "fetchedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "patches": patches,
    }
    tmp = out_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False)
    os.replace(tmp, out_path)
    print("patch notes written: %s (set=%d live=%s pbe=%s)" % (out_path, target_set, live_patch, pbe_patch))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
