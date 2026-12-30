<p align="center"><img src="branding/logo-aluminium.svg" width="480" alt="IROLUMA"></p>

# IROLUMA — La couleur des souvenirs

Caméra vidéo argentique pour Android (iOS préparé). Les pellicules sont appliquées en direct sur le GPU, et le fichier enregistré contient ce que montre le viseur. Tout se passe sur le téléphone : ni compte, ni serveur, ni télémétrie.

## Récupérer l'APK

Le plus simple : **https://iroluma.deloffre.fr** — les 4 dernières versions y sont
gardées, la plus récente en premier, et chaque compilation sur `main` y dépose
l'APK automatiquement (voir `docs/DEPOT-APK.md`).

Sinon :

1. Onglet **Actions** du dépôt, workflow **Android**, dernière exécution verte.
2. Télécharger l'artefact **iroluma-debug-apk** et décompresser le zip.
3. Copier l'APK sur le téléphone et l'ouvrir (autoriser l'installation depuis cette source).

Les APK successifs s'installent par-dessus les précédents. Premium est verrouillé par défaut. Pour les essais, sept touches sur le numéro de version, dans les paramètres, font apparaître un interrupteur Premium en bas de page.

## Compiler sous Windows

Android Studio récent, JDK 17 ou plus, SDK Android 36.

```
gradlew.bat :app:assembleDebug          APK dans app/build/outputs/apk/debug
gradlew.bat :app:installDebug           installe sur le téléphone branché
gradlew.bat :core:jvmTest               tests du moteur
gradlew.bat :app:recordRoborazziDebug   captures d'écran dans app/build/screens
```

## Organisation

| Module | Rôle |
|---|---|
| `core` | Profils, LUT, shaders, géométrie, états. Kotlin pur, partagé. |
| `ui` | Design system et écrans, Compose Multiplatform. |
| `engine-android` | CameraX, OpenGL ES 3, Media3, stockage. |
| `app` | Application Android, permissions, achats. |

État réel du projet : [TODO.md](TODO.md). Architecture : [ARCHITECTURE.md](ARCHITECTURE.md).
