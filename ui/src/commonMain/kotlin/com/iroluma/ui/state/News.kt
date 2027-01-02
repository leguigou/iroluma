package com.iroluma.ui.state

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Une nouveauté à annoncer, et l'onglet où elle se trouve. */
sealed interface Novelty {
    val id: String
    val name: String
    val panel: Panel
    data class Film(val film: FilmProfile) : Novelty {
        override val id get() = film.id
        override val name get() = film.fullName
        override val panel get() = if (film.isFrame) Panel.FRAMES else Panel.FILMS
    }
    data class Lens(val lens: LensProfile) : Novelty {
        override val id get() = lens.id
        override val name get() = lens.name
        override val panel get() = Panel.LENSES
    }
}

/** Pellicules, cadres et objectifs arrivés depuis la dernière ouverture : annoncés une fois, jusqu'à ce qu'on ferme la carte ou qu'on aille voir. */
class News internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    private val _items = MutableStateFlow<List<Novelty>>(emptyList())
    val items: StateFlow<List<Novelty>> = _items

    internal fun start() {
        scope.launch {
            // Les réglages d'une version antérieure sont d'abord convertis.
            val before = app.stored.first { it.version >= AppSettings.VERSION }.known
            if (before == null) {
                // Première ouverture : tout est nouveau, donc rien ne l'est. Les pellicules du moment attendront la suivante.
                app.platform.settings.update { it.copy(known = shipped()) }
                return@launch
            }
            if (before.isEmpty()) app.platform.settings.update { it.copy(known = shipped() - ADDED) }
            combine(app.contents, app.stored.map { it.known.orEmpty() }.distinctUntilChanged(), app.seasons.trial) { c, known, trial ->
                // Un cadre offert a déjà son écran.
                // Le mode essai montre toutes les pellicules de l'administration : les annoncer n'aurait pas de sens.
                if (trial || known.isEmpty()) emptyList() else c.profiles.filter { it.id !in known && c.season(it.id)?.kept != true }.map(Novelty::Film) + c.lenses.filter { it.id !in known }.map(Novelty::Lens)
            }.collect { _items.value = it }
        }
    }
    private fun shipped() = app.content.run { shipped.map { it.id } + lenses.map { it.id } }.toSet()

    fun close() { app.click(); seen() }
    /** Ouvre l'onglet de [n], la rangée placée dessus. Rien n'est chargé à la place de ce qui est dans l'appareil. */
    fun see(n: Novelty) {
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        app.click(); target = n.id; seen(); app.openPanel(n.panel)
    }
    private fun seen() {
        val ids = _items.value.map { it.id }; _items.value = emptyList()
        app.edit { it.copy(known = it.known.orEmpty() + ids) }
    }

    private var target: String? = null
    /** Place dans une rangée de la nouveauté qu'on vient de demander, une seule fois. `null` : la rangée s'ouvre sur ce qui est chargé. */
    internal fun place(ids: List<String>): Int? = target?.let(ids::indexOf)?.takeIf { it >= 0 }.also { target = null }

    private companion object {
        /** Arrivés en même temps que cette annonce : ceux qui mettent à jour les découvrent. */
        val ADDED = setOf("beauty-85", "glamour-100", "bokeh-75", "star-6", "nocturne-50", "prism", "miniature")
    }
}
