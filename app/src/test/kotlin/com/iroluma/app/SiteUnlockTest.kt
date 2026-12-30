package com.iroluma.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.iroluma.core.data.UnlockCode
import com.iroluma.core.data.UnlockResult
import com.iroluma.core.data.UnlockResult.*
import com.iroluma.engine.gl.CodeScanner
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteUnlockTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val token = "Ab3_-".repeat(5) + "xy"
    private var time = 1_800_000_000_000L
    private var answer: Pair<Int, String>? = null
    private val sent = mutableListOf<String>()
    private val job = Job()
    private fun manager() = SiteUnlockManager(app, CoroutineScope(Dispatchers.Default + job), Dispatchers.Unconfined, { time }) { sent += it; answer ?: throw IOException("hors ligne") }
    private fun SiteUnlockManager.ask(): UnlockResult = runBlocking { redeem(token) }
    @AfterTest fun stop() = job.cancel()

    @Test fun staysUntilTheEndEvenOffline() {
        val end = time + 86_400_000
        answer = 200 to """{"until": ${end / 1000}}"""
        val m = manager(); assertNull(m.until.value); assertTrue(sent.isEmpty()); assertEquals(OK, m.ask()); assertEquals(end, m.until.value)
        answer = null
        time += 80_000_000; manager().let { assertEquals(end, it.until.value) }
        time = end + 1; manager().let { assertNull(it.until.value) }
        // Reculer l'horloge ne rend pas l'autorisation.
        time -= 50_000_000; manager().let { it.refresh(); assertNull(it.until.value) }
        assertEquals(1, sent.size)
    }

    @Test fun explainsRefusals() {
        val m = manager()
        for ((a, r) in listOf(null to UNREACHABLE, (409 to "") to USED, (404 to "") to UNKNOWN, (400 to "") to UNKNOWN, (503 to "") to UNREACHABLE, (200 to "<html>") to UNREACHABLE, (200 to "{}") to UNREACHABLE)) {
            answer = a; assertEquals(r, m.ask(), "$a"); assertNull(m.until.value)
        }
        // Le même numéro à chaque essai : une réponse perdue se redemande.
        assertEquals(1, sent.toSet().size)
    }

    @Test fun recognisesOnlyItsOwnCodes() {
        assertEquals(token, UnlockCode.parse(UnlockCode.LINK + token)); assertEquals(token, UnlockCode.parse(" iroluma://unlock?$token "))
        for (t in listOf("", token, "https://example.com/u/#$token", UnlockCode.LINK + token + "x", UnlockCode.LINK, "https://iroluma.deloffre.fr/r/#$token")) assertNull(UnlockCode.parse(t), t)
    }

    /** Filmé de travers, petit et peu contrasté : le code doit rester lisible. */
    @Test fun readsATiltedCode() {
        val qr = Recipes.qr(UnlockCode.LINK + token); val w = 1080; val h = 810; val a = Math.toRadians(17.0); val cell = 7.0
        val light = ByteArray(w * h) { i ->
            val x = i % w - 560.0; val y = i / w - 400.0
            val u = Math.floor((x * Math.cos(a) + y * Math.sin(a)) / cell + qr.size / 2.0).toInt(); val v = Math.floor((-x * Math.sin(a) + y * Math.cos(a)) / cell + qr.size / 2.0).toInt()
            (if (u in -4 until qr.size + 4 && v in -4 until qr.size + 4) { if (u in 0 until qr.size && v in 0 until qr.size && qr[u, v]) 60 else 175 } else 110).toByte()
        }
        assertEquals(UnlockCode.LINK + token, CodeScanner.decode(light, w, h)); assertNull(CodeScanner.decode(ByteArray(w * h) { 90 }, w, h))
    }
}
