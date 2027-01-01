"""Ce que toutes les routes partagent : réponses, adresse du visiteur, journal, lecture d'un envoi."""
import json
from http.server import BaseHTTPRequestHandler
from urllib.parse import parse_qs

import config
from store import iso, now


def request_origin(handler):
    """« https://hôte » de la requête, tel que vu par le reverse proxy."""
    proto = (handler.headers.get("X-Forwarded-Proto") or "https").split(",")[0].strip() or "https"
    host = (handler.headers.get("X-Forwarded-Host") or handler.headers.get("Host") or "").split(",")[0].strip()
    return f"{proto}://{host}" if host else ""


class Base(BaseHTTPRequestHandler):
    """Réponses et lecture des demandes."""
    server_version = "ApkHub/1.0"

    def read_body(self, limit):
        """Corps de la demande, ou None s'il est vide ou trop lourd : la connexion est alors fermée."""
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if not 0 < length <= limit:
            self.close_connection = True
            return None
        return self.rfile.read(length)

    def read_json(self, limit=config.MAX_FORM_BYTES):
        """Objet JSON envoyé par l'application, ou None."""
        body = self.read_body(limit)
        try:
            data = json.loads(body) if body else None
        except ValueError:
            return None
        return data if isinstance(data, dict) else None

    def invalid(self):
        self.reply(400, {"error": "requete invalide"})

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

    def read_form(self, limit=config.MAX_FORM_BYTES):
        """Formulaire envoyé par une page ; vide s'il est absent ou trop lourd."""
        body = self.read_body(limit) or b""
        return {k: v[0].strip() for k, v in parse_qs(body.decode("utf-8", "replace")).items()}

    def empty(self, code, ctype="text/html; charset=utf-8"):
        """Réponse à une demande HEAD : des en-têtes, rien d'autre."""
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", "0")
        self.end_headers()
