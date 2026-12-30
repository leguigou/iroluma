package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlin.test.*

class BackupTest {
    private fun e(id: String, kind: MediaKind = MediaKind.DEVELOPED, at: Long = 1, source: String? = null, fav: Boolean = false, photo: Boolean = false, original: String? = null, lut: String? = null) =
        MediaEntry(id, "content://media/$id", at, if (photo) 0 else 5000, 100, 1080, 1440, kind, "soleil-200", LookAdjustments(lutId = lut), favorite = fav, sourceId = source, photo = photo, original = original, originalBytes = if (original != null) 40 else 0)
    private val library = Library(entries = listOf(
        e("o1", MediaKind.ORIGINAL, 1), e("d1", at = 2, source = "o1", fav = true), e("d2", at = 3, source = "o1"),
        e("o2", MediaKind.ORIGINAL, 4), e("p1", at = 5, photo = true, original = "content://media/raw"), e("i1", MediaKind.IMPORTED, 6, lut = "lut7"),
    ))
    private val recipe = Recipe("r1", "Été", "jade-400", LookAdjustments(intensity = .5f))
    private val settings = AppSettings(recipes = listOf(recipe), luts = listOf(LutRef("lut7", "Nuit"), LutRef("lut8", "Jour")), favoriteProfiles = setOf("super-8"), haptics = false)
    private fun plan(c: BackupChoice) = Backup.plan(9, "0.1", settings, library, c)

    @Test fun everythingGoesWithItsOriginals() {
        val m = plan(BackupChoice(projects = BackupScope.ALL))
        assertEquals(listOf("o1", "d1", "d2", "o2", "p1", "i1"), m.items.map { it.entry.id })
        assertEquals("projets/0005.jpg", m.items[4].file); assertEquals("projets/0005-original.jpg", m.items[4].originalFile)
        assertEquals(640, m.bytes)
        assertEquals(MediaKind.ORIGINAL, m.items.last().entry.kind)
    }

    @Test fun withoutOriginalsNoTakeIsLost() {
        val m = plan(BackupChoice(projects = BackupScope.ALL, originals = false))
        assertEquals(listOf("d1", "d2", "o2", "p1", "i1"), m.items.map { it.entry.id }, "seul l'original déjà développé reste")
        assertTrue(m.items.all { it.originalFile == null })
    }

    @Test fun favoritesBringTheirFamily() {
        assertEquals(listOf("o1", "d1", "d2"), plan(BackupChoice(projects = BackupScope.FAVORITES)).items.map { it.entry.id })
        assertEquals(listOf("d1", "d2"), Backup.plan(9, "", settings, library, "d2", false).items.map { it.entry.id })
    }

    @Test fun onlyWhatWasChosenTravels() {
        val prefs = plan(BackupChoice(collection = false))
        assertTrue(prefs.preferences!!.recipes.isEmpty() && prefs.preferences.luts.isEmpty() && prefs.collection == null && prefs.luts.isEmpty())
        val works = plan(BackupChoice(false, false, BackupScope.ALL))
        assertNull(works.preferences); assertEquals(listOf("lut7"), works.luts.map { it.id }, "la LUT d'un projet part avec lui")
    }

    @Test fun textRoundTripAndForeignFiles() {
        val m = plan(BackupChoice(projects = BackupScope.ALL))
        assertEquals(m, BackupManifest.read(BackupManifest.write(m)))
        assertNull(BackupManifest.read("{}")); assertNull(BackupManifest.read("pas du JSON")); assertNull(BackupManifest.read(RecipeFile.write(recipe, null)))
        val next = BackupManifest.write(m.copy(version = 2)); assertNull(BackupManifest.read(next)); assertTrue(BackupManifest.newer(next)); assertFalse(BackupManifest.newer(BackupManifest.write(m)))
    }

    @Test fun aLutNeverEscapesItsFolder() {
        val m = plan(BackupChoice()).copy(luts = listOf(LutRef("../../settings", "x"), LutRef("lut7", "Nuit")))
        assertEquals(listOf("lut7"), BackupManifest.read(BackupManifest.write(m))!!.luts.map { it.id })
    }

    @Test fun unknownSettingMeansNewerNotDamaged() {
        val t = BackupManifest.write(plan(BackupChoice())).replace("\"GRAIN\"", "\"INVENTÉ\"")
        assertNull(BackupManifest.read(t)); assertTrue(BackupManifest.newer(t))
    }

    @Test fun mergeAddsAndNeverReplaces() {
        val c = plan(BackupChoice()).collection!!
        assertEquals(settings, Backup.merge(settings, c) { "n$it" }, "deux restaurations n'ajoutent rien")
        val changed = settings.copy(recipes = listOf(recipe.copy(name = "Été bis")), luts = emptyList(), favoriteProfiles = setOf("jade-400"))
        val s = Backup.merge(changed, c.copy(bodies = listOf("illisible"))) { "n$it" }
        assertEquals(listOf("r1" to "Été bis", "n0" to "Été"), s.recipes.map { it.id to it.name })
        assertEquals(2, s.luts.size); assertEquals(setOf("jade-400", "super-8"), s.favoriteProfiles); assertTrue(s.bodies.isEmpty())
    }

    @Test fun preferencesKeepWhatBelongsToThisPhone() {
        val here = AppSettings(recipes = listOf(recipe), capture = CaptureConfig(lensId = "3"), lastShot = LastShot(zoom = 2f))
        val s = Backup.prefer(here, settings.copy(capture = CaptureConfig(lensId = "0", fps = 30), recipes = emptyList(), recipeId = "absente", watermark = false))
        assertFalse(s.haptics); assertEquals(30, s.capture.fps); assertEquals("3", s.capture.lensId); assertEquals(2f, s.lastShot.zoom)
        assertEquals(listOf(recipe), s.recipes); assertNull(s.recipeId)
    }

    @Test fun restoringTwiceAddsNothingAndCollisionsKeepTheirLinks() {
        val m = plan(BackupChoice(projects = BackupScope.ALL))
        assertTrue(Backup.missing(m, Library(entries = m.items.map { it.entry })) { "n$it" }.isEmpty())
        assertEquals(6, Backup.missing(m, Library()) { "n$it" }.size)
        // « o1 » désigne une autre prise sur ce téléphone : la sienne change de nom, et ses développements la suivent.
        val add = Backup.missing(m, Library(entries = listOf(e("o1", MediaKind.ORIGINAL, 99)))) { "n$it" }
        assertEquals("n0", add[0].entry.id); assertEquals(listOf("n0", "n0"), add.filter { it.entry.sourceId != null }.map { it.entry.sourceId })
        // Reprise : l'original est déjà là, seul le développement manque.
        assertEquals("o1", Backup.missing(m, Library(entries = m.items.filter { it.entry.id != "d1" }.map { it.entry })) { "n$it" }.single().entry.sourceId)
    }
}

class DevelopJobTest {
    private fun e(id: String, kind: MediaKind, source: String? = null) = MediaEntry(id, "u:$id", 0, 1000, 1, 10, 10, kind, sourceId = source)
    private fun j(id: String, source: String, drop: Boolean = false) = DevelopJob(id, source, "soleil-200", dropOriginal = drop)
    private val l = Library(entries = listOf(e("o", MediaKind.ORIGINAL), e("i", MediaKind.IMPORTED)), jobs = listOf(j("a", "o", true), j("b", "o"), j("c", "i", true)))

    @Test fun originalLeavesOnlyOnceNobodyNeedsIt() {
        val (one, none) = l.finished("a", e("d1", MediaKind.DEVELOPED, "o"))
        assertNull(none, "une autre demande attend cet original"); assertTrue(one.job("b")!!.dropOriginal)
        val (two, gone) = one.finished("b", e("d2", MediaKind.DEVELOPED, "o"))
        assertEquals("o", gone); assertEquals(listOf("c"), two.jobs.map { it.id }); assertEquals(4, two.entries.size)
        assertNull(two.finished("c", e("d3", MediaKind.DEVELOPED, "i")).second, "une vidéo importée ne s'efface jamais")
        assertNull(Library(entries = l.entries, jobs = listOf(j("z", "o"))).finished("z", e("d", MediaKind.DEVELOPED, "o")).second)
    }

    @Test fun aRequestIsNotRetriedForever() {
        var x = l
        repeat(DevelopJob.MAX_TRIES - 1) { x = x.started("a").reopened(); assertFalse(x.job("a")!!.stopped) }
        x = x.started("a").reopened()
        assertTrue(x.job("a")!!.stopped); assertFalse(x.job("b")!!.stopped)
        assertEquals(listOf("c"), x.copy(entries = listOf(e("i", MediaKind.IMPORTED))).reopened().jobs.map { it.id })
    }

    @Test fun spareOriginalsAreThoseAlreadyDeveloped() {
        val d = Library(entries = l.entries + e("d", MediaKind.DEVELOPED, "o") + e("o2", MediaKind.ORIGINAL) + e("p", MediaKind.DEVELOPED).copy(photo = true, original = "u:raw"))
        assertEquals(listOf("o", "p"), d.spareOriginals.map { it.id })
        assertEquals(listOf("p"), d.copy(jobs = listOf(j("a", "o"))).spareOriginals.map { it.id })
    }

    @Test fun olderLibraryStillReads() {
        val old = IrolumaJson.decodeFromString(Library.serializer(), """{"version":1,"entries":[{"id":"m1","uri":"u","createdAt":1,"durationMs":1,"sizeBytes":1,"width":1,"height":1,"kind":"ORIGINAL","pending":true}]}""")
        assertTrue(old.entries.single().pending && old.jobs.isEmpty())
        val again = IrolumaJson.decodeFromString(Library.serializer(), IrolumaJson.encodeToString(Library.serializer(), l)); assertEquals(l, again)
    }
}
