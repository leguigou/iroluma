package com.iroluma.engine.media

import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLUtils
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.QualityTier
import com.iroluma.engine.gl.Egl
import com.iroluma.engine.gl.FaceFinder
import com.iroluma.engine.gl.FilmRenderer
import com.iroluma.engine.gl.LookSlot
import java.nio.ByteBuffer

/** Développe une photo avec le moteur de la caméra : même pellicule, même objectif, même grain. Appel bloquant, hors du fil principal. */
object StillDeveloper {
    /** Instant de la bande virtuelle : une image ordinaire, sans fuite de lumière en plein cadre. */
    private const val FRAME_NS = 2_050_000_000L

    /** @param timeNs horodatage de l'image : il choisit le grain et les poussières, comme dans le viseur. */
    fun develop(source: Bitmap, look: ResolvedLook, timeNs: Long = FRAME_NS, takenAt: Long? = null): Bitmap {
        val w = source.width; val h = source.height
        val egl = Egl()
        try {
            val renderer = FilmRenderer(external = false, LookSlot().apply { setNow(look) }).apply { tier = QualityTier.HIGH; still = true; stampTimeMs = takenAt }
            val target = renderer.Target(); var finder: FaceFinder? = null
            val input = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, source, 0)
            // Objectif beauté : le visage s'embellit avant la pellicule. Une bande n'a pas assez de détail pour le montrer.
            val sharp = 1 - look.effects.analog.amount; val care = look.optics.skin * sharp
            if (look.optics.face > 0f) { val f = FaceFinder(); finder = f; renderer.faces = f.find(renderer, input, FLIP, UPRIGHT, w.toFloat() / h, timeNs, still = true) }
            if (care > 0f && (renderer.faces?.count ?: 0) == 0 && source.config == Bitmap.Config.ARGB_8888) for (p in FaceCare.patches(source, care, look.optics.makeup * sharp)) { GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, p.x, p.y, p.image); p.image.recycle() }
            val out = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            val fbo = IntArray(1); glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0])
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out, 0)
            // Une image Android commence en haut, une texture en bas : on lit à l'envers, à l'aller comme au retour.
            renderer.draw(target, input, texMatrix = FLIP, framebuffer = fbo[0], width = w, height = h, timeNs = timeNs, bypass = false)
            check(glGetError() == GL_NO_ERROR) { "Développement de la photo refusé par le GPU" }
            glBindFramebuffer(GL_FRAMEBUFFER, fbo[0])
            val px = ByteBuffer.allocateDirect(w * h * 4); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px); px.position(0)
            finder?.release(); target.release(); renderer.release()
            val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(px) }
            return Bitmap.createBitmap(raw, 0, 0, w, h, android.graphics.Matrix().apply { setScale(1f, -1f) }, false).also { if (it !== raw) raw.recycle() }
        } finally { egl.release() }
    }

    private val UPRIGHT = FloatArray(4).also(com.iroluma.core.render.Orientation::identity)
    private val FLIP = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)
}
