# Architecture

```
app ──► ui ──► core ◄── engine-android ◄── app
```

- **core** : modèles sérialisables, `FilmProfile`, `LutBaker`, `FrameDynamics`, `FilmUniforms`, `Shaders`, `Framing`, `Orientation`, et les contrats `CameraEngine`, `ExportEngine`, `PlayerController`, `SettingsRepository`, `MediaRepository`, `PurchaseManager`, `HapticFeedbackManager`.
- **ui** : `AppModel` (état et logique, flux unidirectionnel par `StateFlow`), design system, écrans. Le système hôte est vu à travers `AppPlatform`.
- **engine-android** : `AndroidCameraEngine`, `FilmSurfaceProcessor`, `FilmRenderer`, `FilmVideoEffect`, `AndroidExportEngine`, dépôts DataStore.
- **app** : `AndroidPlatform` relie les deux ; permissions, sélecteurs système, facturation.

| Contrat demandé | Réalisation |
|---|---|
| CameraEngine, CameraController, VideoRecorder | `CameraEngine` : une seule session matérielle, donc un seul contrat |
| VideoEffectEngine, FilmSimulationEngine | `LookResolver` + `LutBaker` + `FrameDynamics` (partagés), `FilmRenderer` (GPU) |
| CameraCapabilities | `CameraCapabilities`, remplie par `CapabilityReader` |
| ThemeManager, FilmProfileRepository | `Content` (JSON validés) et `Skin` |
| Autres | même nom |

## Trajet d'une image

```
capteur ► SurfaceTexture ► FilmRenderer ─► viseur
                                 └──────► encodeur (CameraX Recorder) ► MediaStore
vidéo existante ► Media3 ► FilmRenderer ► lecteur ou Transformer ► nouveau fichier
```

L'interface n'envoie que des réglages. L'état revient par `EngineState` ; les faits ponctuels par `EngineEvent`.
