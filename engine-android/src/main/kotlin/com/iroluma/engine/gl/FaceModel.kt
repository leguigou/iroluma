package com.iroluma.engine.gl

import com.iroluma.core.render.FaceCrop
import com.iroluma.core.render.FaceTrack
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Le modèle de visage de MediaPipe, livré dans l'application et calculé par le téléphone. Seul LiteRT l'exécute : il ne contient
 * aucun code réseau. Il trouve des points, il ne reconnaît personne. Tampons réutilisés ; un seul fil à la fois.
 */
internal class FaceModel {
    private val finder = open("face_detector.tflite"); private val mesher = open("face_landmarks.tflite")
    private val small = floats(FaceTrack.SIDE * FaceTrack.SIDE * 3); private val large = floats(FaceTrack.MESH_SIDE * FaceTrack.MESH_SIDE * 3)
    private val boxes = floats(FaceTrack.BOXES * 16); private val scores = floats(FaceTrack.BOXES); private val points = floats(1434); private val score = floats(1); private val rest = floats(1)
    private val found = mapOf<Int, Any>(0 to boxes, 1 to scores); private val meshed = mapOf<Int, Any>(0 to points, 1 to score, 2 to rest)
    private val smallIn = arrayOf<Any>(small); private val largeIn = arrayOf<Any>(large)
    private val a = FloatArray(FaceTrack.BOXES * 16); private val b = FloatArray(FaceTrack.BOXES); private val p = FloatArray(1434)

    /** @param rgba image de [FaceTrack.MESH_SIDE] de côté, première ligne en haut */
    fun run(c: FaceCrop, rgba: ByteArray, track: FaceTrack) {
        val n = FaceTrack.MESH_SIDE
        if (c.face < 0) {
            small.rewind()
            for (y in 0 until n step 2) for (x in 0 until n step 2) { val o = (y * n + x) * 4; for (k in 0..2) small.put((v(rgba, o + k) + v(rgba, o + 4 + k) + v(rgba, o + n * 4 + k) + v(rgba, o + n * 4 + 4 + k)) / 510f - 1f) }
            small.rewind(); boxes.rewind(); scores.rewind(); finder.runForMultipleInputsOutputs(smallIn, found)
            boxes.rewind(); boxes.get(a); scores.rewind(); scores.get(b); synchronized(track) { track.detected(c, a, b) }
        } else {
            large.rewind()
            for (i in 0 until n * n) for (k in 0..2) large.put(v(rgba, i * 4 + k) / 255f)
            large.rewind(); points.rewind(); score.rewind(); rest.rewind(); mesher.runForMultipleInputsOutputs(largeIn, meshed)
            points.rewind(); points.get(p); score.rewind(); synchronized(track) { track.meshed(c, p, score.get(), rgba, n) }
        }
    }
    private fun v(px: ByteArray, i: Int) = px[i].toInt() and 255
    fun close() { finder.close(); mesher.close() }

    private companion object {
        fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fun open(name: String): Interpreter {
            val bytes = FaceModel::class.java.getResourceAsStream("/face/$name")!!.use { it.readBytes() }
            return Interpreter(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.rewind() }, Interpreter.Options().setNumThreads(2))
        }
    }
}
