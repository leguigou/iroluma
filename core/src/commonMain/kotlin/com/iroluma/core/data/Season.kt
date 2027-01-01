package com.iroluma.core.data

import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.OsdClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** À partir de cette date (1er janvier 2100), un Premium est « à vie ». Le site rend cette valeur pour un QR Code sans fin. */
const val FOREVER = 4_102_444_800_000L

/** Un jour du calendrier, sans heure ni fuseau : la fin d'une pellicule est minuit là où se trouve le téléphone. */
data class Day(val year: Int, val month: Int, val day: Int) : Comparable<Day> {
    /** Jours écoulés depuis une origine fixe, pour compter ce qui reste. */
    val number: Int get() {
        val y = if (month <= 2) year - 1 else year; val m = (month + 9) % 12
        return 365 * y + y / 4 - y / 100 + y / 400 + (153 * m + 2) / 5 + day - 1
    }
    override fun compareTo(other: Day) = number.compareTo(other.number)
    companion object {
        private val ISO = Regex("(20[0-9]{2})-([0-9]{2})-([0-9]{2})")
        fun parse(s: String): Day? = ISO.matchEntire(s)?.destructured?.let { (y, m, d) -> Day(y.toInt(), m.toInt(), d.toInt()) }?.takeIf { it.month in 1..12 && it.day in 1..31 }
        fun of(c: OsdClock) = Day(c.year, c.month, c.day)
    }
}

/** Pellicule du moment, proposée du jour [from] au jour [until] compris. */
data class Season(
    val film: FilmProfile, val from: Day, val until: Day,
    /** La date de fin est montrée. */ val showEnd: Boolean = true,
    /** Nombre de jours avant la fin où l'on compte ce qui reste. */ val countdown: Int = 0,
    /** Pastille « Nouveau » sur la cartouche. */ val badge: Boolean = false,
    /** Offert à ce téléphone : ni date, ni réglage pour le couper. */ val kept: Boolean = false,
) {
    fun on(today: Day) = today in from..until
    /** Jours restants, aujourd'hui compris : 1 le dernier jour. */
    fun left(today: Day) = until.number - today.number + 1

    companion object {
        /** Un cadre reçu en cadeau se range avec ceux du moment, sans jamais finir. */
        fun kept(film: FilmProfile) = Season(film, Day(2020, 1, 1), Day(2099, 12, 31), showEnd = false, kept = true)
    }
}

/**
 * Liste publiée par le site (`/apk/films.json`). Chaque pellicule est vérifiée comme celles que l'application embarque ;
 * une pellicule illisible, ou qui demande une application plus récente, est ignorée sans gêner les autres.
 */
class SeasonCatalog(val seasons: List<Season>, val hidden: Set<String>, /** Dessins et leur taille en octets. */ val files: Map<String, Long>) {
    /** Ce que ce téléphone doit avoir pour montrer la pellicule dans [language]. */
    fun files(s: Season, language: String) = s.film.localized(language).art.toSet()

    companion object {
        const val SCHEMA = 1
        const val MAX_BYTES = 512 * 1024
        const val MAX_FILE_BYTES = 6L * 1024 * 1024
        const val PREFIX = "ev-"
        val EMPTY = SeasonCatalog(emptyList(), emptySet(), emptyMap())
        /** Le nom d'un dessin est son empreinte : un fichier altéré ne correspond plus à son nom. */
        val FILE = Regex("([0-9a-f]{64})\\.(webp|png)")
        private val ID = Regex("ev-[a-z0-9-]{1,40}")

        @Serializable
        private class Dates(val from: String, val until: String, val showEnd: Boolean = true, val countdown: Int = 0, val badge: Boolean = false)

        /** `null` si le fichier entier est illisible : l'application garde alors la liste qu'elle a. */
        fun parse(json: String): SeasonCatalog? = try {
            val root = IrolumaJson.parseToJsonElement(json).jsonObject
            if (root.getValue("schema").jsonPrimitive.int != SCHEMA) null else {
                val files = root["files"]?.jsonObject.orEmpty().mapNotNull { (k, v) -> v.jsonPrimitive.longOrNull?.takeIf { FILE.matches(k) && it in 1..MAX_FILE_BYTES }?.let { k to it } }.toMap()
                val seasons = root.getValue("films").jsonArray.mapNotNull { season(it, files) }.distinctBy { it.film.id }
                SeasonCatalog(seasons, root["hidden"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }.toSet(), files)
            }
        } catch (e: SerializationException) { null } catch (e: IllegalArgumentException) { null } catch (e: NoSuchElementException) { null }

        private fun season(e: JsonElement, files: Map<String, Long>): Season? = try {
            val d = IrolumaJson.decodeFromJsonElement(Dates.serializer(), e)
            val film = Content.parseProfile(e.jsonObject.getValue("film").toString())
            val from = Day.parse(d.from); val until = Day.parse(d.until)
            val art = film.cartridge.art?.values?.values.orEmpty() + film.cards.flatMap { it.art?.values?.values.orEmpty() }
            if (from == null || until == null || until < from || !ID.matches(film.id) || !art.all { it in files }) null
            else Season(film, from, until, d.showEnd, d.countdown.coerceIn(0, 60), d.badge)
        } catch (x: SerializationException) { null } catch (x: IllegalArgumentException) { null } catch (x: NoSuchElementException) { null }
    }
}

/** QR Code de l'administration : ce téléphone montre toutes les pellicules du site, brouillons compris, sans leurs dates. */
object TrialCode {
    const val LINK = Site.URL + "/t/#"
    const val SCHEME = "iroluma://trial?"
    private val code = Regex("[A-Za-z0-9_-]{27}")
    fun parse(text: String): String? = text.trim().let { t -> (Site.path(t)?.takeIf { it.startsWith("/t/#") }?.substring(4) ?: t.takeIf { it.startsWith(SCHEME) }?.substring(SCHEME.length))?.takeIf(code::matches) }
}

enum class TrialResult { OK, UNKNOWN, UNREACHABLE }

/** Pellicules du moment, venues du site. Le téléphone garde la liste et les dessins : sans réseau, les dates s'appliquent quand même. */
interface SeasonFeed {
    /** Faux dans la version Google Play, qui n'accède pas au réseau. */
    val supported: Boolean
    /** Dernière liste reçue, réduite à ce dont les dessins sont sur le téléphone. */
    val catalog: StateFlow<SeasonCatalog>
    /** Pellicules déjà passées, sans leurs dessins. */
    val past: StateFlow<List<FilmProfile>>
    /** Relit ce que le téléphone a gardé. Aucun réseau. */
    suspend fun load()
    /** Demande la liste au site, puis les dessins qui manquent dans [language]. */
    fun refresh(language: String)
    /** Mode essai : la liste vient avec les brouillons, sans dates, la dernière modifiée en premier. */
    val trial: StateFlow<Boolean>
    suspend fun enterTrial(code: String, language: String): TrialResult
    /** Oublie le code et retrouve la liste de tout le monde. */
    fun leaveTrial(language: String)
}

object NoSeasons : SeasonFeed {
    override val supported = false
    override val catalog: StateFlow<SeasonCatalog> = MutableStateFlow(SeasonCatalog.EMPTY)
    override val past: StateFlow<List<FilmProfile>> = MutableStateFlow(emptyList())
    override suspend fun load() = Unit
    override fun refresh(language: String) = Unit
    override val trial: StateFlow<Boolean> = MutableStateFlow(false)
    override suspend fun enterTrial(code: String, language: String) = TrialResult.UNKNOWN
    override fun leaveTrial(language: String) = Unit
}
