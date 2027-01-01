"""Cadres et pellicules du moment : gardés ici, proposés entre deux dates, sans mise à jour de l'application.

L'administration les compose, l'application lit la liste (`/apk/films.json`) et garde les dessins sur le téléphone.
Le nom d'un dessin est l'empreinte de son contenu : il ne change jamais, et un fichier altéré se voit.
Le contrôle de ce que l'administration envoie est dans film_doc.py.
"""
import contextlib
import hashlib
import json
import os
import re
import secrets
import shutil
import sqlite3
import time
from datetime import timedelta

from film_doc import FILE, MAX_IMAGE, MAX_SIDE, STATES, Wrong, choice, clean, files_of, image_size, number, public

LEAD_DAYS = 7
# Liste d'essai : elle reste sous ce que l'application accepte de lire (SeasonCatalog.MAX_BYTES).
MAX_TRIAL = 400 * 1024

SCHEMA = """
CREATE TABLE IF NOT EXISTS films(id TEXT PRIMARY KEY, doc TEXT NOT NULL, state TEXT NOT NULL, first TEXT NOT NULL, last TEXT NOT NULL, at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS facts(name TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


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
                if not re.search(r"-20\d\d$", root) and not doc.get("audience"):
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
        for name in () if doc.get("audience") else ("from", "until"):
            y, rest = int(doc[name][:4]) + 1, doc[name][4:]
            doc[name] = f"{y}-02-28" if rest == "-02-29" else f"{y}{rest}"
        return self.save("", doc)

    def model_list(self):
        try:
            with open(os.path.join(self.models, "index.json"), encoding="utf-8") as f:
                return json.load(f)
        except OSError:
            return []

    def start(self):
        """Active les modèles marqués « start », une seule fois chacun : suspendu ou supprimé ensuite, un cadre ne revient pas de lui-même."""
        with self.db() as c:
            done, known = self._fact(c, "started", []), {json.loads(r["doc"])["names"]["en"] for r in c.execute("SELECT doc FROM films")}
        for m in self.model_list():
            if not m.get("start") or m["id"] in done:
                continue
            if m["doc"]["names"]["en"] not in known:
                self.from_model(m["id"], "on")
            done.append(m["id"])
            with self.db() as c:
                c.execute("INSERT OR REPLACE INTO facts VALUES('started',?)", (json.dumps(done),))

    def from_model(self, name, state=None, period="Beta", year=None):
        """Un modèle livré avec le site devient un brouillon, sauf [state] contraire. [period] et [year] remplissent les mots d'un cadre de testeurs."""
        doc = next((m for m in self.model_list() if m["id"] == name), None)
        if doc is None:
            raise Wrong("Ce modèle n'existe pas.")
        filled = json.dumps(doc["doc"], ensure_ascii=False)
        for word, value in (("{periode}", period[:20].strip()), ("{annee}", str(year or time.localtime().tm_year))):
            filled = filled.replace(word, json.dumps(value, ensure_ascii=False)[1:-1])
        doc = clean(json.loads(filled))
        os.makedirs(self.folder, exist_ok=True)
        for f in files_of(doc):
            if not self.image(f):
                shutil.copyfile(os.path.join(self.models, f), os.path.join(self.folder, f))
        return self.save("", doc, state)

    # --- Cadres réservés aux bêta-testeurs
    def beta_models(self):
        return [m for m in self.model_list() if m["doc"].get("audience") == "beta"]

    def gift(self, key):
        """Ce que reçoit un testeur, avec la taille de chaque dessin. `None` tant que le cadre n'est pas activé."""
        it = self.get(key) if key else None
        if not it or it["state"] != "on" or it["doc"].get("audience") != "beta":
            return None
        film = public(key, it["doc"])["film"]
        names = {f for part in (film["cartridge"], *film["cards"]) for f in part.get("art", {}).get("values", {}).values()}
        return {"schema": 1, "film": film, "files": {f: os.path.getsize(self.picture(f)) for f in sorted(names) if self.picture(f)}}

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
        docs += [("ev-" + m["id"], clean(m["doc"])) for m in reversed(self.model_list()) if m["doc"]["names"]["en"] not in names and not m["doc"].get("audience")]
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
        docs = [(r["id"], json.loads(r["doc"])) for r in rows]
        return self._listed([public(k, d) for k, d in docs if not d.get("audience")], hidden)

    def _listed(self, films, hidden):
        used = {f for it in films for part in (it["film"]["cartridge"], *it["film"].get("cards", [])) for f in part.get("art", {}).get("values", {}).values()}
        sizes = {f: os.path.getsize(self.picture(f)) for f in sorted(used) if self.picture(f)}
        return {"schema": 1, "films": films, "hidden": hidden, "files": sizes}
