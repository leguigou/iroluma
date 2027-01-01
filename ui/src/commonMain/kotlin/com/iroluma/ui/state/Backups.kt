package com.iroluma.ui.state

import com.iroluma.core.data.*
import com.iroluma.core.data.RecipeFile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Sauvegarde, restauration et transfert. Un seul travail à la fois ; il continue si l'on quitte l'écran. */
class Backups(private val app: AppModel, private val scope: CoroutineScope) {
    private val platform get() = app.platform

    data class Work(val restoring: Boolean, val progress: Float = 0f)
    data class Incoming(val uri: String, /** `null` pendant la lecture. */ val read: BackupRead?)
    data class Report(val restored: Boolean, val result: BackupResult)

    private val _work = MutableStateFlow<Work?>(null)
    val work: StateFlow<Work?> = _work
    private val _incoming = MutableStateFlow<Incoming?>(null)
    val incoming: StateFlow<Incoming?> = _incoming
    private val _report = MutableStateFlow<Report?>(null)
    /** Issue du dernier travail, jusqu'au suivant. */
    val report: StateFlow<Report?> = _report
    private var job: Job? = null

    fun plan(s: AppSettings, l: List<MediaEntry>, c: BackupChoice) = Backup.plan(app.platform.nowMs(), app.platform.version, s, Library(entries = l), c)

    fun save(m: BackupManifest) = run(false) { p -> app.platform.vault.save(m, name(), p) }
    fun send(m: BackupManifest) = run(false) { p -> app.platform.vault.send(m, name(), p) }
    /** Un seul projet vers un autre téléphone, avec son original. */
    fun sendProject(id: String) {
        val s = app.settings.value ?: return
        val m = Backup.plan(app.platform.nowMs(), app.platform.version, s, Library(entries = app.library.value), id, true)
        app.open(Screen.Backup); send(m)
    }
    fun cancel() { app.click(); job?.cancel() }

    fun pick() { app.click(); scope.launch { app.platform.vault.pick()?.let(::open) } }
    fun open(uri: String) {
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        if (_work.value != null) return
        _report.value = null; _incoming.value = Incoming(uri, null); app.show(Screen.Restore)
        scope.launch {
            // Un projet effacé depuis n'est plus « déjà là ».
            app.platform.media.prune()
            val r = app.platform.vault.read(uri)
            _incoming.update { if (it?.uri == uri) Incoming(uri, r) else it }
        }
    }

    /** Projets de la sauvegarde absents de ce téléphone. */
    fun missing(m: BackupManifest, l: List<MediaEntry>): List<BackupItem> { val now = app.platform.nowMs(); return Backup.missing(m, Library(entries = l)) { "b$now-$it" } }

    fun restore(preferences: Boolean, collection: Boolean, projects: Boolean) {
        val i = _incoming.value ?: return; val m = (i.read as? BackupRead.Ok)?.manifest ?: return
        run(true) { p ->
            val items = if (projects) missing(m, app.platform.media.library.first().entries) else emptyList()
            val r = app.platform.vault.restore(i.uri, items, m.luts, p) { e -> app.platform.media.add(e) }
            if (r.end == BackupEnd.DONE) {
                val now = app.platform.nowMs()
                app.platform.settings.update { s ->
                    var x = Backup.withLuts(s, m.luts)
                    m.collection?.takeIf { collection }?.let { c -> x = Backup.merge(x, c) { "r$now-$it" } }
                    m.preferences?.takeIf { preferences }?.let { x = Backup.prefer(x, it) }
                    x
                }
            }
            r
        }
    }

    private fun run(restoring: Boolean, block: suspend ((Float) -> Unit) -> BackupResult?) {
        app.click()
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        if (_work.value != null) return
        _report.value = null; _work.value = Work(restoring)
        job = scope.launch {
            try { block { v -> _work.value = Work(restoring, v) }?.let { _report.value = Report(restoring, it) } } finally { _work.value = null }
        }
    }

    private fun name(): String {
        val c = app.platform.clock(app.platform.nowMs())
        fun two(n: Int) = "$n".padStart(2, '0')
        return "IROLUMA_${c.year}-${two(c.month)}-${two(c.day)}_${two(c.hour)}${two(c.minute)}.${RecipeFile.EXTENSION}"
    }

    companion object {
        /** Adresse d'une archive reçue du système. Un texte lu dans un fichier ou un QR Code ne porte jamais cette marque. */
        const val PREFIX = "iroluma-backup:"
    }
}
