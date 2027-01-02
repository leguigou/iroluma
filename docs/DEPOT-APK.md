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
| `https://iroluma.deloffre.fr/adminluma/pellicules/` | page protégée : cadres et pellicules du moment |
| `https://iroluma.deloffre.fr/apk/films.json` | pellicules du moment, lues par l'application ; dessins sous `/apk/films/` |
| `https://iroluma.deloffre.fr/apk/redeem` | (POST) validation d'un QR Code par l'application |
| `https://iroluma.deloffre.fr/u/` | page ouverte si le QR Code est filmé hors de l'application |
| `https://iroluma.deloffre.fr/adminluma/parrains/` | page protégée : paliers, ouverture et suivi du parrainage |
| `https://iroluma.deloffre.fr/adminluma/beta/` | page protégée : bêta-test, messages et pannes |
| `https://iroluma.deloffre.fr/beta/` | page ouverte si le QR Code de bêta-testeur est filmé hors de l'application |
| `https://iroluma.deloffre.fr/p/` | conditions du parrainage, et page de suivi du parrain |
| `https://iroluma.deloffre.fr/s/` | page ouverte si la clé de secours est filmée hors de l'application |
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

- Serveur Python sans dépendance (`server/app.py` ; une partie par fichier, voir ARCHITECTURE.md), une image, un conteneur.
- Données dans le volume Docker `iroluma_data` (`/data/apk` et `/data/apk.json`).
- `APK_KEEP=4` : au-delà, les plus anciens sont supprimés (le fichier servi par
  `latest.apk` n'est jamais supprimé).
- `APK_PUBLIC=1` : le dépôt est ouvert à tous, sans code d'accès.
- La page `/apk/` et le dépôt d'images sont aussi dans `server/routes_depot.py`.

## Ouvrir Premium par QR Code

1. Sur `/adminluma/`, se connecter, choisir la durée (1, 3, 6, 9 mois, 1 an ou à vie), ajouter un pense-bête si utile, « Créer le QR Code ».
2. Enregistrer l'image tout de suite : elle ne sera plus affichée.
3. Dans l'application : viser le QR Code avec le viseur, puis « Ouvrir ». Tout Premium s'ouvre (dès la v50), la signature disparaît et la date de fin s'affiche en haut des paramètres.

- Un code sert à un seul téléphone. La durée démarre quand il est filmé ; un second code s'ajoute au temps restant.
- « À vie » vaut pour une installation : réinstaller l'application ou changer de téléphone demande un nouveau code, comme pour les autres durées.
- « Effacer le nom » retire d'un code utilisé le pense-bête et le lien avec le téléphone, sur demande de la personne.
- Un code pas encore utilisé s'annule depuis la liste. Un code utilisé ne se reprend pas : le téléphone ne rappelle plus le site.
- Le QR Code ne contient qu'un secret tiré au hasard : ni durée, ni nom. `/data/unlocks.db` (SQLite) ne garde que son empreinte SHA-256, la durée, le pense-bête et les dates.
- Internet est nécessaire au moment de filmer, plus ensuite. Si la réponse se perd, le même téléphone peut refilmer son code. Le numéro qui le permet est tiré au hasard à la première utilisation ; il ne vient pas du téléphone.
- Mot de passe : variable `UNLOCK_CODE` du service (en choisir un long) ; absente, c'est `ADMIN_TOKEN`. Dix essais par quart d'heure et par adresse, session de 12 h.
- Réinstaller l'application fait perdre l'autorisation : il faut un nouveau QR Code.
- Ce n'est pas un verrou inviolable : une application modifiée peut s'en passer.
- Présent aussi dans la version Google Play : ne jamais y vendre un QR Code (docs/GOOGLE-PLAY.md).
- Tests : `python3 -B -m unittest server/test_app.py`.

## Cadres et pellicules du moment

Avec une carte ou un papier, c'est un cadre : il se choisit à part, et son rendu n'est qu'un style suggéré. Sans carte, c'est une pellicule.

`/adminluma/pellicules/`, avec le même mot de passe.

1. Treize modèles sont fournis, avec leurs dates 2027. Quand une langue a son propre dessin (le français des modèles de saison), elle ne reçoit pas le texte anglais ; un texte saisi pour cette langue s'ajoute au dessin.
   Partir d'un modèle ou de « Créer un cadre ou une pellicule ». Tout commence en brouillon.
2. Régler les dates (dernier jour inclus), les noms, la cartouche, les cartes et le rendu. L'image anglaise est obligatoire ; les autres langues prennent la leur si elle existe.
   Pour tout voir avant d'activer : « Tout voir sur mon téléphone » donne un QR Code à viser avec IROLUMA, ou un bouton si l'administration est ouverte sur le téléphone. Il montre brouillons, suspendues, passées et modèles, sans dates, la dernière modifiée en premier, et se met à jour à chaque retour dans l'application. En sortir : Paramètres, « Mode essai ». « Changer ce QR Code » en fait sortir tous les téléphones.
3. « Enregistrer et activer ». Les téléphones la reçoivent à leur prochaine ouverture avec internet, quelques jours avant le début (réglage « jours à l'avance »).

- Image d'une carte : PNG ou WebP, 1 200 à 2 400 points de large, fenêtres transparentes à la place des photos (trouvées toutes seules), 4096 points et 6 Mo au plus.
- Modifier une pellicule active change les téléphones à leur prochaine ouverture. « Suspendre » la retire de la même façon ; un téléphone sans réseau la garde jusqu'à sa date de fin.
- « Masquer » retire du choix une pellicule livrée avec l'application. Original et Soleil restent toujours.
- La liste publique `/apk/films.json` ne contient ni brouillon, ni pellicule finie, ni pellicule trop lointaine.
- Données : `/data/films.db` et `/data/films/`. À sauvegarder avec le reste de `/data`.
- Aperçu des couleurs : `site/assets/rendu.js` et `moteur.json`, les shaders de l'application dans le navigateur (WebGL2). Sans WebGL2, la page le dit et le reste fonctionne.
- Code : `server/films.py` et `film_doc.py`, `site/assets/pellicules.js`, `app/src/online/.../Seasons.kt`. Commun aux deux versions.

## Parrainage

**Fermé tant que la case « Ouvrir le parrainage à tous » n'est pas cochée** dans `/adminluma/parrains/`. Fermé, personne ne devient parrain ; les inscrits et leurs filleuls continuent.

1. Le parrain : Premium, « Débloquer gratuitement », « Obtenir mon lien ». Il partage le lien, ou montre son QR Code dans l'application.
2. Le filleul ouvre le lien, installe l'application, puis dans Paramètres, « J'ai une invitation », filme le QR Code ou colle le lien (le bouton de téléchargement l'a copié) ou « Activer l'invitation » sur la page.
3. À sa cinquième photo ou vidéo depuis l'activation, il reçoit 7 jours de Premium et compte pour son parrain. Le téléphone compte les prises ; le site n'apprend que la fin. Hors ligne, c'est dit au démarrage suivant. Paliers de départ : 5 filleuls = 1 mois, 10 = 6 mois, 15 = 1 an, en totaux.

- Les mois gagnés commencent quand l'application du parrain les reçoit, à la suite du Premium en cours (QR Code compris). Elle relit son compteur à chaque ouverture.
- Baisser un palier récompense aussitôt ceux qui l'ont déjà. Le relever ne reprend rien.
- « Où s'arrêtent les parrains » : beaucoup de monde juste sous un palier veut dire qu'il est trop haut.
- « Effacer un parrainage » répond à une demande d'effacement : le lien d'invitation suffit, c'est sans retour.
- Bloquer un parrain retire le Premium gagné par parrainage à l'ouverture suivante de l'application, et ferme son lien.
- « Récupérer mon parrainage » : même téléphone, le site le reconnaît ; nouveau téléphone, filmer le QR Code de « Changer de téléphone » affiché par l'ancien ; téléphone perdu, choisir l'image de ce QR Code enregistrée à l'avance. Un changement tous les 30 jours. Sans image ni ancien téléphone, rien ne permet de prouver qui était le parrain.
- Trois codes : l'invitation (`/i/`, publique), le lien de suivi (`/p/`, lit le compteur et ne change rien), la clé de secours (`/s/`, secrète, déplace tout). Le lien de suivi est un condensé de la clé : il ne permet pas de la retrouver.
- Limites : un téléphone n'est filleul qu'une fois, jamais s'il est parrain ou installé depuis plus de 30 jours ; 5 filleuls par jour, par adresse Internet et par parrain (en mémoire : un redémarrage du service remet à zéro).
- Un tricheur habile peut quand même simuler des téléphones. Le signe : une rafale « depuis 24 h » dans la liste des parrains.
- Données : `/data/referral.db` (SQLite) ne contient que des empreintes de clés et de téléphones, des codes d'invitation, des dates et des compteurs. Les adresses IP sont dans `/data/journal/`, un fichier par jour, effacé au bout de 30 jours (`server/journal.py`), comme pour le reste du site ; la sortie du service ne les montre pas.
- Changer la clé de signature de l'application change l'empreinte des téléphones : le faire avant l'ouverture, sinon les parrains doivent passer par leur QR Code de secours.
- À faire relire par un professionnel avant l'ouverture : règlement, information RGPD, durée de conservation.
- Code : `server/referral.py`, `app/src/online/.../Referral.kt`. Commun aux deux versions.

## Bêta-test

Dans `/adminluma/beta/`, trois onglets.

- **Période** : un nom, deux dates, Premium prêté ou non. Une seule période à la fois, un seul QR Code pour tous. Il apparaît à l'ouverture et reste affiché.
  - « Nouveau QR Code » : l'ancien n'inscrit plus personne, les testeurs déjà inscrits restent.
  - « Exclure » : le téléphone redevient comme les autres à sa prochaine ouverture avec internet, et ne peut pas revenir pendant la période, même réinstallé.
  - « Clôturer », ou la date de fin : tout le monde redevient comme avant. Une période close ne se rouvre pas ; la suivante a un nouveau QR Code, que tous doivent filmer.
  - « Cadre de remerciement » : toucher un des quatre cuirs, vérifier dans l'éditeur, puis « Enregistrer et activer ». À la fin de la période, les testeurs qui ont 3 jours d'usage et au moins 1 message le reçoivent à l'ouverture suivante de l'application. La liste dit ce qui manque à chacun. Le cadre peut aussi être préparé après la clôture, depuis la période passée, dans les 90 jours.
- **Messages** : un ticket par message. États : nouveau, à faire, en cours, résolu, sans suite. Notes et version qui corrige, avec l'historique. Le testeur n'en voit rien. « Liste à traiter, en texte » sort les tickets ouverts sans les noms.
- **Pannes** : fermetures brutales, blocages et erreurs, regroupés ; « Créer un ticket » pour en suivre une.

Côté application : rien n'est noté ni envoyé avant l'accord. Ensuite, `/apk/beta/sync` est joint à l'ouverture, en quittant l'application et à l'envoi d'un message, jamais pendant une prise. Une réponse 410 met fin au test sur ce téléphone. Ensuite, `/apk/beta/gift` est demandé à l'ouverture, avec la seule clé, jusqu'à une réponse : 200 le cadre, 202 pas encore prêt, 404 rien.

- Données : `/data/beta.db` (téléphones sous forme d'empreintes, surnom, modèle, usage par jour, pannes), effacées 90 jours après la période ; `/data/tickets.db`, gardé. À sauvegarder avec le reste.
- À faire relire par un professionnel : texte de l'accord, information RGPD, durée de conservation.
- Code : `server/beta.py`, `tickets.py`, `routes_beta.py`, `beta_pages.py`, `app/src/online/.../Beta.kt`, `BetaLog.kt` et `BetaGifts.kt`. Commun aux deux versions.

## Dans l'application

- L'application lit `/apk/latest.json` à chaque démarrage (réglage « Signaler les mises à jour »), ou à la demande dans les paramètres.
- Si `versionCode` dépasse la version installée, une plaque apparaît dans le viseur, jamais pendant une prise. « Plus tard » la ferme jusqu'au prochain démarrage. Sinon, « IROLUMA est à jour » s'affiche brièvement.
- « Télécharger » prend `/apk/<file>`, vérifie taille et SHA-256, puis ouvre l'installateur d'Android. La première fois, Android demande d'autoriser IROLUMA à installer des applications.
- Clé privée : `bash tools/signing_key.sh`, une fois, sur son ordinateur. Dès que les secrets `IROLUMA_KEYSTORE_B64` et `IROLUMA_KEYSTORE_PASSWORD` existent, la CI dépose la version de diffusion signée au lieu de l'APK de test. C'est une autre application pour Android (`com.iroluma.camera`) : désinstaller l'ancienne à la main. Essayer d'abord l'APK sur un téléphone.
- Android refuse une mise à jour signée par une autre clé : garder la même clé d'un envoi à l'autre. La clé de debug actuelle est publique ; avant une diffusion large, passer à une clé privée (les testeurs devront alors réinstaller une fois).
- Version Google Play : compiler avec `-Piroluma.store=play`, sans ce mécanisme. Voir docs/GOOGLE-PLAY.md.

## Pousser sans publier

Un message de commit qui contient `[essais]` lance tous les essais sans déposer d'APK : à utiliser quand l'application n'a pas changé.
