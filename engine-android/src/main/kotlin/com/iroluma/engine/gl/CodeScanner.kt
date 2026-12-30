package com.iroluma.engine.gl

import android.opengl.GLES30.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Cherche un QR Code dans le flux de la caméra, sans rouvrir de session. C'est la seule lecture GPU → CPU du moteur :
 * au plus trois images réduites par seconde, uniquement pendant la recherche, jamais pendant une prise.
 * [offer] et [release] s'appellent sur le fil GL.
 */
class CodeScanner(private val onCode: (String) -> Unit) {
    private var buffer: FilmRenderer.Buffer? = null
    private var target: FilmRenderer.Target? = null
    private var pixels: ByteBuffer? = null
    private var light = ByteArray(0)
    private var last = 0L
    private val busy = AtomicBoolean(false)
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "iroluma-qr").apply { priority = Thread.MIN_PRIORITY } }

    /** @param width taille de l'image source, dont la forme est conservée */
    fun offer(r: FilmRenderer, input: Int, matrix: FloatArray, width: Int, height: Int, timeNs: Long) {
        if (timeNs - last in 0 until INTERVAL_NS || !busy.compareAndSet(false, true)) return
        last = timeNs
        val k = minOf(1f, SIDE / maxOf(width, height)); val w = (width * k).toInt(); val h = (height * k).toInt()
        val b = buffer?.takeIf { it.w == w && it.h == h } ?: run { buffer?.delete(); FilmRenderer.Buffer(w, h).also { buffer = it; pixels = ByteBuffer.allocateDirect(w * h * 4); light = ByteArray(w * h) } }
        val px = pixels!!; val out = light
        r.draw(target ?: r.Target().also { target = it }, input, matrix, framebuffer = b.id, width = w, height = h, timeNs = timeNs, bypass = true)
        glBindFramebuffer(GL_FRAMEBUFFER, b.id)
        px.position(0); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        worker.execute {
            try {
                // Le vert suffit pour du noir sur blanc. Le GPU rend la ligne du bas en premier.
                for (y in 0 until h) { val from = (h - 1 - y) * w; for (x in 0 until w) out[y * w + x] = px.get((from + x) * 4 + 1) }
                decode(out, w, h)?.let(onCode)
            } finally { busy.set(false) }
        }
    }

    fun release() {
        // Laisse finir la lecture en cours : elle utilise encore les tampons.
        worker.shutdown()
        buffer?.delete(); buffer = null; target?.release(); target = null
    }

    companion object {
        private const val INTERVAL_NS = 330_000_000L
        private const val SIDE = 1080f
        private val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")

        fun decode(light: ByteArray, w: Int, h: Int): String? = try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(light, w, h, 0, 0, w, h, false))), hints).text
        } catch (e: ReaderException) { null }
    }
}
