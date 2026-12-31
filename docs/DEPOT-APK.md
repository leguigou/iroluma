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
| `https://iroluma.deloffre.fr/adminluma/` | page protégée : créer un QR Code qui ouvre Premium |
| `https://iroluma.deloffre.fr/apk/redeem` | (POST) validation d'un QR Code par l'application |
| `https://iroluma.deloffre.fr/u/` | page ouverte si le QR Code est filmé hors de l'application |
| `https://iroluma.deloffre.fr/adminluma/parrains/` | page protégée : paliers, ouverture et suivi du parrainage |
| `https://iroluma.deloffre.fr/p/` | conditions du parrainage, et page du parrain avec sa clé |
| `https://iroluma.deloffre.fr/i/` | invitation à envoyer aux filleuls |
| `https://iroluma.deloffre.fr/debloquer/` | les façons d'ouvrir Premium, ouverte depuis l'application |
| `https://iroluma.deloffre.fr/atelier/` | atelier de boîtiers ; `/b/` ouvre un boîtier partagé |
| `https://iroluma.deloffre.fr/atelier/incrustations/` | atelier d'incrustations ; `/o/` ouvre un modèle partagé |
| `https://iroluma.deloffre.fr/health` | état du service |

## Changer d'adresse

Les chemins (`/debloquer/`, `/atelier/`, `/apk/`…) ne bougent pas, seul le nom de domaine change.

1. Faire pointer le nouveau domaine sur le serveur.
2. `docker-compose.yml` : `BASE_URL`, et les deux règles `Host(...)`. Garder aussi l'ancien domaine : ``Host(`nouveau`) || Host(`ancien`)``. Les pages citent alors la nouvelle adresse d'elles-mêmes.
3. `core/.../data/Site.kt` : le nouveau nom dans `HOST`, l'ancien dans `FORMER`, puis `python3 tools/gen_strings.py`.
4. GitHub : `vars.APK_HUB_URL`.

Garder l'ancien domaine en service tant que des versions installées s'en servent : elles y cherchent leurs mises à jour et y valident leurs QR Codes. À essayer d'abord hors production.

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

## Ouvrir Premium par QR Code

1. Sur `/adminluma/`, se connecter, choisir la durée (1, 3, 6, 9 mois ou 1 an), ajouter un pense-bête si utile, « Créer le QR Code ».
2. Enregistrer l'image tout de suite : elle ne sera plus affichée.
3. Dans l'application : viser le QR Code avec le viseur, puis « Ouvrir ». Tout Premium s'ouvre (dès la v50), la signature disparaît et la date de fin s'affiche en haut des paramètres.

- Un code sert à un seul téléphone. La durée démarre quand il est filmé ; un second code s'ajoute au temps restant.
- Un code pas encore utilisé s'annule depuis la liste. Un code utilisé ne se reprend pas : le téléphone ne rappelle plus le site.
- Le QR Code ne contient qu'un secret tiré au hasard : ni durée, ni nom. `/data/unlocks.db` (SQLite) ne garde que son empreinte SHA-256, la durée, le pense-bête et les dates.
- Internet est nécessaire au moment de filmer, plus ensuite. Si la réponse se perd, le même téléphone peut refilmer son code. Le numéro qui le permet est tiré au hasard à la première utilisation ; il ne vient pas du téléphone.
- Mot de passe : variable `UNLOCK_CODE` du service (en choisir un long) ; absente, c'est `ADMIN_TOKEN`. Dix essais par quart d'heure et par adresse, session de 12 h.
- Réinstaller l'application fait perdre l'autorisation : il faut un nouveau QR Code.
- Ce n'est pas un verrou inviolable : une application modifiée peut s'en passer.
- Absent de la version Google Play.
- Tests : `python3 -B -m unittest server/test_app.py`.

## Parrainage

**Fermé tant que la case « Ouvrir le parrainage à tous » n'est pas cochée** dans `/adminluma/parrains/`. Fermé, personne ne devient parrain ; les inscrits et leurs filleuls continuent.

1. Le parrain : Premium, « Débloquer gratuitement », « Obtenir mon lien ». Il partage le lien ou son QR Code (`/p/`).
2. Le filleul ouvre le lien, installe l'application, revient toucher « Activer l'invitation ». Il reçoit 7 jours de Premium.
3. Il compte après sa première photo ou vidéo. Paliers de départ : 5 filleuls = 1 mois, 10 = 6 mois, 15 = 1 an, en totaux.

- Les mois gagnés commencent quand l'application du parrain les reçoit, à la suite du Premium en cours (QR Code compris). Elle relit son compteur à chaque ouverture.
- Baisser un palier récompense aussitôt ceux qui l'ont déjà. Le relever ne reprend rien.
- « Où s'arrêtent les parrains » : beaucoup de monde juste sous un palier veut dire qu'il est trop haut.
- Bloquer un parrain retire le Premium gagné par parrainage à l'ouverture suivante de l'application, et ferme son lien.
- Changer de téléphone : QR Code de secours sur `/p/`, une fois tous les 30 jours. Réinstaller sur le même téléphone suffit à tout retrouver.
- Limites : un téléphone n'est filleul qu'une fois, jamais s'il est parrain ou installé depuis plus de 30 jours ; 5 filleuls par jour, par adresse Internet et par parrain (en mémoire : un redémarrage du service remet à zéro).
- Un tricheur habile peut quand même simuler des téléphones. Le signe : une rafale « depuis 24 h » dans la liste des parrains.
- Données : `/data/referral.db` (SQLite) ne contient que des empreintes de clés et de téléphones, des codes d'invitation, des dates et des compteurs. Le journal du service garde les adresses IP, comme pour le reste du site.
- Changer la clé de signature de l'application change l'empreinte des téléphones : le faire avant l'ouverture, sinon les parrains doivent passer par leur QR Code de secours.
- À faire relire par un professionnel avant l'ouverture : règlement, information RGPD, durée de conservation.
- Code : `server/referral.py`, `app/src/site/.../Referral.kt`. Absent de la version Google Play.

## Dans l'application

- L'application lit `/apk/latest.json` à chaque démarrage (réglage « Signaler les mises à jour »), ou à la demande dans les paramètres.
- Si `versionCode` dépasse la version installée, une plaque apparaît dans le viseur, jamais pendant une prise. « Plus tard » la ferme jusqu'au prochain démarrage. Sinon, « IROLUMA est à jour » s'affiche brièvement.
- « Télécharger » prend `/apk/<file>`, vérifie taille et SHA-256, puis ouvre l'installateur d'Android. La première fois, Android demande d'autoriser IROLUMA à installer des applications.
- Android refuse une mise à jour signée par une autre clé : garder la même clé d'un envoi à l'autre. La clé de debug actuelle est publique ; avant une diffusion large, passer à une clé privée (les testeurs devront alors réinstaller une fois).
- Version Google Play : compiler avec `-Piroluma.store=play`, sans ce mécanisme.

## Pousser sans publier

Un message de commit qui contient `[essais]` lance tous les essais sans déposer d'APK : à utiliser quand l'application n'a pas changé.
