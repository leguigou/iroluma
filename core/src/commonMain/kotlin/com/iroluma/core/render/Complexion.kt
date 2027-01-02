package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Couleur moyenne du visage : la référence de toutes les corrections. */
internal class FaceTone(val r: Float, val g: Float, val b: Float) { val y = luma(r, g, b) }

/** Teint uni, brillances calmées, et la lumière de studio du maquillage. Le relief du visage, lui, ne change pas. */
internal object Complexion {
    /** Rien si le visage n'a pas assez de peau visible, ou pas de couleur de peau. */
    fun of(g: FaceGrid, e: Eyes): FaceTone? {
        val found = ArrayList<Int>(); var seen = 0
        // Pommettes et nez : ni front, souvent couvert, ni menton, parfois barbu.
        each(g, e) { o, u, v -> if (u * u / .5f + (v - .5f) * (v - .5f) / .09f < 1f) { seen++; if (g.skin[o] > .5f) found += o } }
        if (seen == 0 || found.size < seen * .45f) return null
        found.sortBy { g.y[it] }; val mid = found.subList(found.size / 4, found.size * 3 / 4); val s = FloatArray(3)
        for (o in mid) for (k in 0..2) s[k] += g.c[o * 3 + k]
        return FaceTone(s[0] / mid.size, s[1] / mid.size, s[2] / mid.size)
    }

    fun gain(g: FaceGrid, e: Eyes, t: FaceTone, care: Float, makeup: Float): FaceGain {
        val n = e.gap; val out = FaceGain(g); val near = g.blur(g.skin, (n * .03f).roundToInt().coerceAtLeast(1))
        val soft = g.blur(g.c, 1, 3); val reach = (n * .13f).roundToInt().coerceAtLeast(2)
        each(g, e) { o, u, v ->
            val face = 1 - step(.72f, 1f, u * u / 1.3f + (v - .5f) * (v - .5f) / 2.1f); if (face <= 0f) return@each
            // La bouche a sa propre couleur, et les cernes leur propre correction.
            val lips = 1 - step(.75f, 1.1f, hypot(u / .5f, (v - 1.14f) / .27f)); val under = 1 - step(.6f, 1.2f, hypot((abs(u) - .5f) / .32f, (v - .2f) / .17f))
            val skin = face * step(.55f, .9f, near[o]) * (1 - lips) * (1 - .7f * under); val lit = makeup * face * exp(-(u * u / .5f + (v - .25f) * (v - .25f) / .8f))
            var r = 1f; var k = 1f; var b = 1f
            if (skin > 0f) {
                // Moyenne de la peau de même clarté tout autour : taches et rougeurs s'y fondent, une joue dans l'ombre y reste.
                val y = luma(soft[o * 3], soft[o * 3 + 1], soft[o * 3 + 2]); val p = o % g.w; val q = o / g.w; var sr = 0f; var sg = 0f; var sb = 0f; var total = 0f
                for (j in max(0, q - reach)..min(g.h - 1, q + reach) step 2) for (i in max(0, p - reach)..min(g.w - 1, p + reach) step 2) {
                    val a = j * g.w + i; val d = (luma(soft[a * 3], soft[a * 3 + 1], soft[a * 3 + 2]) - y) / (.05f + .1f * y); val w = near[a] * exp(-d * d)
                    sr += soft[a * 3] * w; sg += soft[a * 3 + 1] * w; sb += soft[a * 3 + 2] * w; total += w
                }
                if (total > 0f) {
                    sr /= total; sg /= total; sb /= total; val m = max(luma(sr, sg, sb), .02f)
                    // Un peu de la teinte du visage entier : une aile de nez rouge se remarque moins.
                    val pull = .22f; val lift = m / t.y
                    sr += (t.r * lift - sr) * pull; sg += (t.g * lift - sg) * pull; sb += (t.b * lift - sb) * pull
                    val amount = skin * care * .8f
                    r += (sr / max(soft[o * 3], .02f) - 1) * amount; k += (sg / max(soft[o * 3 + 1], .02f) - 1) * amount; b += (sb / max(soft[o * 3 + 2], .02f) - 1) * amount
                    // Front et nez qui brillent.
                    val shine = 1 - .14f * care * skin * step(1.18f, 1.6f, y / t.y); r *= shine; k *= shine; b *= shine
                }
            }
            val light = 1 + .05f * lit * (1 - step(.45f, .7f, t.y))
            out.v[o * 3] = r.coerceIn(.8f, 1.25f) * (light + .006f * lit); out.v[o * 3 + 1] = k.coerceIn(.8f, 1.25f) * light; out.v[o * 3 + 2] = b.coerceIn(.8f, 1.25f) * (light - .008f * lit)
        }
        return out
    }

    /** Chaque case, et sa place en écarts entre les yeux depuis leur milieu : [u] le long des yeux, [v] vers la bouche. */
    inline fun each(g: FaceGrid, e: Eyes, block: (o: Int, u: Float, v: Float) -> Unit) {
        val cx = (e.lx + e.rx) / 2; val cy = (e.ly + e.ry) / 2
        for (q in 0 until g.h) for (p in 0 until g.w) { val x = (p - cx) / e.gap; val y = (q - cy) / e.gap; block(q * g.w + p, x * e.ax + y * e.ay, -x * e.ay + y * e.ax) }
    }
}
