package com.iroluma.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iroluma.core.look.Cartridge
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.LensLook
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.LookResolver
import com.iroluma.core.model.LocalizedText
import com.iroluma.core.render.FaceSet
import com.iroluma.core.render.Orientation
import com.iroluma.engine.gl.Egl
import com.iroluma.engine.gl.FaceFinder
import com.iroluma.engine.gl.FilmRenderer
import com.iroluma.engine.gl.LookSlot
import com.iroluma.engine.media.StillDeveloper
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Objectif Idol 85 : le vrai modèle, sur le vrai GPU, avec le portrait d'essai (domaine public, NASA). */
@RunWith(AndroidJUnit4::class)
class FaceTest {
    private val photo: Bitmap = InstrumentationRegistry.getInstrumentation().context.assets.open("visage.jpg").use { BitmapFactory.decodeStream(it) }
    private val flip = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)
    private val upright = FloatArray(4).also(Orientation::identity)

    private fun <T> gl(image: Bitmap, block: (FilmRenderer, Int, FaceFinder) -> T): T {
        val egl = Egl()
        try {
            val r = FilmRenderer(external = false, LookSlot()); val f = FaceFinder(); val tex = FilmRenderer.texture(GLES30.GL_TEXTURE_2D, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, image, 0)
            return block(r, tex, f).also { assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError()); f.release(); r.release() }
        } finally { egl.release() }
    }

    /** Iris, coins de la bouche, front et menton, aux places que donne le même modèle hors du téléphone. */
    private fun check(s: FaceSet) {
        assertEquals(1, s.count)
        for ((i, x, y) in listOf(Triple(468, 203.7f, 101.3f), Triple(473, 246.9f, 103.4f), Triple(61, 202.6f, 139.4f), Triple(291, 244.8f, 140.7f), Triple(10, 226.3f, 70.9f), Triple(152, 221.4f, 178.5f))) {
            val px = s.points[i * 2] * 512; val py = (1 - s.points[i * 2 + 1]) * 512
            assertTrue(abs(px - x) < 4 && abs(py - y) < 4, "point $i en $px, $py au lieu de $x, $y")
        }
        assertTrue(s.tone[0] > s.tone[1] && s.tone[1] > s.tone[2] && s.tone[0] > .3f, "peau ${s.tone.take(3)}")
    }

    @Test fun aFaceIsFoundOnAPhoto() {
        gl(photo) { r, tex, f -> check(f.find(r, tex, flip, upright, 1f, 0, still = true)) }
        val wall = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFC09070.toInt()) }
        gl(wall) { r, tex, f -> assertEquals(0, f.find(r, tex, flip, upright, 4f / 3, 0, still = true).count) }
    }

    /** Comme dans le viseur : la réponse arrive d'un autre fil, sans que le dessin l'attende. */
    @Test fun aFaceIsFollowedLive() = gl(photo) { r, tex, f ->
        var n = 0L; var slow = 0L
        while (n < 300 && !(f.faces.count == 1 && f.faces.tone[3] == 1f)) { val t = System.nanoTime(); f.follow(r, tex, flip, upright, 1f, n++ * 33_000_000L, 0); slow = maxOf(slow, System.nanoTime() - t); Thread.sleep(33) }
        check(f.faces); println("IROLUMA visage suivi en $n images, au pire ${slow / 1_000_000} ms sur le fil GL")
    }

    /** La photo finie : lèvres colorées, le reste de l'image au pixel près. */
    @Test fun theMakeupLandsOnTheLips() {
        val film = FilmProfile(id = "t", name = "t", description = LocalizedText(emptyMap()), cartridge = Cartridge("#000000", "#FFFFFF"))
        fun develop(k: Float) = StillDeveloper.develop(photo, LookResolver.resolve(film, LookAdjustments(), lens = LensLook(vignette = .001f, face = k)))
        val off = develop(0f); val on = develop(1f)
        fun red(b: Bitmap) = (214..232).sumOf { x -> (147..152).sumOf { y -> b.getPixel(x, y).let { Color.red(it) - Color.green(it) } } } / 114f
        assertTrue(red(on) > red(off) + 12, "lèvres : ${red(off)} puis ${red(on)}")
        for (x in 300..500 step 20) for (y in 300..500 step 20) assertTrue(abs(Color.green(on.getPixel(x, y)) - Color.green(off.getPixel(x, y))) <= 2, "hors du visage en $x, $y")
    }
}
