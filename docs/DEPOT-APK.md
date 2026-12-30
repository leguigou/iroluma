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
| `https://iroluma.deloffre.fr/adminluma/` | page protégée : créer un QR Code qui retire la signature |
| `https://iroluma.deloffre.fr/apk/redeem` | (POST) validation d'un QR Code par l'application |
| `https://iroluma.deloffre.fr/u/` | page ouverte si le QR Code est filmé hors de l'application |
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

## Retirer la signature par QR Code

1. Sur `/adminluma/`, se connecter, choisir la durée (1, 3, 6, 9 mois ou 1 an), ajouter un pense-bête si utile, « Créer le QR Code ».
2. Enregistrer l'image tout de suite : elle ne sera plus affichée.
3. Dans l'application : viser le QR Code avec le viseur, puis « Ouvrir ». La signature disparaît et la date de fin s'affiche dans les paramètres.

- Un code sert à un seul téléphone. La durée démarre quand il est filmé ; un second code s'ajoute au temps restant.
- Un code pas encore utilisé s'annule depuis la liste. Un code utilisé ne se reprend pas : le téléphone ne rappelle plus le site.
- Le QR Code ne contient qu'un secret tiré au hasard : ni durée, ni nom. `/data/unlocks.json` ne garde que son empreinte SHA-256, la durée, le pense-bête et les dates.
- Internet est nécessaire au moment de filmer, plus ensuite. Si la réponse se perd, le même téléphone peut refilmer son code. Le numéro qui le permet est tiré au hasard à la première utilisation ; il ne vient pas du téléphone.
- Mot de passe : variable `UNLOCK_CODE` du service (en choisir un long) ; absente, c'est `ADMIN_TOKEN`. Dix essais par quart d'heure et par adresse, session de 12 h.
- Réinstaller l'application fait perdre l'autorisation. Seule la signature est concernée, pas le reste du Premium.
- Ce n'est pas un verrou inviolable : une application modifiée peut s'en passer.
- Absent de la version Google Play.
- Tests : `python3 -B -m unittest server/test_app.py`.

## Dans l'application

- L'application lit `/apk/latest.json` à chaque démarrage (réglage « Signaler les mises à jour »), ou à la demande dans les paramètres.
- Si `versionCode` dépasse la version installée, une plaque apparaît dans le viseur, jamais pendant une prise. « Plus tard » la ferme jusqu'au prochain démarrage. Sinon, « IROLUMA est à jour » s'affiche brièvement.
- « Télécharger » prend `/apk/<file>`, vérifie taille et SHA-256, puis ouvre l'installateur d'Android. La première fois, Android demande d'autoriser IROLUMA à installer des applications.
- Android refuse une mise à jour signée par une autre clé : garder la même clé d'un envoi à l'autre. La clé de debug actuelle est publique ; avant une diffusion large, passer à une clé privée (les testeurs devront alors réinstaller une fois).
- Version Google Play : compiler avec `-Piroluma.store=play`, sans ce mécanisme.
