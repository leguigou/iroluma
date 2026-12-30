package com.iroluma.app

import android.opengl.GLES30.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iroluma.core.look.*
import com.iroluma.core.model.LocalizedText
import com.iroluma.engine.gl.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.test.*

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
            val all = LensLook(crop = 1.2f, distortion = .3f, edgeBlur = 1f, swirl = 1f, streak = 1f, mist = 1f, contrast = .3f)
            render(all, false)
            val marked = render(LensLook(), true)
            var bright = 0; var red = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = (y * w + x) * 4; val r = marked[i].toInt() and 255; val g = marked[i + 1].toInt() and 255
                val corner = x > w * .7f && y < h * .1f
                if (!corner) assertTrue(abs(r - 90) < 5, "pixel $x,$y modifié : $r")
                if (corner && g > 180) bright++; if (corner && r > 160 && g < 90) red++
            }
            assertTrue(bright > 200, "lettres absentes ($bright)"); assertTrue(red > 60, "soleil absent ($red)")
            target.release(); renderer.release()
        } finally { egl.release() }
    }
}
