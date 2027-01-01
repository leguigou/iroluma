package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Ce qui est chargé dans l'appareil : pellicule, cadre, objectif, LUT, et le rendu complet qui en résulte ([look]). */
class Films internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    /** Appelé une fois, au démarrage : chaque changement de réglage refait le rendu et l'envoie au moteur. */
    internal fun start() {
        scope.launch {
            if (app.stored.first().version < AppSettings.VERSION) app.platform.settings.update { it.migrated() }
            app.stored.first().let { s ->
                val start = s.defaultProfileId
                if (start != null && start != s.profileId && app.content.available(start)) app.platform.settings.update { it ->
                    val p = app.content.profile(start); val on = app.content.settled(it)
                    when {
                        // Un cadre ne se met plus « au démarrage » : il reste de lui-même d'une fois sur l'autre.
                        p.isFrame -> on.copy(defaultProfileId = null)
                        p.camcorder && on.capture.mode == CaptureMode.PHOTO -> on.copy(camcorder = Loaded(start, on.adjustmentsOf(start)))
                        else -> app.content.withFilm(on, start)
                    }
                }
            }
            app.settings.filterNotNull().map(app.shooting::framed).combine(app.contents) { s, c -> s to c.print(s) }
                .distinctUntilChangedBy { (s, print) -> listOf(s.profileId, s.adjustments, s.lens, s.watermark, s.overlay, print, app.content.profile(s.profileId)) }.collectLatest { (s, print) ->
                val r = resolve(s.profileId, s.adjustments, s.lens, s.watermark, s.overlay, print = print)
                _look.value = r
                app.camera.setLook(r)
            }
        }
    }

    private var lutCache: Pair<String, CubeLut>? = null
    private val _look = MutableStateFlow<ResolvedLook?>(null)
    val look: StateFlow<ResolvedLook?> = _look

    // --- Pellicules
    /** L'écran cache le déclencheur : pas pendant une prise. */
    fun openFilms() { if (app.engine.value.recording.isBusy) app.say(Notice.LOCKED) else { app.click(); app.open(Screen.Films) } }
    fun selectFilm(p: FilmProfile): Boolean {
        // Un tirage n'est pas une pellicule : on pose le cadre, avec le style qu'il suggère.
        if (p.isFrame) return selectFrame(p, true)
        if (!app.content.available(p.id)) { app.say(Notice.FILM_ENDED); return false }
        if (p.premium && !app.requirePremium()) return false
        if (modeLocked(p.id)) { app.say(Notice.LOCKED); return false }
        app.click()
        app.edit { app.content.withFilm(it, p.id) }
        return true
    }
    /** Passer de la vidéo à un négatif rouvre la caméra : jamais pendant une prise. */
    internal fun modeLocked(id: String) = app.engine.value.recording.isBusy && (app.content.profile(id).photoOnly || app.settings.value?.let { app.content.profile(it.profileId).photoOnly } == true)

    // --- Cadres
    /** Pose un cadre, ou le retire ([p] nul). La pellicule ne change pas, sauf si l'on demande aussi le [style] du cadre. */
    fun selectFrame(p: FilmProfile?, style: Boolean = false): Boolean {
        if (p != null && !app.content.available(p.id)) { app.say(Notice.FRAME_ENDED); return false }
        if (p?.premium == true && !app.requirePremium()) return false
        if (frameLocked(p?.id)) { app.say(Notice.LOCKED); return false }
        app.click()
        app.edit { s -> app.content.withFrame(s, p?.id).let { if (style) app.content.withStyle(it, true) else it } }
        return true
    }
    /** Un cadre change la forme de la photo, et rappelle le mode photo. */
    internal fun frameLocked(id: String?) = app.engine.value.recording.isBusy && (id != null || app.settings.value?.let(app.content::mount)?.isFrame == true)
    fun frameStyle(on: Boolean) { app.click(); app.edit { app.content.withStyle(it, on) } }
    fun openFrames() { if (app.engine.value.recording.isBusy) app.say(Notice.LOCKED) else { app.click(); app.open(Screen.Frames) } }
    /** Charge la pellicule ou la recette si besoin, puis ouvre ses valeurs. */
    fun editLook(m: FilmMenu) {
        val s = app.settings.value ?: return
        val r = s.recipes.firstOrNull { it.id == m.recipeId }
        val ready = when {
            r != null -> s.recipeId == r.id || app.recipes.selectRecipe(r)
            else -> (s.recipe == null && s.profileId == m.filmId) || selectFilm(app.content.profile(m.filmId))
        }
        if (ready) { app.openPanel(Panel.LOOK) }
    }
    /** Rend à une pellicule ses valeurs d'origine, sans toucher à la recette éventuellement chargée. */
    fun resetFilm(id: String) = app.edit { s ->
        if (s.recipe == null && s.profileId == id) s.adjusted { LookAdjustments(dateStamp = it.dateStamp, lutId = it.lutId) } else s.copy(filmAdjustments = s.filmAdjustments - id)
    }
    fun stepFilm(direction: Int) {
        val s = app.settings.value ?: return
        val usable = app.content.films(s).filter { (!it.premium || app.premium.value.premium) && !it.isFrame }
        val i = usable.indexOfFirst { it.id == s.profileId }
        selectFilm(usable[(i + direction + usable.size) % usable.size])
    }
    fun toggleFavorite(id: String) = app.edit { it.copy(favoriteProfiles = if (id in it.favoriteProfiles) it.favoriteProfiles - id else it.favoriteProfiles + id) }
    fun selectLens(p: LensProfile) {
        if (p.premium && !app.requirePremium()) return
        if (formatLocked(p)) return app.say(Notice.LOCKED)
        app.click(); app.edit { it.withLens(p) }
    }
    /** Un objectif qui change le format ne peut pas être monté ni démonté pendant une prise. */
    internal fun formatLocked(p: LensProfile) = app.engine.value.recording.isBusy && (p.format != null || app.settings.value?.formatBeforeLens != null)

    fun importLut() {
        if (!app.requirePremium()) return
        scope.launch {
            val (name, text) = app.platform.pickLut() ?: return@launch
            try {
                withContext(Dispatchers.Default) { CubeLut.parse(text) }
                val id = "lut${app.platform.nowMs()}"
                app.platform.saveLut(id, text)
                app.platform.settings.update { it.copy(luts = it.luts + LutRef(id, name), adjustments = it.adjustments.copy(lutId = id)) }
            } catch (e: IllegalArgumentException) { app.say(Notice.LUT_ERROR) }
        }
    }

    /** Rendu complet d'une combinaison pellicule, réglages et objectif. */
    suspend fun resolve(profileId: String, a: LookAdjustments, lens: LensChoice, watermark: Boolean, overlay: Overlay = Overlay(), shotAt: Long? = null, print: Print? = app.content.profile(profileId).print) =
        LookResolver.resolve(app.content.profile(profileId), a, a.lutId?.let { lut(it) }, app.content.optics(lens), watermark, overlay, shotAt, print)

    suspend fun lut(id: String): CubeLut? {
        lutCache?.let { if (it.first == id) return it.second }
        val text = app.platform.readLut(id) ?: return null
        return withContext(Dispatchers.Default) { runCatching { CubeLut.parse(text) }.getOrNull() }?.also { lutCache = id to it }
    }

    /** Un bruit choisi se fait entendre tout de suite, même celui d'une pellicule qu'on n'a pas encore utilisée. */
    fun setSound(film: FilmProfile, sound: ShutterSound) {
        app.edit { it.withSound(film, sound) }
        if (sound != ShutterSound.NONE) { app.platform.sounds.load(); app.platform.sounds.shutter(sound) }
    }
}
