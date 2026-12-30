# Décisions

1. **Quatre modules au lieu de onze.** Les frontières utiles sont : partagé sans plateforme, interface, moteur natif, application. Galerie, éditeur et paramètres partagent trop d'éléments pour justifier un module chacun.
2. **`core` cible la JVM, pas Android.** Android consomme l'artefact JVM. Le moteur se compile et se teste sans SDK.
3. **Un seul `CameraEffect` partagé** plutôt que deux encodages ou une capture d'écran : c'est ce qui garantit la correspondance viseur/fichier.
4. **LUT 3D calculée** à partir de paramètres lisibles plutôt que des fichiers LUT : profils versionnables, courts, sans question de droits.
5. **PreviewView en TextureView** : suit exactement les animations du boîtier. Coût GPU légèrement supérieur, à mesurer sur Galaxy A54.
6. **DataStore + JSON, sans Room.** L'index de la galerie est petit et lu en entier. À revoir au-delà de quelques milliers de vidéos.
7. **Format 3:4 par défaut** : il remplit exactement le viseur en portrait, comme sur la maquette.
8. **Clé de debug publique dans le dépôt** : les APK de la CI s'installent les uns sur les autres. Elle ne doit jamais signer une version publiée.
9. **Achats sans serveur.** Les droits viennent de Google Play sur l'appareil. Un téléphone modifié peut tromper cette vérification ; une validation serveur serait plus sûre, mais contraire au cahier des charges.
10. **Outil Premium de développement** placé dans `app/src/debug` : il est absent des sources de la version release. L'APK du site étant une version debug, Premium y est verrouillé par défaut et l'interrupteur caché (demande produit).
11. **Son mécanique du déclencheur à l'arrêt seulement** : au départ, le micro l'enregistrerait.
12. **Série « Epoca » d'après descriptions.** La vidéo de référence n'a pas pu être visionnée depuis l'environnement de développement ; les réglages viennent des descriptions publiées et restent à comparer à l'œil.
13. **LUT rangée dans une texture 2D (RGB10_A2).** Le premier essai, une texture 3D flottante, donnait une image noire sur l'émulateur. Deux lectures bilinéaires remplacent la lecture 3D, avec un résultat vérifié contre le calcul (`RendererTest`).
14. **Mises à jour depuis iroluma.deloffre.fr/apk.** Exception voulue au « tout hors ligne » : une requête sans identifiant à chaque démarrage, désactivable. Téléchargement sur un geste, empreinte SHA-256 contrôlée, installation confirmée par Android. `-Piroluma.store=play` retire tout ce code : Google Play interdit l'auto-mise à jour.
15. **Heritage, boîtier par défaut et identité principale** (demande produit). Une installation existante garde le boîtier déjà enregistré.
16. **Objectifs dans la même passe de finition que la pellicule** : pas de deuxième moteur ni de copie d'image, et le même résultat dans le viseur, l'enregistrement et le développement. Contrepartie : pas de profondeur de champ, qui demanderait une carte de profondeur.
17. **Signature IROLUMA gravée par le moteur**, visible dès le viseur : pas de surprise dans le fichier. Offre gratuite : 5 pellicules, 2 boîtiers, 3 objectifs, signature toujours présente. Le Premium ouvre le reste et permet de la retirer.
18. **Recettes dans le lien du QR Code, après le `#`** : les valeurs restent lisibles, une ancienne version ignore les clés inconnues, et le navigateur n'envoie jamais cette partie au serveur. Le site reçoit seulement une visite de `/r/`. Une LUT ne tient pas dans un QR Code : elle voyage dans le fichier `.iroluma`.
19. **Recette reçue = données non fiables** : valeurs bornées, identifiants filtrés, rien d'appliqué sans un geste. Créer et partager une recette est gratuit (choix produit, pour favoriser le partage) ; en utiliser une demande Premium seulement si elle contient des éléments Premium.
20. **ZXing core** pour écrire et relire les QR Codes : Java pur, hors ligne, licence Apache 2.0.
21. **Pas de geste caché pour masquer le boîtier** : le double appui a fait disparaître l'interface d'un utilisateur, sans retour visible. Le plein écran est un réglage, et son bouton de sortie reste affiché hors enregistrement.
22. **Une recette modifiée n'est pas enregistrée toute seule** : une pellicule garde aussitôt ses réglages, mais une recette a un nom et circule ; la barre « modifiée » propose d'enregistrer ou d'annuler. L'appui long est doublé d'une touche « … » visible.
23. **La date et les témoins sont un réglage de l'appareil, pas de la pellicule** : ils restent en place quand on change de pellicule ou de recette, et ne voyagent pas dans une recette partagée. L'ancien interrupteur de date est repris une fois.
24. **La date va dans le fichier, les témoins restent dans le viseur par défaut**, comme sur les vrais appareils. « Vidéo aussi » les fait dessiner par le moteur, et le viseur ne les trace plus lui-même. Au développement, la batterie n'est pas affichée : sa valeur du moment n'est pas connue.
25. **La date cède le coin bas droit à la signature.** Le choix « En bas à droite » n'apparaît que sans signature ; s'il était déjà fait, la date passe ailleurs tant que la signature est là. En automatique, le dos dateur écrit de côté sur une image en hauteur, comme quand on tournait l'appareil photo.
26. **Signature retirée par un QR Code à usage unique** (demande produit). Le code ne contient qu'un secret de 160 bits tiré au hasard : durée et pense-bête restent sur le serveur, qui ne garde lui-même que l'empreinte du secret. Il n'y a donc rien à déchiffrer ni à falsifier, et aucune clé à cacher dans l'application. L'usage unique impose de joindre le site une fois, au moment où le code est filmé ; ensuite tout est hors ligne. La durée part de ce moment, et un second code prolonge le premier.
27. **QR Code lu dans le flux du viseur**, sans ouvrir une autre session caméra : trois images réduites par seconde, sur un fil à part, seulement pendant la recherche. Elle est refusée pendant une prise.
28. **qrcodegen (Project Nayuki, MIT)** copié dans `server/` : le site reste sans dépendance à installer.
