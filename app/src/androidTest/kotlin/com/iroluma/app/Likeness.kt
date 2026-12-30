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
 *
 * [scene] : d'autres vues du même viseur, à d'autres instants. Ce qui change de l'une à l'autre bouge dans la pièce filmée
 * (le téléviseur de l'émulateur fait défiler un damier) : ces endroits-là ne disent rien du moteur et sont laissés de côté.
 */
class Likeness(a: Bitmap, b: Bitmap, scene: List<Bitmap> = emptyList()) {
    private val w = 96
    private val h = (96f * b.height / b.width).roundToInt()
    private val x = shrink(a); private val y = shrink(b)
    private val still = still(scene.map(::shrink))
    /** Part de l'image réellement comparée. */
    val kept = still.count { it } / still.size.toFloat()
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
            var m = 0f; var n = 0; for (j in 0 until CELL) for (i in 0 until CELL) { val k = (cy * CELL + j) * w + cx * CELL + i; if (still[k]) { n++; m += (x[k] shr s and 255) - (y[k] shr s and 255) } }
            if (n >= CELL * CELL / 2) d += abs(m / n)
        }
        d.sort(); mean = if (d.isEmpty()) 255f else d.average().toFloat(); p95 = if (d.isEmpty()) 255f else d[d.size * 95 / 100]
    }

    /** Les cases qui ne changent pas d'une vue à l'autre, sans celles qui touchent un endroit mobile. */
    private fun still(views: List<IntArray>): BooleanArray {
        val moved = BooleanArray(w * h) { k -> views.any { v -> intArrayOf(16, 8, 0).any { s -> abs(around(x, k, s) - around(v, k, s)) > MOVED } } }
        return BooleanArray(w * h) { k -> (-AROUND..AROUND).none { j -> (-AROUND..AROUND).any { i -> val cx = k % w + i; val cy = k / w + j; cx in 0 until w && cy in 0 until h && moved[cy * w + cx] } } }
    }

    /** Une case avec ses voisines : le gros grain d'une pellicule rapide ne passe pas pour un mouvement. */
    private fun around(p: IntArray, k: Int, s: Int): Float {
        var m = 0f; var n = 0
        for (j in -1..1) for (i in -1..1) { val cx = k % w + i; val cy = k / w + j; if (cx in 0 until w && cy in 0 until h) { n++; m += p[cy * w + cx] shr s and 255 } }
        return m / n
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
        for (j in 6 until h - 6) for (i in 6 until w - 6) { if (!still[j * w + i] || !still[(j + sy) * w + i + sx]) continue; val p = a[j * w + i].toDouble(); val q = b[(j + sy) * w + i + sx].toDouble(); n++; ma += p; mb += q; aa += p * p; bb += q * q; ab += p * q }
        if (n < 200) return -1f
        return ((ab / n - ma / n * mb / n) / sqrt((aa / n - ma / n * ma / n) * (bb / n - mb / n * mb / n) + 1e-6)).toFloat()
    }

    override fun toString() = "cadrage %.3f décalage %d,%d — couleurs : moyenne %.1f, 95 %% des zones sous %.1f — comparé sur %.0f %% de l'image".format(alike, dx, dy, mean, p95, kept * 100)

    companion object {
        private const val CELL = 8
        private const val MOVED = 25f
        private const val AROUND = 2
        /** En dessous, trop de choses bougent pour conclure : le test échoue au lieu de passer sans rien avoir vérifié. */
        private const val ENOUGH = .5f

        /** Mesure, consigne dans `correspondance.txt` et dans le journal, puis exige la correspondance. */
        fun check(a: Bitmap, b: Bitmap, name: String, out: File, alike: Float = .9f, mean: Float = 8f, p95: Float = 12f, scene: List<Bitmap> = emptyList()) {
            val wa = a.width.toFloat() / a.height; val wb = b.width.toFloat() / b.height
            val l = Likeness(a, b, scene); val line = "$name : $l"; Log.i("Correspondance", line); File(out, "correspondance.txt").appendText(line + "\n")
            assertEquals(wa, wb, wa * .02f, "$name : format ${a.width}×${a.height} contre ${b.width}×${b.height}")
            assertTrue(l.kept >= ENOUGH, "scène trop mobile — $line")
            assertTrue(l.alike >= alike && abs(l.dx) <= 1 && abs(l.dy) <= 1, "cadrage — $line")
            assertTrue(l.mean <= mean && l.p95 <= p95, "couleurs — $line")
        }
    }
}
