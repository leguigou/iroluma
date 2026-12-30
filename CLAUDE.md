# IROLUMA — règles permanentes

Lire d'abord TODO.md (état réel) puis DECISIONS.md (pourquoi).

## Produit
- Caméra vidéo argentique, hors ligne. Seule exception : la recherche de mise à jour sur iroluma.deloffre.fr/apk (`app/src/site`), absente de la version Play. Pas de backend, compte, télémétrie, publicité, ni IA.
- Le viseur est l'écran d'accueil. L'arrêt de l'enregistrement reste toujours accessible.
- Priorités, dans l'ordre : stabilité de la capture, fidélité viseur/fichier, qualité graphique, fonctions secondaires.

## Identité
- Appareil japonais 1960-1990 : métal brossé, cuir grainé, gravures, touches physiques. Voir `references/` et DESIGN_SYSTEM.md.
- Pas de Material Design, de glassmorphism, de néon, de dégradé multicolore, ni d'emoji. Une seule famille d'icônes (`Glyph`).
- Le O du logo est le soleil vermillon : jamais de second O.
- Aucun nom, logo ou habillage de marque existante.

## Technique
- `core` ne dépend ni d'Android ni de Compose. `ui` ne dépend ni de CameraX ni de Media3.
- Aucune image vidéo dans Kotlin partagé ou Compose. Pas de lecture GPU → CPU par image. Pas d'allocation par image.
- Un seul moteur de rendu (`FilmRenderer`) pour viseur, enregistrement et export.
- Tout effet temporel dépend du timestamp vidéo (`FrameDynamics`), jamais de l'horloge ou de l'écran.
- Ne proposer que ce que `CameraCapabilities` a lu sur le matériel.
- Textes : `tools/strings.tsv` puis `python3 tools/gen_strings.py`. Jamais de texte en dur dans un composant.
- Pellicules et thèmes : JSON dans `ui/src/commonMain/composeResources/files`, validés par `ContentTest`.

## Vérifier
- `./gradlew :core:jvmTest` ; sans dépôt Google : ajouter `-Piroluma.coreOnly=true`.
- Rendu des shaders sans téléphone : `tools/shader-lab/render.js`.
- La CI (`.github/workflows/android.yml`) compile l'APK, produit les captures et filme sur émulateur.
- Ne jamais annoncer comme testé sur téléphone ce qui ne l'a été que sur émulateur. Tenir TODO.md à jour.
