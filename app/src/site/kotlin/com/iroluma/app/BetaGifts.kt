package com.iroluma.app

import android.util.Log
import com.iroluma.core.data.*
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.model.LocalizedText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Cadres remis aux testeurs à la fin d'une période. Une clé attend dans [owed] jusqu'à la réponse du site, puis s'oublie.
 * Ensuite, c'est un cadre comme un autre, rangé dans [art]/gifts et gardé par les sauvegardes d'Android.
 * Toutes les méthodes se lancent hors du fil principal.
 */
class BetaGifts(private val art: File, private val owed: File, private val ask: suspend (String) -> Pair<Int, String>?, private val open: (String) -> InputStream = { SiteUpdateManager.openHttps(it) }) {
    private val folder = File(art, FOLDER)
    private val _frames = MutableStateFlow<List<FilmProfile>>(emptyList())
    val frames: StateFlow<List<FilmProfile>> = _frames

    fun load() {
        _frames.value = folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.mapNotNull { f ->
            try { Content.parseProfile(f.readText()).takeIf { p -> p.localized("en").art.all { File(art, it).isFile } } } catch (e: ContentException) { null } catch (e: IOException) { null }
        }
    }

    private fun keys() = if (owed.isFile) owed.readLines().filter { it.isNotBlank() } else emptyList()
    private fun keep(keys: List<String>) { if (keys.isEmpty()) owed.delete() else { owed.parentFile?.mkdirs(); owed.writeText(keys.joinToString("\n")) } }
    /** La période de cette clé est finie : à demander à la prochaine occasion. */
    fun owe(key: String) = try { keep((keys() + key).distinct().takeLast(MAX_OWED)) } catch (e: IOException) { Log.w(TAG, "Clé non gardée : ${e.message}"); Unit }

    suspend fun claim(language: String): FilmProfile? {
        for (key in keys()) {
            val (status, body) = ask(key) ?: return null
            when (status) {
                200 -> try {
                    val film = store(Gift.parse(body) ?: throw IOException("cadre illisible"), language)
                    keep(keys() - key); load()
                    return film
                } catch (e: IOException) { Log.w(TAG, "Cadre à redemander : ${e.message}") }
                // Rien pour ce téléphone : inutile de redemander. Toute autre réponse (pas encore prêt, panne) attend.
                400, 404 -> keep(keys() - key)
            }
        }
        return null
    }

    /** Seuls les dessins de la langue du téléphone sont pris. Le cadre n'existe qu'une fois tous ses dessins rangés. */
    private fun store(g: Gift, language: String): FilmProfile {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("dossier refusé")
        fun LocalizedText.own() = get(language).let { name -> File(folder, name).replaceWith(open.drawing(name, g.files.getValue(name))); LocalizedText(mapOf("en" to "$FOLDER/$name")) }
        val film = g.film.copy(cartridge = g.film.cartridge.run { copy(art = art?.own()) }, cards = g.film.cards.map { it.copy(art = it.art?.own()) })
        File(folder, "${film.id}.json").replaceWith(IrolumaJson.encodeToString(FilmProfile.serializer(), film).toByteArray())
        return film
    }

    private companion object { const val TAG = "IrolumaGifts"; const val FOLDER = "gifts"; const val MAX_OWED = 5 }
}
