#!/usr/bin/env python3
"""Add the 21 Set 19 emblems to set19_pbe_catalog_preload.json (5 Dec 2026).

Recipes verified 5 Dec 2026 from tftanalytics / emblemcomp.gg / mobalytics /
tft.ninja (cross-checked across at least two sources each) and names from
Data Dragon 16.23.1 tft-item.json (21 emblems; Hyperpop has no emblem in
16.23.1, Prodigy IS real: TFT_Emblem_CHANGEME = Prodigy Emblem).
Bonus texts: mobalytics combined items list (16 craftable) + tft.ninja
item pages (5 non-craftable).

Recomputes "Builds into" for Spatula, Frying Pan and the 8 components
(each gains its emblem(s), lists kept alphabetical, as before).
Writes the site copy AND the repo-assets copy
(app/src/main/assets/...) — build.sh prefers the repo copy, so a
site-only edit would be overwritten on the next poller build.
"""
import json, os, sys

SITE = os.path.expanduser("~/workspace/tft-website/data/set19_pbe_catalog_preload.json")
REPO = os.path.expanduser("~/workspace/tft-website-push/app/src/main/assets/set19_pbe_catalog_preload.json")

# (name, base, component, bonus) — base/component None = not craftable
EMBLEMS = [
    ("Arcanist Emblem", "Frying Pan", "Needlessly Large Rod",
     "The holder gains the Arcanist trait. Gain 10 Mana on kill."),
    ("Beach Pop Emblem", "Spatula", "Tear of the Goddess",
     "The holder gains the Beach Pop trait."),
    ("Bodyguard Emblem", "Frying Pan", "Chain Vest",
     "The holder gains the Bodyguard trait. Gain Attack Damage equal to 20% of total Armor and Ability Power equal to 20% of total Magic Resist."),
    ("Choreographer Emblem", None, None,
     "The holder gains the Choreographer trait. Front: 25% increased healing and shielding. Back: 20% Attack Speed and additional movement speed."),
    ("Classical Emblem", "Spatula", "Recurve Bow",
     "The holder gains the Classical trait. Enemies hit by their Ability are Captivated for 3 seconds."),
    ("Frontman Emblem", "Frying Pan", "Giant's Belt",
     "The holder gains the Frontman trait. Every 5 seconds, the next attack deals 12% of the holder's max Health as magic damage."),
    ("Heartsteel Emblem", "Spatula", "Chain Vest",
     "The holder gains the Heartsteel trait. Bias Effect: Gain 125% of every Heartsteel bonus."),
    ("Hitmaker Emblem", "Frying Pan", "B.F. Sword",
     "The holder gains the Hitmaker trait. Become an additional Big Shot."),
    ("IllBeats Emblem", "Spatula", "Giant's Belt",
     "The holder gains the IllBeats trait."),
    ("Ionic Spark Emblem", "Spatula", "Negatron Cloak",
     "The holder gains the Ionic Spark trait."),
    ("Jazz Emblem", None, None,
     "The holder gains the Jazz trait."),
    ("Juggernaut Emblem", None, None,
     "The holder gains the Juggernaut trait and becomes unstoppable. They also gain 5% Damage Amp per 1,000 max Health."),
    ("K/DA Emblem", "Spatula", "Needlessly Large Rod",
     "The holder gains the K/DA trait."),
    ("Manager Emblem", None, None,
     "The holder gains the Manager trait. On cast, grant the ally in the Spotlight Hex 20% of Mana spent."),
    ("Pentakill Emblem", "Spatula", "B.F. Sword",
     "The holder gains the Pentakill trait."),
    ("Prodigy Emblem", "Frying Pan", "Tear of the Goddess",
     "The holder gains the Prodigy trait. On cast, gain 1% max Health for every 10 Mana spent."),
    ("Renegade Emblem", "Frying Pan", "Sparring Gloves",
     "The holder gains the Renegade trait. Critical Strikes have a 50% chance to deal 40% bonus Critical Strike Damage."),
    ("Rock Emblem", "Spatula", "Sparring Gloves",
     "The holder gains the Rock trait."),
    ("Slayer Emblem", "Frying Pan", "Negatron Cloak",
     "The holder gains the Slayer trait. Deal up to 40% more damage to enemies based on their missing Health."),
    ("Swiftstriker Emblem", "Frying Pan", "Recurve Bow",
     "The holder gains the Swiftstriker trait. Attacks deal bonus true damage."),
    ("True Damage Emblem", None, None,
     "The holder gains the True Damage trait."),
]

def norm(s):
    return "".join(c for c in str(s).lower() if c.isalnum())

def main():
    with open(SITE, encoding="utf-8") as fh:
        d = json.load(fh)
    items = d["items"]
    assert not any(i["name"].endswith(" Emblem") for i in items), "emblems already present"
    assert len(EMBLEMS) == 21, len(EMBLEMS)
    by_name = {i["name"]: i for i in items}
    before_into = {n: list(by_name[n]["into"]) for n in
                   ["Spatula", "Frying Pan", "B.F. Sword", "Recurve Bow",
                    "Needlessly Large Rod", "Tear of the Goddess", "Chain Vest",
                    "Negatron Cloak", "Giant's Belt", "Sparring Gloves"]}
    for name, base, comp, bonus in sorted(EMBLEMS):
        assert base is None or base in by_name, base
        assert comp is None or comp in by_name, comp
        items.append({
            "name": name, "tier": 6, "shadow": False, "radiant": False,
            "artifact": False,
            "combine": [base, comp] if base else [],
            "into": [], "bonus": [bonus], "stats": [],
        })
        if base:
            for src in (base, comp):
                lst = by_name[src]["into"]
                assert name not in lst
                lst.append(name)
                lst.sort()
    # --- validation ---
    names = {i["name"] for i in items}
    assert len(items) == 103, len(items)
    assert len([i for i in items if i["name"].endswith(" Emblem")]) == 21
    assert len(by_name["Spatula"]["into"]) == 10, by_name["Spatula"]["into"]
    assert len(by_name["Frying Pan"]["into"]) == 10, by_name["Frying Pan"]["into"]
    for n, old in before_into.items():
        if n in ("Spatula", "Frying Pan"):
            assert len(by_name[n]["into"]) == len(old) + 8, n
        else:
            assert len(by_name[n]["into"]) == len(old) + 2, (n, by_name[n]["into"])
    assert all(n in names for it in items for n in (it.get("into", []) + it.get("combine", []))), "stale ref"
    # every emblem's trait resolves to a trait icon (normKey-insensitive)
    trait_norm = {norm(k): k for k in d["traitIcons"]}
    for name, _, _, _ in EMBLEMS:
        trait = name[:-len(" Emblem")]
        assert norm(trait) in trait_norm, trait
    raw = json.dumps(d, ensure_ascii=False)
    for dest in (SITE, REPO):
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        with open(dest, "w", encoding="utf-8") as fh:
            fh.write(raw)
    print("OK: 103 items, 21 emblems; Spatula into=%d, Frying Pan into=%d" % (
        len(by_name["Spatula"]["into"]), len(by_name["Frying Pan"]["into"])))
    for n in ["B.F. Sword", "Recurve Bow", "Needlessly Large Rod", "Tear of the Goddess",
              "Chain Vest", "Negatron Cloak", "Giant's Belt", "Sparring Gloves"]:
        print(" ", n, "->", len(by_name[n]["into"]), "builds into")

if __name__ == "__main__":
    main()
