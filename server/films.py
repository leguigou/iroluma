"""Pellicules du moment : proposées entre deux dates, sans mise à jour de l'application.

L'administration les compose, l'application lit la liste (`/apk/films.json`) et garde les dessins sur le téléphone.
Le nom d'un dessin est l'empreinte de son contenu : il ne change jamais, et un fichier altéré se voit.
Les limites ci-dessous sont celles que l'application vérifie elle-même (Content.parseProfile, SeasonCatalog).
"""
import contextlib
import hashlib
import json
import os
import re
import secrets
import shutil
import sqlite3
import struct
import time
from datetime import date, timedelta

LANGUAGES = {"en": "Anglais", "fr": "Français", "es": "Espagnol", "it": "Italien", "de": "Allemand", "ja": "Japonais"}
SHAPES = {"R3_4": "3:4", "R4_3": "4:3", "R1_1": "1:1", "R9_16": "9:16", "R16_9": "16:9"}
KINDS = ("FILM", "CINE", "TAPE")
FRAMES = {"INSTANT": "Photo instantanée", "POSTCARD": "Carte postale", "BOOTH": "Cabine photo, 4 poses", "HALF": "Demi-format, 2 poses",
          "PASSPORT": "Photo d'identité", "MEMORY": "Bande d'album, 4 poses", "DOUBLE": "Double exposition"}
SOUNDS = {"REFLEX": "Reflex", "RANGEFINDER": "Télémétrique", "MEDIUM": "Moyen format", "INSTANT": "Instantané", "BOOTH": "Cabine photo",
          "CINE": "Caméra", "CAMCORDER": "Caméscope", "DIGITAL": "Numérique", "NONE": "Aucun"}
DISPLAYS = {"CINE": "Film", "CAMCORDER": "Caméscope", "MINIDV": "MiniDV", "DIGITAL": "Numérique", "SURVEILLANCE": "Surveillance"}
STATES = ("draft", "on", "off")
MAX_CELLS, MAX_SIDE, MAX_IMAGE, MAX_DOC = 8, 4096, 6 * 1024 * 1024, 256 * 1024
LEAD_DAYS = 7
# Liste d'essai : elle reste sous ce que l'application accepte de lire (SeasonCatalog.MAX_BYTES).
MAX_TRIAL = 400 * 1024
FILE = re.compile(r"[0-9a-f]{64}\.(?:webp|png)")
ID = re.compile(r"ev-[a-z0-9-]{1,40}")
DAY = re.compile(r"20\d\d-\d\d-\d\d")
COLOUR = re.compile(r"#[0-9A-Fa-f]{6}")

# (chemin, nom, minimum, maximum, pas, valeur neutre, groupe). L'éditeur en fait ses curseurs, le serveur ses contrôles.
LOOK = [
    ("color.exposure", "Luminosité", -1, 1, .01, 0, "Couleurs"), ("color.contrast", "Contraste", -1, 1, .01, 0, "Couleurs"),
    ("color.saturation", "Saturation", 0, 2, .01, 1, "Couleurs"), ("color.temperature", "Froid ou chaud", -1, 1, .01, 0, "Couleurs"),
    ("color.tint", "Vert ou magenta", -1, 1, .01, 0, "Couleurs"), ("color.shoulder", "Douceur des blancs", 0, 1, .01, 0, "Couleurs"),
    ("color.blackLift", "Noirs délavés", 0, .4, .005, 0, "Couleurs"), ("color.whitePoint", "Blancs moins blancs", .6, 1, .005, 1, "Couleurs"),
    ("color.shadowDesat", "Ombres sans couleur", 0, 1, .01, 0, "Couleurs"), ("color.highlightDesat", "Lumières sans couleur", 0, 1, .01, 0, "Couleurs"),
    ("grain.amount", "Grain", 0, 1, .01, 0, "Matière"), ("grain.size", "Taille du grain", .4, 4, .1, 1, "Matière"), ("grain.color", "Couleur du grain", 0, 1, .01, 0, "Matière"),
    ("halation", "Halo rouge", 0, 1, .01, 0, "Matière"), ("bloom", "Éclat des lumières", 0, 1, .01, 0, "Matière"), ("diffusion", "Voile doux", 0, 1, .01, 0, "Matière"),
    ("vignette", "Coins sombres", 0, 1, .01, 0, "Matière"), ("aberration", "Franges colorées", 0, 1, .01, 0, "Matière"), ("sharpness", "Netteté", -1, 1, .01, 0, "Matière"),
    ("dust", "Poussières", 0, 1, .01, 0, "Usure"), ("sparkle", "Éclats", 0, 1, .01, 0, "Usure"), ("scratches", "Rayures", 0, 1, .01, 0, "Usure"),
    ("lightLeaks", "Fuites de lumière", 0, 1, .01, 0, "Usure"), ("weave", "Image instable (vidéo)", 0, 1, .01, 0, "Usure"), ("flicker", "Scintillement (vidéo)", 0, 1, .01, 0, "Usure"),
    ("visualFps", "Images par seconde (vidéo, 0 = normal)", 0, 60, 1, 0, "Usure"),
    ("analog.amount", "Bande vidéo", 0, 1, .01, 0, "Bande vidéo"), ("analog.lines", "Lignes de la bande (0 = toutes)", 0, 1080, 1, 0, "Bande vidéo"),
    ("analog.chromaBleed", "Couleurs qui bavent", 0, 1, .01, 0, "Bande vidéo"), ("analog.chromaShift", "Couleurs décalées", 0, 1, .01, 0, "Bande vidéo"),
    ("analog.lineJitter", "Lignes qui tremblent", 0, 1, .01, 0, "Bande vidéo"), ("analog.noise", "Neige", 0, 1, .01, 0, "Bande vidéo"),
    ("analog.headSwitch", "Bas de bande tordu", 0, 1, .01, 0, "Bande vidéo"), ("analog.scanlines", "Lignes d'écran", 0, 1, .01, 0, "Bande vidéo"),
    ("analog.tracking", "Décrochages", 0, 1, .01, 0, "Bande vidéo"), ("analog.dropouts", "Traits d'usure", 0, 1, .01, 0, "Bande vidéo"), ("analog.border", "Bords noirs", 0, 1, .01, 0, "Bande vidéo"),
]
# Listes : (chemin, nombre de valeurs, minimum, maximum, neutre). `None` : la liste peut manquer.
LISTS = [("color.shadowTint", 3, -.2, .2, 0), ("color.highlightTint", 3, -.2, .2, 0), ("color.hueShift", 6, -.2, .2, 0), ("color.hueSat", 6, 0, 2, 1),
         ("color.hueLum", 6, -.5, .5, 0), ("color.monoMix", 3, 0, 1, None), ("color.negative", 3, .2, 1, None)]
# Géométrie : reprise d'une pellicule de départ, jamais réglée ici.
KEPT = {"fisheye": (0, 1), "mirrors": (0, 1)}

SCHEMA = """
CREATE TABLE IF NOT EXISTS films(id TEXT PRIMARY KEY, doc TEXT NOT NULL, state TEXT NOT NULL, first TEXT NOT NULL, last TEXT NOT NULL, at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS facts(name TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


class Wrong(ValueError):
    """Ce qui manque ou dépasse, dit à la personne qui compose la pellicule."""


def image_size(data):
    """(extension, largeur, hauteur) d'un PNG ou d'un WebP ; refuse le reste, quel que soit le nom du fichier."""
    if data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR" and len(data) >= 33:
        return ("png", *struct.unpack(">II", data[16:24]))
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP" and len(data) >= 30:
        kind = data[12:16]
        if kind == b"VP8X":
            return "webp", int.from_bytes(data[24:27], "little") + 1, int.from_bytes(data[27:30], "little") + 1
        if kind == b"VP8L" and data[20] == 0x2F:
            bits = int.from_bytes(data[21:25], "little")
            return "webp", (bits & 0x3FFF) + 1, (bits >> 14 & 0x3FFF) + 1
        if kind == b"VP8 " and data[23:26] == b"\x9d\x01\x2a":
            return "webp", int.from_bytes(data[26:28], "little") & 0x3FFF, int.from_bytes(data[28:30], "little") & 0x3FFF
    raise Wrong("Ce fichier n'est pas une image PNG ou WebP.")


def number(value, low, high, what):
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not low <= value <= high:
        raise Wrong(f"{what} : valeur hors limites.")
    return round(value, 4)


def text(value, size, what, needed=False):
    value = " ".join(value.split()) if isinstance(value, str) else ""
    if len(value) > size:
        raise Wrong(f"{what} : {size} caractères au plus.")
    if needed and not value:
        raise Wrong(f"{what} : à remplir.")
    return value


def choice(value, among, what):
    if value not in among:
        raise Wrong(f"{what} : choix inconnu.")
    return value


def colour(value, what):
    if not isinstance(value, str) or not COLOUR.fullmatch(value):
        raise Wrong(f"{what} : couleur illisible.")
    return value.upper()


def table(value):
    return value if isinstance(value, dict) else {}


def day(value, what):
    try:
        if not isinstance(value, str) or not DAY.fullmatch(value):
            raise ValueError
        return date.fromisoformat(value).isoformat()
    except ValueError:
        raise Wrong(f"{what} : date à choisir.") from None


def spoken(value, size, what, needed):
    """Un texte par langue. L'anglais sert à toutes celles qui n'ont pas le leur."""
    out = {k: text(table(value).get(k), size, f"{what} ({LANGUAGES[k].lower()})", needed and k == "en") for k in LANGUAGES}
    return {k: v for k, v in out.items() if v}


def drawn(value, what):
    out = {k: v for k, v in table(value).items() if k in LANGUAGES and v}
    if any(not isinstance(v, str) or not FILE.fullmatch(v) for v in out.values()):
        raise Wrong(f"{what} : image inconnue.")
    if out and "en" not in out:
        raise Wrong(f"{what} : il manque l'image anglaise, montrée quand une langue n'a pas la sienne.")
    return out


def clean_look(given):
    given = table(given)
    out = {}

    def put(path, value):
        *folders, name = path.split(".")
        at = out
        for f in folders:
            at = at.setdefault(f, {})
        at[name] = value

    def get(path):
        at = given
        for name in path.split("."):
            at = table(at).get(name)
        return at
    for path, name, low, high, _step, neutral, _group in LOOK:
        value = get(path)
        if value is not None and value != neutral:
            value = number(value, low, high, name)
            put(path, int(value) if path in ("visualFps", "analog.lines") else value)
    for path, size, low, high, neutral in LISTS:
        value = get(path)
        if value is not None and value != [neutral] * size:
            if not isinstance(value, list) or len(value) != size:
                raise Wrong(f"{path} : {size} valeurs attendues.")
            value = [number(v, low, high, path) for v in value]
            if path == "color.monoMix" and sum(value) <= 0:
                raise Wrong("Noir et blanc : mélange vide.")
            put(path, value)
    for path, (low, high) in KEPT.items():
        if get(path):
            put(path, number(get(path), low, high, path))
    return out


def clean_texts(given, width, height, what):
    """Textes écrits sur un dessin. Le navigateur les a déjà peints ; ils sont gardés pour pouvoir les reprendre."""
    out = []
    for t in (given if isinstance(given, list) else [])[:12]:
        t = table(t)
        out.append({
            "words": spoken(t.get("words"), 60, f"{what}, texte", True), "font": text(t.get("font"), 30, "Police", True), "colour": colour(t.get("colour"), "Couleur du texte"),
            "x": number(t.get("x"), 0, width, "Place du texte"), "y": number(t.get("y"), 0, height, "Place du texte"), "w": number(t.get("w"), 8, width * 2, "Largeur du texte"),
            "h": number(t.get("h"), 6, height, "Hauteur du texte"), "tilt": number(t.get("tilt", 0), -90, 90, "Inclinaison du texte"), "arc": number(t.get("arc", 0), -1, 1, "Courbe du texte"),
        })
    return out


def clean(doc):
    """Le document de l'éditeur, contrôlé et réduit à ce que l'on connaît. Lève Wrong avec une phrase claire."""
    doc = table(doc)
    first, last = day(doc.get("from"), "Premier jour"), day(doc.get("until"), "Dernier jour")
    if last < first:
        raise Wrong("Le dernier jour est avant le premier.")
    c = table(doc.get("cartridge"))
    size = table(c.get("size"))
    cw, ch = (number(size.get(k, 512), 16, MAX_SIDE, "Taille de la cartouche") for k in ("w", "h"))
    out = {
        "from": first, "until": last, "showEnd": bool(doc.get("showEnd", True)), "countdown": int(number(doc.get("countdown", 3), 0, 60, "Compte à rebours")), "badge": bool(doc.get("badge")),
        "names": spoken(doc.get("names"), 24, "Nom", True), "speed": text(doc.get("speed"), 8, "Sensibilité"),
        "descriptions": spoken(doc.get("descriptions"), 160, "Description", False), "premium": bool(doc.get("premium")), "dated": bool(doc.get("dated")),
        "display": choice(doc.get("display", "CINE"), DISPLAYS, "Style de date"), "sound": choice(doc.get("sound", "REFLEX"), SOUNDS, "Déclencheur"),
        "frame": choice(doc.get("frame") or "", ("", *FRAMES), "Papier"), "look": clean_look(doc.get("look")), "base": text(doc.get("base"), 40, "Pellicule de départ"),
        "cartridge": {
            "base": colour(c.get("base"), "Couleur de la cartouche"), "ink": colour(c.get("ink"), "Couleur de l'encre"),
            "stripes": [colour(x, "Couleur d'une bande") for x in (c.get("stripes") if isinstance(c.get("stripes"), list) else [])[:3]],
            "kind": choice(c.get("kind", "FILM"), KINDS, "Forme de la cartouche"), "label": bool(c.get("label")), "size": {"w": cw, "h": ch},
            "images": drawn(c.get("images"), "Cartouche"), "art": drawn(c.get("art"), "Cartouche"), "texts": clean_texts(c.get("texts"), cw, ch, "Cartouche"),
        },
        "cards": [],
    }
    for k in (doc.get("cards") if isinstance(doc.get("cards"), list) else [])[:len(SHAPES)]:
        k = table(k)
        shape = choice(k.get("shape"), SHAPES, "Format de la carte")
        what = f"Carte {SHAPES[shape]}"
        w, h = int(number(k.get("width"), 64, MAX_SIDE, what)), int(number(k.get("height"), 64, MAX_SIDE, what))
        cells = []
        for cell in (k.get("cells") if isinstance(k.get("cells"), list) else [])[:MAX_CELLS]:
            x, y, cellw, cellh = (number(table(cell).get(n), 0, MAX_SIDE, f"{what}, emplacement") for n in "xywh")
            if cellw < 32 or cellh < 32 or x + cellw > w + 1 or y + cellh > h + 1:
                raise Wrong(f"{what} : un emplacement est trop petit ou dépasse de la carte.")
            cells.append({"x": x, "y": y, "w": cellw, "h": cellh, "r": number(table(cell).get("r", 0), 0, min(cellw, cellh) / 2, f"{what}, arrondi")})
        if not cells:
            raise Wrong(f"{what} : il faut au moins un emplacement de photo.")
        out["cards"].append({
            "shape": shape, "width": w, "height": h, "cells": cells, "shots": int(number(k.get("shots", len(cells)), 1, len(cells), f"{what}, photos à prendre")),
            "above": bool(k.get("above", True)), "paper": colour(k.get("paper", "#F5F2EA"), "Fond de la carte"),
            "images": drawn(k.get("images"), what), "art": drawn(k.get("art"), what), "texts": clean_texts(k.get("texts"), w, h, what),
        })
        if not out["cards"][-1]["art"]:
            raise Wrong(f"{what} : il manque le dessin.")
    if len({k["shape"] for k in out["cards"]}) != len(out["cards"]):
        raise Wrong("Deux cartes ont le même format de photo : gardez-en une par format.")
    if len(json.dumps(out)) > MAX_DOC:
        raise Wrong("Cette pellicule contient trop de choses.")
    return out


def files_of(doc):
    """Toutes les images d'un document, celles d'origine comprises."""
    parts = [doc["cartridge"], *doc["cards"]]
    return {f for p in parts for kind in ("images", "art") for f in p[kind].values()}


def public(key, doc):
    """La pellicule telle que l'application la lit (FilmProfile et SeasonCatalog)."""
    c = doc["cartridge"]
    cartridge = {k: c[k] for k in ("base", "ink", "stripes", "kind", "label")}
    if c["art"]:
        cartridge["art"] = {"values": c["art"]}
    film = {"schema": 1, "id": key, "name": doc["names"]["en"], "names": {"values": doc["names"]}, "speed": doc["speed"], "description": {"values": doc["descriptions"] or doc["names"]},
            "premium": doc["premium"], "cartridge": cartridge, "look": doc["look"], "display": doc["display"], "dated": doc["dated"], "sound": doc["sound"]}
    if doc["cards"]:
        film["cards"] = [{**{k: card[k] for k in ("shape", "width", "height", "cells", "shots", "above", "paper")}, "art": {"values": card["art"]}} for card in doc["cards"]]
    elif doc["frame"]:
        film["frame"] = doc["frame"]
    return {"from": doc["from"], "until": doc["until"], "showEnd": doc["showEnd"], "countdown": doc["countdown"], "badge": doc["badge"], "film": film}


class Films:
    """Appelé sous le verrou du service pour tout ce qui écrit."""

    def __init__(self, path, folder, models):
        self.path, self.folder, self.models = path, folder, models

    @contextlib.contextmanager
    def db(self):
        c = sqlite3.connect(self.path, timeout=5)
        try:
            c.row_factory = sqlite3.Row
            c.executescript(SCHEMA)
            with c:
                c.execute("BEGIN IMMEDIATE")
                yield c
        finally:
            c.close()

    # --- Images
    def add_image(self, data):
        if len(data) > MAX_IMAGE:
            raise Wrong("Image trop lourde : 6 Mo au plus.")
        ext, w, h = image_size(data)
        if not (16 <= w <= MAX_SIDE and 16 <= h <= MAX_SIDE):
            raise Wrong(f"Image de {w} × {h} points : il en faut entre 16 et {MAX_SIDE} de côté.")
        name = f"{hashlib.sha256(data).hexdigest()}.{ext}"
        os.makedirs(self.folder, exist_ok=True)
        full = os.path.join(self.folder, name)
        if not os.path.isfile(full):
            with open(full + ".part", "wb") as f:
                f.write(data)
            os.replace(full + ".part", full)
        os.utime(full)
        return {"file": name, "width": w, "height": h}

    def image(self, name):
        full = os.path.join(self.folder, name)
        return full if FILE.fullmatch(name) and os.path.isfile(full) else None

    def picture(self, name):
        """Une image à montrer : celle d'une pellicule, ou d'un modèle que personne n'a encore repris."""
        full = os.path.join(self.models, name)
        return self.image(name) or (full if FILE.fullmatch(name) and os.path.isfile(full) else None)

    def _sweep(self, c):
        """Retire les images qu'aucune pellicule n'emploie. Celles de la journée restent : un éditeur est peut-être ouvert."""
        used = set().union(*(files_of(json.loads(r["doc"])) for r in c.execute("SELECT doc FROM films")))
        if os.path.isdir(self.folder):
            for name in os.listdir(self.folder):
                full = os.path.join(self.folder, name)
                if name not in used and FILE.fullmatch(name.removesuffix(".part")) and time.time() - os.path.getmtime(full) > 86400:
                    os.unlink(full)

    # --- Pellicules
    def _check_files(self, doc):
        if any(not self.image(f) for f in files_of(doc)):
            raise Wrong("Une image a disparu du serveur : ajoutez-la de nouveau.")

    def save(self, key, doc, state=None):
        """Crée la pellicule si [key] est vide. Rend son identifiant."""
        doc = clean(doc)
        self._check_files(doc)
        if state is not None:
            choice(state, STATES, "État")
        with self.db() as c:
            row = c.execute("SELECT state FROM films WHERE id=?", (key,)).fetchone() if key else None
            if key and row is None:
                raise Wrong("Cette pellicule a été supprimée.")
            if not key:
                root = "ev-" + (re.sub(r"[^a-z0-9]+", "-", re.sub(r"['’]", "", doc["names"]["en"].lower())).strip("-")[:24].strip("-") or "film")
                if not re.search(r"-20\d\d$", root):
                    root += "-" + doc["from"][:4]
                key, n = root, 1
                while c.execute("SELECT 1 FROM films WHERE id=?", (key,)).fetchone():
                    n += 1
                    key = f"{root}-{n}"
            c.execute("INSERT OR REPLACE INTO films VALUES(?,?,?,?,?,?)", (key, json.dumps(doc, ensure_ascii=False), state or (row["state"] if row else "draft"), doc["from"], doc["until"], int(time.time())))
            self._sweep(c)
        return key

    def get(self, key):
        with self.db() as c:
            row = c.execute("SELECT * FROM films WHERE id=?", (key,)).fetchone()
        return {**dict(row), "doc": json.loads(row["doc"])} if row else None

    def every(self):
        with self.db() as c:
            return [{**dict(r), "doc": json.loads(r["doc"])} for r in c.execute("SELECT * FROM films ORDER BY first, id")]

    def set_state(self, key, state):
        choice(state, STATES, "État")
        with self.db() as c:
            return c.execute("UPDATE films SET state=? WHERE id=?", (state, key)).rowcount > 0

    def delete(self, key):
        with self.db() as c:
            gone = c.execute("DELETE FROM films WHERE id=?", (key,)).rowcount > 0
            self._sweep(c)
            return gone

    def duplicate(self, key):
        """La même, un an plus tard, en brouillon : c'est le plus souvent pour la refaire l'année suivante."""
        it = self.get(key)
        if not it:
            raise Wrong("Cette pellicule a été supprimée.")
        doc = it["doc"]
        for name in ("from", "until"):
            y, rest = int(doc[name][:4]) + 1, doc[name][4:]
            doc[name] = f"{y}-02-28" if rest == "-02-29" else f"{y}{rest}"
        return self.save("", doc)

    def model_list(self):
        try:
            with open(os.path.join(self.models, "index.json"), encoding="utf-8") as f:
                return json.load(f)
        except OSError:
            return []

    def from_model(self, name):
        """Un modèle livré avec le site devient un brouillon."""
        doc = next((m for m in self.model_list() if m["id"] == name), None)
        if doc is None:
            raise Wrong("Ce modèle n'existe pas.")
        doc = clean(doc["doc"])
        os.makedirs(self.folder, exist_ok=True)
        for f in files_of(doc):
            if not self.image(f):
                shutil.copyfile(os.path.join(self.models, f), os.path.join(self.folder, f))
        return self.save("", doc)

    # --- Réglages
    def _fact(self, c, name, default):
        row = c.execute("SELECT value FROM facts WHERE name=?", (name,)).fetchone()
        return json.loads(row["value"]) if row else default

    def settings(self):
        with self.db() as c:
            return {"lead": self._fact(c, "lead", LEAD_DAYS), "hidden": self._fact(c, "hidden", [])}

    def set_settings(self, lead, hidden, shipped):
        """[shipped] : pellicules livrées avec l'application. Deux restent toujours : sans elles, le viseur n'aurait plus de repli."""
        lead = int(number(lead, 0, 60, "Jours d'avance"))
        hidden = sorted({h for h in hidden if h in shipped} - {"original", "soleil-200"})
        with self.db() as c:
            for name, value in (("lead", lead), ("hidden", hidden)):
                c.execute("INSERT OR REPLACE INTO facts VALUES(?,?)", (name, json.dumps(value)))

    # --- Mode essai : l'administration montre tout sur ses propres téléphones
    def trial_code(self, renew=False):
        """Le secret du QR Code d'essai. Le renouveler fait sortir du mode essai tous les téléphones qui avaient l'ancien."""
        with self.db() as c:
            code = self._fact(c, "trial", "")
            if renew or not code:
                code = secrets.token_urlsafe(20)
                c.execute("INSERT OR REPLACE INTO facts VALUES('trial',?)", (json.dumps(code),))
            return code

    def trial(self, code):
        """Tout ce qui existe, brouillons, suspendues, passées et modèles, sans leurs dates, la dernière modifiée en premier. `None` si le code n'est pas le bon."""
        with self.db() as c:
            good, hidden = self._fact(c, "trial", ""), self._fact(c, "hidden", [])
            rows = c.execute("SELECT id,doc FROM films ORDER BY at DESC, rowid DESC").fetchall()
        if not good or not secrets.compare_digest(good.encode(), code.encode("utf-8", "replace")):
            return None
        docs = [(r["id"], json.loads(r["doc"])) for r in rows]
        names = {d["names"]["en"] for _, d in docs}
        docs += [("ev-" + m["id"], clean(m["doc"])) for m in reversed(self.model_list()) if m["doc"]["names"]["en"] not in names]
        films, size = [], 0
        for key, doc in docs:
            it = {**public(key, doc), "from": "2020-01-01", "until": "2099-12-31", "showEnd": False, "countdown": 0}
            size += len(json.dumps(it))
            if size > MAX_TRIAL:
                break
            films.append(it)
        return self._listed(films, hidden)

    def catalog(self, today):
        """Ce que lisent les téléphones : les pellicules actives, quelques jours avant leur début, pour ceux qui seront sans réseau ce jour-là."""
        with self.db() as c:
            lead, hidden = self._fact(c, "lead", LEAD_DAYS), self._fact(c, "hidden", [])
            # Il est déjà demain au Japon et encore hier à Hawaï : la date exacte se juge sur chaque téléphone.
            rows = c.execute("SELECT id,doc FROM films WHERE state='on' AND first<=? AND last>=? ORDER BY last, id",
                             ((today + timedelta(days=lead + 1)).isoformat(), (today - timedelta(days=1)).isoformat())).fetchall()
        return self._listed([public(r["id"], json.loads(r["doc"])) for r in rows], hidden)

    def _listed(self, films, hidden):
        used = {f for it in films for part in (it["film"]["cartridge"], *it["film"].get("cards", [])) for f in part.get("art", {}).get("values", {}).values()}
        sizes = {f: os.path.getsize(self.picture(f)) for f in sorted(used) if self.picture(f)}
        return {"schema": 1, "films": films, "hidden": hidden, "files": sizes}
