package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.*

/** Pellicules du moment, lues dans un fichier écrit par le vrai serveur (tools/gen_site_films.py). */
class SeasonTest {
    private val root = File(System.getProperty("iroluma.root"))
    private val text = File(root, "tools/films-exemple.json").readText()
    private val catalog = SeasonCatalog.parse(text)!!
    private fun season(id: String) = catalog.seasons.first { it.film.id == id }

    @Test fun theServerAndTheAppAgree() {
        assertEquals(listOf("ev-christmas", "ev-midnight", "ev-kiss", "ev-new-year", "ev-ho-ho-ho", "ev-jungle", "ev-football", "ev-ski", "ev-spring", "ev-easter", "ev-summer", "ev-autumn", "ev-ocean-drive"), catalog.seasons.map { it.film.id }); assertEquals(setOf("jade-400"), catalog.hidden)
        assertEquals(listOf(4, 2, 4, 4, 4, 3, 3, 3, 4, 2, 4, 4, 2), catalog.seasons.map { it.film.cards.single().shots })
        for (s in catalog.seasons) { val c = s.film.cards.single(); assertEquals(PrintFrame.CARD, s.film.frame)
            val l = PrintLayout.of(c); assertEquals(c.cells.size, l.cells.size); assertEquals(c.width.toFloat() / c.height, l.ratio, .01f)
            for (f in s.film.art) assertTrue(File(root, "site/assets/modeles/$f").isFile, f)
            assertTrue(c.side in 600..2000 && c.width * c.scale <= 5601 && c.height * c.scale <= 5601, "${s.film.id} ${c.side}") }
    }

    /** L'anglais sert à toutes les langues qui n'ont pas la leur. */
    @Test fun eachLanguageGetsItsPictures() {
        val fr = season("ev-christmas").film.localized("fr"); val en = season("ev-christmas").film.localized("en"); val pt = season("ev-christmas").film.localized("pt")
        assertEquals("Noël", fr.name); assertEquals("Christmas", en.name); assertEquals("Christmas", pt.name); assertEquals(en.art, pt.art)
        assertEquals(2, fr.art.size); assertTrue(fr.art.none { it in en.art }); assertEquals(fr.art.toSet(), catalog.files(season("ev-christmas"), "fr"))
        assertEquals(season("ev-jungle").film.localized("ja").art, season("ev-jungle").film.localized("en").art)
        // Seuls les dessins anglais sont là : la pellicule se montre en anglais plutôt que pas du tout.
        val had = season("ev-christmas").film.having(en.art.toSet())!!; assertEquals(en.art, had.localized("fr").art); assertNull(season("ev-christmas").film.having(emptySet()))
    }

    /** Les dessins français d'origine portent leurs mots ; l'anglais et les autres langues ont les leurs. */
    @Test fun theSeasonsSpeakBothLanguages() {
        for ((id, en, fr) in listOf(Triple("football", "Soccer", "Foot"), Triple("spring", "Spring", "Printemps"), Triple("easter", "Easter", "Pâques"), Triple("summer", "Summer", "Été"), Triple("autumn", "Autumn", "Automne"))) {
            val f = season("ev-$id").film; assertEquals(en, f.localized("en").name); assertEquals(fr, f.localized("fr").name)
            assertNotEquals(f.localized("en").cartridge.art, f.localized("fr").cartridge.art, id); assertEquals(f.localized("en").art, f.localized("pt").art)
        }
        val ski = season("ev-ski").film; assertEquals(ski.localized("en").cartridge.art, ski.localized("fr").cartridge.art); assertNotEquals(ski.localized("en").cards, ski.localized("fr").cards)
    }

    @Test fun theTrialCodeIsNotAnotherCode() {
        val c = "a".repeat(27); assertEquals(c, TrialCode.parse(TrialCode.LINK + c)); assertEquals(c, TrialCode.parse(TrialCode.SCHEME + c + " "))
        for (bad in listOf(c, TrialCode.LINK + "court", UnlockCode.LINK + c, "https://ailleurs.example/t/#$c")) assertNull(TrialCode.parse(bad), bad)
        assertNull(UnlockCode.parse(TrialCode.LINK + c)); assertNull(SponsorKey.parse(TrialCode.LINK + c))
    }

    @Test fun daysIncludeTheLastOne() {
        val s = season("ev-midnight"); assertEquals(Day(2027, 10, 1) to Day(2027, 10, 31), s.from to s.until)
        assertFalse(s.on(Day(2027, 9, 30))); assertTrue(s.on(s.from)); assertTrue(s.on(s.until)); assertFalse(s.on(Day(2027, 11, 1)))
        assertEquals(1, s.left(s.until)); assertEquals(31, s.left(s.from)); assertEquals(1, Day(2028, 3, 1).number - Day(2028, 2, 29).number); assertEquals(1, Day(2028, 1, 1).number - Day(2027, 12, 31).number)
        for (bad in listOf("2027-13-01", "2027-1-1", "", "1999-01-01")) assertNull(Day.parse(bad), bad)
    }

    /** Une pellicule illisible n'emporte pas les autres ; un fichier illisible ne remplace pas la liste. */
    @Test fun whatIsUnreadableIsLeftOut() {
        for (bad in listOf("", "<html>", "[]", "{}", """{"schema":2,"films":[]}""", """{"schema":1}""")) assertNull(SeasonCatalog.parse(bad), bad)
        fun left(change: (String) -> String) = SeasonCatalog.parse(change(text))!!.seasons.size
        assertEquals(13, left { it }); assertEquals(12, left { it.replaceFirst("ev-christmas", "soleil-200") }); assertEquals(12, left { it.replaceFirst("ev-christmas", "../x") })
        assertEquals(12, left { it.replaceFirst("\"2027-12-31\"", "\"2020-12-31\"") }); assertEquals(12, left { it.replaceFirst("\"R4_3\"", "\"R7_7\"") })
        val art = season("ev-christmas").film.localized("en").art.first()
        assertEquals(12, left { it.replace(art, "../../secret.webp") }); assertEquals(12, left { it.replace(Regex("\"$art\":[0-9]+"), "\"$art\":99999999") })
        assertEquals(12, left { it.replaceFirst(Regex("\"width\":[0-9]+"), "\"width\":90000") }); assertEquals(12, left { it.replaceFirst(Regex("\"x\":[0-9.]+"), "\"x\":-900") })
        assertEquals(13, left { it.replaceFirst("\"schema\":1,\"films\"", "\"schema\":1,\"nouveau\":{},\"films\"") })
    }

    @Test fun endedFilmsGiveWayToOneThatStays() = runTest {
        val base = Content.load { File(root, "ui/src/commonMain/composeResources/files/$it").readText() }; val kiss = season("ev-kiss")
        val c = base.with(seasons = listOf(kiss), hidden = setOf("jade-400"), past = listOf(season("ev-midnight").film))
        assertEquals("ev-kiss", c.profiles.first().id); assertTrue(c.available("ev-kiss")); assertFalse(c.available("jade-400")); assertFalse(c.available("ev-midnight")); assertTrue(c.knows("ev-midnight")); assertFalse(c.knows("ev-inconnue"))
        assertTrue(c.available(c.fallback.id)); assertEquals("Midnight", c.profile("ev-midnight").name)
        assertFalse(base.with(emptyList(), base.profiles.map { it.id }.toSet(), emptyList()).profiles.isEmpty(), "tout masquer laisse de quoi filmer")
    }

    @Test fun lifetimeIsFarAway() = assertEquals(4_102_444_800_000L, FOREVER)
}
