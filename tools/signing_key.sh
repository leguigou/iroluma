#!/usr/bin/env bash
# Crée la clé de signature privée d'IROLUMA. À lancer UNE fois, sur son propre ordinateur, avec Java installé.
# La clé et son mot de passe sont rangés hors du projet. Les perdre empêche toute mise à jour des applications installées :
# en garder deux copies, dont une hors de l'ordinateur. Ne jamais les envoyer par message ni les ajouter au dépôt, qui est public.
#   bash tools/signing_key.sh            crée la clé, met à jour assetlinks.json, dit quels secrets GitHub remplir
#   bash tools/signing_key.sh --github   et remplit aussi ces secrets, avec l'outil gh déjà connecté
set -euo pipefail
cd "$(dirname "$0")/.."
DIR="${IROLUMA_KEY_DIR:-$HOME/iroluma-cle}"
command -v keytool >/dev/null || { echo "keytool introuvable : installez Java (JDK 17 ou plus)."; exit 1; }
[ ! -e "$DIR/iroluma.keystore" ] || { echo "Une clé existe déjà dans $DIR : rien n'est changé."; exit 1; }
umask 077; mkdir -p "$DIR"
KEY_PASS="$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')"; export KEY_PASS
keytool -genkeypair -keystore "$DIR/iroluma.keystore" -storetype PKCS12 -alias iroluma -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=IROLUMA" -storepass:env KEY_PASS -keypass:env KEY_PASS
printf '%s\n' "$KEY_PASS" > "$DIR/mot-de-passe.txt"
python3 -c 'import base64,sys; open(sys.argv[2],"wb").write(base64.b64encode(open(sys.argv[1],"rb").read()))' "$DIR/iroluma.keystore" "$DIR/iroluma.keystore.b64"
PRINT="$(LC_ALL=C keytool -J-Duser.language=en -list -v -keystore "$DIR/iroluma.keystore" -alias iroluma -storepass:env KEY_PASS | sed -nE 's/^[[:space:]]*SHA256: ([0-9A-F:]+)$/\1/p' | head -1)"
[ -n "$PRINT" ] || { echo "Empreinte illisible."; exit 1; }
# L'empreinte est publique : elle permet aux liens d'invitation et de secours d'ouvrir directement l'application.
python3 - "$PRINT" <<'P'
import json, sys
p = "site/.well-known/assetlinks.json"
links = [l for l in json.load(open(p)) if l["target"]["package_name"] != "com.iroluma.camera"]
links.append({"relation": ["delegate_permission/common.handle_all_urls"],
              "target": {"namespace": "android_app", "package_name": "com.iroluma.camera", "sha256_cert_fingerprints": [sys.argv[1]]}})
open(p, "w").write(json.dumps(links, indent=2) + "\n")
P
if [ "${1:-}" = "--github" ]; then
  gh secret set IROLUMA_KEYSTORE_B64 < "$DIR/iroluma.keystore.b64"
  printf '%s' "$KEY_PASS" | gh secret set IROLUMA_KEYSTORE_PASSWORD
  echo "Secrets GitHub remplis."
else
  echo "Dans GitHub, Settings, Secrets and variables, Actions, créer deux secrets :"
  echo "  IROLUMA_KEYSTORE_B64       le contenu de $DIR/iroluma.keystore.b64"
  echo "  IROLUMA_KEYSTORE_PASSWORD  le contenu de $DIR/mot-de-passe.txt"
fi
echo "Clé rangée dans $DIR. En garder une copie ailleurs."
echo "site/.well-known/assetlinks.json a changé : l'ajouter au dépôt."
