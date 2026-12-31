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

Aucune dépendance à installer : la bibliothèque standard et qrcodegen.py (Project
Nayuki, licence MIT), copié tel quel.
"""
import hashlib
import hmac
import html
import json
import mimetypes
import os
import re
import secrets
import shutil
import sqlite3
import sys
import threading
import time
import zlib
from base64 import b64encode
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlencode

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from qrcodegen import QrCode  # noqa: E402
from referral import DAY, MAX_GUESTS, MAX_GUEST_DAYS, MAX_MONTHS, Referrals  # noqa: E402
from films import DISPLAYS, FRAMES, LANGUAGES, LOOK, MAX_CELLS, MAX_DOC, MAX_IMAGE, SHAPES, SOUNDS, Films, Wrong  # noqa: E402
from unlocks import FOREVER, LIFETIME, Unlocks  # noqa: E402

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
LOGIN_TRIES = {}

# Page d'administration : mot de passe dédié, sinon celui du dépôt. Sans aucun
# des deux, la page reste fermée (fail-closed).
UNLOCK_CODE = os.environ.get("UNLOCK_CODE", "") or ADMIN_TOKEN
UNLOCKS_FILE = os.path.join(DATA_DIR, "unlocks.json")
ADMIN_PATH = "/adminluma"
ADMIN_COOKIE = "iroluma_admin"
ADMIN_HOURS = 12
ADMIN_TRIES = {}
MAX_FORM_BYTES = 4096
# Durées proposées, en mois, comptées à partir du moment où le code est filmé.
UNLOCK_MONTHS = (1, 3, 6, 9, 12, LIFETIME)
TOKEN = re.compile(r"[A-Za-z0-9_-]{27}")
DEVICE = re.compile(r"[0-9a-f]{32}")
INVITE = re.compile(r"[A-Za-z0-9_-]{12}")
REFERRAL_PATH = f"{ADMIN_PATH}/parrains"
FILMS_PATH = f"{ADMIN_PATH}/pellicules"
# Freins à la triche, par adresse et en mémoire seulement : aucune adresse n'est écrite.
GUESTS_PER_DAY = 5
OPENS_PER_DAY = 20
REFERRAL_TRIES = {}
MAX_APK_BYTES = 200 * 1024 * 1024
# Extensions servies depuis site/ (tout le reste est 404 : pas de .py, .env…).
SITE_TYPES = {
    ".html": "text/html; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".js": "text/javascript; charset=utf-8",
    ".json": "application/json; charset=utf-8",
    ".txt": "text/plain; charset=utf-8",
    ".xml": "application/xml; charset=utf-8",
    ".svg": "image/svg+xml",
    ".png": "image/png",
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".webp": "image/webp",
    ".gif": "image/gif",
    ".ico": "image/x-icon",
    ".woff2": "font/woff2",
    ".woff": "font/woff",
    ".ttf": "font/ttf",
    ".otf": "font/otf",
    ".webmanifest": "application/manifest+json",
}

LOCK = threading.Lock()


def request_origin(handler):
    """« https://hôte » de la requête, tel que vu par le reverse proxy."""
    proto = (handler.headers.get("X-Forwarded-Proto") or "https").split(",")[0].strip() or "https"
    host = (handler.headers.get("X-Forwarded-Host") or handler.headers.get("Host") or "").split(",")[0].strip()
    return f"{proto}://{host}" if host else ""


def apk_base(handler):
    return APK_BASE_URL or BASE_URL or request_origin(handler)


def now():
    return datetime.now(timezone.utc).replace(microsecond=0)


def iso(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def save_json(path, data):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    os.replace(tmp, path)


# ---------------------------------------------------------------- dépôt d'APK

def load_apks():
    try:
        with open(APK_INDEX, encoding="utf-8") as f:
            meta = json.load(f)
    except (OSError, ValueError):
        meta = {}
    # Le disque fait foi : un fichier déposé à la main apparaît aussi.
    if os.path.isdir(APK_DIR):
        for name in os.listdir(APK_DIR):
            full = os.path.join(APK_DIR, name)
            if not os.path.isfile(full) or name.startswith(".") or name in meta:
                continue
            st = os.stat(full)
            meta[name] = {
                "file": name,
                "project": APP_NAME,
                "version": "",
                "size": st.st_size,
                "uploadedAt": iso(datetime.fromtimestamp(st.st_mtime, timezone.utc)),
                "sha256": "",
                "note": "",
            }
    items = [v for v in meta.values() if os.path.isfile(os.path.join(APK_DIR, v.get("file", "")))]
    items.sort(key=lambda x: (x.get("uploadedAt", ""), x.get("file", "")), reverse=True)
    return items


# ------------------------------------------------- Premium par QR Code

def digest_of(text):
    return hashlib.sha256(text.encode()).hexdigest()


def add_months(moment, months):
    """Même jour, N mois plus tard ; le 31 devient le dernier jour du mois."""
    total = moment.month - 1 + months
    year, month = moment.year + total // 12, total % 12 + 1
    following = datetime(year + month // 12, month % 12 + 1, 1, tzinfo=timezone.utc)
    last = (following - timedelta(days=1)).day
    return moment.replace(year=year, month=month, day=min(moment.day, last))


def create_unlock(months, name):
    """Nouveau secret de 160 bits, rendu une seule fois : seule son empreinte est gardée."""
    token = secrets.token_urlsafe(20)
    with LOCK:
        UNLOCKS.create(digest_of(token), months, name[:40], iso(now()))
    return token


def add_months_ts(start, months):
    return int(add_months(datetime.fromtimestamp(start, timezone.utc), months).timestamp())


# L'ancien fichier est repris dans la base au démarrage, puis supprimé.
UNLOCKS = Unlocks(os.path.join(DATA_DIR, "unlocks.db"), UNLOCKS_FILE)
FILMS = Films(os.path.join(DATA_DIR, "films.db"), os.path.join(DATA_DIR, "films"), os.path.join(SITE_DIR, "assets", "modeles"))
REFERRALS = Referrals(os.path.join(DATA_DIR, "referral.db"), add_months_ts, lambda: int(time.time()))


def duration(months):
    return "à vie" if months == LIFETIME else "1 an" if months == 12 else f"{months} mois"


def unlocked_until(install):
    """Fin du Premium ouvert par QR Code pour cette installation, 0 sinon."""
    return UNLOCKS.until_of(digest_of(install)) if install else 0


def too_many(key, limit):
    """Compte une demande et dit si elle dépasse [limit] sur 24 h. Sous LOCK."""
    moment = time.time()
    if len(REFERRAL_TRIES) > 20000:
        for old in [k for k, v in REFERRAL_TRIES.items() if moment - v[1] > DAY]:
            del REFERRAL_TRIES[old]
    record = REFERRAL_TRIES.get(key)
    if not record or moment - record[1] > DAY:
        record = REFERRAL_TRIES[key] = [0, moment]
    record[0] += 1
    return record[0] > limit


def redeem(token, device, phone=None):
    """(statut HTTP, réponse). Un même téléphone peut redemander sa réponse : si le
    réseau a coupé juste après la validation, son code n'est pas perdu."""
    with LOCK:
        begin = int(now().timestamp())
        # Le temps gagné par parrainage compte aussi, pour les téléphones qui y participent.
        if phone:
            begin = max(begin, REFERRALS.until_of(phone))
        return UNLOCKS.redeem(digest_of(token), digest_of(device), begin, add_months_ts, iso(now()))


def qr_png(text, scale=12, border=4):
    """QR Code en PNG noir et blanc, avec sa marge réglementaire."""
    qr = QrCode.encode_text(text, QrCode.Ecc.MEDIUM)
    side = (qr.get_size() + 2 * border) * scale
    rows = bytearray()
    for y in range(-border, qr.get_size() + border):
        line = "".join(("0" if qr.get_module(x, y) else "1") * scale for x in range(-border, qr.get_size() + border))
        line += "0" * (-side % 8)
        rows += (b"\0" + int(line, 2).to_bytes(len(line) // 8, "big")) * scale

    def chunk(kind, data):
        return len(data).to_bytes(4, "big") + kind + data + zlib.crc32(kind + data).to_bytes(4, "big")
    header = side.to_bytes(4, "big") * 2 + bytes((1, 0, 0, 0, 0))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")


def human(size):
    value = float(size)
    for unit in ("o", "Ko", "Mo"):
        if value < 1024:
            text = f"{value:.0f} {unit}" if unit == "o" else f"{value:.1f} {unit}"
            return text.replace(".", ",")
        value /= 1024.0
    return f"{value:.1f} Go".replace(".", ",")


MONTHS = ["janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc."]

STYLE = """
*{box-sizing:border-box}
body{margin:0;min-height:100vh;padding:20px;display:flex;align-items:center;justify-content:center;
     background:radial-gradient(1200px 600px at 50% -10%,#182034 0%,#0b0d12 55%);color:#e8ebf2;
     font:15px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif}
.card{width:100%;max-width:560px;background:rgba(20,24,33,.92);border:1px solid #222836;
      border-radius:24px;padding:28px 24px;box-shadow:0 24px 70px rgba(0,0,0,.5)}
.brand{display:inline-flex;align-items:center;gap:8px;font-size:11px;letter-spacing:.1em;
       text-transform:uppercase;color:#8b93a6;margin-bottom:14px}
.dot{width:8px;height:8px;border-radius:50%;background:linear-gradient(135deg,#6d8bff,#9d6bff)}
h1{margin:0 0 6px;font-size:22px;letter-spacing:-.01em}
.sub{margin:0 0 22px;color:#8b93a6;font-size:14px}
input{width:100%;padding:15px 18px;border-radius:16px;border:1px solid #2a3143;background:#0e1219;
      color:#fff;font-size:16px;outline:none;transition:border-color .15s,box-shadow .15s}
input:focus{border-color:#5b7cff;box-shadow:0 0 0 3px rgba(91,124,255,.16)}
.pill{display:inline-flex;align-items:center;justify-content:center;gap:8px;border:0;cursor:pointer;
      border-radius:999px;padding:14px 24px;font-size:15px;font-weight:600;color:#fff;text-decoration:none;
      background:linear-gradient(135deg,#5b7cff,#8a5cff);transition:transform .12s,filter .12s;
      font-family:inherit;white-space:nowrap}
.pill:hover{filter:brightness(1.09)} .pill:active{transform:scale(.98)}
.pill.full{width:100%;margin-top:12px}
.list{margin:0;padding:0;list-style:none}
.item{display:flex;align-items:center;gap:16px;padding:18px 0;border-top:1px solid #1f2532}
.item:first-child{border-top:0;padding-top:4px}
.ver{font-size:21px;font-weight:700;letter-spacing:-.02em;line-height:1.2}
.ver span{font-size:12px;font-weight:500;color:#7c8598;margin-left:8px;letter-spacing:0}
.file{font-size:13px;color:#9aa3b5;word-break:break-all;margin-top:3px}
.meta{font-size:12px;color:#6f7889;margin-top:3px}
.note{font-size:12px;color:#5f6779;margin-top:7px;font-style:italic}
.err{margin:14px 0 0;color:#ff7b8a;font-size:13px;min-height:18px}
.foot{margin-top:22px;padding-top:16px;border-top:1px solid #1f2532;display:flex;justify-content:space-between;
      font-size:12px;color:#5f6779}
.foot a{color:#6f7889;text-decoration:none} .foot a:hover{color:#9aa3b5}
.empty{text-align:center;color:#7c8598;padding:26px 0}
@media(max-width:520px){
  .card{padding:22px 18px;border-radius:20px}
  .item{flex-direction:column;align-items:stretch;gap:12px}
  .dl .pill{width:100%}
}
"""


def page(body, title=None):
    title = title or f"Dépôt d'APK — {APP_NAME}"
    return f"""<!doctype html>
<html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="theme-color" content="#0b0d12">
<meta name="robots" content="noindex">
<title>{html.escape(title)}</title>
<style>{STYLE}</style></head>
<body><div class="card">{body}</div></body></html>"""


def brand():
    return f'<div class="brand"><span class="dot"></span>{html.escape(APP_NAME)}</div>'


def fr_when(iso_str):
    try:
        moment = datetime.strptime(iso_str, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
        local = moment.astimezone()
        return f"{local.day} {MONTHS[local.month - 1]} {local.year} à {local:%H:%M}"
    except (TypeError, ValueError):
        return iso_str or ""


def split_version(raw):
    match = re.match(r"\s*([\w.\-+]+)\s*\((\d+)\)", raw or "")
    if match:
        return match.group(1), match.group(2)
    return (raw or "").strip(), ""


def latest_apk():
    """Dernier APK publié : le plus grand versionCode, à égalité le plus récent."""
    best = None
    for item in load_apks():  # déjà trié du plus récent au plus ancien
        name, code = split_version(item.get("version", ""))
        if not code.isdigit():
            continue
        if best is None or int(code) > best[0]:
            best = (int(code), name, item)
    return best


def prune_apks():
    """Ne garde que les APK_KEEP plus récents ; jamais celui de latest.apk."""
    if APK_KEEP <= 0 or not os.path.isdir(APK_DIR):
        return
    items = load_apks()
    if len(items) <= APK_KEEP:
        return
    best = latest_apk()
    protected = best[2].get("file") if best else None
    removed = []
    for it in items[APK_KEEP:]:
        name = it.get("file", "")
        if not name or name == protected:
            continue
        try:
            os.unlink(os.path.join(APK_DIR, name))
            removed.append(name)
        except OSError:
            pass
    if not removed:
        return
    with LOCK:
        try:
            with open(APK_INDEX, encoding="utf-8") as f:
                meta = json.load(f)
        except (OSError, ValueError):
            meta = {}
        for name in removed:
            meta.pop(name, None)
        save_json(APK_INDEX, meta)
    print(f"{len(removed)} ancien(s) APK supprime(s), {APK_KEEP} conserve(s)", flush=True)


def render_login(error=""):
    return page(f"""{brand()}
<h1>Dépôt d'APK</h1>
<p class="sub">Entre le code d'accès pour voir les versions disponibles.</p>
<form method="post" action="/apk/login">
  <input name="code" type="password" inputmode="text" placeholder="Code d'accès"
         autofocus autocomplete="current-password" autocapitalize="off" spellcheck="false">
  <button class="pill full" type="submit">Entrer</button>
</form>
<p class="err">{html.escape(error)}</p>
<div class="foot"><a href="/">← {html.escape(APP_NAME)}</a><span></span></div>""")


def render_index(items):
    rows = []
    for it in items:
        name = it.get("file", "")
        version, build = split_version(it.get("version"))
        ver_html = f"v{html.escape(version)}" if version else "version inconnue"
        if build:
            ver_html += f"<span>· build {html.escape(build)}</span>"
        note = it.get("note") or ""
        note_html = f'<div class="note">{html.escape(note)}</div>' if note else ""
        rows.append(f"""<li class="item">
      <div style="flex:1;min-width:0">
        <div class="ver">{ver_html}</div>
        <div class="file">{html.escape(name)}</div>
        <div class="meta">{human(it.get("size", 0))} · {html.escape(fr_when(it.get("uploadedAt", "")))}</div>
        {note_html}
      </div>
      <div class="dl"><a class="pill" href="/apk/{html.escape(name)}">Télécharger</a></div>
    </li>""")
    body = rows and f'<ul class="list">{"".join(rows)}</ul>' or '<p class="empty">Aucun APK pour le moment.</p>'
    count = f"{len(items)} version" + ("s" if len(items) > 1 else "")
    exit_link = "" if APK_PUBLIC else '<a href="/apk/logout">Se déconnecter</a>'
    return page(f"""{brand()}
<h1>Dépôt d'APK</h1>
<p class="sub">{count} — la plus récente en premier</p>
{body}
<div class="foot"><a href="/">← {html.escape(APP_NAME)}</a>{exit_link}</div>""")


ADMIN_STYLE = """
@font-face{font-family:Barlow;src:url(/assets/barlow.ttf);font-weight:100 900}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;padding:28px 16px;display:flex;align-items:center;justify-content:center;color:#f3e9d8;
     font:500 17px/1.5 Barlow,system-ui,sans-serif;background:linear-gradient(rgba(38,16,6,.1),rgba(20,8,3,.45)),#a64a14 url(/assets/boitier/leather.webp) 0 0/420px;background-blend-mode:normal,hard-light}
main{width:100%;max-width:560px;border-radius:20px;overflow:hidden;border:1px solid #17100b;box-shadow:0 0 0 1px rgba(255,255,255,.16),0 26px 60px rgba(0,0,0,.6)}
.plate{position:relative;color:#201c18;background:linear-gradient(rgba(255,255,255,.3),rgba(0,0,0,.12)),#cfcdca url(/assets/boitier/metal_brushed.webp) 0 0/600px;background-blend-mode:normal,hard-light;box-shadow:inset 0 1px 0 #fff,inset 0 -1px 0 rgba(0,0,0,.45)}
header{display:flex;align-items:center;justify-content:space-between;padding:14px 18px}
header img{height:46px;border-radius:8px;box-shadow:inset 0 1px 3px #000,0 1px 0 rgba(255,255,255,.7)}
.screw{width:18px;height:18px;border-radius:50%;background:linear-gradient(35deg,transparent 44%,#2c2825 44% 56%,transparent 56%),radial-gradient(circle at 35% 30%,#f7f5f1,#8d8a85);box-shadow:0 1px 1px #fff,inset 0 0 0 1px rgba(0,0,0,.4)}
.inside{padding:26px 24px 22px;background:#1c140f;box-shadow:inset 0 6px 14px rgba(0,0,0,.6)}
h1{margin:0 0 4px;font-size:27px;font-weight:600;line-height:1.2}
.sub{margin:0 0 20px;color:#cbb9a0}
.text{width:100%;min-height:52px;padding:12px 16px;border-radius:9px;border:1px solid #5b4636;background:#0e0a07;color:#fff6e6;font:inherit;box-shadow:inset 0 2px 6px #000}
.text::placeholder{color:#a08d77}
.text:focus,.key:focus-visible,a:focus-visible,.month input:focus-visible+span{outline:3px solid #f2992e;outline-offset:2px}
.key{display:flex;align-items:center;justify-content:center;min-height:52px;padding:10px 22px;border-radius:10px;border:1px solid #17100b;cursor:pointer;font:600 17px Barlow,system-ui,sans-serif;text-decoration:none;white-space:nowrap}
.key:active,.month input:checked+span{transform:translateY(1px)}
.red{width:100%;margin-top:14px;color:#fff;background:linear-gradient(#d3261c,#a50f0a);box-shadow:inset 0 1px 0 rgba(255,255,255,.45),0 3px 0 #5c0805,0 6px 12px rgba(0,0,0,.5)}
.red:hover{background:linear-gradient(#e0342a,#b3140e)}
.msg{margin:16px 0 0;min-height:1.5em;color:#ffb3a3} .msg.ok{color:#bfe0a8}
.months{display:flex;flex-wrap:wrap;gap:8px;border:0;padding:0;margin:0 0 14px} .months legend{padding:0;margin:0 0 8px;color:#cbb9a0}
.month{flex:1 1 84px;position:relative} .month input{position:absolute;inset:0;width:100%;height:100%;margin:0;opacity:0;cursor:pointer}
.month span{display:flex;align-items:center;justify-content:center;min-height:50px;border-radius:9px;border:1px solid #17100b;font-weight:600}
.month input:checked+span{color:#fff;background:linear-gradient(#a50f0a,#d3261c);box-shadow:inset 0 3px 7px rgba(0,0,0,.55)}
.print{margin:0 0 26px;padding:16px 16px 18px;border-radius:4px;background:#f6efe0;color:#2a211a;text-align:center;box-shadow:0 8px 20px rgba(0,0,0,.6)}
.print img{display:block;width:100%;max-width:320px;margin:0 auto 12px;image-rendering:pixelated} .print p{margin:0 0 6px}
h2{margin:26px 0 4px;font-size:19px;font-weight:600}
.find,.pages{display:flex;gap:10px;align-items:center;margin:0 0 12px} .find .text{flex:1;min-width:0;margin:0} .pages{justify-content:space-between;margin:14px 0 0;color:#cbb9a0;white-space:nowrap} .pages .key{padding:10px 12px;font-size:15px}
ul{list-style:none;margin:0;padding:0} li{display:flex;align-items:center;gap:14px;padding:14px 0;border-top:1px solid #45342a} li:first-child{border-top:0}
li div{flex:1;min-width:0;overflow-wrap:anywhere} li b{font-weight:600;font-size:18px} small{display:block;font-size:15px;color:#cbb9a0}
form .text{-moz-appearance:textfield} .tier{display:flex;align-items:center;gap:10px;margin:0 0 10px} .tier .text{width:92px;margin:0;text-align:center}
.check{display:flex;align-items:center;gap:12px;min-height:48px;cursor:pointer} .check input{width:24px;height:24px;accent-color:#d3261c}
table{width:100%;border-collapse:collapse;font-size:16px} th,td{padding:5px 6px;text-align:left;font-weight:500;white-space:nowrap} tr:first-child th{color:#cbb9a0;font-size:14px}
td:nth-child(2){width:100%} td i{display:block;height:14px;border-radius:0 4px 4px 0;background:#e08a2c} td:nth-child(3){text-align:right;font-variant-numeric:tabular-nums}
.foot{display:flex;flex-wrap:wrap;gap:0 18px;justify-content:space-between;padding:8px 18px} .foot a{color:#201c18;min-height:44px;display:flex;align-items:center;font-weight:600}
"""


def admin_page(body, out="", style="", head=""):
    return f"""<!DOCTYPE html>
<html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex,nofollow"><title>Administration — {html.escape(APP_NAME)}</title><style>{ADMIN_STYLE}{style}</style>{head}</head>
<body><main><header class="plate"><span class="screw"></span><img src="/assets/logo.svg" alt="{html.escape(APP_NAME)}"><span class="screw"></span></header>
<div class="inside">{body}</div>
<div class="plate foot"><a href="/">Retour au site</a>{out}</div></main></body></html>"""


def render_admin_login(error=""):
    return admin_page(f"""<h1>Administration</h1>
<p class="sub">Entrez le mot de passe pour créer des QR Codes.</p>
<form method="post" action="{ADMIN_PATH}/login">
  <input class="text" name="code" type="password" placeholder="Mot de passe" aria-label="Mot de passe" autofocus autocomplete="current-password">
  <button class="key red" type="submit">Entrer</button>
</form>
<p class="msg" role="alert">{html.escape(error)}</p>""")


def render_admin(message="", error="", fresh=None, search="", page=1):
    with LOCK:
        found = UNLOCKS.page(int(time.time()), search, page)
    rows = []
    for it in found["rows"]:
        until = it["until"]
        if until:
            end = fr_when(iso(datetime.fromtimestamp(until, timezone.utc)))
            state = "Utilisé, actif à vie" if until >= FOREVER else ("Terminé le " if until <= time.time() else "Utilisé, actif jusqu'au ") + end
        else:
            state = f"Pas encore utilisé, créé le {fr_when(it['at'])}"
        cancel = "" if until else f"""<form method="post" action="{ADMIN_PATH}/cancel"><input type="hidden" name="id" value="{html.escape(it["id"])}">
<button class="key plate" type="submit">Annuler</button></form>"""
        rows.append(f"""<li><div><b>{duration(it["months"]).capitalize()}</b> · {html.escape(it["name"] or "sans nom")}<small>{html.escape(state)}</small></div>{cancel}</li>""")
    body = f'<ul>{"".join(rows)}</ul>' if rows else f'<p class="sub">{"Aucun QR Code ne porte ce pense-bête." if search else "Aucun QR Code pour le moment."}</p>'

    def link(number, text):
        return f'<a class="key plate" href="{ADMIN_PATH}/?{html.escape(urlencode({"q": search, "page": number}))}">{text}</a>' if 1 <= number <= found["pages"] else "<span></span>"
    if found["pages"] > 1:
        body += f"""<nav class="pages" aria-label="Pages">{link(found["page"] - 1, "Plus récents")}<span>{found["page"]} / {found["pages"]}</span>{link(found["page"] + 1, "Plus anciens")}</nav>"""
    # La recherche n'apparaît que lorsqu'elle sert.
    if search or found["pages"] > 1:
        body = f"""<form class="find" method="get" action="{ADMIN_PATH}/"><input class="text" type="search" name="q" value="{html.escape(search)}" placeholder="Pense-bête" aria-label="Chercher un pense-bête" maxlength="40"><button class="key plate" type="submit">Chercher</button></form>""" + body
    if found["waiting"] or found["active"] or found["ended"]:
        body = f"""<p class="sub">{found["waiting"]} en attente · {found["active"]} en cours · {found["ended"]} terminés</p>""" + body
    code = ""
    if fresh:
        token, months = fresh
        image = "data:image/png;base64," + b64encode(qr_png(f"{BASE_URL or 'https://iroluma.deloffre.fr'}/u/#{token}")).decode()
        code = f"""<div class="print"><img src="{image}" alt="QR Code valable {duration(months)}, à usage unique">
<p>{"Premium à vie" if months == LIFETIME else duration(months) + " à partir du moment où il est filmé"}, sur un seul téléphone.</p>
<p><strong>Il ne sera plus affiché : enregistrez l'image maintenant.</strong></p>
<a class="key red" href="{image}" download="iroluma-{"a-vie" if months == LIFETIME else f"{months}-mois"}.png">Enregistrer l'image</a></div>"""
    options = "".join(f'<label class="month"><input type="radio" name="months" value="{m}"{" checked" if m == 1 else ""} required><span class="plate">{duration(m).capitalize()}</span></label>' for m in UNLOCK_MONTHS)
    return admin_page(f"""<h1>Offrir Premium</h1>
<p class="sub">Créez un QR Code à usage unique, puis visez-le avec IROLUMA : tout Premium s'ouvre pour la durée choisie.</p>
{code}<form method="post" action="{ADMIN_PATH}/create">
  <fieldset class="months"><legend>Durée</legend>{options}</fieldset>
  <input class="text" name="name" placeholder="Pense-bête (facultatif)" aria-label="Pense-bête" maxlength="40" autocomplete="off">
  <button class="key red" type="submit">Créer le QR Code</button>
</form>
<p class="msg{'' if error else ' ok'}" role="alert">{html.escape(error or message)}</p>
<h2>QR Codes créés</h2>
{body}""", f'<a href="{FILMS_PATH}/">Pellicules</a><a href="{REFERRAL_PATH}/">Parrainage</a><a href="{ADMIN_PATH}/logout">Se déconnecter</a>')


FILM_STATES = {"draft": "Brouillon", "on": "Active", "off": "Suspendue"}


def film_day(text):
    y, m, d = map(int, text.split("-"))
    return f"{d} {MONTHS[m - 1]} {y}"


def shipped_films():
    """Pellicules livrées avec l'application, copiées par tools/gen_site_films.py."""
    with open(os.path.join(SITE_DIR, "assets", "pellicules.json"), encoding="utf-8") as f:
        return json.load(f)


def film_picture(cartridge, where):
    """Vignette : la cartouche peinte si elle existe, sinon ses couleurs."""
    art = cartridge["art"].get("en")
    if art and not cartridge["label"]:
        return f'<img class="film" src="{where}/{art}" alt="">'
    return f'<span class="film chip" style="background:{cartridge["base"]};color:{cartridge["ink"]}">{"".join(f"<i style=background:{s}></i>" for s in cartridge["stripes"])}</span>'


def render_films(message="", error=""):
    with LOCK:
        films, settings, trial = FILMS.every(), FILMS.settings(), FILMS.trial_code()
    image = "data:image/png;base64," + b64encode(qr_png(f"{BASE_URL or 'https://iroluma.deloffre.fr'}/t/#{trial}")).decode()
    today = datetime.now().date().isoformat()

    def button(action, key, label, extra="", style="plate"):
        return f'<form method="post" action="{FILMS_PATH}/{action}"><input type="hidden" name="id" value="{html.escape(key)}">{extra}<button class="key {style}" type="submit">{label}</button></form>'

    def row(it):
        doc, key = it["doc"], it["id"]
        on = it["state"] == "on"
        turn = button("state", key, "Suspendre" if on else "Activer", f'<input type="hidden" name="state" value="{"off" if on else "on"}">')
        cards = ", ".join(SHAPES[c["shape"]] for c in doc["cards"])
        return f"""<li class="season">{film_picture(doc["cartridge"], "/apk/films")}<div><b>{html.escape(doc["names"].get("fr") or doc["names"]["en"])}</b>
<small>Du {film_day(doc["from"])} au {film_day(doc["until"])}</small>
<small>{FILM_STATES[it["state"]]} · {"Premium" if doc["premium"] else "gratuite"}{f" · cartes {cards}" if cards else ""}</small>
<div class="acts"><a class="key plate" href="{FILMS_PATH}/editer?id={html.escape(key)}">Modifier</a>{turn}{button("duplicate", key, "Refaire l'an prochain")}
<details><summary>Supprimer</summary>{button("delete", key, "Supprimer pour toujours", style="plate warn")}</details></div></div></li>"""
    groups = [("En ce moment", [f for f in films if f["state"] == "on" and f["first"] <= today <= f["last"]]), ("À venir", [f for f in films if f["state"] == "on" and f["first"] > today]),
              ("Brouillons et suspendues", [f for f in films if f["state"] != "on" and f["last"] >= today]), ("Terminées", [f for f in reversed(films) if f["last"] < today])]
    lists = "".join(f'<h2>{title}</h2><ul>{"".join(map(row, found))}</ul>' for title, found in groups if found) or '<p class="sub">Aucune pellicule du moment. Partez d\'un modèle, ou d\'une page blanche.</p>'
    models = "".join(f"""<form method="post" action="{FILMS_PATH}/model" class="model"><input type="hidden" name="id" value="{html.escape(m["id"])}">
<button type="submit">{film_picture(m["doc"]["cartridge"], "/assets/modeles")}<span>{html.escape(m["doc"]["names"].get("fr") or m["doc"]["names"]["en"])}</span></button></form>""" for m in FILMS.model_list())
    hidden = "".join(f"""<label class="check"><input type="checkbox" name="hide_{html.escape(p["id"])}" value="1"{" checked" if p["id"] in settings["hidden"] else ""}> {html.escape(p["name"])} {html.escape(p.get("speed", ""))}</label>"""
                     for p in shipped_films() if p["id"] not in ("original", "soleil-200"))
    return admin_page(f"""<h1>Pellicules du moment</h1>
<p class="sub">Elles apparaissent dans l'application à leur date et s'en vont toutes seules, sans mise à jour.</p>
<p class="msg{'' if error else ' ok'}" role="alert">{html.escape(error or message)}</p>
<a class="key red" href="{FILMS_PATH}/editer">Créer une pellicule</a>
<details class="trial"><summary>Tout voir sur mon téléphone</summary>
<p class="sub">Visez ce QR Code avec IROLUMA, ou touchez le bouton si cette page est ouverte sur le téléphone. Il montre alors toutes les pellicules, brouillons et modèles compris, sans tenir compte des dates, la dernière modifiée en premier. Les autres téléphones ne changent pas.</p>
<div class="print"><img src="{image}" alt="QR Code du mode essai"><p>À garder pour vous : il montre vos brouillons à qui le filme.</p></div>
<a class="key red open" href="/t/#{trial}">Ouvrir sur ce téléphone</a>
<p class="sub">Pour en sortir : Paramètres de l'application, « Mode essai ».</p>
{button("trial", "", "Changer ce QR Code")}</details>
{lists}
{f'<h2>Partir d&rsquo;un modèle</h2><div class="models">{models}</div>' if models else ""}
<h2>Réglages</h2>
<form method="post" action="{FILMS_PATH}/settings">
<div class="tier"><span>Envoyer aux téléphones</span><input class="text" type="number" name="lead" min="0" max="60" value="{settings["lead"]}" aria-label="Jours d'avance"><span>jours à l'avance</span></div>
<p class="sub">Ainsi, un téléphone sans réseau le jour dit montre quand même la pellicule. Une personne curieuse peut aussi la découvrir dans la liste publique dès ce moment.</p>
<details class="hide"><summary>Masquer des pellicules livrées avec l'application</summary><p class="sub">Elles disparaissent du choix au prochain démarrage de chaque téléphone connecté. Les photos déjà prises ne changent pas. Original et Soleil restent toujours.</p>{hidden}</details>
<button class="key red" type="submit">Enregistrer les réglages</button></form>""", f'<a href="{ADMIN_PATH}/">QR Codes</a><a href="{REFERRAL_PATH}/">Parrainage</a>', FILM_STYLE)


FILM_STYLE = """
.season{align-items:flex-start} .season small{margin-top:2px} .film{width:74px;height:112px;object-fit:contain;flex:none} .chip{display:flex;flex-direction:column;justify-content:flex-end;gap:5px;padding-bottom:16px;border-radius:8px;border-block:10px solid #111;box-shadow:inset 0 0 0 1px rgba(0,0,0,.4)} .chip i{height:6px}
.acts{display:flex;flex-wrap:wrap;gap:8px;margin-top:10px} .acts .key{min-height:46px;padding:8px 14px;font-size:16px} details summary{cursor:pointer;min-height:46px;display:flex;align-items:center;padding:0 8px;color:#f0c79a} .warn{color:#8d0f0a}
.models{display:grid;grid-template-columns:repeat(auto-fill,minmax(104px,1fr));gap:10px} .model button{width:100%;padding:12px 6px;border-radius:10px;border:1px solid #5b4636;background:#0e0a07;color:#fff6e6;font:600 16px Barlow,system-ui,sans-serif;cursor:pointer;display:grid;gap:8px;justify-items:center} .model button:hover{border-color:#f2992e} .model button:focus-visible{outline:3px solid #f2992e}
.trial{margin:14px 0 20px;padding:4px 14px;border:1px solid #5b4636;border-radius:10px} .trial[open]{padding-bottom:14px} .trial .key{width:100%} .trial .open{margin:0 0 18px}
.tier{flex-wrap:wrap} .hide .check{font-size:16px} .hide{margin:0 0 10px}
"""


def render_film_editor(it):
    """Coquille de l'éditeur : tout se passe dans /assets/pellicules.js, avec les données ci-dessous."""
    mark = hashlib.sha256()
    for name in ("pellicules.js", "pellicules.css", "rendu.js", "moteur.json"):
        with open(os.path.join(SITE_DIR, "assets", name), "rb") as f:
            mark.update(f.read())
    version = mark.hexdigest()[:12]
    data = {"id": it["id"] if it else "", "state": it["state"] if it else "draft", "doc": it["doc"] if it else None, "path": FILMS_PATH, "look": LOOK, "languages": LANGUAGES, "shapes": SHAPES,
            "frames": FRAMES, "sounds": SOUNDS, "displays": DISPLAYS, "maxCells": MAX_CELLS, "version": version, "shipped": shipped_films()}
    # « < » échappé : aucune donnée ne peut refermer la balise.
    packed = json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")
    return admin_page(f"""<div id="app"><h1>Pellicule du moment</h1><noscript><p class="msg">Cette page a besoin de JavaScript.</p></noscript></div>
<script type="application/json" id="data">{packed}</script><script src="/assets/rendu.js?v={version}"></script><script src="/assets/pellicules.js?v={version}"></script>""", f'<a href="{FILMS_PATH}/">Toutes les pellicules</a>', '', '<link rel="stylesheet" href="/assets/pellicules.css?v=' + version + '">')


REFERRAL_ROWS = 5


def render_referrals(rules, report, message="", error=""):
    tiers = list(rules["tiers"]) + [("", "")] * (REFERRAL_ROWS - len(rules["tiers"]))
    rows = "".join(f"""<div class="tier"><input class="text" type="number" name="g{i}" min="1" max="{MAX_GUESTS}" value="{g}" aria-label="Palier {i + 1}, filleuls"><span>filleuls =</span>
<input class="text" type="number" name="m{i}" min="1" max="{MAX_MONTHS}" value="{m}" aria-label="Palier {i + 1}, mois"><span>mois</span></div>""" for i, (g, m) in enumerate(tiers))
    steps = report["steps"]
    last = max(rules["tiers"][-1][0], 1)
    counts = [steps.get(n, 0) for n in range(last)] + [sum(v for k, v in steps.items() if k >= last)]
    # Longs paliers : seules les marches occupées, ou de départ, sont montrées.
    shown = [(n, v) for n, v in enumerate(counts) if v or n <= rules["tiers"][0][0] or n == last]
    top = max(counts) or 1
    marks = {g: m for g, m in rules["tiers"]}
    bars = "".join(f"""<tr><th scope="row">{n}{" et plus" if n == last else ""}</th><td><i style="width:{100 * v / top:.1f}%"></i></td><td>{v}</td><td>{f"{marks[n]} mois" if n in marks else ""}</td></tr>""" for n, v in shown)
    people = "".join(f"""<li><div><b>{s["valid"]} filleul{"s" if s["valid"] > 1 else ""}</b> · {html.escape(s["invite"])}<small>{s["total"] - s["valid"]} en attente, {s["recent"]} validé{"s" if s["recent"] > 1 else ""} depuis 24 h, {f"{s['earned']} mois gagné" + ("s" if s["earned"] > 1 else "") if s["earned"] else "aucun palier"}{" · <strong>bloqué</strong>" if s["blocked"] else ""}</small></div>
<form method="post" action="{REFERRAL_PATH}/{"unblock" if s["blocked"] else "block"}"><input type="hidden" name="id" value="{html.escape(s["invite"])}"><button class="key plate" type="submit">{"Débloquer" if s["blocked"] else "Bloquer"}</button></form></li>""" for s in report["top"])
    return admin_page(f"""<h1>Parrainage</h1>
<p class="sub">{"Ouvert : tout le monde peut devenir parrain." if rules["open"] else "Fermé : personne ne peut devenir parrain. Les parrains déjà inscrits continuent."}</p>
<form method="post" action="{REFERRAL_PATH}/rules">
{rows}
  <div class="tier"><span>Offert au filleul</span><input class="text" type="number" name="days" min="0" max="{MAX_GUEST_DAYS}" value="{rules["guestDays"]}" aria-label="Jours offerts au filleul"><span>jours, après ses 5 premières photos ou vidéos</span></div>
  <label class="check"><input type="checkbox" name="open" value="1"{" checked" if rules["open"] else ""}> Ouvrir le parrainage à tous</label>
  <button class="key red" type="submit">Enregistrer</button>
</form>
<p class="msg{'' if error else ' ok'}" role="alert">{html.escape(error or message)}</p>
<p class="sub">Les mois sont un total, pas un ajout. Baisser un palier récompense aussitôt ceux qui l'ont déjà ; le relever ne reprend rien.</p>
<h2>Où s'arrêtent les parrains</h2>
<table><tr><th scope="col">Filleuls</th><th scope="col"></th><th scope="col">Parrains</th><th scope="col">Palier</th></tr>{bars}</table>
<h2>Parrains les plus actifs</h2>
<p class="sub">Bloquer retire le Premium gagné par parrainage au prochain démarrage de l'application, et ferme le lien d'invitation.</p>
{f"<ul>{people}</ul>" if people else '<p class="sub">Aucun parrain pour le moment.</p>'}""", f'<a href="{ADMIN_PATH}/">QR Codes</a>')


def safe_name(raw):
    name = unquote(raw or "").strip().replace("\\", "/").split("/")[-1]
    name = re.sub(r"[^A-Za-z0-9._-]", "_", name)
    if not name or name.startswith("."):
        return ""
    return name[:120]


class Handler(BaseHTTPRequestHandler):
    server_version = "ApkHub/1.0"

    def client_ip(self):
        """IP réelle du client derrière Traefik.

        Traefik *ajoute* l'adresse du pair à la fin de X-Forwarded-For. Prendre
        la dernière entrée empêche un client de contourner le verrou anti-force
        brute en envoyant lui-même un en-tête falsifié.
        """
        forwarded = self.headers.get("X-Forwarded-For", "")
        if forwarded:
            return forwarded.split(",")[-1].strip()
        return self.client_address[0]

    def log_message(self, format, *args):
        print(f"{iso(now())} {self.client_ip()} {format % args}", flush=True)

    def reply(self, code, payload, headers=None):
        body = json.dumps(payload, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(body)

    def reply_html(self, code, text, headers=None):
        body = text.encode()
        self.send_response(code)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(body)

    def send_apk(self, full, filename):
        size = os.path.getsize(full)
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Length", str(size))
        self.send_header("Content-Disposition", f'attachment; filename="{filename}"')
        self.end_headers()
        with open(full, "rb") as f:
            shutil.copyfileobj(f, self.wfile, 64 * 1024)
        self.log_message("apk servi: %s (%d o)", filename, size)

    # ------------------------------------------------------ accès par code
    def make_cookie(self):
        expires = int(time.time()) + COOKIE_DAYS * 86400
        signature = hmac.new(ADMIN_TOKEN.encode(), f"{expires}".encode(), hashlib.sha256).hexdigest()[:32]
        return f"{expires}.{signature}"

    def cookie_valid(self, value):
        try:
            expires, signature = value.split(".", 1)
            if int(expires) < time.time():
                return False
        except (ValueError, AttributeError):
            return False
        expected = hmac.new(ADMIN_TOKEN.encode(), expires.encode(), hashlib.sha256).hexdigest()[:32]
        return hmac.compare_digest(signature, expected)

    def apk_authorized(self):
        # Dépôt public : ouvert sans code (choix explicite via APK_PUBLIC).
        if APK_PUBLIC:
            return True
        # Fail-closed : sans code configuré, rien ne s'ouvre. Sans cette garde,
        # une requête « ?code= » vide validerait une comparaison vide/vide.
        if not APK_CODE:
            return False
        # 1) le code passé en query (pratique pour un script)
        query = parse_qs(self.path.split("?", 1)[1]) if "?" in self.path else {}
        if query.get("code") and hmac.compare_digest(query["code"][0], APK_CODE):
            return True
        # 2) le cookie déposé par la page de connexion
        for part in (self.headers.get("Cookie") or "").split(";"):
            key, _, value = part.strip().partition("=")
            if key == COOKIE_NAME and self.cookie_valid(value):
                return True
        return False

    # ---------------------------------------------------- administration
    @staticmethod
    def admin_signature(expires):
        # Préfixe distinct : le cookie des visiteurs du dépôt n'ouvre pas l'administration.
        return hmac.new(f"admin:{UNLOCK_CODE}".encode(), f"admin:{expires}".encode(), hashlib.sha256).hexdigest()

    def admin_authorized(self):
        if not UNLOCK_CODE:
            return False
        for part in (self.headers.get("Cookie") or "").split(";"):
            key, _, value = part.strip().partition("=")
            expires, _, signature = value.partition(".")
            if key == ADMIN_COOKIE and expires.isascii() and expires.isdigit() and int(expires) > time.time() \
                    and hmac.compare_digest(signature.encode("utf-8", "replace"), self.admin_signature(expires).encode()):
                return True
        return False

    def reply_admin(self, code, text, headers=None):
        self.reply_html(code, text, {
            "X-Frame-Options": "DENY", "Referrer-Policy": "no-referrer",
            "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; font-src 'self'; form-action 'self'; frame-ancestors 'none'",
            **(headers or {}),
        })

    def read_form(self):
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if not 0 < length <= MAX_FORM_BYTES:
            self.close_connection = True
            return {}
        form = parse_qs(self.rfile.read(length).decode("utf-8", "replace"))
        return {k: v[0].strip() for k, v in form.items()}

    def admin_login(self):
        if not UNLOCK_CODE:
            self.reply_admin(503, render_admin_login("Administration non configurée sur le serveur."))
            return
        ip = self.client_ip()
        given = self.read_form().get("code", "")
        # Compté avant de comparer : des essais simultanés ne passent pas entre les mailles.
        with LOCK:
            record = ADMIN_TRIES.get(ip)
            if not record or time.time() - record[1] > LOGIN_WINDOW_S:
                record = ADMIN_TRIES[ip] = [0, time.time()]
            record[0] += 1
            blocked = record[0] > LOGIN_MAX_TRIES
        if blocked:
            self.log_message("administration bloquee (trop d'essais)")
            self.reply_admin(429, render_admin_login(f"Trop d'essais. Réessayez dans {LOGIN_WINDOW_S // 60} minutes."))
            return
        if not hmac.compare_digest(given.encode(), UNLOCK_CODE.encode()):
            self.log_message("administration refusee")
            self.reply_admin(403, render_admin_login("Mot de passe incorrect."))
            return
        with LOCK:
            ADMIN_TRIES.pop(ip, None)
        expires = str(int(time.time()) + ADMIN_HOURS * 3600)
        self.reply_admin(303, "", {
            "Location": f"{ADMIN_PATH}/",
            "Set-Cookie": f"{ADMIN_COOKIE}={expires}.{self.admin_signature(expires)}; Path={ADMIN_PATH}; "
                          f"Max-Age={ADMIN_HOURS * 3600}; HttpOnly; Secure; SameSite=Strict",
        })

    def admin_action(self, action):
        form = self.read_form()
        try:
            if action == "create":
                months = form.get("months", "")
                if months not in map(str, UNLOCK_MONTHS):
                    self.reply_admin(400, render_admin(error="Choisissez une durée."))
                    return
                token = create_unlock(int(months), form.get("name", ""))
                self.log_message("qr code cree (%s)", duration(int(months)))
                self.reply_admin(200, render_admin(fresh=(token, int(months))))
                return
            with LOCK:
                waiting = UNLOCKS.cancel(form.get("id", ""))
            if waiting:
                self.log_message("qr code annule")
                self.reply_admin(200, render_admin("QR Code annulé : il ne fonctionnera plus."))
            else:
                self.reply_admin(409, render_admin(error="Ce QR Code a déjà été utilisé ou annulé."))
        except (OSError, ValueError, sqlite3.Error):
            self.unreadable()

    # ------------------------------------------------ pellicules du moment
    def films_admin(self, listing, key):
        try:
            if listing:
                self.reply_admin(200, render_films())
                return
            with LOCK:
                it = FILMS.get(key) if key else None
            if key and it is None:
                self.reply_admin(404, render_films(error="Cette pellicule a été supprimée."))
                return
            self.reply_admin(200, render_film_editor(it), {"Content-Security-Policy": "default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'self' 'unsafe-inline'; "
                                                           "img-src 'self' data: blob:; font-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"})
        except (OSError, ValueError, sqlite3.Error):
            self.films_broken()

    def films_broken(self):
        self.log_message("pellicules illisibles : films.db")
        self.reply_admin(503, render_admin_login("Les pellicules sont illisibles sur le serveur. Rien n'a été modifié."))

    def films_send(self, action):
        """Demandes de l'éditeur : une image, ou la pellicule entière."""
        limit = MAX_IMAGE if action == "image" else MAX_DOC
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if not 0 < length <= limit:
            self.close_connection = True
            self.reply(413, {"error": "Envoi vide ou trop lourd : 6 Mo au plus par image."})
            return
        body = self.rfile.read(length)
        try:
            if action == "image":
                with LOCK:
                    self.reply(200, FILMS.add_image(body))
                return
            asked = json.loads(body)
            if not isinstance(asked, dict) or not isinstance(asked.get("id", ""), str):
                raise Wrong("Demande illisible.")
            with LOCK:
                key = FILMS.save(asked.get("id", ""), asked.get("doc"), asked.get("state"))
            self.log_message("pellicule enregistree : %s", key)
            self.reply(200, {"id": key})
        except Wrong as error:
            self.reply(400, {"error": str(error)})
        except (ValueError, TypeError):
            self.reply(400, {"error": "Demande illisible."})
        except (OSError, sqlite3.Error):
            self.log_message("pellicule non enregistree")
            self.reply(503, {"error": "Le serveur n'a pas pu enregistrer. Rien n'a été modifié."})

    def films_action(self, action):
        form = self.read_form()
        key = form.get("id", "")
        try:
            with LOCK:
                if action == "state":
                    on = form.get("state") == "on"
                    done = FILMS.set_state(key, "on" if on else "off")
                    said = "Pellicule active : les téléphones la recevront à leur prochaine ouverture." if on else "Pellicule suspendue : elle disparaîtra de chaque téléphone à sa prochaine ouverture avec internet."
                elif action == "delete":
                    done, said = FILMS.delete(key), "Pellicule supprimée."
                elif action == "duplicate":
                    done, said = FILMS.duplicate(key), "Copie créée en brouillon, un an plus tard. Vérifiez ses dates et ses textes."
                elif action == "model":
                    done, said = FILMS.from_model(key), "Modèle ajouté en brouillon. Choisissez ses dates, puis activez-le."
                elif action == "trial":
                    FILMS.trial_code(renew=True)
                    done, said = True, "Nouveau QR Code d'essai : les téléphones qui avaient l'ancien quittent le mode essai à leur prochaine ouverture."
                else:
                    FILMS.set_settings(int(form.get("lead") or 0), [k[5:] for k in form if k.startswith("hide_")], {p["id"] for p in shipped_films()})
                    done, said = True, "Réglages enregistrés."
            self.log_message("pellicules : %s %s", action, key)
            self.reply_admin(200 if done else 404, render_films(said) if done else render_films(error="Cette pellicule a déjà été supprimée."))
        except Wrong as error:
            self.reply_admin(400, render_films(error=str(error)))
        except (OSError, ValueError, sqlite3.Error):
            self.films_broken()

    def unreadable(self):
        self.log_message("codes illisibles : unlocks.db ou unlocks.json")
        self.reply_admin(503, render_admin_login("La liste des codes est illisible sur le serveur. Rien n'a été modifié."))

    def redeem_code(self):
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if not 0 < length <= MAX_FORM_BYTES:
            self.close_connection = True
            self.reply(400, {"error": "requete invalide"})
            return
        try:
            data = json.loads(self.rfile.read(length))
            token, device, phone = data["code"], data["device"], data.get("phone")
            valid = bool(TOKEN.fullmatch(token) and DEVICE.fullmatch(device) and (phone is None or DEVICE.fullmatch(phone)))
        except (ValueError, KeyError, TypeError):
            valid = False
        if not valid:
            self.reply(400, {"error": "requete invalide"})
            return
        try:
            status, answer = redeem(token, device, phone)
        except (OSError, ValueError, sqlite3.Error):
            self.log_message("codes illisibles : unlocks.db ou unlocks.json")
            status, answer = 503, {"error": "indisponible"}
        self.log_message("qr code presente : %d", status)
        self.reply(status, answer)

    # --------------------------------------------------------- parrainage
    def referral(self, action):
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if not 0 < length <= MAX_FORM_BYTES:
            self.close_connection = True
            self.reply(400, {"error": "requete invalide"})
            return
        try:
            data = json.loads(self.rfile.read(length))
            needs = {"open": ("key", "device"), "find": ("key", "device"), "move": ("key", "device"), "state": ("view",), "join": ("invite", "device"), "valid": ("device",)}[action]
            shapes = {"key": TOKEN, "view": TOKEN, "device": DEVICE, "invite": INVITE}
            install = data.get("install")
            valid = all(shapes[n].fullmatch(data[n]) for n in needs) and (install is None or DEVICE.fullmatch(install))
        except (ValueError, KeyError, TypeError, AttributeError):
            valid = False
        if not valid:
            self.reply(400, {"error": "requete invalide"})
            return
        try:
            with LOCK:
                status, answer = self.referral_answer(action, data, install)
        except (OSError, ValueError, sqlite3.Error) as e:
            self.log_message("parrainage indisponible : %s", type(e).__name__)
            status, answer = 503, {"error": "indisponible"}
        self.log_message("parrainage %s : %d", action, status)
        self.reply(status, answer)

    def referral_answer(self, action, data, install):
        ip = digest_of(self.client_ip())
        if action == "state":
            return REFERRALS.state(data["view"])
        busy = unlocked_until(install)
        if action == "valid":
            return REFERRALS.validate(data["device"], busy)
        if action == "join":
            # Compté seulement si l'invitation passe : une erreur de saisie n'use pas les essais des autres.
            key = (ip, data["invite"])
            record = REFERRAL_TRIES.get(key)
            if record and record[0] >= GUESTS_PER_DAY and time.time() - record[1] <= DAY:
                return 429, {"error": "trop de filleuls depuis cette adresse"}
            status, answer = REFERRALS.join(data["invite"], data["device"])
            if status == 200:
                too_many(key, GUESTS_PER_DAY)
            return status, answer
        if action == "open" and not REFERRALS.is_known(data["key"], data["device"]) and too_many((ip, "open"), OPENS_PER_DAY):
            return 429, {"error": "trop de demandes"}
        return {"open": REFERRALS.open, "find": REFERRALS.find, "move": REFERRALS.move}[action](data["key"], data["device"], busy)

    def referral_admin(self, action=None):
        message = error = ""
        try:
            form = self.read_form() if action else {}
            with LOCK:
                if action == "rules":
                    try:
                        tiers = [(int(form[f"g{i}"]), int(form[f"m{i}"])) for i in range(REFERRAL_ROWS) if form.get(f"g{i}") or form.get(f"m{i}")]
                        REFERRALS.set_rules(tiers, int(form["days"]), form.get("open") == "1")
                        message = "Règles enregistrées."
                    except KeyError:
                        error = "Un palier a besoin d'un nombre de filleuls et d'un nombre de mois."
                    except ValueError as e:
                        error = "Entrez des nombres entiers." if "invalid literal" in str(e) else str(e)
                elif action in ("block", "unblock"):
                    if REFERRALS.block(form.get("id", ""), action == "block"):
                        message = "Parrain bloqué." if action == "block" else "Parrain débloqué."
                    else:
                        error = "Ce parrain n'existe pas."
                page_text = render_referrals(REFERRALS.rules(), REFERRALS.report(), message, error)
            self.reply_admin(400 if error else 200, page_text)
        except (OSError, ValueError, sqlite3.Error) as e:
            self.log_message("parrainage illisible : %s", type(e).__name__)
            self.reply_admin(503, render_admin_login("Le parrainage est illisible sur le serveur. Rien n'a été modifié."))

    def require_apk_auth(self):
        if self.apk_authorized():
            return True
        if not APK_CODE:
            self.reply_html(503, render_login("Dépôt non configuré sur le serveur."))
            return False
        self.reply_html(200, render_login(""))
        return False

    # ------------------------------------------------------------ site web
    def serve_site(self, path):
        """Sert un fichier de site/ (index.html par défaut), en restant dedans."""
        rel = unquote(path or "/").lstrip("/")
        if not rel or rel.endswith("/"):
            rel += "index.html"
        if ".." in rel.split("/"):
            self.reply_html(404, PLACEHOLDER)
            return
        ext = os.path.splitext(rel)[1].lower()
        full = os.path.normpath(os.path.join(SITE_DIR, rel))
        root = os.path.normpath(SITE_DIR)
        if not full.startswith(root + os.sep) or ext not in SITE_TYPES or not os.path.isfile(full):
            # /atelier sans barre finale : les liens relatifs repartiraient de la racine.
            if not ext and full.startswith(root + os.sep) and os.path.isfile(os.path.join(full, "index.html")):
                self.reply_html(308, "", {"Location": "/" + os.path.relpath(full, root) + "/"})
                return
            self.serve_not_found()
            return
        with open(full, "rb") as f:
            body = f.read()
        # Les pages citent l'adresse d'origine (lien canonique, plan du site) : un changement de domaine se règle dans BASE_URL seul.
        if BASE_URL and ext in (".html", ".xml", ".txt"):
            body = body.replace(b"https://iroluma.deloffre.fr", BASE_URL.encode())
        self.send_response(200)
        self.send_header("Content-Type", SITE_TYPES[ext])
        self.send_header("Content-Length", str(len(body)))
        # Le HTML n'est jamais mis en cache (une correction doit être immédiate) ;
        # les images/fontes oui, longtemps.
        cache = "no-cache" if ext in (".html", ".json", ".webmanifest") else "public, max-age=604800"
        self.send_header("Cache-Control", cache)
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def serve_not_found(self):
        index = os.path.join(SITE_DIR, "index.html")
        if os.path.isfile(index):
            self.reply_html(404, PLACEHOLDER)
        else:
            self.reply_html(404, PLACEHOLDER)

    # -------------------------------------------------------------------- GET
    def do_GET(self):
        raw_path, _, query = self.path.partition("?")
        path = raw_path.rstrip("/")

        # URL canonique : sans le slash final, les liens relatifs d'un
        # navigateur repartent de la racine du domaine (404 sur l'APK).
        if raw_path == "/apk":
            suffix = f"?{query}" if query else ""
            self.reply_html(308, "", {"Location": f"/apk/{suffix}"})
            return

        if path == "/health":
            self.reply(200, {"status": "ok"})
            return

        if path == "/apk/logout":
            self.reply_html(303, "", {
                "Location": "/apk/",
                "Set-Cookie": f"{COOKIE_NAME}=; Path=/apk; Max-Age=0; HttpOnly; Secure; SameSite=Lax",
            })
            return

        # --- Mise à jour depuis l'appli : PUBLIC (sans code), et uniquement la
        # dernière version. La liste complète et les anciens APK restent protégés.
        if path == "/apk/latest.json":
            best = latest_apk()
            if best is None:
                self.reply(404, {"error": "aucun APK versionne"})
                return
            code, name, item = best
            self.reply(200, {
                "versionCode": code,
                "versionName": name,
                "file": item.get("file"),
                "size": item.get("size"),
                "sha256": item.get("sha256", ""),
                "uploadedAt": item.get("uploadedAt", ""),
                "note": item.get("note", ""),
                "apkUrl": f"{apk_base(self)}/apk/latest.apk",
            })
            return

        if raw_path == ADMIN_PATH:
            self.reply_admin(308, "", {"Location": f"{ADMIN_PATH}/"})
            return

        if path == f"{ADMIN_PATH}/logout":
            self.reply_admin(303, "", {
                "Location": f"{ADMIN_PATH}/",
                "Set-Cookie": f"{ADMIN_COOKIE}=; Path={ADMIN_PATH}; Max-Age=0; HttpOnly; Secure; SameSite=Strict",
            })
            return

        if path == ADMIN_PATH:
            if self.admin_authorized():
                try:
                    asked = parse_qs(query)
                    number = asked.get("page", ["1"])[0]
                    self.reply_admin(200, render_admin(search=asked.get("q", [""])[0].strip()[:40], page=int(number) if re.fullmatch(r"[0-9]{1,6}", number) else 1))
                except (OSError, ValueError, sqlite3.Error):
                    self.unreadable()
            else:
                self.reply_admin(200, render_admin_login("" if UNLOCK_CODE else "Administration non configurée sur le serveur."))
            return

        if path == REFERRAL_PATH:
            if self.admin_authorized():
                self.referral_admin()
            else:
                self.reply_admin(303, "", {"Location": f"{ADMIN_PATH}/"})
            return

        if path in (FILMS_PATH, f"{FILMS_PATH}/editer"):
            if not self.admin_authorized():
                self.reply_admin(303, "", {"Location": f"{ADMIN_PATH}/"})
                return
            self.films_admin(path == FILMS_PATH, parse_qs(query).get("id", [""])[0])
            return

        # Pellicules du moment : publiques, comme la dernière version. Rien n'y identifie personne.
        if path == "/apk/films.json":
            try:
                with LOCK:
                    self.reply(200, FILMS.catalog(datetime.now().date()))
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
            return

        # Mode essai : le code vient du QR Code de l'administration, dans un en-tête pour ne pas finir dans les journaux.
        if path == "/apk/trial.json":
            try:
                with LOCK:
                    found = FILMS.trial(self.headers.get("X-Iroluma-Trial", ""))
                self.reply(200 if found else 403, found or {"error": "code d'essai inconnu"})
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
            return

        if path.startswith("/apk/films/"):
            name = path[len("/apk/films/"):]
            full = FILMS.picture(name)
            if not full:
                self.reply(404, {"error": "image inconnue"})
                return
            with open(full, "rb") as f:
                body = f.read()
            self.send_response(200)
            self.send_header("Content-Type", SITE_TYPES[os.path.splitext(name)[1]])
            self.send_header("Content-Length", str(len(body)))
            # Le nom est l'empreinte du contenu : il ne changera jamais.
            self.send_header("Cache-Control", "public, max-age=31536000, immutable")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(body)
            return

        if path == "/apk/referral/rules":
            try:
                with LOCK:
                    self.reply(200, REFERRALS.rules())
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
            return

        if path == "/apk/latest.apk":
            best = latest_apk()
            full = os.path.join(APK_DIR, best[2]["file"]) if best else ""
            if not best or not os.path.isfile(full):
                self.reply(404, {"error": "aucun APK"})
                return
            self.send_apk(full, best[2]["file"])
            return

        if path == "/apk" or path.startswith("/apk/"):
            if not self.require_apk_auth():
                return

            if path == "/apk/index.json":
                self.reply(200, {"items": load_apks()})
                return

            if path == "/apk":
                self.reply_html(200, render_index(load_apks()))
                return

            name = safe_name(path[len("/apk/"):])
            full = os.path.join(APK_DIR, name)
            if not name or not os.path.isfile(full):
                self.reply(404, {"error": "fichier inconnu"})
                return
            self.send_apk(full, name)
            return

        # Tout le reste = la page publique.
        self.serve_site(raw_path)

    # ------------------------------------------------------------------- HEAD
    def do_HEAD(self):
        raw_path, _, _q = self.path.partition("?")
        path = raw_path.rstrip("/")

        def empty(code, ctype="text/html; charset=utf-8"):
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", "0")
            self.end_headers()

        if path == "/health":
            empty(200, "application/json; charset=utf-8")
            return

        if path == "/apk/latest.json":
            empty(200 if latest_apk() else 404, "application/json; charset=utf-8")
            return

        target = ""
        if path == "/apk/latest.apk":
            best = latest_apk()
            target = os.path.join(APK_DIR, best[2]["file"]) if best else ""
            if not best or not os.path.isfile(target):
                empty(404)
                return
        elif path.startswith("/apk/"):
            if not self.apk_authorized():
                empty(401)
                return
            name = safe_name(path[len("/apk/"):])
            target = os.path.join(APK_DIR, name)
            if not name or not os.path.isfile(target):
                empty(404)
                return
        else:
            ext = os.path.splitext(unquote(raw_path))[1].lower()
            full = os.path.normpath(os.path.join(SITE_DIR, unquote(raw_path).lstrip("/") or "index.html"))
            if not (raw_path == "/" or raw_path.endswith(".html")) and ext in SITE_TYPES:
                if os.path.isfile(full):
                    empty(200, SITE_TYPES[ext])
                    return
            empty(200 if raw_path == "/" and os.path.isfile(os.path.join(SITE_DIR, "index.html")) else 404)
            return

        size = os.path.getsize(target)
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Length", str(size))
        self.send_header("Content-Disposition", f'attachment; filename="{os.path.basename(target)}"')
        self.end_headers()

    # ------------------------------------------------------------------- POST
    def do_POST(self):
        path = self.path.split("?")[0].rstrip("/")

        if path == "/apk/login":
            self.login()
            return

        if path == f"{ADMIN_PATH}/login":
            self.admin_login()
            return

        if path == "/apk/redeem":
            self.redeem_code()
            return

        if path.startswith("/apk/referral/") and path.rsplit("/", 1)[1] in ("open", "find", "state", "move", "join", "valid") and path.count("/") == 3:
            self.referral(path.rsplit("/", 1)[1])
            return

        if path in (f"{REFERRAL_PATH}/rules", f"{REFERRAL_PATH}/block", f"{REFERRAL_PATH}/unblock"):
            if not self.admin_authorized():
                self.close_connection = True
                self.reply_admin(403, render_admin_login("Session expirée, reconnectez-vous."))
                return
            self.referral_admin(path.rsplit("/", 1)[1])
            return

        if path.startswith(f"{FILMS_PATH}/"):
            action = path[len(FILMS_PATH) + 1:]
            if not self.admin_authorized():
                self.close_connection = True
                if action in ("save", "image"):
                    self.reply(403, {"error": "Session expirée : reconnectez-vous dans un autre onglet, puis réessayez."})
                else:
                    self.reply_admin(403, render_admin_login("Session expirée, reconnectez-vous."))
                return
            if action in ("save", "image"):
                self.films_send(action)
            elif action in ("state", "duplicate", "delete", "model", "settings", "trial"):
                self.films_action(action)
            else:
                self.reply(404, {"error": "route inconnue"})
            return

        if path in (f"{ADMIN_PATH}/create", f"{ADMIN_PATH}/cancel"):
            if not self.admin_authorized():
                self.close_connection = True
                self.reply_admin(403, render_admin_login("Session expirée, reconnectez-vous."))
                return
            self.admin_action(path.rsplit("/", 1)[1])
            return

        if path == "/apk/upload":
            if not ADMIN_TOKEN or self.headers.get("X-Admin-Token") != ADMIN_TOKEN:
                self.log_message("refus depot apk (jeton admin)")
                self.reply(403, {"error": "interdit"})
                return
            self.upload_apk()
            return

        self.reply(404, {"error": "route inconnue"})

    def login(self):
        ip = self.client_ip()
        if APK_PUBLIC:
            # Dépôt ouvert : la page de connexion n'a plus de sens.
            self.reply_html(303, "", {"Location": "/apk/"})
            return
        if not APK_CODE:
            self.log_message("depot apk non configure (APK_CODE absent)")
            self.reply_html(200, render_login("Dépôt non configuré sur le serveur."))
            return

        with LOCK:
            record = LOGIN_TRIES.get(ip)
            if record and time.time() - record[1] > LOGIN_WINDOW_S:
                LOGIN_TRIES.pop(ip, None)
                record = None
            if record and record[0] >= LOGIN_MAX_TRIES:
                minutes = int(LOGIN_WINDOW_S / 60)
                self.log_message("code d'acces bloque (trop d'essais)")
                self.reply_html(429, render_login(f"Trop d'essais. Réessaie dans {minutes} minutes."))
                return

        try:
            length = int(self.headers.get("Content-Length", 0))
            form = parse_qs(self.rfile.read(length).decode("utf-8", "replace"))
        except ValueError:
            form = {}
        code = (form.get("code") or [""])[0].strip()

        if not code or not hmac.compare_digest(code, APK_CODE):
            with LOCK:
                record = LOGIN_TRIES.get(ip)
                if record:
                    record[0] += 1
                else:
                    LOGIN_TRIES[ip] = [1, time.time()]
                reste = LOGIN_MAX_TRIES - LOGIN_TRIES[ip][0]
            self.log_message(f"code d'acces refuse (reste {max(reste, 0)} essais)")
            message = "Code incorrect, réessaie."
            if reste <= 3:
                message = f"Code incorrect. Encore {max(reste, 0)} essai(s) avant blocage."
            self.reply_html(200, render_login(message))
            return

        with LOCK:
            LOGIN_TRIES.pop(ip, None)
        self.log_message("depot apk deverrouille")
        self.reply_html(303, "", {
            "Location": "/apk/",
            "Set-Cookie": f"{COOKIE_NAME}={self.make_cookie()}; Path=/apk; "
                          f"Max-Age={COOKIE_DAYS * 86400}; HttpOnly; Secure; SameSite=Lax",
        })

    def header_utf8(self, name, default=""):
        """Les en-têtes HTTP sont décodés en latin-1 : on récupère l'UTF-8 réel.

        Sans ça, un « · » envoyé par curl arrive sous forme de « Â· ».
        """
        raw = self.headers.get(name, default) or default
        try:
            return raw.encode("latin-1").decode("utf-8")
        except (UnicodeDecodeError, UnicodeEncodeError):
            return raw

    def upload_apk(self):
        name = safe_name(self.headers.get("X-Filename", ""))
        if not name or not name.lower().endswith(".apk"):
            self.reply(400, {"error": "en-tete X-Filename requis, extension .apk"})
            return
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if length <= 0 or length > MAX_APK_BYTES:
            self.reply(400, {"error": f"taille invalide (max {MAX_APK_BYTES // 1024 // 1024} Mo)"})
            return

        os.makedirs(APK_DIR, exist_ok=True)
        target = os.path.join(APK_DIR, name)
        tmp = target + ".part"
        digest = hashlib.sha256()
        remaining = length
        with open(tmp, "wb") as f:
            while remaining > 0:
                chunk = self.rfile.read(min(256 * 1024, remaining))
                if not chunk:
                    break
                f.write(chunk)
                digest.update(chunk)
                remaining -= len(chunk)
        if remaining > 0:
            os.unlink(tmp)
            self.reply(400, {"error": "envoi incomplet"})
            return
        os.replace(tmp, target)

        entry = {
            "file": name,
            "project": self.header_utf8("X-Project", APP_NAME)[:40],
            "version": self.header_utf8("X-Version")[:40],
            "size": length,
            "uploadedAt": iso(now()),
            "sha256": digest.hexdigest(),
            "note": self.header_utf8("X-Note")[:200],
        }
        with LOCK:
            try:
                with open(APK_INDEX, encoding="utf-8") as f:
                    meta = json.load(f)
            except (OSError, ValueError):
                meta = {}
            meta[name] = entry
            save_json(APK_INDEX, meta)

        self.log_message(f"apk depose: {name} ({length} o)")
        prune_apks()
        self.reply(201, {"ok": True, "file": name, "url": f"{apk_base(self)}/apk/{name}", "sha256": entry["sha256"]})


PLACEHOLDER = f"""<!doctype html>
<html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Page introuvable — {html.escape(APP_NAME)}</title>
<style>body{{margin:0;min-height:100vh;display:grid;place-items:center;background:#0b0d12;color:#e8ebf2;
font:15px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;text-align:center;padding:24px}}
a{{color:#8fa5ff;text-decoration:none}} a:hover{{text-decoration:underline}} h1{{font-size:20px;margin:0 0 8px}}
p{{color:#8b93a6;margin:0 0 18px}}</style></head>
<body><div><h1>Cette page n'existe pas</h1><p>Retour à l'accueil de {html.escape(APP_NAME)}.</p>
<a href="/">← Accueil</a></div></body></html>"""


def preflight():
    """État des variables critiques au démarrage (jamais de valeur affichée)."""
    checks = [
        ("ADMIN_TOKEN", ADMIN_TOKEN, "depot d'APK desactive, uploads refuses"),
    ]
    for name, value, impact in checks:
        mark = "OK     " if value else "MANQUE "
        print(f"  {mark} {name:<14} {'' if value else '-> ' + impact}", flush=True)
    if APK_PUBLIC:
        print("  OK      acces          public (APK_PUBLIC), aucun code demande", flush=True)
    else:
        mark = "OK     " if APK_CODE else "MANQUE "
        impact = "" if APK_CODE else "-> depot d'APK ferme, aucun code ne peut ouvrir"
        print(f"  {mark} APK_CODE       {impact}", flush=True)
    print(f"  administration (signature)={'ouverte par mot de passe' if UNLOCK_CODE else 'fermée'}", flush=True)
    print(f"  rétention={APK_KEEP or 'illimitée'}", flush=True)
    print(f"  site={SITE_DIR} index={'oui' if os.path.isfile(os.path.join(SITE_DIR, 'index.html')) else 'NON'}",
          flush=True)


if __name__ == "__main__":
    print(f"{APP_NAME} sur :{PORT} | base={BASE_URL or '(déduite des requêtes)'} | data={DATA_DIR}", flush=True)
    preflight()
    os.makedirs(APK_DIR, exist_ok=True)
    try:
        UNLOCKS.until_of("")
    except (OSError, ValueError, sqlite3.Error):
        # Le reste du site doit rester ouvert ; les codes répondront « indisponible » et l'administration le dira.
        print("  ERREUR  codes Premium illisibles : unlocks.db ou unlocks.json", flush=True)
    prune_apks()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
