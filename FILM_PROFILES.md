# Pellicules

Un profil = un JSON dans `ui/src/commonMain/composeResources/files/profiles`, déclaré dans `index.json`. Ce sont des interprétations originales, pas des reproductions mesurées de films du commerce.

## Passes GPU
1. **Source** : image droite dans une texture ; tenue si `visualFps` > 0.
2. **Hautes lumières** puis **flous** serré et large, en définition réduite.
3. **Finition**, une seule passe : instabilité → optique (aberration, netteté, ou bande magnétique) → halation, bloom, diffusion, scintillement et vignettage en lumière quasi linéaire → LUT 3D → grain → fuites, poussières, rayures → date.

## Couleur (`color`)
`LutBaker` calcule une LUT 33³ : exposition et balance en linéaire, mélangeur noir et blanc, six teintes (rouge, jaune, vert, cyan, bleu, magenta : `hueSat`, `hueShift`, `hueLum`), courbe, noirs relevés, saturation selon la densité, virages. L'intensité mélange avec l'identité. La LUT utilisateur `.cube` (3D, 2 à 65) s'applique ensuite, puis exposition, contraste et saturation de l'utilisateur.

## Effets (0 à 1 sauf mention)
`grain.amount`, `grain.size` (0,4 à 4), `grain.color`, `halation`, `bloom`, `diffusion`, `vignette`, `aberration`, `sharpness` (-1 à 1), `dust` (saletés, taches, poils, densité inégale), `sparkle` (éclats d'argent), `scratches`, `lightLeaks`, `weave`, `flicker`, `visualFps`, `analog` (VHS, MiniDV).

## Objectifs virtuels
Dix-huit JSON, dont un à l'essai (`trial`, montré seulement en mode essai), dans `files/lenses`, indépendants de la pellicule et du boîtier. `crop`, `distortion`, `edgeBlur`, `swirl`, `streak` (traînées), `mist` (auréoles), `contrast`, `skin` (peau lissée, et visage soigné en photo), `makeup` (maquillage léger, en photo), `face` (maquillage d'un visage suivi, partout), `star` (étoiles ; `points` : 4, 6 ou 8 branches), `bokeh`, `miniature`, `prism` et `night` sont propres à l'objectif ; `vignette`, `fringe`, `softness`, `bloom`, `diffusion`, `halation` s'ajoutent à ceux de la pellicule sans dépasser 1. La force (0 à 100 %) est gardée par objectif. `format` : l'objectif impose un format et le rend quand on le retire.
Limites : pas de profondeur de champ simulée (Portrait 50 adoucit les bords, il ne détoure pas le sujet ; Bokeh 75 fond le tour de l'image, où que soit le sujet) ; `crop` recadre, donc perd un peu de définition ; les chiffres des noms évoquent un caractère, pas une focale mesurée.

## Cadres
`frame` (ou `cards`) donne un tirage (`PrintFrame`), réuni par `PrintLab`. Le profil se choisit alors dans l'onglet Cadre, avec n'importe quelle pellicule : son `look` n'est qu'un style suggéré. Règles : `core/data/Kit.kt`. En vidéo, le cadre est mis de côté.
Exception : `NEGATIVE` reste une pellicule, réservée à la photo ; ses couleurs sont sa raison d'être.
Un profil dont `display` est `CAMCORDER`, `MINIDV` ou `SURVEILLANCE` ne figure pas dans le tiroir en photo, seulement dans « Toutes les pellicules ».

| Cadre | Poses | Ce qui se passe |
|---|---|---|
| Instant Camera, Postcard | 1 | photo sur son papier |
| Photobooth | 4 | quatre poses sur une feuille |
| Stereo 3D | 2 | se décaler d'environ 6 cm vers la droite entre les deux ; vues calées puis teintées en rouge et cyan |
| Double Exposure | 2 | la lumière des deux poses s'ajoute |
| Half Frame | 2 | deux vues debout sur un négatif, fine bande noire |
| Memory Strip | 4 | bande verticale, chaque souvenir garde sa date |
| Passport | 1 | la même photo six fois ; repère de visage dans le viseur |
| Kaleido | 1 | miroirs (`mirrors`) dans l'optique |
| Slit Scan | 1 | cinq secondes, ligne par ligne ; un second appui achève |
| Negative Color, Negative Mono | 1 | inversion (`color.negative`) et perforations |

## Cadres et pellicules du moment
Avec une carte ou un papier, c'est un cadre ; sinon, une pellicule. Même format JSON, reçu du site (`SeasonCatalog`), avec un identifiant en `ev-`. En plus : `names` (nom par langue), `cartridge.art` (dessin par langue ; `cartridge.label` si ce n'est que l'étiquette) et `cards`.

Une carte (`FilmCard`) : `shape` (format demandé au viseur), `width` et `height` du dessin, `cells` (1 à 8 emplacements `x y w h r`, en points du dessin), `shots`, `art`, `above` (dessin devant les photos), `paper`. Une carte par format au plus. `PrintLab.card` agrandit le tirage pour que chaque photo garde environ 1 200 points de petit côté, dans la limite de 12 millions de points.

## Affichage d'époque
`display` (CINE, CAMCORDER, MINIDV, DIGITAL) : affichage proposé quand l'utilisateur laisse « Selon la pellicule ». `core/look/Overlay.kt` décrit chaque affichage en tracés, dessinés à l'identique par le moteur et par le viseur. Caractères originaux, sans police embarquée. Les dispositions s'inspirent des usages relevés dans des notices (dos dateurs, caméscopes, MiniDV, Super 8), sans copier un appareil précis. L'affichage « numérique 2010 » est une **interprétation**. La réserve de film Super 8 est calculée d'après la durée (15 m, 200 s à 18 i/s), pas mesurée.

## Signature
`FilmRenderer.watermark` dessine le logo une fois, en bas à droite, après tous les effets. Visible dans le viseur comme dans le fichier ; seule la version premium peut la retirer (`Entitlements`). Un original enregistré sans effets n'en a pas : elle s'ajoute au développement.

## Juger un profil sans téléphone
```
./gradlew -Piroluma.coreOnly=true :core:jvmTest --tests '*exportShaderLab*' -PshaderLabOut=$PWD/tools/shader-lab/out
node tools/shader-lab/render.js photo.png planche.png all 1 540
```
L'atelier exécute les vrais shaders et les vraies LUT dans Chromium.

## Flamingo 400
Ambiance de station balnéaire des années 80, demandée d'après les affiches d'un jeu vidéo : rose, corail, mauve, turquoise. Réglée à l'œil sur cinq images (jour, coucher de soleil, nuit, visage, architecture), sans relevé de couleurs ni image du jeu ; le nom ne cite aucune marque. Les jaunes et les verts bougent peu, sinon les feuillages virent à l'automne et les cheveux au vert.

## Série « Epoca »
Dix profils, un par décennie de 1930 à 2020, sur l'idée du sélecteur d'époques des caméras instantanées récentes (référence demandée : instax mini Evo Cinema). Le curseur Intensité joue le rôle de la molette de degré.

| Décennie | Parti pris | Origine de l'indication |
|---|---|---|
| 1930 | noir et blanc pâle, gros grain, scintillement, 16 i/s | tons pâles et granuleux, scintillement (presse) |
| 1940 | trichromie, rouges laqués, turquoise | procédé trois couleurs (presse japonaise) |
| 1950 | téléviseur noir et blanc | **interprétation** |
| 1960 | 8 mm, couleurs qui virent, cadre qui saute, 18 i/s | film 8 mm (presse) |
| 1970 | téléviseur couleur, débordements, balayage | tube cathodique couleur (presse) |
| 1980 | négatif couleur 35 mm | négatif 35 mm (presse) |
| 1990 | caméscope à bande | **interprétation** |
| 2000 | premiers appareils numériques | **interprétation** |
| 2010 | application photo de smartphone | applications photo (presse) |
| 2020 | net, riche, sans défaut | image nette et riche (presse) |

Réglée à partir de descriptions écrites, sans comparaison image à image avec l'appareil. Aucune LUT ni ressource de l'appareil n'est utilisée.
