package com.iroluma.core.data

import com.iroluma.core.look.Corner
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Overlay
import com.iroluma.core.look.Signature
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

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
    /** Cadre de la photo. `null` : aucun, ou photo d'avant les cadres, dont [profileId] dit tout. */
    val frameId: String? = null,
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
