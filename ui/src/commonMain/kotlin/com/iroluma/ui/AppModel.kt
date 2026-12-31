package com.iroluma.ui

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class Panel { NONE, QUICK, FILMS, LENSES, BODY, FINDER, LOOK }

/** Options d'une pellicule, ou d'une recette si [recipeId] est donné. */
data class FilmMenu(val filmId: String, val recipeId: String? = null)

sealed interface Screen {
    data object Camera : Screen
    data object Settings : Screen
    data object Gallery : Screen
    data class Player(val id: String) : Screen
    data class Develop(val id: String) : Screen
    data class RecipeCard(val id: String) : Screen
    data object RecipeReceived : Screen
    data object RecipeImport : Screen
    data object Films : Screen
    /** Boîtier reçu, ou installé s'il a un identifiant. */
    data class Body(val id: String?) : Screen
    data object BodyAdd : Screen
    data object Display : Screen
    /** Modèle d'incrustation reçu, ou enregistré s'il a un identifiant. */
    data class OverlayCard(val id: String?) : Screen
    data object OverlayAdd : Screen
    data object Cache : Screen
    data object Backup : Screen
    /** Sauvegarde ouverte, à restaurer. */
    data object Restore : Screen
    data object Premium : Screen
    data object Referral : Screen
    /** Invitation reçue, à accepter. */
    data class Invite(val code: String) : Screen
    /** Clé d'un parrain, à reprendre sur ce téléphone. */
    data class SponsorMove(val key: String) : Screen
    /** Le QR Code de secours, à montrer au nouveau téléphone. */
    data object Rescue : Screen
    data object Recover : Screen
    /** « J'ai une invitation » : la filmer ou la coller. */
    data object Guest : Screen
    data object Privacy : Screen
    data object Licenses : Screen
}

enum class FoundKind { BODY, OVERLAY, RECIPE, UNLOCK, INVITE, SPONSOR, TRIAL }
data class Found(val text: String, val kind: FoundKind, val name: String, val premium: Boolean = false)

/** Messages brefs affichés dans le viseur ; le texte est résolu par l'interface. */
enum class Notice { TRIAL_ON, FILM_ENDED, UNSUPPORTED, WIDE_REFUSED, SAVED, NO_SPACE, INTERRUPTED, TOO_SHORT, FAILED, EXPORT_FAILED, LUT_ERROR, IMPORT_ERROR, HEAT, UNLOCKED, UNLOCK_USED, UNLOCK_UNKNOWN, UNLOCK_OFFLINE, AUDIO_LOST, MIC_DENIED, RECIPE_SAVED, LOCKED, DELETE_FAILED, UP_TO_DATE, RECIPE_UNREADABLE, RECIPE_NEWER, IMAGE_SAVED, BODIES_FULL, OVERLAYS_FULL, CACHE_CLEARED, CACHE_IN_USE, SWITCH_REFUSED, PHOTO_ONLY, FLASH_OFF, FLASH_AUTO, FLASH_ON, FLASH_MANUAL, LAMP_OFF, LAMP_ON, INVITED, GUEST_TAKE, GIFT, FRIEND, TIER_REACHED, BE_SPONSOR, SPONSOR_MOVED, ORIGINALS_DELETED, PUBLISH_FAILED }

/**
 * État et logique de l'application, sans dépendance à une plateforme.
 * Flux unidirectionnel : les écrans lisent des StateFlow et appellent des méthodes.
 */
class AppModel(val platform: AppPlatform, shipped: Content, private val scope: CoroutineScope) {
    val camera = platform.camera
    val engine: StateFlow<EngineState> = camera.state
    private val stored = platform.settings.settings
    private fun today() = Day.of(platform.clock(platform.nowMs()))

    // --- Pellicules du moment
    /** Le jour où l'on est : à minuit, les dates changent sans fermer l'application. */
    private val _day = MutableStateFlow(today())
    val day: StateFlow<Day> = _day
    private fun assemble(c: SeasonCatalog, past: List<FilmProfile>, day: Day, on: Boolean, language: String?): Content {
        if (!on || c === SeasonCatalog.EMPTY && past.isEmpty()) return base
        val l = language ?: platform.systemLanguage
        val all = c.seasons.map { it.copy(film = it.film.localized(l)) }; val (now, other) = all.partition { it.on(day) }
        return base.with(now, c.hidden, past.map { it.localized(l) } + other.map { it.film })
    }
    private val base = shipped
    private val _content = MutableStateFlow(assemble(platform.seasons.catalog.value, platform.seasons.past.value, _day.value, true, null))
    /** Pellicules, boîtiers et objectifs. Les pellicules du moment y entrent et en sortent à leur date, jamais pendant une prise. */
    val contents: StateFlow<Content> = _content
    val content: Content get() = _content.value
    /** Une prise en cours, ou une carte commencée, se termine avec sa pellicule. */
    private val occupied = engine.map { it.recording.isBusy || it.poses.isNotEmpty() && content.season(_look.value?.profile?.id.orEmpty()) != null }.distinctUntilChanged()
    /** Au retour dans l'application, et une fois par minute pendant qu'elle est ouverte. */
    fun checkDay() { _day.value = today() }
    /** Droits en vigueur : un achat, ou un QR Code jusqu'à sa date de fin. Un code qui expire pendant une prise vaut jusqu'à la fin de cette prise. */
    val premium: StateFlow<PurchaseState> = platform.run {
        fun rights(p: PurchaseState, until: Long?) = if (until == null || p.premium) p else p.copy(premium = true, until = until)
        val now = rights(purchases.state.value, unlock.until.value)
        combine(purchases.state, unlock.until, engine.map { it.recording.isBusy }.distinctUntilChanged()) { p, u, busy -> Triple(p, u, busy) }
            .scan(now) { last, (p, u, busy) -> rights(p, u ?: last.until.takeIf { busy }) }
            .stateIn(scope, SharingStarted.Eagerly, now)
    }

    /** Préférences enregistrées, ramenées aux droits et aux pellicules du jour. */
    val settings: StateFlow<AppSettings?> = combine(stored, premium, _content) { s, p, c -> Entitlements.enforce(s, c, p.premium) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    val library: StateFlow<List<MediaEntry>> = platform.media.library
        .map { l -> l.entries.sortedByDescending { it.createdAt } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Camera))
    val screen: StateFlow<Screen> = _stack.map { it.last() }.stateIn(scope, SharingStarted.Eagerly, Screen.Camera)
    private val _panel = MutableStateFlow(Panel.NONE)
    val panel: StateFlow<Panel> = _panel
    private val _manual = MutableStateFlow(ManualControls())
    val manual: StateFlow<ManualControls> = _manual
    private val _notice = MutableStateFlow<Pair<Int, Notice>?>(null)
    val notice: StateFlow<Pair<Int, Notice>?> = _notice
    val diagnostics = MutableStateFlow(false)
    private val _lamp = MutableStateFlow(false)
    /** Lampe allumée en vidéo. Jamais mémorisée d'une séance à l'autre. */
    val lamp: StateFlow<Boolean> = _lamp

    private var lutCache: Pair<String, CubeLut>? = null
    private val _look = MutableStateFlow<ResolvedLook?>(null)
    val look: StateFlow<ResolvedLook?> = _look

    init {
        scope.launch {
            if (stored.first().version < AppSettings.VERSION) platform.settings.update { it.migrated() }
            stored.first().let { s ->
                val start = s.defaultProfileId
                if (start != null && start != s.profileId && content.available(start)) platform.settings.update { it.withFilm(start) }
            }
            settings.filterNotNull().map(::framed).combine(_content) { s, c -> s to c.profile(s.profileId).print(s.capture.format) }
                .distinctUntilChangedBy { (s, print) -> listOf(s.profileId, s.adjustments, s.lens, s.watermark, s.overlay, print, content.profile(s.profileId)) }.collectLatest { (s, print) ->
                val r = resolve(s.profileId, s.adjustments, s.lens, s.watermark, s.overlay).copy(print = print)
                _look.value = r
                camera.setLook(r)
            }
        }
        scope.launch {
            // Les derniers réglages d'abord, la caméra ensuite : elle s'ouvre telle qu'on l'a laissée.
            settings.filterNotNull().first().lastShot.let { l -> _manual.value = l.manual; camera.setManual(l.manual); camera.restore(l.zoom, l.ev) }
            launch { remember() }
            settings.filterNotNull().map(::captureConfig).distinctUntilChanged().collect { camera.configure(it) }
        }
        scope.launch { resumeDevelopments() }
        scope.launch {
            val choice = stored.map { it.seasonFilms to it.language }.distinctUntilChanged()
            combine(platform.seasons.catalog, platform.seasons.past, _day, choice, occupied) { c, past, day, (on, language), busy -> if (busy) null else assemble(c, past, day, on, language) }
                .filterNotNull().collect { next ->
                    val before = content; _content.value = next
                    // Le choix enregistré suit : sans cela, la pellicule reviendrait d'elle-même l'année d'après.
                    val lost = stored.first().profileId
                    if (!next.available(lost) && (before.available(lost) || next.knows(lost))) { platform.settings.update { if (it.profileId == lost) it.withFilm(next.fallback.id) else it }; say(Notice.FILM_ENDED) }
                }
        }
        if (platform.seasons.supported) scope.launch { while (true) { delay(60_000); checkDay() } }
        // Une autre langue peut avoir ses propres dessins.
        scope.launch { stored.map { it.language }.distinctUntilChanged().drop(1).collect { refreshSeasons() } }
        // Un filleul compte à sa cinquième prise. Hors ligne, le prochain démarrage réessaie.
        scope.launch {
            combine(platform.referral.state, engine) { r, e -> r.guest && r.takes >= GUEST_TAKES && !e.recording.isBusy }
                .distinctUntilChanged().collect { if (it) confirmGuest() }
        }
        scope.launch { combine(settings.filterNotNull().map { it.flash }, _lamp) { f, l -> f to l }.distinctUntilChanged().collect { (f, l) -> camera.setLight(f, l) } }
        // La lampe chauffe et vide la batterie : elle ne se rallume jamais seule en revenant à la vidéo ou à la caméra arrière.
        scope.launch { engine.map { it.active.mode == CaptureMode.VIDEO && it.capabilities.flash }.distinctUntilChanged().collect { if (!it) _lamp.value = false } }
        scope.launch { settings.filterNotNull().map { (it.finder != Finder.NONE).let { f -> (f || showsDistance(it)) to f } }.distinctUntilChanged().collect { (on, light) -> camera.setReading(on, light) } }
        scope.launch { settings.filterNotNull().map { it.quality }.distinctUntilChanged().collect { camera.setQuality(it) } }
        scope.launch { settings.filterNotNull().map { it.sounds || it.shutterSound }.distinctUntilChanged().collect { if (it) platform.sounds.load() } }
        scope.launch { camera.events.collect(::onEvent) }
        scope.launch { combine(screen, engine) { s, e -> (s == Screen.Camera) to e.recording.isBusy }.distinctUntilChanged().collect { (v, r) -> platform.holdDisplay(v, r) } }
        scope.launch {
            platform.exporter.results.collect(::settle)
        }
    }

    /** Zoom, exposition et réglages manuels, une fois le geste terminé. */
    private suspend fun remember() {
        combine(engine.filter { it.status == EngineStatus.RUNNING }, _manual) { e, m -> LastShot(e.zoom, e.ev, m) }.distinctUntilChanged().collectLatest { l ->
            delay(800)
            if (settings.value?.lastShot != l) platform.settings.update { it.copy(lastShot = l) }
        }
    }

    // --- Développements. Chaque demande est écrite avant de partir : une application fermée trop tôt la retrouve au démarrage suivant.
    /** Demandes en attente, en cours ou arrêtées. */
    val jobs: StateFlow<List<DevelopJob>> = platform.media.library.map { it.jobs }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun develop(job: DevelopJob) { scope.launch { platform.media.edit { it.with(job) }; launchJob(job) } }
    fun newJob(source: MediaEntry, s: AppSettings, profileId: String, a: LookAdjustments, lens: LensChoice) =
        DevelopJob("j${platform.nowMs()}-${source.id}", source.id, profileId, a, lens, s.watermark, if (source.photo) s.overlay.still else s.overlay, source.createdAt - source.durationMs, codec = s.exportCodec, quality = s.exportQuality)
    private suspend fun launchJob(j: DevelopJob) {
        val source = platform.media.library.first().entries.firstOrNull { it.id == j.sourceId } ?: return
        val look = resolve(j.profileId, j.adjustments, j.lens, j.watermark, j.overlay, j.shotAt)
        platform.exporter.start(ExportRequest(source, look, j.format, j.startMs, j.endMs, j.codec, j.quality, j.id))
    }
    private suspend fun resumeDevelopments() {
        val s = settings.filterNotNull().first()
        platform.media.edit { l ->
            // Une version précédente marquait l'original, sans garder les réglages demandés.
            val old = l.entries.filter { it.pending && it.profileId != null }.map { newJob(it, s, it.profileId!!, it.adjustments ?: LookAdjustments(), it.lens ?: LensChoice()) }
            l.copy(entries = l.entries.map { if (it.pending) it.copy(pending = false) else it }, jobs = l.jobs + old).reopened()
        }
        for (j in platform.media.library.first().jobs) if (!j.stopped) launchJob(j)
        // Compté au départ réel, pas à la mise en file : une panne n'accuse que la demande en cours.
        platform.exporter.state.map { (it as? ExportState.Running)?.jobId.orEmpty() }.distinctUntilChanged().collect { id -> if (id.isNotEmpty()) platform.media.edit { it.started(id) } }
    }
    /** Reprend une demande arrêtée, avec ses réglages d'origine. */
    fun resumeJobs() {
        click()
        scope.launch { for (j in platform.media.library.first().jobs.filter { it.stopped }) j.copy(stopped = false, tries = 0).let { n -> platform.media.edit { it.with(n) }; launchJob(n) } }
    }
    fun dropStoppedJobs() { click(); scope.launch { platform.media.edit { l -> l.copy(jobs = l.jobs.filterNot { it.stopped }) } } }
    /** Arrête le développement en cours et l'oublie ; l'original reste. */
    fun cancelDevelopment() {
        val id = (platform.exporter.state.value as? ExportState.Running)?.jobId
        scope.launch { if (!id.isNullOrEmpty()) platform.media.edit { it.without(id) }; platform.exporter.cancel() }
    }
    private suspend fun settle(r: ExportState) {
        when (r) {
            is ExportState.Done -> {
                var spare: String? = null
                platform.media.edit { l -> l.finished(r.jobId, r.entry).also { spare = it.second }.first }
                say(Notice.SAVED)
                spare?.let { id ->
                    // L'écran ouvert sur l'original passe à la vidéo qui le remplace.
                    _stack.update { st -> st.filterNot { it == Screen.Develop(id) }.map { if (it == Screen.Player(id)) Screen.Player(r.entry.id) else it } }
                    if (!platform.media.delete(id)) say(Notice.DELETE_FAILED)
                }
            }
            is ExportState.Failed -> {
                // Prise supprimée pendant l'attente : la demande est partie avec elle.
                val expected = r.jobId.isEmpty() || platform.media.library.first().job(r.jobId) != null
                platform.media.edit { it.stopped(r.jobId) }
                if (expected) say(Notice.EXPORT_FAILED)
            }
            else -> Unit
        }
    }

    /** Efface les originaux dont la version développée est rangée. */
    fun deleteSpareOriginals() {
        scope.launch {
            var refused = false
            for (e in platform.media.library.first().spareOriginals) if (!(if (e.original != null) platform.media.deleteOriginal(e.id) else platform.media.delete(e.id))) refused = true
            say(if (refused) Notice.DELETE_FAILED else Notice.ORIGINALS_DELETED); readStorage()
        }
    }

    // --- Sauvegarde et transfert
    val backups = Backups(this, scope)

    private suspend fun refreshSeasons() {
        val s = stored.first()
        // Rien n'est demandé au réseau pendant une prise : le prochain démarrage s'en chargera.
        if (platform.seasons.supported && s.seasonFilms && !engine.value.recording.isBusy) platform.seasons.refresh(s.language ?: platform.systemLanguage)
    }
    fun showSeasons(on: Boolean) { edit { it.copy(seasonFilms = on) }; if (on) scope.launch { stored.first { it.seasonFilms }; refreshSeasons() } }

    // --- Mode essai : toutes les pellicules de l'administration sur ce téléphone, sans leurs dates
    val trial: StateFlow<Boolean> = platform.seasons.trial
    private var entering = false
    private fun enterTrial(code: String) {
        if (entering) return
        entering = true; toCamera()
        scope.launch {
            try {
                val s = stored.first()
                say(when (platform.seasons.enterTrial(code, s.language ?: platform.systemLanguage)) {
                    TrialResult.OK -> { edit { it.copy(seasonFilms = true) }; Notice.TRIAL_ON }
                    TrialResult.UNKNOWN -> Notice.UNLOCK_UNKNOWN
                    TrialResult.UNREACHABLE -> Notice.UNLOCK_OFFLINE
                })
            } finally { entering = false }
        }
    }
    fun leaveTrial() { scope.launch { platform.seasons.leaveTrial(stored.first().language ?: platform.systemLanguage) } }
    /** De retour après un passage par l'administration : en mode essai, la dernière modification se voit tout de suite. */
    fun returned() { if (trial.value) scope.launch { refreshSeasons() } }

    /** À chaque démarrage : la carte si une version est prête, sinon un mot pour dire que tout est à jour. */
    fun checkForUpdates() {
        platform.unlock.refresh()
        checkDay(); scope.launch { refreshSeasons() }
        scope.launch {
            if (!platform.updates.supported || !settings.filterNotNull().first().checkUpdates || engine.value.recording.isBusy) return@launch
            platform.updates.check()
            if (platform.updates.state.first { it != UpdateState.Checking } == UpdateState.UpToDate) say(Notice.UP_TO_DATE)
        }
        syncReferral()
    }

    // --- Parrainage
    private val _asking = MutableStateFlow(false)
    /** Une demande est en cours : le bouton attend. */
    val asking: StateFlow<Boolean> = _asking
    private val _refusal = MutableStateFlow<ReferralResult?>(null)
    /** Pourquoi la dernière demande n'a pas abouti. */
    val refusal: StateFlow<ReferralResult?> = _refusal

    /** Compteur et récompenses, en silence si le site ne répond pas. Sans parrainage, le site n'est pas joint. */
    fun syncReferral() {
        if (engine.value.recording.isBusy) return
        scope.launch {
            confirmGuest()
            when (platform.referral.sync()) {
                ReferralResult.FRIEND -> say(Notice.FRIEND)
                ReferralResult.REWARD -> say(Notice.TIER_REACHED)
                ReferralResult.MOVED -> say(Notice.SPONSOR_MOVED)
                else -> if (platform.referral.giftJustEnded()) say(Notice.BE_SPONSOR)
            }
        }
    }
    private suspend fun confirmGuest() { if (platform.referral.confirm() == ReferralResult.REWARD) say(Notice.GIFT) }

    /** Lit le presse-papiers, seulement sur ce geste. Le message entier convient. */
    fun pasteInvite() {
        click()
        val code = platform.pasteText()?.let(InviteCode::find)
        if (code == null) { _refusal.value = ReferralResult.NO_INVITE } else { showReferral(Screen.Invite(code)) }
    }
    fun openGuest() { click(); _refusal.value = null; open(Screen.Guest) }
    fun filmInvite() { click(); scan(true) }
    fun openRecover() { click(); _refusal.value = null; open(Screen.Recover) }
    private fun recovered() = _stack.update { st -> st.filterNot { it is Screen.SponsorMove || it == Screen.Recover || it == Screen.Referral } + Screen.Referral }
    /** Même téléphone, application réinstallée. */
    fun findSponsor() = request({ find() }) { recovered() }
    /** La clé de secours enregistrée en image. */
    fun pickRescue() {
        click(); _refusal.value = null
        scope.launch {
            val text = platform.pickRecipe(true) ?: return@launch
            if (SponsorKey.parse(text) != null) receive(text) else _refusal.value = ReferralResult.NO_KEY
        }
    }

    fun openReferral() { click(); _refusal.value = null; open(Screen.Referral); syncReferral() }
    private fun request(ask: suspend ReferralManager.() -> ReferralResult, done: suspend () -> Unit) {
        if (_asking.value) return
        _asking.value = true; _refusal.value = null; click()
        scope.launch {
            try {
                val r = platform.referral.ask()
                if (r == ReferralResult.OK || r == ReferralResult.REWARD || r == ReferralResult.FRIEND) done() else _refusal.value = r
            } finally { _asking.value = false }
        }
    }
    fun becomeSponsor() = request({ start() }) {}
    fun acceptInvite(code: String) = request({ join(code) }) { toCamera(); say(Notice.INVITED) }
    fun moveSponsor(key: String) = request({ restore(key) }) { recovered() }
    private fun showReferral(s: Screen) {
        if (engine.value.recording.isBusy) return say(Notice.LOCKED)
        _refusal.value = null; _panel.value = Panel.NONE
        _stack.update { st -> st.filterNot { it is Screen.Invite || it == Screen.Guest || it is Screen.SponsorMove || it == s } + s }
    }

    // --- Navigation
    private val _menu = MutableStateFlow<FilmMenu?>(null)
    val menu: StateFlow<FilmMenu?> = _menu
    fun showMenu(m: FilmMenu?) { click(); _menu.value = m }

    /** Recherche en cours : gardée au retour d'un sous-écran, vide à chaque ouverture des paramètres. */
    var settingsQuery = ""
    /** Place dans la liste, retrouvée au retour d'un écran de détail. */
    var settingsScroll = 0
    fun open(s: Screen) { if (s == Screen.Settings) { settingsQuery = ""; settingsScroll = 0 }; _menu.value = null; _panel.value = Panel.NONE; _stack.update { it + s } }
    /** Ouvre un écran reçu de l'extérieur, une seule fois dans la pile. */
    fun show(s: Screen) { _menu.value = null; _panel.value = Panel.NONE; _stack.update { st -> st.filterNot { it == s } + s } }
    fun back() {
        if (_menu.value != null) _menu.value = null
        else if (_panel.value != Panel.NONE) _panel.value = Panel.NONE else _stack.update { if (it.size > 1) it.dropLast(1) else it }
    }
    fun toCamera(panel: Panel = Panel.NONE) { _menu.value = null; _stack.value = listOf(Screen.Camera); _panel.value = panel }
    fun toggle(p: Panel) { click(); _menu.value = null; _panel.update { if (it == p) Panel.NONE else p } }

    // --- Retours
    fun tick() { if (settings.value?.haptics == true) platform.haptics.tick() }
    fun click() {
        if (settings.value?.haptics == true) platform.haptics.click()
        if (settings.value?.sounds == true) platform.sounds.click()
    }
    private val _storage = MutableStateFlow<StorageInfo?>(null)
    /** Mesuré à l'ouverture de l'écran, puis après chaque nettoyage. */
    val storage: StateFlow<StorageInfo?> = _storage
    fun readStorage() { scope.launch { _storage.value = platform.storage() } }
    fun clearCache() {
        scope.launch {
            platform.clearCache()
            val left = platform.storage(); _storage.value = left
            say(if (left.used > 0) Notice.CACHE_IN_USE else Notice.CACHE_CLEARED)
        }
    }

    fun say(n: Notice) { _notice.update { ((it?.first ?: 0) + 1) to n } }
    fun dismissNotice(token: Int) { _notice.update { if (it?.first == token) null else it } }

    // --- Réglages
    fun edit(t: (AppSettings) -> AppSettings) { scope.launch { platform.settings.update(t) } }
    fun adjust(t: (LookAdjustments) -> LookAdjustments) = edit { it.adjusted(t) }
    fun capture(t: (CaptureConfig) -> CaptureConfig) {
        if (engine.value.recording.isBusy) return say(Notice.LOCKED)
        edit { it.withCapture(t) }
    }
    fun setManual(t: (ManualControls) -> ManualControls) { _manual.update(t); camera.setManual(_manual.value) }
    fun resetAll() {
        edit { s -> AppSettings(recipes = s.recipes, bodies = s.bodies, overlays = s.overlays, luts = s.luts, favoriteProfiles = s.favoriteProfiles) }
        setManual { ManualControls() }
    }

    fun requirePremium(): Boolean {
        if (premium.value.premium) return true
        open(Screen.Premium); return false
    }

    // --- Pellicules
    /** L'écran cache le déclencheur : pas pendant une prise. */
    fun openFilms() { if (engine.value.recording.isBusy) say(Notice.LOCKED) else { click(); open(Screen.Films) } }
    fun selectFilm(p: FilmProfile): Boolean {
        if (!content.available(p.id)) { say(Notice.FILM_ENDED); return false }
        if (p.premium && !requirePremium()) return false
        if (modeLocked(p.id)) { say(Notice.LOCKED); return false }
        click()
        edit { it.withFilm(p.id) }
        return true
    }
    /** Passer de la vidéo à une pellicule photo rouvre la caméra : jamais pendant une prise. */
    private fun modeLocked(id: String) = engine.value.recording.isBusy && (content.profile(id).frame != null || settings.value?.let { content.profile(it.profileId).frame } != null)
    /** Charge la pellicule ou la recette si besoin, puis ouvre ses valeurs. */
    fun editLook(m: FilmMenu) {
        val s = settings.value ?: return
        val r = s.recipes.firstOrNull { it.id == m.recipeId }
        val ready = when {
            r != null -> s.recipeId == r.id || selectRecipe(r)
            else -> (s.recipe == null && s.profileId == m.filmId) || selectFilm(content.profile(m.filmId))
        }
        if (ready) { _menu.value = null; _panel.value = Panel.LOOK }
    }
    /** Rend à une pellicule ses valeurs d'origine, sans toucher à la recette éventuellement chargée. */
    fun resetFilm(id: String) = edit { s ->
        if (s.recipe == null && s.profileId == id) s.adjusted { LookAdjustments(dateStamp = it.dateStamp, lutId = it.lutId) } else s.copy(filmAdjustments = s.filmAdjustments - id)
    }
    fun stepFilm(direction: Int) {
        val usable = content.profiles.filter { !it.premium || premium.value.premium }
        val i = usable.indexOfFirst { it.id == settings.value?.profileId }
        selectFilm(usable[(i + direction + usable.size) % usable.size])
    }
    fun toggleFavorite(id: String) = edit { it.copy(favoriteProfiles = if (id in it.favoriteProfiles) it.favoriteProfiles - id else it.favoriteProfiles + id) }
    fun selectRecipe(r: Recipe): Boolean {
        if (content.knows(r.profileId) && !content.available(r.profileId)) { say(Notice.FILM_ENDED); return false }
        if (Entitlements.needsPremium(r, content) && !requirePremium()) return false
        val lens = r.lens?.let { content.lens(it.id) }
        if (lens != null && formatLocked(lens) || modeLocked(r.profileId)) { say(Notice.LOCKED); return false }
        click(); edit { it.withRecipe(r, lens) }
        return true
    }
    fun selectLens(p: LensProfile) {
        if (p.premium && !requirePremium()) return
        if (formatLocked(p)) return say(Notice.LOCKED)
        click(); edit { it.withLens(p) }
    }
    /** Un objectif qui change le format ne peut pas être monté ni démonté pendant une prise. */
    private fun formatLocked(p: LensProfile) = engine.value.recording.isBusy && (p.format != null || settings.value?.formatBeforeLens != null)
    fun toggleWatermark(on: Boolean) { if (on || requirePremium()) edit { it.copy(watermark = on) } }
    /** Ouvert à tous : une recette partagée fait connaître l'application. */
    fun saveRecipe(name: (Int) -> String) {
        val now = platform.nowMs()
        edit { s ->
            // On enregistre le rendu visible, pas des réglages Premium restés en mémoire.
            val on = Entitlements.enforce(s, content, premium.value.premium)
            // Deux appuis de suite n'écrasent rien : chaque recette a son numéro.
            val n = generateSequence(1) { it + 1 }.first { i -> s.recipes.none { it.name == name(i) } }
            s.copy(recipes = s.recipes + Recipe("r$now", name(n), on.profileId, on.adjustments, on.lens, now), recipeId = "r$now")
        }
        // La fiche s'ouvre aussitôt : c'est là qu'on nomme et qu'on partage. Jamais par-dessus une prise en cours.
        if (engine.value.recording.isBusy) say(Notice.RECIPE_SAVED) else open(Screen.RecipeCard("r$now"))
    }
    /** Remplace les valeurs de la recette chargée par celles du viseur. */
    fun updateRecipe() {
        click()
        edit { s ->
            val on = Entitlements.enforce(s, content, premium.value.premium)
            s.copy(recipes = s.recipes.map { if (it.id == s.recipeId) it.copy(adjustments = on.adjustments, lens = on.lens) else it })
        }
        say(Notice.RECIPE_SAVED)
    }
    fun revertRecipe() { settings.value?.recipe?.let(::selectRecipe) }
    fun renameRecipe(id: String, name: String) = edit { s -> s.copy(recipes = s.recipes.map { if (it.id == id) it.copy(name = name) else it }) }

    // --- Recettes reçues
    private val _received = MutableStateFlow<SharedRecipe?>(null)
    val received: StateFlow<SharedRecipe?> = _received

    /** Lien, image ou fichier venu de l'extérieur : rien n'est appliqué sans un geste. */
    fun receive(text: String) {
        if (text.startsWith(Backups.PREFIX)) return backups.open(text.removePrefix(Backups.PREFIX))
        val token = UnlockCode.parse(text)
        if (token != null && platform.unlock.supported) { if (engine.value.recording.isBusy) say(Notice.LOCKED) else redeem(token); return }
        TrialCode.parse(text)?.takeIf { platform.seasons.supported }?.let { return if (engine.value.recording.isBusy) say(Notice.LOCKED) else enterTrial(it) }
        if (platform.referral.supported) {
            // Bouton du site : l'écran seulement, rien n'est demandé au site sans un geste.
            if (text.trim().trimEnd('/', '?') == SponsorKey.SCREEN) return showReferral(Screen.Referral)
            InviteCode.parse(text)?.let { return showReferral(Screen.Invite(it)) }
            SponsorKey.parse(text)?.let { return showReferral(Screen.SponsorMove(it)) }
        }
        BodyCode.parse(text)?.let { b ->
            if (engine.value.recording.isBusy) return say(Notice.LOCKED)
            _body.value = b; _panel.value = Panel.NONE
            _stack.update { st -> st.filterNot { it is Screen.Body || it == Screen.BodyAdd } + Screen.Body(null) }
            return
        }
        OverlayCode.parse(text)?.let { t ->
            if (engine.value.recording.isBusy) return say(Notice.LOCKED)
            _overlay.value = t; _panel.value = Panel.NONE
            _stack.update { st -> st.filterNot { it is Screen.OverlayCard || it == Screen.OverlayAdd } + Screen.OverlayCard(null) }
            return
        }
        val r = RecipeCode.parse(text) ?: return say(Notice.RECIPE_UNREADABLE)
        if (engine.value.recording.isBusy) return say(Notice.LOCKED)
        if (content.knows(r.filmId) && !content.available(r.filmId)) return say(Notice.FILM_ENDED)
        if (content.profiles.none { it.id == r.filmId } || r.lens?.let { l -> content.lenses.none { it.id == l.id } } == true) return say(Notice.RECIPE_NEWER)
        _received.value = r
        _panel.value = Panel.NONE
        _stack.update { st -> st.filterNot { it == Screen.RecipeReceived || it == Screen.RecipeImport } + Screen.RecipeReceived }
    }
    private val _body = MutableStateFlow<CustomBody?>(null)
    val receivedBody: StateFlow<CustomBody?> = _body

    /** Installe le boîtier reçu et l'enfile. Un même boîtier filmé deux fois n'est rangé qu'une fois. */
    fun keepBody() {
        val b = _body.value ?: return; val s = settings.value ?: return
        val owned = s.customBodies.any { it.id == b.id }
        if (!owned && s.bodies.size >= BodyCode.MAX) return say(Notice.BODIES_FULL)
        edit { it.copy(bodies = if (owned) it.bodies else it.bodies + b.code, themeId = b.id) }
        toCamera()
    }
    fun deleteBody(b: CustomBody) {
        edit { it.copy(bodies = it.bodies.filterNot { c -> BodyCode.decode(c)?.id == b.id }, themeId = if (it.themeId == b.id) Entitlements.FREE_THEME else it.themeId) }
        toCamera(Panel.BODY)
    }

    // --- Modèles d'incrustation
    private val _overlay = MutableStateFlow<OverlayTemplate?>(null)
    val receivedOverlay: StateFlow<OverlayTemplate?> = _overlay

    /** Range le modèle reçu et le pose sur l'image. Un même habillage n'est rangé qu'une fois. */
    fun keepOverlay() { val t = _overlay.value ?: return; if (store(t)) toCamera() }
    private fun store(t: OverlayTemplate): Boolean {
        val s = settings.value ?: return false; val owned = s.templates.any { it.id == t.id }
        if (!owned && s.overlays.size >= OverlayCode.MAX) { say(Notice.OVERLAYS_FULL); return false }
        edit { it.copy(overlays = if (owned) it.overlays else it.overlays + t.code, overlay = t.overlay) }
        return true
    }
    /** `null` : l'affichage d'origine. L'ordre de la date reste celui de l'utilisateur. */
    fun useOverlay(t: OverlayTemplate?) = edit { it.copy(overlay = t?.overlay ?: AppSettings().overlay.copy(order = it.overlay.order)) }
    /** Enregistre l'incrustation du moment, puis ouvre sa fiche : c'est là qu'on la nomme et la partage. */
    fun saveOverlay(name: (Int) -> String) {
        val s = settings.value ?: return; val o = s.overlay; val now = platform.clock(platform.nowMs())
        val dated = if (o.year == null && o.month == null && o.day == null) o else o.copy(year = o.year ?: now.year, month = o.month ?: now.month, day = o.day ?: now.day)
        val mine = s.templates
        val t = OverlayCode.encode(dated, name(generateSequence(1) { it + 1 }.first { i -> mine.none { it.name == name(i) } }))
        if (store(t)) open(Screen.OverlayCard(t.id))
    }
    fun renameOverlay(id: String, name: String) = edit { s -> s.copy(overlays = s.overlays.map { c -> OverlayCode.decode(c)?.takeIf { it.id == id }?.let { OverlayCode.encode(it.overlay, name).code } ?: c }) }
    /** L'image garde l'incrustation en cours : seul le modèle s'en va. */
    fun deleteOverlay(id: String) { edit { s -> s.copy(overlays = s.overlays.filterNot { OverlayCode.decode(it)?.id == id }) }; back() }

    fun bodyName(s: AppSettings) = s.customBodies.firstOrNull { it.id == s.themeId }?.name ?: content.theme(s.themeId).name

    private var versionTaps = 0
    private val _developer = MutableStateFlow(false)
    /** L'interrupteur Premium de développement ne se montre qu'après sept touches sur la version. */
    val developer: StateFlow<Boolean> = _developer
    fun tapVersion() { if (platform.purchases.canToggle && ++versionTaps == 7) { _developer.value = true; click() } }

    private var redeeming = false
    private fun redeem(token: String) {
        if (redeeming) return
        redeeming = true
        toCamera()
        scope.launch {
            try {
                say(when (platform.unlock.redeem(token)) {
                    // La signature reste : c'est à la personne de la couper dans les réglages.
                    UnlockResult.OK -> Notice.UNLOCKED
                    UnlockResult.USED -> Notice.UNLOCK_USED
                    UnlockResult.UNKNOWN -> Notice.UNLOCK_UNKNOWN
                    UnlockResult.UNREACHABLE -> Notice.UNLOCK_OFFLINE
                })
            } finally { redeeming = false }
        }
    }

    private val _scanning = MutableStateFlow(false)
    /** Le viseur cherche un QR Code : retrait de la signature ou recette. */
    val scanning: StateFlow<Boolean> = _scanning
    fun scan(on: Boolean) {
        if (on && engine.value.recording.isBusy) return say(Notice.LOCKED)
        if (on) toCamera()
        foreign = null; _scanning.value = on; camera.setScanning(on)
    }
    private var foreign: String? = null
    /** Cherché exprès, un code qui n'est pas d'IROLUMA se signale une fois : sans cela, on croirait la lecture en panne. */
    private fun stranger(text: String) { if (_scanning.value && text != foreign) { foreign = text; say(Notice.RECIPE_UNREADABLE) } }
    /** Les codes étrangers à IROLUMA sont ignorés : la recherche continue. */
    private fun onCode(text: String) {
        val f = when {
            UnlockCode.parse(text) != null -> if (platform.unlock.supported) Found(text, FoundKind.UNLOCK, "") else return
            platform.referral.supported && InviteCode.parse(text) != null -> Found(text, FoundKind.INVITE, "")
            platform.seasons.supported && TrialCode.parse(text) != null -> Found(text, FoundKind.TRIAL, "")
            platform.referral.supported && SponsorKey.parse(text) != null -> Found(text, FoundKind.SPONSOR, "")
            else -> BodyCode.parse(text)?.let { Found(text, FoundKind.BODY, it.name) } ?: OverlayCode.parse(text)?.let { Found(text, FoundKind.OVERLAY, it.name) } ?: RecipeCode.parse(text)?.let { Found(text, FoundKind.RECIPE, it.name, locked(it)) } ?: return stranger(text)
        }
        // Le code est encore devant l'objectif : ne pas le proposer à nouveau en refermant l'écran.
        // Sorti du champ puis visé de nouveau, un code écarté redevient intéressant.
        val now = platform.nowMs(); if (text != dismissed || now - dismissedSeen > GONE_MS) dismissed = null; dismissedSeen = now
        if (_scanning.value) { scan(false); dismissed = text; click(); receive(text); return }
        // Vu en passant dans le viseur : on propose, sans rien ouvrir ni utiliser le code.
        if (screen.value != Screen.Camera || engine.value.recording.isBusy || text == dismissed) return
        if (_found.value?.text != text && settings.value?.haptics == true) platform.haptics.click()
        _found.value = f
        fading?.cancel(); fading = scope.launch { delay(FOUND_MS); _found.value = null }
    }
    /** Une recette qui emploie des éléments Premium ne s'installe pas sans eux. */
    fun locked(r: SharedRecipe) = !premium.value.premium && (r.lut != null || Entitlements.needsPremium(Recipe("", r.name, r.filmId, r.adjustments, r.lens), content))
    private val _found = MutableStateFlow<Found?>(null)
    /** QR Code IROLUMA présent dans le viseur, à ouvrir d'un geste. */
    val found: StateFlow<Found?> = _found
    private var fading: Job? = null
    private var dismissed: String? = null
    private var dismissedSeen = 0L
    fun openFound() { val f = _found.value ?: return; dismissFound(); dismissed = null; click(); receive(f.text) }
    fun dismissFound() { dismissed = _found.value?.text; dismissedSeen = platform.nowMs(); fading?.cancel(); _found.value = null }
    fun importRecipe(image: Boolean) { scope.launch { platform.pickRecipe(image)?.let(::receive) } }

    /** Range la recette reçue, puis la charge si les droits le permettent. */
    fun keepReceived() {
        val r = _received.value ?: return
        val recipe = Recipe("r${platform.nowMs()}", r.name, r.filmId, r.adjustments, r.lens)
        if (locked(r) && !requirePremium()) return
        scope.launch {
            var kept = recipe
            r.lut?.let { l ->
                val id = "lut${platform.nowMs()}"
                platform.saveLut(id, l.cube)
                platform.settings.update { it.copy(luts = it.luts + LutRef(id, l.name)) }
                kept = recipe.copy(adjustments = recipe.adjustments.copy(lutId = id))
            }
            platform.settings.update { s ->
                s.recipes.firstOrNull { it.copy(id = kept.id, createdAt = kept.createdAt) == kept }?.let { kept = it; s } ?: s.copy(recipes = s.recipes + kept)
            }
            _received.value = null
            toCamera(); selectRecipe(kept)
        }
    }
    suspend fun recipeFile(r: Recipe): String {
        val lut = r.adjustments.lutId?.let { id -> platform.readLut(id)?.let { LutText(settings.value?.luts?.firstOrNull { it.id == id }?.name ?: "LUT", it) } }
        return RecipeFile.write(r, lut)
    }
    fun deleteRecipe(id: String) = edit { s -> s.copy(recipes = s.recipes.filter { it.id != id }, recipeId = s.recipeId.takeIf { it != id }) }

    fun importLut() {
        if (!requirePremium()) return
        scope.launch {
            val (name, text) = platform.pickLut() ?: return@launch
            try {
                withContext(Dispatchers.Default) { CubeLut.parse(text) }
                val id = "lut${platform.nowMs()}"
                platform.saveLut(id, text)
                platform.settings.update { it.copy(luts = it.luts + LutRef(id, name), adjustments = it.adjustments.copy(lutId = id)) }
            } catch (e: IllegalArgumentException) { say(Notice.LUT_ERROR) }
        }
    }

    /** Rendu complet d'une combinaison pellicule, réglages et objectif. */
    suspend fun resolve(profileId: String, a: LookAdjustments, lens: LensChoice, watermark: Boolean, overlay: Overlay = Overlay(), shotAt: Long? = null) =
        LookResolver.resolve(content.profile(profileId), a, a.lutId?.let { lut(it) }, content.optics(lens), watermark, overlay, shotAt)

    suspend fun lut(id: String): CubeLut? {
        lutCache?.let { if (it.first == id) return it.second }
        val text = platform.readLut(id) ?: return null
        return withContext(Dispatchers.Default) { runCatching { CubeLut.parse(text) }.getOrNull() }?.also { lutCache = id to it }
    }

    // --- Capture
    fun shutter() {
        // Une touche de volume peut déclencher pendant la recherche : la touche d'arrêt ne doit jamais rester masquée.
        if (_scanning.value) return scan(false)
        if (camera.slit.value != null) { haptic(); return camera.hurrySlit() }
        val s = settings.value ?: return
        val e = engine.value
        when (val r = e.recording) {
            is RecordingState.Active -> if (r.paused) { haptic(); camera.resumeRecording() } else pause()
            RecordingState.Idle -> {
                if (e.status != EngineStatus.RUNNING) return
                if (platform.freeSpaceBytes() < MIN_FREE_BYTES) return say(Notice.NO_SPACE)
                if (framed(s).capture.mode == CaptureMode.PHOTO) {
                    // Le viseur passe encore d'un mode à l'autre.
                    if (e.active.mode != CaptureMode.PHOTO) return
                    shutterFeedback(); _panel.value = Panel.NONE
                    val film = content.profile(s.profileId); val print = film.print(s.capture.format); val frame = print?.frame
                    val written = s.overlay.on(film).copy(indicators = Indicators.OFF).let { if (frame == PrintFrame.MEMORY) it.copy(date = false, time = false, counter = false) else it }
                    val finish = if (print?.late != true) null else LookResolver.resolve(content.profile(Content.ORIGINAL), LookAdjustments(), watermark = s.watermark, overlay = written)
                    return camera.takePhoto(PhotoRequest(developed = frame != null || s.photoSaveMode != SaveMode.ORIGINAL, original = s.photoSaveMode != SaveMode.EFFECTS && frame != PrintFrame.SLIT, note = photoNote(s, e), print = print, finish = finish))
                }
                val mic = platform.permissions.value.microphone
                if (s.audio && mic == Permission.UNKNOWN) { platform.requestMicrophone(); return }
                if (s.audio && mic != Permission.GRANTED) say(Notice.MIC_DENIED)
                shutterFeedback()
                _panel.value = Panel.NONE
                camera.startRecording(RecordingRequest(audio = s.audio && mic == Permission.GRANTED, applyEffects = s.saveMode == SaveMode.EFFECTS))
            }
            else -> Unit
        }
    }
    private fun photoNote(s: AppSettings, e: EngineState): PhotoNote {
        val film = content.profile(s.profileId)
        val name = s.recipe?.takeIf { !s.recipeModified }?.name ?: film.name
        return PhotoNote.of(Recipe("", name, s.profileId, s.adjustments, s.lens), film, content.lens(s.lens.id), s.luts.firstOrNull { it.id == s.adjustments.lutId }?.name, s.overlay.on(film).date, e, _manual.value,
            // Pendant que l'objectif cherche, sa distance ne veut rien dire.
            camera.reading.value.takeIf { it.focus != FocusState.SEARCHING }?.distance)
    }
    private fun haptic() { if (settings.value?.haptics == true) platform.haptics.shutter() }
    private fun pause() { haptic(); camera.pauseRecording() }

    private var held = false
    /** Le doigt se pose : la prise démarre ou reprend tout de suite. */
    fun press() {
        val r = engine.value.recording
        held = camera.slit.value != null || r == RecordingState.Idle || (r as? RecordingState.Active)?.paused == true
        if (held) shutter()
    }
    /** Le doigt se lève. Un appui long filme tant qu'il dure ; un appui bref lance la prise mains libres, le suivant la suspend. */
    fun release(heldMs: Long) {
        val r = engine.value.recording
        if (r != RecordingState.Starting && (r as? RecordingState.Active)?.paused != false) return
        if (!held || heldMs >= HOLD_MS) pause()
    }
    /** Clôt la vidéo, en cours ou suspendue. */
    fun finish() { if (engine.value.recording is RecordingState.Active) { shutterFeedback(); camera.stopRecording() } }

    fun captureConfig(s: AppSettings) = framed(s).capture.copy(rawVideo = s.saveMode != SaveMode.EFFECTS)

    /** Formats que la pellicule en place permet. */
    fun shapes(s: AppSettings) = content.profile(s.profileId).shapes ?: AspectFormat.SHAPES
    /** Place du format en vigueur dans [shapes]. */
    fun shapeIndex(s: AppSettings) = framed(s).capture.format.let { f -> shapes(s).let { l -> l.indexOf(f).takeIf { it >= 0 } ?: l.indexOf(f.oriented(false)) } }
    /** Le format d'une carte a un sens ; les autres suivent le téléphone et se lisent dans le sens large. */
    fun shapeLabels(s: AppSettings) = shapes(s).map { if (content.profile(s.profileId).cards.isNotEmpty()) it.label else it.oriented(true).label }

    /**
     * Réglages en vigueur. Une pellicule à tirage impose la photo et son format, sans toucher aux choix enregistrés :
     * ils reviennent avec la pellicule suivante. Quand elle réunit plusieurs poses, date et signature vont sur la photo finie, pas sur chacune.
     * En photo, les témoins de vidéo s'effacent aussi.
     */
    fun framed(s: AppSettings): AppSettings {
        val f = content.profile(s.profileId).print(s.capture.format) ?: return if (s.capture.mode == CaptureMode.PHOTO) s.copy(overlay = s.overlay.still) else s
        val c = s.capture.copy(mode = CaptureMode.PHOTO, format = f.card?.shape ?: f.frame.shape(s.capture.format), fixed = f.card != null)
        return if (f.late) s.copy(capture = c, watermark = false, overlay = Overlay(tape = false)) else s.copy(capture = c, overlay = s.overlay.still)
    }

    /** L'échelle de distance remplace, en photo, la réserve de film ; sans témoins, elle disparaît aussi. */
    /** L'échelle laisse sa place à la feuille d'une pellicule à plusieurs poses, posée au même endroit. */
    fun showsDistance(s: AppSettings) = s.overlay.indicators != Indicators.OFF && framed(s).capture.let { it.mode == CaptureMode.PHOTO && content.profile(s.profileId).print(it.format)?.gathered != true }

    fun setMode(mode: CaptureMode) {
        if (settings.value?.let { content.profile(it.profileId).frame } != null) return say(Notice.PHOTO_ONLY)
        click(); capture { it.copy(mode = mode) }
    }

    /** Photo : désactivé, automatique, forcé. Vidéo : lampe allumée ou éteinte, aussi pendant une prise. */
    fun nextLight() {
        val e = engine.value; if (!e.capabilities.flash) return say(Notice.UNSUPPORTED)
        // Un flash ne part pas quand la pose est réglée à la main.
        if (e.active.mode == CaptureMode.PHOTO && manual.value.manualExposure) return say(Notice.FLASH_MANUAL)
        click()
        if (e.active.mode == CaptureMode.VIDEO) { _lamp.update { !it }; return say(if (_lamp.value) Notice.LAMP_ON else Notice.LAMP_OFF) }
        val next = when (settings.value?.flash ?: return) { FlashMode.OFF -> FlashMode.AUTO; FlashMode.AUTO -> FlashMode.ON; FlashMode.ON -> FlashMode.OFF }
        edit { it.copy(flash = next) }
        say(when (next) { FlashMode.OFF -> Notice.FLASH_OFF; FlashMode.AUTO -> Notice.FLASH_AUTO; FlashMode.ON -> Notice.FLASH_ON })
    }

    /** Un bruit choisi se fait entendre tout de suite, même celui d'une pellicule qu'on n'a pas encore utilisée. */
    fun setSound(film: FilmProfile, sound: ShutterSound) {
        edit { it.withSound(film, sound) }
        if (sound != ShutterSound.NONE) { platform.sounds.load(); platform.sounds.shutter(sound) }
    }

    private fun shutterFeedback() {
        if (settings.value?.haptics == true) platform.haptics.shutter()
        val s = settings.value ?: return
        // En vidéo, le bruit est réservé à l'arrêt, sauf si le micro est coupé : au démarrage il s'entendrait dans la prise.
        val quietTake = !s.audio || platform.permissions.value.microphone != Permission.GRANTED
        val sound = s.soundOf(content.profile(s.profileId))
        if (s.shutterSound && sound != ShutterSound.NONE && (engine.value.recording is RecordingState.Active || engine.value.active.mode == CaptureMode.PHOTO || quietTake)) platform.sounds.shutter(sound)
    }
    /** Aussi pendant une pause : la vidéo continue avec l'autre caméra, dans le même fichier. */
    fun switchCamera() {
        val r = engine.value.recording
        if (r.isBusy && (r as? RecordingState.Active)?.paused != true) return say(Notice.LOCKED)
        click(); setManual { ManualControls() }
        edit { s -> s.withCapture { it.copy(facing = if (it.facing == LensFacing.BACK) LensFacing.FRONT else LensFacing.BACK, lensId = null) } }
    }

    private var rawPhoto: CapturedMedia? = null
    private suspend fun onEvent(e: EngineEvent) {
        when (e) {
            is EngineEvent.CodeRead -> onCode(e.text)
            is EngineEvent.Saved -> {
                val s = settings.value ?: return
                val m = e.media
                // L'original d'une photo rejoint la galerie du téléphone ; la planche ne montre que la photo développée, qui suit et s'en souvient.
                if (m.photo && !e.applyEffects && s.photoSaveMode == SaveMode.BOTH) { rawPhoto = m; return }
                // Une photo qui réunit plusieurs poses n'a pas d'« original » unique.
                val raw = rawPhoto?.takeIf { m.photo && content.profile(s.profileId).print(s.capture.format)?.gathered != true }; rawPhoto = null
                val both = s.saveMode == SaveMode.BOTH && !e.applyEffects && !m.photo
                val now = platform.nowMs()
                val entry = MediaEntry("m$now", m.uri, now, m.durationMs, m.sizeBytes, m.width, m.height,
                    if (e.applyEffects) MediaKind.DEVELOPED else MediaKind.ORIGINAL, s.profileId, s.adjustments, s.lens, photo = m.photo, original = raw?.uri, originalBytes = raw?.sizeBytes ?: 0)
                    .marked(e.applyEffects && s.watermark, if (e.applyEffects) s.overlay.on(content.profile(s.profileId)) else Overlay())
                // La prise et sa demande de développement s'écrivent d'un bloc.
                val job = if (both) newJob(entry, s, s.profileId, s.adjustments, s.lens) else null
                platform.media.edit { l -> l.copy(entries = l.entries.filter { it.uri != entry.uri } + entry, jobs = l.jobs + listOfNotNull(job)) }
                val guest = platform.referral.state.value.guest
                if (guest) platform.referral.take()
                // La cinquième prise peut déjà avoir annoncé la période offerte : ne pas l'effacer.
                if (!guest) say(Notice.SAVED) else if (platform.referral.state.value.guest) say(Notice.GUEST_TAKE)
                job?.let { launchJob(it) }
            }
            is EngineEvent.Failed -> say(when (e.error) {
                RecordError.NO_SPACE -> Notice.NO_SPACE
                RecordError.INTERRUPTED -> Notice.INTERRUPTED
                RecordError.NO_DATA -> Notice.TOO_SHORT
                else -> Notice.FAILED
            })
            EngineEvent.AudioLost -> say(Notice.AUDIO_LOST)
            EngineEvent.ThermalWarning -> say(Notice.HEAT)
            EngineEvent.SwitchRefused -> {
                val f = engine.value.active.facing
                edit { s -> if (s.capture.facing == f) s else s.withCapture { it.copy(facing = f, lensId = null) } }
                say(Notice.SWITCH_REFUSED)
            }
            EngineEvent.WideRefused -> say(Notice.WIDE_REFUSED)
            is EngineEvent.FocusResult -> Unit
        }
    }

    // --- Galerie
    fun openGallery() { click(); open(Screen.Gallery); scope.launch { platform.media.prune() } }
    fun importVideo() {
        scope.launch {
            val v = platform.pickVideo() ?: return@launch
            if (v.durationMs <= 0 || v.width <= 0) return@launch say(Notice.IMPORT_ERROR)
            val entry = MediaEntry("i${platform.nowMs()}", v.uri, v.createdAt, v.durationMs, v.sizeBytes, v.width, v.height, MediaKind.IMPORTED)
            platform.media.add(entry)
            open(Screen.Develop(entry.id))
        }
    }

    // --- Publication
    private val _targets = MutableStateFlow<List<ShareTarget>>(emptyList())
    /** Réseaux proposés dans le panneau ouvert. Vide = panneau fermé. */
    val targets: StateFlow<List<ShareTarget>> = _targets
    /** Ouvre ou referme le panneau. Sans aucun réseau sur le téléphone, le partage habituel s'ouvre directement. */
    fun toggleShare(m: MediaEntry) {
        if (_targets.value.isNotEmpty()) return closeShare()
        // Relu à chaque ouverture : une application peut avoir été installée entre-temps.
        _targets.value = platform.shareTargets(m.photo)
        if (_targets.value.isEmpty()) platform.share(m.uri)
    }
    fun closeShare() { publishing?.cancel(); _targets.value = emptyList() }

    private val _preparing = MutableStateFlow<Float?>(null)
    /** Avancement de la copie signée, de 0 à 1. `null` = rien en cours. */
    val preparing: StateFlow<Float?> = _preparing
    private var publishing: Job? = null

    /** Envoie [m] vers un réseau. Une image déjà signée part telle quelle, sans perte ; sinon, une copie reçoit la signature si [sign]. */
    fun publish(m: MediaEntry, target: ShareTarget, sign: Boolean) {
        if (publishing?.isActive == true) return
        click()
        if (!sign || m.isSigned || !m.signable) return platform.publish(m.uri, target)
        publishing = scope.launch {
            _preparing.value = 0f
            try {
                // Un développement occupe déjà l'encodeur : chacun son tour.
                platform.exporter.state.first { it !is ExportState.Running }
                val look = LookResolver.resolve(content.profile(Content.ORIGINAL), LookAdjustments(), watermark = true)
                    .copy(markAt = m.room ?: Signature.room(Overlay(), m.width, m.height, m.photo))
                val copy = platform.signedCopy(m, look) { _preparing.value = it }
                if (copy != null) platform.publish(copy, target) else say(Notice.PUBLISH_FAILED)
            } finally { _preparing.value = null }
        }
    }
    fun cancelPublish() { publishing?.cancel() }

    fun toggleMediaFavorite(id: String) { scope.launch { platform.media.update(id) { it.copy(favorite = !it.favorite) } } }
    fun deleteMedia(id: String) {
        scope.launch { if (platform.media.delete(id)) _stack.update { st -> st.filterNot { it is Screen.Player && it.id == id } } else say(Notice.DELETE_FAILED) }
    }

    companion object { const val HOLD_MS = 400L; const val FOUND_MS = 6000L; const val GONE_MS = 5000L; const val MIN_FREE_BYTES = 250L * 1024 * 1024 }
}
