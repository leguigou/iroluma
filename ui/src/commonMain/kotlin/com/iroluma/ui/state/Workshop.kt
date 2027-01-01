package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Ce que l'on installe : boîtiers et modèles d'incrustation. */
class Workshop internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    private val _body = MutableStateFlow<CustomBody?>(null)
    val receivedBody: StateFlow<CustomBody?> = _body
    /** Montre un boîtier reçu, sans l'installer. */
    internal fun offer(b: CustomBody) {
        _body.value = b; app.closePanel()
        app.restack { st -> st.filterNot { it is Screen.Body || it == Screen.BodyAdd } + Screen.Body(null) }
    }

    /** Installe le boîtier reçu et l'enfile. Un même boîtier filmé deux fois n'est rangé qu'une fois. */
    fun keepBody() {
        val b = _body.value ?: return; val s = app.settings.value ?: return
        val owned = s.customBodies.any { it.id == b.id }
        if (!owned && s.bodies.size >= BodyCode.MAX) return app.say(Notice.BODIES_FULL)
        app.edit { it.copy(bodies = if (owned) it.bodies else it.bodies + b.code, themeId = b.id) }
        app.toCamera()
    }
    fun deleteBody(b: CustomBody) {
        app.edit { it.copy(bodies = it.bodies.filterNot { c -> BodyCode.decode(c)?.id == b.id }, themeId = if (it.themeId == b.id) Entitlements.FREE_THEME else it.themeId) }
        app.toCamera(Panel.BODY)
    }

    // --- Modèles d'incrustation
    private val _overlay = MutableStateFlow<OverlayTemplate?>(null)
    val receivedOverlay: StateFlow<OverlayTemplate?> = _overlay
    /** Montre un modèle reçu, sans l'installer. */
    internal fun offer(t: OverlayTemplate) {
        _overlay.value = t; app.closePanel()
        app.restack { st -> st.filterNot { it is Screen.OverlayCard || it == Screen.OverlayAdd } + Screen.OverlayCard(null) }
    }

    /** Range le modèle reçu et le pose sur l'image. Un même habillage n'est rangé qu'une fois. */
    fun keepOverlay() { val t = _overlay.value ?: return; if (store(t)) app.toCamera() }
    private fun store(t: OverlayTemplate): Boolean {
        val s = app.settings.value ?: return false; val owned = s.templates.any { it.id == t.id }
        if (!owned && s.overlays.size >= OverlayCode.MAX) { app.say(Notice.OVERLAYS_FULL); return false }
        app.edit { it.copy(overlays = if (owned) it.overlays else it.overlays + t.code, overlay = t.overlay) }
        return true
    }
    /** `null` : l'affichage d'origine. L'ordre de la date reste celui de l'utilisateur. */
    fun useOverlay(t: OverlayTemplate?) = app.edit { it.copy(overlay = t?.overlay ?: AppSettings().overlay.copy(order = it.overlay.order)) }
    /** Enregistre l'incrustation du moment, puis ouvre sa fiche : c'est là qu'on la nomme et la partage. */
    fun saveOverlay(name: (Int) -> String) {
        val s = app.settings.value ?: return; val o = s.overlay; val now = app.platform.clock(app.platform.nowMs())
        val dated = if (o.year == null && o.month == null && o.day == null) o else o.copy(year = o.year ?: now.year, month = o.month ?: now.month, day = o.day ?: now.day)
        val mine = s.templates
        val t = OverlayCode.encode(dated, name(generateSequence(1) { it + 1 }.first { i -> mine.none { it.name == name(i) } }))
        if (store(t)) app.open(Screen.OverlayCard(t.id))
    }
    fun renameOverlay(id: String, name: String) = app.edit { s -> s.copy(overlays = s.overlays.map { c -> OverlayCode.decode(c)?.takeIf { it.id == id }?.let { OverlayCode.encode(it.overlay, name).code } ?: c }) }
    /** L'image garde l'incrustation en cours : seul le modèle s'en va. */
    fun deleteOverlay(id: String) { app.edit { s -> s.copy(overlays = s.overlays.filterNot { OverlayCode.decode(it)?.id == id }) }; app.back() }

    fun bodyName(s: AppSettings) = s.customBodies.firstOrNull { it.id == s.themeId }?.name ?: app.content.theme(s.themeId).name
}
