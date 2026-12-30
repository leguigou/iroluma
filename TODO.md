# État réel du projet

## Fait
- Socle, pipeline GPU, LUT, `.cube`, 24 pellicules (dont « Epoca » 1930 à 2020), 3 boîtiers.
- Viseur, menu Q, pellicules, boîtier, paysage, plein écran, galerie, lecture, développement, paramètres, Premium, 6 langues.
- Moteur Android (CameraX, OpenGL ES 3, Media3), achats Google Play côté application.
- Mises à jour intégrées depuis iroluma.deloffre.fr/apk (plaque dans le viseur, téléchargement vérifié, installation).
- CI : tests, APK de debug, captures d'écran, lint, compilation release, prise de vue sur émulateur.

## En cours
- Vérification de la prise de vue sur émulateur (`CaptureTest`), voir le dernier passage de la CI.

## Reste à faire
- Comparer « Epoca » à de vraies images de l'appareil de référence, puis ajuster.
- Traitement du son par époque (souffle, projecteur) : non commencé, l'enregistrement garde le son naturel.
- Réglages GitHub `APK_HUB_URL` et `APK_HUB_TOKEN` : sans eux, la CI ne dépose rien sur le site.
- Clé de signature privée avant une diffusion large du site.
- Produits Play Console, signature de publication, relecture des traductions par des natifs.
- Moteur de capture iOS : non écrit. Le code partagé iOS n'a jamais été compilé.
- Personnalisation séparée des matières, mode gaucher.

## Problèmes connus
- Aucune mesure de fluidité ni de chauffe : PERFORMANCE.md ne contient pas de chiffres d'appareil.
- Boutique injoignable tant que les produits n'existent pas ; Premium est déverrouillé dans l'APK de debug.

## Vérifié
- Tests de `core`, tests du modèle, 23 captures d'écran (Robolectric), shaders dans Chromium (WebGL2).
- Compilation debug et release, lint.

## À vérifier sur téléphone (Galaxy A54)
- Correspondance viseur/fichier, orientation, caméra avant, miroir.
- 1080p et 4K, cadences, tenue sur 10 minutes, chauffe, son synchronisé.
- Zoom, mise au point, ISO/vitesse/balance manuels, torche.
- Appel entrant, verrouillage, stockage plein pendant une prise.
- Sons et vibrations.
- Mise à jour complète : plaque, téléchargement, installation par-dessus.

## Prochaines actions
1. Installer l'APK sur le Galaxy A54 et dérouler TESTING.md.
2. Ajuster les pellicules d'après les vidéos obtenues.
