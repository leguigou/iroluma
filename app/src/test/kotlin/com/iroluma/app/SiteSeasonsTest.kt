package com.iroluma.app

import android.app.Application
import com.iroluma.core.data.TrialResult
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import kotlin.test.*

/** Liste et dessins des pellicules du moment, avec un faux site. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteSeasonsTest {
    private val folder = File.createTempFile("seasons", "").apply { delete(); deleteOnExit() }
    private val asked = mutableListOf<String>()
    private var online = true
    private var list = File("../tools/films-exemple.json").readText()
    private val drafts = list
    private var spoil: (String, ByteArray) -> ByteArray = { _, b -> b }
    private var good = "bon"
    private fun feed() = SiteSeasonFeed(folder, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined, { path, code ->
        asked += path; if (!online) throw IOException("hors ligne"); if (code != good) throw RefusedBySite(); drafts.byteInputStream()
    }) { path ->
        asked += path; if (!online) throw IOException("hors ligne")
        (if (path == "films.json") list.toByteArray() else spoil(path, File("../site/assets/modeles", path.removePrefix("films/")).readBytes())).inputStream()
    }
    @AfterTest fun clean() { folder.deleteRecursively() }
    private fun ids(f: SiteSeasonFeed) = f.catalog.value.seasons.map { it.film.id }

    @Test fun picturesStayOnThePhone() = runBlocking {
        val f = feed(); f.load(); assertTrue(ids(f).isEmpty()); f.refresh("fr"); assertEquals(13, ids(f).size)
        assertEquals("films.json", asked.first()); assertEquals(27, asked.size, "la liste, puis deux dessins par pellicule : une seule langue")
        assertTrue(asked.none { "fr" == it || '?' in it }, "la demande ne dit rien du téléphone")
        asked.clear(); f.refresh("fr"); assertEquals(listOf("films.json"), asked, "rien n'est repris deux fois")
        // Sans réseau, au démarrage suivant, tout est là.
        online = false; val g = feed(); g.load(); assertEquals(13, ids(g).size); g.refresh("fr"); assertEquals(13, ids(g).size)
        online = true; asked.clear(); g.refresh("de"); assertTrue(asked.size in 2..27); assertEquals(13, ids(g).size)
    }

    /** Le QR Code de l'administration montre tout sur ce téléphone, jusqu'à ce qu'on en sorte ou que le code change. */
    @Test fun trialModeShowsEverythingOnThisPhoneOnly() = runBlocking {
        val nothing = """{"schema":1,"films":[],"hidden":[],"files":{}}"""; list = nothing
        val f = feed(); f.refresh("fr"); assertTrue(ids(f).isEmpty())
        assertEquals(TrialResult.UNKNOWN, f.enterTrial("faux", "fr")); assertFalse(f.trial.value); assertTrue(ids(f).isEmpty())
        online = false; assertEquals(TrialResult.UNREACHABLE, f.enterTrial("bon", "fr")); assertFalse(f.trial.value); online = true
        assertEquals(TrialResult.OK, f.enterTrial("bon", "fr")); assertTrue(f.trial.value); assertEquals(13, ids(f).size)
        // Rouvert sans réseau, il le reste.
        online = false; val g = feed(); g.load(); assertTrue(g.trial.value); g.refresh("fr"); assertEquals(13, ids(g).size); online = true
        asked.clear(); g.refresh("fr"); assertEquals(listOf("trial.json"), asked)
        g.leaveTrial("fr"); assertFalse(g.trial.value); assertTrue(ids(g).isEmpty()); asked.clear(); g.refresh("fr"); assertEquals(listOf("films.json"), asked)
        // Code changé dans l'administration : retour à la liste de tout le monde, sans rien toucher.
        assertEquals(TrialResult.OK, g.enterTrial("bon", "fr")); good = "autre"; g.refresh("fr"); assertFalse(g.trial.value); assertTrue(ids(g).isEmpty()); assertFalse(File(folder, "trial").exists())
    }

    @Test fun aSpoiledPictureOnlyHidesItsFilm() {
        val bad = DEMO_SEASONS.seasons.first().film.localized("en").art.first()
        spoil = { path, b -> if (path == "films/$bad") b.copyOf().also { it[200] = (it[200] + 1).toByte() } else b }
        val f = feed(); f.refresh("en"); assertEquals(12, ids(f).size); assertFalse(File(folder, bad).exists()); assertFalse("ev-christmas" in ids(f))
        spoil = { _, b -> b }; f.refresh("en"); assertEquals(13, ids(f).size)
    }

    /** Un film retiré : la liste le perd tout de suite, ses dessins un tour plus tard, son nom reste connu pour les anciennes images. */
    @Test fun withdrawnFilmsLeaveTheirName() {
        val f = feed(); f.refresh("en"); val full = folder.list()!!.count { it.endsWith(".webp") }; assertEquals(26, full)
        list = """{"schema":1,"films":[],"hidden":[],"files":{}}"""
        f.refresh("en"); assertTrue(ids(f).isEmpty()); assertEquals(26, folder.list()!!.count { it.endsWith(".webp") }); f.refresh("en"); assertEquals(0, folder.list()!!.count { it.endsWith(".webp") })
        assertTrue(f.past.value.any { it.id == "ev-midnight" && it.cards.isEmpty() && it.cartridge.art == null })
        // Une réponse étrange (portail Wi-Fi, panne) ne vide rien.
        list = File("../tools/films-exemple.json").readText(); f.refresh("en"); list = "<html>"; f.refresh("en"); assertEquals(13, ids(f).size)
    }
}
