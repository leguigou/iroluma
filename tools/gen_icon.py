#!/usr/bin/env python3
"""Icône de l'application, depuis branding/icone-source.png (python3 tools/gen_icon.py ; numpy et Pillow).

Android découpe l'icône selon le téléphone (rond, carré arrondi…) et n'en montre que les 72 dp du centre sur 108.
L'image source a ses propres coins arrondis sur fond noir : on les remplit de métal et de cuir pour qu'aucun
bord noir n'apparaisse, puis on prolonge l'image tout autour.
"""
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
src = np.asarray(Image.open(ROOT / "branding/icone-source.png").convert("RGB")).astype(np.float32)
N = src.shape[0]
PLATE = 400          # bas de la platine, ombre comprise
R_TOP, R_LOW = 200, 215  # arrondis de l'image source, avec marge
BEVEL = 26

def inset(y):
    """Nombre de colonnes à remplacer au bord de la ligne y."""
    def arc(d, r): return 0 if d >= r else r - (r * r - (r - d) ** 2) ** .5
    if y < PLATE:
        low = arc(max(PLATE - 8 - y, 0), 90) if y > PLATE - 98 else 0
        return int(max(arc(y, R_TOP), low) + BEVEL)
    return int(arc(N - 1 - y, R_LOW)) + (6 if N - 1 - y < R_LOW else 0)

art = src.copy()
for y in range(N):
    k = inset(y)
    if k:
        art[y, :k] = src[y, k:2 * k][::-1]
        art[y, N - k:] = src[y, N - 2 * k:N - k][::-1]
# Liseré du haut : remplacé par le métal situé juste dessous.
art[:BEVEL] = art[BEVEL:2 * BEVEL][::-1]

m = N // 4
full = np.pad(art, ((m, m), (m, m), (0, 0)), mode="reflect")
full = Image.fromarray(full.clip(0, 255).astype(np.uint8))
art = Image.fromarray(art.clip(0, 255).astype(np.uint8))

for name, scale in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    d = ROOT / f"app/src/main/res/mipmap-{name}"; d.mkdir(exist_ok=True)
    s = int(108 * scale)
    full.resize((s, s), Image.LANCZOS).save(d / "ic_launcher_art.webp", quality=92, method=6)
art.resize((1024, 1024), Image.LANCZOS).save(ROOT / "branding/icone-1024.png", optimize=True)
