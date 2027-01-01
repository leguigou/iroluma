package com.iroluma.app

import android.content.Context
import android.os.Build
import android.util.Log
import com.iroluma.core.data.*
import com.iroluma.core.look.FilmProfile
import com.iroluma.engine.media.PrintLab
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale

fun createBetaProgram(app: Context, scope: CoroutineScope, unlock: UnlockManager): BetaProgram =
    SiteBetaProgram(app, File(app.noBackupFilesDir, "beta"), phoneOf(app), app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty(), { (unlock as SiteUnlockManager).grant("beta", it) }, scope)

/**
 * Bêta-test auprès d'iroluma.deloffre.fr (voir docs/DEPOT-APK.md et server/beta.py). Le site n'est joint que par un téléphone dont
 * la personne a donné son accord. Tout attend dans [folder] : sans période, ce dossier est vide.
 */
class SiteBetaProgram(
    private val app: Context, private val folder: File, private val device: String?, private val version: String, private val grant: (Long) -> Unit,
    private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO, private val clock: () -> Long = System::currentTimeMillis,
    open: (String) -> java.io.InputStream = { SiteUpdateManager.openHttps(it) }, private val post: (String, String) -> Pair<Int, String> = ::postSite,
) : BetaProgram {
    override val supported = device != null
    private val _pass = MutableStateFlow<BetaPass?>(null)
    override val pass: StateFlow<BetaPass?> = _pass
    private val card = File(folder, "card.json")
    private val days = File(folder, "days.json")
    private val tickets = File(folder, "tickets")
    /** Clé d'un test quitté hors ligne : le site doit encore effacer ce qu'il a reçu. */
    private val left = File(folder.path + "-left")
    private val log = BetaLog(folder, version, clock)
    private val rewards = BetaGifts(PrintLab.artFolder(app), File(folder.path + "-owed"), { k -> ask("gift", buildJsonObject { put("key", k) }) }, open)
    override val gifts: StateFlow<List<FilmProfile>> = rewards.frames
    private val claiming = Mutex()
    private val mutex = Mutex()
    private var key: String? = null
    private var expiry: Job? = null
    private var shownAt = 0L; private var hiddenAt = 0L

    override suspend fun load() {
        withContext(io) { rewards.load() }
        val o = withContext(io) { read(card) } ?: return
        val until = o["until"]?.jsonPrimitive?.longOrNull ?: return
        key = o["key"]?.jsonPrimitive?.content
        if (until <= clock()) return end(owed = true)
        withContext(io) { log.start(); log.catchCrashes() }
        show(o["name"]?.jsonPrimitive?.content.orEmpty(), until)
        scope.launch(io) { val since = o["exits"]?.jsonPrimitive?.longOrNull ?: 0; val seen = log.exits(app, since); if (seen != since && _pass.value != null) keep("exits" to JsonPrimitive(seen)) }
    }

    private fun show(name: String, until: Long) {
        _pass.value = BetaPass(name, until)
        expiry?.cancel(); expiry = scope.launch { delay((until - clock()).coerceAtLeast(0)); if (clock() >= until) end(owed = true) }
    }

    /** Fin de période, exclusion ou départ : le téléphone redevient comme les autres, et n'a plus rien à envoyer. [owed] : un remerciement l'attend peut-être. */
    private suspend fun end(owed: Boolean = false) {
        val k = key
        if (owed && k != null) withContext(NonCancellable + io) { rewards.owe(k) }
        _pass.value = null; key = null; expiry?.cancel(); shownAt = 0
        withContext(NonCancellable + io) { log.release(); folder.deleteRecursively() }
        grant(0)
    }

    override suspend fun join(code: String, name: String): BetaResult = mutex.withLock {
        val fresh = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(20).also(SecureRandom()::nextBytes))
        val (status, body) = ask("join", buildJsonObject { put("code", code); put("key", fresh); put("device", device); put("name", name.take(Report.NAME_MAX)); put("about", about()) }) ?: return BetaResult.UNREACHABLE
        when (status) {
            200 -> {
                // Une nouvelle période ne reprend rien de la précédente.
                end()
                if (!accept(fresh, body)) return BetaResult.UNREACHABLE
                withContext(io) { log.start(); log.catchCrashes(); keep("exits" to JsonPrimitive(clock())) }
                shownAt = clock(); count { it + ("opens" to 1) }; BetaResult.OK
            }
            400, 404 -> BetaResult.UNKNOWN
            403 -> BetaResult.EXCLUDED
            409 -> BetaResult.TOO_EARLY
            else -> BetaResult.UNREACHABLE
        }
    }

    /** Retient la période que le site vient de décrire : nom, fin, et Premium s'il est ouvert aux testeurs. */
    private suspend fun accept(k: String, body: String): Boolean {
        val o = parse(body) ?: return false
        val until = o["until"]?.jsonPrimitive?.longOrNull?.times(1000) ?: return false; val name = o["name"]?.jsonPrimitive?.content.orEmpty()
        withContext(io) { keep("key" to JsonPrimitive(k), "until" to JsonPrimitive(until), "name" to JsonPrimitive(name)) }
        key = k; grant(if (o["premium"]?.jsonPrimitive?.booleanOrNull == true) until else 0); show(name, until)
        return true
    }

    override suspend fun leave() {
        val k = key ?: return
        withContext(io) { left.parentFile?.mkdirs(); left.writeText(k) }
        mutex.withLock { end() }
        finishLeaving()
    }
    private suspend fun finishLeaving() {
        val k = withContext(io) { if (left.isFile) left.readText() else null } ?: return
        if (ask("leave", buildJsonObject { put("key", k) })?.first in listOf(200, 400)) withContext(io) { left.delete() }
    }

    override suspend fun sync(): BetaSync {
        if (supported) finishLeaving()
        return mutex.withLock {
            val k = key ?: return BetaSync.NONE; val until = _pass.value?.until ?: return BetaSync.NONE
            if (until <= clock()) { end(owed = true); return BetaSync.ENDED }
            settle()
            val (json, files) = withContext(io) { parcel(k) }
            val (status, body) = ask("sync", json) ?: return BetaSync.WAITING
            when (status) {
                200 -> {
                    withContext(io) { files.forEach { it.delete() }; dropOldDays() }
                    accept(k, body); BetaSync.SENT
                }
                410 -> { end(owed = true); BetaSync.ENDED }
                else -> BetaSync.WAITING
            }
        }
    }

    override suspend fun claim(language: String): FilmProfile? = if (!supported) null else claiming.withLock { withContext(io) { rewards.claim(language) } }

    /** Ce qui attend, dans la limite d'un envoi ; le reste partira au suivant. */
    private fun parcel(k: String): Pair<JsonObject, List<File>> {
        fun waiting(f: File) = f.listFiles().orEmpty().filter { it.extension == "json" }.sortedBy { it.lastModified() }.take(10)
        val said = waiting(tickets); val broken = waiting(File(folder, "errors"))
        return buildJsonObject {
            put("key", k); put("about", about())
            put("days", JsonArray(read(days).orEmpty().map { (day, v) -> JsonObject(v.jsonObject + ("day" to JsonPrimitive(day))) }))
            put("errors", JsonArray(broken.mapNotNull(::read))); put("tickets", JsonArray(said.mapNotNull(::read)))
        } to said + broken
    }

    private fun about() = buildJsonObject {
        put("version", version); put("model", "${Build.MANUFACTURER} ${Build.MODEL}"); put("system", "Android ${Build.VERSION.RELEASE}"); put("language", Locale.getDefault().language)
    }

    override suspend fun report(report: Report): BetaSync {
        if (_pass.value == null) return BetaSync.NONE
        val id = BetaLog.newId()
        withContext(io) {
            tickets.mkdirs()
            write(File(tickets, "$id.json"), buildJsonObject { put("id", id); put("at", clock() / 1000); put("kind", report.kind.id); put("subject", report.subject.trim().take(Report.SUBJECT_MAX)); put("message", report.message.trim().take(Report.MESSAGE_MAX)); put("version", version) })
        }
        return sync()
    }

    // --- Usage : des totaux par jour, sans détail.
    override fun visible(on: Boolean) {
        if (_pass.value == null) return
        if (on) { val again = clock() - hiddenAt < AWAY_MS; shownAt = clock(); if (!again) count { it + ("opens" to 1) } }
        else { settle(); shownAt = 0; hiddenAt = clock() }
    }
    /** Ajoute le temps passé à l'écran depuis la dernière fois. */
    private fun settle() { if (shownAt == 0L) return; val s = ((clock() - shownAt) / 1000).coerceIn(0, 86_400).toInt(); shownAt = clock(); if (s > 0) count { it + ("seconds" to s) } }
    override fun took(photo: Boolean) { if (_pass.value != null) count { it + ((if (photo) "photos" else "videos") to 1) } }

    private val counting = Any()
    /** [more] ajoute ses valeurs au total du jour. */
    private fun count(more: (Map<String, Int>) -> Map<String, Int>) {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(clock())); val add = more(emptyMap())
        scope.launch(io) { synchronized(counting) {
            if (_pass.value == null) return@launch
            val all = read(days).orEmpty(); val now = all[day]?.jsonObject.orEmpty()
            write(days, JsonObject(all + (day to JsonObject(COUNTS.associateWith { n -> JsonPrimitive((now[n]?.jsonPrimitive?.intOrNull ?: 0) + (add[n] ?: 0)) }))))
        } }
    }
    /** Le site a tout reçu : les derniers jours suffisent, leurs totaux peuvent encore monter. */
    private fun dropOldDays() = synchronized(counting) { val all = read(days) ?: return; if (all.size > 3) write(days, JsonObject(all.entries.sortedBy { it.key }.takeLast(3).associate { it.key to it.value })) }

    // --- Journal et pannes
    override fun note(line: String) { if (_pass.value != null) scope.launch(io) { if (_pass.value != null) log.note(line) } }
    override fun trouble(title: String) { if (_pass.value != null) scope.launch(io) { if (_pass.value != null) log.add("error", title, log.system()) } }

    // --- Fichiers et réseau
    private fun parse(text: String) = try { Json.parseToJsonElement(text) as? JsonObject } catch (e: IllegalArgumentException) { null }
    private fun read(f: File): JsonObject? = try { if (f.isFile) parse(f.readText()) else null } catch (e: IOException) { null }
    private fun keep(vararg more: Pair<String, JsonElement>) = synchronized(card) { write(card, JsonObject(read(card).orEmpty() + more)) }
    /** Écrit à part puis renomme : un fichier coupé en plein milieu n'est jamais pris pour bon. */
    private fun write(to: File, o: JsonObject) = try { to.parentFile?.mkdirs(); val part = File(to.path + ".part"); part.writeText(o.toString()); if (!part.renameTo(to)) part.delete(); Unit } catch (e: IOException) { Log.w(TAG, "Écriture refusée : ${e.message}"); Unit }
    /** `null` : site injoignable. */
    private suspend fun ask(action: String, json: JsonObject): Pair<Int, String>? = try { withContext(io) { post("/apk/beta/$action", json.toString()) } } catch (e: IOException) { Log.i(TAG, "Site injoignable : ${e.message}"); null }

    private companion object { const val TAG = "IrolumaBeta"; const val AWAY_MS = 60_000L; val COUNTS = listOf("opens", "seconds", "photos", "videos") }
}
