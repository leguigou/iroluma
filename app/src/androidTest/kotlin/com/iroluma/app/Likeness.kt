package com.iroluma.app

import android.graphics.Bitmap
import android.util.Log
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.test.*

/**
 * Deux images montrent-elles la même chose ? Le cadrage par corrélation et décalage, les couleurs et les effets par zones.
 * Sert à tous les chemins du moteur : viseur, photo, vidéo, export, développement.
 */
class Likeness(a: Bitmap, b: Bitmap) {
    private val w = 96
    private val h = (96f * b.height / b.width).roundToInt()
    private val x = shrink(a); private val y = shrink(b)
    /** 1 = mêmes contours au même endroit. */
    val alike: Float
    /** Décalage trouvé, en centièmes de la largeur environ. */
    val dx: Int; val dy: Int
    /** Écarts de couleur par zone, de 0 à 255 : moyenne, et valeur que 95 % des zones ne dépassent pas. */
    val mean: Float; val p95: Float

    init {
        var best = -2f; var bx = 0; var by = 0; val gx = FloatArray(w * h) { luma(x[it]) }; val gy = FloatArray(w * h) { luma(y[it]) }
        for (sx in -5..5) for (sy in -5..5) { val c = correlation(gx, gy, sx, sy); if (c > best) { best = c; bx = sx; by = sy } }
        alike = best; dx = bx; dy = by
        val d = ArrayList<Float>()
        for (cy in 0 until h / CELL) for (cx in 0 until w / CELL) for (s in intArrayOf(16, 8, 0)) {
            var m = 0f; for (j in 0 until CELL) for (i in 0 until CELL) { val k = (cy * CELL + j) * w + cx * CELL + i; m += (x[k] shr s and 255) - (y[k] shr s and 255) }
            d += abs(m / (CELL * CELL))
        }
        d.sort(); mean = d.average().toFloat(); p95 = d[d.size * 95 / 100]
    }

    /** Moyenne de tous les pixels de chaque case, pour ne pas confondre le grain avec un écart. */
    private fun shrink(b: Bitmap): IntArray {
        val s = b.copy(Bitmap.Config.ARGB_8888, false); val px = IntArray(s.width * s.height); s.getPixels(px, 0, s.width, 0, 0, s.width, s.height)
        return IntArray(w * h) { k ->
            val x0 = k % w * s.width / w; val x1 = maxOf(x0 + 1, (k % w + 1) * s.width / w); val y0 = k / w * s.height / h; val y1 = maxOf(y0 + 1, (k / w + 1) * s.height / h)
            var r = 0; var g = 0; var l = 0; for (j in y0 until y1) for (i in x0 until x1) { val c = px[j * s.width + i]; r += c shr 16 and 255; g += c shr 8 and 255; l += c and 255 }
            val n = (x1 - x0) * (y1 - y0); (r / n shl 16) or (g / n shl 8) or (l / n)
        }
    }

    private fun luma(c: Int) = (c shr 16 and 255) * .3f + (c shr 8 and 255) * .59f + (c and 255) * .11f

    private fun correlation(a: FloatArray, b: FloatArray, sx: Int, sy: Int): Float {
        var n = 0; var ma = 0.0; var mb = 0.0; var aa = 0.0; var bb = 0.0; var ab = 0.0
        for (j in 6 until h - 6) for (i in 6 until w - 6) { val p = a[j * w + i].toDouble(); val q = b[(j + sy) * w + i + sx].toDouble(); n++; ma += p; mb += q; aa += p * p; bb += q * q; ab += p * q }
        return ((ab / n - ma / n * mb / n) / sqrt((aa / n - ma / n * ma / n) * (bb / n - mb / n * mb / n) + 1e-6)).toFloat()
    }

    override fun toString() = "cadrage %.3f décalage %d,%d — couleurs : moyenne %.1f, 95 %% des zones sous %.1f".format(alike, dx, dy, mean, p95)

    companion object {
        private const val CELL = 8

        /** Mesure, consigne dans `correspondance.txt` et dans le journal, puis exige la correspondance. */
        fun check(a: Bitmap, b: Bitmap, name: String, out: File, alike: Float = .85f, mean: Float = 8f, p95: Float = 12f) {
            val wa = a.width.toFloat() / a.height; val wb = b.width.toFloat() / b.height
            val l = Likeness(a, b); val line = "$name : $l"; Log.i("Correspondance", line); File(out, "correspondance.txt").appendText(line + "\n")
            assertEquals(wa, wb, wa * .02f, "$name : format ${a.width}×${a.height} contre ${b.width}×${b.height}")
            assertTrue(l.alike >= alike && abs(l.dx) <= 1 && abs(l.dy) <= 1, "cadrage — $line")
            assertTrue(l.mean <= mean && l.p95 <= p95, "couleurs — $line")
        }
    }
}
