#!/usr/bin/env python3
"""Sons mécaniques synthétisés : le clic des touches et la cabine photo. Les autres déclencheurs viennent de cut_sounds.py."""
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

# ---------------------------------------------------------------- Déclencheur de la cabine photo
def band(n, lo, hi):
    """Bruit limité à une bande, aux flancs doux : le frottement et l'air, pas un sifflement."""
    f = np.fft.rfftfreq(n, 1 / SR); s = np.fft.rfft(rng.standard_normal(n))
    s *= 1 / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 4); x = np.fft.irfft(s, n); return x / np.abs(x).max()
def put(o, at, x, gain=1.0):
    k = int(at * SR); m = min(len(x), len(o) - k); o[k:k + m] += x[:m] * gain
def knock(size, metal, length, bright=6000):
    """Choc d'une pièce : modes non harmoniques. size = fréquence de base, metal = part et durée des modes aigus."""
    n = int(length * SR); t = np.arange(n) / SR; o = np.zeros(n)
    for i, r in enumerate([1, 1.83, 2.71, 3.94, 5.37, 7.9, 11.3]):
        f = size * r * rng.uniform(.97, 1.03)
        if f < 15000: o += np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) * np.exp(-t * (28 + 22 * r) / (length * 2.2) * (1.4 - metal)) * (metal ** (i * .55)) 
    o /= np.abs(o).max(); a = band(n, 500, bright) * np.exp(-t * 260); b = band(n, 150, bright * .5) * np.exp(-t * 60)
    return (o * .6 + a * 1.0 + b * .35) * np.minimum(t * 3000, 1)
def new(length): return np.zeros(int(length * SR))

# Cabine photo : relais, claquement de l'éclair, puis sa recharge qui monte.
o = new(1.0); put(o, 0, knock(330, .6, .1, 3600), .6); n = int(.16 * SR); t = np.arange(n) / SR; put(o, .055, band(n, 180, 7000) * np.exp(-t * 48), .95); put(o, .055, np.sin(2 * np.pi * 92 * t) * np.exp(-t * 34), .5); put(o, .26, knock(280, .6, .1, 3000), .45)
n = int(.62 * SR); t = np.arange(n) / SR; put(o, .34, np.sin(2 * np.pi * (2600 * t + 2100 * t * t)) * np.hanning(n), .045); save("shutter_booth.wav", o)
