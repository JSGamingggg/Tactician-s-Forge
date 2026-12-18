#!/usr/bin/env python3
"""Smart hex positioning regression checks (18 Dec 2026).
Run: python3 test_smart_hex.py  (uses bundled catalog + comps data)"""
import copy, json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import fetch_comps as fc

HERE = os.path.dirname(os.path.abspath(__file__))
cat = fc.Catalog(json.load(open(os.path.join(HERE, "data/set19_pbe_catalog_preload.json"))))
data = json.load(open(os.path.join(HERE, "data/set19_comps.json")))
fails = []
def ck(name, cond):
    print(("PASS " if cond else "FAIL ") + name)
    if not cond: fails.append(name)

for env in ("live", "pbe"):
    for c in data[env]:
        hexes = copy.deepcopy(c["hex"])
        fc.place_hexes(cat, hexes, c.get("carryName"))
        cells = [(h["row"], h["col"]) for h in hexes]
        assert len(set(cells)) == len(cells), (c["title"], cells)
        assert all(0 <= r < 4 and 0 <= col < 7 for r, col in cells)
        again = copy.deepcopy(c["hex"])
        fc.place_hexes(cat, again, c.get("carryName"))
        assert [(h["unit"], h["row"], h["col"]) for h in hexes] == \
               [(h["unit"], h["row"], h["col"]) for h in again], c["title"]
        # stored board must already be the smart board (regenerated)
        assert {(h["unit"], h["row"], h["col"]) for h in hexes} == \
               {(h["unit"], h["row"], h["col"]) for h in c["hex"]}, c["title"]
ck("all boards unique/deterministic/stored-smart", True)

def board(title):
    c = next(c for c in data["live"] if title.lower() in c["title"].lower())
    return c, {h["unit"]: h for h in c["hex"]}

c, b = board("Ashe Lulu")
ck("Ashe back corner", (b["Ashe"]["row"], b["Ashe"]["col"]) == (3, 0))
ck("Lulu support beside Ashe", abs(b["Lulu"]["row"]-3) <= 1 and b["Lulu"]["col"] <= 1)
ck("tanks front row", b["Taric"]["row"] == 0 and b["Annie"]["row"] == 0)
c, b = board("JAXDD")
ck("Jax melee carry second-row flank", b["Jax"]["row"] == 1 and b["Jax"]["col"] in (0, 1, 5, 6))
ck("Seraphine back corner", b["Seraphine"]["row"] == 3 and b["Seraphine"]["col"] in (0, 6))
c, b = board("Slayer Viego")
ck("itemised divers second row", b["Viego"]["row"] == 1 and b["Yasuo"]["row"] == 1)
ck("itemless divers flank rows 1-2 (Emo blocks row 1 centre)", all(b[u]["row"] in (1, 2) for u in ("Kayn", "Camille")))
ck("Amumu Emo isolation", all(max(abs(b["Amumu"]["row"]-h["row"]), abs(b["Amumu"]["col"]-h["col"])) > 1
                              for u, h in b.items() if u != "Amumu"))
try:
    c, b = board("Pentakill")
    tanks = [h for h in c["hex"] if fc.unit_role(cat, h["unit"], h.get("items")) == "tank"]
    ck("vertical-trait tanks front row", bool(tanks) and all(h["row"] == 0 for h in tanks))
    carry = next(h for h in c["hex"] if h["unit"] == c["carryName"])
    ck("named carry protected row", carry["row"] >= 1 or bool(carry.get("items")))
except StopIteration:
    ck("vertical-trait comp present", False)
print("FAILURES:", fails or "none")
sys.exit(1 if fails else 0)
