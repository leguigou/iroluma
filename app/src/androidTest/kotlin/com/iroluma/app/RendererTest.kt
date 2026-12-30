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
}
