# Moteur de capture

- `CameraEffect(PREVIEW | VIDEO_CAPTURE)` : CameraX ouvre un seul flux et `FilmSurfaceProcessor` le rend vers les deux sorties, sur un fil GL dédié.
- Pause : `Recording.pause()/resume()` de CameraX, le compteur incrusté est décalé d'autant (`FilmSurfaceProcessor.paused`). Débit demandé : 0,4 bit par pixel, de 8 à 72 Mbit/s, borné par le matériel.
- Mode photo (`CaptureMode.PHOTO`) : `Preview` + `ImageCapture`, l'effet ne porte que sur le viseur. `PhotoLab` redresse, développe (`StillDeveloper`) et range dans `DCIM/IROLUMA` (original : `DCIM/Camera`). L'état passe par `Finalizing` : rotation et réglages attendent la fin.
- `ViewPort` impose le même recadrage aux deux. Les formats sont de vrais recadrages du fichier, tournés comme l'écran (`AspectFormat.oriented`) ; un quart de tour reconstruit la session, sauf pendant une prise. Le 2.39:1 filmé téléphone debout réduit donc la définition.
- **Orientation** : l'aperçu est livré droit, le tampon vidéo peut rester dans le sens du capteur. `Orientation` compare leurs matrices pour que rayures, date et lignes VHS suivent la scène.
- **Cadence** : plage AE la plus serrée atteignant la valeur choisie. Les cadences proposées exigent une plage fixe et une durée d'image suffisante pour la définition.
- **Cadence simulée** (Super 8, 18 i/s) : l'image est tenue jusqu'au cran suivant ; le fichier garde la cadence de capture.
- **Manuel** : ISO et vitesse exigent `MANUAL_SENSOR`. Régler l'un coupe l'auto-exposition ; l'autre prend alors une valeur neutre (400 ISO, ou obturateur à 180°).
- **Kelvins** : gains calculés avec les matrices d'étalonnage du capteur (modèle DNG). Sans étalonnage, le réglage est désactivé.
- **Interruptions** : passage en arrière-plan ou appel → la prise est finalisée et conservée, avec un message.
- **Stockage** : départ refusé sous 250 Mo libres ; prise conservée si l'espace vient à manquer.
- **Chaleur** : à partir de l'état « sévère », la qualité des effets passe en économique.
- **Original et développée** : l'original est filmé, puis développé juste après. L'enregistrement simultané de deux flux n'est pas proposé.
- **Codec** : la capture utilise le profil choisi par CameraX (H.264 en SDR). Le choix H.265 ne concerne que l'export.
