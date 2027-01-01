package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Développements. Chaque demande est écrite avant de partir : une application fermée trop tôt la retrouve au démarrage suivant. */
class Developments internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    /** Appelé une fois, au démarrage : reprend les demandes interrompues, puis range les résultats. */
    internal fun start() {
        scope.launch { resumeDevelopments() }
        scope.launch {
            app.platform.exporter.results.collect(::settle)
        }
    }

    // --- Développements. Chaque demande est écrite avant de partir : une application fermée trop tôt la retrouve au démarrage suivant.
    /** Demandes en attente, en cours ou arrêtées. */
    val jobs: StateFlow<List<DevelopJob>> = app.platform.media.library.map { it.jobs }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun develop(job: DevelopJob) { scope.launch { app.platform.media.edit { it.with(job) }; launchJob(job) } }
    fun newJob(source: MediaEntry, s: AppSettings, profileId: String, a: LookAdjustments, lens: LensChoice) =
        DevelopJob("j${app.platform.nowMs()}-${source.id}", source.id, profileId, a, lens, s.watermark, if (source.photo) s.overlay.still else s.overlay, source.createdAt - source.durationMs, codec = s.exportCodec, quality = s.exportQuality)
    internal suspend fun launchJob(j: DevelopJob) {
        val source = app.platform.media.library.first().entries.firstOrNull { it.id == j.sourceId } ?: return
        val look = app.films.resolve(j.profileId, j.adjustments, j.lens, j.watermark, j.overlay, j.shotAt)
        app.platform.exporter.start(ExportRequest(source, look, j.format, j.startMs, j.endMs, j.codec, j.quality, j.id))
    }
    private suspend fun resumeDevelopments() {
        val s = app.settings.filterNotNull().first()
        app.platform.media.edit { l ->
            // Une version précédente marquait l'original, sans garder les réglages demandés.
            val old = l.entries.filter { it.pending && it.profileId != null }.map { newJob(it, s, it.profileId!!, it.adjustments ?: LookAdjustments(), it.lens ?: LensChoice()) }
            l.copy(entries = l.entries.map { if (it.pending) it.copy(pending = false) else it }, jobs = l.jobs + old).reopened()
        }
        for (j in app.platform.media.library.first().jobs) if (!j.stopped) launchJob(j)
        // Compté au départ réel, pas à la mise en file : une panne n'accuse que la demande en cours.
        app.platform.exporter.state.map { (it as? ExportState.Running)?.jobId.orEmpty() }.distinctUntilChanged().collect { id -> if (id.isNotEmpty()) app.platform.media.edit { it.started(id) } }
    }
    /** Reprend une demande arrêtée, avec ses réglages d'origine. */
    fun resumeJobs() {
        app.click()
        scope.launch { for (j in app.platform.media.library.first().jobs.filter { it.stopped }) j.copy(stopped = false, tries = 0).let { n -> app.platform.media.edit { it.with(n) }; launchJob(n) } }
    }
    fun dropStoppedJobs() { app.click(); scope.launch { app.platform.media.edit { l -> l.copy(jobs = l.jobs.filterNot { it.stopped }) } } }
    /** Arrête le développement en cours et l'oublie ; l'original reste. */
    fun cancelDevelopment() {
        val id = (app.platform.exporter.state.value as? ExportState.Running)?.jobId
        scope.launch { if (!id.isNullOrEmpty()) app.platform.media.edit { it.without(id) }; app.platform.exporter.cancel() }
    }
    private suspend fun settle(r: ExportState) {
        when (r) {
            is ExportState.Done -> {
                var spare: String? = null
                app.platform.media.edit { l -> l.finished(r.jobId, r.entry).also { spare = it.second }.first }
                app.say(Notice.SAVED)
                spare?.let { id ->
                    // L'écran ouvert sur l'original passe à la vidéo qui le remplace.
                    app.restack { st -> st.filterNot { it == Screen.Develop(id) }.map { if (it == Screen.Player(id)) Screen.Player(r.entry.id) else it } }
                    if (!app.platform.media.delete(id)) app.say(Notice.DELETE_FAILED)
                }
            }
            is ExportState.Failed -> {
                // Prise supprimée pendant l'attente : la demande est partie avec elle.
                val expected = r.jobId.isEmpty() || app.platform.media.library.first().job(r.jobId) != null
                app.platform.media.edit { it.stopped(r.jobId) }
                if (expected) app.say(Notice.EXPORT_FAILED)
            }
            else -> Unit
        }
    }
}
