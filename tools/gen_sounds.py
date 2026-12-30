#!/usr/bin/env python3
"""Sons mécaniques originaux, synthétisés (aucun échantillon tiers)."""
import numpy as np, wave, os
OUT = os.path.join(os.path.dirname(__file__), "../app/src/main/res/raw"); SR = 44100
rng = np.random.default_rng(1967)
def hit(n, freqs, decay, noise, at=0, gain=1.0):
    t = np.arange(n) / SR; o = np.zeros(n); k = int(at * SR); u = t[:n - k]
    s = sum(a * np.sin(2 * np.pi * f * u + p) for f, a, p in freqs) * np.exp(-u * decay)
    w = np.convolve(rng.standard_normal(len(u)), np.ones(5) / 5, "same") * np.exp(-u * decay * 2.6)
    o[k:] = (s + w * noise) * gain; return o
def save(name, x):
    x = x / np.abs(x).max() * .7
    with wave.open(os.path.join(OUT, name), "wb") as f: f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR); f.writeframes((x * 32767).astype("<i2").tobytes())
n = int(.06 * SR); save("click.wav", hit(n, [(2900, .5, 0), (4700, .3, 1), (1150, .4, 2)], 170, 1.2) + hit(n, [(2100, .4, 0)], 220, .8, .016, .5))
n = int(.2 * SR); save("shutter.wav", hit(n, [(420, .8, 0), (1300, .4, 1), (2600, .2, 2)], 75, 1.6) + hit(n, [(310, .7, 0), (980, .5, 0), (3300, .2, 1)], 60, 1.3, .055, .9))
