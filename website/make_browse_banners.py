#!/usr/bin/env python3
"""Build the Browse category banner images from self-hosted icons.

Generates assets/home/browse-items.jpg and assets/home/browse-augments.jpg:
a dark TFT-style banner with a row of the site's own item / augment icons.
Everything is local — no downloads, no hotlinks. Re-run after the icon set
changes. Fails loudly if any source icon is missing.
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent
# Wide canvas with generous side margins: the strip is centred in the
# middle ~70% of the image, so no icon is ever near an edge — with the
# card's `background-size:100% auto` the whole strip is visible at every
# card width, and even a `cover` crop at phone aspect can't reach an icon.
W, H = 1200, 360

ITEM_ICONS = [
    "InfinityEdge.png", "Bloodthirster.png", "RabadonsDeathcap.png",
    "BlueBuff.png", "WarmogsArmor.png", "GuinsoosRageblade.png",
    "SunfireCape.png", "JeweledGauntlet.png", "SpearofShojin.png",
    "ThiefsGloves.png",
]
AUGMENT_ICONS = [
    "Ascension2.png", "RadiantRelic-III.png", "Pandora3.png",
    "GoldenGamble_III.png", "Coronation_III.png", "CelestialBlessing3.png",
    "BoxingLessons_I.png",
]
# Guides: the five quest-trait icons plus Collab and Jazz — the traits the
# guides spend the most time on. Same strip style as items/augments, so the
# Guides card no longer reuses the Compositions splash (Yone_0.jpg).
GUIDE_ICONS = [
    "kda.png", "heartsteel.png", "pentakill.png", "truedamage.png",
    "ionicspark.png", "collab.png", "jazz.png",
]


def background():
    img = Image.new("RGB", (W, H))
    top = (16, 26, 44)
    bottom = (5, 8, 15)
    for y in range(H):
        t = y / (H - 1)
        img.paste(tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)),
                  (0, y, W, y + 1))
    # soft gold glow in the centre
    glow = Image.new("RGB", (W, H), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((W // 2 - 420, -260, W // 2 + 420, 420), fill=(74, 58, 20))
    glow = glow.filter(ImageFilter.GaussianBlur(120))
    return Image.blend(img, Image.blend(img, glow, 0.55), 1.0)


def rounded(icon, size, radius):
    icon = icon.convert("RGB").resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1),
                                           radius=radius, fill=255)
    out = Image.new("RGB", (size, size), (0, 0, 0))
    out.paste(icon, (0, 0), mask)
    return out, mask


def banner(icon_files, icon_dir, icon_size, gap, out_name):
    paths = [ROOT / "assets" / icon_dir / f for f in icon_files]
    missing = [str(p) for p in paths if not p.is_file()]
    if missing:
        print("MISSING ICONS:\n" + "\n".join(missing), file=sys.stderr)
        sys.exit(1)
    img = background()
    total = len(paths) * icon_size + (len(paths) - 1) * gap
    x = (W - total) // 2
    y = (H - icon_size) // 2
    for p in paths:
        tile, mask = rounded(Image.open(p), icon_size, 16)
        # drop shadow
        shadow = Image.new("RGB", (icon_size + 8, icon_size + 8), (0, 0, 0))
        smask = Image.new("L", (icon_size + 8, icon_size + 8), 0)
        ImageDraw.Draw(smask).rounded_rectangle((0, 0, icon_size + 7, icon_size + 7),
                                                radius=18, fill=140)
        img.paste(shadow, (x - 4, y + 2), smask)
        img.paste(tile, (x, y), mask)
        # thin gold frame
        ImageDraw.Draw(img).rounded_rectangle(
            (x, y, x + icon_size - 1, y + icon_size - 1), radius=16,
            outline=(200, 162, 74), width=2)
        x += icon_size + gap
    out = ROOT / "assets" / "home" / out_name
    img.save(out, "JPEG", quality=82)
    print(out, img.size, out.stat().st_size, "bytes")


if __name__ == "__main__":
    banner(ITEM_ICONS, "items", 80, 8, "browse-items.jpg")
    banner(AUGMENT_ICONS, "augments", 110, 16, "browse-augments.jpg")
    banner(GUIDE_ICONS, "traits", 110, 16, "browse-guides.jpg")
