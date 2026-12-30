package com.iroluma.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** QR Code qui retire la signature : un secret tiré au hasard, sans autre information. */
object UnlockCode {
    const val LINK = "https://iroluma.deloffre.fr/u/#"
    const val SCHEME = "iroluma://unlock?"
    private val token = Regex("[A-Za-z0-9_-]{27}")

    /** `null` si ce n'est pas un code de retrait. */
    fun parse(text: String): String? {
        val t = text.trim()
        val body = when { t.startsWith(LINK) -> t.substring(LINK.length); t.startsWith(SCHEME) -> t.substring(SCHEME.length); else -> return null }
        return body.takeIf(token::matches)
    }
}

enum class UnlockResult { OK, USED, UNKNOWN, UNREACHABLE }

/** Retrait temporaire de la signature par un QR Code à usage unique, validé une fois par le site. Ensuite, tout se passe hors ligne. */
interface UnlockManager {
    val supported: Boolean
    /** Fin de l'autorisation en cours (ms), ou `null`. */
    val until: StateFlow<Long?>
    suspend fun redeem(token: String): UnlockResult
    /** À l'ouverture : une autorisation arrivée à son terme s'éteint. Aucun réseau. */
    fun refresh()
}

object NoUnlock : UnlockManager {
    override val supported = false
    override val until: StateFlow<Long?> = MutableStateFlow(null)
    override suspend fun redeem(token: String) = UnlockResult.UNKNOWN
    override fun refresh() = Unit
}
