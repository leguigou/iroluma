package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Bêta-test vu de l'interface : l'accord, les messages, et le journal technique. Les échanges sont dans [BetaProgram]. */
class BetaTests internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    private val program get() = app.platform.beta
    private val busy get() = app.engine.value.recording.isBusy

    /** Appelé une fois, au démarrage. Rien n'est suivi tant que la personne n'est pas testeuse. */
    internal fun start() {
        scope.launch { program.pass.map { it != null }.distinctUntilChanged().collectLatest { if (it) follow() } }
        // Fin de période à l'heure dite, ou exclusion : les écrans du test se referment.
        scope.launch {
            var on = false
            program.pass.collect { p ->
                if (on && p == null) { if (!quitting) { app.restack { st -> st.filterNot(::ours).ifEmpty { listOf(Screen.Camera) } }; app.say(Notice.BETA_ENDED) }; quitting = false }
                on = p != null
            }
        }
    }
    private fun ours(s: Screen) = s == Screen.Beta || s == Screen.Report

    /** Des noms d'écrans, de pellicules et d'états : ni texte saisi, ni code, ni nom de fichier. */
    private suspend fun follow() = coroutineScope {
        fun <T> Flow<T>.noted(line: (T) -> String) = this@coroutineScope.launch { distinctUntilChanged().collect { program.note(line(it)) } }
        app.screen.map { it.toString().substringBefore('(') }.noted { "écran $it" }
        app.engine.map { Triple(it.status, it.recording::class, it.thermalThrottled) }.noted { _ -> app.engine.value.let { "caméra ${it.status}, ${state(it.recording)}${if (it.thermalThrottled) ", chaud" else ""}" } }
        app.engine.map { it.active }.noted { "capture ${it.mode} ${it.format} ${it.resolution} ${it.fps} ${it.facing} ${it.lensId ?: ""}" }
        app.settings.filterNotNull().map { "pellicule ${it.profileId}, cadre ${it.frameId ?: "aucun"}, objectif ${it.lens.id}, boîtier ${it.themeId}, viseur ${it.finder}" }.noted { it }
        launch {
            app.notice.filterNotNull().collect { (_, n) ->
                program.note("message $n")
                // Une panne pendant une prise attend sa fin : rien ne doit gêner l'enregistrement.
                if (n in FAULTS) launch { app.engine.first { !it.recording.isBusy }; program.trouble("$n") }
            }
        }
    }
    private fun state(r: RecordingState) = when (r) { is RecordingState.Active -> if (r.paused) "pause" else "enregistre"; RecordingState.Starting -> "démarre"; RecordingState.Finalizing -> "termine"; else -> "au repos" }

    // --- Accord
    private val _asking = MutableStateFlow(false)
    /** Une demande est en cours : le bouton attend. */
    val asking: StateFlow<Boolean> = _asking
    private val _refusal = MutableStateFlow<BetaResult?>(null)
    val refusal: StateFlow<BetaResult?> = _refusal
    /** La personne part d'elle-même, ou change de période : rien à lui annoncer. Retombe quand le départ est constaté. */
    private var quitting = false

    /** QR Code filmé ou lien ouvert : l'écran d'accord seulement, rien n'est envoyé. */
    internal fun offer(code: String) {
        if (busy) return app.say(Notice.LOCKED)
        _refusal.value = null; app.closePanel(); app.restack { st -> st.filterNot { it is Screen.BetaJoin } + Screen.BetaJoin(code) }
    }
    fun join(code: String, name: String) {
        if (_asking.value) return
        _asking.value = true; _refusal.value = null; app.click(); quitting = true
        scope.launch {
            try {
                val r = program.join(code, name)
                if (r == BetaResult.OK) { app.toCamera(); app.say(Notice.BETA_ON) } else _refusal.value = r
            } finally { _asking.value = false; quitting = false }
        }
    }
    fun leave() {
        app.click(); quitting = true
        app.restack { st -> st.filterNot(::ours).ifEmpty { listOf(Screen.Camera) } }
        scope.launch { program.leave() }
    }

    // --- Messages
    /** Gardé si l'on quitte l'écran avant d'envoyer, jusqu'à la fermeture de l'application. */
    private val _draft = MutableStateFlow(Report(ReportKind.BUG, "", ""))
    val draft: StateFlow<Report> = _draft
    fun write() { app.click(); app.open(Screen.Report) }
    fun edit(t: (Report) -> Report) = _draft.update(t)
    fun send() {
        val r = _draft.value
        if (_asking.value || !r.complete) return
        if (busy) return app.say(Notice.LOCKED)
        _asking.value = true; app.click()
        scope.launch {
            try {
                val sent = program.report(r)
                _draft.value = Report(ReportKind.BUG, "", "")
                if (sent == BetaSync.SENT || sent == BetaSync.WAITING) { app.restack { st -> st.filterNot { it == Screen.Report } }; app.say(if (sent == BetaSync.SENT) Notice.REPORT_SENT else Notice.REPORT_KEPT) }
            } finally { _asking.value = false }
        }
    }

    // --- Échanges
    /** À l'ouverture et en quittant l'application, jamais pendant une prise. Sans bêta-test, le site n'est pas joint. */
    fun sync() { if (program.supported && !busy) scope.launch { program.sync(); thank() } }
    /** Le cadre de remerciement, s'il vient d'arriver. Il ne se montre que sur le viseur au repos : il est déjà rangé avec les autres. */
    private suspend fun thank() {
        if (busy) return
        val frame = program.claim(app.stored.first().language ?: app.platform.systemLanguage) ?: return
        app.contents.first { it.available(frame.id) }
        if (app.screen.value == Screen.Camera && !busy && app.engine.value.poses.isEmpty()) app.open(Screen.BetaGift(frame.id)) else app.say(Notice.BETA_GIFT)
    }
    /** Pose le cadre reçu et revient au viseur. */
    fun useGift(id: String) { if (app.films.selectFrame(app.content.profile(id))) app.toCamera() }
    fun visible(on: Boolean) { program.visible(on); if (!on && program.pass.value != null) sync() }

    private companion object {
        val FAULTS = setOf(Notice.FAILED, Notice.INTERRUPTED, Notice.EXPORT_FAILED, Notice.PUBLISH_FAILED, Notice.AUDIO_LOST, Notice.SWITCH_REFUSED, Notice.WIDE_REFUSED, Notice.DELETE_FAILED, Notice.IMPORT_ERROR, Notice.LUT_ERROR, Notice.HEAT)
    }
}
