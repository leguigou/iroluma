# Architecture d'IROLUMA

Guide à lire en premier par toute personne, ou tout assistant, qui modifie le code.
Ordre de lecture : ce fichier, TODO.md (état réel), DECISIONS.md (pourquoi), puis seulement les fichiers concernés.
Les règles marquées ✔ sont vérifiées par `ArchitectureTest` (`./gradlew :core:jvmTest`) : un essai rouge dit quel fichier a quitté sa place.

## 1. Le plan en une minute

```
app ──► ui ──► core ◄── engine-android ◄── app          site/ + server/ (autre programme, même dépôt)
```

| Module | Métier | Ne connaît jamais |
|---|---|---|
| `core` | Règles, calculs, contrats. Kotlin pur, essayable sans téléphone | Android, Compose, les autres modules ✔ |
| `ui` | Ce qu'on voit et l'état de l'application | CameraX, Media3, OpenGL, `app`, `engine` ✔ |
| `engine-android` | Caméra, GPU, encodage, rangement des fichiers | `ui`, Compose, `app` ✔ |
| `app` | Relie les trois ; permissions, sélecteurs, réseau (`src/online`) | |
| `server/` | Site, administration, dépôt d'APK. Python sans dépendance | |
| `site/` | Pages publiques et ateliers. JavaScript sans dépendance | |
| `tools/` | Générateurs de contenus, de textes et d'images (`gen_ocean_drive.js`, `gen_beta_frame.js` : dessins de ces cadres) | |

**Trois phrases à retenir.** L'interface n'envoie que des réglages ; l'état revient par des `StateFlow`. Un seul moteur de rendu sert au viseur, à l'enregistrement et à l'export. Une fonction = un fichier qui porte son nom.

## 2. Où mettre quoi

| Je veux… | J'écris ici | Et je pense à |
|---|---|---|
| Une fonction nouvelle (état + actions) | une classe dans `ui/state/`, construite par `AppModel` | § 4 |
| Un écran | `ui/screens/NomScreen.kt`, une entrée dans `Screen` (`Navigation.kt`), une ligne dans `App.kt` | une capture dans `ScreenshotTest` |
| Une pièce commune à plusieurs écrans | `ui/parts/` si elle connaît l'application, `ui/design/` si c'est de la matière pure | |
| Un tiroir du viseur | une entrée dans `Panel`, un composant dans `ui/camera/` | `CameraScreen.kt` l'ouvre |
| Un réglage enregistré | `AppSettings` (`core/data/Settings.kt`), avec une valeur par défaut | `AppSettings.VERSION` et `migrated()` si le sens d'un ancien réglage change |
| Un message bref | une entrée dans `Notice`, son texte dans `parts/NoticeBar.kt` | |
| Un texte | `tools/strings.tsv`, puis `python3 tools/gen_strings.py` | six langues |
| Une pellicule, un boîtier, un objectif | un JSON dans `ui/src/commonMain/composeResources/files` | `ContentTest`, puis `python3 tools/gen_site_films.py` |
| Un cadre photo | `PrintFrame` et `Print` (`core/look/PrintFrame.kt`), son dessin dans `PrintLab` | `SameImageTest` |
| Un effet visuel | `FilmUniforms` (calcul) et `Shaders` (GLSL), jamais dans l'interface | `SiteRenderTest -PwriteSite`, puis `site/assets/rendu.js` |
| Un service du téléphone | une méthode dans `AppPlatform` (`ui/state/Platform.kt`), réalisée par `AndroidPlatform` et `DemoPlatform` | |
| Une demande au réseau | `app/src/online` uniquement ✔, commun aux deux versions ; `Network.kt` joint le site. La page `site/confidentialite/` et docs/GOOGLE-PLAY.md le disent | jamais pendant une prise |
| Une adresse du site | un `server/routes_nom.py` ; ses règles et sa base dans un module sans HTTP ✔ | un essai dans `server/test_app.py` |

## 3. Les dossiers, du bas vers le haut ✔

Un dossier n'utilise que ceux écrits **avant** lui. Aucune boucle. Si une pièce manque plus bas, on la descend ; on n'importe jamais vers le haut.

### `core` : model < look < render < camera < data

- **model** : mots de base. `Capture` (formats, modes, réglages manuels), `Theme`, `Logo`.
- **look** : ce qui décrit une image. `FilmProfile` (pellicule), `Lens`, `Lut` (`LutBaker`), `PrintFrame` et `FilmCard` (tirages et cartes), `Overlay` (date, affichages d'époque) et `Osd` (leur tracé), `FilmBorder`, `Finder` (viseurs optiques), `Distance`, `ShutterSound`, `Signature`, `PhotoNote`.
- **render** : calculs d'image communs à tous les moteurs. `Shaders`, `LensShader` (recadrage, courbure et bords), `SkinShader` (la peau lissée des objectifs beauté), `Portrait` (visage embelli sur une photo : `FaceGrid` le réduit, `Complexion` fait le teint, `UnderEyes` les cernes, `Features` le regard, les dents, les lèvres et les joues), `FaceTrack` (suivi des visages), `FaceMesh` (leurs points et contours) et `FaceShaders` (leur maquillage) pour l'objectif à l'essai Idol 85, `LightShaders` (étoile, bokeh, nuit, prisme, miniature), `FilmUniforms`, `FrameDynamics` (tout ce qui bouge dépend de l'heure de l'image), `Framing`, `Orientation`, `GrainTexture`, `SlitScan`, `StereoMatch`, `PhotoZoom`.
- **camera** : le contrat `CameraEngine` et ses états, `WideLens`, `ZoomScale`, `Scales`, `ColorTemperature`.
- **data** : ce qui est enregistré, échangé ou vendu. `Settings`, `Media` (prises), `Content` (catalogue), `Kit` (pellicule et cadre, choisis séparément : toutes les règles entre les deux), `Season`, `Gift` (cadre remis aux testeurs), `Export`, `DevelopJob`, `DevelopQueue`, `Backup`, `RecipeCode`, `BodyCode`, `OverlayCode`, `PhotoNotes`, `Unlock`, `Referral`, `Beta`, `Update`, `Search`, `Site` (seule adresse du site).

### `engine-android` : gl < data < media < camera

- **gl** : `FilmRenderer`, l'unique moteur ; `LightPasses`, ses petites passes d'étoile et de flou ; `GlObjects`, images et programmes du GPU (`Variants` : version courante, et complète pour les objectifs de beauté et de lumière) ; `LookSlot` (rendu prêt pour le GPU), `OsdPainter`, `Egl`, `FacePass` (maquillage d'un visage suivi), `FaceModel` (le modèle de visage, dans `src/main/resources/face`, exécuté par LiteRT), et les trois seules lectures GPU → CPU permises, `CodeScanner`, `LightMeter` et `FaceFinder`.
- **data** : `Stores`, réglages et planche dans DataStore.
- **media** : `StillDeveloper`, `FaceCare` (visages repérés par Android, pour `Portrait`), `PhotoLab`, `PrintLab` (photos), `AndroidExportEngine`, `FilmVideoEffect`, `AndroidPlayer` (vidéos), `Albums`.
- **camera** : `AndroidCameraEngine` (session CameraX), `FilmSurfaceProcessor`, `Capabilities`.

### `ui` : state < design < parts < (camera, screens) ; `App` au sommet

- **state** : aucune ligne d'affichage. `AppModel` est le noyau (état partagé, navigation, retours au toucher, réglages) ; chaque fonction a sa classe :

| Dans le code | Classe | Rôle |
|---|---|---|
| `model.films` | `Films` | Pellicule, objectif, LUT chargés ; rendu complet (`look`) |
| `model.shooting` | `Shooting` | Déclencheur, modes, formats, lumière, événements du moteur |
| `model.recipes` | `RecipeBook` | Recettes enregistrées et reçues |
| `model.workshop` | `Workshop` | Boîtiers et incrustations installés |
| `model.seasons` | `SeasonFilms` | Pellicules du moment, dates, mode essai |
| `model.developments` | `Developments` | Développements, reprise après interruption |
| `model.gallery` | `Gallery` | Planche, place retrouvée, passage d'une prise à l'autre, import, nettoyage |
| `model.sharing` | `Sharing` | Partage et copie signée |
| `model.reveal` | `Reveal` | Photo montrée dès la prise, puis rangée dans la miniature |
| `model.codes` | `Codes` | QR Codes, liens, fichiers reçus |
| `model.referrals` | `Referrals` | Parrainage |
| `model.backups` | `Backups` | Sauvegarde, restauration, transfert |
| `model.news` | `News` | Pellicules, cadres et objectifs arrivés depuis la dernière ouverture, annoncés une fois |
| `model.betaTests` | `BetaTests` | Bêta-test : accord, messages, journal technique, cadre de remerciement |

  `Navigation` contient `Screen`, `Panel`, `Notice` ; `Platform` contient `AppPlatform`, tout ce que l'interface attend du téléphone.
- **design** : matière et pièces dessinées, sans rien savoir de l'application. `Skin`, `Materials`, `Dials`, `ShutterButton`, `ZoomRing`, `ModeSwitch`, `Rulers`, `Icons` (`Glyph`), `CartridgeView`, `LensView`, `OsdView`, `Needle`, `RecipeArt`.
- **parts** : pièces communes qui lisent `AppModel`. `Common` (page, touche, confirmation), `Layout` (pages toutes faites : qui défile, d'ajout ; filet, creux, message en bas), `Shelves` (rangées de pellicules et d'objectifs), `FrameShelf` (rangée des cadres), `Controls`, `QuickControls`, `NoticeBar`, `SeasonNotes`, `Titles`, `Plate`, `Daylight`, `SwitchRow` (interrupteur), `ActionKey` (grande touche nommée), `PreparingCard` (copie signée en cours, avant la liste des applications).
- **camera** : l'écran d'accueil. `CameraScreen` (mise en page), `Viewfinder`, `Hud`, `ControlPlate`, `Drawers`, `KitPanels`, `QuickPanel`, `RecipeBar`, `FinderView`, `PoseViews`, `ScanView`, `FoundCard`, `UpdateCard`, `NewsCard` (les nouveautés), `ResultView` (la photo en grand dès la prise et son trajet vers la miniature).
- **screens** : les autres écrans, un fichier par sujet (`GalleryScreen` : la planche ; `PlayerScreen` : une prise à l'écran). `camera` et `screens` ne s'utilisent pas entre eux ✔.

### `app`

- `src/main` : `IrolumaApplication`, `MainActivity`, `AndroidPlatform`, `AndroidBackupVault`, `BackupArchive`, `CacheFiles`, `Recipes` (QR et images de recettes), `SignedCopy`, `Feedback` (vibrations et bruits).
- `src/online` : tout le réseau, commun aux deux versions. `Network` (lire un fichier, poser une question), `Unlock`, `Seasons`, `Referral`, `Beta` (échanges du bêta-test), `BetaLog` (journal et pannes, sans réseau), `BetaGifts` (cadres de remerciement).
- `src/site` : `Updates` (mise à jour intégrée) et `Store` sans boutique. `src/play` : `Updates` vide, que Google impose, `Store` et `PlayPurchaseManager` ; on construit cette version avec `-Piroluma.store=play`. Essais propres à chacune : `src/siteTest`, `src/playTest`.

### `server`

`app.py` assemble et démarre. `config.py` (environnement, limites), `store.py` (bases ouvertes et verrou), `database.py` (ouverture d'une base SQLite), `base.py` (réponses), `journal.py` (visites avec adresses, effacées au bout de 30 jours), `depot.py` (APK sur le disque), `qr.py`, `formats.py`.
Une partie du service = un fichier de routes avec ses pages : `routes_admin.py`, `routes_films.py`, `routes_referral.py`, `routes_beta.py` (ses pages sont dans `beta_pages.py`), `routes_depot.py`, `routes_site.py`.
Données et règles, sans HTTP ni HTML ✔ : `unlocks.py`, `referral.py`, `films.py` (stockage) avec `film_doc.py` (contrôle d'un cadre), `beta.py` (périodes, téléphones, usage, pannes, qui mérite le cadre), `tickets.py` (messages et suivi). `qrcodegen.py` est une copie réduite (MIT), comme `site/assets/qrcode.js` : voir DECISIONS.md, 109. Essais : `test_app.py`.

## 4. Ajouter une fonction : le modèle à suivre

```kotlin
// ui/state/Films.kt, RecipeBook.kt… ont tous cette forme
/** Une phrase : le métier de cette classe. */
class Machin internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    internal fun start() { scope.launch { /* seulement s'il faut suivre quelque chose dès l'ouverture */ } }
    private val _etat = MutableStateFlow(0)
    val etat: StateFlow<Int> = _etat                 // l'écran lit
    fun action() { app.click(); _etat.value++ }      // l'écran appelle
}
```

1. Le calcul qui peut vivre sans téléphone va dans `core`, avec son essai.
2. La classe va dans `ui/state/`, une ligne `val machin = Machin(this, scope)` dans `AppModel`, et `machin.start()` dans son `init` si besoin. Rien d'autre dans `AppModel` ✔.
3. Une autre classe ne modifie jamais son état : elle appelle une fonction (`offer(…)`, `receive(…)`).
4. L'écran appelle `model.machin.action()`.
5. Un essai dans `AppModelTest`, une capture dans `ScreenshotTest`.
6. Ce guide, TODO.md, et DECISIONS.md si un choix a été fait.

Pour l'administration ou le site : `routes_nom.py` avec `get_nom` et `post_nom` (elles rendent `True` si la demande était pour elles), puis son nom dans `Handler`, `GETS` et `POSTS` de `app.py`.

## 5. Le trajet d'une image

```
capteur ► SurfaceTexture ► FilmRenderer ─► viseur
                                 └──────► encodeur (CameraX Recorder) ► MediaStore
photo ► PhotoLab ► StillDeveloper (FilmRenderer) ► PrintLab (papier, cadre) ► MediaStore
vidéo existante ► Media3 ► FilmRenderer ► lecteur ou Transformer ► nouveau fichier
```

Réglages ► `Films` ► `LookResolver.resolve` ► `ResolvedLook` ► `CameraEngine.setLook` ► `LookSlot` ► `FilmRenderer`.
En retour : `EngineState` (ce qui dure) et `EngineEvent` (ce qui arrive une fois), reçu par `Shooting`.

Jamais d'image dans Kotlin partagé ou Compose, jamais de lecture GPU → CPU par image, jamais d'objet créé par image.

## 6. Tenir le code en ordre

- **300 lignes par fichier** ✔. Au-delà, il a deux métiers : sortir le second dans un fichier voisin. Les fichiers plus anciens ont un plafond écrit dans `ArchitectureTest` ; il ne fait que baisser.
- **Tout fichier de ces dossiers est nommé dans ce guide** ✔. En ajouter un, c'est ajouter son nom ici.
- **Déplacer, puis changer.** Une réorganisation ne modifie aucun comportement : mêmes captures au pixel près, mêmes essais. Le changement vient dans un envoi séparé.
- **Le plus bas possible.** Une règle dans `core` s'essaie en une seconde ; dans l'interface, en une minute ; dans le moteur, sur un téléphone.
- **Une seule source.** Adresse du site, textes, pellicules, calcul du rendu : un seul endroit, des copies produites par `tools/`.
- **Pas d'abstraction d'avance.** Une interface n'existe que s'il y a deux réalisations, essais compris.
- **Un commentaire dit pourquoi**, pas ce que fait la ligne.

## 7. Ce qui reste à améliorer

À traiter quand on y travaille, pas pour le plaisir :

- `AndroidCameraEngine` (800 lignes) réunit session, reprise après panne, réglages manuels, vidéo et photo. Il n'est essayable que sur un téléphone ou un émulateur, et la stabilité de la prise passe avant tout : on en sort une partie seulement avec les essais `CaptureTest` verts avant et après, une partie à la fois. Première candidate : les réglages manuels.
- `Osd` et `Shaders` sont longs mais d'un seul tenant. `AndroidPlatform` est long parce que `AppPlatform` est large : ses sélecteurs de fichiers pourraient former une classe.
- `site/assets/rendu.js` recopie à la main le calcul de `core/render` ; `tools/gen_look_samples.js --check` et `SiteRenderTest` détectent un écart, sans l'empêcher.
- Le moteur iOS n'existe pas encore (IOS_SETUP.md).

## 8. Vérifier avant d'envoyer

```
./gradlew :core:jvmTest                                   règles, calculs, contenus, architecture
./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true   logique et captures d'écran
./gradlew :app:testDebugUnitTest --tests '*PlayStoreTest*' -Piroluma.store=play    version Google Play
python3 -B -m unittest server/test_app.py                 site et administration
node tools/gen_look_samples.js --check                    même rendu sur le site
```

La compilation GitHub filme en plus sur émulateur (`CaptureTest`, `SameImageTest`). Un envoi sans étiquette publie l'application à tous ; `[essais]` dans le message lance les essais sans publier. Détails : TESTING.md et docs/DEPOT-APK.md.
