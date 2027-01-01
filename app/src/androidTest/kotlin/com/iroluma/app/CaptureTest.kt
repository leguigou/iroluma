package com.iroluma.app

import android.Manifest
import android.graphics.Bitmap
import android.media.*
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.Corner
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.LookResolver
import com.iroluma.core.look.Overlay
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import com.iroluma.core.model.*
import com.iroluma.ui.state.AppModel
import java.io.File
import kotlin.math.abs
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Chaîne complète sur appareil ou émulateur : la vraie caméra, le vrai moteur GPU, un vrai fichier.
 * Les images extraites sont déposées dans le dossier de sortie du test pour contrôle visuel.
 */
@RunWith(AndroidJUnit4::class)
class CaptureTest {
    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as IrolumaApplication
    private val out = File(app.getExternalFilesDir(null), "capture").apply { mkdirs() }

    private fun save(b: Bitmap, name: String) = File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun screenshot(name: String) = instrumentation.uiAutomation.takeScreenshot()?.let { save(it.copy(Bitmap.Config.ARGB_8888, false), name) }

    private fun <T> run(limit: Long = 150_000, block: suspend CoroutineScope.(AppModel) -> T): T = ActivityScenario.launch(MainActivity::class.java).use {
        runBlocking { withTimeout(limit) { val m = app.model.await(); withContext(Dispatchers.Main) { m.platform.purchases.run { if (!state.value.premium) toggleForDevelopment() }; block(m) } } }
    }

    private suspend fun AppModel.ready(profile: String, format: AspectFormat, save: SaveMode = SaveMode.EFFECTS, overlay: Overlay = Overlay()): EngineState {
        platform.settings.update { AppSettings(profileId = profile, capture = CaptureConfig(format = format, resolution = VideoResolution.HD720), saveMode = save, overlay = overlay) }
        engine.first { it.status == EngineStatus.RUNNING && it.active.format == format && it.active.rawVideo == (save == SaveMode.BOTH) && it.output != null }
        lit()
        return engine.value
    }

    /** L'émulateur met parfois plus d'une seconde par image : attendre une vraie image, et échouer si elle ne vient jamais. */
    private suspend fun AppModel.lit() {
        // Après une réouverture, l'écran montre encore la dernière image de la session précédente, avec l'ancienne pellicule.
        delay(1100); var fresh = 0f
        withTimeoutOrNull(40_000) { while (fresh < 3) { delay(1000); fresh += camera.diagnostics.value.previewFps } } ?: fail("aucune nouvelle image en 40 s")
        repeat(80) { delay(500); findPreview(app.platform)?.bitmap?.let { if (mean(it).sum() > 20) { delay(1500); return } } }
        fail("viseur noir après 40 s")
    }

    private suspend fun AppModel.film(seconds: Int): MediaEntry {
        val before = library.value.map { it.id }.toSet()
        shooting.shutter()
        engine.first { it.recording is RecordingState.Active && (it.recording as RecordingState.Active).elapsedMs > seconds * 1000 }
        shooting.finish()
        return library.first { l -> l.any { it.id !in before } }.first { it.id !in before }
    }

    private fun <T> read(e: MediaEntry, block: (MediaMetadataRetriever) -> T): T { val r = MediaMetadataRetriever(); try { r.setDataSource(app, Uri.parse(e.uri)); return block(r) } finally { r.release() } }

    private fun check(e: MediaEntry, ratio: Float, name: String, audio: Boolean = true): Bitmap {
        val x = MediaExtractor().apply { setDataSource(app, Uri.parse(e.uri), null) }
        val mimes = (0 until x.trackCount).map { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!! }; x.release()
        assertTrue(mimes.any { it.startsWith("video/") }, "piste vidéo : $mimes")
        if (audio) assertTrue(mimes.any { it.startsWith("audio/") }, "piste audio : $mimes")
        return read(e) { r ->
            assertTrue(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() > 1500)
            val f = assertNotNull(r.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST)); save(f, name)
            assertEquals(ratio, f.width.toFloat() / f.height, ratio * .03f, "format de $name : ${f.width}×${f.height}")
            assertEquals(e.width to e.height, f.width to f.height, "dimensions annoncées pour $name")
            assertTrue(mean(f).sum() > 20, "$name est noire")
            f
        }
    }

    /** Date incrustée : prouve aussi l'orientation des effets dans le fichier (en bas à gauche). */
    @Test fun dateStampIsUpright(): Unit = run { m ->
        m.ready("original", AspectFormat.R3_4)
        m.platform.settings.update { it.copy(overlay = com.iroluma.core.look.Overlay(com.iroluma.core.look.DisplayStyle.CINE, date = true, time = true, corner = com.iroluma.core.look.Corner.BOTTOM_LEFT, direction = com.iroluma.core.look.Direction.HORIZONTAL)) }; delay(1500)
        orangeAtBottomLeft(check(m.film(2), .75f, "video-date"), "fichier")
    }

    /** Caméra avant, image en miroir : la date se lit à l'endroit et à sa place, dans le viseur comme dans le fichier. */
    @Test fun dateReadsForwardsOnTheFrontCamera(): Unit = run { m ->
        try {
            m.ready("original", AspectFormat.R3_4)
            m.platform.settings.update { it.copy(overlay = com.iroluma.core.look.Overlay(com.iroluma.core.look.DisplayStyle.CINE, date = true, time = true, corner = com.iroluma.core.look.Corner.BOTTOM_LEFT, direction = com.iroluma.core.look.Direction.HORIZONTAL)) }
            m.shooting.switchCamera(); m.engine.first { it.active.facing == LensFacing.FRONT && it.status == EngineStatus.RUNNING && it.output != null }; m.lit()
            assertTrue(m.engine.value.active.mirrorSelfie); screenshot("ecran-date-avant")
            val seen = assertNotNull(findPreview(app.platform)?.bitmap); save(seen, "viseur-date-avant"); orangeAtBottomLeft(seen, "viseur")
            orangeAtBottomLeft(check(m.film(2), .75f, "video-date-avant"), "fichier")
        } finally { m.capture { it.copy(facing = LensFacing.BACK) } }
    }

    /** Lisible, la date commence par une apostrophe, haute et étroite : à gauche, il y a donc moins d'encre en bas qu'en haut. */
    private fun orangeAtBottomLeft(b: Bitmap, where: String) {
        val f = b.copy(Bitmap.Config.ARGB_8888, false)
        fun orange(x: Int, y: Int): Boolean { val c = f.getPixel(x, y); return (c shr 16 and 255) > 200 && (c and 255) < 120 && (c shr 8 and 255) in 60..190 }
        fun count(x0: Float, y0: Float): Int = (0 until f.height / 8 step 2).sumOf { y -> (0 until f.width / 2 step 2).count { x -> orange((x0 * f.width).toInt() + x, (y0 * f.height).toInt() + y) } }
        val good = count(0f, .875f); assertTrue(good > 60 && good > count(.5f, 0f) * 3 && good > count(.5f, .875f) * 3, "$where : date absente ou mal placée : $good")
        val ys = (f.height * 7 / 8 until f.height); val points = ys.flatMap { y -> (0 until f.width / 2).filter { orange(it, y) }.map { it to y } }
        val left = points.minOf { it.first }; val top = points.minOf { it.second }; val bottom = points.maxOf { it.second }; val mark = points.filter { it.first < left + f.width * .01f }
        assertTrue(mark.count { it.second > (top + bottom) / 2 } < mark.size / 5, "$where : la date ne commence pas par son apostrophe, elle est retournée")
    }

    private fun mean(b: Bitmap): FloatArray {
        val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true); val m = FloatArray(3)
        for (y in 0 until 24) for (x in 0 until 24) { val c = s.getPixel(x, y); m[0] += (c shr 16 and 255) / 576f; m[1] += (c shr 8 and 255) / 576f; m[2] += (c and 255) / 576f }
        return m
    }

    /** Ressemblance entre le rouge et le vert d'une image, de −1 à 1. */
    private fun alike(b: Bitmap): Float {
        val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 48, 64, true); val px = IntArray(48 * 64); s.getPixels(px, 0, 48, 0, 0, 48, 64)
        val r = px.map { (it shr 16 and 255).toFloat() }; val g = px.map { (it shr 8 and 255).toFloat() }; val mr = r.average().toFloat(); val mg = g.average().toFloat()
        var rg = 0f; var rr = 0f; var gg = 0f; for (i in px.indices) { val x = r[i] - mr; val y = g[i] - mg; rg += x * y; rr += x * x; gg += y * y }
        return rg / kotlin.math.sqrt(rr * gg).coerceAtLeast(1f)
    }

    /** Le viseur et le fichier montrent-ils la même chose ? La caméra avant de l'émulateur tremble exprès : si la caméra arrière simulée est tombée en panne, on l'écrit au lieu de comparer deux instants différents. */
    private suspend fun AppModel.same(seen: Bitmap, file: Bitmap, name: String, mean: Float = 8f, p95: Float = 12f, live: Boolean = true) {
        if (engine.value.active.facing == LensFacing.FRONT) return File(out, "correspondance.txt").appendText("$name : NON COMPARÉ, la caméra arrière simulée ne répond plus\n")
        // Le viseur revu plusieurs fois après la prise montre ce qui bouge dans la pièce.
        val scene = if (live) List(4) { delay(700); findPreview(app.platform)?.bitmap }.filterNotNull() else emptyList()
        Likeness.check(seen, file, name, out, mean = mean, p95 = p95, scene = scene)
    }
    private fun Bitmap.grey() = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).drawBitmap(copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) }) }

    @Test fun recordsDevelopedVideo(): Unit = run { m ->
        m.ready("mono-1600", AspectFormat.R3_4); screenshot("ecran-mono")
        val f = check(m.film(3), .75f, "video-mono")
        // Le noir et blanc prouve que l'effet est dans le fichier, pas seulement à l'écran.
        val c = mean(f); assertTrue(abs(c[0] - c[1]) < 4 && abs(c[1] - c[2]) < 4, "couleur résiduelle ${c.toList()}")
    }

    @Test fun previewMatchesFile(): Unit = run(300_000) { m ->
        m.ready("sakura-100", AspectFormat.R1_1); screenshot("ecran-sakura")
        val view = assertNotNull(findPreview(app.platform)); val before = assertNotNull(view.bitmap)
        val f = check(m.film(2), 1f, "video-sakura"); save(before, "viseur-sakura")
        m.same(before, f, "vidéo sakura-100 1:1")
        // Les autres formats, avec d'autres couleurs : le fichier suit toujours le viseur.
        for ((film, format, ratio) in listOf(Triple("night-800", AspectFormat.R9_16, 9f / 16), Triple("jade-400", AspectFormat.R3_4, .75f))) {
            m.ready(film, format); val seen = assertNotNull(findPreview(app.platform)?.bitmap); save(seen, "viseur-$film")
            m.same(seen, check(m.film(2), ratio, "video-$film"), "vidéo $film")
        }
    }

    /** Le viseur optique affiche de vraies mesures et ne laisse rien dans l'image filmée. */
    @Test fun finderReadsTheCameraAndStaysOutOfTheFile(): Unit = run(300_000) { m ->
        try {
            m.ready("original", AspectFormat.R3_4); val plain = assertNotNull(findPreview(app.platform)?.bitmap)
            assertNull(m.camera.reading.value.shutterNs, "rien n'est lu sans viseur")
            m.platform.settings.update { it.copy(finder = com.iroluma.core.look.Finder.AUTOFOCUS_94) }
            val r = m.camera.reading.first { it.shutterNs != null && it.light != null }; File(out, "mesures.txt").writeText("$r")
            assertTrue(r.shutterNs!! in 1_000..2_000_000_000, "pose $r")
            // La scène de l'émulateur bouge un peu : le posemètre doit rendre plusieurs mesures, pas une valeur figée au départ.
            val lights = mutableListOf<Float>(); withTimeoutOrNull(12_000) { m.camera.reading.first { x -> x.light?.let { if (it !in lights) lights += it }; lights.size > 3 } }
            File(out, "mesures.txt").appendText("\nlumière $lights"); assertTrue(lights.size > 1 && lights.all { it in -6f..3f }, "posemètre $lights"); delay(1000); screenshot("ecran-viseur-94")
            m.same(plain, check(m.film(2), .75f, "video-viseur-94"), "vidéo avec viseur 94")
            m.platform.settings.update { it.copy(finder = com.iroluma.core.look.Finder.RANGEFINDER_84) }; delay(1000); screenshot("ecran-viseur-84")
        } finally { m.platform.settings.update { it.copy(finder = com.iroluma.core.look.Finder.NONE) } }
        m.camera.reading.first { it.shutterNs == null && it.light == null }; Unit
    }

    @Test fun keepsOriginalThenDevelopsIt(): Unit = run(300_000) { m ->
        m.ready("mono-80", AspectFormat.R3_4, SaveMode.BOTH)
        // Le viseur garde le noir et blanc pendant que le fichier reste en couleur.
        val seen = assertNotNull(findPreview(app.platform)?.bitmap); val v = mean(seen); assertTrue(v.sum() > 20 && abs(v[0] - v[2]) < 4, "viseur sans effet ${v.toList()}")
        val original = m.film(3); val raw = check(original, .75f, "video-originale"); assertEquals(MediaKind.ORIGINAL, original.kind)
        val o = mean(raw); assertTrue(abs(o[0] - o[2]) > 6, "original développé ${o.toList()}")
        val dev = combine(m.library, m.platform.exporter.state) { l, x ->
            assertFalse(x is ExportState.Failed, "développement abandonné"); l.firstOrNull { it.sourceId == original.id }
        }.filterNotNull().first()
        val late = check(dev, .75f, "video-developpee"); m.same(seen, late, "développement mono-80"); m.same(raw.grey(), late.grey(), "cadrage du développement", mean = 60f, p95 = 120f, live = false)
        val c = mean(late); assertTrue(abs(c[0] - c[2]) < 4, "développement sans effet ${c.toList()}")
        // Publier l'original : une copie signée en haut à gauche, même image, même son, et rien de plus dans la planche.
        assertFalse(original.isSigned); assertEquals(Corner.TOP_LEFT, original.room); assertTrue(dev.isSigned)
        val count = m.library.value.size; val look = LookResolver.resolve(m.content.profile(Content.ORIGINAL), LookAdjustments(), watermark = true).copy(markAt = Corner.TOP_LEFT)
        val uri = assertNotNull(m.platform.signedCopy(original, look) {}, "copie signée")
        val signed = check(original.copy(uri = uri), .75f, "video-signee"); m.same(raw.grey(), signed.grey(), "cadrage de la copie signée", mean = 60f, p95 = 120f, live = false); assertEquals(count, m.library.value.size)
        fun gap(x: Float, y: Float): Float { val u = signed.width / 1000f; var sum = 0f; var n = 0
            for (i in 0 until 230 step 3) for (j in 0 until 43 step 3) { val px = ((x + i) * u).toInt(); val py = ((y + j) * u).toInt(); sum += abs(android.graphics.Color.green(signed.getPixel(px, py)) - android.graphics.Color.green(raw.getPixel(px, py))); n++ }
            return sum / n }
        assertTrue(gap(30f, 30f) > gap(400f, 30f) + 8, "signature absente : ${gap(30f, 30f)} contre ${gap(400f, 30f)}")
        // Les couleurs se jugent au viseur sans pellicule : l'encodeur de l'émulateur annonce mal l'étendue des noirs et des blancs de l'original.
        m.ready("original", AspectFormat.R3_4, SaveMode.BOTH); m.same(assertNotNull(findPreview(app.platform)?.bitmap), signed, "copie signée")
    }

    /** Le même réglage donne une image debout ou large selon l'écran, et le zoom survit au quart de tour. */
    @Test fun formatFollowsTheScreen(): Unit = run { m ->
        m.ready("super-8", AspectFormat.R9_16); m.camera.setZoom(1.5f); check(m.film(2), 9 / 16f, "video-super8-debout")
        app.platform.currentActivity()!!.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        m.engine.first { it.status == EngineStatus.RUNNING && it.active.format == AspectFormat.R16_9 && it.output != null }
        m.lit(); screenshot("ecran-super8-large"); assertEquals(1.5f.coerceIn(m.engine.value.capabilities.zoomMin, m.engine.value.capabilities.zoomMax), m.engine.value.zoom, .01f)
        check(m.film(2), 16 / 9f, "video-super8-large"); Unit
    }

    private fun folder(u: Uri) = app.contentResolver.query(u, arrayOf("relative_path"), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }

    /** Suspendue, la prise ne s'allonge pas ; reprise, elle continue dans le même fichier. */
    @Test fun pausedTimeIsNotInTheFile(): Unit = run { m ->
        // Avec les témoins d'origine : le compteur écrit dans l'image s'arrête aussi.
        m.ready("soleil-200", AspectFormat.R3_4, overlay = AppSettings().overlay); val before = m.library.value.map { it.id }.toSet()
        fun take() = m.engine.value.recording as RecordingState.Active
        val start = android.os.SystemClock.elapsedRealtime()
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > 2000 } == true }
        m.shooting.shutter(); assertTrue(take().paused); val filmed = android.os.SystemClock.elapsedRealtime() - start
        // L'encodeur logiciel de l'émulateur finit d'abord d'écrire ce qui précède la pause. Ensuite, plus rien n'avance.
        val seen = mutableListOf(take().elapsedMs)
        while (seen.size < 25 && (seen.size < 4 || seen.takeLast(4).distinct().size > 1)) { delay(1000); seen += take().elapsedMs }
        val held = seen.last(); assertTrue(held <= filmed + 300, "la pause est comptée : $filmed ms filmées, compteur $seen")
        screenshot("ecran-pause"); delay(5000); assertTrue(take().paused); assertEquals(held, take().elapsedMs, "le compteur avance en pause : $seen")
        val again = android.os.SystemClock.elapsedRealtime()
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > held + 2000 } == true }
        val total = take().elapsedMs; m.shooting.finish()
        // Le compteur suit l'encodeur, en retard de plusieurs secondes sur l'émulateur : la borne haute est le temps filmé à la montre, sans la pause.
        val clock = filmed + android.os.SystemClock.elapsedRealtime() - again
        val e = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }
        assertEquals("DCIM/IROLUMA/", folder(Uri.parse(e.uri)))
        val file = read(e) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() }
        // La durée annoncée prête à la dernière image celle de la précédente : 33 ms sur un téléphone, près de deux secondes sur l'émulateur.
        // Une pause comptée décalerait les images et le son eux-mêmes : c'est leur dernier instant qui fait foi.
        val last = lastSample(e)
        assertTrue(file >= total - 1500 && last <= clock + 500, "fichier de $file ms, dernier échantillon à $last ms ; compteur $total, $clock ms filmées à la montre, pause exclue ; compteur à la pause $held, ${gaps(e)}"); check(e, .75f, "video-pause"); Unit
    }

    /** Instant du dernier échantillon écrit, image ou son. */
    private fun lastSample(e: MediaEntry): Long {
        val x = android.media.MediaExtractor()
        try {
            x.setDataSource(app, Uri.parse(e.uri), null); assertTrue(x.trackCount > 0); repeat(x.trackCount) { x.selectTrack(it) }
            return generateSequence { x.sampleTime.takeIf { it >= 0 }?.also { x.advance() } }.max() / 1000
        } finally { x.release() }
    }

    /** Les plus grands écarts entre deux images : une pause comptée se voit à son instant, un émulateur lent partout. */
    private fun gaps(e: MediaEntry): String {
        val x = android.media.MediaExtractor()
        try {
            x.setDataSource(app, Uri.parse(e.uri), null)
            x.selectTrack((0 until x.trackCount).first { x.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)!!.startsWith("video/") })
            val at = generateSequence { x.sampleTime.takeIf { it >= 0 }?.also { x.advance() } }.map { it / 1000 }.toList().sorted()
            return "${at.size} images, la dernière à ${at.lastOrNull()} ms, écarts " + at.zipWithNext { a, b -> b - a to a }.sortedByDescending { it.first }.take(4).joinToString { (d, a) -> "$d ms à $a" }
        } finally { x.release() }
    }

    /** Changer de caméra pendant une pause : un seul fichier, les deux vues dedans, droites et de même taille. */
    @Test fun cameraSwitchedDuringAPauseStaysInOneFile(): Unit = run { m ->
        m.ready("original", AspectFormat.R9_16); val before = m.library.value.map { it.id }.toSet()
        fun take() = m.engine.value.recording as RecordingState.Active
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > 2500 } == true }
        m.shooting.shutter(); delay(3000); val held = take().elapsedMs
        m.shooting.switchCamera(); m.engine.first { it.active.facing == LensFacing.FRONT && it.status == EngineStatus.RUNNING }
        assertTrue(take().paused); m.lit(); screenshot("ecran-pause-avant")
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > held + 3000 } == true }; m.shooting.finish()
        val e = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }; delay(1500)
        assertEquals(before.size + 1, m.library.value.size, "un seul fichier")
        check(e, .5625f, "video-deux-cameras")
        read(e) { r ->
            val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val a = assertNotNull(r.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST)); val b = assertNotNull(r.getFrameAtTime((length - 700) * 1000, MediaMetadataRetriever.OPTION_CLOSEST))
            save(a, "camera-arriere"); save(b, "camera-avant"); assertEquals(a.width to a.height, b.width to b.height)
            assertTrue(mean(a).zip(mean(b)).sumOf { (x, y) -> abs(x - y).toDouble() } > 12, "même vue avant et après : ${mean(a).toList()} ${mean(b).toList()}")
        }
    }

    /** Ultra grand-angle vu comme une caméra à part : le zoom passe de l'une à l'autre, jamais pendant que ça filme. */
    @Test fun zoomingOutChangesLens(): Unit = run { m ->
        val engine = m.camera as com.iroluma.engine.camera.AndroidCameraEngine; engine.pretendWide = true
        try {
            m.ready("original", AspectFormat.R9_16); m.camera.setZoom(1f)
            m.capture { it.copy(mirrorSelfie = !it.mirrorSelfie) }; m.engine.first { it.capabilities.zoomMin == .5f && it.status == EngineStatus.RUNNING }; m.lit()
            val before = m.library.value.map { it.id }.toSet()
            m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > 2500 } == true }
            assertEquals(1f, m.engine.value.capabilities.zoomMin, "pas de changement d'objectif pendant la prise")
            m.camera.setZoom(.5f); assertEquals(1f, m.engine.value.zoom)
            m.shooting.shutter(); delay(3000); val held = (m.engine.value.recording as RecordingState.Active).elapsedMs
            assertEquals(.5f, m.engine.value.capabilities.zoomMin)
            m.camera.setZoom(.5f); m.engine.first { it.status == EngineStatus.RUNNING }; m.lit(); assertEquals(.5f, m.engine.value.zoom, .01f); screenshot("ecran-ultra-grand-angle")
            m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > held + 3000 } == true }; m.shooting.finish()
            val e = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }; delay(1500)
            check(e, .5625f, "video-deux-objectifs")
            read(e) { r ->
                val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                val a = assertNotNull(r.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST)); val b = assertNotNull(r.getFrameAtTime((length - 700) * 1000, MediaMetadataRetriever.OPTION_CLOSEST))
                assertTrue(mean(a).zip(mean(b)).sumOf { (x, y) -> abs(x - y).toDouble() } > 12, "même vue aux deux zooms")
            }
            m.camera.setZoom(1f); m.engine.first { it.status == EngineStatus.RUNNING && it.zoom == 1f }; m.lit()
        } finally { engine.pretendWide = false; m.camera.setZoom(1f); m.capture { it.copy(mirrorSelfie = !it.mirrorSelfie) } }
    }

    /** En 4:3, les deux caméras de l'émulateur n'ont pas la même taille : le refus garde la prise, qui reprend et se termine. */
    @Test fun mismatchedCameraKeepsTheTake(): Unit = run { m ->
        m.ready("original", AspectFormat.R3_4); val before = m.library.value.map { it.id }.toSet()
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > 2500 } == true }
        m.shooting.shutter(); delay(3000); val held = (m.engine.value.recording as RecordingState.Active).elapsedMs
        val facing = m.engine.value.active.facing
        m.shooting.switchCamera(); delay(4000); m.engine.first { it.status == EngineStatus.RUNNING }; m.lit(); screenshot("ecran-refus")
        // La même prise, toujours suspendue : pas une caméra relancée après avoir clos le fichier.
        assertTrue((m.engine.value.recording as? RecordingState.Active)?.paused == true, "la prise n'a pas survécu au refus : ${m.engine.value.recording}")
        assertEquals(facing, m.engine.value.active.facing); assertEquals(before, m.library.value.map { it.id }.toSet(), "fichier clos par le refus")
        assertEquals(m.engine.value.active.facing, m.settings.value!!.capture.facing, "réglage et caméra en désaccord")
        m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > held + 3000 } == true }; m.shooting.finish()
        check(m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }, .75f, "video-refus")
    }

    /** Les deux voies de lecture reçoivent de vraies images de la caméra, y compris après une prise. */
    @Test fun scannerReceivesTheCameraImage(): Unit = run { m ->
        m.ready("vhs-1995", AspectFormat.R3_4); m.film(2)
        m.codes.scan(true); screenshot("ecran-qr")
        val s = m.camera.diagnostics.first { it.scan.camera.images > 2 && it.scan.screen.images > 2 }.scan
        for (p in listOf(s.camera, s.screen)) assertTrue(p.light - p.dark > 60 && minOf(p.width, p.height) > 400, "image vide : $s")
        // Le viseur au repos relit lui aussi l'image affichée.
        m.codes.scan(false); assertTrue(m.camera.diagnostics.first { it.scan.screen.images in 1..2 }.scan.screen.light > 60)
    }

    /** Quitter l'application pendant une prise garde ce qui a été filmé. */
    @Test fun leavingTheAppKeepsTheTake() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            runBlocking { withTimeout(150_000) {
                val m = app.model.await()
                val before = withContext(Dispatchers.Main) {
                    m.ready("soleil-200", AspectFormat.R3_4); val b = m.library.value.map { it.id }.toSet()
                    m.shooting.shutter(); m.engine.first { (it.recording as? RecordingState.Active)?.let { r -> r.elapsedMs > 2500 } == true }; b
                }
                sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                val e = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }
                assertEquals(RecordingState.Idle, m.engine.value.recording); check(e, .75f, "video-interrompue")
            } }
        }
    }

    /** Instantané : bord blanc. Photobooth : quatre poses, une seule photo. La vidéo revient ensuite toute seule. */
    @Test fun instantFilmMakesAPaperSheet(): Unit = run { m ->
        m.ready("soleil-200", AspectFormat.R3_4, overlay = com.iroluma.core.look.Overlay(date = true, time = true)); m.loadPrint("instant-camera"); screenshot("ecran-instant")
        // Un flash forcé ne doit pas empêcher la photo.
        if (m.engine.value.capabilities.flash) { m.shooting.nextLight(); m.shooting.nextLight(); assertEquals(FlashMode.ON, m.settings.value!!.flash) }
        m.sheet("photo-instant", 1, PrintLayout.of(PrintFrame.INSTANT, 3f, 4f).ratio)
        // La photo finie s'affiche d'elle-même ; fermée, elle rejoint la miniature et rend le viseur aux doigts.
        m.reveal.fresh.first { it?.open == true && it.out }; screenshot("ecran-resultat")
        m.reveal.close(); m.reveal.fresh.first { it == null }
        // Glisser dans le bord blanc, sous l'image, change de pellicule sans changer de cadre.
        val view = assertNotNull(findPreview(app.platform)); val at = IntArray(2); view.getLocationOnScreen(at)
        val y = at[1] + view.height + view.height / 12
        val swiped = withContext(Dispatchers.IO) { swipe(at[0] + view.width * .8f, at[0] + view.width * .2f, y.toFloat()) }
        if (withTimeoutOrNull(20_000) { m.settings.first { it!!.profileId != "instant-camera" } } == null) {
            screenshot("ecran-glissement"); fail("glissement sans effet à y=$y, image ${at.toList()} ${view.width}×${view.height}, envoyé : $swiped, ${m.engine.value.recording}")
        }
        // Le cadre reste avec la nouvelle pellicule, et se met de côté en vidéo.
        assertEquals("instant-camera", m.settings.value!!.frameId)
        m.films.selectFilm(m.content.profile("soleil-200")); m.shooting.setMode(CaptureMode.VIDEO)
        m.engine.first { it.status == EngineStatus.RUNNING && it.active.mode == CaptureMode.VIDEO && it.output != null }
        m.lit(); assertTrue(m.film(2).durationMs > 1000)
    }

    /** Cadre et pellicule séparés : le papier de l'Instant Camera, les gris de Mono. Le kaléidoscope se pose lui aussi sur n'importe quelle pellicule. */
    @Test fun aFrameKeepsTheChosenFilm(): Unit = run { m ->
        m.ready("mono-80", AspectFormat.R3_4); m.films.selectFrame(m.content.profile("instant-camera"))
        m.engine.first { it.status == EngineStatus.RUNNING && it.active.mode == CaptureMode.PHOTO && it.output != null && it.recording == RecordingState.Idle }; m.lit(); screenshot("ecran-cadre-mono")
        val b = m.sheet("photo-cadre-mono", 1, PrintLayout.of(PrintFrame.INSTANT, 3f, 4f).ratio)
        val (r, g, bl) = mean(Bitmap.createBitmap(b, b.width / 4, b.height / 4, b.width / 2, b.height / 3)).toList()
        assertTrue(maxOf(r, g, bl) - minOf(r, g, bl) < 12f, "image en couleur : $r $g $bl"); assertTrue(g < 250f, "image vide")
        m.library.value.maxBy { it.createdAt }.let { assertEquals("mono-80" to "instant-camera", it.profileId to it.frameId) }
        m.films.selectFrame(m.content.profile("kaleido")); assertEquals("mono-80", m.settings.first { it!!.frameId == "kaleido" }!!.profileId); assertTrue(m.films.look.first { it?.print?.frame == PrintFrame.KALEIDO }!!.effects.mirrors > 0f)
    }

    /** L'émulateur développe une photo en vingt-cinq secondes : quatre poses et leur feuille en demandent plus de cent vingt. */
    @Test fun boothMakesOneSheetFromFourPoses(): Unit = run(300_000) { m ->
        m.ready("soleil-200", AspectFormat.R3_4, overlay = com.iroluma.core.look.Overlay(date = true, time = true)); m.loadPrint("photobooth")
        m.sheet("photo-photobooth", 4, PrintLayout.of(PrintFrame.BOOTH, 3f, 4f).ratio); screenshot("ecran-photobooth")
    }

    /** Une pellicule du moment, telle que le téléphone la garde : sa carte, ses deux poses, une seule photo. */
    @Test fun seasonFilmFillsItsCard(): Unit = run(300_000) { m ->
        val folder = com.iroluma.engine.media.PrintLab.artFolder(app).apply { mkdirs() }; val name = "ab".repeat(32) + ".png"
        // La vraie liste du site ne doit pas remplacer celle de l'essai : ce dossier empêche de l'écrire.
        val lock = File(folder, "films.json.part").apply { mkdirs() }; val list = File(folder, "films.json"); val art = File(folder, name)
        try {
            Bitmap.createBitmap(600, 1000, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.rgb(200, 30, 20)); for (y in 50 until 850) for (x in 50 until 550) if (y !in 440 until 460) setPixel(x, y, 0)
            }.let { b -> art.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            list.writeText("""{"schema":1,"files":{"$name":${art.length()}},"films":[{"from":"2020-01-01","until":"2099-12-31","film":{"schema":1,"id":"ev-essai","name":"Essai","speed":"","description":{"values":{"en":"x"}},
                "cartridge":{"base":"#8E1B1B","ink":"#F5E6C8"},"look":{},"cards":[{"shape":"R4_3","width":600,"height":1000,"art":{"values":{"en":"$name"}},"cells":[{"x":48,"y":48,"w":504,"h":394},{"x":48,"y":458,"w":504,"h":394}]}]}}]}""")
            m.ready("soleil-200", AspectFormat.R3_4); m.platform.seasons.load(); assertTrue(m.contents.first { it.available("ev-essai") }.season("ev-essai") != null)
            m.loadPrint("ev-essai"); assertEquals(AspectFormat.R4_3, m.engine.value.active.format); screenshot("ecran-carte")
            val b = m.sheet("photo-carte", 2, .6f, paper = false)
            for ((x, y) in listOf(360 to 20, 20 to 600, 360 to 540, 360 to 1150)) b.getPixel(x, y).let { assertTrue(android.graphics.Color.red(it) > 180 && android.graphics.Color.green(it) < 60, "bord $x,$y ${Integer.toHexString(it)}") }
            for (y in listOf(290, 780)) b.getPixel(360, y).let { assertTrue(!(android.graphics.Color.red(it) in 190..210 && android.graphics.Color.green(it) in 20..40), "photo absente en $y") }
        } finally { m.films.selectFilm(m.content.profile("soleil-200")); lock.deleteRecursively(); list.delete(); art.delete() }
    }

    /** Deux prises réunies en une photo en relief : même format que le viseur, sans papier, et rien d'éteint. */
    @Test fun stereoJoinsTwoViews(): Unit = run(300_000) { m ->
        m.ready("soleil-200", AspectFormat.R3_4); m.loadPrint("stereo-3d")
        val eye = m.engine.value.active.facing; val b = m.sheet("photo-stereo", 2, .75f, paper = false)
        val c = mean(b); assertTrue(c.all { it > 8 }, "un œil manque ${c.toList()}")
        // Les deux yeux voient la même scène, sauf si la caméra simulée est tombée en panne entre les deux prises et que l'autre a pris le relais.
        val same = alike(b)
        if (m.engine.value.active.facing == eye) assertTrue(same > .85f, "les deux vues ne se correspondent pas : $same")
        else File(out, "correspondance.txt").appendText("photo-stereo : NON COMPARÉ, la caméra simulée a changé entre les deux prises ($same)\n")
    }

    /** La photo se construit pendant que la caméra tourne, puis se range seule ; le viseur reprend. */
    @Test fun slitScanFillsThePictureLineByLine(): Unit = run(300_000) { m ->
        m.ready("soleil-200", AspectFormat.R3_4); m.loadPrint("slit-scan")
        val before = m.library.value.map { it.id }.toSet(); m.shooting.shutter()
        val half = m.camera.slit.first { it != null && it > .3f }!!; assertTrue(half < 1f); screenshot("ecran-slit-scan")
        val e = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }; assertTrue(e.photo)
        val b = assertNotNull(app.contentResolver.openInputStream(Uri.parse(e.uri)).use { android.graphics.BitmapFactory.decodeStream(it) })
        save(Bitmap.createScaledBitmap(b, 720, 960, true), "photo-slit-scan"); assertEquals(.75f, b.width.toFloat() / b.height, .02f, "${b.width}×${b.height}")
        // Chaque bande a reçu son image : aucune n'est restée noire.
        for (i in 0 until 10) { val band = Bitmap.createBitmap(b, 0, b.height * i / 10, b.width, b.height / 10); assertTrue(mean(band).sum() > 20, "bande $i vide") }
        assertNull(m.camera.slit.first { it == null }); m.engine.first { it.status == EngineStatus.RUNNING && it.recording == RecordingState.Idle }; m.lit()
    }

    /** Un vrai toucher, passé par le système ; chaque point attend que l'application l'ait reçu. @return faux si l'un d'eux est refusé */
    private fun swipe(x0: Float, x1: Float, y: Float): Boolean {
        val t = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, x: Float): Boolean {
            val e = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), action, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
            return instrumentation.uiAutomation.injectInputEvent(e, true).also { e.recycle() }
        }
        var ok = send(android.view.MotionEvent.ACTION_DOWN, x0)
        for (i in 1..8) ok = send(android.view.MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 8) && ok
        return send(android.view.MotionEvent.ACTION_UP, x1) && ok
    }

    private suspend fun AppModel.loadPrint(id: String) {
        films.selectFilm(content.profile(id))
        engine.first { it.status == EngineStatus.RUNNING && it.active.mode == CaptureMode.PHOTO && it.output != null && it.recording == RecordingState.Idle }; lit()
    }

    private suspend fun AppModel.sheet(name: String, shots: Int, ratio: Float, paper: Boolean = true): Bitmap {
        val before = library.value.map { it.id }.toSet()
        repeat(shots) { i ->
            // Un appui pendant une relance de la caméra est ignoré : le viseur doit être vivant.
            engine.first { it.status == EngineStatus.RUNNING && it.recording == RecordingState.Idle }
            shooting.shutter(); assertTrue(engine.value.recording != RecordingState.Idle, "$name : pose ${i + 1} ignorée, ${engine.value}")
            if (i < shots - 1) { engine.first { it.poses.size == i + 1 && it.recording == RecordingState.Idle }; assertEquals(before, library.value.map { it.id }.toSet(), "pose rangée seule") }
        }
        val e = library.first { l -> l.any { it.id !in before } }.first { it.id !in before }
        engine.first { it.poses.isEmpty() && it.recording == RecordingState.Idle }
        val b = assertNotNull(app.contentResolver.openInputStream(Uri.parse(e.uri)).use { android.graphics.BitmapFactory.decodeStream(it) })
        assertEquals(ratio, b.width.toFloat() / b.height, .02f, "$name ${b.width}×${b.height}")
        if (paper) b.getPixel(b.width / 2, 4).let { assertTrue(android.graphics.Color.red(it) > 225 && android.graphics.Color.blue(it) > 210, "$name : bord ${Integer.toHexString(it)}") }
        return Bitmap.createScaledBitmap(b, 720, 720 * b.height / b.width, true).also { save(it, name) }
    }

    /** Mode photo : une vraie image fixe, plus grande que la vidéo, droite et développée ; puis retour au film. */
    @Test fun takesDevelopedPhoto(): Unit = run { m ->
        m.ready("mono-1600", AspectFormat.R3_4, SaveMode.BOTH)
        m.shooting.setMode(CaptureMode.PHOTO)
        m.engine.first { it.status == EngineStatus.RUNNING && it.active.mode == CaptureMode.PHOTO && it.output != null }
        // Sans témoins, rien n'est lu. Avec eux, la photo relève la mise au point pour son échelle, mais pas la lumière.
        delay(1000); assertEquals(com.iroluma.core.camera.CameraReading(), m.camera.reading.value)
        val plain = m.settings.value!!.overlay; m.platform.settings.update { it.copy(overlay = plain.copy(indicators = com.iroluma.core.look.Indicators.VIDEO)) }
        val r = m.camera.reading.first { it.shutterNs != null }; File(out, "distance.txt").writeText("$r")
        assertNull(r.light); assertTrue(r.distance?.at.let { it == null || it in 0f..1f }, "distance $r"); delay(2000); screenshot("ecran-distance")
        m.platform.settings.update { it.copy(overlay = plain) }
        m.lit(); screenshot("ecran-photo")
        val seen = assertNotNull(findPreview(app.platform)?.bitmap); val before = m.library.value.map { it.id }.toSet()
        m.shooting.shutter()
        val shot = m.library.first { l -> l.any { it.id !in before } }.first { it.id !in before }
        assertTrue(shot.photo); assertEquals("DCIM/IROLUMA/", folder(Uri.parse(shot.uri)))
        // L'original est rangé avec les autres prises du téléphone.
        val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val original = app.contentResolver.query(images, arrayOf("_id"), "_display_name LIKE 'IROLUMA_%_ORIGINAL.jpg'", null, "_id DESC")!!.use { assertTrue(it.moveToFirst(), "original absent"); android.content.ContentUris.withAppendedId(images, it.getLong(0)) }
        assertEquals("DCIM/Camera/", folder(original))
        fun open(kind: MediaKind) = (if (kind == MediaKind.ORIGINAL) shot.copy(uri = original.toString()) else shot).let { e ->
            val b = assertNotNull(app.contentResolver.openInputStream(Uri.parse(e.uri)).use { android.graphics.BitmapFactory.decodeStream(it) })
            assertEquals(e.width to e.height, b.width to b.height); assertEquals(.75f, b.width.toFloat() / b.height, .02f, "${b.width}×${b.height}")
            save(Bitmap.createScaledBitmap(b, 720, 960, true), "photo-" + kind.name.lowercase()); b
        }
        // La photo dit d'où elle vient, et redonne sa recette ; l'original n'a pas de pellicule.
        assertEquals("mono-1600", com.iroluma.core.data.RecipeCode.parse(Recipes.read(app, Uri.parse(shot.uri)))?.filmId)
        app.contentResolver.openInputStream(original)!!.use { androidx.exifinterface.media.ExifInterface(it) }.let { assertTrue(it.getAttribute("Software")!!.startsWith("IROLUMA")); assertNull(it.getAttribute("UserComment")) }
        val dev = open(MediaKind.DEVELOPED); val raw = open(MediaKind.ORIGINAL)
        val c = mean(dev); assertTrue(c.sum() > 20 && abs(c[0] - c[2]) < 4, "photo non développée ${c.toList()}")
        val o = mean(raw); assertTrue(abs(o[0] - o[2]) > 6, "original développé ${o.toList()}")
        save(seen, "viseur-photo"); m.same(seen, dev, "photo mono-1600", mean = 10f, p95 = 16f)
        // La plus petite taille annoncée par la caméra est bien celle qu'elle prépare.
        val sizes = m.engine.value.capabilities.photoSizes; val full = m.engine.value.still
        File(out, "tailles-photo.txt").writeText("$sizes\n$full")
        if (sizes.size > 1) {
            m.capture { it.copy(photoMegapixels = sizes.first().megapixels) }
            val less = m.engine.first { it.status == EngineStatus.RUNNING && it.still != null && it.still != full }.still!!
            assertTrue(less.megapixels <= sizes.first().megapixels, "$less pour ${sizes.first()}"); m.capture { it.copy(photoMegapixels = CaptureConfig.PHOTO_MAX) }
        }
        m.shooting.setMode(CaptureMode.VIDEO)
        m.engine.first { it.status == EngineStatus.RUNNING && it.active.mode == CaptureMode.VIDEO && it.output != null }
        m.lit(); assertTrue(m.film(2).durationMs > 1000)
    }

    private fun findPreview(p: AndroidPlatform): androidx.camera.view.PreviewView? {
        val root = p.currentActivity()?.window?.decorView ?: return null
        fun find(v: android.view.View): androidx.camera.view.PreviewView? = when (v) {
            is androidx.camera.view.PreviewView -> v
            is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        return find(root)
    }
}
