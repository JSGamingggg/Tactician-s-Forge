#!/usr/bin/env python3
"""Offline website checks for Tactician's Forge (no network).

Usage: python3 check_website.py [site-dir]   (default: this script's dir)
Works on the source tree and on a staged build directory. Fails (exit 1)
on: visible/served source or feed names, any email address or assembled
email parts in served JS/HTML, any account/sign-in remnants in served
files (accounts were removed 7 Dec 2026 — no auth script, no external
account service, favourites and the saved Riot ID are device-only),
privacy/terms text that does not match that no-accounts reality,
placeholder comp stats presented as real, unlock-count claims that
disagree with the data, a hand-bumped service worker version, missing
SEO files/meta, US "favorite" spelling in served UI code, and catalog
version hashes that do not match the data files.
"""
import hashlib
import json
import os
import re
import sys

FORBIDDEN = ("metatft", "tftacademy", "mobalytics", "blitz.gg", "lolchess",
             "tactics.tools", "op.gg", "communitydragon", "data dragon",
             "ddragon", "sunderarmor")
EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")


def catalog_sha256(path):
    """Mirror publish_catalog_ping.catalog_sha256 (canonical content hash)."""
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
    if isinstance(data, dict):
        data.pop("sourceUrl", None)

    def norm(v):
        if isinstance(v, dict):
            return {k: norm(x) for k, x in v.items()}
        if isinstance(v, list):
            return [norm(x) for x in v]
        if isinstance(v, str) and v.startswith(("http://", "https://", "assets/")):
            return v.rsplit("/", 1)[-1]
        return v

    blob = json.dumps(norm(data), ensure_ascii=False, sort_keys=True,
                      separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(blob).hexdigest()


def strip_js_noncode(js):
    """Blank out comments, string literals, template-literal text and
    regex literals, leaving only executable code (template ${...}
    interpolations are kept). Lets the undefined-call check below scan
    real code without prose false positives."""
    out = []
    i, n = 0, len(js)
    stack = []  # 'tpl' for a template literal, int brace-depth in ${...}
    state = "code"
    in_class = False
    last_sig = ""
    last_word = ""
    word_buf = ""
    regex_prev_chars = set("(=,:[!&|?{};+-*%~^<>")
    regex_prev_words = {"return", "typeof", "case", "in", "of", "new",
                        "delete", "void", "instanceof", "yield", "await",
                        "do", "else"}
    while i < n:
        ch = js[i]
        nxt = js[i + 1] if i + 1 < n else ""
        if state == "code":
            if ch == "/" and nxt == "/":
                state = "line"; i += 2; continue
            if ch == "/" and nxt == "*":
                state = "block"; i += 2; continue
            if ch == "/" and (last_sig in regex_prev_chars
                              or last_word in regex_prev_words
                              or last_sig == ""):
                state = "regex"; in_class = False
                out.append(" "); i += 1; continue
            if ch == "'":
                state = "sq"; out.append(" "); i += 1; continue
            if ch == '"':
                state = "dq"; out.append(" "); i += 1; continue
            if ch == "`":
                stack.append("tpl"); state = "tpl"
                out.append(" "); i += 1; continue
            if stack and stack[-1] != "tpl":
                if ch == "{":
                    stack[-1] += 1
                elif ch == "}":
                    stack[-1] -= 1
                    if stack[-1] == 0:
                        stack.pop(); state = "tpl"
                        out.append(" "); i += 1; continue
            out.append(ch)
            if ch.isalnum() or ch in "_$":
                word_buf += ch
                last_sig = ch
            else:
                if word_buf:
                    last_word = word_buf; word_buf = ""
                if not ch.isspace():
                    last_sig = ch
            i += 1; continue
        if state == "line":
            if ch == "\n":
                state = "code"; out.append(ch)
            else:
                out.append(" ")
            i += 1; continue
        if state == "block":
            if ch == "*" and nxt == "/":
                state = "code"; i += 2; continue
            out.append("\n" if ch == "\n" else " ")
            i += 1; continue
        if state == "regex":
            if ch == "\\":
                out.append("  "); i += 2; continue
            if ch == "[":
                in_class = True
            elif ch == "]":
                in_class = False
            elif ch == "/" and not in_class:
                state = "code"; last_sig = "/"; last_word = ""; word_buf = ""
                out.append(" "); i += 1; continue
            elif ch == "\n":
                state = "code"; out.append(ch); i += 1; continue
            out.append(" ")
            i += 1; continue
        if state in ("sq", "dq"):
            q = "'" if state == "sq" else '"'
            if ch == "\\":
                out.append("  "); i += 2; continue
            if ch == q:
                state = "code"; last_sig = q; last_word = ""; word_buf = ""
            out.append(" ")
            i += 1; continue
        if state == "tpl":
            if ch == "\\":
                out.append("  "); i += 2; continue
            if ch == "`":
                stack.pop(); state = "code"; last_sig = "`"
                last_word = ""; word_buf = ""
                out.append(" "); i += 1; continue
            if ch == "$" and nxt == "{":
                stack.append(1); state = "code"
                out.append(" "); i += 2; continue
            out.append("\n" if ch == "\n" else " ")
            i += 1; continue
    return "".join(out)


def main(argv):
    site = argv[1] if len(argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    errors = []

    def read(rel):
        p = os.path.join(site, rel)
        if not os.path.isfile(p):
            errors.append("missing file: %s" % rel)
            return ""
        with open(p, encoding="utf-8", errors="replace") as fh:
            return fh.read()

    def load_json(rel):
        txt = read(rel)
        if not txt:
            return None
        try:
            return json.loads(txt)
        except ValueError as e:
            errors.append("%s is not valid JSON: %s" % (rel, e))
            return None

    served = {rel: read(rel) for rel in
              ("index.html", "app.js", "sw.js", "style.css",
               "robots.txt", "sitemap.xml")}
    data = {rel: load_json("data/" + rel) for rel in
            ("set19_comps.json", "set19_guides.json", "patch_notes.json",
             "set19_trait_details.json", "catalog_version.json",
             "set19_pbe_catalog_preload.json", "teamplanner_codes.json",
             "augment_tiers.json", "item_best_use.json", "comp_explainers.json",
             "comp_difficulty.json")}

    # --- forbidden source/feed names + email in served code/data --------
    for rel, txt in served.items():
        low = txt.lower()
        for bad in FORBIDDEN:
            if bad in low:
                errors.append("forbidden source name %r in %s" % (bad, rel))
        if EMAIL_RE.search(txt):
            errors.append("email address in served file %s" % rel)
        if "mailto:" in low or "gmail" in low:
            errors.append("assembled email / mailto in served file %s" % rel)
    for rel in ("set19_comps.json", "set19_guides.json",
                "set19_trait_details.json", "patch_notes.json",
                "teamplanner_codes.json"):
        if data.get(rel) is None:
            continue
        blob = json.dumps(data[rel]).lower()
        for bad in FORBIDDEN:
            if bad in blob:
                errors.append("forbidden source name %r in data/%s" % (bad, rel))
        if EMAIL_RE.search(blob):
            errors.append("email address in data/%s" % rel)

    # --- en-GB: no US "favorite" in served UI code ----------------------
    for rel in ("index.html", "app.js"):
        if re.search(r"favorit", served[rel], re.I):
            errors.append("US spelling 'favorite' in %s (use favourites)" % rel)

    # --- app.js: no calls to undefined functions -------------------------
    # 27 Dec 2026: renderHome() called homePatchStampHtml() after its
    # definition was dropped from app.js. The ReferenceError killed the
    # render, leaving the Tonight home blank on the website AND in the
    # APK (same app.js in a WebView), while every other check passed.
    # Catch the whole class: a bare identifier call in app.js code with
    # no definition in the file and not a browser/JS builtin.
    JS_BUILTINS = {
        "if", "for", "while", "switch", "catch", "return", "typeof", "new",
        "do", "else", "function", "var", "let", "const", "of", "in",
        "instanceof", "void", "delete", "yield", "await", "case",
        "Number", "String", "Boolean", "Array", "Object", "Math", "JSON",
        "Date", "Promise", "Set", "Map", "WeakMap", "WeakSet", "parseInt",
        "parseFloat", "isNaN", "isFinite", "encodeURIComponent",
        "decodeURIComponent", "encodeURI", "decodeURI", "fetch",
        "setTimeout", "setInterval", "clearTimeout", "clearInterval",
        "requestAnimationFrame", "cancelAnimationFrame", "alert", "confirm",
        "prompt", "URL", "URLSearchParams", "Intl", "RegExp", "Error",
        "TypeError", "RangeError", "Symbol", "Blob", "File", "FileReader",
        "Image", "Event", "CustomEvent", "DOMParser", "AbortController",
        "structuredClone", "queueMicrotask", "atob", "btoa", "Notification",
        "TextEncoder", "TextDecoder", "FormData", "Uint8Array",
        "ArrayBuffer", "Proxy", "Reflect",
    }
    code = strip_js_noncode(served["app.js"])
    defined = set(re.findall(r"function\s+([A-Za-z_$][\w$]*)\s*\(", code))
    defined |= set(re.findall(r"(?:const|let|var)\s+([A-Za-z_$][\w$]*)\s*=",
                              code))
    defined |= set(re.findall(
        r"(?<![\w$.])([A-Za-z_$][\w$]*)\s*=\s*(?:async\s*)?function", code))
    defined |= set(re.findall(
        r"(?<![\w$.])([A-Za-z_$][\w$]*)\s*\([^()]*\)\s*\{", code))
    for name in sorted(set(re.findall(r"(?<![\w$.])([A-Za-z_$][\w$]*)\s*\(",
                                      code))):
        if name not in defined and name not in JS_BUILTINS:
            errors.append("app.js calls undefined function %s()" % name)

    # --- no accounts (removed 7 Dec 2026) --------------------------------
    # No sign-in UI, no account script/config in the served tree, and no
    # external account service named or loaded by served code. The build
    # scripts must not stage, require or push to one either.
    ACCOUNT_FORBIDDEN = ("firebase", "firestore", "tfhauth", "authbtn",
                         "auth.js", "firebase-config", "sign in", "sign-in",
                         "sign out", "sign-out", "google account",
                         "delete my account", "synccard", "renderprofile",
                         "sharedcatalog")
    for rel, txt in served.items():
        low = txt.lower()
        for bad in ACCOUNT_FORBIDDEN:
            if bad in low:
                errors.append("account remnant %r in served file %s" % (bad, rel))
    for rel in ("auth.js", "firebase-config.js"):
        if os.path.isfile(os.path.join(site, rel)):
            errors.append("account file still present in checked tree: %s" % rel)
    for rel in ("build.sh", "refresh_comps.sh", "poll.sh",
                "publish_catalog_ping.py"):
        p = os.path.join(site, rel)
        if not os.path.isfile(p):
            continue
        with open(p, encoding="utf-8", errors="replace") as fh:
            low = fh.read().lower()
        for bad in ("firebase", "firestore", "auth.js", "sharedcatalog"):
            if bad in low:
                errors.append("account remnant %r in %s" % (bad, rel))
        if rel in ("build.sh", "refresh_comps.sh") and "--push-only" in low:
            errors.append("%s still runs the removed external push" % rel)

    # --- privacy/terms accuracy (no-accounts reality) --------------------
    app_js = served["app.js"]
    for needle in ("no user accounts", "local storage", "service worker",
                   "no contact form", "collect no personal data",
                   "does not keep access logs", "Copyright / takedown",
                   "DISCORD_INVITE_URL",
                   "not endorsed by or affiliated with Riot Games",
                   "saved on this device only"):
        if needle not in app_js:
            errors.append("app.js privacy/terms missing %r" % needle)
    for bad in ("/api/contact", "/api/player", "#/contact", "renderContact"):
        if bad in app_js:
            errors.append("personal-data endpoint %r still in app.js" % bad)
    if 'page === "profile"' not in app_js or '"#/forge"' not in app_js:
        errors.append("app.js missing old #/profile -> #/forge redirect")

    # --- placeholder stats guard ----------------------------------------
    comps = data.get("set19_comps.json") or {}
    for env in ("live", "pbe"):
        for c in comps.get(env) or []:
            if c.get("statsForming") or not c.get("games"):
                for k in ("avgPlacement", "top4Rate", "winRate", "pickRate"):
                    if c.get(k) is not None:
                        errors.append(
                            "placeholder stat %s=%r on stats-forming comp %s"
                            % (k, c.get(k), c.get("id")))
            elif c.get("avgPlacement") is None:
                errors.append("comp %s has games but no avgPlacement" % c.get("id"))
            if c.get("tier") == "X" and c.get("avgPlacement") is not None:
                errors.append(
                    "comp %s is unrated (X) but has real stats avg %r"
                    % (c.get("id"), c.get("avgPlacement")))

    # --- unlock count: data is truth, docs/UI must not claim otherwise --
    guides = data.get("set19_guides.json") or {}
    unlocks = guides.get("unlocks") or []
    if not unlocks:
        errors.append("guides unlocks missing/empty")
    for rel in ("app.js", "README.md"):
        p = os.path.join(site, rel)
        if not os.path.isfile(p):
            continue
        with open(p, encoding="utf-8", errors="replace") as fh:
            txt = fh.read()
        for m in re.finditer(r"(\d+)\s+(?:unlockable|locked|unlock conditions|unlocks)\b", txt):
            if int(m.group(1)) != len(unlocks):
                errors.append("%s claims %s unlocks, data has %d"
                              % (rel, m.group(1), len(unlocks)))
        for m in re.finditer(r"all\s+(\d+)\b[^\n]{0,40}unlock", txt, re.I):
            if int(m.group(1)) != len(unlocks):
                errors.append("%s claims all %s unlocks, data has %d"
                              % (rel, m.group(1), len(unlocks)))


    # --- level guides: unlockable champions never before their unlock ---
    UNLOCK_EARLIEST = {
        "Kobuko": 4, "Ashe": 4, "Samira": 4, "Seraphine": 4, "Evelynn": 4,
        "Lulu": 5, "Tristana": 5, "Tibbers": 5,
        "Alistar": 7, "Alune": 7, "Jinx": 7, "Kayle": 7, "Vayne": 7,
        "Yasuo": 7, "Zac": 7, "Pyke": 7, "Thresh": 7, "Taliyah": 7,
        "Akali KDA": 8, "Akali True Damage": 8, "Aphelios": 8, "Gwen": 8,
        "Janna": 8, "Lee Sin": 8, "Mordekaiser": 8, "Teemo": 8,
        "Wukong": 8, "Vladimir": 8, "Rakan": 8,
        "Baron Nashor": 9, "Smeech": 9, "Sona": 10,
    }
    def stage_max(label):
        if "+" in label or "Late" in label or "Cap" in label:
            return 10
        m = re.search(r"Level\s*(\d+)(?:\s*[\u2013-]\s*(\d+))?", label)
        return int(m.group(2) or m.group(1)) if m else 10
    for env in ("live", "pbe"):
        for c in comps.get(env) or []:
            for u in c.get("early") or []:
                if UNLOCK_EARLIEST.get(u.get("unit"), 1) > 5:
                    errors.append("early board unlock too early: %s %s"
                                  % (c.get("title"), u.get("unit")))
            for st in c.get("levelGuide") or []:
                mx = stage_max(st.get("label") or "")
                for u in st.get("units") or []:
                    if UNLOCK_EARLIEST.get(u, 1) > mx:
                        errors.append(
                            "level guide unlock too early: %s %s %s (lvl %d)"
                            % (c.get("title"), st.get("label"), u,
                               UNLOCK_EARLIEST[u]))
            # Stage boards (Lane W3): when fetch_comps.py has emitted
            # them, each board must be a valid hex placement of exactly
            # the stage's own units — early = the comp's early list,
            # mid = a subset of the level guide's second-stage units
            # (only units with final-board item/star data are placed).
            sb = c.get("stageBoards") or {}
            for bname in ("early", "mid"):
                board = sb.get(bname)
                if board is None:
                    continue
                if not isinstance(board, list):
                    errors.append("stage board %s not a list: %s"
                                  % (bname, c.get("title")))
                    continue
                cells = set()
                for h in board:
                    if not isinstance(h, dict) or not h.get("unit"):
                        errors.append("stage board %s bad entry: %s"
                                      % (bname, c.get("title")))
                        continue
                    r, col = h.get("row"), h.get("col")
                    if not (isinstance(r, int) and 0 <= r <= 3
                            and isinstance(col, int) and 0 <= col <= 6):
                        errors.append("stage board %s position out of "
                                      "range: %s %s" % (bname, c.get("title"),
                                                         h.get("unit")))
                    if (r, col) in cells:
                        errors.append("stage board %s cell clash: %s"
                                      % (bname, c.get("title")))
                    cells.add((r, col))
                units = sorted(h.get("unit") for h in board
                               if isinstance(h, dict))
                if bname == "early":
                    want = sorted(u.get("unit") for u in c.get("early") or []
                                  if isinstance(u, dict) and u.get("unit"))
                    if units != want:
                        errors.append("stage board early units differ from "
                                      "the early list: %s" % c.get("title"))
                else:
                    lg = c.get("levelGuide") or []
                    allowed = set((lg[1].get("units") or [])
                                  if len(lg) > 1 else [])
                    if not set(units) <= allowed:
                        errors.append("stage board mid units outside the "
                                      "level guide mid stage: %s"
                                      % c.get("title"))

    # --- service worker version: derived, never hand-bumped -------------
    sw = served["sw.js"]
    if "__BUILD_HASH__" in sw:
        pass  # source tree: build.sh substitutes the staged copy
    elif re.search(r'const CACHE = "tfh-[0-9a-f]{8,}"', sw):
        pass  # staged build: hash-derived version
    else:
        errors.append("sw.js cache version is not build-hash derived")
    build_sh = os.path.join(site, "build.sh")
    if os.path.isfile(build_sh):
        with open(build_sh, encoding="utf-8", errors="replace") as fh:
            if "__BUILD_HASH__" not in fh.read():
                errors.append("build.sh does not substitute __BUILD_HASH__")

    # --- SEO -------------------------------------------------------------
    index = served["index.html"]
    for needle in ('rel="canonical"', 'property="og:title"',
                   'property="og:description"', 'property="og:image"',
                   'name="twitter:card"', 'lang="en-GB"',
                   'name="description"'):
        if needle not in index:
            errors.append("index.html missing %s" % needle)
    if "Sitemap:" not in served["robots.txt"]:
        errors.append("robots.txt missing Sitemap line")
    # Audit #63 (27 Dec 2026): fragment URLs in a sitemap are stripped
    # by crawlers — dead weight that inflates the SEO inventory. The
    # sitemap must list only real URLs; the hash routes themselves
    # still have to exist in the app (checked just below).
    if "js-tft.co.uk/#" in served["sitemap.xml"]:
        errors.append("sitemap.xml still carries fragment (#) URLs")
    for route in ("builder", "finder"):
        if 'page === "%s"' % route not in served["app.js"]:
            errors.append("app.js missing #/%s route" % route)
    # Monetisation (29 Dec 2026): the support page must exist, the
    # config must be present, and the sponsor slot's link must stay
    # rel="sponsored" (a paid link search engines must not read as an
    # endorsement) with its visible "Sponsor" label.
    if 'page === "support"' not in served["app.js"]:
        errors.append("app.js missing #/support route")
    if "MONETISATION" not in served["app.js"]:
        errors.append("app.js missing MONETISATION config")
    if "sponsored noopener" not in served["app.js"]:
        errors.append("app.js sponsor slot link is not rel=sponsored")
    if "sponsor-label" not in served["app.js"]:
        errors.append("app.js sponsor slot lost its visible Sponsor label")
    # SEO static pages (website-only): when generated pages are present
    # (staged build), they must carry canonical/OG/JSON-LD, name no source,
    # and be listed in the sitemap. Source tree has no generated dirs.
    for rel in ("comps/index.html", "champions/index.html", "items/index.html"):
        pth = os.path.join(site, rel)
        if os.path.isfile(pth):
            with open(pth, encoding="utf-8", errors="replace") as fh:
                txt = fh.read()
            for needle in ('rel="canonical"', 'property="og:title"',
                           'application/ld+json'):
                if needle not in txt:
                    errors.append("%s missing %s" % (rel, needle))
            for bad in FORBIDDEN:
                if bad in txt.lower():
                    errors.append("forbidden source name %r in %s" % (bad, rel))
            if ("https://js-tft.co.uk/" + rel.replace("index.html", "")) not in served["sitemap.xml"]:
                errors.append("sitemap.xml missing /%s" % rel.replace("index.html", ""))
    # Data-trust layer (16 Dec 2026): patch/sample/freshness labelling and
    # the honest no-rank-band note must stay on comp/tier surfaces.
    for needle in ("compTrustText", "sampleBand", "dataTrustNoteText",
                   "does not carry a rank band", "compMinGamesSel",
                   "large sample", "data updated"):
        if needle not in served["app.js"]:
            errors.append("app.js missing data-trust marker %r" % needle)
    for route in ("daily", "tierbuilder", "early"):
        if 'page === "%s"' % route not in served["app.js"]:
            errors.append("app.js missing #/%s route" % route)
    if "data/teamplanner_codes.json" not in served["sw.js"]:
        errors.append("sw.js CORE missing teamplanner_codes.json")
    if "data/augment_tiers.json" not in served["sw.js"]:
        errors.append("sw.js CORE missing augment_tiers.json")
    if "augtierlist" not in served["app.js"]:
        errors.append("app.js missing augtierlist route (Forge editorial augment tier list)")
    if "data/item_best_use.json" not in served["sw.js"]:
        errors.append("sw.js CORE missing item_best_use.json")
    if "itemexplorer" not in served["app.js"]:
        errors.append("app.js missing itemexplorer route (item combination explorer)")
    # --- Forge editorial item best-use: complete, labelled, no stats ---
    item_use = data.get("item_best_use.json")
    if item_use is None:
        errors.append("data/item_best_use.json missing or invalid")
    else:
        if "not stats" not in str(item_use.get("label") or ""):
            errors.append("item_best_use.json label must state it is not stats")
        entries = item_use.get("items") or {}
        vocab = set(item_use.get("tagsVocabulary") or [])
        for it in (data.get("set19_pbe_catalog_preload.json") or {}).get("items") or []:
            if not (it.get("combine") or []):
                continue  # best-use tags cover completed (craftable) items only
            e = entries.get(it.get("name"))
            if not e:
                errors.append("item_best_use.json missing craftable item %s" % it.get("name")); continue
            if not e.get("bestUse") or not isinstance(e.get("bestUse"), str):
                errors.append("item_best_use.json bad bestUse for %s" % it.get("name"))
            if not e.get("tags") or not set(e.get("tags") or []).issubset(vocab):
                errors.append("item_best_use.json bad tags for %s" % it.get("name"))
            extra = set(e.keys()) - {"tags", "bestUse"}
            if extra:
                errors.append("item_best_use.json has non-editorial fields %s for %s (no stats allowed)" % (sorted(extra), it.get("name")))
            blob = json.dumps(e)
            if re.search(r"[0-9%]", blob):
                errors.append("item_best_use.json has a stat-like number/percentage for %s (no stats allowed)" % it.get("name"))
        for name in entries:
            known = {i.get("name") for i in (data.get("set19_pbe_catalog_preload.json") or {}).get("items") or []}
            if name not in known:
                errors.append("item_best_use.json key %s is not a catalog item" % name)
    build_sh_path2 = os.path.join(site, "build.sh")
    if os.path.isfile(build_sh_path2):
        with open(build_sh_path2, encoding="utf-8", errors="replace") as fh:
            if "item_best_use.json" not in fh.read():
                errors.append("build.sh does not stage item_best_use.json")
    # --- Forge editorial augment tiers: complete, labelled, no stats ---
    aug_tiers = data.get("augment_tiers.json")
    if aug_tiers is None:
        errors.append("data/augment_tiers.json missing or invalid")
    else:
        if "not win-rate stats" not in str(aug_tiers.get("label") or ""):
            errors.append("augment_tiers.json label must state it is not win-rate stats")
        entries = aug_tiers.get("augments") or {}
        vocab = set(aug_tiers.get("tagsVocabulary") or [])
        for aug in (catalog_augments := (data.get("set19_pbe_catalog_preload.json") or {}).get("augments") or []):
            e = entries.get(aug.get("id"))
            if not e:
                errors.append("augment_tiers.json missing catalog augment %s" % aug.get("id")); continue
            if e.get("tier") not in ("S", "A", "B", "C"):
                errors.append("augment_tiers.json bad tier for %s" % aug.get("id"))
            if e.get("flex") not in ("flexible", "comp-specific"):
                errors.append("augment_tiers.json bad flex for %s" % aug.get("id"))
            if not e.get("tags") or not set(e.get("tags") or []).issubset(vocab):
                errors.append("augment_tiers.json bad tags for %s" % aug.get("id"))
            extra = set(e.keys()) - {"tier", "tags", "flex"}
            if extra:
                errors.append("augment_tiers.json has non-editorial fields %s for %s (no stats allowed)" % (sorted(extra), aug.get("id")))
    # --- Forge editorial comp explainers: real comp ids, 4 bullets, no stats ---
    # Bullets are editorial reads of each comp's own data. Digits are only
    # allowed where they quote that comp's own guide/trait data: a level
    # reference ("level 7"), a stage range ("Stage 3-1 to 4-1") or a trait
    # breakpoint copied from the comp's own traits ("4 Trickshot"). Any
    # other digit or a "%" reads as an invented statistic and fails.
    explainers = data.get("comp_explainers.json")
    if explainers is None:
        errors.append("data/comp_explainers.json missing or invalid")
    else:
        if "not stats" not in str(explainers.get("label") or ""):
            errors.append("comp_explainers.json label must state it is not stats")
        comps_by_id = {}
        for env_list in ((data.get("set19_comps.json") or {}).get("live") or [],
                         (data.get("set19_comps.json") or {}).get("pbe") or []):
            for comp in env_list:
                if comp.get("id"):
                    comps_by_id[comp["id"]] = comp
        entries = explainers.get("comps") or {}
        if not entries:
            errors.append("comp_explainers.json has no comp entries")
        for cid, e in entries.items():
            comp = comps_by_id.get(cid)
            if comp is None:
                errors.append("comp_explainers.json key %s is not a real comp id" % cid); continue
            if set(e.keys()) != {"winCondition", "powerSpikes", "weaknesses", "positioning"}:
                errors.append("comp_explainers.json entry %s must have exactly the 4 bullet fields" % cid); continue
            blob = json.dumps(e, ensure_ascii=False)
            for trait in comp.get("traits") or []:
                blob = blob.replace(trait, "TRAIT")
            blob = re.sub(r"Stage \d+-\d+(?: to \d+-\d+)?", "STAGE", blob)
            blob = re.sub(r"[Ll]evel \d+", "LEVEL", blob)
            if re.search(r"[0-9%]", blob):
                errors.append("comp_explainers.json entry %s has a stat-like number/percentage beyond its own level/stage/trait references (no stats allowed)" % cid)
            for field, val in e.items():
                if not val or not isinstance(val, str) or len(val) < 40:
                    errors.append("comp_explainers.json entry %s has a missing/short %s bullet" % (cid, field))
        if "data/comp_explainers.json" not in served["sw.js"]:
            errors.append("sw.js CORE missing comp_explainers.json")
        if "Why this comp works" not in served["app.js"]:
            errors.append("app.js missing 'Why this comp works' explainer panel")
        if "comp_explainers.json" not in served["app.js"]:
            errors.append("app.js does not load comp_explainers.json")
    build_sh_path3 = os.path.join(site, "build.sh")
    if os.path.isfile(build_sh_path3):
        with open(build_sh_path3, encoding="utf-8", errors="replace") as fh:
            if "comp_explainers.json" not in fh.read():
                errors.append("build.sh does not stage comp_explainers.json")
    # --- Forge editorial comp difficulty labels: real ids, fixed vocab, no stats ---
    difficulty = data.get("comp_difficulty.json")
    if difficulty is None:
        errors.append("data/comp_difficulty.json missing or invalid")
    else:
        if str(difficulty.get("label") or "") != "Forge editorial \u2014 our judgement, not stats":
            errors.append("comp_difficulty.json label must be the Forge editorial judgement label")
        vocab = difficulty.get("labelsVocabulary") or []
        if set(vocab) != {"beginner-friendly", "flexible", "item-dependent", "augment-dependent"}:
            errors.append("comp_difficulty.json labelsVocabulary must be exactly the 4 editorial labels")
        comp_ids = set()
        for env_list in ((data.get("set19_comps.json") or {}).get("live") or [],
                         (data.get("set19_comps.json") or {}).get("pbe") or []):
            for comp in env_list:
                if comp.get("id"):
                    comp_ids.add(comp["id"])
        dentries = difficulty.get("comps") or {}
        if not dentries:
            errors.append("comp_difficulty.json has no comp entries")
        for cid, e in dentries.items():
            if cid not in comp_ids:
                errors.append("comp_difficulty.json key %s is not a real comp id" % cid); continue
            if set(e.keys()) != {"labels"}:
                errors.append("comp_difficulty.json entry %s must have exactly the labels field (no stats allowed)" % cid); continue
            if not e.get("labels") or not set(e.get("labels") or []).issubset(set(vocab)):
                errors.append("comp_difficulty.json entry %s has labels outside the fixed vocabulary" % cid)
            if re.search(r"[0-9%]", json.dumps(e)):
                errors.append("comp_difficulty.json entry %s has a stat-like number/percentage (no stats allowed)" % cid)
        if "data/comp_difficulty.json" not in served["sw.js"]:
            errors.append("sw.js CORE missing comp_difficulty.json")
        if "comp_difficulty.json" not in served["app.js"]:
            errors.append("app.js does not load comp_difficulty.json")
        if "Forge editorial \u2014 our judgement, not stats" not in served["app.js"]:
            errors.append("app.js missing the comp difficulty editorial label text")
    build_sh_path4 = os.path.join(site, "build.sh")
    if os.path.isfile(build_sh_path4):
        with open(build_sh_path4, encoding="utf-8", errors="replace") as fh:
            if "comp_difficulty.json" not in fh.read():
                errors.append("build.sh does not stage comp_difficulty.json")
    # --- Champion comparison view (#/champcompare) ---
    if 'page === "champcompare"' not in served["app.js"]:
        errors.append("app.js missing #/champcompare route (champion comparison)")
    if "renderChampCompare" not in served["app.js"]:
        errors.append("app.js missing renderChampCompare (champion comparison)")
    if "#/champcompare" not in served["app.js"]:
        errors.append("app.js does not link the champion comparison from anywhere")
    # --- Unit ↔ item cross-lookup (#/crosslookup) ---
    if 'page === "crosslookup"' not in served["app.js"]:
        errors.append("app.js missing #/crosslookup route (unit/item cross-lookup)")
    if "renderCrossLookup" not in served["app.js"]:
        errors.append("app.js missing renderCrossLookup (unit/item cross-lookup)")
    if "crossUnitCompRows" not in served["app.js"] or "crossItemCompRows" not in served["app.js"]:
        errors.append("app.js missing cross-lookup comp grouping helpers")
    if "#/crosslookup/unit/" not in served["app.js"] or "#/crosslookup/item/" not in served["app.js"]:
        errors.append("app.js does not deep-link the cross-lookup from the detail sheets")
    if "not a performance stat" not in served["app.js"]:
        errors.append("app.js missing the cross-lookup board-count honesty label")
    # The cross-lookup must aggregate the real comp boards, never the
    # truncated sheet summaries: its render must read playedInComps().
    _cl = served["app.js"]
    _cl_body = _cl[_cl.find("function renderCrossLookup"):_cl.find("function openAug19Sheet")]
    if "playedInComps()" not in _cl_body:
        errors.append("renderCrossLookup does not aggregate playedInComps() comp-board data")
    if "topCounts(" in _cl_body:
        errors.append("renderCrossLookup uses truncated topCounts() — the cross-lookup must show full lists")
    # --- Intent-aware search: original matching unchanged, layer present ---
    for needle in ('const champs = d19Champs().filter(c => hit(c.name, ...(c.traits || []).map(traitDisplayName)))',
                   'const items = (D19.items || []).filter(i => hit(i.name, ...(i.bonus || [])))',
                   'const augs = (D19.augments || []).filter(a => hit(a.name, a.bonus))',
                   'const comps = compsForEnv().filter(c => hit(c.title, c.carryName, ...(c.coreUnits || [])))'):
        if needle not in served["app.js"]:
            errors.append("global search original matching changed (regression): missing %r" % needle)
    for needle in ("SEARCH_SYNONYMS", '"attack damage"', '"ability power"', '"magic resist"', "searchIntent", "comps with"):
        if needle not in served["app.js"]:
            errors.append("app.js missing intent-aware search marker %r" % needle)
    build_sh_path = os.path.join(site, "build.sh")
    if os.path.isfile(build_sh_path):
        with open(build_sh_path, encoding="utf-8", errors="replace") as fh:
            if "teamplanner_codes.json" not in fh.read():
                errors.append("build.sh does not stage teamplanner_codes.json")

    # --- team planner codes: every catalog champion must encode -------
    codes = data.get("teamplanner_codes.json") or {}
    catalog = data.get("set19_pbe_catalog_preload.json") or {}
    champ_names = list((catalog.get("championDetails") or {}).keys())
    aliases = {
        "akalikda": ["akalikda", "akali"],
        "akalitruedamage": ["akalitruedamage", "akalitd"],
        "renataglasc": ["renataglasc", "renata"],
        "renata": ["renata", "renataglasc"],
        "drmundo": ["drmundo", "mundo"],
        "nunu": ["nunu", "nunuwillump"],
        "nunuwillump": ["nunu", "nunuwillump"],
        "wukong": ["monkeyking", "wukong"],
        "monkeyking": ["wukong", "monkeyking"],
    }

    def norm(s):
        return re.sub(r"[^a-z0-9]", "", str(s).lower())

    for env_name in ("live", "pbe"):
        table = codes.get(env_name)
        if not isinstance(table, dict) or not table:
            errors.append("teamplanner_codes.json %s table missing/empty"
                          % env_name)
            continue
        for key, val in table.items():
            if not re.fullmatch(r"[0-9a-f]{3}", str(val)):
                errors.append("teamplanner code %s/%s is not 3 lowercase hex"
                              % (env_name, key))
                break
        for name in champ_names:
            n = norm(name)
            found = table.get(n) or table.get("tft19" + n)
            if not found:
                for alias in aliases.get(n, []):
                    found = table.get(alias) or table.get("tft19" + alias)
                    if found:
                        break
            if not found:
                errors.append("no %s team planner code for champion %s"
                              % (env_name, name))

    # --- catalog version hashes match the data --------------------------
    ver = data.get("catalog_version.json")
    if ver:
        def sha(rel):
            with open(os.path.join(site, "data", rel), "rb") as fh:
                return hashlib.sha256(fh.read()).hexdigest()
        if ver.get("compsSha256") != sha("set19_comps.json"):
            errors.append("catalog_version compsSha256 does not match comps data")
        if ver.get("patchNotesSha256") != sha("patch_notes.json"):
            errors.append("catalog_version patchNotesSha256 does not match patch notes")
        cat_path = os.path.join(site, "data", "set19_pbe_catalog_preload.json")
        if os.path.isfile(cat_path) and ver.get("catalogSha256") != catalog_sha256(cat_path):
            errors.append("catalog_version catalogSha256 does not match catalog data")
        if ver.get("liveCount") != len(comps.get("live") or []):
            errors.append("catalog_version liveCount mismatch")
        if ver.get("pbeCount") != len(comps.get("pbe") or []):
            errors.append("catalog_version pbeCount mismatch")

    if errors:
        print("website checks FAILED (%d):" % len(errors))
        for e in errors:
            print("  - " + e)
        return 1
    print("website checks OK (%d unlocks, %d live comps, %d pbe comps)"
          % (len(unlocks), len(comps.get("live") or []),
             len(comps.get("pbe") or [])))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
