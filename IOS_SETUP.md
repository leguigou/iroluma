# iOS

**État : préparé, non fonctionnel.** `core` et `ui` déclarent les cibles iOS. Aucun moteur de capture iOS n'est écrit, et rien n'a été exécuté sur iPhone.

## Réutilisable tel quel
Interface, `AppModel`, profils, thèmes, `LutBaker`, `FrameDynamics`, `FilmUniforms`, `Framing`.

## À écrire (Mac et Xcode nécessaires)
1. Projet Xcode intégrant le framework `IrolumaUI` (`./gradlew :ui:linkDebugFrameworkIosSimulatorArm64`).
2. `IosPlatform : AppPlatform`.
3. `IosCameraEngine` : `AVCaptureSession` + `AVCaptureVideoDataOutput` → texture Metal par `CVMetalTextureCache` → `CAMetalLayer` et `AVAssetWriterInputPixelBufferAdaptor`.
4. Shaders Metal : porter `Shaders.kt` passe par passe ; les uniformes viennent de `FilmUniforms`. Attention à l'origine des textures, en haut à gauche en Metal.
5. Export par `AVAssetReader` / `AVAssetWriter`, photothèque par Photos, achats par StoreKit 2.
6. `Info.plist` : `NSCameraUsageDescription`, `NSMicrophoneUsageDescription`, `NSPhotoLibraryAddUsageDescription`.

Icône : `branding/ios-icon-1024.svg`, à exporter en PNG 1024 sans transparence.
