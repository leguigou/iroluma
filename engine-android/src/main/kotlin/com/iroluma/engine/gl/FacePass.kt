package com.iroluma.engine.gl

import android.opengl.GLES30.*
import com.iroluma.core.render.FaceFigure
import com.iroluma.core.render.FaceMesh
import com.iroluma.core.render.FaceSet
import com.iroluma.core.render.FaceShaders
import com.iroluma.core.render.Shaders
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Maquillage d'un visage suivi, entre la caméra et l'objectif ([FaceShaders]). Ne tourne que si un visage est là. */
internal class FacePass {
    private val mask = Program(FaceShaders.MASK_VERTEX, FaceShaders.MASK); private val retouch = Program(Shaders.VERTEX, FaceShaders.RETOUCH); private val blur = Program(Shaders.VERTEX, Shaders.BLUR)
    private val figure = FaceFigure()
    private val data = ByteBuffer.allocateDirect(figure.vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val vao = IntArray(1); private val vbo = IntArray(1)
    init {
        glGenVertexArrays(1, vao, 0); glGenBuffers(1, vbo, 0)
        glBindVertexArray(vao[0]); glBindBuffer(GL_ARRAY_BUFFER, vbo[0]); glBufferData(GL_ARRAY_BUFFER, data.capacity() * 4, null, GL_DYNAMIC_DRAW)
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, FaceFigure.STRIDE * 4, 0)
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 4, GL_FLOAT, false, FaceFigure.STRIDE * 4, 8)
        glBindBuffer(GL_ARRAY_BUFFER, 0); glBindVertexArray(0)
    }

    /** Images de travail d'une sortie. */
    class Images {
        internal var raw: Buffer? = null; internal var mask: Buffer? = null; internal val soft = arrayOfNulls<Buffer>(2)
        fun release() { raw?.delete(); raw = null; mask?.delete(); mask = null; for (i in 0..1) { soft[i]?.delete(); soft[i] = null } }
    }

    /** @return l'image où dessiner la scène brute, ou `null` si aucun visage n'est à retoucher */
    fun begin(t: Images, faces: FaceSet, scene: FloatArray, src: Buffer, w: Int, h: Int): Buffer? {
        if (!figure.update(faces, scene, w.toFloat() / h)) return null
        return t.raw?.takeIf { it.w == src.w && it.h == src.h } ?: run { t.raw?.delete(); Buffer(src.w, src.h).also { t.raw = it } }
    }

    /** Prépare le masque et laisse la retouche branchée : le prochain dessin, où que ce soit, est l'image embellie. */
    fun ready(t: Images, w: Int, h: Int, force: Float, quads: Int, identity: FloatArray, upright: FloatArray) {
        val raw = t.raw!!; val k = FaceShaders.MASK_SIDE / minOf(w, h); val s = FaceShaders.TONE_SIDE / minOf(w, h)
        val m = t.mask ?: Buffer((w * k).roundToInt(), (h * k).roundToInt()).also { t.mask = it }
        for (i in 0..1) if (t.soft[i] == null) t.soft[i] = Buffer((w * s).roundToInt(), (h * s).roundToInt())
        data.clear(); data.put(figure.vertices, 0, figure.count * FaceFigure.STRIDE); data.flip()
        mask.use(identity, upright); m.bind(); glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT)
        glBindVertexArray(vao[0]); glBindBuffer(GL_ARRAY_BUFFER, vbo[0]); glBufferSubData(GL_ARRAY_BUFFER, 0, data.remaining() * 4, data); glBindBuffer(GL_ARRAY_BUFFER, 0)
        glEnable(GL_BLEND); glBlendEquation(GL_MAX); glBlendFunc(GL_ONE, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, figure.count); glBlendEquation(GL_FUNC_ADD); glDisable(GL_BLEND)
        glBindVertexArray(quads)
        val a = t.soft[0]!!; val b = t.soft[1]!!
        blur.use(identity, upright); bind(0, raw.tex, blur, "uSrc"); glUniform2f(blur["uStep"], 1f / a.w, 0f); a.bind(); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        bind(0, a.tex, blur, "uSrc"); glUniform2f(blur["uStep"], 0f, 1f / a.h); b.bind(); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        retouch.use(identity, upright); bind(1, m.tex, retouch, "uMask"); bind(2, b.tex, retouch, "uTint"); bind(0, raw.tex, retouch, "uSrc")
        glUniform2f(retouch["uRes"], w.toFloat(), h.toFloat()); glUniform1f(retouch["uForce"], force)
        glUniform4fv(retouch["uFace"], FaceMesh.MAX, figure.face, 0); glUniform4fv(retouch["uTone"], FaceMesh.MAX, figure.tone, 0)
        glUniform4fv(retouch["uCheek"], FaceMesh.MAX * 2, figure.cheek, 0); glUniform4fv(retouch["uBag"], FaceMesh.MAX * 2, figure.bag, 0)
    }
    private fun bind(unit: Int, tex: Int, p: Program, name: String) { glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, tex); glUniform1i(p[name], unit) }

    fun release() { mask.delete(); retouch.delete(); blur.delete(); glDeleteVertexArrays(1, vao, 0); glDeleteBuffers(1, vbo, 0) }
}
