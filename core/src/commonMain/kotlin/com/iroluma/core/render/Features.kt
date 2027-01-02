package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Regard, dents, lèvres et joues. Les couleurs déjà là sont renforcées, jamais remplacées. */
internal object Features {
    fun gain(g: FaceGrid, e: Eyes, t: FaceTone, care: Float, makeup: Float): FaceGain {
        val out = FaceGain(g); val fine = g.blur(g.y, (e.gap * .02f).roundToInt().coerceAtLeast(1)); val mouth = mouth(g, e, t)
        val toneSat = 1 - minOf(t.r, t.g, t.b) / max(t.r, .01f)
        Complexion.each(g, e) { o, u, v ->
            val eye = 1 - step(.6f, 1f, hypot((abs(u) - .5f) / .2f, v / .1f))
            var r = 1f; var k = 1f; var b = 1f; val cr = g.c[o * 3]; val cg = g.c[o * 3 + 1]; val cb = g.c[o * 3 + 2]; val y = max(g.y[o], .02f)
            if (eye > 0f) {
                // Plus clair et plus net : l'iris et les cils se détachent, le blanc perd ses rougeurs.
                val amount = eye * care; val sharp = ((y + (y - fine[o]) * 1.4f * amount) / y).coerceIn(.72f, 1.18f) * (1 + .18f * amount * step(.06f, .3f, y / t.y) * (1 - .75f * step(.6f, 1f, y / t.y)))
                val white = amount * .65f * step(.55f, .9f, y / t.y) * (1 - g.skin[o] * .6f)
                r *= sharp * (1 + (y / max(cr, .02f) - 1) * white); k *= sharp * (1 + (y / max(cg, .02f) - 1) * white); b *= sharp * (1 + (y / max(cb, .02f) - 1) * white)
            }
            if (mouth != null) {
                val d = hypot((u - mouth.u) / .6f, (v - mouth.v) / .26f)
                if (d < 1f) {
                    val inside = 1 - step(.7f, 1f, d); val sat = 1 - minOf(cr, cg, cb) / max(maxOf(cr, cg, cb), .02f)
                    val lips = inside * mouth.lips[o] * makeup
                    if (lips > 0f) { val s = 1 + .34f * lips; val warm = .045f * lips; r *= (y + (cr - y) * s) / max(cr, .02f) * (1 + warm); k *= max((y + (cg - y) * s) / max(cg, .02f), .7f) * (1 - warm); b *= max((y + (cb - y) * s) / max(cb, .02f), .7f) }
                    // Dents : au-dessus de la lèvre du bas, claires, moins colorées que la peau, et tirant vers le jaune quand une lèvre, même pâle ou brillante, tire vers le rose.
                    val ivory = max(step(.1f, .26f, hue(cr, cg, cb)), 1 - step(.05f, .1f, sat))
                    val teeth = (1 - step(.75f, 1f, d)) * ivory * step(.05f, .16f, mouth.above[o]) * (1 - .8f * mouth.lips[o]) * care * step(.45f, .75f, y / t.y) * (1 - step(toneSat * .6f, toneSat * .9f, sat))
                    if (teeth > 0f) {
                        // Blanc un peu froid : les pellicules chaudes le ramènent au blanc, sans cela elles jaunissent le sourire.
                        val w = .95f * teeth; val up = 1 + .24f * teeth; r *= up * (1 - .015f * teeth) * (1 + (y / max(cr, .02f) - 1) * w); k *= up * (1 + (y / max(cg, .02f) - 1) * w); b *= up * (1 + .07f * teeth) * (1 + (y / max(cb, .02f) - 1) * w)
                    }
                }
            }
            if (makeup > 0f) {
                // Haut des pommettes, vers les tempes. Sur la peau seulement : ni barbe, ni cheveux.
                val x = (abs(u) - .62f) / .27f; val z = (v - .58f + (abs(u) - .62f) * .5f) / .2f; val blush = makeup * g.skin[o] * exp(-(x * x + z * z))
                if (blush > .01f) { r *= 1 + .03f * blush; k *= 1 - .12f * blush; b *= 1 - .07f * blush }
            }
            out.v[o * 3] = r; out.v[o * 3 + 1] = k; out.v[o * 3 + 2] = b
        }
        return out
    }

    /** De 0, rose, à 1, jaune. */
    private fun hue(r: Float, v: Float, b: Float) = (v - b) / max(r - minOf(v, b), .01f)
    private class Mouth(val u: Float, val v: Float, val lips: FloatArray, val above: FloatArray)
    /** La bouche est la zone la plus rouge, par rapport à la peau, sous le nez. Rien si elle ne s'en détache pas. */
    private fun mouth(g: FaceGrid, e: Eyes, t: FaceTone): Mouth? {
        fun red(r: Float, v: Float, b: Float) = (r - v) / max(r + v + b, .03f)
        val skin = red(t.r, t.g, t.b); val tint = hue(t.r, t.g, t.b); val sat = max(1 - minOf(t.r, t.g, t.b) / max(t.r, .02f), .05f); val raw = FloatArray(g.w * g.h)
        Complexion.each(g, e) { o, u, v -> if (abs(u) < .5f && v > .78f && v < 1.5f) {
            val r = g.c[o * 3]; val k = g.c[o * 3 + 1]; val b = g.c[o * 3 + 2]
            // Sur une peau foncée, les lèvres ne sont pas plus rouges mais plus roses : leur teinte s'éloigne de l'orangé.
            val pink = step(.07f, .2f, tint - hue(r, k, b)) * step(.5f, .75f, (1 - minOf(r, k, b) / max(r, .02f)) / sat)
            raw[o] = max(step(.018f, .07f, red(r, k, b) - skin), pink) * step(.16f, .34f, g.y[o] / t.y)
        } }
        val lips = g.blur(raw, (e.gap * .008f).roundToInt().coerceAtLeast(1)); var su = 0f; var sv = 0f; var total = 0f
        Complexion.each(g, e) { o, u, v -> val w = lips[o] * exp(-(u * u / .12f + (v - 1.12f) * (v - 1.12f) / .06f)); su += u * w; sv += v * w; total += w }
        // Moins qu'une lèvre fine : une rougeur, une barbe rousse.
        if (total < e.gap * e.gap * .012f) return null
        // Ce qu'il reste de la lèvre en remontant : rien sur le menton ni au coin de la bouche.
        val above = lips.copyOf(); val fade = exp(-1 / (e.gap * .2f))
        for (o in above.size - g.w - 1 downTo 0) above[o] = max(above[o], above[o + g.w] * fade)
        return Mouth(su / total, sv / total, lips, above)
    }
}
