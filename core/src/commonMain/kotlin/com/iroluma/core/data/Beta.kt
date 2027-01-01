package com.iroluma.core.data

import com.iroluma.core.look.FilmProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** QR Code de bêta-testeur : le même pour tous, le temps d'une période ouverte dans l'administration. */
object BetaCode {
    const val LINK = Site.URL + "/beta/#"
    const val SCHEME = "iroluma://beta?"
    private val code = Regex("[A-Za-z0-9_-]{27}")
    fun parse(text: String): String? = text.trim().let { t -> (Site.path(t)?.takeIf { it.startsWith("/beta/#") }?.substring(7) ?: t.takeIf { it.startsWith(SCHEME) }?.substring(SCHEME.length))?.takeIf(code::matches) }
}

/** La période en cours sur ce téléphone. Passé [until], il redevient comme les autres, même hors ligne. */
data class BetaPass(val name: String, val until: Long)

enum class BetaResult { OK, UNKNOWN, TOO_EARLY, EXCLUDED, UNREACHABLE }

/** Dans l'ordre de la liste ; [id] est le nom que connaît le site. */
enum class ReportKind(val id: String) { BUG("bug"), CHANGE("change"), IDEA("idea"), OTHER("other") }

data class Report(val kind: ReportKind, val subject: String, val message: String) {
    val complete: Boolean get() = subject.isNotBlank() && message.isNotBlank()
    companion object { const val SUBJECT_MAX = 80; const val MESSAGE_MAX = 2000; const val NAME_MAX = 40 }
}

/** Ce qu'il est advenu d'un envoi : [ENDED], ce téléphone n'est plus testeur et n'envoie plus rien. */
enum class BetaSync { NONE, SENT, WAITING, ENDED }

/**
 * Bêta-test, sur accord. Hors d'une période acceptée, rien n'est compté, noté ni envoyé.
 * Les comptes et les pannes attendent sur le téléphone ; [sync] les envoie, jamais pendant une prise.
 */
interface BetaProgram {
    /** Faux dans la version Google Play, qui n'accède pas au réseau. */
    val supported: Boolean
    /** `null` : ce téléphone n'est pas testeur. */
    val pass: StateFlow<BetaPass?>
    /** Relit ce que le téléphone a gardé. Aucun réseau. */
    suspend fun load()
    /** Appelé après l'accord de la personne. [name] : comment l'administration la reconnaît. */
    suspend fun join(code: String, name: String): BetaResult
    /** Arrête tout sur ce téléphone, et demande au site d'effacer ce qu'il avait reçu. */
    suspend fun leave()
    suspend fun sync(): BetaSync
    /** Rangé d'abord, envoyé ensuite : hors ligne, il part à la prochaine ouverture. */
    suspend fun report(report: Report): BetaSync
    /** L'application passe à l'écran, ou le quitte. */
    fun visible(on: Boolean)
    fun took(photo: Boolean)
    /** Une ligne du journal technique : des noms d'écrans et de réglages, jamais un texte saisi ni un nom de fichier. */
    fun note(line: String)
    /** Une erreur que l'application a surmontée. */
    fun trouble(title: String)
    /** Cadres reçus en remerciement, gardés après le bêta-test. */
    val gifts: StateFlow<List<FilmProfile>>
    /** Période finie : demande au site si un cadre attend ce téléphone, avec sa seule clé. Rend celui qui vient d'arriver, dans [language]. */
    suspend fun claim(language: String): FilmProfile?
}

object NoBeta : BetaProgram {
    override val supported = false
    override val pass: StateFlow<BetaPass?> = MutableStateFlow(null)
    override suspend fun load() = Unit
    override suspend fun join(code: String, name: String) = BetaResult.UNKNOWN
    override suspend fun leave() = Unit
    override suspend fun sync() = BetaSync.NONE
    override suspend fun report(report: Report) = BetaSync.NONE
    override fun visible(on: Boolean) = Unit
    override fun took(photo: Boolean) = Unit
    override fun note(line: String) = Unit
    override fun trouble(title: String) = Unit
    override val gifts: StateFlow<List<FilmProfile>> = MutableStateFlow(emptyList())
    override suspend fun claim(language: String): FilmProfile? = null
}
