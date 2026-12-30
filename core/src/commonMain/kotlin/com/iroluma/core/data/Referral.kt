package com.iroluma.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private fun String.after(pattern: Regex, page: String, scheme: String): String? = trim().let { t -> (Site.path(t)?.takeIf { it.startsWith(page) }?.substring(page.length) ?: t.takeIf { it.startsWith(scheme) }?.substring(scheme.length))?.takeIf(pattern::matches) }

/** Invitation d'un parrain : un code public, à partager. */
object InviteCode {
    const val LINK = Site.URL + "/i/#"
    const val SCHEME = "iroluma://invite?"
    private val code = Regex("[A-Za-z0-9_-]{12}")
    fun parse(text: String): String? = text.after(code, "/i/#", SCHEME)
}

/** Clé d'un parrain : elle ouvre sa page sur le site et déplace son parrainage vers un autre téléphone. À ne pas partager. */
object SponsorKey {
    const val LINK = Site.URL + "/p/#"
    const val SCHEME = "iroluma://sponsor?"
    /** Ouvre l'écran du parrainage, depuis le site. */
    const val SCREEN = "iroluma://referral"
    private val key = Regex("[A-Za-z0-9_-]{27}")
    fun parse(text: String): String? = text.after(key, "/p/#", SCHEME)
}

/** Un palier : [months] de Premium au total à partir de [guests] filleuls. */
data class ReferralTier(val guests: Int, val months: Int)

/** Le parrainage vu la dernière fois que le site a répondu. */
data class Sponsorship(
    val key: String, val invite: String, val guests: Int = 0, val pending: Int = 0, val tiers: List<ReferralTier> = emptyList(), val guestDays: Int = 0,
    /** Mois gagnés au total. */
    val months: Int = 0,
    /** Fin du Premium gagné (ms). */
    val until: Long? = null,
    val blocked: Boolean = false,
) {
    val next: ReferralTier? get() = tiers.firstOrNull { it.guests > guests }
    val link: String get() = InviteCode.LINK + invite
    val page: String get() = SponsorKey.LINK + key
}

data class ReferralState(
    val sponsor: Sponsorship? = null,
    /** Ce téléphone a accepté une invitation. */
    val joined: Boolean = false,
    /** Le site sait que la première photo ou vidéo est prise. */
    val confirmed: Boolean = false,
)

enum class ReferralResult {
    OK,
    /** Un palier vient d'être atteint. */
    REWARD,
    OFFLINE, CLOSED, USED, UNKNOWN, NOT_NEW, LIMIT,
    /** Le parrainage est parti sur un autre téléphone. */
    MOVED,
    /** Changement de téléphone trop récent. */
    TOO_SOON,
    /** Ce téléphone a ses propres filleuls. */
    BUSY,
}

/** Parrainage : le site n'est joint que pour ceux qui y participent, parrains ou filleuls, et jamais pendant une prise. */
interface ReferralManager {
    val supported: Boolean
    val state: StateFlow<ReferralState>
    /** Devenir parrain. */
    suspend fun start(): ReferralResult
    /** Relit le compteur et reçoit les récompenses. Sans parrainage, ne joint pas le site. */
    suspend fun sync(): ReferralResult
    suspend fun join(invite: String): ReferralResult
    /** Première prise du filleul. Sans invitation acceptée, ou déjà dit : ne joint pas le site. */
    suspend fun confirm()
    /** Reprend sur ce téléphone le parrainage d'un autre. */
    suspend fun restore(key: String): ReferralResult
    /** Vrai une seule fois : la période offerte au filleul vient de finir, et il ne parraine personne. */
    fun giftJustEnded(): Boolean
}

object NoReferral : ReferralManager {
    override val supported = false
    override val state: StateFlow<ReferralState> = MutableStateFlow(ReferralState())
    override suspend fun start() = ReferralResult.CLOSED
    override suspend fun sync() = ReferralResult.OK
    override suspend fun join(invite: String) = ReferralResult.UNKNOWN
    override suspend fun confirm() = Unit
    override suspend fun restore(key: String) = ReferralResult.UNKNOWN
    override fun giftJustEnded() = false
}
