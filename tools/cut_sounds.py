#!/usr/bin/env python3
"""Découpe les bruits de déclencheur dans de vrais enregistrements, tous sous licence CC0 (domaine public).

Les originaux ne sont pas dans le dépôt : les télécharger sur https://freesound.org/s/<numéro>/ sous le nom <numéro>.mp3.
Usage : python3 tools/cut_sounds.py <dossier des originaux>
"""
import os, subprocess, sys, wave
import numpy as np
SR = 44100; OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/res/raw")
# nom : (numéro, [(début, fin, niveau) en secondes, fondus l'un dans l'autre sur 30 ms])
CUTS = {
    "reflex": (253141, [(6.98, 7.32, 1)]),
    "rangefinder": (234118, [(15.10, 15.52, 1)]),
    "medium": (520683, [(.785, 1.40, 1)]),
    # Le déclic, puis le moteur qui sort le tirage : moteur raccourci d'une demi-seconde et baissé, pour que le déclic domine.
    "instant": (444682, [(.585, .90, 1), (.87, 1.25, .7), (1.72, 2.62, .7)]),
    "cine": (569532, [(5.50, 6.36, 1)]),                 # la caméra tourne, puis s'arrête
    "camcorder": (676889, [(81.70, 82.80, 1)]),
    "digital": (409096, [(1.56, 2.05, 1)]),
}
def ramp(x, a, b):
    a, b = int(a * SR), int(b * SR); x[:a] *= np.linspace(0, 1, a); x[-b:] *= np.linspace(1, 0, b); return x
for name, (number, parts) in CUTS.items():
    # Le grondement sous 90 Hz ne sort pas d'un haut-parleur de téléphone : il ne ferait que prendre de la place dans le niveau.
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", os.path.join(sys.argv[1], f"{number}.mp3"), "-af", "highpass=f=90,highpass=f=90", "-ac", "1", "-ar", str(SR), "-f", "s16le", "-"], check=True, capture_output=True).stdout
    x = np.frombuffer(raw, "<i2") / 32768
    y = np.zeros(0)
    for a, b, level in parts:
        z = x[int(a * SR):int(b * SR)] * level
        if len(y):
            n = int(.03 * SR); u = np.linspace(0, 1, n); y[-n:] = y[-n:] * (1 - u) + z[:n] * u; z = z[n:]
        y = np.concatenate([y, z])
    y = ramp(y, .004, .06)
    y /= np.abs(y).max()
    # Même force pour tous : les pointes sont arrondies jusqu'à ce que les 100 ms les plus fortes atteignent -17 dB, avec un gain borné.
    loud = lambda z: 10 * np.log10(np.convolve(z ** 2, np.ones(SR // 10) / (SR // 10), "valid").max())
    gain = next((g for g in np.arange(1, 6.1, .25) if loud(np.tanh(g * y) / np.tanh(g) * .8) > -17), 6)
    y = np.tanh(gain * y) / np.tanh(gain) * .8
    with wave.open(os.path.join(OUT, f"shutter_{name}.wav"), "wb") as f: f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR); f.writeframes((y * 32767).astype("<i2").tobytes())
    print(f"{name:12} {len(y) / SR:.2f} s  100 ms les plus fortes {loud(y):.0f} dB (gain {gain:.2f})")
