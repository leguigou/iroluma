# État réel du projet

## Fait
- Socle, pipeline GPU, LUT, `.cube`, 37 pellicules et « Original » (dont « Epoca » 1930 à 2020), 8 boîtiers, 17 objectifs virtuels, signature IROLUMA.
- Premium par QR Code à usage unique et à durée limitée (site et application), QR Code de recette lu dans le viseur.
- Parrainage par paliers (application, `/p/`, `/i/`, `/s/`, `/adminluma/parrains/`), fermé par défaut. Le filleul reçoit Premium et compte à sa 5e prise ; « J'ai une invitation » dans les paramètres, absente pour un parrain ; suivi en pellicule ; récupération en trois cas. Essayé avec le vrai serveur en local, jamais entre deux vrais téléphones.
- Date et affichages d'époque (4 styles), réglables et masquables.
- Recettes partagées (QR Code, fiche, photo, `.iroluma`), page web `site/r/`.
- Viseur, molette Fn (réglages rapides), pellicules, boîtier, paysage, plein écran, galerie, lecture, développement, paramètres, Premium, 6 langues.
- Moteur Android (CameraX, OpenGL ES 3, Media3), achats Google Play côté application.
- Mises à jour intégrées depuis iroluma.deloffre.fr/apk (plaque dans le viseur, téléchargement vérifié, installation).
- Éditeur d'incrustations dans l'application et sur le site (`/atelier/incrustations/`, `/o/`), modèles par QR Code.
- Site : accueil, `/debloquer/` (parrainage expliqué, achat annoncé sans prix), ateliers, en 6 langues.
- Originaux au choix, développements repris après une fermeture, sauvegarde, restauration et transfert (`.iroluma`).
- Six viseurs optiques (vitesse, ouverture, mise au point et lumière mesurées), jamais dans les fichiers.
- Pellicule et cadre choisis séparément : dix cadres livrés (dont cinq à plusieurs poses) et ceux du moment, avec n'importe quelle pellicule ; recettes qui retiennent les deux. Deux pellicules négatives, réservées à la photo.
- CI : tests, APK de debug, captures d'écran, lint, compilation release, prise de vue sur émulateur.
- Photo montrée en grand dès la prise, « Fermer » et « Partager », puis glissement dans la miniature ; planche des poses dans le bandeau du haut. Écrans, logique et mouvement essayés sans téléphone.
- Partage par la liste des applications du téléphone, avec signature garantie (copie signée si besoin). La liste s'ouvre sur le téléphone de l'utilisateur (v102) ; l'envoi lui-même reste à confirmer.

- Pellicules du moment (`/adminluma/pellicules/`, `/apk/films.json`) : « Ocean Drive », dessiné pour IROLUMA et activé seul, et douze modèles tirés des visuels fournis (Noël, Minuit, Bisou, Nouvel An, Ho Ho Ho, Jungle, Foot, Ski, Printemps, Pâques, Été, Automne), en brouillon tant que personne ne les active. QR Code Premium « à vie ». Essayé automatiquement et sur émulateur, pas encore sur téléphone.
- Bêta-test (`/adminluma/beta/`, `/beta/`, `/apk/beta/join`, `sync`, `leave`, `gift`) : périodes, QR Code, accord, usage par jour, pannes, messages suivis comme des tickets, cadre de remerciement pour 3 jours d'usage et 1 message. Essayé par les essais automatiques et un serveur local, pas encore sur téléphone.

## En cours
- Essais sur téléphone.

## Reste à faire
- Photo montrée dès la prise : à essayer sur téléphone (fluidité de la sortie et du glissement, délai après la dernière pose d'une planche, prises rapprochées, téléphone couché). Planche des poses dans le bandeau : lisible sous l'encoche ?
- Bêta-test : premier essai réel (QR Code, accord, message envoyé puis hors ligne, champ au-dessus du clavier, clôture, exclusion, arrivée du cadre de remerciement, qui doit rester après une mise à jour). Mots japonais du cadre à faire relire. Les blocages et pannes du moteur ne remontent que depuis Android 11. Chaque version publiée part encore à tout le monde : une version réservée aux testeurs n'existe pas.
- Faire relire l'accord du bêta-test (RGPD) par un professionnel avant de l'ouvrir au-delà de proches.
- Cadre Ocean Drive : à voir sur téléphone (arrivée sans mise à jour, place des palmiers sur les visages).
- Flamingo 400 : à juger sur téléphone, surtout les peaux en plein soleil et les enseignes la nuit.
- Onglet Cadre : vérifié sur émulateur (38 essais sur 38 ; Instant Camera avec Mono 80, du viseur au fichier), à essayer sur téléphone (cadre avec une autre pellicule, changement de pellicule entre deux poses, passage photo et vidéo, anciennes recettes).
- Pellicules du moment : à essayer sur téléphone (arrivée, fin, langue, sans réseau). Refaire les douze dessins en plus grande définition : ceux des modèles sont découpés dans des images de 1254 points et agrandis environ 2,5 fois. Relire les textes par des natifs. Faire vérifier les droits des dessins, et de tout événement sportif, avant une vente.
- Administration des pellicules : l'aperçu montre le rendu (même calcul que l'application), mais ni la date, ni le papier d'une pellicule sans carte. Mode essai par QR Code (`/t/`, `/apk/trial.json`) à vérifier sur téléphone. Aperçu vérifié dans Chromium seulement, pas encore dans Safari ni sur un vrai téléphone.
- Pellicule Foot : pas de nom de compétition, d'équipe ni de logo ; avis d'un professionnel avant toute vente, drapeaux compris.
- Sauvegarder `/data` (Premium, parrainage, `films.db` et `films/`, `beta.db`, `tickets.db`).
- À vérifier sur téléphone : molette Fn (rotation, effet gravé à la taille réelle), tailles de photo proposées, lisibilité du Reflex 76 noir dans une scène sombre, lampe de l'Instantané 77, posemètre des viseurs, relief de Stereo 3D avec des lunettes rouge et cyan, mouvement en Slit Scan, tirage des poses multiples. Confirmé par l'utilisateur : zoom 0,5×, souplesse de l'aiguille du Reflex 76, place du flash avec les affichages d'époque.
- Passport : planche décorative, pas aux normes d'un document officiel.
- Kaleido : la mise au point au toucher vise l'image d'avant les miroirs.
- Développement qui continue application fermée : demanderait un service et une notification Android. À décider.
- Page `/debloquer/` : développer l'achat (demande produit, plus tard).
- `site/assets/films`, `ecrans` : confirmer le droit de publier la scène de démonstration, tirée des images fournies.
- Comparer « Epoca » à de vraies images de l'appareil de référence, puis ajuster.
- Traitement du son par époque (souffle, projecteur) : non commencé, l'enregistrement garde le son naturel.
- `site/.well-known/assetlinks.json` : ajouter l'identifiant et l'empreinte de la version publiée, et changer l'empreinte avec la clé.
- Avant d'ouvrir le parrainage : essai entre deux téléphones, clé de signature privée (tout est prêt : lancer `bash tools/signing_key.sh`, remplir deux secrets GitHub, ajouter `assetlinks.json` ; elle change l'empreinte des téléphones et retire du site l'interrupteur Premium caché), version de diffusion essayée sur un vrai téléphone (compactée par R8, seulement compilée à ce jour), règlement et information RGPD relus par un professionnel, sauvegarde de `/data` (`referral.db`, `unlocks.db`).
- Politique de confidentialité (`site/confidentialite/`) : **brouillon**. Compléter éditeur, contact et hébergeur, vérifier que Dokploy/Traefik ne garde pas les visites plus de 30 jours, faire relire, retirer le bandeau et `noindex`. Ne pas publier l'application avant : elle y mène.
- Version Google Play : suite de docs/GOOGLE-PLAY.md (compte, clé, produits, essais d'achat jamais faits, bouton de `/i/` vers la fiche une fois en ligne).
- Durée de garde à fixer pour le parrainage, les QR Codes Premium et les messages de bêta-test.
- Clé de signature privée avant une diffusion large du site.
- Produits Play Console, signature de publication, relecture des traductions par des natifs.
- Moteur de capture iOS : non écrit. Le code partagé iOS n'a jamais été compilé.
- Mode gaucher.
- Viseurs optiques : faire confirmer par un professionnel du droit, avant une vente, jusqu'où leur dessin peut s'inspirer d'appareils existants. Disposition tirée d'extraits de manuels, à comparer aux manuels complets.

## Projet : boîtiers personnalisés et galerie communautaire (demande produit, étape 1 faite)
Un boîtier est déjà un petit fichier JSON (`BodyTheme`, moins de 700 octets compressé) : il tient dans un QR Code.
1. FAIT, jamais essayé sur un vrai téléphone. Atelier sur le site : modèle de départ, cuir, métal, déclencheur, gravures, aperçu en direct. Le boîtier part dans le QR Code lui-même, sans serveur ni compte ; l'application le lit hors ligne, le valide (couleurs, contraste, tailles) et l'ajoute à sa liste.
2. Galerie choisie : les propositions sont relues avant publication sur le site.
3. Communauté ouverte (votes, profils, envois directs) : demande comptes, modération, signalement, mentions légales et RGPD. Contredit la règle « pas de backend ni de compte » de CLAUDE.md : à trancher avant de commencer.
- Limite : couleurs, matières et choix de modèles fournis ; pas d'images envoyées (marques copiées, contenus à modérer). D'autres dispositions des commandes seraient à dessiner dans l'application.

## Problèmes connus
- Photos datées noires ou sombres (téléphone, v50) : cause trouvée et corrigée (une texture créée au mauvais moment dans `FilmRenderer`), à confirmer sur le téléphone. Comparer aussi l'exposition viseur/photo : la caméra règle elle-même la photo fixe, un petit écart reste possible.
- Lecture d'un QR Code : depuis la v46, « Filmer un QR Code » marche sur le téléphone de l'utilisateur, pas le viseur principal, qui n'avait que la première voie. La seconde y est ajoutée en v48, à confirmer sur téléphone ; la ligne technique de l'écran de recherche (A : caméra, B : viseur ; images, taille, sombre–clair, durée) dira ce que reçoit le lecteur. À retirer une fois la panne comprise.
- Flash et lampe : à essayer sur un vrai téléphone (l'émulateur n'éclaire rien). Pas de flash quand l'exposition est réglée à la main : la touche disparaît.
- Écran de démarrage sans plaque blanche : à vérifier sur un téléphone Samsung.
- Bruits de déclencheur (sept vrais enregistrements, la cabine photo synthétisée) : découpés d'après leur tracé, à écouter sur un vrai téléphone.
- VHS, Surveillance, Peephole, Instant Camera, Photobooth, éclair de charge : jamais vus sur un vrai téléphone.
- Changement de caméra en pause, veille des QR Codes dans le viseur et son coût : à vérifier sur un vrai téléphone. Traductions du site (es, it, de, ja) non relues par des locuteurs.
- Photos : beaucoup de réseaux sociaux et de messageries effacent les informations EXIF, donc la recette. Une LUT importée n'y est que nommée.
- Compteur en pause : sur l'émulateur très lent, il a encore avancé après la pause (build 36). Cause probable, non prouvée : l'encodeur finit d'écrire les images d'avant la pause. L'essai vérifie désormais qu'il se fige et ne dépasse pas le temps filmé.
- Quart de tour du téléphone : le viseur se reconstruit, à vérifier en conditions réelles (durée du noir, rotation automatique coupée).
- Lecture d'un QR Code dans le viseur : vérifiée sur images de synthèse, jamais encore sur un vrai téléphone.
- Réinstaller l'application fait perdre le Premium ouvert par QR Code : il faut un nouveau QR Code.
- L'APK du site verrouille Premium, mais un interrupteur de test caché y reste (sept touches sur la version) et le dépôt est public : à retirer avant une diffusion large.
- Aucune mesure de fluidité ni de chauffe : PERFORMANCE.md ne contient pas de chiffres d'appareil.
- Boutique injoignable tant que les produits n'existent pas : dans l'APK du site, personne ne peut acheter Premium.

- Émulateur : environ une image par seconde, et son service caméra s'arrête parfois lors d'un changement de réglage (`waitFlushingDone`). Ne rien en déduire sur la fluidité.

- CameraX 1.5.1 peut garder une liste de caméras vide après un redémarrage du service caméra : contourné par `recover()`. À revoir en changeant de version.
- CameraX 1.5.1 peut aussi oublier la seule caméra arrière, si elle revient d'une panne pendant un changement de caméra (« Cannot invoke removeObserver on a background thread », vu sur émulateur, série 122 : quatre essais de `CaptureTest` échouent alors faute de caméra arrière). `recover()` ne couvre que la liste vide : à traiter, et à surveiller sur de vrais téléphones.
- Reprise caméra : une image reçue fait foi, pas l'état publié par CameraX. Relance après 8 s sans image, ou tout de suite sur erreur grave.
- Développement : Media3 abandonnait après 10 s sans image produite (vu sur émulateur, build 15) ; délai porté à 60 s.
- Développements : l'un après l'autre (`DevelopQueue`), avec deux nouveaux essais si l'encodeur refuse de démarrer (vu sur émulateur, build 17). Si l'application est fermée avant la fin, le développement repart une fois au démarrage suivant.

## Vérifié
- Tests de `core`, tests du modèle, 73 captures d'écran (Robolectric), shaders dans Chromium (WebGL2).
- Compilation debug et release, lint.
- Sur émulateur (23 tests sur 23 et 3 reprises caméra sur 3, build 50, dont le glissement sur le bord blanc, la lecture d’un QR Code sur le GPU, l'Instant Camera et la feuille du Photobooth) : effets d'objectif et signature sur le pilote graphique, plus les points suivants : original conservé puis développé, effets, date, formats 1:1, 3:4 et 16:9 présents dans le fichier, viseur conforme au fichier, couleurs du GPU conformes au calcul.
- Dépôt automatique de l'APK sur iroluma.deloffre.fr/apk : taille et empreinte conformes (build 7).

## À vérifier sur téléphone (Galaxy A54)
- Objectifs beauté : rendu sur de vrais visages, du teint le plus clair au plus foncé, à l'intérieur et au soleil ; fluidité en vidéo (24 lectures de texture de plus par pixel).
- Reprise d'un développement : lancer un développement, fermer l'application, la rouvrir ; la vidéo doit arriver. Non vérifié pour la version 109 : l'émulateur s'éteint pendant cet essai, avec l'ancien code (105) comme avec le nouveau, 3 fois sur 3 chacun. Cause inconnue, ce n'est pas la mémoire.
- Carte « Nouveautés » : elle paraît une fois après la mise à jour, puis à l'arrivée d'un cadre du moment.
- Objectif à l'essai Idol 85, en mode essai : fluidité du viseur et de la vidéo, chaleur et batterie, retard du maquillage quand la tête bouge, caméra avant et arrière, téléphone tourné, deux personnes, lunettes, main devant la bouche. Puis décider : public ou retiré, Premium ou non.
- Visages embellis en photo (réglés sur des visages fictifs) : vrais visages, du teint le plus clair au plus foncé, avec lunettes, barbe, tête penchée, à plusieurs, caméra avant ; temps ajouté au développement d'une photo de 12 Mpx.
- Star 6, Bokeh 75, Nocturne 50, Prism et Miniature (réglés au laboratoire, sur de vraies photos) : rendu de nuit sur de vrais réverbères, phares et enseignes ; stabilité des étoiles quand on bouge ; fluidité en vidéo 1080p, 60 i/s et 4K. Bokeh et Miniature sont les plus lourds (128 lectures par pixel, sur une image réduite à 270 points).
- Fluidité avec les objectifs Swirl, Toy Lens et Anamorphic (jusqu'à 36 lectures de texture de plus par pixel).
- Scanner une fiche avec l'appareil photo Samsung : ouverture directe d'IROLUMA, ou page web avec le bouton « Ouvrir ».
- Publier vers Instagram et Facebook, photo et vidéo : fil, story et Reel ; signature lisible une fois en ligne ; durée de la copie signée d'une vidéo longue ; mêmes contrastes que l'original (sur émulateur, l'original se relit plus pâle que sa copie, voir `CaptureTest`).
- Signature des vidéos développées, en bas à droite : sous les boutons d'un Reel, elle risque d'être cachée. À regarder, puis décider si elle doit monter en 9:16.
- Partage du fichier `.iroluma` par message.
- Date, témoins et signature à l'endroit en caméra avant, viseur et fichier, téléphone debout et couché ; date VHS entière avec Portrait 50.
- Fluidité de VHS et Surveillance avec un objectif qui déforme (une passe de rendu de plus).
- Formats hauts : rien d'écrit sous la barre d'état.
- Échelle de distance en photo (sur émulateur, build 71, 36 essais sur 36 : le repère se pose sur les 0,5 m annoncés par la caméra simulée) : chiffres ou fleur et montagne selon le téléphone, justesse à 30 cm, 1 m et 3 m, objectif 0,5× et caméra avant.
- Viseurs optiques : vitesse et ouverture crédibles, réaction des repères à la mise au point, collimateur touché, lisibilité en plein soleil.
- Lecture : passage d'une prise à l'autre (netteté à l'arrivée, démarrage des vidéos), zoom à deux doigts, suppressions à la suite.
- Transfert entre deux téléphones par le partage à proximité, puis ouverture du fichier reçu depuis la notification ; sauvegarde de plusieurs gigaoctets.
- Développement long interrompu en fermant l'application, puis en la laissant en arrière-plan.
- Modèle d'incrustation : filmer le QR Code de l'atelier, puis « Ouvrir ».
- Éditeur d'incrustations : confort du glissement, lisibilité des couleurs choisies, bordures dans une vraie vidéo et une vraie photo.
- Fluidité avec « Epoca 1930 », la pellicule la plus lourde depuis l'ajout de l'usure.
- Passage répété entre « effets » et « original + effets », sans image noire.
- Correspondance viseur/fichier, orientation, caméra avant, miroir.
- 1080p et 4K, cadences, tenue sur 10 minutes, chauffe, son synchronisé.
- Pause et reprise : son sans claquement ni décalage, geste d'appui long, prise suspendue quand l'application passe en arrière-plan.
- Débit vidéo relevé : chauffe, poids des fichiers et grain.
- Android 8 et 9 : le dossier est choisi par le système, pas l'album IROLUMA.
- Mode photo : qualité réelle, temps entre deux photos, passage film/photo, caméra avant, photo de nuit.
- Zoom sous 1× : présence du repère sur le Galaxy A54, durée du passage d'un objectif à l'autre, écart de couleur entre les deux.
- Zoom, mise au point, ISO/vitesse/balance manuels, torche.
- Appel entrant, verrouillage, stockage plein pendant une prise.
- Sons et vibrations.
- Mise à jour complète : plaque, téléchargement, installation par-dessus.

## Prochaines actions
1. Installer l'APK sur le Galaxy A54 et dérouler TESTING.md.
2. Ajuster les pellicules d'après les vidéos obtenues.
- En paysage, les noms sous les cartouches ne tiennent pas dans le tiroir : deux recettes de même pellicule s'y distinguent mal.
