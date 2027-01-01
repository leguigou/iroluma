package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class FoundKind { BODY, OVERLAY, RECIPE, UNLOCK, INVITE, SPONSOR, TRIAL, BETA }
data class Found(val text: String, val kind: FoundKind, val name: String, val premium: Boolean = false)

/** Tout ce qui arrive de l'extérieur : QR Code vu dans le viseur, lien, image, fichier. [receive] aiguille vers la bonne fonction ; rien n'est appliqué sans un geste. */
class Codes internal constructor(private val app: AppModel, private val scope: CoroutineScope) {

    /** Lien, image ou fichier venu de l'extérieur : rien n'est appliqué sans un geste. */
    fun receive(text: String) {
        if (text.startsWith(Backups.PREFIX)) return app.backups.open(text.removePrefix(Backups.PREFIX))
        val token = UnlockCode.parse(text)
        if (token != null && app.platform.unlock.supported) { if (app.engine.value.recording.isBusy) app.say(Notice.LOCKED) else redeem(token); return }
        TrialCode.parse(text)?.takeIf { app.platform.seasons.supported }?.let { return if (app.engine.value.recording.isBusy) app.say(Notice.LOCKED) else app.seasons.enterTrial(it) }
        BetaCode.parse(text)?.takeIf { app.platform.beta.supported }?.let { return app.betaTests.offer(it) }
        if (app.platform.referral.supported) {
            // Bouton du site : l'écran seulement, rien n'est demandé au site sans un geste.
            if (text.trim().trimEnd('/', '?') == SponsorKey.SCREEN) return app.referrals.showReferral(Screen.Referral)
            InviteCode.parse(text)?.let { return app.referrals.showReferral(Screen.Invite(it)) }
            SponsorKey.parse(text)?.let { return app.referrals.showReferral(Screen.SponsorMove(it)) }
        }
        BodyCode.parse(text)?.let { b ->
            if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
            return app.workshop.offer(b)
        }
        OverlayCode.parse(text)?.let { t ->
            if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
            return app.workshop.offer(t)
        }
        val r = RecipeCode.parse(text) ?: return app.say(Notice.RECIPE_UNREADABLE)
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        if (app.content.knows(r.filmId) && !app.content.available(r.filmId)) return app.say(Notice.FILM_ENDED)
        if (app.content.profiles.none { it.id == r.filmId } || r.lens?.let { l -> app.content.lenses.none { it.id == l.id } } == true) return app.say(Notice.RECIPE_NEWER)
        // Un cadre qui ne se propose plus, ou plus récent que cette version, n'empêche pas de reprendre le rendu.
        app.recipes.offer(r.copy(frameId = r.frameId?.takeIf(app.content::available)))
    }

    private var redeeming = false
    private fun redeem(token: String) {
        if (redeeming) return
        redeeming = true
        app.toCamera()
        scope.launch {
            try {
                app.say(when (app.platform.unlock.redeem(token)) {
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
        if (on && app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        if (on) app.toCamera()
        foreign = null; _scanning.value = on; app.camera.setScanning(on)
    }
    private var foreign: String? = null
    /** Cherché exprès, un code qui n'est pas d'IROLUMA se signale une fois : sans cela, on croirait la lecture en panne. */
    private fun stranger(text: String) { if (_scanning.value && text != foreign) { foreign = text; app.say(Notice.RECIPE_UNREADABLE) } }
    /** Les codes étrangers à IROLUMA sont ignorés : la recherche continue. */
    internal fun onCode(text: String) {
        val f = when {
            UnlockCode.parse(text) != null -> if (app.platform.unlock.supported) Found(text, FoundKind.UNLOCK, "") else return
            app.platform.referral.supported && InviteCode.parse(text) != null -> Found(text, FoundKind.INVITE, "")
            app.platform.seasons.supported && TrialCode.parse(text) != null -> Found(text, FoundKind.TRIAL, "")
            app.platform.beta.supported && BetaCode.parse(text) != null -> Found(text, FoundKind.BETA, "")
            app.platform.referral.supported && SponsorKey.parse(text) != null -> Found(text, FoundKind.SPONSOR, "")
            else -> BodyCode.parse(text)?.let { Found(text, FoundKind.BODY, it.name) } ?: OverlayCode.parse(text)?.let { Found(text, FoundKind.OVERLAY, it.name) } ?: RecipeCode.parse(text)?.let { Found(text, FoundKind.RECIPE, it.name, app.recipes.locked(it)) } ?: return stranger(text)
        }
        // Le code est encore devant l'objectif : ne pas le proposer à nouveau en refermant l'écran.
        // Sorti du champ puis visé de nouveau, un code écarté redevient intéressant.
        val now = app.platform.nowMs(); if (text != dismissed || now - dismissedSeen > GONE_MS) dismissed = null; dismissedSeen = now
        if (_scanning.value) { scan(false); dismissed = text; app.click(); receive(text); return }
        // Vu en passant dans le viseur : on propose, sans rien ouvrir ni utiliser le code.
        if (app.screen.value != Screen.Camera || app.engine.value.recording.isBusy || text == dismissed) return
        if (_found.value?.text != text && app.settings.value?.haptics == true) app.platform.haptics.click()
        _found.value = f
        fading?.cancel(); fading = scope.launch { delay(FOUND_MS); _found.value = null }
    }
    private val _found = MutableStateFlow<Found?>(null)
    /** QR Code IROLUMA présent dans le viseur, à ouvrir d'un geste. */
    val found: StateFlow<Found?> = _found
    private var fading: Job? = null
    private var dismissed: String? = null
    private var dismissedSeen = 0L
    fun openFound() { val f = _found.value ?: return; dismissFound(); dismissed = null; app.click(); receive(f.text) }
    fun dismissFound() { dismissed = _found.value?.text; dismissedSeen = app.platform.nowMs(); fading?.cancel(); _found.value = null }

    private companion object { const val FOUND_MS = 6000L; const val GONE_MS = 5000L }
}
