package com.iroluma.core.data

import com.iroluma.core.look.ShutterSound
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.Finder
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LensProfile
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Corner
import com.iroluma.core.look.Indicators
import com.iroluma.core.look.Overlay
import com.iroluma.core.look.Recipe
import com.iroluma.core.look.Signature
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.CaptureConfig
import com.iroluma.core.model.ExportCodec
import com.iroluma.core.model.FlashMode
import com.iroluma.core.model.ExportQuality
import com.iroluma.core.model.QualityTier
import com.iroluma.core.model.ManualControls
import com.iroluma.core.model.SaveMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Réglages accessibles depuis le menu Fn ; l'ordre et la sélection sont personnalisables. */
@Serializable
enum class QuickSetting {
    ISO, SHUTTER, WHITE_BALANCE, FPS, GRAIN, FORMAT,
    KELVIN, FOCUS, RESOLUTION, INTENSITY, STABILIZATION, EXPOSURE,
    CONTRAST, SATURATION, SHARPNESS, VIGNETTE, HALATION, DIFFUSION, IMPERFECTIONS, TEMPERATURE, DATE, INDICATORS, SOUND;

    /** Réservés à la version premium (réglages créatifs avancés). */
    val premium: Boolean get() = this in setOf(KELVIN, FOCUS, SHARPNESS, HALATION, DIFFUSION, CONTRAST, SATURATION, TEMPERATURE)
}

@Serializable
data class AppSettings(
    val version: Int = VERSION,
    val capture: CaptureConfig = CaptureConfig(),
    val audio: Boolean = true,
    val saveMode: SaveMode = SaveMode.EFFECTS,
    /** Une photo est développée aussitôt : garder aussi l'original ne coûte qu'un peu de place. */
    val photoSaveMode: SaveMode = SaveMode.BOTH,
    val lastShot: LastShot = LastShot(),
    val quality: QualityTier = QualityTier.BALANCED,
    val exportCodec: ExportCodec = ExportCodec.H264,
    val exportQuality: ExportQuality = ExportQuality.STANDARD,
    val profileId: String = "soleil-200",
    /** `null` = reprendre la dernière pellicule utilisée. */
    val defaultProfileId: String? = null,
    /** Réglages de la pellicule chargée. */
    val adjustments: LookAdjustments = LookAdjustments(),
    /** Réglages gardés pour chacune des autres pellicules. */
    val filmAdjustments: Map<String, LookAdjustments> = emptyMap(),
    /** Objectif monté, indépendant de la pellicule et du boîtier. */
    val lens: LensChoice = LensChoice(),
    /** Force gardée pour chaque objectif déjà réglé. */
    val lensIntensity: Map<String, Float> = emptyMap(),
    /** Format en place avant un objectif qui impose le sien. */
    val formatBeforeLens: AspectFormat? = null,
    val favoriteProfiles: Set<String> = emptySet(),
    val recipes: List<Recipe> = emptyList(),
    /** Recette chargée : on peut la modifier, puis l'enregistrer ou revenir en arrière. */
    val recipeId: String? = null,
    val luts: List<LutRef> = emptyList(),
    val themeId: String = "heritage",
    /** Boîtiers installés par QR Code, sous leur forme écrite ([BodyCode]). */
    val bodies: List<String> = emptyList(),
    /** Modèles d'incrustation reçus ou enregistrés, sous leur forme écrite ([OverlayCode]). */
    val overlays: List<String> = emptyList(),
    /** Signature IROLUMA sur les vidéos ; seule la version premium peut la retirer. */
    val watermark: Boolean = true,
    /** Date et affichage d'appareil d'époque. */
    val overlay: Overlay = Overlay(indicators = Indicators.VIDEO),
    val flash: FlashMode = FlashMode.OFF,
    val grid: Boolean = false,
    /** Viseur optique dessiné sur l'image, jamais dans le fichier. */
    val finder: Finder = Finder.NONE,
    val level: Boolean = false,
    val haptics: Boolean = true,
    val sounds: Boolean = false,
    val shutterSound: Boolean = true,
    /** Bruits choisis à la place de celui de la pellicule. */
    val filmSounds: Map<String, ShutterSound> = emptyMap(),
    val animations: Boolean = true,
    val fullscreen: Boolean = false,
    val minimalWhileRecording: Boolean = true,
    val language: String? = null,
    val checkUpdates: Boolean = true,
    /** Demander au site les pellicules du moment, et les montrer. */
    val seasonFilms: Boolean = true,
    val quickSettings: List<QuickSetting> = QuickSetting.entries,
) {
    /** Réglages écrits par une version antérieure : les nouvelles commandes rejoignent le menu Fn. */
    fun migrated(): AppSettings {
        var s = this
        if (version < 2) s = s.copy(quickSettings = quickSettings + (listOf(QuickSetting.TEMPERATURE) - quickSettings.toSet()))
        // Avant la version 3, un double appui involontaire masquait le boîtier, sans retour visible.
        if (version < 3) s = s.copy(fullscreen = false)
        // Classic était le boîtier d'origine : ceux qui l'ont gardé passent une fois à Heritage. Les autres choix restent.
        if (version < 4 && themeId == "classic-silver") s = s.copy(themeId = "heritage")
        // La recette chargée se devinait à ses valeurs ; elle est désormais désignée.
        if (version < 5) s = s.copy(recipeId = recipes.firstOrNull { it.profileId == profileId && it.adjustments == adjustments && (it.lens == null || it.lens == lens) }?.id)
        // La date devient un affichage à part entière, commun à toutes les pellicules et recettes.
        if (version < 6) s = s.copy(
            overlay = if (adjustments.dateStamp) s.overlay.copy(date = true, time = true) else s.overlay,
            adjustments = s.adjustments.copy(dateStamp = false),
            filmAdjustments = s.filmAdjustments.mapValues { it.value.copy(dateStamp = false) },
            recipes = s.recipes.map { it.copy(adjustments = it.adjustments.copy(dateStamp = false)) },
            quickSettings = s.quickSettings + (listOf(QuickSetting.DATE, QuickSetting.INDICATORS) - s.quickSettings.toSet()),
        )
        // La place de la date suit désormais l'appareil ; l'ancien défaut gênait la signature.
        if (version < 7 && s.overlay.corner == Corner.BOTTOM_RIGHT) s = s.copy(overlay = s.overlay.copy(corner = Corner.AUTO))
        // Le sens de l'image suit le téléphone : 4:3 et 3:4 ne sont plus deux réglages.
        if (version < 8) s = s.copy(capture = s.capture.copy(format = s.capture.format.oriented(false)), formatBeforeLens = s.formatBeforeLens?.oriented(false))
        if (version < 9) s = s.copy(quickSettings = s.quickSettings + (listOf(QuickSetting.SOUND) - s.quickSettings.toSet()))
        // Les témoins sont désormais dans la vidéo d'office. Un « Non » choisi avant ne se distingue pas de l'ancien réglage d'origine.
        if (version < 10 && s.overlay.indicators == Indicators.OFF) s = s.copy(overlay = s.overlay.copy(indicators = Indicators.VIDEO))
        // Le fichier montre désormais ce que montrait le viseur selfie. L'ancien réglage d'origine ne se distingue pas d'un choix.
        if (version < 11) s = s.copy(capture = s.capture.copy(mirrorSelfie = true))
        // « Originale seule » a laissé place à un interrupteur ; garder les deux ne fait rien perdre.
        if (version < 12 && s.photoSaveMode == SaveMode.ORIGINAL) s = s.copy(photoSaveMode = SaveMode.BOTH)
        return if (version >= VERSION) this else s.copy(version = VERSION)
    }

    val templates: List<OverlayTemplate> get() = overlays.mapNotNull(OverlayCode::decode)
    val customBodies: List<CustomBody> get() = bodies.mapNotNull(BodyCode::decode)

    val recipe: Recipe? get() = recipes.firstOrNull { it.id == recipeId }
    /** Le rendu en place ne correspond plus à la recette enregistrée. */
    val recipeModified: Boolean get() = recipe?.let { it.adjustments != adjustments || (it.lens ?: lens) != lens } == true

    /** Modifie le rendu en place. Une pellicule garde aussitôt ses réglages ; une recette attend d'être enregistrée. */
    fun adjusted(t: (LookAdjustments) -> LookAdjustments) =
        t(adjustments).let { copy(adjustments = it, filmAdjustments = if (recipe != null) filmAdjustments else filmAdjustments + (profileId to it)) }

    /** Réglages propres à une pellicule. La date et la LUT importée sont des choix généraux, communs à toutes. */
    fun adjustmentsOf(id: String): LookAdjustments =
        (kept()[id] ?: LookAdjustments()).copy(dateStamp = adjustments.dateStamp, lutId = adjustments.lutId)

    /** Reprend les réglages d'une version antérieure, sauf s'ils viennent d'une recette. */
    private fun kept() =
        if (recipe != null || profileId in filmAdjustments || recipes.any { it.profileId == profileId && it.adjustments == adjustments }) filmAdjustments
        else filmAdjustments + (profileId to adjustments)

    fun soundOf(film: FilmProfile) = filmSounds[film.id] ?: film.sound
    /** Choisir un bruit rallume le déclencheur : sinon le choix ne s'entendrait pas. */
    fun withSound(film: FilmProfile, sound: ShutterSound) = copy(shutterSound = shutterSound || sound != ShutterSound.NONE, filmSounds = if (sound == film.sound) filmSounds - film.id else filmSounds + (film.id to sound))
    fun withFilm(id: String) = copy(profileId = id, adjustments = adjustmentsOf(id), filmAdjustments = kept(), recipeId = null)
    fun withRecipe(r: Recipe, p: LensProfile?): AppSettings {
        val s = copy(profileId = r.profileId, adjustments = r.adjustments, filmAdjustments = kept(), recipeId = r.id)
        return if (r.lens == null || p == null) s else s.withLens(p).copy(lens = r.lens)
    }

    /** Monte un objectif avec la force qu'on lui avait donnée, et le format qui va avec. */
    fun withLens(p: LensProfile): AppSettings {
        val base = formatBeforeLens?.let { copy(capture = capture.copy(format = it), formatBeforeLens = null) } ?: this
        val mounted = base.copy(lens = LensChoice(p.id, lensIntensity[p.id] ?: 1f))
        val wide = p.format ?: return mounted
        return if (base.capture.format == wide) mounted else mounted.copy(capture = base.capture.copy(format = wide), formatBeforeLens = base.capture.format)
    }
    fun withLensIntensity(v: Float) = copy(lens = lens.copy(intensity = v), lensIntensity = lensIntensity + (lens.id to v))
    /** Format choisi à la main : il ne sera plus rendu automatiquement. */
    fun withCapture(t: (CaptureConfig) -> CaptureConfig) = t(capture).let { copy(capture = it, formatBeforeLens = if (it.format == capture.format) formatBeforeLens else null) }

    companion object { const val VERSION = 12 }
}

/** Réglages de prise de vue en place à la dernière utilisation. */
@Serializable
data class LastShot(val zoom: Float = 1f, val ev: Float = 0f, val manual: ManualControls = ManualControls())

@Serializable
data class LutRef(val id: String, val name: String)

@Serializable
enum class MediaKind { DEVELOPED, ORIGINAL, IMPORTED }

@Serializable
data class MediaEntry(
    val id: String,
    val uri: String,
    val createdAt: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val kind: MediaKind,
    val profileId: String? = null,
    val adjustments: LookAdjustments? = null,
    val lens: LensChoice? = null,
    val favorite: Boolean = false,
    /** Original dont est issu ce développement. */
    val sourceId: String? = null,
    val photo: Boolean = false,
    /** Ancienne marque d'un développement inachevé, remplacée par [DevelopJob]. Lue une dernière fois à l'ouverture. */
    val pending: Boolean = false,
    /** Photo sans pellicule gardée à côté de celle-ci. */
    val original: String? = null,
    val originalBytes: Long = 0,
    /** La signature IROLUMA est dans l'image. `null` = prise d'une version qui ne le notait pas. */
    val signed: Boolean? = null,
    /** Sans signature : coin resté libre, où une copie à publier peut la porter. */
    val room: Corner? = null,
) {
    /** Seules les images faites par IROLUMA se signent : une vidéo importée n'en vient pas. */
    val signable: Boolean get() = kind != MediaKind.IMPORTED
    /** Avant que ce soit noté, une image développée portait presque toujours la signature : mieux vaut la croire que la signer deux fois. */
    val isSigned: Boolean get() = signed ?: (kind == MediaKind.DEVELOPED)
    /** Note ce que le moteur a inscrit dans l'image : signature, date et textes [written]. */
    fun marked(on: Boolean, written: Overlay) = copy(signed = on, room = if (on) null else Signature.room(written, width, height, photo))
}

@Serializable
data class Library(val version: Int = 1, val entries: List<MediaEntry> = emptyList(), /** Développements demandés et pas encore rangés. */ val jobs: List<DevelopJob> = emptyList())

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

/** Place prise par ce que l'application a enregistré. Les fichiers importés restent à leur application d'origine : ils ne comptent pas. */
data class MediaUsage(val count: Int = 0, val bytes: Long = 0, val durationMs: Long = 0) {
    companion object {
        fun of(entries: List<MediaEntry>, keep: (MediaEntry) -> Boolean): MediaUsage =
            entries.filter { it.kind != MediaKind.IMPORTED && keep(it) }.let { l -> MediaUsage(l.size, l.sumOf { it.sizeBytes + it.originalBytes }, l.sumOf { it.durationMs }) }
    }
}

interface MediaRepository {
    val library: Flow<Library>
    suspend fun add(entry: MediaEntry)
    suspend fun update(id: String, transform: (MediaEntry) -> MediaEntry)
    /** Modifie la bibliothèque d'un bloc. */
    suspend fun edit(transform: (Library) -> Library)
    /** Supprime le fichier puis l'entrée. Renvoie faux si le système a refusé. */
    suspend fun delete(id: String): Boolean
    /** Efface la photo sans pellicule gardée à côté, et elle seule. */
    suspend fun deleteOriginal(id: String): Boolean
    /** Retire les entrées dont le fichier a disparu (supprimé depuis une autre application). */
    suspend fun prune()
}

/** Achats. Les prix viennent toujours de la boutique. */
interface PurchaseManager {
    val state: StateFlow<PurchaseState>
    fun refresh()
    fun purchase(offerId: String)
    fun restore()
    /** Faux là où rien ne s'achète : ni prix, ni achats à restaurer. */
    val store: Boolean get() = true
    /** Vrai uniquement dans les constructions de développement. */
    val canToggle: Boolean get() = false
    fun toggleForDevelopment() {}
}

enum class OfferPeriod { MONTHLY, YEARLY, LIFETIME }

data class Offer(val id: String, val period: OfferPeriod, val price: String)

data class PurchaseState(
    val premium: Boolean = false,
    val available: Boolean = false,
    val loading: Boolean = false,
    val pending: Boolean = false,
    val offers: List<Offer> = emptyList(),
    /** Formule en cours. `null` : aucune, ou inconnue. */
    val plan: OfferPeriod? = null,
    /** Faux quand l'abonnement est résilié et court jusqu'à la fin de la période payée. Google Play n'en donne pas la date à l'application. */
    val renews: Boolean = true,
    /** Premium ouvert par un QR Code : date de fin (ms). `null` quand il vient d'un achat. */
    val until: Long? = null,
)

interface HapticFeedbackManager {
    fun tick()
    fun click()
    fun shutter()
}

interface SoundManager {
    fun click()
    fun shutter(sound: ShutterSound)
    fun load()
}

val IrolumaJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}
