"""Pages de /adminluma/beta/ : la période et ses téléphones, les messages, les pannes. Tout texte venu d'un téléphone passe par `esc`."""
import html
from base64 import b64encode
from datetime import datetime, timedelta, timezone
from urllib.parse import urlencode

import config
from beta import GIFT_DAYS, GIFT_MESSAGES, KEEP_DAYS, missing
from formats import film_day, fr_when
from qr import qr_png
from routes_admin import admin_page
from store import iso
from tickets import KINDS, MAX_FIXED, MAX_MESSAGE, MAX_NOTE, MAX_SUBJECT, OPEN, STATES

TROUBLES = {"crash": "Fermeture brutale", "native": "Fermeture brutale du moteur", "freeze": "Application figée", "memory": "Mémoire épuisée", "error": "Erreur"}
STYLE = """
.tabs{display:flex;flex-wrap:wrap;gap:8px;margin:14px 0 20px} .tabs .key{min-height:46px;padding:8px 14px;font-size:16px} .tabs .on{color:#fff;background:linear-gradient(#a50f0a,#d3261c);box-shadow:inset 0 3px 7px rgba(0,0,0,.55)}
.acts{display:flex;flex-wrap:wrap;gap:8px;margin:12px 0} .acts .key{min-height:46px;padding:8px 14px;font-size:16px}
.fields{display:grid;gap:12px} .fields label{display:grid;gap:4px;min-width:0;color:#cbb9a0} .fields .check{display:flex;gap:12px;color:#f3e9d8} .check input{flex:none} .fields .text{min-width:0} .two{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:12px} .find{flex-wrap:wrap} .find select.text{flex:1 1 150px}
textarea.text{min-height:110px;resize:vertical} select.text{appearance:auto} .text[type=date]{color-scheme:dark}
li a{color:#f0c79a;text-decoration:none} li a b{text-decoration:underline;text-underline-offset:3px} li a:focus-visible{outline:3px solid #f2992e}
.said{white-space:pre-wrap;overflow-wrap:anywhere;margin:0 0 16px;padding:14px 16px;border-radius:9px;background:#0e0a07;border:1px solid #45342a}
pre{white-space:pre-wrap;overflow-wrap:anywhere;margin:0 0 14px;padding:12px;border-radius:9px;background:#0e0a07;font:13px/1.45 ui-monospace,monospace;max-height:420px;overflow:auto}
.state{display:inline-block;padding:1px 9px;border-radius:20px;border:1px solid #8a745d;font-size:14px;color:#f3e9d8} .state.new{background:#a50f0a;border-color:#d3261c} .state.doing{background:#7a4a10;border-color:#c98a2c}
.facts{display:grid;grid-template-columns:repeat(auto-fit,minmax(104px,1fr));gap:10px;margin:0 0 18px} .facts div{padding:10px 12px;border:1px solid #45342a;border-radius:9px} .facts b{display:block;font-size:22px;font-weight:600}
details summary{cursor:pointer;min-height:46px;display:flex;align-items:center;color:#f0c79a;list-style:none} summary::before{content:"+";flex:none;width:22px;font-weight:600} details[open]>summary::before{content:"\\2212"}
.leathers{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:0 0 14px} .leathers button{width:100%;padding:6px 4px 8px;border-radius:10px;border:1px solid #5b4636;background:#0e0a07;color:#fff6e6;font:600 14px Barlow,system-ui,sans-serif;cursor:pointer} .leathers img{display:block;width:100%;margin:0 0 6px} .leathers button:focus-visible{outline:3px solid #f2992e}
.reward{display:flex;gap:16px;align-items:flex-start;margin:0 0 14px} .reward img{width:96px;flex:none}
.wide td:nth-child(2){min-width:50px} .wide td:nth-child(n+3),.wide th:nth-child(n+3){text-align:right;font-variant-numeric:tabular-nums}
"""


def esc(value):
    return html.escape(str(value or ""))


def when(at):
    return fr_when(iso(datetime.fromtimestamp(at, timezone.utc)))


def spent(seconds):
    """« 2 h 05 » ou « 12 min »."""
    minutes = round(seconds / 60)
    return f"{minutes // 60} h {minutes % 60:02d}" if minutes >= 60 else f"{minutes} min"


def many(n, one, several=None):
    return f"{n} {one if n < 2 else several or one + 's'}"


def who(phone):
    return esc(phone["name"] or "Sans nom")


def act(action, label, key="", style="plate", extra=""):
    return f'<form method="post" action="{config.BETA_PATH}/{action}"><input type="hidden" name="id" value="{esc(key)}">{extra}<button class="key {style}" type="submit">{label}</button></form>'


def options(names, chosen, first=None):
    return (f'<option value="">{first}</option>' if first else "") + "".join(f'<option value="{k}"{" selected" if k == chosen else ""}>{v}</option>' for k, v in names.items())


def page(tab, body, counts, message="", error=""):
    fresh = counts.get("new", 0)
    tabs = "".join(f'<a class="key {"on" if key == tab else "plate"}" href="{config.BETA_PATH}/{key}"{" aria-current=page" if key == tab else ""}>{name}</a>'
                   for key, name in (("", "Période"), ("messages", f"Messages ({fresh})" if fresh else "Messages"), ("pannes", "Pannes")))
    return admin_page(f"""<h1>Bêta-test</h1><nav class="tabs" aria-label="Bêta-test">{tabs}</nav>
{f'<p class="msg{"" if error else " ok"}" role="alert">{esc(error or message)}</p>' if error or message else ""}{body}""", f'<a href="{config.ADMIN_PATH}/">QR Codes</a>', STYLE)


def period_form(action, button, p=None):
    today = datetime.now().date()
    p = p or {"name": "", "first": today.isoformat(), "last": (today + timedelta(days=30)).isoformat(), "premium": 0}
    return f"""<form method="post" action="{config.BETA_PATH}/{action}" class="fields">
<label>Nom de la période<input class="text" name="name" maxlength="40" required value="{esc(p["name"])}" placeholder="Version de mars" autocomplete="off"></label>
<div class="two"><label>Du<input class="text" type="date" name="first" required value="{p["first"]}"></label><label>Au (compris)<input class="text" type="date" name="last" required value="{p["last"]}"></label></div>
<label class="check"><input type="checkbox" name="premium" value="1"{" checked" if p["premium"] else ""}> Ouvrir Premium aux testeurs pendant la période</label>
<button class="key red" type="submit">{button}</button></form>"""


def merit(p, said):
    """Où en est un téléphone : « mérite le cadre », ou ce qui lui manque."""
    if p["given"]:
        return "cadre reçu"
    days, messages = missing(p["days"], said.get(p["id"], 0))
    short = [many(days, "jour")] * bool(days) + [many(messages, "message")] * bool(messages)
    return f'il manque {" et ".join(short)} pour le cadre' if short else "mérite le cadre"


def reward(beta, tickets, films, p, phones):
    """Le cadre remis à la fin d'une période : à choisir, à vérifier, puis prêt."""
    it = films.get(p["frame"]) if p["frame"] else None
    said = tickets.told()
    here = [x for x in phones if not x["out"]]
    good = [x for x in here if not any(missing(x["days"], said.get(x["id"], 0)))]
    rule = f"""<p class="sub">Un cadre remis à la fin de la période à ceux qui ont utilisé l'application au moins {GIFT_DAYS} jours et envoyé au moins {many(GIFT_MESSAGES, "message")}. Il reste ensuite sur leur téléphone. Personne n'en est prévenu d'avance.</p>"""
    choice = f"""<div class="leathers">{"".join(f'<form method="post" action="{config.BETA_PATH}/frame"><input type="hidden" name="id" value="{esc(m["id"])}"><input type="hidden" name="period" value="{p["id"]}"><button type="submit"><img src="/assets/modeles/{m["doc"]["cards"][0]["art"]["en"]}" alt="" loading="lazy">{esc(m["title"])}</button></form>' for m in films.beta_models())}</div>"""
    if not it:
        return f"""<h2>Cadre de remerciement</h2>{rule}<p class="sub">Touchez un cuir : l'éditeur s'ouvre avec le nom de la période déjà gravé.</p>{choice}"""
    ready = it["state"] == "on"
    return f"""<h2>Cadre de remerciement</h2>{rule}<div class="reward"><img src="/apk/films/{it["doc"]["cards"][0]["art"]["en"]}" alt="Cadre choisi"><div>
<p class="sub">{f"<strong>Prêt.</strong> {many(len(good), 'testeur')} sur {len(here)} le {'mérite' if len(good) < 2 else 'méritent'}, {many(len([x for x in phones if x['given']]), 'cadre remis', 'cadres remis')}." if ready else "<strong>Pas encore prêt.</strong> Ouvrez-le, vérifiez-le, puis touchez « Enregistrer et activer ». Sans cela, personne ne le recevra."}</p>
<a class="key {"plate" if ready else "red"}" href="{config.FILMS_PATH}/editer?{urlencode({"id": p["frame"]})}">{"Modifier" if ready else "Ouvrir et vérifier"}</a></div></div>
<details><summary>Choisir un autre cuir</summary>{choice}</details>"""


def phone_row(p, said):
    # La version dit si le testeur a bien reçu la dernière mise à jour.
    return f"""<li><div><a href="{config.BETA_PATH}/telephone?{urlencode({"id": p["id"]})}"><b>{who(p)}</b></a>{' <span class="state">Exclu</span>' if p["out"] else ""}
<small>{esc(p["model"])} · {esc(p["system"])} · IROLUMA {esc(p["version"])}</small>
<small>Vu le {when(p["seen"])} · {many(p["opens"], "ouverture")} · {spent(p["seconds"])} · {many(p["photos"], "photo")} · {many(p["videos"], "vidéo")}{f' · {many(p["errors"], "panne")}' if p["errors"] else ""}</small>
{"" if p["out"] else f'<small>{merit(p, said).capitalize()}</small>'}</div>
{act("readmit", "Réadmettre", p["id"]) if p["out"] else act("exclude", "Exclure", p["id"])}</li>"""


def render_period(beta, tickets, films, message="", error=""):
    p, counts, said = beta.period(), tickets.counts(), tickets.told()
    past = [x for x in beta.periods() if not p or x["id"] != p["id"]]
    if p:
        phones = beta.phones(p["id"])
        soon = p["first"] > datetime.now().date().isoformat()
        link = f"{config.BASE_URL or 'https://iroluma.deloffre.fr'}/beta/#{p['code']}"
        image = "data:image/png;base64," + b64encode(qr_png(link)).decode()
        total = {n: sum(x[n] for x in phones) for n in ("opens", "seconds", "photos", "videos")}
        body = f"""<h2>{esc(p["name"])}</h2><p class="sub">Du {film_day(p["first"])} au {film_day(p["last"])} · {"pas encore commencée" if soon else "ouverte"} · Premium {"ouvert" if p["premium"] else "non compris"}</p>
<div class="print"><img src="{image}" alt="QR Code de bêta-testeur"><p>Le même QR Code pour tous les testeurs{", à partir du " + film_day(p["first"]) if soon else ""}.</p>
<a class="key red" href="{image}" download="iroluma-beta.png">Enregistrer l'image</a></div>
<div class="acts"><a class="key plate" href="{esc(link)}">Ouvrir sur ce téléphone</a>{act("renew", "Nouveau QR Code")}</div>
<p class="sub">Un nouveau QR Code remplace celui-ci ; les téléphones déjà inscrits restent testeurs.</p>
<h2>{many(len([x for x in phones if not x["out"]]), "testeur")}</h2>
<div class="facts"><div><b>{total["opens"]}</b>ouvertures</div><div><b>{spent(total["seconds"])}</b>d'utilisation</div><div><b>{total["photos"]}</b>photos</div><div><b>{total["videos"]}</b>vidéos</div></div>
{f"<ul>{''.join(phone_row(x, said) for x in phones)}</ul>" if phones else '<p class="sub">Personne n’a encore filmé le QR Code.</p>'}
{reward(beta, tickets, films, p, phones)}
<details><summary>Modifier le nom, les dates ou Premium</summary>{period_form("change", "Enregistrer", p)}</details>
<details><summary>Clôturer maintenant</summary><p class="sub">Chaque téléphone redevient comme les autres à sa prochaine ouverture avec internet, ou au plus tard le {film_day(p["last"])} à minuit. Pour revenir, il faudra filmer le QR Code d'une nouvelle période.</p>{act("close", "Clôturer la période", style="red")}</details>"""
    else:
        body = f"""<h2>Ouvrir une période</h2><p class="sub">Un QR Code sera créé. Les personnes qui le filment, et donnent leur accord, deviennent testeurs jusqu'à la date de fin. Les anciens testeurs doivent le filmer aussi.</p>
{period_form("open", "Ouvrir et créer le QR Code")}"""
    if past:
        rows = "".join(f'<li><div><a href="{config.BETA_PATH}/?{urlencode({"periode": x["id"]})}"><b>{esc(x["name"])}</b></a><small>Du {film_day(x["first"])} au {film_day(x["last"])}{" · clôturée le " + when(x["closed"]) if x["closed"] else ""} · {many(x["phones"], "téléphone")}</small></div></li>' for x in past)
        body += f'<h2>Périodes terminées</h2><p class="sub">Usage et pannes s’effacent {KEEP_DAYS} jours après la fin. Les messages restent.</p><ul>{rows}</ul>'
    return page("", body, counts, message, error)


def render_past(beta, tickets, films, key):
    """Une période terminée : ses téléphones, tant qu'ils ne sont pas effacés."""
    p = next((x for x in beta.periods() if str(x["id"]) == key), None)
    if not p:
        return None
    phones, said = beta.phones(p["id"]), tickets.told()
    return page("", f"""<h2>{esc(p["name"])}</h2><p class="sub">Du {film_day(p["first"])} au {film_day(p["last"])}</p>
{f"<ul>{''.join(phone_row(x, said) for x in phones)}</ul>{reward(beta, tickets, films, p, phones)}" if phones else '<p class="sub">Aucun téléphone gardé.</p>'}""", tickets.counts())


def render_phone(beta, tickets, counts, key, message=""):
    p = beta.phone(key)
    if not p:
        return None
    top = max([d["seconds"] for d in p["usage"]] or [1]) or 1
    days = "".join(f'<tr><th scope="row">{film_day(d["day"]).rsplit(" ", 1)[0]}</th><td><i style="width:{100 * d["seconds"] / top:.1f}%"></i></td><td>{spent(d["seconds"])}</td><td>{d["opens"]}</td><td>{d["photos"]}</td><td>{d["videos"]}</td></tr>' for d in p["usage"])
    sent = tickets.listing(phone=key)
    return page("", f"""<h2>{who(p)}</h2><p class="sub">{esc(p["model"])} · {esc(p["system"])} · IROLUMA {esc(p["version"])} · langue {esc(p["language"])}<br>Inscrit le {when(p["at"])}, vu le {when(p["seen"])}{" · <strong>exclu</strong>" if p["out"] else ""}</p>
<div class="facts"><div><b>{p["opens"]}</b>ouvertures</div><div><b>{spent(p["seconds"])}</b>d'utilisation</div><div><b>{p["days"]}</b>jours d'usage</div><div><b>{p["photos"]}</b>photos</div><div><b>{p["videos"]}</b>vidéos</div></div>
<div class="acts">{act("readmit", "Réadmettre", key) if p["out"] else act("exclude", "Exclure du bêta-test", key)}{act("forget", "Effacer ses données", key)}</div>
<p class="sub">Exclu, il ne peut pas revenir pendant cette période. Effacé, il le peut en filmant à nouveau le QR Code.</p>
<h2>Utilisation</h2>{f'<table class="wide"><tr><th scope="col">Jour</th><th scope="col"></th><th scope="col">Durée</th><th scope="col">Ouv.</th><th scope="col">Photos</th><th scope="col">Vidéos</th></tr>{days}</table>' if days else '<p class="sub">Rien pour le moment.</p>'}
<h2>Messages</h2>{f"<ul>{''.join(map(ticket_row, sent))}</ul>" if sent else '<p class="sub">Aucun message.</p>'}
<h2>Dernières pannes</h2>{"<ul>" + "".join(f'<li><div><a href="{config.BETA_PATH}/panne?{urlencode({"id": e["sign"]})}"><b>{esc(e["title"])}</b></a><small>{TROUBLES[e["kind"]]} · {when(e["at"])} · IROLUMA {esc(e["version"])}</small></div></li>' for e in p["recent"]) + "</ul>" if p["recent"] else '<p class="sub">Aucune panne.</p>'}""", counts, message)


def ticket_row(t):
    return f"""<li><div><a href="{config.BETA_PATH}/ticket?id={t["id"]}"><b>{esc(t["subject"])}</b></a> <span class="state {t["state"]}">{STATES[t["state"]]}</span>
<small>n° {t["id"]} · {KINDS[t["kind"]]} · {when(t["at"])}{" · " + esc(t["name"]) if t["name"] else ""}{" · corrigé en " + esc(t["fixed"]) if t["fixed"] else ""}</small></div></li>"""


def render_tickets(tickets, counts, state="open", kind="", message="", error=""):
    rows = "".join(map(ticket_row, tickets.listing(state, kind)))
    left = sum(counts.get(s, 0) for s in OPEN)
    states = {"open": f"À traiter ({left})", **{s: f"{n} ({counts.get(s, 0)})" for s, n in STATES.items()}}
    return page("messages", f"""<form class="find" method="get" action="{config.BETA_PATH}/messages">
<select class="text" name="etat" aria-label="État">{options(states, state)}<option value="tous"{" selected" if not state else ""}>Tous ({sum(counts.values())})</option></select>
<select class="text" name="type" aria-label="Type">{options(KINDS, kind, "Tous les types")}</select><button class="key plate" type="submit">Voir</button></form>
{f"<ul>{rows}</ul>" if rows else '<p class="sub">Aucun message ici.</p>'}
{f'<div class="acts"><a class="key plate" href="{config.BETA_PATH}/a-traiter.txt">Liste à traiter, en texte</a></div><p class="sub">Sans les noms des testeurs : à garder sous la main pour préparer la prochaine mise à jour.</p>' if left else ""}
<details><summary>Ajouter un ticket moi-même</summary><form method="post" action="{config.BETA_PATH}/create" class="fields">
<label>Type<select class="text" name="kind">{options(KINDS, "change")}</select></label><label>Objet<input class="text" name="subject" maxlength="{MAX_SUBJECT}" required autocomplete="off"></label>
<label>Détail<textarea class="text" name="message" maxlength="{MAX_MESSAGE}"></textarea></label><button class="key red" type="submit">Ajouter</button></form></details>""", counts, message, error)


def render_ticket(tickets, counts, key, message=""):
    t = tickets.get(key)
    if not t:
        return None
    source = " · ".join(filter(None, (esc(t["name"]), esc(t["model"]), esc(t["system"]), f'IROLUMA {esc(t["version"])}' if t["version"] else ""))) or "Ajouté depuis l'administration"
    if t["phone"]:
        source += f' · <a style="color:#f0c79a" href="{config.BETA_PATH}/telephone?{urlencode({"id": t["phone"]})}">voir le téléphone</a>'
    steps = "".join(f'<li><div style="white-space:pre-wrap">{esc(s["text"])}<small>{when(s["at"])}</small></div></li>' for s in t["steps"])
    return page("messages", f"""<h2>{esc(t["subject"])}</h2><p class="sub">n° {t["id"]} · {KINDS[t["kind"]]} · <span class="state {t["state"]}">{STATES[t["state"]]}</span><br>{when(t["at"])} · {source}</p>
{f'<p class="said">{esc(t["message"])}</p>' if t["message"] else ""}
<form method="post" action="{config.BETA_PATH}/update" class="fields"><input type="hidden" name="id" value="{t["id"]}">
<div class="two"><label>État<select class="text" name="state">{options(STATES, t["state"])}</select></label><label>Type<select class="text" name="kind">{options(KINDS, t["kind"])}</select></label>
<label>Corrigé en version<input class="text" name="fixed" maxlength="{MAX_FIXED}" value="{esc(t["fixed"])}" placeholder="92" autocomplete="off"></label></div>
<label>Note pour moi<textarea class="text" name="note" maxlength="{MAX_NOTE}"></textarea></label><button class="key red" type="submit">Enregistrer</button></form>
<h2>Suivi</h2>{f"<ul>{steps}</ul>" if steps else '<p class="sub">Rien encore. Le testeur ne voit ni l’état, ni les notes.</p>'}
<details><summary>Supprimer ce ticket</summary>{act("delete", "Supprimer définitivement", t["id"])}</details>""", counts, message)


def render_troubles(beta, counts):
    rows = "".join(f"""<li><div><a href="{config.BETA_PATH}/panne?{urlencode({"id": t["sign"]})}"><b>{esc(t["title"])}</b></a>
<small>{TROUBLES[t["kind"]]} · {t["times"]} fois sur {many(t["phones"], "téléphone")} · la dernière le {when(t["last"])}{f" · ticket n° {t['ticket']}" if t["ticket"] else ""}</small></div></li>""" for t in beta.troubles())
    return page("pannes", f"""<p class="sub">Ce que les téléphones des testeurs signalent d'eux-mêmes. Une même panne n'apparaît qu'une fois.</p>{f"<ul>{rows}</ul>" if rows else '<p class="sub">Aucune panne signalée.</p>'}""", counts)


def render_trouble(beta, counts, key):
    t = beta.trouble(key)
    if not t:
        return None
    samples = "".join(f"""<details{" open" if i == 0 else ""}><summary>{when(s["at"])} · {esc(s["name"] or "Sans nom")} · {esc(s["model"])} · {esc(s["system"])} · IROLUMA {esc(s["version"])}</summary>
{f'<pre>{esc(s["detail"])}</pre>' if s["detail"] else ""}{f'<p class="sub">Juste avant :</p><pre>{esc(s["journal"])}</pre>' if s["journal"] else ""}</details>""" for i, s in enumerate(t["samples"]))
    link = f'<a class="key plate" href="{config.BETA_PATH}/ticket?id={t["ticket"]}">Voir le ticket n° {t["ticket"]}</a>' if t["ticket"] else act("from-trouble", "Créer un ticket", key)
    return page("pannes", f"""<h2>{esc(t["title"])}</h2><p class="sub">{TROUBLES[t["kind"]]} · {t["times"]} fois sur {many(t["phones"], "téléphone")}<br>Du {when(t["first"])} au {when(t["last"])} · versions {esc(t["versions"])}</p>
<div class="acts">{link}</div>{samples}""", counts)


def todo_text(tickets):
    """La liste de travail, sans les noms des testeurs."""
    blocks = [f"n° {t['id']} [{KINDS[t['kind']]}, {STATES[t['state']]}] {t['subject']}\n{' · '.join(filter(None, (t['model'], t['system'], t['version'])))}\n{t['message']}".strip() for t in tickets.listing("open")]
    return "IROLUMA, messages à traiter\n\n" + "\n\n---\n\n".join(blocks) + "\n"
