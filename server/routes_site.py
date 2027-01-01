"""Le site public : tout ce que les autres routes n'ont pas pris."""
import html
import os
from urllib.parse import unquote

import config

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
PLACEHOLDER = f"""<!doctype html>
<html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Page introuvable — {html.escape(config.APP_NAME)}</title>
<style>body{{margin:0;min-height:100vh;display:grid;place-items:center;background:#0b0d12;color:#e8ebf2;
font:15px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;text-align:center;padding:24px}}
a{{color:#8fa5ff;text-decoration:none}} a:hover{{text-decoration:underline}} h1{{font-size:20px;margin:0 0 8px}}
p{{color:#8b93a6;margin:0 0 18px}}</style></head>
<body><div><h1>Cette page n'existe pas</h1><p>Retour à l'accueil de {html.escape(config.APP_NAME)}.</p>
<a href="/">← Accueil</a></div></body></html>"""


class SiteRoutes:
    """Fichiers de site/."""
    def send_static(self, full, cache, change=None):
        with open(full, "rb") as f:
            body = f.read()
        if change:
            body = change(body)
        self.send_response(200)
        self.send_header("Content-Type", SITE_TYPES[os.path.splitext(full)[1].lower()])
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", cache)
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def head_site(self, raw_path):
        ext = os.path.splitext(unquote(raw_path))[1].lower()
        full = os.path.normpath(os.path.join(config.SITE_DIR, unquote(raw_path).lstrip("/") or "index.html"))
        if not (raw_path == "/" or raw_path.endswith(".html")) and ext in SITE_TYPES and os.path.isfile(full):
            self.empty(200, SITE_TYPES[ext])
        else:
            self.empty(200 if raw_path == "/" and os.path.isfile(os.path.join(config.SITE_DIR, "index.html")) else 404)

    def serve_site(self, path):
        """Sert un fichier de site/ (index.html par défaut), en restant dedans."""
        rel = unquote(path or "/").lstrip("/")
        if not rel or rel.endswith("/"):
            rel += "index.html"
        if ".." in rel.split("/"):
            self.reply_html(404, PLACEHOLDER)
            return
        ext = os.path.splitext(rel)[1].lower()
        full = os.path.normpath(os.path.join(config.SITE_DIR, rel))
        root = os.path.normpath(config.SITE_DIR)
        if not full.startswith(root + os.sep) or ext not in SITE_TYPES or not os.path.isfile(full):
            # /atelier sans barre finale : les liens relatifs repartiraient de la racine.
            if not ext and full.startswith(root + os.sep) and os.path.isfile(os.path.join(full, "index.html")):
                self.reply_html(308, "", {"Location": "/" + os.path.relpath(full, root) + "/"})
                return
            self.reply_html(404, PLACEHOLDER)
            return
        # Le HTML n'est jamais mis en cache (une correction doit être immédiate) ;
        # les images/fontes oui, longtemps.
        cache = "no-cache" if ext in (".html", ".json", ".webmanifest") else "public, max-age=604800"
        # Les pages citent l'adresse d'origine (lien canonique, plan du site) : un changement de domaine se règle dans BASE_URL seul.
        moved = config.BASE_URL and ext in (".html", ".xml", ".txt")
        self.send_static(full, cache, (lambda b: b.replace(b"https://iroluma.deloffre.fr", config.BASE_URL.encode())) if moved else None)
