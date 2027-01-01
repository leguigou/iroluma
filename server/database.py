"""Ouverture d'une base SQLite, commune à tous les rangements."""
import contextlib
import sqlite3


@contextlib.contextmanager
def opened(path, schema):
    """Connexion dont les tables existent, fermée quoi qu'il arrive. `with opened(…) as c, c:` enregistre à la fin, ou rien en cas d'erreur."""
    c = sqlite3.connect(path, timeout=5)
    try:
        c.row_factory = sqlite3.Row
        c.executescript(schema)
        yield c
    finally:
        c.close()
