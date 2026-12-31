package com.iroluma.engine.gl

import android.opengl.GLES30.*
import com.iroluma.core.look.FinderScale
import com.iroluma.core.render.Orientation
import java.nio.ByteBuffer

/**
 * Posemètre des viseurs optiques : la lumière de la scène, relevée sur une image minuscule avant toute pellicule.
 * Cinq relevés par seconde au plus, rendus une image plus tard pour ne jamais faire attendre le GPU. Sur le fil GL.
 */
class LightMeter {
    private var target: FilmRenderer.Target? = null
    private var buffer: FilmRenderer.Buffer? = null
    private val pbo = IntArray(1)
    private val px = ByteArray(SIDE * SIDE * 4)
    private var pending = false
    private var last = 0L
    private val scene = FloatArray(16)
    /** Écart à une exposition moyenne, en valeurs, et clarté du bord droit : dernier relevé rendu par [offer]. */
    var ev = 0f; private set
    var edge = 0f; private set

    /**
     * @param matrix texture du viseur, avec son cadrage
     * @param orient sens du viseur par rapport à la scène droite : le relevé est droit, comme l'image montrée
     * @return vrai si un nouveau relevé est arrivé
     */
    fun offer(r: FilmRenderer, input: Int, matrix: FloatArray, orient: FloatArray, timeNs: Long): Boolean {
        if (pending) return collect()
        if (timeNs - last in 0 until EVERY_NS) return false
        last = timeNs
        Orientation.sceneTextureMatrix(matrix, orient, scene)
        val b = buffer ?: FilmRenderer.Buffer(SIDE, SIDE).also { buffer = it }
        r.draw(target ?: r.Target().also { target = it }, input, scene, framebuffer = b.id, width = SIDE, height = SIDE, timeNs = timeNs, bypass = true)
        glBindFramebuffer(GL_FRAMEBUFFER, b.id)
        if (pbo[0] == 0) { glGenBuffers(1, pbo, 0); glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0]); glBufferData(GL_PIXEL_PACK_BUFFER, px.size, null, GL_STREAM_READ) } else glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0])
        glReadPixels(0, 0, SIDE, SIDE, GL_RGBA, GL_UNSIGNED_BYTE, 0)
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0); glBindFramebuffer(GL_FRAMEBUFFER, 0)
        pending = true
        return false
    }

    private fun collect(): Boolean {
        pending = false
        glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0])
        val data = glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, px.size, GL_MAP_READ_BIT) as? ByteBuffer
        data?.get(px); glUnmapBuffer(GL_PIXEL_PACK_BUFFER); glBindBuffer(GL_PIXEL_PACK_BUFFER, 0)
        if (data == null) return false
        ev = FinderScale.meter(px, SIDE); edge = FinderScale.edge(px, SIDE)
        return true
    }

    fun release() {
        if (pbo[0] != 0) { glDeleteBuffers(1, pbo, 0); pbo[0] = 0 }
        buffer?.delete(); buffer = null; target?.release(); target = null; pending = false
    }

    private companion object { const val SIDE = 32; const val EVERY_NS = 180_000_000L }
}
