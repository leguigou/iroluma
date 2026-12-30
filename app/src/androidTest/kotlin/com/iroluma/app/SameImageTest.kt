@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.iroluma.app

import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES30.*
import android.view.Surface
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import com.iroluma.core.render.Framing
import com.iroluma.engine.gl.*
import com.iroluma.engine.media.AndroidExportEngine
import com.iroluma.engine.media.PhotoLab
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.*

/** Vidéo faite d'une image fixe. */
internal suspend fun still(app: android.content.Context, image: File, to: File, ms: Long) = withContext(Dispatchers.Main) {
    val done = CompletableDeferred<Unit>()
    Transformer.Builder(app).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(object : Transformer.Listener {
        override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { done.completeExceptionally(exportException) }
    }).build().start(EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(image)).setImageDurationMs(ms).build()).setFrameRate(24).build(), to.path)
    withTimeout(90_000) { done.await() }
}

/**
 * Un seul moteur, une seule image : la même mire suit le chemin du viseur, de la photo et du développement différé.
 * On compare les fichiers produits, relus depuis la galerie, à ce que montre le viseur. L'enregistrement en direct se vérifie
 * avec la vraie caméra, dans [CaptureTest].
 */
@RunWith(AndroidJUnit4::class)
class SameImageTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as IrolumaApplication
    private val out = File(app.getExternalFilesDir(null), "capture").apply { mkdirs() }
    private val content = runBlocking { app.model.await().content }
    private val takenAt = 577_717_980_000L

    /** Paysage dissymétrique : hautes lumières pour les halos, aplats pour les couleurs, repères aux quatre coins pour le cadrage. */
    private fun chart(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b).apply { scale(w / 720f, h / 960f) }; val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(x: Float, y: Float, x1: Float, y1: Float, color: Int) { p.color = color; c.drawRect(x, y, x1, y1, p) }
        p.shader = LinearGradient(0f, 0f, 0f, 560f, 0xFF5F95C4.toInt(), 0xFFF2DDBB.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 720f, 560f, p); p.shader = null
        box(0f, 560f, 720f, 960f, 0xFF3C4A38.toInt()); p.color = 0xFFFFFDF5.toInt(); c.drawCircle(500f, 230f, 62f, p); c.drawCircle(150f, 700f, 26f, p)
        intArrayOf(0xFFB83A2C, 0xFFE0A93A, 0xFF3E8A55, 0xFF2F62A8, 0xFFE9E4DA, 0xFF1B1A19).forEachIndexed { i, v -> box(60f + i * 100, 780f, 150f + i * 100, 870f, v) }
        box(90f, 330f, 250f, 640f, 0xFF7A4A34.toInt()); box(120f, 380f, 160f, 430f, 0xFFFFE9A8.toInt()); box(420f, 470f, 660f, 640f, 0xFF8C5A6E.toInt())
        box(20f, 20f, 60f, 34f, 0xFFFFFFFF.toInt()); box(20f, 20f, 34f, 60f, 0xFFFFFFFF.toInt()); box(640f, 930f, 700f, 940f, 0xFFD03020.toInt()); box(660f, 40f, 690f, 70f, 0xFF20242C.toInt())
    }
    private fun intArrayOf(vararg v: Long) = kotlin.IntArray(v.size) { v[it].toInt() }

    /** Ce que montre le viseur : une surface de caméra, le réglage de qualité du direct, une image rendue par le moteur. */
    private fun viewfinder(source: Bitmap, look: ResolvedLook, timeNs: Long, w: Int = source.width, h: Int = source.height): Bitmap {
        val egl = Egl()
        try {
            val r = FilmRenderer(external = true, LookSlot().apply { setNow(look) }).apply { stampTimeMs = takenAt }; val target = r.Target()
            val tex = FilmRenderer.texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL_CLAMP_TO_EDGE); val m = FloatArray(16)
            val st = SurfaceTexture(tex).apply { setDefaultBufferSize(source.width, source.height) }
            val surface = Surface(st); surface.lockCanvas(null).let { it.drawBitmap(source, 0f, 0f, null); surface.unlockCanvasAndPost(it) }
            var tries = 0; do { Thread.sleep(100); st.updateTexImage() } while (st.timestamp == 0L && ++tries < 50)
            st.getTransformMatrix(m)
            val image = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            val fbo = kotlin.IntArray(1); glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0)
            r.draw(target, tex, m, framebuffer = fbo[0], width = w, height = h, timeNs = timeNs, bypass = false); assertEquals(GL_NO_ERROR, glGetError(), "erreur GL")
            glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); val px = ByteBuffer.allocateDirect(w * h * 4); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px); px.position(0)
            target.release(); r.release(); surface.release(); st.release()
            val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(px) }
            return Bitmap.createBitmap(raw, 0, 0, w, h, Matrix().apply { setScale(1f, -1f) }, false)
        } finally { egl.release() }
    }

    private fun beside(a: Bitmap, b: Bitmap, name: String) {
        val h = 480; val s = Bitmap.createBitmap(a.width * h / a.height + b.width * h / b.height + 8, h, Bitmap.Config.ARGB_8888); val c = Canvas(s); val p = Paint(Paint.FILTER_BITMAP_FLAG); var x = 0
        for (i in listOf(a, b)) { val w = i.width * h / i.height; c.drawBitmap(i, null, Rect(x, 0, x + w, h), p); x += w + 8 }
        File(out, "meme-image-$name.jpg").outputStream().use { s.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    /** Tous les écarts sont relevés avant d'échouer : une seule passe suffit pour savoir quelles pellicules corriger. */
    private class Report { val errors = ArrayList<String>(); fun of(block: () -> Unit) { try { block() } catch (e: AssertionError) { errors += e.message.orEmpty() } }; fun end() = assertTrue(errors.isEmpty(), errors.joinToString("\n")) }

    /** Chaque pellicule, au format du viseur puis en photo deux fois plus grande, enregistrée et relue. */
    @Test fun everyFilmGivesTheSamePhotoAsTheViewfinder() {
        val small = chart(720, 960); val large = chart(1440, 1920); val report = Report(); val t = 2_050_000_000L
        for (film in content.profiles) {
            val look = LookResolver.resolve(film, LookAdjustments(), overlay = Overlay(date = true).on(film), watermark = true)
            val seen = viewfinder(small, look, t); val shot = PhotoLab.save(app, PhotoLab.develop(large, look, t, takenAt), takenAt, false, null); val uri = Uri.parse(shot.uri)
            try {
                val file = app.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }!!
                beside(seen, file, "photo-${film.id}"); report.of { Likeness.check(seen, file, "photo ${film.id}", out, alike = .95f, mean = 4f, p95 = 9f) }
            } finally { app.contentResolver.delete(uri, null, null) }
        }
        report.end()
    }

    /** Une vidéo d'origine développée plus tard, relue : même pellicule, même objectif, mêmes incrustations, même recadrage. */
    @Test fun lateDevelopmentGivesTheSameVideoAsTheViewfinder() = runBlocking {
        val png = File(app.cacheDir, "mire.png"); val original = File(app.cacheDir, "mire.mp4"); val report = Report()
        chart(720, 960).let { b -> png.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        still(app, png, original, 1500)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); val exporter = AndroidExportEngine.create(app, scope)
        fun frame(open: (MediaMetadataRetriever) -> Unit) = MediaMetadataRetriever().run { try { open(this); assertNotNull(getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST)).copy(Bitmap.Config.ARGB_8888, false) } finally { release() } }
        val raw = frame { it.setDataSource(original.path) }
        val written = Overlay(DisplayStyle.CAMCORDER, date = true, captions = listOf(Caption("NICE 87", Spot(.5f, .15f), .6f)), border = FilmBorder(BorderKind.SUPER8, .5f, BorderColor.AMBER))
        val cases = listOf(Triple("soleil-200", written, null), Triple("night-800", Overlay(), AspectFormat.R1_1), Triple("vhs-1995", Overlay(), null), Triple("peephole", Overlay(), null), Triple("mono-80", Overlay(), AspectFormat.R9_16))
        try {
            for ((id, overlay, format) in cases) {
                val film = content.profile(id); val look = LookResolver.resolve(film, LookAdjustments(), lens = content.optics(LensChoice(if (id == "night-800") "vintage-28" else "classic-35")), overlay = overlay.on(film), watermark = true)
                exporter.start(ExportRequest(MediaEntry("mire-$id", Uri.fromFile(original).toString(), takenAt, 1500, original.length(), raw.width, raw.height, MediaKind.ORIGINAL), look, format))
                val entry = assertIs<ExportState.Done>(withTimeout(120_000) { exporter.results.first() }, "développement de $id").entry
                try {
                    val file = frame { it.setDataSource(app, Uri.parse(entry.uri)) }
                    // Le viseur recadre d'abord : la pellicule, la date et la bordure suivent le cadre final.
                    val size = format?.let { Framing.outputSize(raw.width, raw.height, it) }; val cut = if (size == null) raw else crop(raw, size.width.toFloat() / size.height)
                    val seen = viewfinder(cut, look, 1_000_000_000L); beside(seen, file, "developpement-$id")
                    report.of { Likeness.check(seen, file, "développement $id", out, alike = .92f, mean = 6f, p95 = 12f) }
                } finally { app.contentResolver.delete(Uri.parse(entry.uri), null, null) }
            }
        } finally { scope.cancel(); original.delete(); png.delete() }
        report.end()
    }

    private fun crop(b: Bitmap, ratio: Float): Bitmap {
        val w = minOf(b.width, (b.height * ratio).toInt()) / 2 * 2; val h = minOf(b.height, (b.width / ratio).toInt()) / 2 * 2
        return Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h)
    }

    /** L'outil de comparaison doit voir un miroir, un décalage, un recadrage et une couleur changée. Sinon il ne prouve rien. */
    @Test fun theComparisonNoticesDifferences() {
        val a = chart(720, 960); val w = a.width; val h = a.height
        fun refused(b: Bitmap, why: String) = assertFailsWith<AssertionError>(why) { Likeness.check(a, b, "contre-épreuve $why", File(out, "contre-epreuves").apply { mkdirs() }) }
        Likeness.check(a, Bitmap.createScaledBitmap(a, w * 3 / 2, h * 3 / 2, true), "agrandie", out, alike = .98f, mean = 2f, p95 = 5f)
        refused(Bitmap.createBitmap(a, 0, 0, w, h, Matrix().apply { setScale(-1f, 1f) }, false), "miroir")
        refused(Bitmap.createBitmap(a, 0, 0, w, h, Matrix().apply { setScale(1f, -1f) }, false), "retournée")
        refused(Bitmap.createBitmap(a, 36, 48, w - 72, h - 96), "recadrée de 10 %")
        refused(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(a, 30f, 0f, null) }, "décalée")
        val tint = Paint().apply { colorFilter = ColorMatrixColorFilter(floatArrayOf(1f, 0f, 0f, 0f, 25f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, -25f, 0f, 0f, 0f, 1f, 0f)) }
        refused(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(a, 0f, 0f, tint) }, "réchauffée")
        // Un écran qui change dans la pièce ne compte pas ; un cadrage faux autour de lui compte toujours.
        fun room(color: Int, dx: Float = 0f) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawBitmap(a, 0f, 0f, null); drawRect(w * .4f, h * .3f, w * .8f, h * .6f, Paint().apply { this.color = color }); if (dx != 0f) drawBitmap(it.copy(Bitmap.Config.ARGB_8888, false), dx, 0f, null) } }
        val seen = room(android.graphics.Color.RED); val later = listOf(room(android.graphics.Color.BLUE)); val proofs = File(out, "contre-epreuves")
        assertFailsWith<AssertionError>("écran allumé") { Likeness.check(seen, room(android.graphics.Color.GREEN), "contre-épreuve écran", proofs) }
        Likeness.check(seen, room(android.graphics.Color.GREEN), "écran qui change", out, alike = .98f, mean = 2f, p95 = 5f, scene = later)
        assertFailsWith<AssertionError>("décalée autour d'un écran") { Likeness.check(seen, room(android.graphics.Color.GREEN, 30f), "contre-épreuve écran décalé", proofs, scene = later) }
    }
}
