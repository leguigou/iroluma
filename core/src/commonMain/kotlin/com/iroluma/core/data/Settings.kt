package com.iroluma.core.data

import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Recipe
import com.iroluma.core.model.CaptureConfig
import com.iroluma.core.model.ExportCodec
import com.iroluma.core.model.ExportQuality
import com.iroluma.core.model.QualityTier
import com.iroluma.core.model.SaveMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Réglages accessibles depuis le menu Q ; l'ordre et la sélection sont personnalisables. */
@Serializable
enum class QuickSetting {
    ISO, SHUTTER, WHITE_BALANCE, FPS, GRAIN, FORMAT,
    KELVIN, FOCUS, RESOLUTION, INTENSITY, STABILIZATION, EXPOSURE,
    CONTRAST, SATURATION, SHARPNESS, VIGNETTE, HALATION, DIFFUSION, IMPERFECTIONS;

    /** Réservés à la version premium (réglages créatifs avancés). */
    val premium: Boolean get() = this in setOf(KELVIN, FOCUS, SHARPNESS, HALATION, DIFFUSION, CONTRAST, SATURATION)
}

@Serializable
data class AppSettings(
    val version: Int = 1,
    val capture: CaptureConfig = CaptureConfig(),
    val audio: Boolean = true,
    val saveMode: SaveMode = SaveMode.EFFECTS,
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
    val favoriteProfiles: Set<String> = emptySet(),
    val recipes: List<Recipe> = emptyList(),
    val luts: List<LutRef> = emptyList(),
    val themeId: String = "classic-silver",
    val grid: Boolean = false,
    val level: Boolean = false,
    val haptics: Boolean = true,
    val sounds: Boolean = false,
    val animations: Boolean = true,
    val fullscreen: Boolean = false,
    val minimalWhileRecording: Boolean = true,
    val language: String? = null,
    val checkUpdates: Boolean = true,
    val quickSettings: List<QuickSetting> = QuickSetting.entries,
) {
    /** Modifie la pellicule chargée et range aussitôt le résultat avec elle. */
    fun adjusted(t: (LookAdjustments) -> LookAdjustments) = t(adjustments).let { copy(adjustments = it, filmAdjustments = filmAdjustments + (profileId to it)) }

    /** Réglages propres à une pellicule. La date et la LUT importée sont des choix généraux, communs à toutes. */
    fun adjustmentsOf(id: String): LookAdjustments =
        (kept()[id] ?: LookAdjustments()).copy(dateStamp = adjustments.dateStamp, lutId = adjustments.lutId)

    /** Reprend les réglages d'une version antérieure, sauf s'ils viennent d'une recette. */
    private fun kept() =
        if (profileId in filmAdjustments || recipes.any { it.profileId == profileId && it.adjustments == adjustments }) filmAdjustments
        else filmAdjustments + (profileId to adjustments)

    fun withFilm(id: String) = copy(profileId = id, adjustments = adjustmentsOf(id), filmAdjustments = kept())
    fun withRecipe(r: Recipe) = copy(profileId = r.profileId, adjustments = r.adjustments, filmAdjustments = kept())
}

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
    val favorite: Boolean = false,
    /** Original dont est issu ce développement. */
    val sourceId: String? = null,
)

@Serializable
data class Library(val version: Int = 1, val entries: List<MediaEntry> = emptyList())

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface MediaRepository {
    val library: Flow<Library>
    suspend fun add(entry: MediaEntry)
    suspend fun update(id: String, transform: (MediaEntry) -> MediaEntry)
    /** Supprime le fichier puis l'entrée. Renvoie faux si le système a refusé. */
    suspend fun delete(id: String): Boolean
    /** Retire les entrées dont le fichier a disparu (supprimé depuis une autre application). */
    suspend fun prune()
}

/** Achats. Les prix viennent toujours de la boutique. */
interface PurchaseManager {
    val state: StateFlow<PurchaseState>
    fun refresh()
    fun purchase(offerId: String)
    fun restore()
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
)

interface HapticFeedbackManager {
    fun tick()
    fun click()
    fun shutter()
}

interface SoundManager {
    fun click()
    fun shutter()
    fun load()
}

val IrolumaJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}
