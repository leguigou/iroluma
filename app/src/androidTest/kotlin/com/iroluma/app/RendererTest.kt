package com.iroluma.app

import android.opengl.GLES30.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iroluma.core.data.RecipeCode
import com.iroluma.core.look.*
import com.iroluma.core.model.LocalizedText
import com.iroluma.engine.gl.*
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.test.*
import org.junit.Test
import org.junit.runner.RunWith

/** Le GPU doit rendre exactement la couleur calculée par LutBaker, sur le pilote réel. */
@RunWith(AndroidJUnit4::class)
class RendererTest {
    @Test fun gpuMatchesComputedColours() {
        val egl = Egl()
        try {
            val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"),
                look = FilmLook(color = ColorLook(temperature = .2f, contrast = .3f, saturation = 1.2f, blackLift = .03f)))
            val look = LookResolver.resolve(profile, LookAdjustments())
            val slot = LookSlot().apply { setNow(look) }
            val renderer = FilmRenderer(external = false, slot); val target = renderer.Target()
            val colours = listOf(intArrayOf(200, 150, 120), intArrayOf(60, 90, 160), intArrayOf(128, 128, 128), intArrayOf(240, 235, 220), intArrayOf(0, 166, 0), intArrayOf(30, 28, 26))
            val out = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 64, 64, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            val fbo = IntArray(1); glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out, 0)
            for (c in colours) {
                val px = ByteBuffer.allocateDirect(64 * 64 * 4); repeat(64 * 64) { for (v in c) px.put(v.toByte()); px.put(-1) }; px.position(0)
                val src = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 64, 64, 0, GL_RGBA, GL_UNSIGNED_BYTE, px)
                renderer.draw(target, src, framebuffer = fbo[0], width = 64, height = 64, timeNs = 1_000_000_000L, bypass = false)
                assertEquals(GL_NO_ERROR, glGetError(), "erreur GL")
                val got = ByteBuffer.allocateDirect(4); glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, got)
                val want = FloatArray(3) { c[it] / 255f }.also { LutBaker.apply(look, it) }
                for (i in 0..2) assertTrue(abs((got[i].toInt() and 255) - want[i] * 255) < 6, "${c.toList()} : GPU ${List(3) { got[it].toInt() and 255 }}, attendu ${want.map { it * 255 }}")
            }
            target.release(); renderer.release()
        } finally { egl.release() }
    }

    /** Chaque effet d'objectif passe sur le pilote réel, et la signature ne touche que son coin. */
    @Test fun lensesRenderAndSignatureStaysInItsCorner() {
        val egl = Egl()
        try {
            val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
            val w = 480; val h = 640
            val px = ByteBuffer.allocateDirect(w * h * 4); repeat(w * h) { repeat(3) { px.put(90) }; px.put(-1) }; px.position(0)
            val src = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, px)
            val out = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            val fbo = IntArray(1); glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out, 0)
            val slot = LookSlot(); val renderer = FilmRenderer(external = false, slot); val target = renderer.Target()
            fun render(lens: LensLook, mark: Boolean): ByteArray {
                slot.setNow(LookResolver.resolve(profile, LookAdjustments(), lens = lens, watermark = mark))
                renderer.draw(target, src, framebuffer = fbo[0], width = w, height = h, timeNs = 1_000_000_000L, bypass = false)
                assertEquals(GL_NO_ERROR, glGetError(), "erreur GL")
                val b = ByteBuffer.allocateDirect(w * h * 4); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b); return ByteArray(w * h * 4).also(b::get)
            }
            val all = LensLook(crop = 1.2f, distortion = .3f, edgeBlur = 1f, swirl = 1f, streak = 1f, mist = 1f, contrast = .3f, star = 1f, bokeh = 1f, miniature = 1f, prism = 1f, night = 1f)
            render(all, false)
            val marked = render(LensLook(), true)
            var bright = 0; var red = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = (y * w + x) * 4; val r = marked[i].toInt() and 255; val g = marked[i + 1].toInt() and 255
                val corner = x > w * .7f && y < h * .1f
                if (!corner) assertTrue(abs(r - 90) < 5, "pixel $x,$y modifié : $r")
                if (corner && g > 180) bright++; if (corner && r > 160 && g < 90) red++
            }
            // Pourtour du logo : l'ombre peut l'assombrir, rien ne doit l'éclaircir (liseré vu au build 21).
            val left = (w * .74f).toInt(); val right = (w * .97f).toInt(); val low = (w * .03f).toInt()
            fun value(x: Int, y: Int) = marked[(y * w + x) * 4].toInt() and 255
            for (x in left..right) for (y in low - 2..low + 1) assertTrue(value(x, y) < 96, "liseré en $x,$y : ${value(x, y)}")
            for (y in low..low + 20) for (x in right - 1..right + 1) assertTrue(value(x, y) < 96, "liseré en $x,$y : ${value(x, y)}")
            assertTrue(bright > 200, "lettres absentes ($bright)"); assertTrue(red > 60, "soleil absent ($red)")
            target.release(); renderer.release()
        } finally { egl.release() }
    }

    /** Objectif beauté : le grain de peau s'efface, du teint clair au teint foncé ; un trait sombre et une autre matière restent, et la peau garde sa clarté. */
    @Test fun beautyLensSmoothsSkinOnly() {
        val plain = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
        val tones = listOf(intArrayOf(234, 196, 170), intArrayOf(160, 110, 80), intArrayOf(92, 60, 46), intArrayOf(70, 100, 170)); val n = 1080; val band = n / tones.size
        val px = IntArray(n * n) { i -> val x = i % n; val y = i / n; val c = tones[x / band]; val grain = if (x / 4 + y / 4 and 1 == 0) 5 else -5; val k = if (x % band in 130..137) .25f else 1f
            android.graphics.Color.rgb(((c[0] + grain) * k).toInt(), ((c[1] + grain) * k).toInt(), ((c[2] + grain) * k).toInt()) }
        fun develop(skin: Float) = com.iroluma.engine.media.StillDeveloper.develop(android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888), LookResolver.resolve(plain, LookAdjustments(), lens = LensLook(skin = skin), watermark = false))
        val off = develop(0f); val on = develop(1f)
        for ((i, c) in tones.withIndex()) {
            fun values(b: android.graphics.Bitmap) = (30..100).flatMap { x -> (500..560).map { y -> android.graphics.Color.green(b.getPixel(i * band + x, y)) } }
            fun spread(v: List<Int>) = v.average().let { m -> kotlin.math.sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }
            val a = values(off); val b = values(on)
            assertTrue(abs(a.average() - b.average()) < 2, "clarté de ${c.toList()} : ${a.average()} puis ${b.average()}")
            if (i < 3) assertTrue(spread(b) < spread(a) * .6, "grain de ${c.toList()} : ${spread(a)} puis ${spread(b)}") else assertTrue(spread(b) > spread(a) * .9, "le bleu n'est pas de la peau : ${spread(a)} puis ${spread(b)}")
            val line = android.graphics.Color.green(on.getPixel(i * band + 133, 530)); assertTrue(line < b.average() * .5, "trait effacé sur ${c.toList()} : $line")
        }
    }

    /** Objectif beauté : Android trouve les yeux du portrait d'essai (domaine public, NASA), et seul le visage change. */
    @Test fun eyesAreFoundOnAPhoto() {
        val photo = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("visage.jpg").use { android.graphics.BitmapFactory.decodeStream(it) }
        val faces = com.iroluma.engine.media.FaceCare.faces(photo); val f = faces.minByOrNull { abs(it.x - EYES[0]) + abs(it.y - EYES[1]) }
        assertTrue(f != null && abs(f.x - EYES[0]) < EYES[2] * .2f && abs(f.y - EYES[1]) < EYES[2] * .2f && abs(f.gap - EYES[2]) < EYES[2] * .25f, "yeux : ${faces.map { listOf(it.x, it.y, it.gap) }}")
        val p = com.iroluma.engine.media.FaceCare.patches(photo, 1f, 1f, listOf(f)).single(); var changed = 0
        for (y in 0 until p.image.height) for (x in 0 until p.image.width) if (p.image.getPixel(x, y) != photo.getPixel(p.x + x, p.y + y)) { changed++; assertTrue(kotlin.math.hypot((p.x + x - EYES[0]) / 1.35f, (p.y + y - EYES[1] - EYES[2] * .5f) / 1.7f) < EYES[2], "hors du visage : $x, $y") }
        assertTrue(changed > 1000, "rien n'a changé ($changed)")
        val empty = android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF305070.toInt()) }
        assertEquals(0, com.iroluma.engine.media.FaceCare.patches(empty, 1f, 1f).size)
        com.iroluma.engine.media.StillDeveloper.develop(photo, LookResolver.resolve(FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF")), LookAdjustments(), lens = LensLook(skin = 1f, makeup = 1f)))
    }

    /** Une photo développée reste à l'endroit, et la signature tombe en bas à droite de l'image Android. */
    @Test fun developedPhotoStaysUpright() {
        val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
        val src = android.graphics.Bitmap.createBitmap(400, 500, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(src).apply { drawColor(0xFF205080.toInt()); drawRect(0f, 0f, 200f, 250f, android.graphics.Paint().apply { color = 0xFFC04020.toInt() }) }
        val out = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), watermark = true))
        fun red(x: Int, y: Int) = android.graphics.Color.red(out.getPixel(x, y))
        assertTrue(abs(red(60, 60) - 0xC0) < 8, "haut gauche ${red(60, 60)}"); assertTrue(abs(red(340, 60) - 0x20) < 8); assertTrue(abs(red(60, 440) - 0x20) < 8)
        assertTrue((300 until 390).any { x -> (460 until 495).any { y -> red(x, y) > 200 } }, "signature absente en bas à droite")
        // Copie à publier : la signature change de coin, et ne reste pas dans l'ancien.
        val moved = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), watermark = true).copy(markAt = Corner.TOP_RIGHT))
        fun light(xs: IntRange, ys: IntRange) = xs.any { x -> ys.any { y -> android.graphics.Color.red(moved.getPixel(x, y)) > 200 } }
        assertTrue(light(296..388, 12..29), "signature absente en haut à droite"); assertFalse(light(296..388, 460..495), "signature restée en bas")
    }

    /** Lien ouvert par l'appareil photo du téléphone : l'application en est bien une cible. */
    @Test fun recipeLinkReachesTheApp() {
        val c = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val link = RecipeCode.link(Recipe("", "Tokyo Rain", "night-800", LookAdjustments(grain = .32f)))
        for (uri in listOf(link, "iroluma://recipe?" + link.substringAfter('#'))) {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addCategory(android.content.Intent.CATEGORY_BROWSABLE).setPackage(c.packageName)
            assertNotNull(c.packageManager.resolveActivity(i, 0), uri)
            assertEquals("Tokyo Rain", RecipeCode.parse(Recipes.fromIntent(c, i)!!)!!.name)
        }
    }

    /** La date ne change que sa place : partout ailleurs, la photo datée est la même que sans date, dès la première image. */
    @Test fun aDateLeavesThePictureAlone() {
        val src = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(src).apply { drawColor(0xFFE0C8A0.toInt()); drawRect(0f, 480f, 360f, 960f, android.graphics.Paint().apply { color = 0xFF806050.toInt() }) }
        val plain = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
        for (profile in listOf(plain, plain.copy(look = FilmLook(bloom = .3f, diffusion = .2f, halation = .08f, sharpness = -.2f)))) for (style in DisplayStyle.entries - DisplayStyle.AUTO) {
            fun shot(o: Overlay) = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), overlay = o))
            val without = shot(Overlay(tape = false)); val dated = shot(Overlay(style, date = true, corner = Corner.BOTTOM_LEFT, direction = Direction.HORIZONTAL, indicators = Indicators.OFF, tape = false))
            for ((x, y) in listOf(360 to 100, 100 to 300, 600 to 300, 200 to 600, 600 to 600)) {
                val a = without.getPixel(x, y); val b = dated.getPixel(x, y)
                for (s in listOf(16, 8, 0)) assertTrue(abs((a shr s and 255) - (b shr s and 255)) <= 6, "$style ${profile.look.bloom} en $x,$y : ${Integer.toHexString(a)} sans date, ${Integer.toHexString(b)} avec")
            }
        }
    }

    /** Chaque affichage d'époque s'écrit dans l'image, à l'endroit et sans déborder sur le centre. */
    @Test fun periodDisplaysAreBakedIntoThePicture() {
        val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
        val src = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF305070.toInt()) }
        for (style in DisplayStyle.entries - DisplayStyle.AUTO) {
            val out = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), overlay = Overlay(style, date = true, time = true, corner = Corner.BOTTOM_LEFT, direction = Direction.HORIZONTAL, indicators = Indicators.VIDEO)))
            fun changed(xs: IntRange, ys: IntRange) = ys.sumOf { y -> xs.count { x -> abs(android.graphics.Color.red(out.getPixel(x, y)) - 0x30) > 30 } }
            assertTrue(changed(30..400, 860..930) > 150, "$style : date absente en bas à gauche")
            // Surveillance n'écrit en haut que « REC », pendant une prise, ou la pile du viseur : rien sur une photo.
            val top = changed(20..700, 20..110)
            if (style == DisplayStyle.SURVEILLANCE) assertEquals(0, top, "$style : rien n'est attendu en haut") else assertTrue(top > 60, "$style : témoins absents en haut")
            assertEquals(0, changed(200..600, 300..700), "$style : le centre doit rester libre")
        }
        // Date verticale, le long du bord droit.
        val side = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), overlay = Overlay(DisplayStyle.CINE, date = true, corner = Corner.TOP_RIGHT)))
        fun lit(xs: IntRange, ys: IntRange) = ys.sumOf { y -> xs.count { x -> abs(android.graphics.Color.red(side.getPixel(x, y)) - 0x30) > 60 } }
        assertTrue(lit(630..700, 90..400) > 150, "date verticale absente"); assertEquals(0, lit(0..600, 0..959))
    }

    /** Étoile et bokeh : une petite lampe dans le noir lance six branches, ou s'élargit en rond loin du centre. Un grand ciel clair ne change pas. */
    @Test fun starAndBokehFollowTheLamps() {
        val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"), look = FilmLook())
        val night = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF101010.toInt()); android.graphics.Canvas(this).drawCircle(150f, 150f, 9f, android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt() })
        }
        fun shot(src: android.graphics.Bitmap, lens: LensLook) = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), lens = lens))
        fun red(b: android.graphics.Bitmap, x: Int, y: Int) = android.graphics.Color.red(b.getPixel(x, y))
        fun around(b: android.graphics.Bitmap, r: Double) = (0 until 360).map { red(b, (150 + r * cos(Math.toRadians(it.toDouble()))).roundToInt(), (150 + r * sin(Math.toRadians(it.toDouble()))).roundToInt()) }
        val star = around(shot(night, LensLook(star = 1f)), 50.0)
        val arms = star.indices.count { star[it] > 90 && star[(it + 359) % 360] <= 90 }
        assertEquals(6, arms, "branches : $star"); assertTrue(star.count { it < 40 } > 150, "branches trop larges")
        val disc = shot(night, LensLook(bokeh = 1f))
        assertTrue(around(disc, 15.0).min() > 80, "rond trop petit : ${around(disc, 15.0).min()}"); assertTrue(around(disc, 75.0).max() < 40, "rond trop grand")
        val sky = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFF4F4F4.toInt()) }
        for (l in listOf(LensLook(star = 1f), LensLook(bokeh = 1f))) for ((x, y) in listOf(40 to 40, 360 to 480, 680 to 900)) assertTrue(abs(red(shot(sky, l), x, y) - 0xF4) < 6, "ciel changé : $l")
    }

    /** Sur une bande, la date garde sa place et sa taille derrière un objectif qui recadre ou qui courbe. */
    @Test fun aTapedDateIsNeverCutByTheLens() {
        val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"), look = FilmLook(analog = AnalogVideo(dropouts = .01f)))
        val src = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF305070.toInt()) }
        fun box(lens: LensLook): List<Int> {
            val out = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), lens = lens, overlay = Overlay(DisplayStyle.CAMCORDER, date = true, time = true)))
            val lit = (0 until 960).flatMap { y -> (0 until 720).filter { x -> android.graphics.Color.red(out.getPixel(x, y)) > 150 }.map { it to y } }
            assertTrue(lit.size > 500, "date absente"); return listOf(lit.minOf { it.first }, lit.minOf { it.second }, lit.maxOf { it.first }, lit.maxOf { it.second })
        }
        val plain = box(LensLook()); assertTrue(plain[0] > 30 && plain[3] < 930, "marges : $plain")
        for (l in listOf(LensLook(crop = 1.25f), LensLook(distortion = .3f), LensLook(crop = 1.05f, swirl = .9f, edgeBlur = 1f), LensLook(star = 1f), LensLook(bokeh = 1f), LensLook(miniature = 1f))) {
            val there = box(l); there.zip(plain) { a, b -> assertTrue(abs(a - b) <= 2, "$l déplace la date : $plain -> $there") }
        }
    }

    /** Éditeur d'incrustations : bordure, place au doigt et opacité arrivent dans le fichier, sur film comme sur bande. */
    @Test fun editedOverlayReachesThePicture() {
        val src = android.graphics.Bitmap.createBitmap(720, 960, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF305070.toInt()) }
        for (tape in listOf(0f, .01f)) {
            val profile = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"), look = FilmLook(analog = AnalogVideo(dropouts = tape)))
            fun shot(opacity: Float): android.graphics.Bitmap = com.iroluma.engine.media.StillDeveloper.develop(src, LookResolver.resolve(profile, LookAdjustments(), watermark = true, overlay = Overlay(DisplayStyle.CAMCORDER, date = true, tape = false,
                year = 1987, month = 8, day = 15, spot = Spot(.5f, .5f), color = DisplayColor.WHITE, opacity = opacity, border = FilmBorder(BorderKind.PAPER, .5f, BorderColor.WHITE))))
            fun red(b: android.graphics.Bitmap, x: Int, y: Int) = android.graphics.Color.red(b.getPixel(x, y))
            val full = shot(1f); val half = shot(.5f)
            for ((x, y) in listOf(10 to 10, 709 to 10, 10 to 949, 709 to 949, 360 to 10, 10 to 480, 709 to 480)) assertTrue(red(full, x, y) > 225 && red(half, x, y) > 225, "bordure en $x,$y ($tape) : ${red(full, x, y)} ${red(half, x, y)}")
            assertTrue(abs(red(full, 360, 200) - 0x30) < 12, "l'image a changé ($tape)")
            fun peak(b: android.graphics.Bitmap) = (440..520).maxOf { y -> (200..520).maxOf { x -> red(b, x, y) } }
            assertTrue(peak(full) > 215, "date absente du centre ($tape) : ${peak(full)}"); assertTrue(peak(half) in 100..190, "opacité ignorée ($tape) : ${peak(half)}")
        }
    }

    /** Comme en service : une image externe, avec la matrice de sa surface. */
    @Test fun scannerReadsACodeFromACameraSurface() = readCode(true)

    /** Le chemin complet de la lecture : texture, réduction sur le GPU, relecture, décodage. */
    @Test fun scannerReadsACodeFromATexture() = readCode(false)

    private fun readCode(external: Boolean) {
        val text = com.iroluma.core.data.UnlockCode.LINK + "A1b2C3".repeat(4) + "xyz"
        val qr = Recipes.qr(text); val b = android.graphics.Bitmap.createBitmap(1440, 1920, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
        for (y in 0 until qr.size * 16) for (x in 0 until qr.size * 16) if (qr[x / 16, y / 16]) b.setPixel(300 + x, 500 + y, 0xFF000000.toInt())
        val found = java.util.concurrent.LinkedBlockingQueue<String>()
        val egl = com.iroluma.engine.gl.Egl()
        try {
            val r = com.iroluma.engine.gl.FilmRenderer(external, com.iroluma.engine.gl.LookSlot()); val scanner = com.iroluma.engine.gl.CodeScanner { found += it }
            val tex = com.iroluma.engine.gl.FilmRenderer.texture(if (external) android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES else android.opengl.GLES30.GL_TEXTURE_2D, android.opengl.GLES30.GL_CLAMP_TO_EDGE)
            val m = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
            if (external) {
                val st = android.graphics.SurfaceTexture(tex).apply { setDefaultBufferSize(b.width, b.height) }
                android.view.Surface(st).run { val c = lockCanvas(null); c.drawBitmap(b, 0f, 0f, null); unlockCanvasAndPost(c) }
                Thread.sleep(500); st.updateTexImage(); st.getTransformMatrix(m)
            } else android.opengl.GLUtils.texImage2D(android.opengl.GLES30.GL_TEXTURE_2D, 0, b, 0)
            // Le premier passage demande l'image, le second la relit.
            repeat(2) { scanner.offer(r, tex, m, b.width, b.height, 1_000_000_000L + it, true) }
            assertEquals(text, found.poll(20, java.util.concurrent.TimeUnit.SECONDS))
            scanner.release(); r.release()
        } finally { egl.release() }
    }

    @Test fun screenStaysOn() {
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { s -> s.onActivity { a -> assertTrue(a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0) } }
    }

    @Test fun referralLinksReachTheApp() {
        val c = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val invite = "Ab3_-Ab3_-xy"; val key = "A1b2C3".repeat(4) + "xyz"
        for (uri in listOf(com.iroluma.core.data.InviteCode.LINK + invite, "iroluma://invite?$invite", "iroluma://sponsor?$key")) {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addCategory(android.content.Intent.CATEGORY_BROWSABLE).setPackage(c.packageName)
            assertNotNull(c.packageManager.resolveActivity(i, 0), uri); val text = Recipes.fromIntent(c, i)!!
            assertTrue(com.iroluma.core.data.InviteCode.parse(text) == invite || com.iroluma.core.data.SponsorKey.parse(text) == key, uri)
        }
    }

    @Test fun unlockLinkReachesTheApp() {
        val c = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val token = "A1b2C3".repeat(4) + "xyz"
        for (uri in listOf(com.iroluma.core.data.UnlockCode.LINK + token, "iroluma://unlock?$token")) {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addCategory(android.content.Intent.CATEGORY_BROWSABLE).setPackage(c.packageName)
            assertNotNull(c.packageManager.resolveActivity(i, 0), uri); assertEquals(token, com.iroluma.core.data.UnlockCode.parse(Recipes.fromIntent(c, i)!!))
        }
    }

    /** Milieu des yeux et écart, relevés à la main sur `visage.jpg`. */
    private val EYES = floatArrayOf(225f, 102f, 44f)
}
