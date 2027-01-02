"""QR Codes ouvrant Premium, à usage unique.

Seule l'empreinte du secret est gardée : ni la page ni une copie des données ne permettent de refaire un QR Code.
L'installation qui l'a utilisé n'est connue, elle aussi, que par son empreinte.

Tout est dans la base. Un `unlocks.json` laissé par une ancienne version du site y est repris, puis supprimé.
"""
import contextlib
import json
import os

from database import opened

# Durée « à vie » : zéro mois, et une fin au 1er janvier 2100. Les applications déjà installées n'y voient qu'une date lointaine.
LIFETIME, FOREVER = 0, 4102444800

SCHEMA = """
CREATE TABLE IF NOT EXISTS codes(
  id TEXT PRIMARY KEY, months INTEGER NOT NULL, name TEXT NOT NULL DEFAULT '', at TEXT NOT NULL,
  until INTEGER NOT NULL DEFAULT 0, device TEXT, used TEXT);
CREATE INDEX IF NOT EXISTS codes_device ON codes(device, until);
CREATE INDEX IF NOT EXISTS codes_at ON codes(at);
CREATE TABLE IF NOT EXISTS facts(name TEXT PRIMARY KEY, value TEXT NOT NULL);
"""


class Unlocks:
    """Appelé sous le verrou du service pour tout ce qui écrit. [old] : ancien fichier, repris puis supprimé."""

    def __init__(self, path, old):
        self.path, self.old = path, old

    @contextlib.contextmanager
    def db(self):
        with opened(self.path, SCHEMA) as c:
            if os.path.exists(self.old):
                self._take_over(c)
            with c:
                # Lire puis écrire sans que rien ne passe entre les deux : un code ne sert qu'une fois.
                c.execute("BEGIN IMMEDIATE")
                yield c

    def _take_over(self, c):
        """Reprend l'ancien fichier, en entier ou pas du tout, et ne le supprime qu'une fois la base écrite sur le disque.
        Abîmé, il arrête tout et reste en place : l'effacer perdrait des codes déjà distribués."""
        # Déjà repris, mais pas encore supprimé : le relire ferait revenir les codes annulés depuis.
        if not c.execute("SELECT 1 FROM facts WHERE name='json'").fetchone():
            with open(self.old, encoding="utf-8") as f:
                data = json.load(f)
            if not isinstance(data, dict):
                raise ValueError("unlocks.json illisible")
            try:
                rows = [(k, int(e["months"]), e.get("name") or "", e.get("at") or "", int(e.get("until") or 0), e.get("device"), e.get("usedAt")) for k, e in data.items()]
            except (KeyError, TypeError, AttributeError) as error:
                raise ValueError("unlocks.json illisible") from error
            with c:
                # Un code déjà dans la base y garde son état.
                c.executemany("INSERT OR IGNORE INTO codes VALUES(?,?,?,?,?,?,?)", rows)
                c.execute("INSERT INTO facts VALUES('json','repris')")
        with contextlib.suppress(OSError):
            os.unlink(self.old)
            with c:
                c.execute("DELETE FROM facts WHERE name='json'")

    def create(self, key, months, name, at):
        with self.db() as c:
            c.execute("INSERT INTO codes(id,months,name,at) VALUES(?,?,?,?)", (key, months, name, at))

    @staticmethod
    def _until(c, who):
        return c.execute("SELECT COALESCE(MAX(until),0) FROM codes WHERE device=?", (who,)).fetchone()[0]

    def until_of(self, who):
        """Fin du Premium ouvert par QR Code pour cette installation, 0 sinon."""
        with self.db() as c:
            return self._until(c, who)

    def redeem(self, key, who, begin, add_months, at):
        """(statut HTTP, réponse). [begin] : fin du Premium déjà en cours, ou maintenant."""
        with self.db() as c:
            code = c.execute("SELECT * FROM codes WHERE id=?", (key,)).fetchone()
            if code is None:
                return 404, {"error": "code inconnu"}
            if code["until"]:
                # Réponse perdue en route : la même installation la retrouve, sans gagner de temps.
                return (200, {"until": code["until"]}) if code["device"] == who else (409, {"error": "code deja utilise"})
            # Un nouveau code prolonge celui en cours au lieu de l'écraser.
            until = FOREVER if code["months"] == LIFETIME else add_months(max(begin, self._until(c, who)), code["months"])
            c.execute("UPDATE codes SET until=?, device=?, used=? WHERE id=?", (until, who, at, key))
            return 200, {"until": until}

    def cancel(self, key):
        """Vrai si le code attendait encore ; un code utilisé ne s'annule pas."""
        with self.db() as c:
            return c.execute("DELETE FROM codes WHERE id=? AND until=0", (key,)).rowcount > 0

    def forget(self, key):
        """Une personne demande l'effacement : le code reste utilisé, sans pense-bête ni lien avec son téléphone."""
        with self.db() as c:
            return c.execute("UPDATE codes SET name='', device=NULL WHERE id=? AND until>0", (key,)).rowcount > 0

    def page(self, now, search="", number=1, size=50):
        """Une page de la liste, la plus récente d'abord, et les totaux de tous les codes."""
        with self.db() as c:
            waiting, active, ended = c.execute("SELECT COALESCE(SUM(until=0),0), COALESCE(SUM(until>?),0), COALESCE(SUM(until>0 AND until<=?),0) FROM codes", (now, now)).fetchone()
            like = "%" + "".join("\\" + x if x in "\\%_" else x for x in search) + "%"
            found = c.execute("SELECT COUNT(*) FROM codes WHERE name LIKE ? ESCAPE '\\'", (like,)).fetchone()[0] if search else waiting + active + ended
            pages = max(1, -(-found // size))
            number = min(max(1, number), pages)
            where, args = ("WHERE name LIKE ? ESCAPE '\\'", [like]) if search else ("", [])
            rows = [dict(r) for r in c.execute(f"SELECT * FROM codes {where} ORDER BY at DESC, rowid DESC LIMIT ? OFFSET ?", (*args, size, (number - 1) * size))]
            return {"rows": rows, "waiting": waiting, "active": active, "ended": ended, "found": found, "page": number, "pages": pages, "search": search}
