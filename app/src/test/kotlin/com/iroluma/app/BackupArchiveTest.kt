package com.iroluma.app

import com.iroluma.core.data.*
import com.iroluma.core.look.LookAdjustments
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Test
import kotlin.random.Random
import kotlin.test.*

/** L'archive elle-même, octet par octet, sans téléphone. */
class BackupArchiveTest {
    private val files = mapOf("v:1" to Random(1).nextBytes(700_000), "p:2" to Random(2).nextBytes(90_000), "raw:2" to Random(3).nextBytes(120_000))
    private val library = Library(entries = listOf(
        MediaEntry("a", "v:1", 1, 5000, 3, 1080, 1440, MediaKind.DEVELOPED, "jade-400", LookAdjustments(lutId = "lut1")),
        MediaEntry("b", "p:2", 2, 0, 3, 3000, 4000, MediaKind.DEVELOPED, "jade-400", photo = true, original = "raw:2", originalBytes = 3),
        MediaEntry("c", "v:gone", 3, 5000, 3, 1080, 1440, MediaKind.DEVELOPED),
    ))
    private val settings = AppSettings(luts = listOf(LutRef("lut1", "Nuit")))
    private val plan = BackupArchive.measured(Backup.plan(9, "", settings, library, BackupChoice(projects = BackupScope.ALL))) { files[it]?.size?.toLong() }
    private val archive = ByteArrayOutputStream().also { BackupArchive.write(it, plan.first, { "LUT $it" }, { u -> ByteArrayInputStream(files[u]!!) }) { } }.toByteArray()

    private class Shelf(val broken: Boolean = false) {
        val stored = HashMap<String, ByteArray>(); val added = mutableListOf<MediaEntry>(); val luts = HashMap<String, String>()
        fun store(i: BackupItem, raw: Boolean, s: InputStream): Pair<String, Long> {
            if (broken) throw BackupArchive.WriteFailed(IOException("plein"))
            val b = s.readBytes(); val u = "new:" + (if (raw) "raw:" else "") + i.entry.id; stored[u] = b; return u to b.size.toLong()
        }
    }
    private fun restore(bytes: ByteArray, m: BackupManifest, items: List<BackupItem> = m.items, s: Shelf = Shelf()) = runBlocking { BackupArchive.restore(ByteArrayInputStream(bytes), items, m.luts, { i, t -> s.luts[i] = t }, s::store) { s.added += it } to s }
    private fun manifest(bytes: ByteArray) = assertIs<BackupRead.Ok>(BackupArchive.read(ByteArrayInputStream(bytes), bytes.size.toLong()))

    @Test fun everyByteComesBack() {
        assertEquals(1, plan.second, "la vidéo disparue est comptée"); val (m, complete) = manifest(archive); assertTrue(complete)
        assertTrue(m.items.all { it.entry.uri == "" && it.entry.original == null }, "les adresses de ce téléphone ne voyagent pas")
        val (n, s) = restore(archive, m); assertEquals(2, n)
        assertContentEquals(files["v:1"], s.stored["new:a"]); assertContentEquals(files["p:2"], s.stored["new:b"]); assertContentEquals(files["raw:2"], s.stored["new:raw:b"])
        assertEquals(library.entries[1].copy(uri = "new:b", sizeBytes = 90_000, original = "new:raw:b", originalBytes = 120_000), s.added[1]); assertEquals("LUT lut1", s.luts["lut1"])
    }

    @Test fun onlyWhatIsMissingIsWritten() {
        val m = manifest(archive).manifest; val (n, s) = restore(archive, m, m.items.drop(1)); assertEquals(1, n); assertEquals(setOf("new:b", "new:raw:b"), s.stored.keys)
        val (none, t) = restore(archive, m, emptyList()); assertEquals(0, none); assertTrue(t.stored.isEmpty()); assertEquals(1, t.luts.size)
    }

    @Test fun cutFileSaysSoAndGivesWhatItCan() {
        val cut = archive.copyOf(760_000); val (m, complete) = manifest(cut); assertFalse(complete)
        val (n, s) = restore(cut, m); assertEquals(1, n); assertEquals(listOf("a"), s.added.map { it.id })
    }

    @Test fun damagedBytesAreNotPresentedAsAVideo() {
        val bad = archive.copyOf(); bad[archive.size / 3] = (bad[archive.size / 3] + 1).toByte()
        val (n, s) = restore(bad, manifest(archive).manifest); assertEquals(0, n); assertTrue(s.added.isEmpty())
    }

    @Test fun fullPhoneStops() { assertFailsWith<BackupArchive.WriteFailed> { restore(archive, manifest(archive).manifest, s = Shelf(true)) } }

    @Test fun anythingElseIsRefused() {
        for (b in listOf(ByteArray(0), "PK pas un zip".encodeToByteArray(), Random(5).nextBytes(5000))) assertEquals(BackupRead.Unreadable, BackupArchive.read(ByteArrayInputStream(b), b.size.toLong()))
        val zip = ByteArrayOutputStream().also { java.util.zip.ZipOutputStream(it).use { z -> z.putNextEntry(java.util.zip.ZipEntry("photo.jpg")); z.write(1) } }.toByteArray()
        assertEquals(BackupRead.Unreadable, BackupArchive.read(ByteArrayInputStream(zip), 1))
        val next = ByteArrayOutputStream().also { java.util.zip.ZipOutputStream(it).use { z -> z.putNextEntry(java.util.zip.ZipEntry(BackupManifest.FILE)); z.write(BackupManifest.write(plan.first.copy(version = 9)).encodeToByteArray()) } }.toByteArray()
        assertEquals(BackupRead.Newer, BackupArchive.read(ByteArrayInputStream(next), next.size.toLong()))
    }
}
