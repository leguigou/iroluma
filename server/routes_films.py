"""/adminluma/pellicules/ : liste et éditeur des cadres et pellicules du moment, et ce que les téléphones en lisent. Chaque `get_`/`post_` rend True si la demande était pour lui."""
import hashlib
import html
import json
import os
import sqlite3
from base64 import b64encode
from datetime import datetime
from urllib.parse import parse_qs

import config
import store
from film_doc import DISPLAYS, FRAMES, LANGUAGES, LOOK, MAX_CELLS, MAX_DOC, MAX_IMAGE, SHAPES, SOUNDS, Wrong
from formats import film_day
from qr import qr_png
from routes_admin import admin_page, render_admin_login

FILM_STATES = {"draft": "Brouillon", "on": "Actif", "off": "Suspendu"}
FILM_STYLE = """
.season{align-items:flex-start} .season small{margin-top:2px} .film{width:74px;height:112px;object-fit:contain;flex:none} .chip{display:flex;flex-direction:column;justify-content:flex-end;gap:5px;padding-bottom:16px;border-radius:8px;border-block:10px solid #111;box-shadow:inset 0 0 0 1px rgba(0,0,0,.4)} .chip i{height:6px}
.acts{display:flex;flex-wrap:wrap;gap:8px;margin-top:10px} .acts .key{min-height:46px;padding:8px 14px;font-size:16px} details summary{cursor:pointer;min-height:46px;display:flex;align-items:center;padding:0 8px;color:#f0c79a} .warn{color:#8d0f0a}
.models{display:grid;grid-template-columns:repeat(auto-fill,minmax(104px,1fr));gap:10px} .model button{width:100%;padding:12px 6px;border-radius:10px;border:1px solid #5b4636;background:#0e0a07;color:#fff6e6;font:600 16px Barlow,system-ui,sans-serif;cursor:pointer;display:grid;gap:8px;justify-items:center} .model button:hover{border-color:#f2992e} .model button:focus-visible{outline:3px solid #f2992e}
.trial{margin:14px 0 20px;padding:4px 14px;border:1px solid #5b4636;border-radius:10px} .trial[open]{padding-bottom:14px} .trial .key{width:100%} .trial .open{margin:0 0 18px}
.tier{flex-wrap:wrap} .hide .check{font-size:16px} .hide{margin:0 0 10px}
"""


def shipped_films():
    """Pellicules livrées avec l'application, copiées par tools/gen_site_films.py."""
    with open(os.path.join(config.SITE_DIR, "assets", "pellicules.json"), encoding="utf-8") as f:
        return json.load(f)


def film_picture(cartridge, where):
    """Vignette : la cartouche peinte si elle existe, sinon ses couleurs."""
    art = cartridge["art"].get("en")
    if art and not cartridge["label"]:
        return f'<img class="film" src="{where}/{art}" alt="">'
    return f'<span class="film chip" style="background:{cartridge["base"]};color:{cartridge["ink"]}">{"".join(f"<i style=background:{s}></i>" for s in cartridge["stripes"])}</span>'


def render_films(message="", error=""):
    with store.LOCK:
        films, settings, trial = store.FILMS.every(), store.FILMS.settings(), store.FILMS.trial_code()
    image = "data:image/png;base64," + b64encode(qr_png(f"{config.BASE_URL or 'https://iroluma.deloffre.fr'}/t/#{trial}")).decode()
    today = datetime.now().date().isoformat()

    def button(action, key, label, extra="", style="plate"):
        return f'<form method="post" action="{config.FILMS_PATH}/{action}"><input type="hidden" name="id" value="{html.escape(key)}">{extra}<button class="key {style}" type="submit">{label}</button></form>'

    def row(it):
        doc, key = it["doc"], it["id"]
        on = it["state"] == "on"
        turn = button("state", key, "Suspendre" if on else "Activer", f'<input type="hidden" name="state" value="{"off" if on else "on"}">')
        cards, beta = ", ".join(SHAPES[c["shape"]] for c in doc["cards"]), doc.get("audience")
        # Avec une carte ou un papier, l'application le range dans l'onglet Cadre.
        kind = "Cadre" if doc["cards"] or doc["frame"] else "Pellicule"
        return f"""<li class="season">{film_picture(doc["cartridge"], "/apk/films")}<div><b>{html.escape(doc["names"].get("fr") or doc["names"]["en"])}</b>
<small>{"Remis aux testeurs à la fin de leur période" if beta else f"Du {film_day(doc['from'])} au {film_day(doc['until'])}"}</small>
<small>{kind} · {FILM_STATES[it["state"]].lower()} · {"Premium" if doc["premium"] else "gratuit"}{f" · cartes {cards}" if cards else ""}</small>
<div class="acts"><a class="key plate" href="{config.FILMS_PATH}/editer?id={html.escape(key)}">Modifier</a>{turn}{"" if beta else button("duplicate", key, "Refaire l'an prochain")}
<details><summary>Supprimer</summary>{button("delete", key, "Supprimer pour toujours", style="plate warn")}</details></div></div></li>"""
    reserved = [f for f in films if f["doc"].get("audience")]
    films = [f for f in films if not f["doc"].get("audience")]
    groups = [("En ce moment", [f for f in films if f["state"] == "on" and f["first"] <= today <= f["last"]]), ("À venir", [f for f in films if f["state"] == "on" and f["first"] > today]),
              ("Brouillons et suspendus", [f for f in films if f["state"] != "on" and f["last"] >= today]), ("Terminés", [f for f in reversed(films) if f["last"] < today]), ("Réservés aux bêta-testeurs", reserved)]
    lists = "".join(f'<h2>{title}</h2><ul>{"".join(map(row, found))}</ul>' for title, found in groups if found) or '<p class="sub">Rien pour le moment. Partez d\'un modèle, ou d\'une page blanche.</p>'
    models = "".join(f"""<form method="post" action="{config.FILMS_PATH}/model" class="model"><input type="hidden" name="id" value="{html.escape(m["id"])}">
<button type="submit">{film_picture(m["doc"]["cartridge"], "/assets/modeles")}<span>{html.escape(m["doc"]["names"].get("fr") or m["doc"]["names"]["en"])}</span></button></form>""" for m in store.FILMS.model_list() if not m["doc"].get("audience"))
    hidden = "".join(f"""<label class="check"><input type="checkbox" name="hide_{html.escape(p["id"])}" value="1"{" checked" if p["id"] in settings["hidden"] else ""}> {html.escape(p["name"])} {html.escape(p.get("speed", ""))}</label>"""
                     for p in shipped_films() if p["id"] not in ("original", "soleil-200"))
    return admin_page(f"""<h1>Cadres et pellicules du moment</h1>
<p class="sub">Ils apparaissent dans l'application à leur date et s'en vont tout seuls, sans mise à jour. Avec une carte, c'est un cadre : chacun y met la pellicule de son choix. Sans carte, c'est une pellicule, pour la photo et la vidéo.</p>
<p class="msg{'' if error else ' ok'}" role="alert">{html.escape(error or message)}</p>
<a class="key red" href="{config.FILMS_PATH}/editer">Créer un cadre ou une pellicule</a>
<details class="trial"><summary>Tout voir sur mon téléphone</summary>
<p class="sub">Visez ce QR Code avec IROLUMA, ou touchez le bouton si cette page est ouverte sur le téléphone. Il montre alors tous les cadres et toutes les pellicules, brouillons et modèles compris, sans tenir compte des dates, les derniers modifiés en premier. Les autres téléphones ne changent pas.</p>
<div class="print"><img src="{image}" alt="QR Code du mode essai"><p>À garder pour vous : il montre vos brouillons à qui le filme.</p></div>
<a class="key red open" href="/t/#{trial}">Ouvrir sur ce téléphone</a>
<p class="sub">Pour en sortir : Paramètres de l'application, « Mode essai ».</p>
{button("trial", "", "Changer ce QR Code")}</details>
{lists}
{f'<h2>Partir d&rsquo;un modèle</h2><div class="models">{models}</div>' if models else ""}
<h2>Réglages</h2>
<form method="post" action="{config.FILMS_PATH}/settings">
<div class="tier"><span>Envoyer aux téléphones</span><input class="text" type="number" name="lead" min="0" max="60" value="{settings["lead"]}" aria-label="Jours d'avance"><span>jours à l'avance</span></div>
<p class="sub">Ainsi, un téléphone sans réseau le jour dit montre quand même le cadre. Une personne curieuse peut aussi le découvrir dans la liste publique dès ce moment.</p>
<details class="hide"><summary>Masquer des pellicules et des cadres livrés avec l'application</summary><p class="sub">Ils disparaissent du choix au prochain démarrage de chaque téléphone connecté. Les photos déjà prises ne changent pas. Original et Soleil restent toujours.</p>{hidden}</details>
<button class="key red" type="submit">Enregistrer les réglages</button></form>""", f'<a href="{config.ADMIN_PATH}/">QR Codes</a><a href="{config.REFERRAL_PATH}/">Parrainage</a>', FILM_STYLE)


def render_film_editor(it):
    """Coquille de l'éditeur : tout se passe dans /assets/pellicules.js, avec les données ci-dessous."""
    mark = hashlib.sha256()
    for name in ("pellicules.js", "pellicules.css", "rendu.js", "moteur.json"):
        with open(os.path.join(config.SITE_DIR, "assets", name), "rb") as f:
            mark.update(f.read())
    version = mark.hexdigest()[:12]
    data = {"id": it["id"] if it else "", "state": it["state"] if it else "draft", "doc": it["doc"] if it else None, "path": config.FILMS_PATH, "look": LOOK, "languages": LANGUAGES, "shapes": SHAPES,
            "frames": FRAMES, "sounds": SOUNDS, "displays": DISPLAYS, "maxCells": MAX_CELLS, "version": version, "shipped": shipped_films()}
    # « < » échappé : aucune donnée ne peut refermer la balise.
    packed = json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")
    return admin_page(f"""<div id="app"><h1>Cadre ou pellicule du moment</h1><noscript><p class="msg">Cette page a besoin de JavaScript.</p></noscript></div>
<script type="application/json" id="data">{packed}</script><script src="/assets/rendu.js?v={version}"></script><script src="/assets/pellicules.js?v={version}"></script>""", (f'<a href="{config.BETA_PATH}/">Bêta-test</a>' if it and it["doc"].get("audience") else "") + f'<a href="{config.FILMS_PATH}/">Tous les cadres et pellicules</a>', '', '<link rel="stylesheet" href="/assets/pellicules.css?v=' + version + '">')


class FilmRoutes:
    """Pellicules du moment."""
    def get_films(self, raw_path, path, query):
        if path in (config.FILMS_PATH, f"{config.FILMS_PATH}/editer"):
            if self.admin_authorized():
                self.films_admin(path == config.FILMS_PATH, parse_qs(query).get("id", [""])[0])
            else:
                self.reply_admin(303, "", {"Location": f"{config.ADMIN_PATH}/"})
        elif path == "/apk/films.json":
            # Publiques, comme la dernière version. Rien n'y identifie personne.
            try:
                with store.LOCK:
                    self.reply(200, store.FILMS.catalog(datetime.now().date()))
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
        elif path == "/apk/trial.json":
            # Mode essai : le code vient du QR Code de l'administration, dans un en-tête pour ne pas finir dans les journaux.
            try:
                with store.LOCK:
                    found = store.FILMS.trial(self.headers.get("X-Iroluma-Trial", ""))
                self.reply(200 if found else 403, found or {"error": "code d'essai inconnu"})
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
        elif path.startswith("/apk/films/"):
            full = store.FILMS.picture(path[len("/apk/films/"):])
            if full:
                # Le nom est l'empreinte du contenu : il ne changera jamais.
                self.send_static(full, "public, max-age=31536000, immutable")
            else:
                self.reply(404, {"error": "image inconnue"})
        else:
            return False
        return True

    def post_films(self, path):
        if not path.startswith(f"{config.FILMS_PATH}/"):
            return False
        action = path[len(config.FILMS_PATH) + 1:]
        sent = action in ("save", "image")
        if not self.admin_authorized():
            if sent:
                self.close_connection = True
                self.reply(403, {"error": "Session expirée : reconnectez-vous dans un autre onglet, puis réessayez."})
            else:
                self.expired()
        elif sent:
            self.films_send(action)
        elif action in ("state", "duplicate", "delete", "model", "settings", "trial"):
            self.films_action(action)
        else:
            self.reply(404, {"error": "route inconnue"})
        return True

    def films_admin(self, listing, key):
        try:
            if listing:
                self.reply_admin(200, render_films())
                return
            with store.LOCK:
                it = store.FILMS.get(key) if key else None
            if key and it is None:
                self.reply_admin(404, render_films(error="Ce cadre ou cette pellicule a été supprimé."))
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
        body = self.read_body(limit)
        if body is None:
            self.reply(413, {"error": "Envoi vide ou trop lourd : 6 Mo au plus par image."})
            return
        try:
            if action == "image":
                with store.LOCK:
                    self.reply(200, store.FILMS.add_image(body))
                return
            asked = json.loads(body)
            if not isinstance(asked, dict) or not isinstance(asked.get("id", ""), str):
                raise Wrong("Demande illisible.")
            with store.LOCK:
                key = store.FILMS.save(asked.get("id", ""), asked.get("doc"), asked.get("state"))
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
            with store.LOCK:
                if action == "state":
                    on = form.get("state") == "on"
                    done = store.FILMS.set_state(key, "on" if on else "off")
                    said = "Activé : les téléphones le recevront à leur prochaine ouverture." if on else "Suspendu : il disparaîtra de chaque téléphone à sa prochaine ouverture avec internet."
                elif action == "delete":
                    done, said = store.FILMS.delete(key), "Supprimé."
                elif action == "duplicate":
                    done, said = store.FILMS.duplicate(key), "Copie créée en brouillon, un an plus tard. Vérifiez ses dates et ses textes."
                elif action == "model":
                    done, said = store.FILMS.from_model(key), "Modèle ajouté en brouillon. Choisissez ses dates, puis activez-le."
                elif action == "trial":
                    store.FILMS.trial_code(renew=True)
                    done, said = True, "Nouveau QR Code d'essai : les téléphones qui avaient l'ancien quittent le mode essai à leur prochaine ouverture."
                else:
                    store.FILMS.set_settings(int(form.get("lead") or 0), [k[5:] for k in form if k.startswith("hide_")], {p["id"] for p in shipped_films()})
                    done, said = True, "Réglages enregistrés."
            self.log_message("pellicules : %s %s", action, key)
            self.reply_admin(200 if done else 404, render_films(said) if done else render_films(error="Déjà supprimé."))
        except Wrong as error:
            self.reply_admin(400, render_films(error=str(error)))
        except (OSError, ValueError, sqlite3.Error):
            self.films_broken()
