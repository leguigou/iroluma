"""Bêta-test : demandes des téléphones inscrits sous /apk/beta/, et /adminluma/beta/. Chaque `get_`/`post_` rend True si la demande était pour lui."""
import re
import sqlite3
from datetime import datetime
from urllib.parse import parse_qs

import beta_pages as pages
import config
import store
from beta import Wrong, missing
from routes_admin import DEVICE, TOKEN, render_admin_login
from store import digest_of, too_many
from tickets import KINDS, STATES

# Un envoi porte au plus quelques messages et quelques pannes ; le reste attend le suivant.
MAX_SYNC = 256 * 1024
MAX_TICKET_FORM = 32 * 1024
# Par adresse et en mémoire seulement : deviner un code de 160 bits est hors de portée, le frein protège le serveur.
JOINS_PER_DAY = 60
TIDIED = {"day": None}


def tidy():
    """Une fois par jour, l'usage et les pannes trop anciens s'effacent. Sous LOCK."""
    today = datetime.now().date()
    if TIDIED["day"] != today:
        TIDIED["day"] = today
        store.BETA.clean_up()


class BetaRoutes:
    """Bêta-test et messages des testeurs."""
    def get_beta(self, raw_path, path, query):
        if path != config.BETA_PATH and not path.startswith(f"{config.BETA_PATH}/"):
            return False
        if not self.admin_authorized():
            self.reply_admin(303, "", {"Location": f"{config.ADMIN_PATH}/"})
            return True
        asked = {k: v[0][:80] for k, v in parse_qs(query).items()}
        name, key = path[len(config.BETA_PATH) + 1:], asked.get("id", "")
        try:
            with store.LOCK:
                tidy()
                if name == "a-traiter.txt":
                    self.beta_text(pages.todo_text(store.TICKETS))
                    return True
                found = self.beta_page(name, key, asked)
                # Lien d'hier vers un ticket ou un téléphone supprimé : la liste, avec une phrase.
                self.reply_admin(200 if found else 404, found or pages.render_period(store.BETA, store.TICKETS, store.FILMS, error="Cette page n'existe plus."))
        except (OSError, ValueError, sqlite3.Error) as error:
            self.beta_broken(error)
        return True

    @staticmethod
    def beta_page(name, key, asked):
        counts = store.TICKETS.counts()
        if name == "":
            return pages.render_past(store.BETA, store.TICKETS, store.FILMS, asked["periode"]) if "periode" in asked else pages.render_period(store.BETA, store.TICKETS, store.FILMS)
        if name == "messages":
            state, kind = asked.get("etat", "open"), asked.get("type", "")
            return pages.render_tickets(store.TICKETS, counts, state if state in STATES or state == "open" else "", kind if kind in KINDS else "")
        if name == "ticket":
            return pages.render_ticket(store.TICKETS, counts, int(key)) if re.fullmatch(r"[0-9]{1,9}", key) else None
        if name == "telephone":
            return pages.render_phone(store.BETA, store.TICKETS, counts, key)
        if name == "pannes":
            return pages.render_troubles(store.BETA, counts)
        return pages.render_trouble(store.BETA, counts, key) if name == "panne" else None

    def beta_text(self, text):
        body = text.encode()
        self.send_response(200)
        for key, value in (("Content-Type", "text/plain; charset=utf-8"), ("Cache-Control", "no-store"), ("X-Content-Type-Options", "nosniff"), ("Content-Length", str(len(body)))):
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(body)

    def beta_broken(self, error):
        self.log_message("beta illisible : %s", type(error).__name__)
        self.reply_admin(503, render_admin_login("Le bêta-test est illisible sur le serveur. Rien n'a été modifié."))

    def post_beta(self, path):
        parent, _, action = path.rpartition("/")
        if parent == "/apk/beta" and action in ("join", "sync", "leave", "gift"):
            self.beta_phone(action)
        elif parent == config.BETA_PATH:
            if self.admin_authorized():
                self.beta_action(action)
            else:
                self.expired()
        else:
            return False
        return True

    def beta_phone(self, action):
        """Ce que demande l'application. Le contenu d'un envoi n'apparaît jamais dans le journal."""
        data = self.read_json(MAX_SYNC)
        try:
            valid = bool(TOKEN.fullmatch(data["key"]) and (action != "join" or TOKEN.fullmatch(data["code"]) and DEVICE.fullmatch(data["device"])))
        except (KeyError, TypeError):
            valid = False
        if not valid:
            self.invalid()
            return
        try:
            with store.LOCK:
                tidy()
                status, answer = self.beta_answer(action, data)
        except (OSError, ValueError, sqlite3.Error) as error:
            self.log_message("beta indisponible : %s", type(error).__name__)
            status, answer = 503, {"error": "indisponible"}
        self.log_message("beta %s : %d", action, status)
        self.reply(status, answer)

    def beta_answer(self, action, data):
        if action == "join":
            if too_many((digest_of(self.client_ip()), "beta"), JOINS_PER_DAY):
                return 429, {"error": "trop de demandes"}
            return store.BETA.join(data["code"], data["key"], data["device"], data.get("name"), data.get("about"))
        if action == "leave":
            phone = store.BETA.leave(data["key"])
            if phone:
                store.TICKETS.forget(phone)
            return 200, {}
        if action == "gift":
            return self.beta_gift(data["key"])
        status, answer, phone = store.BETA.sync(data["key"], data.get("about"), data.get("days"), data.get("errors"))
        if status == 200:
            answer = {**answer, "tickets": store.TICKETS.receive(phone, data.get("tickets"))}
        return status, answer

    @staticmethod
    def beta_gift(key):
        """Le cadre de remerciement. 202 : période en cours ou cadre pas encore prêt ; 404 : rien pour ce téléphone, il ne demandera plus."""
        status, phone = store.BETA.finished(key)
        if status != 200:
            return status, {}
        if any(missing(phone["days"], store.TICKETS.told().get(phone["id"], 0))):
            return 404, {}
        found = store.FILMS.gift(phone["frame"])
        if found:
            store.BETA.give(phone["id"])
        return (200, found) if found else (202, {})

    def beta_frame(self, model, period):
        """Prépare le cadre d'une période à partir d'un modèle, puis ouvre l'éditeur : c'est lui qui peint les mots."""
        p = next((x for x in store.BETA.periods() if str(x["id"]) == period), None)
        if not p or model not in {m["id"] for m in store.FILMS.beta_models()}:
            return False
        made = store.FILMS.from_model(model, period=p["name"], year=p["first"][:4])
        store.BETA.set_frame(p["id"], made)
        self.reply_admin(303, "", {"Location": f"{config.FILMS_PATH}/editer?id={made}"})
        return True

    def beta_action(self, action):
        form = self.read_form(MAX_TICKET_FORM)
        key = form.get("id", "")
        number = int(key) if re.fullmatch(r"[0-9]{1,9}", key) else 0
        beta, tickets = store.BETA, store.TICKETS
        period = (form.get("name", ""), form.get("first", ""), form.get("last", ""), form.get("premium") == "1")
        gone = "Déjà supprimé ou terminé."
        try:
            with store.LOCK:
                message = error = ""
                text = None
                if action in ("open", "change", "renew", "close"):
                    try:
                        done = {"open": lambda: beta.open(*period) or True, "change": lambda: beta.change(*period), "renew": beta.renew, "close": beta.close}[action]()
                        message = {"open": "Période ouverte. Le QR Code est prêt.", "change": "Période modifiée : les testeurs le sauront à leur prochaine ouverture.",
                                   "renew": "Nouveau QR Code : l'ancien n'inscrit plus personne.", "close": "Période clôturée : tout le monde redevient comme avant."}[action] if done else ""
                        error = "" if done else gone
                    except Wrong as refused:
                        error = str(refused)
                elif action in ("exclude", "readmit"):
                    if beta.exclude(key, action == "exclude"):
                        text = pages.render_phone(beta, tickets, tickets.counts(), key, "Exclu : il redevient comme les autres à sa prochaine ouverture avec internet." if action == "exclude"
                                                  else "Réadmis. S'il avait déjà quitté le bêta-test, il doit filmer à nouveau le QR Code.")
                elif action == "forget":
                    message = "Ses données sont effacées. Ses messages restent, sans son nom." if beta.delete(key) else ""
                    tickets.forget(key)
                elif action == "frame":
                    if self.beta_frame(key, form.get("period", "")):
                        return
                elif action == "create":
                    made = tickets.create(form.get("kind"), form.get("subject"), form.get("message"))
                    text = pages.render_ticket(tickets, tickets.counts(), made, "Ticket ajouté.") if made else pages.render_tickets(tickets, tickets.counts(), error="Donnez un objet au ticket.")
                elif action == "update":
                    if tickets.update(number, form.get("state"), form.get("kind"), form.get("fixed"), form.get("note")):
                        text = pages.render_ticket(tickets, tickets.counts(), number, "Enregistré.")
                elif action == "delete":
                    if tickets.delete(number):
                        text = pages.render_tickets(tickets, tickets.counts(), message="Ticket supprimé.")
                elif action == "from-trouble":
                    made = self.beta_ticket(key)
                    if made:
                        text = pages.render_ticket(tickets, tickets.counts(), made, "Ticket créé depuis la panne.")
                else:
                    self.reply(404, {"error": "route inconnue"})
                    return
                if not text:
                    error = error or ("" if message else gone)
                    text = pages.render_period(beta, tickets, store.FILMS, message, error)
            self.log_message("beta administration : %s", action)
            self.reply_admin(400 if error else 200, text)
        except (OSError, ValueError, sqlite3.Error) as broken:
            self.beta_broken(broken)

    @staticmethod
    def beta_ticket(sign):
        """Un ticket pour une panne ; le même si elle en a déjà un."""
        t = store.BETA.trouble(sign)
        if not t:
            return None
        if t["ticket"] and store.TICKETS.get(t["ticket"]):
            return t["ticket"]
        sample = t["samples"][0]
        made = store.TICKETS.create("bug", t["title"], f"{pages.TROUBLES[t['kind']]}, {t['times']} fois sur {pages.many(t['phones'], 'téléphone')}, versions {t['versions']}.\n\n{sample['detail'][:1500]}")
        store.BETA.attach(sign, made)
        return made
