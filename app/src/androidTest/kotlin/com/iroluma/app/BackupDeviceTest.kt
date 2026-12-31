package com.iroluma.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iroluma.core.data.*
import com.iroluma.core.look.LookAdjustments
import com.iroluma.engine.camera.AndroidCameraEngine
import com.iroluma.engine.media.PhotoLab
import com.iroluma.ui.Backups
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.*

/** Sauvegarde et reprise avec la vraie galerie d'Android. */
@RunWith(AndroidJUnit4::class)
class BackupDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as IrolumaApplication
    private fun bytes(uri: String) = app.contentResolver.openInputStream(Uri.parse(uri))!!.use { it.readBytes() }
    private fun picture(color: Int) = Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(color); drawCircle(300f, 400f, 120f, Paint().apply { this.color = Color.WHITE }) } }
    private suspend fun video(file: File, ms: Long) { val png = File(app.cacheDir, "fixe.png"); png.outputStream().use { picture(0xFF406080.toInt()).compress(Bitmap.CompressFormat.PNG, 100, it) }; still(app, png, file, ms); png.delete() }

    /** Écrire l'archive, effacer les fichiers, restaurer : la galerie retrouve les mêmes octets. */
    @Test fun galleryComesBackFromTheArchive(): Unit = runBlocking {
        val at = 1_600_000_000_000L; val mp4 = File(app.cacheDir, "essai.mp4"); video(mp4, 1500)
        val clip = app.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "essai.mp4"); put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, AndroidCameraEngine.FOLDER) })!!
        app.contentResolver.openOutputStream(clip)!!.use { o -> mp4.inputStream().use { it.copyTo(o) } }; mp4.delete()
        val photo = PhotoLab.save(app, picture(0xFF804020.toInt()), at, false, null); val raw = PhotoLab.save(app, picture(0xFF208040.toInt()), at, true, null)
        val before = Library(entries = listOf(
            MediaEntry("v", clip.toString(), at, 1500, 0, 720, 960, MediaKind.DEVELOPED, "jade-400", LookAdjustments(intensity = .5f)),
            MediaEntry("p", photo.uri, at + 1, 0, 0, 720, 960, MediaKind.DEVELOPED, "soleil-200", photo = true, original = raw.uri),
            MediaEntry("gone", "content://media/external/video/media/999999999", at + 2, 1, 0, 1, 1, MediaKind.DEVELOPED),
        ))
        val was = listOf(clip.toString(), photo.uri, raw.uri).map(::bytes)
        val file = File(app.cacheDir, "essai.iroluma"); var shared: Uri? = null
        val vault = AndroidBackupVault(app, { File(app.cacheDir, "$it.cube") }, { Uri.fromFile(file) }, { null }) { shared = it }
        val plan = Backup.plan(at, "essai", AppSettings(), before, BackupChoice(projects = BackupScope.ALL)); val made = mutableListOf<String>()
        try {
            var last = 0f; assertEquals(BackupResult(BackupEnd.DONE, 2, 1), vault.save(plan, "x") { last = it }); assertEquals(1f, last)
            for (u in listOf(clip.toString(), photo.uri, raw.uri)) app.contentResolver.delete(Uri.parse(u), null, null)
            val read = assertIs<BackupRead.Ok>(vault.read(Uri.fromFile(file).toString())); assertTrue(read.complete)
            val back = mutableListOf<MediaEntry>()
            assertEquals(BackupResult(BackupEnd.DONE, 2, 0), vault.restore(Uri.fromFile(file).toString(), Backup.missing(read.manifest, Library()) { "n$it" }, read.manifest.luts, {}) { back += it; made += it.uri; it.original?.let(made::add) })
            assertContentEquals(was[0], bytes(back[0].uri), "vidéo"); assertContentEquals(was[1], bytes(back[1].uri), "photo"); assertContentEquals(was[2], bytes(back[1].original!!), "original de la photo")
            assertEquals(was[0].size.toLong(), back[0].sizeBytes); assertEquals(.5f, back[0].adjustments!!.intensity)
            app.contentResolver.query(Uri.parse(back[0].uri), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.IS_PENDING), null, null, null)!!.use { assertTrue(it.moveToFirst()); assertEquals(AndroidCameraEngine.FOLDER + "/", it.getString(0)); assertEquals(0, it.getInt(1), "visible dans la galerie") }
            // Le fichier préparé pour l'autre téléphone se rouvre comme une sauvegarde, pas comme une recette.
            assertEquals(BackupEnd.DONE, vault.send(plan.copy(items = emptyList()), "essai-envoi.iroluma") {}.end)
            val link = assertNotNull(Recipes.fromIntent(app, Intent(Intent.ACTION_VIEW).setDataAndType(shared, "application/octet-stream"))); assertEquals(Backups.PREFIX + shared, link)
            assertIs<BackupRead.Ok>(vault.read(shared.toString()))
        } finally { made.forEach { app.contentResolver.delete(Uri.parse(it), null, null) }; file.delete(); File(app.cacheDir, "share/essai-envoi.iroluma").delete() }
    }

    /**
     * La demande est bien sur le téléphone, et pas seulement en mémoire. Avec `-e leave true`, elle y reste : le script de la CI
     * ferme ensuite l'application en plein développement, la rouvre et attend la vidéo.
     */
    @Test fun aRequestedDevelopmentIsWritten(): Unit = runBlocking {
        val leave = InstrumentationRegistry.getArguments().getString("leave") == "true"; val file = File(app.filesDir, "reprise.mp4"); video(file, if (leave) LONG else 1000)
        val entry = MediaEntry("reprise", Uri.fromFile(file).toString(), 1_600_000_000_000, if (leave) LONG else 1000, file.length(), 720, 960, MediaKind.ORIGINAL, "super-8")
        val media = app.platform.media
        media.edit { it.copy(entries = it.entries.filter { e -> e.id != entry.id } + entry, jobs = listOf(DevelopJob("j-reprise", entry.id, "super-8", LookAdjustments(intensity = .7f)))) }
        val stored = IrolumaJson.decodeFromString(Library.serializer(), File(app.filesDir, "library.json").readText())
        assertEquals(media.library.first(), stored); assertEquals(.7f, stored.job("j-reprise")!!.adjustments.intensity)
        if (!leave) { media.edit { l -> l.copy(entries = l.entries.filter { it.id != entry.id }, jobs = emptyList()) }; file.delete() }
    }

    /** L'émulateur développe environ une image par seconde : assez long pour être coupé au milieu, assez court pour finir. */
    private companion object { const val LONG = 5000L }
}
