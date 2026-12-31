package com.iroluma.app

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.iroluma.core.data.*
import com.iroluma.core.look.FilmProfile
import com.iroluma.engine.media.PrintLab
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

fun createSeasonFeed(app: Context, scope: CoroutineScope): SeasonFeed = SiteSeasonFeed(PrintLab.artFolder(app), scope)

/**
 * Pellicules du moment, depuis iroluma.deloffre.fr/apk/films.json. La demande ne contient aucun identifiant ;
 * en mode essai seulement, elle porte le code de l'administration, le même pour tous les téléphones d'essai.
 * La liste et les dessins restent sur le téléphone : sans réseau, une pellicule déjà reçue arrive et repart à sa date.
 */
class SiteSeasonFeed(
    private val folder: File, private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO,
    private val openTrial: (String, String) -> InputStream = { path, code -> SiteUpdateManager.openHttps(path, code) },
    private val open: (String) -> InputStream = { SiteUpdateManager.openHttps(it) },
) : SeasonFeed {
    override val supported = true
    private val _catalog = MutableStateFlow(SeasonCatalog.EMPTY)
    override val catalog: StateFlow<SeasonCatalog> = _catalog
    private val _past = MutableStateFlow<List<FilmProfile>>(emptyList())
    override val past: StateFlow<List<FilmProfile>> = _past
    private val list = File(folder, "films.json")
    private val seen = File(folder, "seen")
    private val secret = File(folder, "trial")
    private val _trial = MutableStateFlow(false)
    override val trial: StateFlow<Boolean> = _trial
    private var job: Job? = null

    override suspend fun load() = withContext(io) { _trial.value = secret.isFile; show(kept()) }

    private fun kept() = list.takeIf { it.isFile }?.let { SeasonCatalog.parse(it.readText()) } ?: SeasonCatalog.EMPTY

    /** Une pellicule ne se montre que si un dessin de chacune de ses parties est là, quelle qu'en soit la langue. */
    private fun show(c: SeasonCatalog) {
        val here = folder.list().orEmpty().toSet()
        _past.value = seen.listFiles().orEmpty().mapNotNull { f -> try { IrolumaJson.decodeFromString(FilmProfile.serializer(), f.readText()) } catch (e: IllegalArgumentException) { null } }
        _catalog.value = SeasonCatalog(c.seasons.mapNotNull { s -> s.film.having(here)?.let { s.copy(film = it) } }, c.hidden, c.files)
    }

    override fun refresh(language: String) {
        if (job?.isActive == true) return
        job = scope.launch {
            try { withContext(io) { fetch(language, code()) } }
            // Code d'essai changé dans l'administration : ce téléphone redevient comme les autres.
            catch (e: RefusedBySite) { if (_trial.value) forget(language) }
            // Hors ligne ou site en panne : ce qui est sur le téléphone continue de servir.
            catch (e: IOException) { Log.i(TAG, "Pellicules du moment : ${e.message}") }
        }
    }

    private fun code() = secret.takeIf { it.isFile }?.readText()

    override suspend fun enterTrial(code: String, language: String): TrialResult {
        // Une demande déjà partie remettrait la liste ordinaire par-dessus.
        job?.cancelAndJoin()
        return try {
            withContext(io) { fetch(language, code); write(secret, code) }
            _trial.value = true; TrialResult.OK
        } catch (e: RefusedBySite) { TrialResult.UNKNOWN } catch (e: IOException) { Log.i(TAG, "Mode essai : ${e.message}"); TrialResult.UNREACHABLE }
    }

    override fun leaveTrial(language: String) { val before = job; job = scope.launch { before?.cancelAndJoin(); forget(language) } }

    /** Hors ligne aussi : sans la liste de tout le monde, mieux vaut n'avoir aucune pellicule du moment que des brouillons. */
    private suspend fun forget(language: String) {
        withContext(io) { secret.delete(); _trial.value = false; show(SeasonCatalog.EMPTY); list.delete() }
        try { withContext(io) { fetch(language, null) } } catch (e: IOException) { Log.i(TAG, "Pellicules du moment : ${e.message}") }
    }

    private suspend fun fetch(language: String, code: String?) {
        val text = (if (code != null) openTrial("trial.json", code) else open("films.json")).use { with(SiteUpdateManager) { it.readAtMost(SeasonCatalog.MAX_BYTES) } }.decodeToString()
        val next = SeasonCatalog.parse(text) ?: if (code != null) throw IOException("liste illisible") else return
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("dossier refusé")
        for (name in next.seasons.flatMap { next.files(it, language) }.distinct()) {
            currentCoroutineContext().ensureActive()
            // Un dessin en échec ne prive que sa pellicule.
            if (!File(folder, name).isFile) try { take(name, next.files.getValue(name)) } catch (e: IOException) { Log.w(TAG, "Dessin $name : ${e.message}") }
        }
        val before = kept()
        seen.mkdirs()
        for (s in next.seasons) write(File(seen, s.film.id + ".json"), IrolumaJson.encodeToString(FilmProfile.serializer(), s.film.copy(frame = null, cards = emptyList(), cartridge = s.film.cartridge.copy(art = null))))
        seen.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_SEEN).forEach { it.delete() }
        write(list, text)
        withContext(NonCancellable) { show(next) }
        // La liste d'avant sert peut-être encore à une carte commencée : ses dessins ne partent qu'au tour suivant.
        val useful = next.files.keys + before.files.keys
        folder.listFiles().orEmpty().filter { (SeasonCatalog.FILE.matches(it.name) && it.name !in useful) || it.name.endsWith(".part") }.forEach { it.delete() }
    }

    private fun take(name: String, size: Long) {
        val data = open("films/$name").use { with(SiteUpdateManager) { it.readAtMost(size.toInt()) } }
        val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        if (digest != name.substringBefore('.')) throw IOException("empreinte différente")
        // Une image démesurée ferait manquer de mémoire au moment de la prise.
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(data, 0, data.size, o)
        if (o.outWidth !in 1..MAX_SIDE || o.outHeight !in 1..MAX_SIDE) throw IOException("image illisible")
        write(File(folder, name), data)
    }

    /** Écrit à part puis renomme : un fichier coupé en plein milieu n'est jamais pris pour bon. */
    private fun write(to: File, data: ByteArray) { val part = File(to.path + ".part"); part.writeBytes(data); if (!part.renameTo(to)) { part.delete(); throw IOException("écriture refusée") } }
    private fun write(to: File, text: String) = write(to, text.toByteArray())

    private companion object { const val TAG = "IrolumaSeasons"; const val MAX_SEEN = 60; const val MAX_SIDE = 4096 }
}
