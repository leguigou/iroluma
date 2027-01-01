# Tests

| Niveau | Commande | Couvre |
|---|---|---|
| Moteur | `:core:jvmTest` | profils, thèmes, LUT, intensité, recadrages, orientation, cadence, capacités, droits, traductions, architecture (`ArchitectureTest` : couches, réseau, taille des fichiers, guide complet) |
| Application | `:app:testDebugUnitTest` | états de capture, erreurs, recettes, achats, sauvegarde |
| Visuel | `:app:recordRoborazziDebug` | tous les écrans, huit boîtiers, paysage, petit écran, allemand, japonais |
| Appareil | `:app:connectedDebugAndroidTest` | filme réellement, vérifie pistes, dimensions, effet présent, viseur contre fichier |

Les tests visuels utilisent `DemoPlatform` (dossier de test) et une scène dessinée : elle n'existe pas dans l'application.

## À vérifier sur téléphone
- Bêta-test : filmer le QR Code, refuser puis accepter, envoyer un message en ligne puis en mode avion, le voir dans l'administration ; clôturer et rouvrir l'application. Cadre de remerciement : 3 jours d'usage et 1 message, cadre activé, clôture ; il arrive à l'ouverture suivante, se tire, et reste une fois les pellicules du moment coupées.
- Prise de 1080p 30 i/s pendant 10 min : fluidité, chaleur, synchronisation du son.
- Portrait, paysage gauche et droite, caméra avant et arrière, chaque format.
- Appel entrant et passage en arrière-plan pendant une prise.
- Chaque réglage manuel, en particulier les kelvins.
- Zoom, objectifs secondaires, verrouillage AE/AF.
- Halos, grain et cuir à l'œil, en plein soleil et de nuit.
- TalkBack sur l'écran principal.
