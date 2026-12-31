package com.iroluma.core.model

import kotlinx.serialization.Serializable

/** Formats de sortie. Chaque format correspond à un vrai recadrage du fichier enregistré. */
@Serializable
enum class AspectFormat(val label: String, val w: Int, val h: Int) {
    R3_4("3:4", 3, 4),
    R9_16("9:16", 9, 16),
    R1_1("1:1", 1, 1),
    R4_3("4:3", 4, 3),
    R16_9("16:9", 16, 9),
    R239_1("2.39:1", 239, 100);

    val ratio: Float get() = w.toFloat() / h

    /** Le même format, tourné comme l'écran. Le carré n'a pas de sens ; le 2.39:1 reste large, c'est une image de cinéma. */
    fun oriented(landscape: Boolean): AspectFormat = when (this) {
        R3_4, R4_3 -> if (landscape) R4_3 else R3_4
        R9_16, R16_9 -> if (landscape) R16_9 else R9_16
        else -> this
    }

    /** Vrai si le flux capteur 4:3 perd moins d'image que le flux 16:9 pour ce format. */
    val prefersFourThirdsSensor: Boolean get() = this == R3_4 || this == R4_3 || this == R1_1

    companion object {
        /** Formats proposés à la prise de vue : le sens n'est pas un réglage, il suit le téléphone. */
        val SHAPES = listOf(R3_4, R9_16, R1_1, R239_1)
    }
}

@Serializable
enum class VideoResolution(val label: String, val shortSide: Int) {
    HD720("720p", 720),
    FHD1080("1080p", 1080),
    UHD4K("4K", 2160),
}

@Serializable
enum class SaveMode { EFFECTS, ORIGINAL, BOTH }

@Serializable
enum class QualityTier { ECO, BALANCED, HIGH }

@Serializable
enum class ExportCodec { H264, H265 }

@Serializable
enum class ExportQuality(val bitsPerPixel: Float) { COMPACT(0.08f), STANDARD(0.14f), MASTER(0.24f) }

@Serializable
enum class LensFacing { BACK, FRONT }

/** Modes de balance des blancs réellement exposés par le matériel. */
@Serializable
enum class WhiteBalance { AUTO, TUNGSTEN, FLUORESCENT, DAYLIGHT, CLOUDY, SHADE }

/**
 * Réglages matériels manuels. `null` = automatique.
 * ISO et vitesse sont indissociables : dès que l'un est manuel, l'auto-exposition est coupée.
 */
@Serializable
data class ManualControls(
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val whiteBalance: WhiteBalance = WhiteBalance.AUTO,
    val kelvin: Int? = null,
    /** 0 = infini, 1 = distance minimale de mise au point. */
    val focus: Float? = null,
) {
    val manualExposure: Boolean get() = iso != null || shutterNs != null
}

/** Flash d'une photo. En vidéo, la lampe est simplement allumée ou éteinte. */
@Serializable
enum class FlashMode { OFF, AUTO, ON }

/** Configuration qui nécessite de reconstruire la session caméra lorsqu'elle change. */
@Serializable
enum class CaptureMode { VIDEO, PHOTO }

@Serializable
data class CaptureConfig(
    val mode: CaptureMode = CaptureMode.VIDEO,
    val lensId: String? = null,
    val facing: LensFacing = LensFacing.BACK,
    /** Forme de l'image, toujours notée debout ; le moteur la tourne comme l'écran ([AspectFormat.oriented]). */
    val format: AspectFormat = AspectFormat.R3_4,
    val resolution: VideoResolution = VideoResolution.FHD1080,
    val fps: Int = 30,
    val stabilization: Boolean = false,
    /** Taille demandée pour les photos, en millions de points au format 4:3. */
    val photoMegapixels: Int = PHOTO_MAX,
    /** Caméra avant en miroir, dans le viseur comme dans le fichier. */
    val mirrorSelfie: Boolean = true,
    /** Déduit du mode de sauvegarde : le fichier reste sans effet, le viseur garde la pellicule. */
    @kotlinx.serialization.Transient val rawVideo: Boolean = false,
    /** Le format est celui d'un emplacement déjà dessiné : il ne tourne pas avec l'écran. */
    @kotlinx.serialization.Transient val fixed: Boolean = false,
) {
    /** Forme de l'image à l'écran. */
    fun shape(landscape: Boolean) = if (fixed) format else format.oriented(landscape)
    companion object { const val PHOTO_MAX = 12 }
}
