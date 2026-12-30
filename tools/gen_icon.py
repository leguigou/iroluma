#!/usr/bin/env python3
"""Icône de l'application, depuis branding/icone-source.png (python3 tools/gen_icon.py ; numpy et Pillow).

Android découpe l'icône selon le téléphone (rond, carré arrondi…) et n'en montre que les 72 dp du centre sur 108.
L'image source, sans coins arrondis, occupe ces 72 dp ; elle est prolongée en miroir tout autour.
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
art = Image.open(ROOT / "branding/icone-source.png").convert("RGB")
m = art.width // 4
full = Image.fromarray(np.pad(np.asarray(art), ((m, m), (m, m), (0, 0)), mode="reflect"))

for name, scale in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    d = ROOT / f"app/src/main/res/mipmap-{name}"; d.mkdir(exist_ok=True)
    s = int(108 * scale)
    full.resize((s, s), Image.LANCZOS).save(d / "ic_launcher_art.webp", quality=92, method=6)

big = art.resize((1024, 1024), Image.LANCZOS)
big.save(ROOT / "branding/icone-1024.png", optimize=True)
mask = Image.new("L", big.size, 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, 1023, 1023), 230, fill=255)
big.putalpha(mask)
big.resize((192, 192), Image.LANCZOS).save(ROOT / "site/assets/icone.png", optimize=True)

# Écran de démarrage (Android 12 et plus) : le déclencheur seul, détouré, sur fond noir. Android n'en montre qu'un cercle de 192 dp sur 288.
u = art.width / 900; r = 343 * u
box = tuple(round(v) for v in (450 * u - r, 444 * u - r, 450 * u + r, 444 * u + r))
disc = art.crop(box).resize((1080, 1080), Image.LANCZOS); hole = Image.new("L", (2160, 2160), 0)
ImageDraw.Draw(hole).ellipse((4, 4, 2155, 2155), fill=255); disc.putalpha(hole.resize(disc.size, Image.LANCZOS))
splash = Image.new("RGBA", (864, 864), (0, 0, 0, 0)); disc = disc.resize((504, 504), Image.LANCZOS)
splash.paste(disc, (180, 180)); (ROOT / "app/src/main/res/drawable-xxhdpi").mkdir(exist_ok=True)
splash.save(ROOT / "app/src/main/res/drawable-xxhdpi/splash_icon.webp", quality=92, method=6)
