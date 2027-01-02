"""/adminluma/ : mot de passe, QR Codes Premium, et /apk/redeem qui les valide. Chaque `get_`/`post_` rend True si la demande était pour lui."""
import hashlib
import hmac
import html
import re
import sqlite3
import time
from base64 import b64encode
from datetime import datetime, timezone
from urllib.parse import parse_qs, urlencode

import config
import store
from formats import duration, fr_when
from qr import qr_png
from store import create_unlock, iso, redeem
from unlocks import FOREVER, LIFETIME

TOKEN = re.compile(r"[A-Za-z0-9_-]{27}")
DEVICE = re.compile(r"[0-9a-f]{32}")
ADMIN_TRIES = {}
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
<meta name="robots" content="noindex,nofollow"><title>Administration — {html.escape(config.APP_NAME)}</title><style>{ADMIN_STYLE}{style}</style>{head}</head>
<body><main><header class="plate"><span class="screw"></span><img src="/assets/logo.svg" alt="{html.escape(config.APP_NAME)}"><span class="screw"></span></header>
<div class="inside">{body}</div>
<div class="plate foot"><a href="/">Retour au site</a>{out}</div></main></body></html>"""


def render_admin_login(error=""):
    return admin_page(f"""<h1>Administration</h1>
<p class="sub">Entrez le mot de passe pour créer des QR Codes.</p>
<form method="post" action="{config.ADMIN_PATH}/login">
  <input class="text" name="code" type="password" placeholder="Mot de passe" aria-label="Mot de passe" autofocus autocomplete="current-password">
  <button class="key red" type="submit">Entrer</button>
</form>
<p class="msg" role="alert">{html.escape(error)}</p>""")


def render_admin(message="", error="", fresh=None, search="", page=1):
    with store.LOCK:
        found = store.UNLOCKS.page(int(time.time()), search, page)
    rows = []
    for it in found["rows"]:
        until = it["until"]
        if until:
            end = fr_when(iso(datetime.fromtimestamp(until, timezone.utc)))
            state = "Utilisé, actif à vie" if until >= FOREVER else ("Terminé le " if until <= time.time() else "Utilisé, actif jusqu'au ") + end
        else:
            state = f"Pas encore utilisé, créé le {fr_when(it['at'])}"
        action, label = ("forget", "Effacer le nom") if until else ("cancel", "Annuler")
        cancel = "" if until and not it["name"] and not it["device"] else f"""<form method="post" action="{config.ADMIN_PATH}/{action}"><input type="hidden" name="id" value="{html.escape(it["id"])}">
<button class="key plate" type="submit">{label}</button></form>"""
        rows.append(f"""<li><div><b>{duration(it["months"]).capitalize()}</b> · {html.escape(it["name"] or "sans nom")}<small>{html.escape(state)}</small></div>{cancel}</li>""")
    body = f'<ul>{"".join(rows)}</ul>' if rows else f'<p class="sub">{"Aucun QR Code ne porte ce pense-bête." if search else "Aucun QR Code pour le moment."}</p>'

    def link(number, text):
        return f'<a class="key plate" href="{config.ADMIN_PATH}/?{html.escape(urlencode({"q": search, "page": number}))}">{text}</a>' if 1 <= number <= found["pages"] else "<span></span>"
    if found["pages"] > 1:
        body += f"""<nav class="pages" aria-label="Pages">{link(found["page"] - 1, "Plus récents")}<span>{found["page"]} / {found["pages"]}</span>{link(found["page"] + 1, "Plus anciens")}</nav>"""
    # La recherche n'apparaît que lorsqu'elle sert.
    if search or found["pages"] > 1:
        body = f"""<form class="find" method="get" action="{config.ADMIN_PATH}/"><input class="text" type="search" name="q" value="{html.escape(search)}" placeholder="Pense-bête" aria-label="Chercher un pense-bête" maxlength="40"><button class="key plate" type="submit">Chercher</button></form>""" + body
    if found["waiting"] or found["active"] or found["ended"]:
        body = f"""<p class="sub">{found["waiting"]} en attente · {found["active"]} en cours · {found["ended"]} terminés</p>""" + body
    code = ""
    if fresh:
        token, months = fresh
        image = "data:image/png;base64," + b64encode(qr_png(f"{config.BASE_URL or 'https://iroluma.deloffre.fr'}/u/#{token}")).decode()
        code = f"""<div class="print"><img src="{image}" alt="QR Code valable {duration(months)}, à usage unique">
<p>{"Premium à vie" if months == LIFETIME else duration(months) + " à partir du moment où il est filmé"}, sur un seul téléphone.</p>
<p><strong>Il ne sera plus affiché : enregistrez l'image maintenant.</strong></p>
<a class="key red" href="{image}" download="iroluma-{"a-vie" if months == LIFETIME else f"{months}-mois"}.png">Enregistrer l'image</a></div>"""
    options = "".join(f'<label class="month"><input type="radio" name="months" value="{m}"{" checked" if m == 1 else ""} required><span class="plate">{duration(m).capitalize()}</span></label>' for m in config.UNLOCK_MONTHS)
    return admin_page(f"""<h1>Offrir Premium</h1>
<p class="sub">Créez un QR Code à usage unique, puis visez-le avec IROLUMA : tout Premium s'ouvre pour la durée choisie.</p>
{code}<form method="post" action="{config.ADMIN_PATH}/create">
  <fieldset class="months"><legend>Durée</legend>{options}</fieldset>
  <input class="text" name="name" placeholder="Pense-bête (facultatif)" aria-label="Pense-bête" maxlength="40" autocomplete="off">
  <button class="key red" type="submit">Créer le QR Code</button>
</form>
<p class="msg{'' if error else ' ok'}" role="alert">{html.escape(error or message)}</p>
<h2>QR Codes créés</h2>
{body}""", f'<a href="{config.FILMS_PATH}/">Cadres et pellicules</a><a href="{config.BETA_PATH}/">Bêta-test</a><a href="{config.REFERRAL_PATH}/">Parrainage</a><a href="{config.ADMIN_PATH}/logout">Se déconnecter</a>')


class AdminRoutes:
    """Administration et codes Premium."""
    def get_admin(self, raw_path, path, query):
        if raw_path == config.ADMIN_PATH:
            self.reply_admin(308, "", {"Location": f"{config.ADMIN_PATH}/"})
        elif path == f"{config.ADMIN_PATH}/logout":
            self.reply_admin(303, "", {
                "Location": f"{config.ADMIN_PATH}/",
                "Set-Cookie": f"{config.ADMIN_COOKIE}=; Path={config.ADMIN_PATH}; Max-Age=0; HttpOnly; Secure; SameSite=Strict",
            })
        elif path == config.ADMIN_PATH:
            if self.admin_authorized():
                try:
                    asked = parse_qs(query)
                    number = asked.get("page", ["1"])[0]
                    self.reply_admin(200, render_admin(search=asked.get("q", [""])[0].strip()[:40], page=int(number) if re.fullmatch(r"[0-9]{1,6}", number) else 1))
                except (OSError, ValueError, sqlite3.Error):
                    self.unreadable()
            else:
                self.reply_admin(200, render_admin_login("" if config.UNLOCK_CODE else "Administration non configurée sur le serveur."))
        else:
            return False
        return True

    def post_admin(self, path):
        if path == f"{config.ADMIN_PATH}/login":
            self.admin_login()
        elif path == "/apk/redeem":
            self.redeem_code()
        elif path in (f"{config.ADMIN_PATH}/create", f"{config.ADMIN_PATH}/cancel", f"{config.ADMIN_PATH}/forget"):
            if self.admin_authorized():
                self.admin_action(path.rsplit("/", 1)[1])
            else:
                self.expired()
        else:
            return False
        return True

    def expired(self):
        self.close_connection = True
        self.reply_admin(403, render_admin_login("Session expirée, reconnectez-vous."))

    def redeem_code(self):
        data = self.read_json()
        try:
            token, device, phone = data["code"], data["device"], data.get("phone")
            valid = bool(TOKEN.fullmatch(token) and DEVICE.fullmatch(device) and (phone is None or DEVICE.fullmatch(phone)))
        except (KeyError, TypeError):
            valid = False
        if not valid:
            self.invalid()
            return
        try:
            status, answer = redeem(token, device, phone)
        except (OSError, ValueError, sqlite3.Error):
            self.log_message("codes illisibles : unlocks.db ou unlocks.json")
            status, answer = 503, {"error": "indisponible"}
        self.log_message("qr code presente : %d", status)
        self.reply(status, answer)

    @staticmethod
    def admin_signature(expires):
        # Préfixe distinct : le cookie des visiteurs du dépôt n'ouvre pas l'administration.
        return hmac.new(f"admin:{config.UNLOCK_CODE}".encode(), f"admin:{expires}".encode(), hashlib.sha256).hexdigest()

    def admin_authorized(self):
        if not config.UNLOCK_CODE:
            return False
        for part in (self.headers.get("Cookie") or "").split(";"):
            key, _, value = part.strip().partition("=")
            expires, _, signature = value.partition(".")
            if key == config.ADMIN_COOKIE and expires.isascii() and expires.isdigit() and int(expires) > time.time() \
                    and hmac.compare_digest(signature.encode("utf-8", "replace"), self.admin_signature(expires).encode()):
                return True
        return False

    def reply_admin(self, code, text, headers=None):
        self.reply_html(code, text, {
            "X-Frame-Options": "DENY", "Referrer-Policy": "no-referrer",
            "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; font-src 'self'; form-action 'self'; frame-ancestors 'none'",
            **(headers or {}),
        })

    def admin_login(self):
        if not config.UNLOCK_CODE:
            self.reply_admin(503, render_admin_login("Administration non configurée sur le serveur."))
            return
        ip = self.client_ip()
        given = self.read_form().get("code", "")
        # Compté avant de comparer : des essais simultanés ne passent pas entre les mailles.
        with store.LOCK:
            record = ADMIN_TRIES.get(ip)
            if not record or time.time() - record[1] > config.LOGIN_WINDOW_S:
                record = ADMIN_TRIES[ip] = [0, time.time()]
            record[0] += 1
            blocked = record[0] > config.LOGIN_MAX_TRIES
        if blocked:
            self.log_message("administration bloquee (trop d'essais)")
            self.reply_admin(429, render_admin_login(f"Trop d'essais. Réessayez dans {config.LOGIN_WINDOW_S // 60} minutes."))
            return
        if not hmac.compare_digest(given.encode(), config.UNLOCK_CODE.encode()):
            self.log_message("administration refusee")
            self.reply_admin(403, render_admin_login("Mot de passe incorrect."))
            return
        with store.LOCK:
            ADMIN_TRIES.pop(ip, None)
        expires = str(int(time.time()) + config.ADMIN_HOURS * 3600)
        self.reply_admin(303, "", {
            "Location": f"{config.ADMIN_PATH}/",
            "Set-Cookie": f"{config.ADMIN_COOKIE}={expires}.{self.admin_signature(expires)}; Path={config.ADMIN_PATH}; "
                          f"Max-Age={config.ADMIN_HOURS * 3600}; HttpOnly; Secure; SameSite=Strict",
        })

    def admin_action(self, action):
        form = self.read_form()
        try:
            if action == "create":
                months = form.get("months", "")
                if months not in map(str, config.UNLOCK_MONTHS):
                    self.reply_admin(400, render_admin(error="Choisissez une durée."))
                    return
                token = create_unlock(int(months), form.get("name", ""))
                self.log_message("qr code cree (%s)", duration(int(months)))
                self.reply_admin(200, render_admin(fresh=(token, int(months))))
                return
            if action == "forget":
                with store.LOCK:
                    known = store.UNLOCKS.forget(form.get("id", ""))
                self.reply_admin(200 if known else 409, render_admin("Nom et téléphone effacés. Premium continue jusqu'à sa fin.") if known else render_admin(error="Ce QR Code n'a pas encore été utilisé."))
                return
            with store.LOCK:
                waiting = store.UNLOCKS.cancel(form.get("id", ""))
            if waiting:
                self.log_message("qr code annule")
                self.reply_admin(200, render_admin("QR Code annulé : il ne fonctionnera plus."))
            else:
                self.reply_admin(409, render_admin(error="Ce QR Code a déjà été utilisé ou annulé."))
        except (OSError, ValueError, sqlite3.Error):
            self.unreadable()

    def unreadable(self):
        self.log_message("codes illisibles : unlocks.db ou unlocks.json")
        self.reply_admin(503, render_admin_login("La liste des codes est illisible sur le serveur. Rien n'a été modifié."))
