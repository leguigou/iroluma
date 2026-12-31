package com.iroluma.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private fun String.after(pattern: Regex, page: String, scheme: String): String? = trim().let { t -> (Site.path(t)?.takeIf { it.startsWith(page) }?.substring(page.length) ?: t.takeIf { it.startsWith(scheme) }?.substring(scheme.length))?.takeIf(pattern::matches) }

/** Photos ou vidéos qu'un filleul prend avant de compter et de recevoir sa période offerte. Les textes du site et de l'application disent ce nombre. */
const val GUEST_TAKES = 5

/** Invitation d'un parrain : un code public, à partager. */
object InviteCode {
    const val LINK = Site.URL + "/i/#"
    const val SCHEME = "iroluma://invite?"
    private val code = Regex("[A-Za-z0-9_-]{12}")
    fun parse(text: String): String? = text.after(code, "/i/#", SCHEME)
    /** Dans un message entier, tel qu'on le copie d'une conversation. */
    fun find(text: String): String? = text.split(Regex("\\s+")).firstNotNullOfOrNull(::parse)
}

/** Clé de secours d'un parrain : elle déplace son parrainage vers un autre téléphone. À ne pas partager. */
object SponsorKey {
    const val LINK = Site.URL + "/s/#"
    const val SCHEME = "iroluma://sponsor?"
    /** Ouvre l'écran du parrainage, depuis le site. */
    const val SCREEN = "iroluma://referral"
    private val key = Regex("[A-Za-z0-9_-]{27}")
    fun parse(text: String): String? = text.after(key, "/s/#", SCHEME)
}

/** Lien de suivi : la page du parrain sur le site. Tiré de la clé de secours, il lit le compteur et ne peut rien changer. */
object SponsorView { const val LINK = Site.URL + "/p/#" }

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
    /** Ce qui suit l'adresse de la page de suivi. */
    val view: String = "",
) {
    val next: ReferralTier? get() = tiers.firstOrNull { it.guests > guests }
    val link: String get() = InviteCode.LINK + invite
    val page: String get() = SponsorView.LINK + view
    val rescue: String get() = SponsorKey.LINK + key
}

data class ReferralState(
    val sponsor: Sponsorship? = null,
    /** Ce téléphone a accepté une invitation. */
    val joined: Boolean = false,
    /** Prises faites depuis. */
    val takes: Int = 0,
    /** Le site sait que les [GUEST_TAKES] prises sont faites : la période offerte a commencé. */
    val confirmed: Boolean = false,
) {
    /** Invitation activée, prises pas encore toutes comptées par le site. */
    val guest: Boolean get() = joined && !confirmed
    /** Un parrain ne devient pas filleul ; un filleul peut devenir parrain. */
    val canJoin: Boolean get() = sponsor == null && !joined
}

enum class ReferralResult {
    OK,
    /** Un palier vient d'être atteint, ou la période offerte commence. */
    REWARD,
    /** Un filleul de plus. */
    FRIEND,
    OFFLINE, CLOSED, USED, UNKNOWN, NOT_NEW, LIMIT,
    /** Le parrainage est parti sur un autre téléphone. */
    MOVED,
    /** Changement de téléphone trop récent. */
    TOO_SOON,
    /** Ce téléphone a ses propres filleuls. */
    BUSY,
    /** Déjà parrain : pas d'invitation à activer. */
    SPONSOR,
    /** Aucun parrainage connu pour ce téléphone. */
    NONE,
    /** Pas d'invitation dans le presse-papiers. */
    NO_INVITE,
    /** Pas de clé de secours dans l'image choisie. */
    NO_KEY,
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
    /** Une prise de plus, notée sur ce téléphone seulement. Sans invitation en cours : rien. */
    fun take()
    /** Une fois les prises faites, le dit au site et reçoit la période offerte (REWARD). Avant, ou déjà dit : ne joint pas le site. */
    suspend fun confirm(): ReferralResult
    /** Même téléphone, application réinstallée : retrouve le parrainage, sans en créer. */
    suspend fun find(): ReferralResult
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
    override fun take() = Unit
    override suspend fun confirm() = ReferralResult.OK
    override suspend fun find() = ReferralResult.NONE
    override suspend fun restore(key: String) = ReferralResult.UNKNOWN
    override fun giftJustEnded() = false
}
