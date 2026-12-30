# Boîtiers

Un thème = un JSON dans `files/themes`, déclaré dans `index.json`. Aucune logique à modifier.

- `metal`, `leather` : nom de texture et teinte. Les textures sont des tuiles grises neutres (`tools/gen_textures.py`), teintées une fois au chargement.
- `engraving`, `icon`, `filmIcon`, `accent` : gravures, icônes, repère de la réglette.
- `button`, `shutter`, `panel` : touches, déclencheur et couronne, intérieur des tiroirs.
- `shadowStrength`, `metal.sheen`, `logo`, `sound`.

Une nouvelle texture s'ajoute dans `composeResources/drawable` et dans la table `textures` de `Skin.kt`.
Le champ `sound` est lu mais un seul jeu de sons existe aujourd'hui.
