"""/apk/ : dernière version pour l'application, liste protégée par un code, envoi d'un APK par la compilation. Chaque `get_`/`post_` rend True si la demande était pour lui."""
import hashlib
import hmac
import html
import json
import os
import shutil
import time
from urllib.parse import parse_qs

import config
import store
from base import request_origin
from depot import latest_apk, load_apks, prune_apks, safe_name, save_json, split_version
from formats import fr_when, human
from store import iso, now

LOGIN_TRIES = {}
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
    title = title or f"Dépôt d'APK — {config.APP_NAME}"
    return f"""<!doctype html>
<html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="theme-color" content="#0b0d12">
<meta name="robots" content="noindex">
<title>{html.escape(title)}</title>
<style>{STYLE}</style></head>
<body><div class="card">{body}</div></body></html>"""


def brand():
    return f'<div class="brand"><span class="dot"></span>{html.escape(config.APP_NAME)}</div>'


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
<div class="foot"><a href="/">← {html.escape(config.APP_NAME)}</a><span></span></div>""")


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
    exit_link = "" if config.APK_PUBLIC else '<a href="/apk/logout">Se déconnecter</a>'
    return page(f"""{brand()}
<h1>Dépôt d'APK</h1>
<p class="sub">{count} — la plus récente en premier</p>
{body}
<div class="foot"><a href="/">← {html.escape(config.APP_NAME)}</a>{exit_link}</div>""")


def apk_base(handler):
    return config.APK_BASE_URL or config.BASE_URL or request_origin(handler)


class DepotRoutes:
    """Dépôt d'APK."""
    def get_depot(self, raw_path, path, query):
        # URL canonique : sans le slash final, les liens relatifs d'un
        # navigateur repartent de la racine du domaine (404 sur l'APK).
        if raw_path == "/apk":
            suffix = f"?{query}" if query else ""
            self.reply_html(308, "", {"Location": f"/apk/{suffix}"})
        elif path == "/apk/logout":
            self.reply_html(303, "", {
                "Location": "/apk/",
                "Set-Cookie": f"{config.COOKIE_NAME}=; Path=/apk; Max-Age=0; HttpOnly; Secure; SameSite=Lax",
            })
        elif path == "/apk/latest.json":
            self.latest()
        elif path == "/apk/latest.apk":
            best = latest_apk()
            full = os.path.join(config.APK_DIR, best[2]["file"]) if best else ""
            if best and os.path.isfile(full):
                self.send_apk(full, best[2]["file"])
            else:
                self.reply(404, {"error": "aucun APK"})
        elif path == "/apk" or path.startswith("/apk/"):
            if not self.require_apk_auth():
                return True
            if path == "/apk/index.json":
                self.reply(200, {"items": load_apks()})
            elif path == "/apk":
                self.reply_html(200, render_index(load_apks()))
            else:
                name = safe_name(path[len("/apk/"):])
                full = os.path.join(config.APK_DIR, name)
                if name and os.path.isfile(full):
                    self.send_apk(full, name)
                else:
                    self.reply(404, {"error": "fichier inconnu"})
        else:
            return False
        return True

    def latest(self):
        """Mise à jour depuis l'appli : PUBLIC (sans code), et uniquement la
        dernière version. La liste complète et les anciens APK restent protégés."""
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

    def post_depot(self, path):
        if path == "/apk/login":
            self.login()
        elif path == "/apk/upload":
            if not config.ADMIN_TOKEN or self.headers.get("X-Admin-Token") != config.ADMIN_TOKEN:
                self.log_message("refus depot apk (jeton admin)")
                self.reply(403, {"error": "interdit"})
            else:
                self.upload_apk()
        else:
            return False
        return True

    def head_depot(self, path):
        """En-têtes d'un APK ou de la dernière version."""
        if path == "/apk/latest.json":
            self.empty(200 if latest_apk() else 404, "application/json; charset=utf-8")
            return True
        if path == "/apk/latest.apk":
            best = latest_apk()
            target = os.path.join(config.APK_DIR, best[2]["file"]) if best else ""
        elif path.startswith("/apk/"):
            if not self.apk_authorized():
                self.empty(401)
                return True
            name = safe_name(path[len("/apk/"):])
            target = os.path.join(config.APK_DIR, name) if name else ""
        else:
            return False
        if os.path.isfile(target):
            self.apk_headers(target, os.path.basename(target))
        else:
            self.empty(404)
        return True

    def apk_headers(self, full, filename):
        size = os.path.getsize(full)
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Length", str(size))
        self.send_header("Content-Disposition", f'attachment; filename="{filename}"')
        self.end_headers()
        return size

    def send_apk(self, full, filename):
        size = self.apk_headers(full, filename)
        with open(full, "rb") as f:
            shutil.copyfileobj(f, self.wfile, 64 * 1024)
        self.log_message("apk servi: %s (%d o)", filename, size)

    def make_cookie(self):
        expires = int(time.time()) + config.COOKIE_DAYS * 86400
        signature = hmac.new(config.ADMIN_TOKEN.encode(), f"{expires}".encode(), hashlib.sha256).hexdigest()[:32]
        return f"{expires}.{signature}"

    def cookie_valid(self, value):
        try:
            expires, signature = value.split(".", 1)
            if int(expires) < time.time():
                return False
        except (ValueError, AttributeError):
            return False
        expected = hmac.new(config.ADMIN_TOKEN.encode(), expires.encode(), hashlib.sha256).hexdigest()[:32]
        return hmac.compare_digest(signature, expected)

    def apk_authorized(self):
        # Dépôt public : ouvert sans code (choix explicite via APK_PUBLIC).
        if config.APK_PUBLIC:
            return True
        # Fail-closed : sans code configuré, rien ne s'ouvre. Sans cette garde,
        # une requête « ?code= » vide validerait une comparaison vide/vide.
        if not config.APK_CODE:
            return False
        # 1) le code passé en query (pratique pour un script)
        query = parse_qs(self.path.split("?", 1)[1]) if "?" in self.path else {}
        if query.get("code") and hmac.compare_digest(query["code"][0], config.APK_CODE):
            return True
        # 2) le cookie déposé par la page de connexion
        for part in (self.headers.get("Cookie") or "").split(";"):
            key, _, value = part.strip().partition("=")
            if key == config.COOKIE_NAME and self.cookie_valid(value):
                return True
        return False

    def require_apk_auth(self):
        if self.apk_authorized():
            return True
        if not config.APK_CODE:
            self.reply_html(503, render_login("Dépôt non configuré sur le serveur."))
            return False
        self.reply_html(200, render_login(""))
        return False

    def login(self):
        ip = self.client_ip()
        if config.APK_PUBLIC:
            # Dépôt ouvert : la page de connexion n'a plus de sens.
            self.reply_html(303, "", {"Location": "/apk/"})
            return
        if not config.APK_CODE:
            self.log_message("depot apk non configure (APK_CODE absent)")
            self.reply_html(200, render_login("Dépôt non configuré sur le serveur."))
            return

        with store.LOCK:
            record = LOGIN_TRIES.get(ip)
            if record and time.time() - record[1] > config.LOGIN_WINDOW_S:
                LOGIN_TRIES.pop(ip, None)
                record = None
            if record and record[0] >= config.LOGIN_MAX_TRIES:
                minutes = int(config.LOGIN_WINDOW_S / 60)
                self.log_message("code d'acces bloque (trop d'essais)")
                self.reply_html(429, render_login(f"Trop d'essais. Réessaie dans {minutes} minutes."))
                return

        try:
            length = int(self.headers.get("Content-Length", 0))
            form = parse_qs(self.rfile.read(length).decode("utf-8", "replace"))
        except ValueError:
            form = {}
        code = (form.get("code") or [""])[0].strip()

        if not code or not hmac.compare_digest(code, config.APK_CODE):
            with store.LOCK:
                record = LOGIN_TRIES.get(ip)
                if record:
                    record[0] += 1
                else:
                    LOGIN_TRIES[ip] = [1, time.time()]
                reste = config.LOGIN_MAX_TRIES - LOGIN_TRIES[ip][0]
            self.log_message(f"code d'acces refuse (reste {max(reste, 0)} essais)")
            message = "Code incorrect, réessaie."
            if reste <= 3:
                message = f"Code incorrect. Encore {max(reste, 0)} essai(s) avant blocage."
            self.reply_html(200, render_login(message))
            return

        with store.LOCK:
            LOGIN_TRIES.pop(ip, None)
        self.log_message("depot apk deverrouille")
        self.reply_html(303, "", {
            "Location": "/apk/",
            "Set-Cookie": f"{config.COOKIE_NAME}={self.make_cookie()}; Path=/apk; "
                          f"Max-Age={config.COOKIE_DAYS * 86400}; HttpOnly; Secure; SameSite=Lax",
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
        if length <= 0 or length > config.MAX_APK_BYTES:
            self.reply(400, {"error": f"taille invalide (max {config.MAX_APK_BYTES // 1024 // 1024} Mo)"})
            return

        os.makedirs(config.APK_DIR, exist_ok=True)
        target = os.path.join(config.APK_DIR, name)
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
            "project": self.header_utf8("X-Project", config.APP_NAME)[:40],
            "version": self.header_utf8("X-Version")[:40],
            "size": length,
            "uploadedAt": iso(now()),
            "sha256": digest.hexdigest(),
            "note": self.header_utf8("X-Note")[:200],
        }
        with store.LOCK:
            try:
                with open(config.APK_INDEX, encoding="utf-8") as f:
                    meta = json.load(f)
            except (OSError, ValueError):
                meta = {}
            meta[name] = entry
            save_json(config.APK_INDEX, meta)

        self.log_message(f"apk depose: {name} ({length} o)")
        prune_apks()
        self.reply(201, {"ok": True, "file": name, "url": f"{apk_base(self)}/apk/{name}", "sha256": entry["sha256"]})
