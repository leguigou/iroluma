"""Bêta-test : périodes, téléphones inscrits, usage et erreurs. Les messages des testeurs sont dans tickets.py.

Une seule période est ouverte à la fois ; elle a un QR Code, le même pour tous. Le filmer inscrit un téléphone, après l'accord
de la personne. À la fin de la période, ou si l'administration l'exclut, le téléphone redevient comme les autres ; une nouvelle
période demande de filmer son nouveau QR Code.

Un téléphone est connu par une clé tirée au hasard dans l'application (seule son empreinte est gardée) et par un condensé
qui survit à une réinstallation : sans lui, un téléphone exclu reviendrait en filmant le code une seconde fois.
Usage et erreurs s'effacent quand la personne quitte le test, et KEEP_DAYS jours après la fin de la période.
"""
import contextlib
import hashlib
import re
import secrets
import sqlite3
from datetime import date, datetime, timedelta

KEEP_DAYS = 90
MAX_PHONES, MAX_ERRORS = 500, 200
MAX_NAME, MAX_TITLE, MAX_DETAIL, MAX_JOURNAL = 40, 200, 12000, 8000
ABOUT = {"version": 40, "model": 60, "system": 40, "language": 8}
COUNTS = ("opens", "seconds", "photos", "videos")
KINDS = ("crash", "native", "freeze", "memory", "error")
# Ce qui vaut le cadre de remerciement : avoir vraiment essayé, et avoir dit quelque chose.
GIFT_DAYS, GIFT_MESSAGES = 3, 1

SCHEMA = """
CREATE TABLE IF NOT EXISTS periods(
  id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, first TEXT NOT NULL, last TEXT NOT NULL, premium INTEGER NOT NULL,
  code TEXT NOT NULL, closed INTEGER NOT NULL DEFAULT 0, frame TEXT NOT NULL DEFAULT '');
CREATE TABLE IF NOT EXISTS phones(
  id TEXT PRIMARY KEY, period INTEGER NOT NULL, device TEXT NOT NULL, key TEXT NOT NULL, name TEXT NOT NULL, at INTEGER NOT NULL,
  seen INTEGER NOT NULL, out INTEGER NOT NULL DEFAULT 0, version TEXT NOT NULL DEFAULT '', model TEXT NOT NULL DEFAULT '',
  system TEXT NOT NULL DEFAULT '', language TEXT NOT NULL DEFAULT '', given INTEGER NOT NULL DEFAULT 0, UNIQUE(period, device));
CREATE INDEX IF NOT EXISTS phones_key ON phones(key);
CREATE TABLE IF NOT EXISTS usage(
  phone TEXT NOT NULL, run TEXT NOT NULL, day TEXT NOT NULL, opens INTEGER NOT NULL, seconds INTEGER NOT NULL, photos INTEGER NOT NULL, videos INTEGER NOT NULL,
  PRIMARY KEY(phone, run, day));
CREATE TABLE IF NOT EXISTS errors(
  id TEXT PRIMARY KEY, phone TEXT NOT NULL, at INTEGER NOT NULL, version TEXT NOT NULL, kind TEXT NOT NULL, sign TEXT NOT NULL,
  title TEXT NOT NULL, detail TEXT NOT NULL, journal TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS errors_sign ON errors(sign);
CREATE TABLE IF NOT EXISTS signs(sign TEXT PRIMARY KEY, ticket INTEGER NOT NULL);
"""


# Colonnes venues après la première mise en ligne du bêta-test.
ADDED = (("periods", "frame", "TEXT NOT NULL DEFAULT ''"), ("phones", "given", "INTEGER NOT NULL DEFAULT 0"))


class Wrong(ValueError):
    """Une saisie refusée, avec la phrase à montrer."""


def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()


def clean(value, limit):
    """Texte venu d'un téléphone : sans caractères de contrôle, à sa longueur."""
    if not isinstance(value, str):
        return ""
    return re.sub(r"[^\S\n]+", " ", "".join(c if c == "\n" or c.isprintable() else " " for c in value.replace("\t", "    ")[:limit * 2])).strip()[:limit]


def midnight(day, after=0):
    """Début du jour [day], à l'heure du serveur ; [after] jours plus tard."""
    moment = date.fromisoformat(day) + timedelta(days=after)
    return int(datetime(moment.year, moment.month, moment.day).astimezone().timestamp())


def sign_of(kind, title, detail):
    """La même panne, sur deux téléphones ou deux jours, a la même signature : nombres et adresses n'y comptent pas."""
    own = [line.strip() for line in detail.splitlines() if "com.iroluma" in line][:3]
    return digest(re.sub(r"0x[0-9a-f]+|\d+", "#", "|".join([kind, title, *own])))[:16]


def missing(days, messages):
    """Ce qui manque à un testeur pour mériter le cadre : (jours d'usage, messages)."""
    return max(0, GIFT_DAYS - days), max(0, GIFT_MESSAGES - messages)


class Beta:
    """Toutes les méthodes sont appelées sous le verrou du service. Les refus aux téléphones sont des couples (statut HTTP, réponse)."""

    def __init__(self, path, clock):
        self.path, self.clock = path, clock

    @contextlib.contextmanager
    def db(self):
        c = sqlite3.connect(self.path, timeout=5)
        try:
            c.row_factory = sqlite3.Row
            c.executescript(SCHEMA)
            with c:
                for table, column, kind in ADDED:
                    if column not in {r["name"] for r in c.execute(f"PRAGMA table_info({table})")}:
                        c.execute(f"ALTER TABLE {table} ADD COLUMN {column} {kind}")
                yield c
        finally:
            c.close()

    # --- Périodes
    def _current(self, c):
        p = c.execute("SELECT * FROM periods WHERE closed=0 ORDER BY id DESC LIMIT 1").fetchone()
        return p if p and self.clock() < midnight(p["last"], 1) else None

    def period(self):
        """La période ouverte ou à venir, sinon None."""
        with self.db() as c:
            p = self._current(c)
            return dict(p) if p else None

    def periods(self):
        """Les périodes, la dernière en premier, avec le nombre de téléphones inscrits."""
        with self.db() as c:
            return [dict(r) for r in c.execute("SELECT p.*, (SELECT COUNT(*) FROM phones WHERE period=p.id) AS phones FROM periods p ORDER BY id DESC")]

    @staticmethod
    def _checked(name, first, last):
        name = clean(name, MAX_NAME)
        if not name:
            raise Wrong("Donnez un nom à la période, par exemple « Version de mars ».")
        try:
            begin, end = date.fromisoformat(first), date.fromisoformat(last)
        except (TypeError, ValueError):
            raise Wrong("Choisissez une date de début et une date de fin.") from None
        if end < begin:
            raise Wrong("La fin est avant le début.")
        if (end - begin).days > 366:
            raise Wrong("Un an au plus par période.")
        return name, begin.isoformat(), end.isoformat()

    def open(self, name, first, last, premium):
        name, first, last = self._checked(name, first, last)
        if self.clock() >= midnight(last, 1):
            raise Wrong("La date de fin est déjà passée.")
        with self.db() as c:
            if self._current(c):
                raise Wrong("Une période est déjà ouverte : clôturez-la d'abord.")
            c.execute("INSERT INTO periods(name, first, last, premium, code) VALUES(?,?,?,?,?)", (name, first, last, int(premium), secrets.token_urlsafe(20)))

    def change(self, name, first, last, premium):
        """Les téléphones déjà inscrits reçoivent la nouvelle date à leur prochaine ouverture."""
        name, first, last = self._checked(name, first, last)
        if self.clock() >= midnight(last, 1):
            raise Wrong("La date de fin est déjà passée. Pour arrêter maintenant, clôturez la période.")
        with self.db() as c:
            p = self._current(c)
            if p:
                c.execute("UPDATE periods SET name=?, first=?, last=?, premium=? WHERE id=?", (name, first, last, int(premium), p["id"]))
            return bool(p)

    def renew(self):
        """Nouveau QR Code : l'ancien n'inscrit plus personne, les téléphones déjà inscrits restent."""
        with self.db() as c:
            p = self._current(c)
            if p:
                c.execute("UPDATE periods SET code=? WHERE id=?", (secrets.token_urlsafe(20), p["id"]))
            return bool(p)

    def close(self):
        with self.db() as c:
            p = self._current(c)
            if p:
                c.execute("UPDATE periods SET closed=? WHERE id=?", (self.clock(), p["id"]))
            return bool(p)

    # --- Ce que demandent les téléphones
    @staticmethod
    def _card(p):
        return {"name": p["name"], "until": midnight(p["last"], 1), "premium": bool(p["premium"])}

    def join(self, code, key, device, name, about):
        with self.db() as c:
            p = self._current(c)
            if not p or not secrets.compare_digest(p["code"], code):
                return 404, {"error": "code inconnu ou période terminée"}
            if self.clock() < midnight(p["first"]):
                return 409, {"error": "pas encore commencé"}
            mark, now = digest("beta:" + device), self.clock()
            known = c.execute("SELECT * FROM phones WHERE period=? AND device=?", (p["id"], mark)).fetchone()
            if known and known["out"]:
                return 403, {"error": "téléphone exclu"}
            if known:
                c.execute("UPDATE phones SET key=?, name=?, seen=? WHERE id=?", (digest(key), clean(name, MAX_NAME), now, known["id"]))
                phone = known["id"]
            else:
                if c.execute("SELECT COUNT(*) FROM phones WHERE period=?", (p["id"],)).fetchone()[0] >= MAX_PHONES:
                    return 429, {"error": "trop de téléphones"}
                phone = secrets.token_hex(6)
                c.execute("INSERT INTO phones(id, period, device, key, name, at, seen) VALUES(?,?,?,?,?,?,?)", (phone, p["id"], mark, digest(key), clean(name, MAX_NAME), now, now))
            self._about(c, phone, about)
            return 200, self._card(p)

    @staticmethod
    def _about(c, phone, about):
        if isinstance(about, dict):
            c.execute("UPDATE phones SET version=?, model=?, system=?, language=? WHERE id=?", (*(clean(about.get(n), limit) for n, limit in ABOUT.items()), phone))

    def sync(self, key, about, days, errors):
        """(statut, réponse, téléphone). 410 : ce téléphone n'est plus testeur, rien n'est gardé de ce qu'il envoyait."""
        with self.db() as c:
            p, mark = self._current(c), digest(key)
            phone = p and c.execute("SELECT * FROM phones WHERE key=? AND period=? AND out=0", (mark, p["id"])).fetchone()
            if not phone:
                return 410, {"error": "bêta-test terminé"}, None
            now = self.clock()
            c.execute("UPDATE phones SET seen=? WHERE id=?", (now, phone["id"]))
            self._about(c, phone["id"], about)
            for d in days[:60] if isinstance(days, list) else []:
                self._day(c, phone["id"], mark[:8], d)
            for e in errors[:20] if isinstance(errors, list) else []:
                self._error(c, phone["id"], now, e)
            c.execute("DELETE FROM errors WHERE phone=? AND id NOT IN (SELECT id FROM errors WHERE phone=? ORDER BY at DESC LIMIT ?)", (phone["id"], phone["id"], MAX_ERRORS))
            return 200, self._card(p), dict(c.execute("SELECT * FROM phones WHERE id=?", (phone["id"],)).fetchone())

    @staticmethod
    def _day(c, phone, run, d):
        """Les compteurs d'un jour sont des totaux : une demande rejouée ne compte pas deux fois."""
        try:
            day = date.fromisoformat(d["day"]).isoformat()
            counts = [min(max(int(d[n]), 0), 86400) for n in COUNTS]
        except (KeyError, TypeError, ValueError):
            return
        c.execute("""INSERT INTO usage VALUES(?,?,?,?,?,?,?) ON CONFLICT(phone, run, day) DO UPDATE SET
            opens=max(opens, excluded.opens), seconds=max(seconds, excluded.seconds), photos=max(photos, excluded.photos), videos=max(videos, excluded.videos)""", (phone, run, day, *counts))

    @staticmethod
    def _error(c, phone, now, e):
        if not isinstance(e, dict) or not re.fullmatch(r"[0-9a-f]{32}", str(e.get("id"))) or e.get("kind") not in KINDS:
            return
        at = e.get("at") if isinstance(e.get("at"), int) else now
        title, detail = clean(e.get("title"), MAX_TITLE) or "sans titre", clean(e.get("detail"), MAX_DETAIL)
        c.execute("INSERT OR IGNORE INTO errors VALUES(?,?,?,?,?,?,?,?,?)", (e["id"], phone, min(max(at, 0), now), clean(e.get("version"), 40), e["kind"], sign_of(e["kind"], title, detail), title, detail, clean(e.get("journal"), MAX_JOURNAL)))

    def finished(self, key):
        """(statut, téléphone et période) d'un testeur qui demande son remerciement. 202 : sa période court encore, il redemandera."""
        with self.db() as c:
            row = c.execute("""SELECT p.id, p.out, p.period, e.frame, (SELECT COUNT(DISTINCT day) FROM usage WHERE phone=p.id) AS days
                FROM phones p JOIN periods e ON e.id=p.period WHERE p.key=? ORDER BY p.period DESC""", (digest(key),)).fetchone()
            if not row or row["out"]:
                return 404, None
            now = self._current(c)
            return (202, None) if now and now["id"] == row["period"] else (200, dict(row))

    def give(self, phone):
        with self.db() as c:
            c.execute("UPDATE phones SET given=? WHERE id=? AND given=0", (self.clock(), phone))

    def set_frame(self, period, frame):
        """Le cadre que recevront les testeurs de cette période, à sa fin."""
        with self.db() as c:
            return c.execute("UPDATE periods SET frame=? WHERE id=?", (frame, period)).rowcount > 0

    def leave(self, key):
        """La personne quitte le test : tout ce que son téléphone a envoyé disparaît. Rend son identifiant, ou None."""
        with self.db() as c:
            phone = c.execute("SELECT id FROM phones WHERE key=? ORDER BY period DESC", (digest(key),)).fetchone()
            if phone:
                self._erase(c, phone["id"])
            return phone["id"] if phone else None

    @staticmethod
    def _erase(c, phone):
        for table, column in (("usage", "phone"), ("errors", "phone"), ("phones", "id")):
            c.execute(f"DELETE FROM {table} WHERE {column}=?", (phone,))

    # --- Administration
    PHONES = """SELECT p.*, COALESCE(SUM(u.opens),0) AS opens, COALESCE(SUM(u.seconds),0) AS seconds, COALESCE(SUM(u.photos),0) AS photos,
        COALESCE(SUM(u.videos),0) AS videos, COUNT(DISTINCT u.day) AS days, (SELECT COUNT(*) FROM errors WHERE phone=p.id) AS errors
        FROM phones p LEFT JOIN usage u ON u.phone=p.id WHERE """

    def phones(self, period):
        with self.db() as c:
            return [dict(r) for r in c.execute(self.PHONES + "p.period=? GROUP BY p.id ORDER BY p.out, p.seen DESC", (period,))]

    def phone(self, key):
        """Un téléphone, ses trente derniers jours d'usage et ses dernières erreurs."""
        with self.db() as c:
            r = c.execute(self.PHONES + "p.id=? GROUP BY p.id", (key,)).fetchone()
            if not r:
                return None
            usage = c.execute("SELECT day, SUM(opens) AS opens, SUM(seconds) AS seconds, SUM(photos) AS photos, SUM(videos) AS videos FROM usage WHERE phone=? GROUP BY day ORDER BY day DESC LIMIT 30", (key,))
            recent = c.execute("SELECT id, at, kind, sign, title, version FROM errors WHERE phone=? ORDER BY at DESC LIMIT 20", (key,))
            return {**dict(r), "usage": [dict(u) for u in usage], "recent": [dict(e) for e in recent]}

    def exclude(self, key, out):
        with self.db() as c:
            return c.execute("UPDATE phones SET out=? WHERE id=?", (int(out), key)).rowcount > 0

    def delete(self, key):
        """Oublie un téléphone et ce qu'il a envoyé. Il peut revenir en filmant le QR Code, contrairement à un téléphone exclu."""
        with self.db() as c:
            known = c.execute("SELECT 1 FROM phones WHERE id=?", (key,)).fetchone()
            self._erase(c, key)
            return bool(known)

    def troubles(self):
        """Les pannes, chacune une fois, la plus récente en premier."""
        with self.db() as c:
            return [dict(r) for r in c.execute("""SELECT e.sign, e.kind, e.title, COUNT(*) AS times, COUNT(DISTINCT e.phone) AS phones, MAX(e.at) AS last, MIN(e.at) AS first,
                GROUP_CONCAT(DISTINCT e.version) AS versions, s.ticket FROM errors e LEFT JOIN signs s ON s.sign=e.sign GROUP BY e.sign ORDER BY last DESC LIMIT 200""")]

    def trouble(self, sign):
        """Une panne et ses cinq derniers exemples."""
        found = next((t for t in self.troubles() if t["sign"] == sign), None)
        if not found:
            return None
        with self.db() as c:
            rows = c.execute("SELECT e.*, p.name, p.model, p.system FROM errors e LEFT JOIN phones p ON p.id=e.phone WHERE e.sign=? ORDER BY e.at DESC LIMIT 5", (sign,))
            return {**found, "samples": [dict(r) for r in rows]}

    def attach(self, sign, ticket):
        with self.db() as c:
            c.execute("INSERT OR REPLACE INTO signs VALUES(?,?)", (sign, ticket))

    def clean_up(self):
        """Efface usage, erreurs et téléphones des périodes finies depuis KEEP_DAYS jours. Les messages, sans rapport avec cette base, restent."""
        with self.db() as c:
            for p in c.execute("SELECT * FROM periods").fetchall():
                end = min(p["closed"] or self.clock(), midnight(p["last"], 1))
                if self.clock() - end > KEEP_DAYS * 86400:
                    for phone in c.execute("SELECT id FROM phones WHERE period=?", (p["id"],)).fetchall():
                        self._erase(c, phone["id"])
