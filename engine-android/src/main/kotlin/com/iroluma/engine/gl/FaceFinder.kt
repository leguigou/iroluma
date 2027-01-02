package com.iroluma.engine.gl

import android.opengl.GLES30.*
import android.opengl.Matrix
import android.util.Log
import com.iroluma.core.render.FaceCrop
import com.iroluma.core.render.FaceMesh
import com.iroluma.core.render.FaceSet
import com.iroluma.core.render.FaceTrack
import com.iroluma.core.render.Orientation
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Donne à lire au modèle une petite image du visage, [SIDE] × [SIDE] points, et seulement quand l'objectif monté suit les visages.
 * En direct, elle est relue une image plus tard et calculée sur un autre fil : ni le GPU ni la caméra n'attendent. Sur le fil GL.
 */
class FaceFinder {
    private val track = FaceTrack(); val faces = FaceSet()
    private var target: FilmRenderer.Target? = null
    private var buffer: Buffer? = null
    private val pbo = IntArray(1)
    private val px = ByteArray(SIDE * SIDE * 4)
    private var asked = FaceCrop(); private var given = FaceCrop()
    private var pending = false; private var last = Long.MIN_VALUE
    private val busy = AtomicBoolean(false)
    private val scene = FloatArray(16); private val crop = FloatArray(16); private val both = FloatArray(16)
    private var model: FaceModel? = null
    /** Le téléphone n'a pas pu charger le modèle : l'objectif reste monté, sans maquillage. */
    @Volatile private var broken = false
    private val worker = lazy { Executors.newSingleThreadExecutor { Thread(it, "iroluma-face") } as ExecutorService }
    private val task = Runnable { try { read(given) } finally { busy.set(false) } }

    /**
     * En direct. [faces] est à jour pour cette image au retour.
     * @param every temps minimal entre deux lectures, sur un téléphone chaud
     */
    fun follow(r: FilmRenderer, input: Int, matrix: FloatArray, orient: FloatArray, ratio: Float, timeNs: Long, every: Long) {
        look(matrix, orient)
        if (!broken) {
            if (pending && busy.compareAndSet(false, true)) { if (collect()) { val c = given; given = asked; asked = c; worker.value.execute(task) } else busy.set(false) }
            if (!pending && (timeNs - last !in 0 until every) && synchronized(track) { track.next(timeNs, ratio, asked) }) { last = timeNs; ask(r, input, ratio, asked); pending = true }
        }
        synchronized(track) { track.read(timeNs, ratio, faces) }
    }

    /** Image d'un fichier : on attend la réponse, pour que l'effet tombe exactement sur elle. */
    fun find(r: FilmRenderer, input: Int, matrix: FloatArray, orient: FloatArray, ratio: Float, timeNs: Long, still: Boolean): FaceSet {
        look(matrix, orient)
        // Une photo : repérer, puis regarder deux fois chaque visage, la seconde bien cadré.
        for (n in 0 until if (still) 1 + 2 * FaceMesh.MAX else FaceMesh.MAX) {
            if (broken || !track.next(timeNs, ratio, asked)) break
            ask(r, input, ratio, asked); if (!collect()) break
            read(asked)
        }
        track.read(timeNs, ratio, faces, file = true)
        return faces
    }

    private fun look(matrix: FloatArray, orient: FloatArray) { Orientation.sceneTextureMatrix(matrix, orient, scene); scene.copyInto(faces.matrix) }

    private fun ask(r: FilmRenderer, input: Int, ratio: Float, c: FaceCrop) {
        c.matrix(ratio, crop); Matrix.multiplyMM(both, 0, scene, 0, crop, 0)
        val b = buffer ?: Buffer(SIDE, SIDE).also { buffer = it }
        r.draw(target ?: r.Target().also { target = it }, input, both, framebuffer = b.id, width = SIDE, height = SIDE, timeNs = c.timeNs, bypass = true)
        glBindFramebuffer(GL_FRAMEBUFFER, b.id)
        if (pbo[0] == 0) { glGenBuffers(1, pbo, 0); glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0]); glBufferData(GL_PIXEL_PACK_BUFFER, px.size, null, GL_STREAM_READ) } else glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0])
        glReadPixels(0, 0, SIDE, SIDE, GL_RGBA, GL_UNSIGNED_BYTE, 0)
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0); glBindFramebuffer(GL_FRAMEBUFFER, 0)
    }

    private fun collect(): Boolean {
        pending = false
        glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0])
        val data = glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, px.size, GL_MAP_READ_BIT) as? ByteBuffer
        data?.get(px); glUnmapBuffer(GL_PIXEL_PACK_BUFFER); glBindBuffer(GL_PIXEL_PACK_BUFFER, 0)
        return data != null
    }

    private fun read(c: FaceCrop) {
        try { (model ?: FaceModel().also { model = it }).run(c, px, track) }
        catch (e: Exception) { broken = true; Log.e(TAG, "Modèle de visage", e) }
        catch (e: LinkageError) { broken = true; Log.e(TAG, "Modèle de visage absent de ce téléphone", e) }
    }

    fun release() {
        if (pbo[0] != 0) { glDeleteBuffers(1, pbo, 0); pbo[0] = 0 }
        buffer?.delete(); buffer = null; target?.release(); target = null; pending = false
        // Le modèle se ferme après la lecture en cours.
        if (worker.isInitialized()) { worker.value.execute { model?.close(); model = null }; worker.value.shutdown() } else { model?.close(); model = null }
    }

    private companion object { const val SIDE = FaceTrack.MESH_SIDE; const val TAG = "IrolumaFace" }
}
