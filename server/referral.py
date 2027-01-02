"""Parrainage : un parrain invite, ses filleuls installent l'application, des paliers ouvrent Premium.

Aucun compte. Le parrain est reconnu par une clé tirée au hasard dans l'application (seule son empreinte est
gardée) et par son téléphone ; le filleul, par son téléphone. Un téléphone n'arrive ici que sous la forme d'un
condensé, condensé une seconde fois avant d'être rangé : ni modèle, ni numéro, ni adresse.

Règles de fond :
- un téléphone n'est filleul qu'une fois, et jamais s'il est déjà parrain ;
- un filleul compte après 5 photos ou vidéos (« valid ») ; sa période offerte commence au même moment, pas avant ;
- `earned` retient le plus haut palier jamais atteint : relever un palier ne reprend rien, le baisser récompense aussitôt ;
- la clé d'un parrain est secrète : elle déplace son parrainage. Sa page de suivi n'en reçoit qu'un dérivé, qui lit le compteur et ne change rien ;
- le temps gagné commence quand l'application du parrain le reçoit, à la suite du Premium déjà en cours.
"""
import base64
import contextlib
import hashlib
import secrets

from database import opened

DEFAULT_TIERS = ((5, 1), (10, 6), (15, 12))
DEFAULT_GUEST_DAYS = 7
MAX_GUESTS, MAX_MONTHS, MAX_GUEST_DAYS = 1000, 12, 31
# Un parrain change de téléphone, pas toutes les semaines : sans délai, une clé prêtée ouvrirait Premium partout.
MOVE_DAYS = 30
DAY = 86400

SCHEMA = """
CREATE TABLE IF NOT EXISTS sponsors(
  invite TEXT PRIMARY KEY, device TEXT NOT NULL UNIQUE, at INTEGER NOT NULL, moved INTEGER NOT NULL DEFAULT 0,
  earned INTEGER NOT NULL DEFAULT 0, granted INTEGER NOT NULL DEFAULT 0, until INTEGER NOT NULL DEFAULT 0, blocked INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS keys(key TEXT PRIMARY KEY, invite TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS views(view TEXT PRIMARY KEY, invite TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS guests(
  device TEXT PRIMARY KEY, invite TEXT NOT NULL, at INTEGER NOT NULL, until INTEGER NOT NULL, valid INTEGER NOT NULL DEFAULT 0);
CREATE INDEX IF NOT EXISTS guests_invite ON guests(invite);
CREATE TABLE IF NOT EXISTS rules(name TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()


def view_of(key):
    """Le lien de suivi, tiré de la clé du parrain : l'application fait le même calcul. Il ne permet pas de retrouver la clé."""
    return base64.urlsafe_b64encode(hashlib.sha256(f"iroluma-suivi:{key}".encode()).digest()).decode()[:27]


class Referrals:
    """Toutes les méthodes sont appelées sous le verrou du service. Les refus sont des couples (statut HTTP, réponse)."""

    def __init__(self, path, add_months, clock):
        self.path, self.add_months, self.clock = path, add_months, clock

    @contextlib.contextmanager
    def db(self):
        with opened(self.path, SCHEMA) as c, c:
            yield c

    # ------------------------------------------------------------- règles
    @staticmethod
    def _rules(c):
        saved = {r["name"]: r["value"] for r in c.execute("SELECT * FROM rules")}
        tiers = tuple(tuple(map(int, t.split(":"))) for t in saved["tiers"].split(",")) if saved.get("tiers") else DEFAULT_TIERS
        return {"open": saved.get("open") == "1", "tiers": tiers, "guestDays": int(saved.get("guestDays", DEFAULT_GUEST_DAYS))}

    def rules(self):
        with self.db() as c:
            return self._rules(c)

    @staticmethod
    def check_rules(tiers, guest_days):
        """`None` si tout va bien, sinon la raison, telle qu'affichée à l'administration."""
        if not tiers:
            return "Gardez au moins un palier."
        if any(not 1 <= g <= MAX_GUESTS or not 1 <= m <= MAX_MONTHS for g, m in tiers):
            return f"Un palier va de 1 à {MAX_GUESTS} filleuls, et de 1 à {MAX_MONTHS} mois."
        if any(a[0] >= b[0] or a[1] >= b[1] for a, b in zip(tiers, tiers[1:])):
            return "Chaque palier doit demander plus de filleuls et donner plus de mois que le précédent."
        if not 0 <= guest_days <= MAX_GUEST_DAYS:
            return f"La période offerte au filleul va de 0 à {MAX_GUEST_DAYS} jours."
        return None

    def set_rules(self, tiers, guest_days, is_open):
        reason = self.check_rules(tiers, guest_days)
        if reason:
            raise ValueError(reason)
        with self.db() as c:
            # Ce qui est gagné avec les anciennes règles l'est pour de bon ; puis les nouvelles récompensent aussitôt.
            self._award(c, self._rules(c)["tiers"])
            c.executemany("INSERT OR REPLACE INTO rules VALUES(?,?)", (
                ("tiers", ",".join(f"{g}:{m}" for g, m in tiers)), ("guestDays", str(guest_days)), ("open", "1" if is_open else "0")))
            self._award(c, tiers)

    @staticmethod
    def _award(c, tiers, invite=None):
        for guests, months in tiers:
            c.execute("UPDATE sponsors SET earned=? WHERE earned<? AND blocked=0 AND (? IS NULL OR invite=?) AND "
                      "(SELECT COUNT(*) FROM guests g WHERE g.invite=sponsors.invite AND g.valid>0)>=?", (months, months, invite, invite, guests))

    # ----------------------------------------------------------- parrains
    @staticmethod
    def _by_key(c, key):
        return c.execute("SELECT s.* FROM sponsors s JOIN keys k ON k.invite=s.invite WHERE k.key=?", (digest(key),)).fetchone()

    @staticmethod
    def _remember(c, key, invite):
        c.execute("INSERT OR IGNORE INTO keys VALUES(?,?)", (digest(key), invite))
        c.execute("INSERT OR IGNORE INTO views VALUES(?,?)", (digest(view_of(key)), invite))

    @staticmethod
    def _by_device(c, who):
        return c.execute("SELECT * FROM sponsors WHERE device=?", (who,)).fetchone()

    def _state(self, c, s):
        n = c.execute("SELECT COUNT(*) total, COALESCE(SUM(valid>0),0) valid FROM guests WHERE invite=?", (s["invite"],)).fetchone()
        rules = self._rules(c)
        return {"invite": s["invite"], "guests": n["valid"], "pending": n["total"] - n["valid"], "tiers": rules["tiers"], "guestDays": rules["guestDays"],
                "months": s["earned"], "until": 0 if s["blocked"] else s["until"], "blocked": bool(s["blocked"])}

    def _claim(self, c, s, busy_until):
        """Remet au téléphone les mois gagnés et pas encore reçus. [busy_until] : fin du Premium déjà en cours."""
        now = self.clock()
        if s["earned"] > s["granted"] and not s["blocked"]:
            until = self.add_months(max(now, s["until"], busy_until), s["earned"] - s["granted"])
            c.execute("UPDATE sponsors SET granted=earned, until=? WHERE invite=?", (until, s["invite"]))
            s = c.execute("SELECT * FROM sponsors WHERE invite=?", (s["invite"],)).fetchone()
        return 200, self._state(c, s)

    def _busy(self, c, who, busy_until):
        guest = c.execute("SELECT until FROM guests WHERE device=?", (who,)).fetchone()
        return max(busy_until, guest["until"] if guest else 0)

    def open(self, key, device, busy_until=0):
        """L'application s'inscrit, puis revient lire son compteur et chercher ses récompenses."""
        who = digest(device)
        with self.db() as c:
            s = self._by_key(c, key)
            if s is not None and s["device"] != who:
                return 409, {"error": "parti sur un autre telephone"}
            if s is None:
                # Application réinstallée sur le même téléphone : le parrain retrouve ses filleuls avec sa nouvelle clé.
                s = self._by_device(c, who)
                if s is None:
                    if not self._rules(c)["open"]:
                        return 403, {"error": "parrainage ferme"}
                    c.execute("INSERT INTO sponsors(invite,device,at) VALUES(?,?,?)", (secrets.token_urlsafe(9), who, self.clock()))
                    s = self._by_device(c, who)
            self._remember(c, key, s["invite"])
            return self._claim(c, s, self._busy(c, who, busy_until))

    def find(self, key, device, busy_until=0):
        """« Récupérer mon parrainage » sur le même téléphone : ne crée rien si ce téléphone n'en a pas."""
        who = digest(device)
        with self.db() as c:
            s = self._by_device(c, who)
            if s is None:
                return 404, {"error": "aucun parrainage"}
            self._remember(c, key, s["invite"])
            return self._claim(c, s, self._busy(c, who, busy_until))

    def state(self, view):
        """Le compteur, pour la page du site. Ne donne ni ne change rien."""
        with self.db() as c:
            s = c.execute("SELECT s.* FROM sponsors s JOIN views v ON v.invite=s.invite WHERE v.view=?", (digest(view),)).fetchone()
            return (404, {"error": "cle inconnue"}) if s is None else (200, self._state(c, s))

    def move(self, key, device, busy_until=0):
        """Le QR Code de secours, filmé par un autre téléphone : le parrainage le suit, et quitte l'ancien."""
        who, now = digest(device), self.clock()
        with self.db() as c:
            s = self._by_key(c, key)
            if s is None:
                return 404, {"error": "cle inconnue"}
            if s["device"] != who:
                if now - s["moved"] < MOVE_DAYS * DAY:
                    return 429, {"error": "deja deplace recemment"}
                here = self._by_device(c, who)
                if here is not None:
                    if here["blocked"] or c.execute("SELECT 1 FROM guests WHERE invite=?", (here["invite"],)).fetchone():
                        return 409, {"error": "ce telephone a deja ses filleuls"}
                    c.execute("DELETE FROM sponsors WHERE invite=?", (here["invite"],))
                    c.execute("DELETE FROM keys WHERE invite=?", (here["invite"],))
                    c.execute("DELETE FROM views WHERE invite=?", (here["invite"],))
                c.execute("UPDATE sponsors SET device=?, moved=? WHERE invite=?", (who, now, s["invite"]))
                s = self._by_key(c, key)
            return self._claim(c, s, self._busy(c, who, busy_until))

    # ----------------------------------------------------------- filleuls
    def join(self, invite, device):
        """Invitation activée. Rien n'est offert avant les 5 prises : `until` reste à 0 jusque-là."""
        who, now = digest(device), self.clock()
        with self.db() as c:
            known = c.execute("SELECT * FROM guests WHERE device=?", (who,)).fetchone()
            if known is not None:
                # Réponse perdue en route, ou application réinstallée : le même cadeau, pas un second.
                return (200, {"until": known["until"], "valid": known["valid"] > 0}) if known["invite"] == invite else (409, {"error": "deja filleul"})
            s = c.execute("SELECT blocked FROM sponsors WHERE invite=?", (invite,)).fetchone()
            if s is None or s["blocked"]:
                return 404, {"error": "invitation inconnue"}
            if self._by_device(c, who) is not None:
                return 410, {"error": "deja utilisateur"}
            c.execute("INSERT INTO guests(device,invite,at,until) VALUES(?,?,?,0)", (who, invite, now))
            return 200, {"until": 0, "valid": False}

    def validate(self, device, busy_until=0):
        """Cinquième photo ou vidéo du filleul : il compte pour son parrain et reçoit sa période offerte, une seule fois."""
        who = digest(device)
        with self.db() as c:
            guest = c.execute("SELECT * FROM guests WHERE device=?", (who,)).fetchone()
            if guest is None:
                return 404, {"error": "pas filleul"}
            until = guest["until"]
            if not guest["valid"]:
                now, rules, own = self.clock(), self._rules(c), self._by_device(c, who)
                # Déjà parrain à son tour, ou Premium déjà ouvert par QR Code : les durées se suivent.
                busy = max(now, busy_until, own["until"] if own is not None and not own["blocked"] else 0)
                until = busy + rules["guestDays"] * DAY if rules["guestDays"] else 0
                c.execute("UPDATE guests SET valid=?, until=? WHERE device=?", (now, until, who))
                self._award(c, rules["tiers"], guest["invite"])
            return 200, {"until": until, "valid": True}

    def is_known(self, key, device):
        with self.db() as c:
            return self._by_key(c, key) is not None or self._by_device(c, digest(device)) is not None

    def until_of(self, device):
        """Fin du Premium déjà obtenu ici par ce téléphone : un QR Code du site s'y ajoute."""
        who = digest(device)
        with self.db() as c:
            s = self._by_device(c, who)
            return self._busy(c, who, s["until"] if s is not None and not s["blocked"] else 0)

    # ----------------------------------------------------- administration
    def block(self, invite, on):
        with self.db() as c:
            done = c.execute("UPDATE sponsors SET blocked=? WHERE invite=?", (1 if on else 0, invite)).rowcount > 0
            if done and not on:
                self._award(c, self._rules(c)["tiers"], invite)
            return done

    def forget(self, invite):
        """Une personne demande l'effacement : son parrainage, ses clés et sa propre venue comme filleule. Ses filleuls gardent leur cadeau, sans parrain."""
        with self.db() as c:
            s = c.execute("SELECT device FROM sponsors WHERE invite=?", (invite,)).fetchone()
            if s is None:
                return False
            c.execute("DELETE FROM guests WHERE device=?", (s["device"],))
            for table in ("sponsors", "keys", "views"):
                c.execute(f"DELETE FROM {table} WHERE invite=?", (invite,))
            return True

    def report(self, limit=30):
        """Où les parrains s'arrêtent, et les plus actifs. `recent` : filleuls validés depuis 24 h, une rafale trahit la triche."""
        with self.db() as c:
            per = ("SELECT s.*, COALESCE(SUM(g.valid>0),0) valid, COUNT(g.device) total, COALESCE(SUM(g.valid>?),0) recent "
                   "FROM sponsors s LEFT JOIN guests g ON g.invite=s.invite GROUP BY s.invite")
            since = self.clock() - DAY
            steps = {r["valid"]: r["n"] for r in c.execute(f"SELECT valid, COUNT(*) n FROM ({per}) WHERE blocked=0 GROUP BY valid", (since,))}
            top = [dict(r) for r in c.execute(f"{per} ORDER BY valid DESC, total DESC, s.at DESC LIMIT ?", (since, limit))]
            return {"steps": steps, "top": top}
