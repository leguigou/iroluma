#!/usr/bin/env python3
"""Copie le rendu des pellicules livrées vers le site : l'administration en part pour créer une pellicule du moment.

À relancer après avoir ajouté ou changé une pellicule, ou un modèle. Les tests du serveur vérifient que tout est à jour.
"""
import json
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
FILES = os.path.join(ROOT, "ui/src/commonMain/composeResources/files")
OUT = os.path.join(ROOT, "site/assets/pellicules.json")
SAMPLE = os.path.join(ROOT, "tools/films-exemple.json")
GIFT = os.path.join(ROOT, "tools/cadre-testeur-exemple.json")
MODELS = os.path.join(ROOT, "site/assets/modeles")


def build():
    with open(os.path.join(FILES, "index.json"), encoding="utf-8") as f:
        names = json.load(f)["profiles"]
    films = []
    for name in names:
        with open(os.path.join(FILES, "profiles", name + ".json"), encoding="utf-8") as f:
            p = json.load(f)
        films.append({k: p[k] for k in ("id", "name", "speed", "look", "display", "sound", "cartridge") if k in p})
    return json.dumps(films, ensure_ascii=False, separators=(",", ":")) + "\n"


def sample():
    """Les modèles du site tels que le serveur les enverrait : relu par les essais de l'application."""
    sys.path.insert(0, os.path.join(ROOT, "server"))
    import film_doc
    with open(os.path.join(MODELS, "index.json"), encoding="utf-8") as f:
        ready = [(m["id"], film_doc.clean(m["doc"])) for m in json.load(f) if not m["doc"].get("audience")]
    names = sorted({n for _, d in ready for part in (d["cartridge"], *d["cards"]) for n in part["art"].values()})
    out = {"schema": 1, "films": [film_doc.public("ev-" + key, d) for key, d in ready], "hidden": ["jade-400"], "files": {n: os.path.getsize(os.path.join(MODELS, n)) for n in names}}
    return json.dumps(out, ensure_ascii=False, separators=(",", ":")) + "\n"


def gift():
    """Le cadre que recevrait un testeur, avec les dessins du modèle noir : relu par les essais de l'application."""
    sys.path.insert(0, os.path.join(ROOT, "server"))
    import film_doc
    with open(os.path.join(MODELS, "index.json"), encoding="utf-8") as f:
        doc = next(m["doc"] for m in json.load(f) if m["id"] == "beta-noir")
    doc = film_doc.clean(json.loads(json.dumps(doc).replace("{periode}", "Mars").replace("{annee}", "2027")))
    return json.dumps({"schema": 1, "film": film_doc.public("ev-vip-mars", doc)["film"], "files": {n: os.path.getsize(os.path.join(MODELS, n)) for n in sorted(film_doc.files_of(doc))}}, ensure_ascii=False, separators=(",", ":")) + "\n"


if __name__ == "__main__":
    for path, text in ((OUT, build()), (SAMPLE, sample()), (GIFT, gift())):
        with open(path, "w", encoding="utf-8") as f:
            f.write(text)
