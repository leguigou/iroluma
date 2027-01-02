package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Parrainage vu de l'interface. Les règles sont sur le site, les échanges dans [ReferralManager]. */
class Referrals internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    /** Appelé une fois, au démarrage. */
    internal fun start() {
        // Un filleul compte à sa cinquième prise. Hors ligne, le prochain démarrage réessaie.
        scope.launch {
            combine(app.platform.referral.state, app.engine) { r, e -> r.guest && r.takes >= GUEST_TAKES && !e.recording.isBusy }
                .distinctUntilChanged().collect { if (it) confirmGuest() }
        }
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
        if (app.engine.value.recording.isBusy) return
        scope.launch {
            confirmGuest()
            when (app.platform.referral.sync()) {
                ReferralResult.FRIEND -> app.say(Notice.FRIEND)
                ReferralResult.REWARD -> app.say(Notice.TIER_REACHED)
                ReferralResult.MOVED -> app.say(Notice.SPONSOR_MOVED)
                else -> if (app.platform.referral.giftJustEnded()) app.say(Notice.BE_SPONSOR)
            }
        }
    }
    private suspend fun confirmGuest() { if (app.platform.referral.confirm() == ReferralResult.REWARD) app.say(Notice.GIFT) }

    /** Lit le presse-papiers, seulement sur ce geste. Le message entier convient. */
    fun pasteInvite() {
        app.click()
        val code = app.platform.pasteText()?.let(InviteCode::find)
        if (code == null) { _refusal.value = ReferralResult.NO_INVITE } else { showReferral(Screen.Invite(code)) }
    }
    /** Les conditions, sur le site. Une boutique refuse qu'une page ouverte par l'application mène à un autre achat ou à un APK. */
    fun openRules() { app.click(); app.platform.openLink(if (app.platform.purchases.store) Site.UNLOCK_STORE else Site.UNLOCK) }
    fun openGuest() { app.click(); _refusal.value = null; app.open(Screen.Guest) }
    fun filmInvite() { app.click(); app.codes.scan(true) }
    fun openRecover() { app.click(); _refusal.value = null; app.open(Screen.Recover) }
    private fun recovered() = app.restack { st -> st.filterNot { it is Screen.SponsorMove || it == Screen.Recover || it == Screen.Referral } + Screen.Referral }
    /** Même téléphone, application réinstallée. */
    fun findSponsor() = request({ find() }) { recovered() }
    /** La clé de secours enregistrée en image. */
    fun pickRescue() {
        app.click(); _refusal.value = null
        scope.launch {
            val text = app.platform.pickRecipe(true) ?: return@launch
            if (SponsorKey.parse(text) != null) app.codes.receive(text) else _refusal.value = ReferralResult.NO_KEY
        }
    }

    fun openReferral() { app.click(); _refusal.value = null; app.open(Screen.Referral); syncReferral() }
    private fun request(ask: suspend ReferralManager.() -> ReferralResult, done: suspend () -> Unit) {
        if (_asking.value) return
        _asking.value = true; _refusal.value = null; app.click()
        scope.launch {
            try {
                val r = app.platform.referral.ask()
                if (r == ReferralResult.OK || r == ReferralResult.REWARD || r == ReferralResult.FRIEND) done() else _refusal.value = r
            } finally { _asking.value = false }
        }
    }
    fun becomeSponsor() = request({ start() }) {}
    fun acceptInvite(code: String) = request({ join(code) }) { app.toCamera(); app.say(Notice.INVITED) }
    fun moveSponsor(key: String) = request({ restore(key) }) { recovered() }
    internal fun showReferral(s: Screen) {
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        _refusal.value = null; app.closePanel()
        app.restack { st -> st.filterNot { it is Screen.Invite || it == Screen.Guest || it is Screen.SponsorMove || it == s } + s }
    }
}
