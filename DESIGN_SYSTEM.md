# Design system

Références : `references/boitiers.jpg`, `menus.jpg`, `logo.jpg`. Objectifs de rendu, jamais utilisées comme images de fond.

- **Matières** (`Materials.kt`) : `metalPlate`, `leather`, `cell`, `groove`. Lumière toujours en haut à gauche.
- **Commandes** : `PhysicalKey`, `ShutterButton`, `ExposureRuler`, `DialRuler`, `SelectMark`, `Screw`, `CartridgeView`.
- **Tiroirs** : la plaque de commandes s'ouvre vers le haut ; viseur et déclencheur restent visibles.
- **Typographie** : Barlow (gravures, valeurs), Yellowtail (étiquettes de cartouche seulement).
- **Icônes** : `Glyph`, grille 24, trait 1,7.
- **Rouge** : déclencheur, enregistrement, soleil, suppression. **Ambre** : état actif. **Orange** : repère d'exposition.
- **Accessibilité** : cibles ≥ 44 dp (48 pour les commandes principales), libellés, réglettes ajustables au lecteur d'écran, animations coupées si le système le demande.

Logo : `LogoPaths` (Compose), `branding/*.svg`, icône adaptative et monochrome dans `app/src/main/res`.
