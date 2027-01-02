package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Noyau de l'application : état partagé, navigation, retours au toucher, réglages. Sans dépendance à une plateforme.
 * Flux unidirectionnel : les écrans lisent des StateFlow et appellent des méthodes.
 *
 * Chaque fonction a sa classe ([films], [shooting], [recipes]…) : on ajoute là, jamais ici. Une fonction nouvelle = une classe nouvelle,
 * construite avec `(this, scope)`, et un `start()` si elle doit suivre quelque chose dès l'ouverture.
 */
class AppModel(val platform: AppPlatform, shipped: Content, private val scope: CoroutineScope) {
    val camera = platform.camera
    val engine: StateFlow<EngineState> = camera.state
    internal val stored = platform.settings.settings

    /** Construite d'abord : les pellicules disponibles décident des réglages en vigueur. */
    val seasons = SeasonFilms(this, scope, shipped)
    /** Pellicules, boîtiers et objectifs du jour. */
    val contents: StateFlow<Content> get() = seasons.contents
    val content: Content get() = contents.value

    /** Droits en vigueur : un achat, ou un QR Code jusqu'à sa date de fin. Un code qui expire pendant une prise vaut jusqu'à la fin de cette prise. */
    val premium: StateFlow<PurchaseState> = platform.run {
        fun rights(p: PurchaseState, until: Long?) = if (until == null || p.premium) p else p.copy(premium = true, until = until)
        val now = rights(purchases.state.value, unlock.until.value)
        combine(purchases.state, unlock.until, engine.map { it.recording.isBusy }.distinctUntilChanged()) { p, u, busy -> Triple(p, u, busy) }
            .scan(now) { last, (p, u, busy) -> rights(p, u ?: last.until.takeIf { busy }) }
            .stateIn(scope, SharingStarted.Eagerly, now)
    }

    /** Préférences enregistrées, ramenées aux droits et aux pellicules du jour. */
    val settings: StateFlow<AppSettings?> = combine(stored, premium, contents) { s, p, c -> Entitlements.enforce(s, c, p.premium) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    val library: StateFlow<List<MediaEntry>> = platform.media.library
        .map { l -> l.entries.sortedByDescending { it.createdAt } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Camera))
    val screen: StateFlow<Screen> = _stack.map { it.last() }.stateIn(scope, SharingStarted.Eagerly, Screen.Camera)
    private val _panel = MutableStateFlow(Panel.NONE)
    val panel: StateFlow<Panel> = _panel
    private val _notice = MutableStateFlow<Pair<Int, Notice>?>(null)
    val notice: StateFlow<Pair<Int, Notice>?> = _notice
    val diagnostics = MutableStateFlow(false)

    // --- Fonctions
    val films = Films(this, scope)
    val shooting = Shooting(this, scope)
    val recipes = RecipeBook(this, scope)
    val workshop = Workshop(this, scope)
    val developments = Developments(this, scope)
    val gallery = Gallery(this, scope)
    val sharing = Sharing(this, scope)
    val reveal = Reveal(this)
    val codes = Codes(this, scope)
    val referrals = Referrals(this, scope)
    val backups = Backups(this, scope)
    val betaTests = BetaTests(this, scope)
    val news = News(this, scope)

    /** À chaque démarrage : la carte si une version est prête, sinon un mot pour dire que tout est à jour. */
    fun checkForUpdates() {
        platform.unlock.refresh()
        seasons.checkDay(); scope.launch { seasons.refreshSeasons() }
        scope.launch {
            if (!platform.updates.supported || !settings.filterNotNull().first().checkUpdates || engine.value.recording.isBusy) return@launch
            platform.updates.check()
            if (platform.updates.state.first { it != UpdateState.Checking } == UpdateState.UpToDate) say(Notice.UP_TO_DATE)
        }
        referrals.syncReferral(); betaTests.sync()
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
    internal fun openPanel(p: Panel) { _menu.value = null; _panel.value = p }
    internal fun closePanel() { _panel.value = Panel.NONE }
    /** Remanie la pile quand un écran en remplace d'autres. */
    internal fun restack(t: (List<Screen>) -> List<Screen>) = _stack.update(t)
    fun toggle(p: Panel) { click(); _menu.value = null; _panel.update { if (it == p) Panel.NONE else p } }

    // --- Retours
    fun tick() { if (settings.value?.haptics == true) platform.haptics.tick() }
    fun click() {
        if (settings.value?.haptics == true) platform.haptics.click()
        if (settings.value?.sounds == true) platform.sounds.click()
    }

    fun say(n: Notice) { _notice.update { ((it?.first ?: 0) + 1) to n } }
    fun dismissNotice(token: Int) { _notice.update { if (it?.first == token) null else it } }

    // --- Réglages
    fun edit(t: (AppSettings) -> AppSettings) { scope.launch { platform.settings.update { t(content.settled(it)) } } }
    fun adjust(t: (LookAdjustments) -> LookAdjustments) = edit { it.adjusted(t) }
    fun capture(t: (CaptureConfig) -> CaptureConfig) {
        if (engine.value.recording.isBusy) return say(Notice.LOCKED)
        edit { it.withCapture(t) }
    }
    fun resetAll() {
        edit { s -> AppSettings(recipes = s.recipes, bodies = s.bodies, overlays = s.overlays, luts = s.luts, favoriteProfiles = s.favoriteProfiles, known = s.known) }
        shooting.setManual { ManualControls() }
    }

    fun requirePremium(): Boolean {
        if (premium.value.premium) return true
        open(Screen.Premium); return false
    }
    fun toggleWatermark(on: Boolean) { if (on || requirePremium()) edit { it.copy(watermark = on) } }

    private var versionTaps = 0
    private val _developer = MutableStateFlow(false)
    /** L'interrupteur Premium de développement ne se montre qu'après sept touches sur la version. */
    val developer: StateFlow<Boolean> = _developer
    fun tapVersion() { if (platform.purchases.canToggle && ++versionTaps == 7) { _developer.value = true; click() } }

    // En dernier : tout ce qui précède est construit quand les premières valeurs arrivent.
    init {
        films.start(); shooting.start(); developments.start(); seasons.start(); referrals.start(); betaTests.start(); news.start()
        scope.launch { settings.filterNotNull().map { it.sounds || it.shutterSound }.distinctUntilChanged().collect { if (it) platform.sounds.load() } }
        scope.launch { combine(screen, engine) { s, e -> (s == Screen.Camera) to e.recording.isBusy }.distinctUntilChanged().collect { (v, r) -> platform.holdDisplay(v, r) } }
    }
}
