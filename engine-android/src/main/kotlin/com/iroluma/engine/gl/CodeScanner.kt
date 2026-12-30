package com.iroluma.engine.gl

import android.opengl.GLES30.*
import com.google.zxing.*
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.iroluma.core.camera.ScanPath
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Cherche un QR Code dans le flux de la caméra, sans rouvrir de session. C'est la seule lecture GPU → CPU du moteur :
 * une image réduite par seconde dans le viseur au repos, trois pendant une recherche demandée, jamais pendant une prise.
 * [offer] et [release] s'appellent sur le fil GL.
 */
class CodeScanner(private val onImage: (ScanPath) -> Unit = {}, private val onCode: (String) -> Unit) {
    private var buffer: FilmRenderer.Buffer? = null
    private var target: FilmRenderer.Target? = null
    private var pixels: ByteBuffer? = null
    private var light = ByteArray(0)
    private var last = 0L
    private val pbo = IntArray(1)
    private var pending = false
    private val busy = AtomicBoolean(false)
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "iroluma-qr") }

    /**
     * @param width taille de l'image source, dont la forme est conservée
     * @param eager recherche demandée par l'utilisateur
     */
    fun offer(r: FilmRenderer, input: Int, matrix: FloatArray, width: Int, height: Int, timeNs: Long, eager: Boolean) {
        // L'image demandée au passage précédent est prête : la relire maintenant ne fait pas attendre le GPU.
        if (pending) return collect()
        if (timeNs - last in 0 until (if (eager) EAGER_NS else IDLE_NS) || !busy.compareAndSet(false, true)) return
        last = timeNs
        try { request(r, input, matrix, width, height, timeNs) } catch (e: RuntimeException) { busy.set(false); throw e }
    }

    private fun request(r: FilmRenderer, input: Int, matrix: FloatArray, width: Int, height: Int, timeNs: Long) {
        val k = minOf(1f, SIDE / maxOf(width, height)); val w = (width * k).toInt(); val h = (height * k).toInt()
        val b = buffer?.takeIf { it.w == w && it.h == h } ?: run { buffer?.delete(); FilmRenderer.Buffer(w, h).also { buffer = it; pixels = ByteBuffer.allocateDirect(w * h * 4); light = ByteArray(w * h) } }
        r.draw(target ?: r.Target().also { target = it }, input, matrix, framebuffer = b.id, width = w, height = h, timeNs = timeNs, bypass = true)
        glBindFramebuffer(GL_FRAMEBUFFER, b.id)
        if (pbo[0] == 0) glGenBuffers(1, pbo, 0)
        glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0]); glBufferData(GL_PIXEL_PACK_BUFFER, w * h * 4, null, GL_STREAM_READ)
        glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, 0)
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0); glBindFramebuffer(GL_FRAMEBUFFER, 0)
        pending = true
    }

    private fun collect() {
        pending = false
        val b = buffer!!; val w = b.w; val h = b.h; val px = pixels!!; val out = light
        glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo[0])
        val data = glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, w * h * 4, GL_MAP_READ_BIT) as? ByteBuffer
        px.clear(); data?.let(px::put)
        glUnmapBuffer(GL_PIXEL_PACK_BUFFER); glBindBuffer(GL_PIXEL_PACK_BUFFER, 0)
        if (data == null) { busy.set(false); return }
        worker.execute {
            try {
                val begin = System.nanoTime()
                // Le vert suffit pour du noir sur blanc. Le GPU rend la ligne du bas en premier.
                for (y in 0 until h) { val from = (h - 1 - y) * w; for (x in 0 until w) out[y * w + x] = px.get((from + x) * 4 + 1) }
                val seen = levels(out, w, h)
                val text = decode(out, w, h)
                onImage(seen.copy(ms = ((System.nanoTime() - begin) / 1_000_000).toInt()))
                text?.let(onCode)
            } finally { busy.set(false) }
        }
    }

    fun release() {
        // Laisse finir la lecture en cours : elle utilise encore les tampons.
        worker.shutdown()
        if (pbo[0] != 0) { glDeleteBuffers(1, pbo, 0); pbo[0] = 0 }
        buffer?.delete(); buffer = null; target?.release(); target = null
    }

    companion object {
        private const val EAGER_NS = 330_000_000L
        private const val IDLE_NS = 1_000_000_000L
        private const val SIDE = 1080f
        private val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")

        private const val LEVELS = 3

        /** Étendue des lumières, relevée un point sur soixante et un. */
        fun levels(light: ByteArray, w: Int, h: Int): ScanPath {
            var low = 255; var high = 0
            for (i in 0 until w * h step 61) { val v = light[i].toInt() and 255; if (v < low) low = v; if (v > high) high = v }
            return ScanPath(1, w, h, low, high)
        }

        /**
         * Lit l'image, puis sa moitié et son quart : filmé de près, un code affiché sur un écran porte la trame de l'écran
         * et le bruit du capteur, que le décodeur prend pour des modules. Réduire les efface. [light] est modifié.
         */
        fun decode(light: ByteArray, w: Int, h: Int): String? {
            var a = w; var b = h
            for (level in 0 until LEVELS) {
                val s = PlanarYUVLuminanceSource(light, a, b, 0, 0, a, b, false)
                (read(HybridBinarizer(s)) ?: if (level > 0) read(GlobalHistogramBinarizer(s)) else null)?.let { return it }
                halve(light, a, b); a /= 2; b /= 2
            }
            return null
        }

        private fun read(b: Binarizer): String? = try { QRCodeReader().decode(BinaryBitmap(b), hints).text } catch (e: ReaderException) { null }

        /** Moyenne de quatre points, écrite sur place : la lecture est toujours en avance sur l'écriture. */
        private fun halve(p: ByteArray, w: Int, h: Int) {
            val a = w / 2
            for (y in 0 until h / 2) for (x in 0 until a) {
                val i = 2 * y * w + 2 * x
                p[y * a + x] = ((p[i].toInt() and 255) + (p[i + 1].toInt() and 255) + (p[i + w].toInt() and 255) + (p[i + w + 1].toInt() and 255) + 2 shr 2).toByte()
            }
        }
    }
}
