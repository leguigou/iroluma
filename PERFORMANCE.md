# Performances

**Aucune mesure sur téléphone n'a encore été faite.** Ne pas déduire de chiffres de l'émulateur : son GPU est simulé.

Mesurer : Paramètres → Application → diagnostic à l'écran (version de test). Il affiche les cadences réelles d'entrée, d'aperçu et d'enregistrement, le temps moyen de soumission GPU côté CPU, les images perdues, l'état thermique et la mémoire.

| Qualité | Texture source | Halos |
|---|---|---|
| Économique | 67 % | 1/6 |
| Équilibrée | 100 % | 1/4 |
| Haute | 100 % | 1/3 |

Déjà en place : LUT cuite hors du fil GL, aucune allocation par image dans le rendu, flous sautés si inutiles, caméra libérée hors du viseur, textures de boîtier teintées une fois.

Pistes si nécessaire : aperçu rendu en définition réduite, `SurfaceView`, passe finale allégée en économique.
