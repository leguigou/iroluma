package com.iroluma.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.iroluma.core.camera.CameraEngine
import com.iroluma.core.data.*
import com.iroluma.core.data.QrMatrix
import com.iroluma.core.look.ResolvedLook
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class Permission { UNKNOWN, GRANTED, DENIED, BLOCKED }

data class PermissionState(val camera: Permission = Permission.UNKNOWN, val microphone: Permission = Permission.UNKNOWN)

data class PickedVideo(val uri: String, val durationMs: Long, val sizeBytes: Long, val width: Int, val height: Int, val createdAt: Long)

/** Tout ce que l'interface attend du système hôte. Une implémentation par plateforme, une pour les tests visuels. */
/** Fichiers temporaires de l'application, par nature. */
enum class CacheKind { UPDATES, EXPORTS, SHARED, OTHER }
data class StorageInfo(val free: Long, val total: Long, val cache: Map<CacheKind, Long>) { val used: Long get() = cache.values.sum() }

/** Réseau social installé sur le téléphone, sous le nom que lui donne le téléphone. */
data class ShareTarget(val id: String, val label: String)

interface AppPlatform {
    val camera: CameraEngine
    val settings: SettingsRepository
    val media: MediaRepository
    val exporter: ExportEngine
    val purchases: PurchaseManager
    val updates: UpdateManager get() = NoUpdates
    val unlock: UnlockManager get() = NoUnlock
    val referral: ReferralManager get() = NoReferral
    val seasons: SeasonFeed get() = NoSeasons
    val beta: BetaProgram get() = NoBeta
    /** Dessin d'une pellicule du moment, gardé sur le téléphone. */
    suspend fun seasonArt(name: String, side: Int): ImageBitmap? = null
    /** « 14 févr. », dans la langue de l'application. */
    fun formatDay(day: Day): String
    /** Langue du téléphone, sur deux lettres. */
    val systemLanguage: String
    val haptics: HapticFeedbackManager
    val sounds: SoundManager
    val vault: BackupVault

    val permissions: StateFlow<PermissionState>
    fun requestCamera()
    fun requestMicrophone()
    fun openSystemSettings()

    val batteryPercent: StateFlow<Int?>
    /** Le téléphone est branché et se recharge. */
    val charging: StateFlow<Boolean>
    /** Inclinaison latérale en degrés, 0 = horizon droit. Vide si aucun capteur. */
    val roll: Flow<Float>
    val reduceMotion: Boolean
    val version: String
    val isDebug: Boolean
    fun nowMs(): Long
    fun formatDate(ms: Long): String
    fun freeSpaceBytes(): Long
    suspend fun storage(): StorageInfo
    /** Efface les fichiers temporaires, sauf ceux qui servent en ce moment. Rend le nombre d'octets libérés. */
    suspend fun clearCache(): Long

    fun player(uri: String, develop: Boolean = false): PlayerController
    suspend fun thumbnail(uri: String): ImageBitmap?
    fun share(uri: String)
    /** Réseaux présents sur ce téléphone et prêts à recevoir une photo ou une vidéo. */
    fun shareTargets(photo: Boolean): List<ShareTarget>
    /** Ouvre directement [target] avec le fichier ; la personne choisit là-bas entre fil, story et message. */
    fun publish(uri: String, target: ShareTarget)
    /** Copie temporaire de [m], signée par le moteur de rendu avec [look]. `null` = impossible. La galerie n'en garde rien. */
    suspend fun signedCopy(m: MediaEntry, look: ResolvedLook, progress: (Float) -> Unit): String?
    fun shareText(text: String)
    /** Le texte copié, lu seulement quand on touche « Coller ». */
    fun pasteText(): String?
    /** Ouvre le navigateur du téléphone. L'application elle-même n'accède pas au réseau. */
    fun openLink(url: String)
    /** Photo de la planche, dont le grand côté ne dépasse pas [side] points : la taille d'un écran, ou plus pour s'en approcher. */
    suspend fun photo(uri: String, side: Int = 2400): ImageBitmap?

    /** Sélecteurs système : aucun accès global aux fichiers n'est demandé. */
    suspend fun pickVideo(): PickedVideo?
    suspend fun pickLut(): Pair<String, String>?
    suspend fun saveLut(id: String, text: String)
    suspend fun readLut(id: String): String?

    // --- Recettes : tout se passe sur l'appareil.
    /** Date et heure locales. */
    fun clock(ms: Long): com.iroluma.core.look.OsdClock
    fun qr(text: String): QrMatrix
    /** Lit une image ou un fichier choisi. `null` = abandon, texte vide = rien de lisible. */
    suspend fun pickRecipe(image: Boolean): String?
    /** Photo choisie, recadrée puis développée par le moteur de rendu. */
    suspend fun developPhoto(look: ResolvedLook, width: Int, height: Int): ImageBitmap?
    fun shareImage(image: ImageBitmap, name: String)
    suspend fun saveImage(image: ImageBitmap, name: String): Boolean
    fun shareRecipeFile(name: String, text: String)

    /** Au viseur, l'écran tourne avec le téléphone ; pendant l'enregistrement, il ne tourne plus. */
    fun holdDisplay(viewfinder: Boolean, recording: Boolean)

    @Composable fun Viewfinder(modifier: Modifier)
    @Composable fun VideoSurface(player: PlayerController, modifier: Modifier)
    @Composable fun OnBack(enabled: Boolean, action: () -> Unit)
}
