package com.iroluma.core.data

import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Overlay
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.ExportCodec
import com.iroluma.core.model.ExportQuality
import kotlinx.serialization.Serializable

/**
 * Développement demandé, écrit sur le téléphone avant de commencer et retiré une fois le fichier rangé.
 * Une application fermée, un téléphone éteint : la demande repart au démarrage suivant, avec les mêmes réglages.
 */
@Serializable
data class DevelopJob(
    val id: String,
    val sourceId: String,
    val profileId: String,
    val adjustments: LookAdjustments = LookAdjustments(),
    val lens: LensChoice = LensChoice(),
    val watermark: Boolean = true,
    val overlay: Overlay = Overlay(),
    val shotAt: Long? = null,
    /** `null` = format de la source. */
    val format: AspectFormat? = null,
    val startMs: Long = 0,
    val endMs: Long? = null,
    val codec: ExportCodec = ExportCodec.H264,
    val quality: ExportQuality = ExportQuality.STANDARD,
    /** L'original s'efface une fois la vidéo développée rangée, jamais avant. */
    val dropOriginal: Boolean = false,
    /** Départs sans arrivée. Compté au départ : une panne qui ferme l'application compte aussi. */
    val tries: Int = 0,
    /** N'est plus relancé tout seul ; la personne décide. */
    val stopped: Boolean = false,
) {
    companion object { const val MAX_TRIES = 3 }
}

// --- Vie d'une demande. Fonctions pures : la bibliothèque les applique d'un bloc.

fun Library.job(id: String): DevelopJob? = jobs.firstOrNull { it.id == id }
fun Library.with(job: DevelopJob) = copy(jobs = jobs.filterNot { it.id == job.id } + job)
fun Library.without(jobId: String) = copy(jobs = jobs.filterNot { it.id == jobId })
fun Library.started(jobId: String) = copy(jobs = jobs.map { if (it.id == jobId) it.copy(tries = it.tries + 1) else it })
fun Library.stopped(jobId: String) = copy(jobs = jobs.map { if (it.id == jobId) it.copy(stopped = true) else it })

/** À l'ouverture : ce qui a déjà échoué plusieurs fois attend une décision, et une demande sans original n'a plus d'objet. */
fun Library.reopened(): Library {
    val known = entries.map { it.id }.toSet()
    return copy(jobs = jobs.filter { it.sourceId in known }.map { if (it.tries >= DevelopJob.MAX_TRIES) it.copy(stopped = true) else it })
}

/** Range le fichier obtenu. Rend aussi l'original à effacer, s'il a été demandé et si aucune autre demande n'en a besoin. */
fun Library.finished(jobId: String, made: MediaEntry): Pair<Library, String?> {
    val job = job(jobId); val rest = without(jobId).let { l -> l.copy(entries = l.entries.filter { it.uri != made.uri } + made) }
    if (job?.dropOriginal != true || entries.firstOrNull { it.id == job.sourceId }?.kind != MediaKind.ORIGINAL) return rest to null
    val other = rest.jobs.firstOrNull { it.sourceId == job.sourceId } ?: return rest to job.sourceId
    return rest.with(other.copy(dropOriginal = true)) to null
}

/** Originaux dont une version développée est rangée : les effacer ne perd aucune image, seulement la possibilité de changer de pellicule. */
val Library.spareOriginals: List<MediaEntry> get() {
    val developed = entries.filter { it.kind == MediaKind.DEVELOPED }.mapNotNull { it.sourceId }.toSet(); val awaited = jobs.map { it.sourceId }.toSet()
    return entries.filter { it.original != null || it.kind == MediaKind.ORIGINAL && it.id in developed && it.id !in awaited }
}
