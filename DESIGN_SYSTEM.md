# Design system

Références : `references/boitiers.jpg`, `menus.jpg`, `logo.jpg`. Objectifs de rendu, jamais utilisées comme images de fond.

- **Matières** (`Materials.kt`) : `metalPlate`, `leather`, `cell`, `groove`. Lumière toujours en haut à gauche.
- **Boîtiers** : huit, décrits dans `tools/gen_content.py` (`body`) : métal, cuir, couture, couronne, forme des touches, inspiration. L'ergonomie est commune ; seules les matières changent. **Heritage** (cuir cognac, aluminium) est l'identité principale : icône, boîtier par défaut, captures du Store. Contrastes vérifiés par `ContentTest.everyBodyIsReadable`.
- **Commandes** : `PhysicalKey`, `DialKey`, `FnDial` (rainure orange gravée : ombre en haut, arête claire en bas, lumière fixe quand elle tourne), `ShutterButton`, `ExposureRuler`, `DialRuler`, `SelectMark`, `Screw`, `CartridgeView`.
- **Tiroirs** : la plaque de commandes s'ouvre vers le haut ; viseur et déclencheur restent visibles.
- **Viseurs optiques** : `FinderView`, cotes d'un dépoli de 24 × 36. Traits de 1 à 1,5 dp, contour de 0,5 dp à 35 % : clair autour du noir, sombre autour du blanc. Diodes rouges, afficheur vert. Ils cèdent la place aux témoins, à la réserve de film et à la bague de zoom.
- **Cadres illustrés** : des bords vivants plutôt que des rectangles. Papier déchiré, photos un peu de travers, un objet, un animal ou un mot qui dépasse légèrement sur l'image ; la photo reste toujours bien visible. Exemple : `tools/gen_beta_frame.js`.
- **Typographie** : Barlow (gravures, valeurs), Yellowtail (étiquettes de cartouche seulement).
- **Icônes** : `Glyph`, grille 24, trait 1,7.
- **Rouge** : déclencheur, enregistrement, soleil ; parmi les touches, suppression seulement. **Ambre** (couleur active du boîtier) : état actif, touche principale d'un écran (« Partager »). **Orange** : repère d'exposition.
- **Accessibilité** : cibles ≥ 44 dp (48 pour les commandes principales), libellés, réglettes ajustables au lecteur d'écran, animations coupées si le système le demande.

Logo (mot IROLUMA) : `LogoPaths` (Compose), `branding/*.svg`.
Icône : platine métal, cuir orange, déclencheur rouge et diaphragme blanc. Image fournie `branding/icone-source.png`, déclinée par `python3 tools/gen_icon.py` ; version unie `ic_launcher_mono`.
