#!/usr/bin/env python3
"""Iroluma — landing page + dépôt d'APK.

Un seul service (une image, un conteneur) qui sert deux choses :

1. La page publique
     GET  /              → site/index.html (statique, depuis l'image)
     GET  /<fichier>     → autres fichiers de site/ (icône, captures, css…)

2. Le dépôt d'APK
     GET  /apk/          → index HTML, du plus récent au plus ancien
     GET  /apk/index.json→ la même liste en JSON
     GET  /apk/<fichier> → téléchargement
     GET  /apk/latest.json → dernière version (PUBLIC, pour l'auto-update)
     GET  /apk/latest.apk  → dernier APK (PUBLIC)
     POST /apk/upload    → dépôt (corps = fichier brut), en-tête X-Admin-Token

3. Premium ouvert à distance, pour une durée
     GET  /apk/trial.json → toutes les pellicules, pour un téléphone en mode essai (en-tête X-Iroluma-Trial)
     GET  /adminluma/    → page protégée : créer un QR Code à usage unique
     POST /apk/redeem    → l'application échange le contenu du QR Code (PUBLIC)

4. Le parrainage (règles et données : referral.py)
     GET  /adminluma/parrains/  → page protégée : paliers, ouverture, blocage d'un parrain
     GET  /apk/referral/rules   → paliers en vigueur (PUBLIC)
     POST /apk/referral/open|find|move|join|valid → l'application ; state → la page /p/ du parrain (PUBLIC)

Le dépôt est protégé par un code saisi une fois (cookie signé HMAC, 30 jours).
Sans APK_CODE configuré, le dépôt répond 503 « non configuré » (fail-closed),
sauf si APK_PUBLIC=1 : le dépôt est alors ouvert à tous, sans code.

Seuls les APK_KEEP derniers APK sont conservés (0 = tout garder) ; le fichier
servi par latest.apk n'est jamais supprimé.

Où chercher :
     app.py             → assemble les routes et démarre (ce fichier)
     config.py          → variables d'environnement, chemins, limites
     store.py           → bases ouvertes, verrou ; unlocks.py, referral.py, films.py : données et règles, sans HTTP
     base.py            → réponses, journal, lecture des envois
     routes_*.py        → une partie du service chacun : ses pages et ses adresses
     depot.py, qr.py, formats.py → outils

Pour ajouter une partie : un routes_nom.py avec get_nom/post_nom, puis son nom dans Handler, GETS et POSTS.

Aucune dépendance à installer : la bibliothèque standard et qrcodegen.py (Project
Nayuki, licence MIT), copié tel quel.
"""
import os
import sqlite3
import sys
from http.server import ThreadingHTTPServer

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import config  # noqa: E402
import store  # noqa: E402
from base import Base  # noqa: E402
from depot import prune_apks  # noqa: E402
from film_doc import Wrong  # noqa: E402
from routes_admin import AdminRoutes  # noqa: E402
from routes_beta import BetaRoutes  # noqa: E402
from routes_depot import DepotRoutes  # noqa: E402
from routes_films import FilmRoutes  # noqa: E402
from routes_referral import ReferralRoutes  # noqa: E402
from routes_site import SiteRoutes  # noqa: E402


class Handler(AdminRoutes, FilmRoutes, ReferralRoutes, BetaRoutes, DepotRoutes, SiteRoutes, Base):
    """Une demande passe de partie en partie jusqu'à celle qui la reconnaît."""
    # Le dépôt en dernier : il prend tout ce qui reste sous /apk/.
    GETS = ("get_admin", "get_films", "get_referral", "get_beta", "get_depot")
    POSTS = ("post_admin", "post_films", "post_referral", "post_beta", "post_depot")

    def do_GET(self):
        raw_path, _, query = self.path.partition("?")
        path = raw_path.rstrip("/")
        if path == "/health":
            self.reply(200, {"status": "ok"})
        elif not any(getattr(self, name)(raw_path, path, query) for name in self.GETS):
            self.serve_site(raw_path)

    def do_HEAD(self):
        raw_path = self.path.partition("?")[0]
        path = raw_path.rstrip("/")
        if path == "/health":
            self.empty(200, "application/json; charset=utf-8")
        elif not self.head_depot(path):
            self.head_site(raw_path)

    def do_POST(self):
        path = self.path.split("?")[0].rstrip("/")
        if not any(getattr(self, name)(path) for name in self.POSTS):
            self.reply(404, {"error": "route inconnue"})


def preflight():
    """État des variables critiques au démarrage (jamais de valeur affichée)."""
    checks = [
        ("ADMIN_TOKEN", config.ADMIN_TOKEN, "depot d'APK desactive, uploads refuses"),
    ]
    for name, value, impact in checks:
        mark = "OK     " if value else "MANQUE "
        print(f"  {mark} {name:<14} {'' if value else '-> ' + impact}", flush=True)
    if config.APK_PUBLIC:
        print("  OK      acces          public (APK_PUBLIC), aucun code demande", flush=True)
    else:
        mark = "OK     " if config.APK_CODE else "MANQUE "
        impact = "" if config.APK_CODE else "-> depot d'APK ferme, aucun code ne peut ouvrir"
        print(f"  {mark} APK_CODE       {impact}", flush=True)
    print(f"  administration (signature)={'ouverte par mot de passe' if config.UNLOCK_CODE else 'fermée'}", flush=True)
    print(f"  rétention={config.APK_KEEP or 'illimitée'}", flush=True)
    print(f"  site={config.SITE_DIR} index={'oui' if os.path.isfile(os.path.join(config.SITE_DIR, 'index.html')) else 'NON'}",
          flush=True)


if __name__ == "__main__":
    print(f"{config.APP_NAME} sur :{config.PORT} | base={config.BASE_URL or '(déduite des requêtes)'} | data={config.DATA_DIR}", flush=True)
    preflight()
    os.makedirs(config.APK_DIR, exist_ok=True)
    try:
        store.UNLOCKS.until_of("")
    except (OSError, ValueError, sqlite3.Error):
        # Le reste du site doit rester ouvert ; les codes répondront « indisponible » et l'administration le dira.
        print("  ERREUR  codes Premium illisibles : unlocks.db ou unlocks.json", flush=True)
    prune_apks()
    try:
        store.FILMS.start()
    except (Wrong, OSError, sqlite3.Error, ValueError) as e:
        print(f"  ERREUR  cadre a activer au demarrage : {e}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", config.PORT), Handler).serve_forever()
