"""Boîte à tickets : ce que signalent les bêta-testeurs, et son suivi. Vu et piloté par l'administration seule.

Un ticket garde une copie du nom, du téléphone et de la version : il reste lisible après la fin du bêta-test.
Chaque changement d'état et chaque note s'ajoutent à son fil, sans rien effacer.
"""
import contextlib
import re
import sqlite3

from beta import clean

KINDS = {"bug": "Bug", "change": "Évolution", "idea": "Idée", "other": "Autre"}
STATES = {"new": "Nouveau", "todo": "À faire", "doing": "En cours", "done": "Résolu", "closed": "Sans suite"}
OPEN = ("new", "todo", "doing")
MAX_SUBJECT, MAX_MESSAGE, MAX_NOTE, MAX_FIXED = 80, 2000, 2000, 20
# Par téléphone : une boîte pleine ne doit pas l'être d'une seule personne.
MAX_PER_PHONE = 300

SCHEMA = """
CREATE TABLE IF NOT EXISTS tickets(
  id INTEGER PRIMARY KEY AUTOINCREMENT, uid TEXT UNIQUE, phone TEXT NOT NULL, name TEXT NOT NULL, model TEXT NOT NULL, system TEXT NOT NULL, version TEXT NOT NULL,
  at INTEGER NOT NULL, kind TEXT NOT NULL, subject TEXT NOT NULL, message TEXT NOT NULL, state TEXT NOT NULL DEFAULT 'new', fixed TEXT NOT NULL DEFAULT '');
CREATE TABLE IF NOT EXISTS steps(ticket INTEGER NOT NULL, at INTEGER NOT NULL, text TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS steps_ticket ON steps(ticket);
"""


class Tickets:
    """Toutes les méthodes sont appelées sous le verrou du service."""

    def __init__(self, path, clock):
        self.path, self.clock = path, clock

    @contextlib.contextmanager
    def db(self):
        c = sqlite3.connect(self.path, timeout=5)
        try:
            c.row_factory = sqlite3.Row
            c.executescript(SCHEMA)
            with c:
                yield c
        finally:
            c.close()

    def receive(self, phone, sent):
        """Messages d'un téléphone inscrit. Rend ceux qui sont rangés : l'application ne les enverra plus."""
        kept = []
        with self.db() as c:
            room = MAX_PER_PHONE - c.execute("SELECT COUNT(*) FROM tickets WHERE phone=?", (phone["id"],)).fetchone()[0]
            for t in sent[:20] if isinstance(sent, list) else []:
                if not isinstance(t, dict) or not re.fullmatch(r"[0-9a-f]{32}", str(t.get("id"))):
                    continue
                subject, message = clean(t.get("subject"), MAX_SUBJECT).replace("\n", " "), clean(t.get("message"), MAX_MESSAGE)
                # Vide ou de trop : accepté sans être rangé, sinon le téléphone le renverrait sans fin.
                if (subject or message) and room > 0:
                    at = t.get("at") if isinstance(t.get("at"), int) else self.clock()
                    c.execute("INSERT OR IGNORE INTO tickets(uid, phone, name, model, system, version, at, kind, subject, message) VALUES(?,?,?,?,?,?,?,?,?,?)", (
                        t["id"], phone["id"], phone["name"], phone["model"], phone["system"], clean(t.get("version"), 40) or phone["version"],
                        min(max(at, 0), self.clock()), t.get("kind") if t.get("kind") in KINDS else "other", subject or message.split("\n")[0][:MAX_SUBJECT], message))
                    room -= 1
                kept.append(t["id"])
        return kept

    def told(self):
        """Nombre de messages par téléphone."""
        with self.db() as c:
            return dict(c.execute("SELECT phone, COUNT(*) FROM tickets WHERE phone<>'' GROUP BY phone").fetchall())

    def create(self, kind, subject, message):
        """Ticket ouvert par l'administration. Rend son numéro, ou None sans objet."""
        subject = clean(subject, MAX_SUBJECT).replace("\n", " ")
        if not subject:
            return None
        with self.db() as c:
            return c.execute("INSERT INTO tickets(phone, name, model, system, version, at, kind, subject, message, state) VALUES('','','','','',?,?,?,?,'todo')",
                             (self.clock(), kind if kind in KINDS else "other", subject, clean(message, MAX_MESSAGE))).lastrowid

    def counts(self):
        with self.db() as c:
            return dict(c.execute("SELECT state, COUNT(*) FROM tickets GROUP BY state").fetchall())

    def listing(self, state="", kind="", phone=""):
        """Les tickets ouverts d'abord ; dans chaque état, le plus récent en premier. [state] vaut aussi « open », pour tout ce qui reste à traiter."""
        where, values = ["1=1"], []
        if state == "open":
            where.append(f"state IN ({','.join('?' * len(OPEN))})")
            values += OPEN
        for column, value in (("state", state if state != "open" else ""), ("kind", kind), ("phone", phone)):
            if value:
                where.append(f"{column}=?")
                values.append(value)
        order = " ".join(f"WHEN '{s}' THEN {i}" for i, s in enumerate(("new", "doing", "todo", "done", "closed")))
        with self.db() as c:
            return [dict(r) for r in c.execute(f"SELECT * FROM tickets WHERE {' AND '.join(where)} ORDER BY CASE state {order} END, at DESC LIMIT 500", values)]

    def get(self, key):
        with self.db() as c:
            r = c.execute("SELECT * FROM tickets WHERE id=?", (key,)).fetchone()
            return {**dict(r), "steps": [dict(s) for s in c.execute("SELECT at, text FROM steps WHERE ticket=? ORDER BY at, rowid", (key,))]} if r else None

    def update(self, key, state, kind, fixed, note):
        """Change l'état, le type ou la version qui corrige, et ajoute une note. Chaque changement laisse une ligne dans le fil."""
        t = self.get(key)
        if not t or state not in STATES or kind not in KINDS:
            return False
        fixed, note = clean(fixed, MAX_FIXED).replace("\n", " "), clean(note, MAX_NOTE)
        said = []
        if state != t["state"]:
            said.append(f"{STATES[t['state']]} → {STATES[state]}")
        if kind != t["kind"]:
            said.append(f"Type : {KINDS[t['kind']]} → {KINDS[kind]}")
        if fixed != t["fixed"]:
            said.append(f"Version : {fixed or 'retirée'}")
        with self.db() as c:
            c.execute("UPDATE tickets SET state=?, kind=?, fixed=? WHERE id=?", (state, kind, fixed, key))
            for text in (" · ".join(said), note):
                if text:
                    c.execute("INSERT INTO steps VALUES(?,?,?)", (key, self.clock(), text))
        return True

    def delete(self, key):
        with self.db() as c:
            c.execute("DELETE FROM steps WHERE ticket=?", (key,))
            return c.execute("DELETE FROM tickets WHERE id=?", (key,)).rowcount > 0

    def forget(self, phone):
        """La personne a quitté le test : ses messages restent, sans son nom ni son téléphone."""
        with self.db() as c:
            c.execute("UPDATE tickets SET name='', phone='', uid=NULL WHERE phone=? AND phone<>''", (phone,))
