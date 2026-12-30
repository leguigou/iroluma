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

# ---------------------------------------------------------------- Déclencheurs, un par type d'appareil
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
def motor(length, start, end, teeth, lo, hi):
    """Moteur à engrenages : ronflement dont la vitesse change, haché par les dents."""
    n = int(length * SR); t = np.arange(n) / SR; f = start + (end - start) * np.minimum(t / (length * .25), 1) * (1 + .015 * np.sin(2 * np.pi * 9 * t))
    p = 2 * np.pi * np.cumsum(f) / SR; h = sum(np.sin(p * k + k) / k ** .8 for k in (1, 2, 3, 5, 8))
    g = band(n, lo, hi) * (.55 + .45 * np.maximum(np.sin(p * teeth), 0)); e = np.minimum(t * 40, 1) * np.minimum((length - t) * 25, 1)
    return (h * .16 + g * .75) * e
def wheel(length, clicks, lo, hi, freq):
    """Cliquet : l'armement ou l'avance du film."""
    n = int(length * SR); o = band(n, lo, hi) * np.hanning(n) * .10
    for i in range(clicks): put(o, (i + .5) / clicks * length * .92, knock(freq * rng.uniform(.93, 1.07), .55, .03), rng.uniform(.22, .34))
    return o
def new(length): return np.zeros(int(length * SR))

# Reflex : le miroir monte, le rideau file, le miroir retombe, puis le film avance.
o = new(.62); put(o, .0, knock(240, .62, .11, 5000), .85); put(o, .034, knock(1250, .7, .05, 9000), .45); put(o, .036, band(int(.03 * SR), 1500, 8000) * np.hanning(int(.03 * SR)), .3)
put(o, .088, knock(1400, .7, .05, 9000), .4); put(o, .106, knock(190, .6, .14, 4200), 1.0); put(o, .26, wheel(.3, 9, 900, 5000, 1700), .5); save("shutter_reflex.wav", o)
# Télémétrique : pas de miroir, un souffle de rideau, presque rien.
o = new(.16); put(o, 0, knock(900, .5, .05, 5200), .7); put(o, .008, band(int(.05 * SR), 900, 5200) * np.hanning(int(.05 * SR)), .42); put(o, .042, knock(620, .5, .06, 4300), .62); save("shutter_rangefinder.wav", o)
# Moyen format : gros miroir et volets, un coup sourd et long.
o = new(.42); put(o, 0, knock(105, .6, .24, 2600), 1.0); put(o, .006, knock(420, .72, .16, 4200), .55); put(o, .055, knock(1500, .75, .06, 9000), .28); put(o, .12, knock(130, .62, .22, 2800), .85); put(o, .13, knock(700, .7, .12, 5000), .35); save("shutter_medium.wav", o)
# Instantané : déclic de plastique, puis le moteur pousse la photo dehors.
o = new(1.75); put(o, 0, knock(520, .42, .07, 4200), .8); put(o, .05, knock(380, .4, .08, 3600), .6); put(o, .2, motor(1.28, 60, 168, 3, 350, 3800), .40); put(o, .24, knock(300, .4, .08, 3000), .4); put(o, 1.46, knock(340, .45, .1, 3200), .62); save("shutter_instant.wav", o)
# Cabine photo : relais, claquement de l'éclair, puis sa recharge qui monte.
o = new(1.0); put(o, 0, knock(330, .6, .1, 3600), .6); n = int(.16 * SR); t = np.arange(n) / SR; put(o, .055, band(n, 180, 7000) * np.exp(-t * 48), .95); put(o, .055, np.sin(2 * np.pi * 92 * t) * np.exp(-t * 34), .5); put(o, .26, knock(280, .6, .1, 3000), .45)
n = int(.62 * SR); t = np.arange(n) / SR; put(o, .34, np.sin(2 * np.pi * (2600 * t + 2100 * t * t)) * np.hanning(n), .045); save("shutter_booth.wav", o)
# Ciné : la gâchette, et quelques images entraînées par la griffe avant l'arrêt.
o = new(.62); put(o, 0, knock(700, .55, .06, 5200), .7)
for i in range(9): put(o, .035 + i / 18, knock(430 * (1 + .1 * (i % 2)), .5, .036, 4200), .42 * (1 - .05 * i))
put(o, .03, motor(.52, 90, 108, 2, 300, 2600), .26); put(o, .555, knock(520, .55, .06, 4300), .6); save("shutter_cine.wav", o)
# Caméscope : bouton, relais du magnétoscope, la bande se plaque.
o = new(.75); put(o, 0, knock(1100, .4, .04, 5000), .5); put(o, .09, knock(230, .55, .12, 3000), .75); put(o, .15, motor(.42, 70, 122, 3, 250, 2400), .22); put(o, .56, knock(260, .55, .13, 3000), .85); save("shutter_camcorder.wav", o)
# Compact numérique : lamelles minuscules et petit moteur de l'objectif.
o = new(.2); put(o, 0, knock(2300, .5, .03, 9500), .7); put(o, .02, motor(.06, 300, 420, 2, 1200, 6500), .3); put(o, .075, knock(1900, .5, .035, 9000), .55); save("shutter_digital.wav", o)
