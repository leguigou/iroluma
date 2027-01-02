@file:androidx.annotation.OptIn(UnstableApi::class)

package com.iroluma.engine.media

import android.content.Context
import android.opengl.GLES30
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.iroluma.core.model.QualityTier
import com.iroluma.engine.gl.FaceFinder
import com.iroluma.engine.gl.FilmRenderer
import com.iroluma.engine.gl.LookSlot

/** Branche [FilmRenderer] dans Media3 : lecture et export passent par le même moteur que le viseur. */
class FilmVideoEffect(private val slot: LookSlot, private val stampTimeMs: Long, private val tier: QualityTier) : GlEffect {
    @Volatile var bypass = false

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        if (useHdr) throw VideoFrameProcessingException("HDR non pris en charge : la source doit être convertie en SDR")
        return FilmProgram()
    }

    private inner class FilmProgram : BaseGlShaderProgram(false, 1) {
        private val renderer = FilmRenderer(external = false, slot).also { it.stampTimeMs = stampTimeMs; it.tier = tier }
        private val target = renderer.Target()
        private var width = 0; private var height = 0
        private val fbo = IntArray(1)
        private var finder: FaceFinder? = null

        override fun configure(inputWidth: Int, inputHeight: Int): Size { width = inputWidth; height = inputHeight; return Size(width, height) }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, fbo, 0)
            try {
                if ((slot.current?.look?.optics?.face ?: 0f) > 0f && !bypass) renderer.faces = (finder ?: FaceFinder().also { finder = it }).find(renderer, inputTexId, STRAIGHT, UPRIGHT, width.toFloat() / height, presentationTimeUs * 1000, still = false)
                renderer.draw(target, inputTexId, framebuffer = fbo[0], width = width, height = height, timeNs = presentationTimeUs * 1000, bypass = bypass)
            } catch (e: RuntimeException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
        }

        override fun release() { super.release(); finder?.release(); target.release(); renderer.release() }
    }

    private companion object {
        val STRAIGHT = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
        val UPRIGHT = FloatArray(4).also(com.iroluma.core.render.Orientation::identity)
    }
}
