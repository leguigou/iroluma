"""Parrainage : demandes de l'application sous /apk/referral/, et /adminluma/parrains/. Chaque `get_`/`post_` rend True si la demande était pour lui."""
import html
import re
import sqlite3
import time

import config
import store
from referral import DAY, MAX_GUESTS, MAX_GUEST_DAYS, MAX_MONTHS
from routes_admin import DEVICE, TOKEN, admin_page, render_admin_login
from store import REFERRAL_TRIES, digest_of, too_many, unlocked_until

INVITE = re.compile(r"[A-Za-z0-9_-]{12}")
# Ce que chaque demande de l'application doit contenir, et la forme de chaque valeur.
NEEDS = {"open": ("key", "device"), "find": ("key", "device"), "move": ("key", "device"), "state": ("view",), "join": ("invite", "device"), "valid": ("device",)}
SHAPES = {"key": TOKEN, "view": TOKEN, "device": DEVICE, "invite": INVITE}
# Freins à la triche, par adresse et en mémoire seulement : aucune adresse n'est écrite.
GUESTS_PER_DAY = 5
OPENS_PER_DAY = 20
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
<form method="post" action="{config.REFERRAL_PATH}/{"unblock" if s["blocked"] else "block"}"><input type="hidden" name="id" value="{html.escape(s["invite"])}"><button class="key plate" type="submit">{"Débloquer" if s["blocked"] else "Bloquer"}</button></form></li>""" for s in report["top"])
    return admin_page(f"""<h1>Parrainage</h1>
<p class="sub">{"Ouvert : tout le monde peut devenir parrain." if rules["open"] else "Fermé : personne ne peut devenir parrain. Les parrains déjà inscrits continuent."}</p>
<form method="post" action="{config.REFERRAL_PATH}/rules">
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
{f"<ul>{people}</ul>" if people else '<p class="sub">Aucun parrain pour le moment.</p>'}
<h2>Effacer un parrainage</h2>
<p class="sub">À la demande de la personne : elle donne son lien d'invitation. Parrainage, clés et Premium gagné disparaissent, sans retour possible.</p>
<form method="post" action="{config.REFERRAL_PATH}/forget"><div class="tier"><input class="text" name="id" maxlength="200" required aria-label="Lien ou code d'invitation"><button class="key plate" type="submit">Effacer</button></div></form>""", f'<a href="{config.ADMIN_PATH}/">QR Codes</a>')


class ReferralRoutes:
    """Parrainage."""
    def get_referral(self, raw_path, path, query):
        if path == config.REFERRAL_PATH:
            if self.admin_authorized():
                self.referral_admin()
            else:
                self.reply_admin(303, "", {"Location": f"{config.ADMIN_PATH}/"})
        elif path == "/apk/referral/rules":
            try:
                with store.LOCK:
                    self.reply(200, store.REFERRALS.rules())
            except (OSError, ValueError, sqlite3.Error):
                self.reply(503, {"error": "indisponible"})
        else:
            return False
        return True

    def post_referral(self, path):
        parent, _, action = path.rpartition("/")
        if parent == "/apk/referral" and action in NEEDS:
            self.referral(action)
        elif parent == config.REFERRAL_PATH and action in ("rules", "block", "unblock", "forget"):
            if self.admin_authorized():
                self.referral_admin(action)
            else:
                self.expired()
        else:
            return False
        return True

    def referral(self, action):
        data = self.read_json()
        try:
            install = data.get("install")
            valid = all(SHAPES[n].fullmatch(data[n]) for n in NEEDS[action]) and (install is None or DEVICE.fullmatch(install))
        except (KeyError, TypeError, AttributeError):
            valid = False
        if not valid:
            self.invalid()
            return
        try:
            with store.LOCK:
                status, answer = self.referral_answer(action, data, install)
        except (OSError, ValueError, sqlite3.Error) as e:
            self.log_message("parrainage indisponible : %s", type(e).__name__)
            status, answer = 503, {"error": "indisponible"}
        self.log_message("parrainage %s : %d", action, status)
        self.reply(status, answer)

    def referral_answer(self, action, data, install):
        ip = digest_of(self.client_ip())
        if action == "state":
            return store.REFERRALS.state(data["view"])
        busy = unlocked_until(install)
        if action == "valid":
            return store.REFERRALS.validate(data["device"], busy)
        if action == "join":
            # Compté seulement si l'invitation passe : une erreur de saisie n'use pas les essais des autres.
            key = (ip, data["invite"])
            record = REFERRAL_TRIES.get(key)
            if record and record[0] >= GUESTS_PER_DAY and time.time() - record[1] <= DAY:
                return 429, {"error": "trop de filleuls depuis cette adresse"}
            status, answer = store.REFERRALS.join(data["invite"], data["device"])
            if status == 200:
                too_many(key, GUESTS_PER_DAY)
            return status, answer
        if action == "open" and not store.REFERRALS.is_known(data["key"], data["device"]) and too_many((ip, "open"), OPENS_PER_DAY):
            return 429, {"error": "trop de demandes"}
        return {"open": store.REFERRALS.open, "find": store.REFERRALS.find, "move": store.REFERRALS.move}[action](data["key"], data["device"], busy)

    def referral_admin(self, action=None):
        message = error = ""
        try:
            form = self.read_form() if action else {}
            with store.LOCK:
                if action == "rules":
                    try:
                        tiers = [(int(form[f"g{i}"]), int(form[f"m{i}"])) for i in range(REFERRAL_ROWS) if form.get(f"g{i}") or form.get(f"m{i}")]
                        store.REFERRALS.set_rules(tiers, int(form["days"]), form.get("open") == "1")
                        message = "Règles enregistrées."
                    except KeyError:
                        error = "Un palier a besoin d'un nombre de filleuls et d'un nombre de mois."
                    except ValueError as e:
                        error = "Entrez des nombres entiers." if "invalid literal" in str(e) else str(e)
                elif action in ("block", "unblock"):
                    if store.REFERRALS.block(form.get("id", ""), action == "block"):
                        message = "Parrain bloqué." if action == "block" else "Parrain débloqué."
                    else:
                        error = "Ce parrain n'existe pas."
                elif action == "forget":
                    # Le lien entier convient : le code est ce qui suit le #.
                    if store.REFERRALS.forget(form.get("id", "").rpartition("#")[2]):
                        message = "Parrainage effacé."
                    else:
                        error = "Aucun parrainage pour ce lien."
                page_text = render_referrals(store.REFERRALS.rules(), store.REFERRALS.report(), message, error)
            self.reply_admin(400 if error else 200, page_text)
        except (OSError, ValueError, sqlite3.Error) as e:
            self.log_message("parrainage illisible : %s", type(e).__name__)
            self.reply_admin(503, render_admin_login("Le parrainage est illisible sur le serveur. Rien n'a été modifié."))
