#!/usr/bin/env python3
"""Tactician's Forge — build-time icon check.

Loads the STAGED (localized) data JSONs + comps JSON and asserts every icon
reference resolves to a local file under assets/ that exists on disk.
Resolution mirrors app.js exactly:
  champion: exact catalog key, else punctuation-insensitive match
    (K'Sante -> KSante, Dr. Mundo -> Dr Mundo, Kai'Sa -> Kaisa)
  item: exact key, else normalized match, else a trait emblem shows its
    trait's icon, else Bard's unique item shows Bard, else the generic
    placeholder (the Trait Ladder icon — the data's own missing-art image)
  augment: exact key, else normalized match, else the generic placeholder
  trait: must be a real Set 19 catalog trait (no "Gwen19 Unique Trait")
Usage: python3 validate_icons.py <staged-dir>
Exits non-zero with the list of unresolvable references.
"""
import json
import os
import re
import sys


def norm(s):
    return re.sub(r"[^a-z0-9]", "", str(s or "").lower())


def main():
    stage = sys.argv[1] if len(sys.argv) > 1 else "."
    with open(os.path.join(stage, "data", "set19_pbe_catalog_preload.json"),
              encoding="utf-8") as fh:
        d19 = json.load(fh)
    with open(os.path.join(stage, "data", "set19_comps.json"),
              encoding="utf-8") as fh:
        comps = json.load(fh)

    assets = os.path.join(stage, "assets")
    generic = (d19.get("augmentIcons", {}) or {}).get("Trait Ladder", "")

    def exists(path):
        return bool(path) and os.path.isfile(os.path.join(stage, path))

    champ_norm = {norm(k): v for k, v in d19.get("championIcons", {}).items()}
    item_norm = {norm(k): v for k, v in d19.get("itemIcons", {}).items()}
    aug_norm = {norm(k): v for k, v in d19.get("augmentIcons", {}).items()}
    trait_names = set(d19.get("traitIcons", {}))

    def champ_icon(name):
        return d19.get("championIcons", {}).get(name) or champ_norm.get(norm(name), "")

    def trait_icon(name):
        return d19.get("traitIcons", {}).get(name, "")

    def item_icon(name):
        if name in d19.get("itemIcons", {}):
            return d19["itemIcons"][name]
        if norm(name) in item_norm:
            return item_norm[norm(name)]
        if name.endswith(" Emblem"):
            return trait_icon(name[:-len(" Emblem")]) or generic
        if name == "Bard Unique Item":
            return champ_icon("Bard")
        return generic

    def aug_icon(name):
        if name in d19.get("augmentIcons", {}):
            return d19["augmentIcons"][name]
        return aug_norm.get(norm(name), "") or generic

    bad = []

    def check(kind, name, path):
        if not exists(path):
            bad.append("%s %r -> missing file %r" % (kind, name, path))

    # every catalog icon value must exist as a local file
    for kind, mapping in (("champion", d19.get("championIcons", {})),
                          ("item", d19.get("itemIcons", {})),
                          ("augment", d19.get("augmentIcons", {})),
                          ("trait", d19.get("traitIcons", {}))):
        for name, path in mapping.items():
            check("catalog " + kind, name, path)
    check("generic placeholder", "Trait Ladder", generic)

    # every icon the comps reference must resolve to a local file
    for comp in comps.get("live", []) + comps.get("pbe", []):
        for t in comp.get("traits", []):
            name = t.split(" ", 1)[-1]
            if name not in trait_names:
                bad.append("trait %r in %s is not a Set 19 trait" % (t, comp["id"]))
            else:
                check("trait", name, trait_icon(name))
        names = set()
        for h in comp.get("hex", []):
            names.add(h["unit"])
            for i in h.get("items", []):
                check("item", i, item_icon(i))
        for u in comp.get("early", []):
            names.add(u["unit"])
            for i in u.get("items", []):
                check("early item", i, item_icon(i))
        for s in comp.get("levelGuide", []):
            for u in s.get("units", []):
                names.add(u)
        for u in comp.get("levelUps", []):
            names.add(u)
        if comp.get("carryName"):
            names.add(comp["carryName"])
        for n in names:
            check("champion", n, champ_icon(n))
        for a in comp.get("augments", []):
            check("augment", a, aug_icon(a))
        for i in comp.get("carousel", []):
            check("carousel item", i, item_icon(i))

    n_champ = len({h["unit"] for c in comps.get("live", []) + comps.get("pbe", [])
                   for h in c.get("hex", [])})
    print("icons OK: %d comp champions checked, %d comps"
          % (n_champ, len(comps.get("live", [])) + len(comps.get("pbe", []))))
    if bad:
        print("UNRESOLVABLE ICONS (%d):" % len(bad))
        for b in bad[:20]:
            print("  - " + b)
        sys.exit(1)


if __name__ == "__main__":
    main()
