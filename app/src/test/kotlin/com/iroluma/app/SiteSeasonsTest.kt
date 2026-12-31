package com.iroluma.app

import android.app.Application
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
    private var spoil: (String, ByteArray) -> ByteArray = { _, b -> b }
    private fun feed() = SiteSeasonFeed(folder, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined) { path ->
        asked += path; if (!online) throw IOException("hors ligne")
        (if (path == "films.json") list.toByteArray() else spoil(path, File("../site/assets/modeles", path.removePrefix("films/")).readBytes())).inputStream()
    }
    @AfterTest fun clean() { folder.deleteRecursively() }
    private fun ids(f: SiteSeasonFeed) = f.catalog.value.seasons.map { it.film.id }

    @Test fun picturesStayOnThePhone() = runBlocking {
        val f = feed(); f.load(); assertTrue(ids(f).isEmpty()); f.refresh("fr"); assertEquals(12, ids(f).size)
        assertEquals("films.json", asked.first()); assertEquals(25, asked.size, "la liste, puis deux dessins par pellicule : une seule langue")
        assertTrue(asked.none { "fr" == it || '?' in it }, "la demande ne dit rien du téléphone")
        asked.clear(); f.refresh("fr"); assertEquals(listOf("films.json"), asked, "rien n'est repris deux fois")
        // Sans réseau, au démarrage suivant, tout est là.
        online = false; val g = feed(); g.load(); assertEquals(12, ids(g).size); g.refresh("fr"); assertEquals(12, ids(g).size)
        online = true; asked.clear(); g.refresh("de"); assertTrue(asked.size in 2..25); assertEquals(12, ids(g).size)
    }

    @Test fun aSpoiledPictureOnlyHidesItsFilm() {
        val bad = DEMO_SEASONS.seasons.first().film.localized("en").art.first()
        spoil = { path, b -> if (path == "films/$bad") b.copyOf().also { it[200] = (it[200] + 1).toByte() } else b }
        val f = feed(); f.refresh("en"); assertEquals(11, ids(f).size); assertFalse(File(folder, bad).exists()); assertFalse("ev-christmas" in ids(f))
        spoil = { _, b -> b }; f.refresh("en"); assertEquals(12, ids(f).size)
    }

    /** Un film retiré : la liste le perd tout de suite, ses dessins un tour plus tard, son nom reste connu pour les anciennes images. */
    @Test fun withdrawnFilmsLeaveTheirName() {
        val f = feed(); f.refresh("en"); val full = folder.list()!!.count { it.endsWith(".webp") }; assertEquals(24, full)
        list = """{"schema":1,"films":[],"hidden":[],"files":{}}"""
        f.refresh("en"); assertTrue(ids(f).isEmpty()); assertEquals(24, folder.list()!!.count { it.endsWith(".webp") }); f.refresh("en"); assertEquals(0, folder.list()!!.count { it.endsWith(".webp") })
        assertTrue(f.past.value.any { it.id == "ev-midnight" && it.cards.isEmpty() && it.cartridge.art == null })
        // Une réponse étrange (portail Wi-Fi, panne) ne vide rien.
        list = File("../tools/films-exemple.json").readText(); f.refresh("en"); list = "<html>"; f.refresh("en"); assertEquals(12, ids(f).size)
    }
}
