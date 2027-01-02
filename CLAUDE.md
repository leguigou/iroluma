# IROLUMA — règles permanentes

Lire d'abord ARCHITECTURE.md (où est chaque chose, où ajouter la suite), puis TODO.md (état réel) et DECISIONS.md (pourquoi).

## Produit
- Caméra vidéo argentique, hors ligne. Seules exceptions, toutes sur iroluma.deloffre.fr/apk, dans `app/src/online` et communes aux deux versions, sauf la première, dans `app/src/site` et absente de la version Play : la recherche de mise à jour, la validation d'un QR Code ouvrant Premium au moment où il est filmé, les pellicules du moment (liste et dessins lus sans aucun identifiant, gardés sur le téléphone, réglage pour couper, aucune demande lancée pendant une prise ; un téléphone d'essai, qui a filmé le QR Code de l'administration, envoie ce code, le même pour tous), le parrainage pour ceux qui y participent (jamais avant leur accord, jamais pendant une prise), et le bêta-test pour qui a filmé le QR Code de la période et donné son accord (usage par jour, pannes, journal technique, messages ; jamais d'image, de son ni de position ; rien pendant une prise ; rien après la fin de la période, sauf demander, avec la seule clé du téléphone, si un cadre de remerciement l'attend). Pas d'autre backend, ni compte, ni publicité, ni IA en ligne ou payante (aucune clé d'API, aucune image générée ; un modèle libre, livré dans l'application et exécuté sur le téléphone sans rien envoyer, est permis : aujourd'hui celui du visage, pour l'objectif Idol 85) ; aucune télémétrie hors de ce bêta-test (la bibliothèque d'achats de Google, dans la version Play seulement, envoie la sienne à Google). Toute nouvelle donnée envoyée s'écrit d'abord dans `site/confidentialite/` et docs/GOOGLE-PLAY.md.
- Le viseur est l'écran d'accueil. L'arrêt de l'enregistrement reste toujours accessible.
- Priorités, dans l'ordre : stabilité de la capture, fidélité viseur/fichier, qualité graphique, fonctions secondaires.

## Identité
- Appareil japonais 1960-1990 : métal brossé, cuir grainé, gravures, touches physiques. Voir `references/` et DESIGN_SYSTEM.md.
- Pas de Material Design, de glassmorphism, de néon, de dégradé multicolore, ni d'emoji. Une seule famille d'icônes (`Glyph`).
- Le O du logo est le soleil vermillon : jamais de second O.
- Aucun nom, logo ou habillage de marque existante.

## Technique
- Respecter ARCHITECTURE.md ; `ArchitectureTest` le vérifie. Une fonction nouvelle = une classe dans `ui/state/` (jamais dans `AppModel`), un fichier de routes dans `server/`. Un fichier qui dépasse 300 lignes se partage. Une réorganisation ne change aucun comportement. Tout fichier ajouté est nommé dans ARCHITECTURE.md.
- `core` ne dépend ni d'Android ni de Compose. `ui` ne dépend ni de CameraX ni de Media3.
- Aucune image vidéo dans Kotlin partagé ou Compose. Pas de lecture GPU → CPU par image (seule lecture admise : `CodeScanner`, une petite image par seconde dans le viseur au repos, trois pendant la recherche demandée d'un QR Code, et le viseur affiché relu une fois par seconde au repos, deux pendant cette recherche ; jamais pendant une prise ; `LightMeter`, 32 × 32 points cinq fois par seconde au plus quand un viseur optique est choisi, prise comprise ; la photo Slit Scan finie, relue une fois ; `FaceFinder`, 256 × 256 points par image quand un objectif qui suit les visages est monté, prise comprise). Pas d'allocation par image.
- Un seul moteur de rendu (`FilmRenderer`) pour viseur, enregistrement et export.
- Tout effet temporel dépend du timestamp vidéo (`FrameDynamics`), jamais de l'horloge ou de l'écran.
- Ne proposer que ce que `CameraCapabilities` a lu sur le matériel.
- Textes : `tools/strings.tsv` puis `python3 tools/gen_strings.py`. Jamais de texte en dur dans un composant.
- Pellicules et thèmes : JSON dans `ui/src/commonMain/composeResources/files`, validés par `ContentTest`. Pellicules du moment : créées dans `/adminluma/pellicules/`, contrôlées par `server/films.py` et `SeasonCatalog`. Après un changement de pellicule livrée ou de modèle : `python3 tools/gen_site_films.py`. Après un changement de shader ou de calcul du rendu : `./gradlew :core:jvmTest --tests '*SiteRenderTest*' -PwriteSite`, reporter le calcul dans `site/assets/rendu.js`, puis `node tools/gen_look_samples.js`.

## Vérifier
- `./gradlew :core:jvmTest` ; sans dépôt Google : ajouter `-Piroluma.coreOnly=true`.
- Rendu des shaders sans téléphone : `tools/shader-lab/render.js`.
- Même image partout : `SameImageTest` et `CaptureTest` comparent au viseur les photos, vidéos et exports produits (résultats dans `correspondance.txt`).
- Images du site : `bash tools/site_shots.sh`, après un changement de pellicule ou d'écran.
- La CI (`.github/workflows/android.yml`) compile l'APK, produit les captures et filme sur émulateur.
- Ne jamais annoncer comme testé sur téléphone ce qui ne l'a été que sur émulateur. Tenir TODO.md à jour.
