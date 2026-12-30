# Dépôt d'APK — iroluma.deloffre.fr

Le site sert la page de présentation d'IROLUMA et un dépôt qui garde les
**4 derniers APK**, du plus récent au plus ancien.

## Adresses

| Adresse | Rôle |
|---|---|
| `https://iroluma.deloffre.fr/` | page de présentation + les 4 dernières versions |
| `https://iroluma.deloffre.fr/apk/` | liste des APK (la plus récente en premier) |
| `https://iroluma.deloffre.fr/apk/index.json` | la même liste en JSON |
| `https://iroluma.deloffre.fr/apk/latest.apk` | dernier APK, pour l'installation directe |
| `https://iroluma.deloffre.fr/apk/latest.json` | version du dernier APK (versionName, versionCode, sha256) |
| `https://iroluma.deloffre.fr/health` | état du service |

## Envoi automatique (CI)

Le workflow **Android** (`.github/workflows/android.yml`) dépose l'APK de test
dans le dépôt après chaque compilation réussie sur `main` ou `claude/**`
(et sur un lancement manuel), sauf sur les pull requests. L'étape est sautée
si `vars.APK_HUB_URL` est vide, avec un avertissement si le secret manque.

Réglages du dépôt GitHub :

- `vars.APK_HUB_URL` = `https://iroluma.deloffre.fr`
- `secrets.APK_HUB_TOKEN` = jeton d'envoi (même valeur que `ADMIN_TOKEN` du
  service Dokploy)

La version est lue dans l'APK lui-même (`aapt dump badging`) : `versionCode`
est le numéro de passage de la CI (`GITHUB_RUN_NUMBER` d'après
`app/build.gradle.kts`) et `versionName` la version Gradle.

## Envoi à la main

```sh
curl -fsS -X POST --data-binary @app-debug.apk \
  -H "X-Admin-Token: $APK_HUB_TOKEN" \
  -H "X-Filename: iroluma-0.1.0-42.apk" \
  -H "X-Version: 0.1.0 (42)" \
  -H "X-Note: build 42" \
  "https://iroluma.deloffre.fr/apk/upload"
```

## Fonctionnement du service

- Serveur Python sans dépendance (`server/app.py`), une image, un conteneur.
- Données dans le volume Docker `iroluma_data` (`/data/apk` et `/data/apk.json`).
- `APK_KEEP=4` : au-delà, les plus anciens sont supprimés (le fichier servi par
  `latest.apk` n'est jamais supprimé).
- `APK_PUBLIC=1` : le dépôt est ouvert à tous, sans code d'accès.
- La page `/apk/` et le dépôt d'images sont aussi décrits dans `server/app.py`.

## Dans l'application

- L'application lit `/apk/latest.json` à chaque démarrage (réglage « Signaler les mises à jour »), ou à la demande dans les paramètres.
- Si `versionCode` dépasse la version installée, une plaque apparaît dans le viseur, jamais pendant une prise. « Plus tard » la ferme jusqu'au prochain démarrage. Sinon, « IROLUMA est à jour » s'affiche brièvement.
- « Télécharger » prend `/apk/<file>`, vérifie taille et SHA-256, puis ouvre l'installateur d'Android. La première fois, Android demande d'autoriser IROLUMA à installer des applications.
- Android refuse une mise à jour signée par une autre clé : garder la même clé d'un envoi à l'autre. La clé de debug actuelle est publique ; avant une diffusion large, passer à une clé privée (les testeurs devront alors réinstaller une fois).
- Version Google Play : compiler avec `-Piroluma.store=play`, sans ce mécanisme.
