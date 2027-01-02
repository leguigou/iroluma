package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Pellicules du moment : elles entrent et sortent à leur date, jamais pendant une prise. Mode essai compris. */
class SeasonFilms internal constructor(private val app: AppModel, private val scope: CoroutineScope, shipped: Content) {
    /** Appelé une fois, au démarrage : suit les dates, la liste du site, la langue et le réglage. */
    internal fun start() {
        scope.launch {
            val choice = app.stored.map { it.seasonFilms to it.language }.distinctUntilChanged()
            val site = combine(app.platform.seasons.catalog, app.platform.beta.gifts) { c, gifts -> c to gifts }
            combine(site, app.platform.seasons.past, _day, choice, occupied) { (c, gifts), past, day, (on, language), busy -> if (busy) null else assemble(c, gifts, past, day, on, language) }
                .filterNotNull().collect { next ->
                    val before = content; _content.value = next
                    // Le choix enregistré suit : sans cela, la pellicule reviendrait d'elle-même l'année d'après.
                    val s = next.settled(app.stored.first())
                    fun lost(id: String?) = id != null && !next.available(id) && (before.available(id) || next.knows(id))
                    if (lost(s.profileId) || lost(s.frameId)) { app.platform.settings.update { next.current(next.settled(it)) }; app.say(if (lost(s.frameId)) Notice.FRAME_ENDED else Notice.FILM_ENDED) }
                }
        }
        if (app.platform.seasons.supported) scope.launch { while (true) { delay(60_000); checkDay() } }
        // Une autre langue peut avoir ses propres dessins.
        scope.launch { app.stored.map { it.language }.distinctUntilChanged().drop(1).collect { refreshSeasons() } }
    }

    // --- Pellicules du moment
    /** Le jour où l'on est : à minuit, les dates changent sans fermer l'application. */
    private fun today() = Day.of(app.platform.clock(app.platform.nowMs()))
    private val _day = MutableStateFlow(today())
    val day: StateFlow<Day> = _day
    private fun assemble(c: SeasonCatalog, gifts: List<FilmProfile>, past: List<FilmProfile>, day: Day, on: Boolean, language: String?): Content {
        if (gifts.isEmpty() && (!on || c === SeasonCatalog.EMPTY && past.isEmpty())) return base
        val l = language ?: app.platform.systemLanguage
        // Un cadre offert reste, même si l'on ne veut pas des pellicules du moment.
        val kept = gifts.map { Season.kept(it.localized(l)) }; if (!on) return base.with(kept, emptySet(), emptyList())
        val all = c.seasons.filter { s -> gifts.none { it.id == s.film.id } }.map { it.copy(film = it.film.localized(l)) }; val (now, other) = all.partition { it.on(day) }
        return base.with(kept + now, c.hidden, past.map { it.localized(l) } + other.map { it.film })
    }
    private val base = shipped
    private val _content = MutableStateFlow(assemble(app.platform.seasons.catalog.value, app.platform.beta.gifts.value, app.platform.seasons.past.value, _day.value, true, null))
    /** Pellicules, boîtiers et objectifs. Les pellicules du moment y entrent et en sortent à leur date, jamais pendant une prise. */
    val contents: StateFlow<Content> = _content
    val content: Content get() = _content.value
    /** Une prise en cours, ou une carte commencée, se termine avec son cadre. */
    private val occupied = app.engine.map { it.recording.isBusy || it.poses.isNotEmpty() && app.settings.value?.frameId?.let(content::season) != null }.distinctUntilChanged()
    /** Au retour dans l'application, et une fois par minute pendant qu'elle est ouverte. */
    fun checkDay() { _day.value = today() }

    internal suspend fun refreshSeasons() {
        val s = app.stored.first()
        // Rien n'est demandé au réseau pendant une prise : le prochain démarrage s'en chargera.
        if (app.platform.seasons.supported && s.seasonFilms && !app.engine.value.recording.isBusy) app.platform.seasons.refresh(s.language ?: app.platform.systemLanguage)
    }
    fun showSeasons(on: Boolean) { app.edit { it.copy(seasonFilms = on) }; if (on) scope.launch { app.stored.first { it.seasonFilms }; refreshSeasons() } }

    // --- Mode essai : toutes les pellicules de l'administration sur ce téléphone, sans leurs dates
    val trial: StateFlow<Boolean> = app.platform.seasons.trial
    private var entering = false
    internal fun enterTrial(code: String) {
        if (entering) return
        entering = true; app.toCamera()
        scope.launch {
            try {
                val s = app.stored.first()
                app.say(when (app.platform.seasons.enterTrial(code, s.language ?: app.platform.systemLanguage)) {
                    TrialResult.OK -> { app.edit { it.copy(seasonFilms = true) }; Notice.TRIAL_ON }
                    TrialResult.UNKNOWN -> Notice.UNLOCK_UNKNOWN
                    TrialResult.UNREACHABLE -> Notice.UNLOCK_OFFLINE
                })
            } finally { entering = false }
        }
    }
    /** Un objectif à l'essai se démonte avec le mode. */
    fun leaveTrial() { app.edit { s -> if (content.trials.any { it.id == s.lens.id }) s.copy(lens = com.iroluma.core.look.LensChoice()) else s }; scope.launch { app.platform.seasons.leaveTrial(app.stored.first().language ?: app.platform.systemLanguage) } }
    /** De retour après un passage par l'administration : en mode essai, la dernière modification se voit tout de suite. */
    fun returned() { if (trial.value) scope.launch { refreshSeasons() } }
}
