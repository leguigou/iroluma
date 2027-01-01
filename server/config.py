"""Réglages du service : variables d'environnement, chemins, limites. Aucun secret écrit ici.

Les autres fichiers lisent `config.NOM` au moment d'agir : un essai peut ainsi en changer un.
"""
import os
import re

from unlocks import LIFETIME

APP_NAME = os.environ.get("APP_NAME", "Iroluma")
DATA_DIR = os.environ.get("DATA_DIR", "/data")
PORT = int(os.environ.get("PORT", "8080"))
SITE_DIR = os.environ.get("SITE_DIR", "/site")
# Adresse publique : à définir dans l'environnement ; à défaut, déduite de la
# requête reçue (en-têtes du reverse proxy). Aucun domaine réel dans le code.
BASE_URL = os.environ.get("BASE_URL", "").rstrip("/")
ADMIN_TOKEN = os.environ.get("ADMIN_TOKEN", "")
APK_CODE = os.environ.get("APK_CODE", "")
# Dépôt ouvert à tous (pas de code à saisir). À activer explicitement : sans ça,
# l'absence d'APK_CODE laisse le dépôt fermé (fail-closed).
APK_PUBLIC = os.environ.get("APK_PUBLIC", "").strip().lower() in ("1", "true", "yes", "oui")
# Nombre d'APK conservés (0 = pas de limite). Le dernier servi reste toujours.
APK_KEEP = int(os.environ.get("APK_KEEP", "0") or 0)
APK_DIR = os.path.join(DATA_DIR, "apk")
APK_INDEX = os.path.join(DATA_DIR, "apk.json")
APK_BASE_URL = os.environ.get("APK_BASE_URL", "").rstrip("/")
COOKIE_NAME = re.sub(r"[^a-z0-9]", "", os.environ.get("APK_COOKIE", "iroluma").lower()) or "apk"
COOKIE_DAYS = 30
# Verrou anti-force brute : sans lui un code court se devine en quelques
# milliers d'essais. Fenêtre glissante par adresse IP réelle.
LOGIN_MAX_TRIES = 10
LOGIN_WINDOW_S = 900
# Page d'administration : mot de passe dédié, sinon celui du dépôt. Sans aucun
# des deux, la page reste fermée (fail-closed).
UNLOCK_CODE = os.environ.get("UNLOCK_CODE", "") or ADMIN_TOKEN
UNLOCKS_FILE = os.path.join(DATA_DIR, "unlocks.json")
ADMIN_PATH = "/adminluma"
ADMIN_COOKIE = "iroluma_admin"
ADMIN_HOURS = 12
MAX_FORM_BYTES = 4096
# Durées proposées, en mois, comptées à partir du moment où le code est filmé.
UNLOCK_MONTHS = (1, 3, 6, 9, 12, LIFETIME)
REFERRAL_PATH = f"{ADMIN_PATH}/parrains"
FILMS_PATH = f"{ADMIN_PATH}/pellicules"
BETA_PATH = f"{ADMIN_PATH}/beta"
MAX_APK_BYTES = 200 * 1024 * 1024
