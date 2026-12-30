#!/usr/bin/env python3
"""strings.tsv -> composeResources/values*/strings.xml. Le TSV est la source de vérité des traductions ; {site} y tient lieu d'adresse du site (Site.kt)."""
import os, csv, json, re
from xml.sax.saxutils import escape
here = os.path.dirname(os.path.abspath(__file__)); res = os.path.join(here, "../ui/src/commonMain/composeResources")
site = re.search(r'HOST = "([^"]+)"', open(os.path.join(here, "../core/src/commonMain/kotlin/com/iroluma/core/data/Site.kt"), encoding="utf-8").read())[1]
rows = list(csv.DictReader(open(os.path.join(here, "strings.tsv"), encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))
for lang in ["en", "fr", "es", "it", "de", "ja"]:
    d = os.path.join(res, "values" if lang == "en" else "values-" + lang); os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, "strings.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- Généré par tools/gen_strings.py : modifier tools/strings.tsv -->\n<resources>\n')
        for r in rows:
            assert r[lang], (r["key"], lang)
            f.write(f'    <string name="{r["key"]}">{escape(r[lang].replace("{site}", site))}</string>\n')
        f.write("</resources>\n")
# Le site reprend les mots de l'application : l'éditeur d'incrustations et la liste de Premium.
for folder, prefix in [("atelier/incrustations", "d_"), ("debloquer", "p_line_")]:
    with open(os.path.join(here, "../site", folder, "textes.js"), "w", encoding="utf-8") as f:
        f.write("/* Généré par tools/gen_strings.py : les mots de l'application (tools/strings.tsv). */\nvar MOTS = {\n")
        f.write(",\n".join(f"  {lang}: " + json.dumps({r["key"]: r[lang].replace("{site}", site) for r in rows if r["key"].startswith(prefix)}, ensure_ascii=False) for lang in ["fr", "en", "es", "it", "de", "ja"]) + "\n};\n")
print(len(rows), "clés")
