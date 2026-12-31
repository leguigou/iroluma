package com.iroluma.core.camera

import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.CaptureConfig
import com.iroluma.core.model.FlashMode
import com.iroluma.core.model.LensFacing
import com.iroluma.core.model.ManualControls
import com.iroluma.core.model.QualityTier
import com.iroluma.core.model.VideoResolution
import com.iroluma.core.model.WhiteBalance
import com.iroluma.core.render.PixelSize
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Contrat unique entre l'interface et la capture native. L'UI ne connaît ni CameraX ni AVFoundation,
 * et aucune image vidéo ne traverse cette frontière : seulement des réglages et des états.
 */
interface CameraEngine {
    val state: StateFlow<EngineState>
    val events: SharedFlow<EngineEvent>
    val diagnostics: StateFlow<Diagnostics>
    /** Mesures en cours, vides tant que [setReading] ne les a pas demandées. */
    val reading: StateFlow<CameraReading>
    /** Avancée d'une photo à fente, de 0 à 1 ; `null` quand aucune ne se construit. */
    val slit: StateFlow<Float?>

    fun configure(config: CaptureConfig)
    fun setLook(look: ResolvedLook)
    fun setQuality(tier: QualityTier)
    fun setManual(controls: ManualControls)
    /** @param flash pour les photos ; @param lamp lumière continue, en vidéo seulement. Sans effet si la caméra n'a pas de flash. */
    fun setLight(flash: FlashMode, lamp: Boolean)
    fun setZoom(ratio: Float)
    fun setExposure(ev: Float)
    /** Coordonnées normalisées dans l'image affichée, origine en haut à gauche. */
    fun focusAt(x: Float, y: Float, lock: Boolean)
    fun clearFocusLock()
    /** Aperçu sans effet tant que `true` (comparaison avant/après). N'affecte jamais le fichier. */
    fun setBypassPreview(bypass: Boolean)
    /**
     * Relève la pose, l'ouverture, la mise au point et sa distance quelques fois par seconde, pour un viseur qui les affiche.
     * @param light mesure aussi la lumière de l'image, ce que seuls les viseurs optiques demandent
     */
    fun setReading(on: Boolean, light: Boolean)
    /** Cherche un QR Code dans le viseur ; chaque lecture arrive par [EngineEvent.CodeRead]. */
    fun setScanning(on: Boolean)
    fun startRecording(request: RecordingRequest)
    fun stopRecording()
    /** Suspend la prise : le même fichier continue à la reprise, sans trou dans l'image ni le son. */
    fun pauseRecording()
    fun resumeRecording()
    /** Zoom et exposition de la dernière séance, rendus à la première ouverture de la caméra. */
    fun restore(zoom: Float, ev: Float)
    /** Une photo en pleine définition, développée comme le viseur. L'état passe par [RecordingState.Finalizing]. */
    fun takePhoto(request: PhotoRequest)
    /** Photo à fente en cours : prend d'un coup les lignes qui restent. */
    fun hurrySlit()
    /** Retire la dernière pose de la pellicule en place. */
    fun dropPose()
}

data class RecordingRequest(
    val audio: Boolean,
    /** Faux : le fichier reçoit l'image brute alors que le viseur reste développé. */
    val applyEffects: Boolean,
)

/** Au moins un des deux : la photo développée, le cliché tel que la caméra l'a donné. */
data class PhotoRequest(val developed: Boolean, val original: Boolean, /** Écrit dans la photo développée ; l'original, lui, n'a ni pellicule ni recette. */ val note: com.iroluma.core.look.PhotoNote? = null,
    val frame: com.iroluma.core.look.PrintFrame? = null, /** Date et signature posées une seule fois sur la feuille entière. */ val finish: com.iroluma.core.look.ResolvedLook? = null)

enum class EngineStatus { IDLE, STARTING, RUNNING, NO_CAMERA, ERROR }

sealed interface RecordingState {
    data object Idle : RecordingState
    data object Starting : RecordingState
    data class Active(val elapsedMs: Long, val hasAudio: Boolean, val paused: Boolean = false) : RecordingState
    data object Finalizing : RecordingState

    val isBusy: Boolean get() = this != Idle
}

data class LensOption(val id: String, val facing: LensFacing, val focalEquivalent: Int?)

/** Capacités mesurées sur le matériel ; ce qui n'y figure pas est désactivé dans l'interface. */
data class CameraCapabilities(
    val lenses: List<LensOption> = emptyList(),
    val zoomMin: Float = 1f,
    val zoomMax: Float = 1f,
    val evMin: Float = 0f,
    val evMax: Float = 0f,
    val evStep: Float = 0f,
    val frameRates: Map<VideoResolution, List<Int>> = emptyMap(),
    val isoRange: IntRange? = null,
    val shutterRangeNs: LongRange? = null,
    val kelvin: Boolean = false,
    val whiteBalances: List<WhiteBalance> = emptyList(),
    val manualFocus: Boolean = false,
    val stabilization: Boolean = false,
    val focusMetering: Boolean = false,
    /** La caméra en service a un flash, qui sert aussi de lampe en vidéo. */
    val flash: Boolean = false,
    /** Tailles de photo 4:3 annoncées par la caméra, de la plus petite à la plus grande, une par nombre de mégapixels. */
    val photoSizes: List<PixelSize> = emptyList(),
) {
    val resolutions: List<VideoResolution> get() = VideoResolution.entries.filter { !frameRates[it].isNullOrEmpty() }

    /** Plus grande photo qui ne dépasse pas la demande ; à défaut, la plus petite. */
    fun photoSize(megapixels: Int): PixelSize? = photoSizes.lastOrNull { it.megapixels <= megapixels } ?: photoSizes.firstOrNull()

    /** Ramène une demande à ce que le matériel sait faire, sans jamais monter en gamme. */
    fun clamp(c: CaptureConfig): CaptureConfig {
        if (frameRates.isEmpty()) return c
        val res = resolutions.lastOrNull { it.ordinal <= c.resolution.ordinal } ?: resolutions.first()
        val rates = frameRates.getValue(res)
        val fps = if (c.fps in rates) c.fps else rates.minBy { kotlin.math.abs(it - c.fps) * 100 - it }
        return c.copy(resolution = res, fps = fps, stabilization = c.stabilization && stabilization)
    }

    companion object {
        private const val SMALLEST = 2

        /** Garde les tailles 4:3 utiles parmi celles de la caméra, quel que soit leur ordre. */
        fun photoSizes(all: List<PixelSize>): List<PixelSize> = all
            .filter { it.width * 3 == it.height * 4 && it.megapixels in SMALLEST..CaptureConfig.PHOTO_MAX }
            .groupBy { it.megapixels }.toList().sortedBy { it.first }.map { (_, same) -> same.maxBy { it.width } }
    }
}

data class EngineState(
    val status: EngineStatus = EngineStatus.IDLE,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val active: CaptureConfig = CaptureConfig(),
    val recording: RecordingState = RecordingState.Idle,
    val zoom: Float = 1f,
    val ev: Float = 0f,
    val focusLocked: Boolean = false,
    /** Dimensions affichées réellement encodées, connues après ouverture de la session. */
    val output: PixelSize? = null,
    /** Dimensions d'une photo, en mode photo. */
    val still: PixelSize? = null,
    val thermalThrottled: Boolean = false,
    /** Poses de la cabine photo en attente des suivantes. */
    val poses: List<String> = emptyList(),
)

/** Ce que la caméra dit de la dernière image. `null` : elle ne le communique pas. */
data class CameraReading(val shutterNs: Long? = null, val aperture: Float? = null, val focus: FocusState = FocusState.UNKNOWN,
    /** Lumière du centre de l'image, voir [com.iroluma.core.look.FinderScale.meter]. */ val light: Float? = null,
    /** Clarté du bord droit de l'image, voir [com.iroluma.core.look.FinderScale.edge]. */ val edge: Float? = null,
    /** `null` : mise au point fixe, ou pas encore de mesure. */ val distance: com.iroluma.core.look.Distance? = null)
/** [UNKNOWN] : mise au point fixe ou manuelle, dont le téléphone ne juge pas la netteté. */
enum class FocusState { UNKNOWN, SEARCHING, SHARP, MISSED }

enum class RecordError { NO_SPACE, INTERRUPTED, ENCODER, NO_DATA, UNKNOWN }

sealed interface EngineEvent {
    data class Saved(val media: CapturedMedia, val applyEffects: Boolean) : EngineEvent
    data class Failed(val error: RecordError) : EngineEvent
    data class FocusResult(val success: Boolean) : EngineEvent
    data class CodeRead(val text: String) : EngineEvent
    data object AudioLost : EngineEvent
    data object ThermalWarning : EngineEvent
    /** L'autre caméra ne peut pas continuer la prise suspendue : elle reste sur la première. */
    data object SwitchRefused : EngineEvent
    /** L'ultra grand-angle n'a pas répondu : retour à 1×. */
    data object WideRefused : EngineEvent
}

data class CapturedMedia(val uri: String, val durationMs: Long, val sizeBytes: Long, val width: Int, val height: Int, val photo: Boolean = false)

data class Diagnostics(
    val previewFps: Float = 0f,
    val inputFps: Float = 0f,
    val recordFps: Float = 0f,
    val renderMs: Float = 0f,
    val droppedFrames: Long = 0,
    val resolution: String = "",
    val thermal: String = "",
    val memoryMb: Int = 0,
    val scan: ScanReport = ScanReport(),
)

/** Ce que le lecteur de QR Code a reçu depuis le début de la recherche : distingue une image absente d'un code illisible. */
data class ScanReport(val camera: ScanPath = ScanPath(), val screen: ScanPath = ScanPath()) {
    val images get() = camera.images + screen.images
}
/** @param dark point le plus sombre, @param light le plus clair (0 à 255) ; égaux, l'image est vide. */
data class ScanPath(val images: Int = 0, val width: Int = 0, val height: Int = 0, val dark: Int = 0, val light: Int = 0, val ms: Int = 0)
