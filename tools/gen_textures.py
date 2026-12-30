#!/usr/bin/env python3
"""Textures de boîtier originales, raccordables, en niveaux de gris (0.5 = neutre).
L'application les teinte avec la couleur du thème. Dépendances : numpy, Pillow."""
import numpy as np, os, sys
from PIL import Image
OUT = os.path.join(os.path.dirname(__file__), "../ui/src/commonMain/composeResources/drawable")
rng = np.random.default_rng(1967)

def gblur(a, sx, sy):  # flou gaussien périodique
    h, w = a.shape
    fy, fx = np.fft.fftfreq(h)[:, None], np.fft.fftfreq(w)[None, :]
    return np.fft.ifft2(np.fft.fft2(a) * np.exp(-2 * np.pi**2 * ((fx * sx)**2 + (fy * sy)**2))).real
def norm(a): return (a - a.mean()) / a.std()
def save(name, a, q=88):
    Image.fromarray((np.clip(a, 0, 1) * 255).astype("uint8")).convert("RGB").save(os.path.join(OUT, name + ".webp"), quality=q, method=6)

def brushed(n=512):
    w = rng.standard_normal((n, n))
    a = norm(gblur(w, 40, .35)) * .5 + norm(gblur(rng.standard_normal((n, n)), 110, .5)) * .45 + norm(gblur(rng.standard_normal((n, n)), 9, .4)) * .22
    a = a + norm(gblur(rng.standard_normal((n, n)), 160, 5)) * .18
    return .5 + a * .03
def matte(n=256):
    a = norm(gblur(rng.standard_normal((n, n)), .7, .7)) * .7 + norm(gblur(rng.standard_normal((n, n)), 14, 1)) * .3
    return .5 + a * .022

def leather(n=512, cells=2300, depth=1.0, rough=.25, seed=3):
    r = np.random.default_rng(seed)
    g = int(np.sqrt(cells)); gy, gx = np.mgrid[0:g, 0:g]
    pts = np.stack([(gx + .5 + (r.random((g, g)) - .5) * .95) / g, (gy + .5 + (r.random((g, g)) - .5) * .95) / g], -1).reshape(-1, 2) * n
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    # Domaine déformé : alvéoles irrégulières, comme un cuir tanné.
    xx = xx + norm(gblur(r.standard_normal((n, n)), 9, 9)) * 2.6; yy = yy + norm(gblur(r.standard_normal((n, n)), 9, 9)) * 2.6
    d1 = np.full((n, n), 1e9, np.float32); d2 = d1.copy()
    for px, py in pts:
        dx = np.abs(xx - px) % n; dx = np.minimum(dx, n - dx); dy = np.abs(yy - py) % n; dy = np.minimum(dy, n - dy)
        d = np.sqrt(dx * dx + dy * dy); m = d < d1; d2 = np.where(m, d1, np.minimum(d2, d)); d1 = np.where(m, d, d1)
    c = n / g
    h = np.clip((d2 - d1) / (c * .62), 0, 1); h = np.sqrt(1 - (1 - h)**2)          # galets bombés, sillons fins
    h = gblur(h, .8, .8) + norm(gblur(r.standard_normal((n, n)), 1.1, 1.1)) * .03 * rough * 4 + norm(gblur(r.standard_normal((n, n)), 24, 24)) * .08
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * 2.1 * depth; dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * 2.1 * depth
    nz = 1 / np.sqrt(dx**2 + dy**2 + 1); nx, ny = -dx * nz, -dy * nz
    L = np.array([-.35, -.62, .70]); L /= np.linalg.norm(L)
    diff = np.clip(nx * L[0] + ny * L[1] + nz * L[2], 0, 1); H = L + np.array([0, 0, 1]); H /= np.linalg.norm(H)
    spec = np.clip(nx * H[0] + ny * H[1] + nz * H[2], 0, 1)**26
    a = .18 + diff * .36 + spec * .16
    a *= .55 + .45 * np.clip(h, 0, 1)
    return a - a.mean() + .5
def saffiano(n=512, step=8):
    """Cuir pressé à fines hachures croisées, façon maroquinerie."""
    r = np.random.default_rng(12); yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    wob = norm(gblur(r.standard_normal((n, n)), 14, 14)) * .45
    k = 2 * np.pi / step
    # Deux trames à ±45°, relief en galets, puis éclairage venu d'en haut à gauche.
    h = np.maximum(np.cos(((xx + yy) + wob) * k / 2), 0) ** .7 * .5 + np.maximum(np.cos(((xx - yy) + wob) * k / 2), 0) ** .7
    h = gblur(h, .8, .8) + norm(gblur(r.standard_normal((n, n)), 20, 20)) * .05 + norm(gblur(r.standard_normal((n, n)), 1, 1)) * .05
    dx = np.roll(h, -1, 1) - np.roll(h, 1, 1); dy = np.roll(h, -1, 0) - np.roll(h, 1, 0)
    a = (dx * .35 + dy * .62) * .26 + (h - h.mean()) * .07
    return .5 + a
MAKE = {
    "metal_brushed": brushed, "metal_matte": matte, "leather": leather,
    "leather_pebble": lambda: leather(cells=900, depth=.9, seed=5), "leather_saffiano": saffiano,
    "leather_fine": lambda: leather(cells=6000, depth=.45, seed=9),
}
for name in sys.argv[1:] or MAKE:  # `gen_textures.py metal_brushed` ne régénère que celle-ci
    save(name, MAKE[name]())
