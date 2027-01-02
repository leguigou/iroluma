package com.iroluma.core.render

import kotlin.math.max
import kotlin.math.min

/** Lit des lignes entières de la zone d'un visage : première ligne, nombre de lignes, tableau ARGB à remplir. */
fun interface FaceRows { fun read(y: Int, rows: Int, into: IntArray) }

/** Zone d'un visage réduite en cases de [step] pixels : couleur, clarté et part de peau. Une photo de 12 Mpx n'est jamais tenue entière ici. */
internal class FaceGrid(pw: Int, ph: Int, val step: Float, rows: FaceRows) {
    val w = (pw / step).toInt().coerceAtLeast(1); val h = (ph / step).toInt().coerceAtLeast(1)
    val c = FloatArray(w * h * 3); val y = FloatArray(w * h); val skin = FloatArray(w * h)
    init {
        val px = IntArray(pw * (step.toInt() + 2))
        for (j in 0 until h) {
            val y0 = (j * step).toInt(); val n = (max(y0 + 1, ((j + 1) * step).toInt()).coerceAtMost(ph) - y0); rows.read(y0, n, px)
            for (i in 0 until w) {
                val x0 = (i * step).toInt(); val x1 = max(x0 + 1, ((i + 1) * step).toInt()).coerceAtMost(pw); var r = 0; var v = 0; var b = 0
                for (q in 0 until n) for (p in x0 until x1) { val e = px[q * pw + p]; r += e shr 16 and 255; v += e shr 8 and 255; b += e and 255 }
                val k = 1f / (255f * (x1 - x0) * n); val o = j * w + i
                c[o * 3] = r * k; c[o * 3 + 1] = v * k; c[o * 3 + 2] = b * k
                y[o] = luma(c[o * 3], c[o * 3 + 1], c[o * 3 + 2]); skin[o] = skin(c[o * 3], c[o * 3 + 1], c[o * 3 + 2])
            }
        }
    }

    /** Moyenne glissante de [src] ([n] valeurs par case) dans un carré de [r] cases de part et d'autre, deux fois : presque une gaussienne. */
    fun blur(src: FloatArray, r: Int, n: Int = 1): FloatArray {
        var a = src
        repeat(2) {
            val b = FloatArray(a.size); val out = FloatArray(a.size)
            for (q in 0 until h) for (k in 0 until n) line(a, b, q * w * n + k, n, w, r)
            for (p in 0 until w) for (k in 0 until n) line(b, out, p * n + k, w * n, h, r)
            a = out
        }
        return a
    }
    private fun line(a: FloatArray, b: FloatArray, from: Int, stride: Int, n: Int, r: Int) {
        var sum = 0f; var count = 0
        for (i in 0..min(r, n - 1)) { sum += a[from + i * stride]; count++ }
        for (i in 0 until n) {
            b[from + i * stride] = sum / count
            if (i + r + 1 < n) { sum += a[from + (i + r + 1) * stride]; count++ }
            if (i - r >= 0) { sum -= a[from + (i - r) * stride]; count-- }
        }
    }
}

/** Correction par case, à multiplier au rouge, au vert et au bleu. */
internal class FaceGain(private val g: FaceGrid) {
    val v = FloatArray(g.w * g.h * 3) { 1f }
    private var a = 0; private var b = 0; private var ty = 0f
    /** Se place sur la ligne [y] de la zone. */
    fun row(y: Int) { val f = ((y + .5f) / g.step - .5f).coerceIn(0f, g.h - 1f); val k = f.toInt(); a = k * g.w; b = min(k + 1, g.h - 1) * g.w; ty = f - k }
    /** Multiplie [to] par la correction au pixel [x] de la ligne, sans saut d'une case à l'autre. */
    fun times(x: Int, to: FloatArray) {
        val f = ((x + .5f) / g.step - .5f).coerceIn(0f, g.w - 1f); val x0 = f.toInt(); val x1 = min(x0 + 1, g.w - 1); val tx = f - x0
        for (k in 0..2) to[k] *= (v[(a + x0) * 3 + k] * (1 - tx) + v[(a + x1) * 3 + k] * tx) * (1 - ty) + (v[(b + x0) * 3 + k] * (1 - tx) + v[(b + x1) * 3 + k] * tx) * ty
    }
}

internal fun luma(r: Float, g: Float, b: Float) = .2126f * r + .7152f * g + .0722f * b
internal fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

/** Même règle que `skin` de [SKIN_FUNCTIONS] : la teinte et la saturation, jamais la clarté. */
internal fun skin(r: Float, g: Float, b: Float): Float {
    val low = min(g, b); val range = r - low; if (r < max(g, b) || range <= 0f) return 0f
    val hue = (g - b) / range; val sat = range / max(r, .001f)
    return step(-.22f, .02f, hue) * (1 - step(.70f, .92f, hue)) * step(.03f, .12f, sat) * (1 - step(.70f, .88f, sat)) * step(.05f, .14f, r)
}
