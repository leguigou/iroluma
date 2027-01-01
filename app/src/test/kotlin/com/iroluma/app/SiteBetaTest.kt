package com.iroluma.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.iroluma.core.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteBetaTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(app.noBackupFilesDir, "beta")
    private val left = File(folder.path + "-left")
    private val code = "C".repeat(27)
    private var time = 1_800_000_000_000L
    private val end = time + 10 * DAY
    private var answer: Pair<Int, String>? = null
    private val sent = mutableListOf<Pair<String, JsonObject>>()
    private val granted = mutableListOf<Long>()
    private val opened = mutableListOf<String>()
    private val owed = File(folder.path + "-owed")
    private val gifts = File(com.iroluma.engine.media.PrintLab.artFolder(app), "gifts")
    private val job = Job()
    private val usual = Thread.getDefaultUncaughtExceptionHandler()
    private fun program() = SiteBetaProgram(app, folder, "ab".repeat(16), "0.1.0 (90)", { granted += it }, CoroutineScope(Dispatchers.Unconfined + job), Dispatchers.Unconfined, { time }, { opened += it; File("../site/assets/modeles/${it.removePrefix("films/")}").inputStream() }) { p, j ->
        sent += p to Json.parseToJsonElement(j).jsonObject; answer ?: throw IOException("hors ligne")
    }
    private fun card(until: Long = end, premium: Boolean = false) = 200 to """{"name":"Mars","until":${until / 1000},"premium":$premium,"tickets":[]}"""
    private fun JsonObject.list(name: String) = getValue(name).jsonArray.map { it.jsonObject }
    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
    private val last get() = sent.last().second
    @AfterTest fun stop() { job.cancel(); Thread.setDefaultUncaughtExceptionHandler(usual); folder.deleteRecursively(); left.delete(); owed.delete(); gifts.deleteRecursively() }

    /** Sans accord : ni demande, ni fichier, ni journal. */
    @Test fun nothingHappensWithoutAnAgreement() = runBlocking<Unit> {
        val p = program(); p.load(); p.visible(true); p.took(true); p.note("écran"); p.trouble("FAILED"); p.visible(false)
        assertEquals(BetaSync.NONE, p.sync()); assertEquals(BetaSync.NONE, p.report(Report(ReportKind.BUG, "a", "b")))
        assertTrue(sent.isEmpty()); assertFalse(folder.exists()); assertSame(usual, Thread.getDefaultUncaughtExceptionHandler())
    }

    @Test fun everyRefusalHasItsReason() = runBlocking<Unit> {
        val p = program()
        for ((a, r) in listOf(null to BetaResult.UNREACHABLE, (404 to "") to BetaResult.UNKNOWN, (403 to "") to BetaResult.EXCLUDED, (409 to "") to BetaResult.TOO_EARLY, (503 to "") to BetaResult.UNREACHABLE, (200 to "<html>") to BetaResult.UNREACHABLE)) {
            answer = a; assertEquals(r, p.join(code, "Lou"), "$a"); assertNull(p.pass.value)
        }
        assertEquals(setOf("code", "key", "device", "name", "about"), last.keys)
    }

    @Test fun useAndMessagesWaitForTheNetwork() = runBlocking<Unit> {
        val p = program(); answer = card(premium = true); assertEquals(BetaResult.OK, p.join(code, "Lou")); assertEquals(BetaPass("Mars", end), p.pass.value); assertEquals(end, granted.last())
        val key = last.text("key")
        time += 65_000; p.took(true); p.took(true); p.took(false); p.visible(false); time += 5_000; p.visible(true); time += 10_000; p.visible(false); time += 120_000; p.visible(true)
        answer = null; assertEquals(BetaSync.WAITING, p.report(Report(ReportKind.CHANGE, " Zoom ", "Il saute")))
        // Application relancée : tout est encore là.
        val again = program(); again.load(); assertEquals("Mars", again.pass.value?.name)
        answer = card(end + DAY); assertEquals(BetaSync.SENT, again.sync()); assertEquals(end + DAY, again.pass.value?.until); assertEquals(0, granted.last(), "Premium suit le choix de l'administration")
        assertEquals(key, last.text("key")); assertEquals("0.1.0 (90)", last.getValue("about").jsonObject.text("version"))
        last.list("days").single().let { assertEquals(listOf("2", "75", "2", "1"), listOf("opens", "seconds", "photos", "videos").map { n -> it.text(n) }) }
        last.list("tickets").single().let { assertEquals(listOf("change", "Zoom", "Il saute"), listOf("kind", "subject", "message").map { n -> it.text(n) }) }
        // Reçu : le message ne repart pas, le total du jour si.
        again.sync(); assertTrue(last.list("tickets").isEmpty()); assertEquals("2", last.list("days").single().text("opens"))
    }

    @Test fun aCrashIsToldAtTheNextOpening() = runBlocking<Unit> {
        val p = program(); answer = card(); p.join(code, "Lou"); p.note("écran Settings")
        assertNotSame(usual, Thread.getDefaultUncaughtExceptionHandler())
        BetaLog(folder, "90") { time }.apply { note("écran Camera"); crash("main", IllegalStateException("content://media/external/12 illisible")) }
        assertEquals(BetaSync.SENT, p.sync())
        val e = last.list("errors").single(); assertEquals("crash", e.text("kind")); assertEquals("IllegalStateException : … illisible", e.text("title")); assertTrue("SiteBetaTest" in e.text("detail")); assertTrue("écran Camera" in e.text("journal"))
        assertFalse("content://" in e.toString()); p.sync(); assertTrue(last.list("errors").isEmpty())
    }

    /** Exclu, clôturé ou fini : plus un fichier, plus une demande, et Premium se referme. */
    @Test fun theEndLeavesNothing() = runBlocking<Unit> {
        val p = program(); answer = card(premium = true); p.join(code, "Lou"); p.took(true); p.note("écran")
        answer = 503 to ""; assertEquals(BetaSync.WAITING, p.sync()); assertNotNull(p.pass.value, "une panne du site n'exclut personne")
        answer = 410 to ""; assertEquals(BetaSync.ENDED, p.sync()); assertNull(p.pass.value); assertFalse(folder.exists()); assertEquals(0, granted.last()); assertSame(usual, Thread.getDefaultUncaughtExceptionHandler())
        sent.clear(); p.visible(true); assertEquals(BetaSync.NONE, p.sync()); assertTrue(sent.isEmpty())
        // Hors ligne, la date suffit.
        answer = card(premium = true); p.join(code, "Lou"); answer = null; time = end; sent.clear(); assertEquals(BetaSync.ENDED, p.sync()); assertTrue(sent.isEmpty()); assertFalse(folder.exists())
        answer = card(time + DAY); p.join(code, "Lou"); time += 2 * DAY; program().let { it.load(); assertNull(it.pass.value) }; assertFalse(folder.exists())
    }

    /** Quitter hors ligne : rien ne part plus, et l'effacement est redemandé jusqu'à ce que le site réponde. */
    @Test fun leavingIsKeptUntilTheSiteAnswers() = runBlocking<Unit> {
        val p = program(); answer = card(); p.join(code, "Lou"); val key = last.text("key")
        answer = null; p.leave(); assertNull(p.pass.value); assertFalse(folder.exists()); assertTrue(left.isFile)
        answer = 200 to "{}"; val q = program(); q.load(); assertEquals(BetaSync.NONE, q.sync()); assertEquals("/apk/beta/leave" to key, sent.last().let { (a, o) -> a to o.text("key") }); assertFalse(left.exists())
        sent.clear(); q.sync(); assertTrue(sent.isEmpty())
    }

    private companion object { const val DAY = 86_400_000L }

    /** Période finie : une seule question au site, avec la clé et rien d'autre, puis le cadre reste, même application relancée. */
    @Test fun theThankYouFrameIsKept() = runBlocking<Unit> {
        val reply = File("../tools/cadre-testeur-exemple.json").readText()
        val p = program(); p.load(); assertNull(p.claim("fr")); assertTrue(sent.isEmpty(), "jamais testeur : rien à demander")
        answer = card(); p.join(code, "Lou"); val key = last.text("key"); assertNull(p.claim("fr")); assertEquals("/apk/beta/join", sent.last().first)
        time = end; answer = null; assertEquals(BetaSync.ENDED, p.sync()); assertNull(p.claim("fr")); assertTrue(owed.isFile, "hors ligne : on redemandera")
        answer = 202 to "{}"; assertNull(p.claim("fr")); answer = 200 to "<html>"; assertNull(p.claim("fr")); assertTrue(owed.isFile)
        answer = 200 to reply; val film = assertNotNull(p.claim("fr")); assertEquals("/apk/beta/gift", sent.last().first); assertEquals(setOf("key"), last.keys); assertEquals(key, last.text("key"))
        assertEquals("VIP Mars", film.name); assertEquals(2, opened.toSet().size, "une étiquette et une carte, dans une seule langue"); assertFalse(owed.exists())
        val count = sent.size; val again = program(); again.load(); assertNull(again.claim("fr")); assertEquals(count, sent.size); assertEquals(listOf(film), again.gifts.value)
        film.localized("ja").art.forEach { assertTrue(File(gifts.parentFile, it).isFile, it) }
        // Un dessin perdu : le cadre ne se propose plus, plutôt que de tirer une carte vide.
        File(gifts.parentFile, film.art.last()).delete(); val broken = program(); broken.load(); assertTrue(broken.gifts.value.isEmpty())
    }

    /** Partir de soi-même ne laisse rien à demander ; un téléphone qui n'a pas mérité le cadre ne demande qu'une fois. */
    @Test fun nothingIsAskedForNothing() = runBlocking<Unit> {
        val p = program(); answer = card(); p.join(code, "Lou"); answer = 200 to "{}"; p.leave(); assertFalse(owed.exists())
        answer = card(); p.join(code, "Lou"); answer = 410 to "{}"; assertEquals(BetaSync.ENDED, p.sync()); assertTrue(owed.isFile)
        answer = 404 to "{}"; assertNull(p.claim("fr")); val count = sent.size; assertNull(p.claim("fr")); assertEquals(count, sent.size); assertTrue(p.gifts.value.isEmpty())
    }
}
