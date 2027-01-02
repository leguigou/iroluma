"""Journal des visites, adresses comprises : un fichier par jour, effacé au bout de KEEP_DAYS jours.

La durée est promise dans site/confidentialite/ : changer l'une, c'est changer l'autre. La sortie du service, que
Docker garde sans limite de temps, n'a donc pas les adresses.
"""
import os
import re
import threading
from datetime import date, timedelta

KEEP_DAYS = 30
NAME = re.compile(r"(\d{4}-\d{2}-\d{2})\.log")


class Journal:
    def __init__(self, folder):
        self.folder, self.day, self.lock = folder, None, threading.Lock()

    def write(self, line, today=None):
        """Un disque plein ou un dossier refusé ne doit pas empêcher de répondre au visiteur."""
        today = today or date.today()
        try:
            with self.lock:
                if self.day != today:
                    os.makedirs(self.folder, mode=0o700, exist_ok=True)
                    self.clean_up(today)
                    self.day = today
                with open(os.path.join(self.folder, f"{today}.log"), "a", encoding="utf-8", errors="replace") as f:
                    f.write(line + "\n")
        except OSError as e:
            print(f"journal non ecrit : {type(e).__name__}", flush=True)

    def clean_up(self, today):
        """Le premier passage de chaque jour suffit : la sonde de santé du service en fait un toutes les 30 secondes."""
        oldest = str(today - timedelta(days=KEEP_DAYS - 1))
        for name in os.listdir(self.folder):
            found = NAME.fullmatch(name)
            if found and found[1] < oldest:
                os.unlink(os.path.join(self.folder, name))
