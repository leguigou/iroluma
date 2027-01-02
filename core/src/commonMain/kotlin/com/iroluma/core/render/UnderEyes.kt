package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Cernes adoucis sur une photo (objectifs beauté). Sous chaque œil, la peau se rapproche de la clarté et de la teinte de la joue
 * juste en dessous : chaque teint est sa propre référence. Le grain et les plis restent ; rien n'est déplacé.
 * Tout se calcule sur une grille de [CELLS] cases entre les deux yeux, puis s'applique comme un éclairage doux.
 */
object UnderEyes {
    /** Zone à lire autour du milieu des yeux, en écarts entre les yeux : de chaque côté, au-dessus, au-dessous. */
    const val SIDE = 1.1f
    const val ABOVE = .45f
    const val BELOW = 1f
    private const val CELLS = 64
    /** Éclaircissement le plus fort : au-delà, le visage paraît plat. */
    private const val MOST = 1.38f

    /**
     * Corrige [px] (ARGB) sur place. [mx], [my] : milieu des yeux ; [d] : leur écart, tous à peu près. Rend faux si rien n'a changé :
     * œil introuvable, joue cachée ou couleur qui n'est pas de la peau.
     */
    fun soften(px: IntArray, w: Int, h: Int, mx: Float, my: Float, d: Float, strength: Float): Boolean {
        if (strength <= 0f || d < 24f) return false
        val g = Grid(px, w, h, max(1f, d / CELLS)); val n = d / g.step
        val a = eye(g, mx / g.step - n / 2, my / g.step, n); val b = eye(g, mx / g.step + n / 2, my / g.step, n)
        // Deux yeux à peu près à la même hauteur et au bon écart, sinon ce n'est pas un visage de face.
        val dx = b.first - a.first; val dy = b.second - a.second; val apart = hypot(dx, dy)
        if (apart < n * .75f || apart > n * 1.3f || abs(dy) > dx * .5f) return false
        val gain = FloatArray(g.w * g.h * 3) { 1f }
        val left = shade(g, gain, a, dx / apart, dy / apart, apart, strength); val right = shade(g, gain, b, dx / apart, dy / apart, apart, strength)
        if (!left && !right) return false
        apply(px, w, h, g, gain); return true
    }

    /** Moyennes de l'image par case, et part de peau de chacune. */
    private class Grid(px: IntArray, pw: Int, ph: Int, val step: Float) {
        val w = (pw / step).toInt().coerceAtLeast(1); val h = (ph / step).toInt().coerceAtLeast(1)
        val c = FloatArray(w * h * 3); val skin = FloatArray(w * h); val y = FloatArray(w * h)
        init {
            for (j in 0 until h) for (i in 0 until w) {
                val x0 = (i * step).toInt(); val x1 = max(x0 + 1, ((i + 1) * step).toInt()).coerceAtMost(pw); val y0 = (j * step).toInt(); val y1 = max(y0 + 1, ((j + 1) * step).toInt()).coerceAtMost(ph)
                var r = 0L; var v = 0L; var b = 0L
                for (q in y0 until y1) for (p in x0 until x1) { val e = px[q * pw + p]; r += e shr 16 and 255; v += e shr 8 and 255; b += e and 255 }
                val k = 1f / (255f * (x1 - x0) * (y1 - y0)); val o = j * w + i
                c[o * 3] = r * k; c[o * 3 + 1] = v * k; c[o * 3 + 2] = b * k
                y[o] = luma(c[o * 3], c[o * 3 + 1], c[o * 3 + 2]); skin[o] = skin(c[o * 3], c[o * 3 + 1], c[o * 3 + 2])
            }
        }
    }

    /** L'œil est la tache sombre, large et basse, près de l'endroit attendu. De deux taches l'une sur l'autre, la plus haute est le sourcil. */
    private fun eye(g: Grid, x: Float, y: Float, n: Float): Pair<Float, Float> {
        val rx = (n * .12f).roundToInt(); val ry = (n * .04f).roundToInt(); val reach = (n * .16f).roundToInt()
        val dark = FloatArray(reach * 2 + 1); val place = IntArray(dark.size)
        for (j in dark.indices) {
            dark[j] = Float.MAX_VALUE
            for (i in -reach..reach) {
                val cx = x.roundToInt() + i; val cy = y.roundToInt() + j - reach; var sum = 0f; var count = 0
                for (q in cy - ry..cy + ry) for (p in cx - rx..cx + rx) if (p in 0 until g.w && q in 0 until g.h) { sum += g.y[q * g.w + p]; count++ }
                if (count == 0) continue
                val v = sum / count * (1f + .4f * i * i / (reach * reach)); if (v < dark[j]) { dark[j] = v; place[j] = cx }
            }
        }
        var best = dark.indices.minBy { dark[it] }
        // Plus bas, une autre tache presque aussi sombre, séparée de la première par de la peau claire : c'est elle, l'œil. Un cerne est bien plus pâle.
        var top = best
        for (j in best + 1 until dark.size - 1) {
            if (dark[j] > dark[top]) top = j
            if (dark[j] <= dark[j - 1] && dark[j] < dark[j + 1] && dark[j] < dark[top] * .94f && dark[top] - dark[j] > (dark[top] - dark[best]) * .5f) { best = j; top = j }
        }
        return place[best].toFloat() to (y.roundToInt() + best - reach).toFloat()
    }

    private fun shade(g: Grid, gain: FloatArray, eye: Pair<Float, Float>, ax: Float, ay: Float, n: Float, strength: Float): Boolean {
        /** Case à ([u], [v]) écarts de l'œil, [v] vers la joue. */
        fun cell(u: Float, v: Float): Int { val p = (eye.first + (u * ax - v * ay) * n).roundToInt(); val q = (eye.second + (u * ay + v * ax) * n).roundToInt(); return if (p in 0 until g.w && q in 0 until g.h) q * g.w + p else -1 }
        // La joue : sans ses reflets ni ses ombres, la moitié du milieu de ses clartés.
        val cheek = ArrayList<Int>(); var seen = 0
        for (v in 0..12) for (u in -10..10) { seen++; val o = cell(u * .018f, .46f + v * .018f); if (o >= 0 && g.skin[o] > .5f) cheek += o }
        if (cheek.size < seen / 2) return false
        cheek.sortBy { g.y[it] }
        val mid = cheek.subList(cheek.size / 4, cheek.size * 3 / 4); val ref = FloatArray(3) { k -> mid.fold(0f) { s, o -> s + g.c[o * 3 + k] } / mid.size }
        val light = luma(ref[0], ref[1], ref[2]); val blur = (n * .05f).roundToInt().coerceAtLeast(1)
        var changed = false; val reach = (n * .6f).toInt()
        for (q in max(0, eye.second.toInt() - reach)..min(g.h - 1, eye.second.toInt() + reach)) for (p in max(0, eye.first.toInt() - reach)..min(g.w - 1, eye.first.toInt() + reach)) {
            val ex = (p - eye.first) / n; val ey = (q - eye.second) / n; val u = ex * ax + ey * ay; val v = -ex * ay + ey * ax
            // La paupière remonte vers les coins : la zone suit sa courbe.
            val low = v + 1.3f * u * u
            val mask = step(.10f, .19f, low) * (1 - step(.27f, .46f, low)) * (1 - step(.19f, .36f, abs(u)))
            if (mask <= 0f) continue
            var total = 0f; var count = 0; var r = 0f; var e = 0f; var b = 0f
            for (j in max(0, q - blur)..min(g.h - 1, q + blur)) for (i in max(0, p - blur)..min(g.w - 1, p + blur)) { val o = j * g.w + i; val s = g.skin[o]; r += g.c[o * 3] * s; e += g.c[o * 3 + 1] * s; b += g.c[o * 3 + 2] * s; total += s; count++ }
            // Cils, monture de lunettes, mèche : moins il y a de peau autour, moins on touche.
            val part = mask * step(.55f, .9f, total / count); if (part <= 0f) continue
            r /= total; e /= total; b /= total
            val k = light / max(luma(r, e, b), .02f); if (k <= 1f) continue
            val amount = strength * part; val lift = min(1 + (k - 1) * amount, MOST); val o = (q * g.w + p) * 3
            // Le bleu ou le violet s'en va avec l'ombre, jamais sur une peau déjà claire.
            val tint = amount * step(1f, 1.08f, k)
            for ((c, own) in floatArrayOf(r, e, b).withIndex()) gain[o + c] = max(gain[o + c], lift * (ref[c] / max(own, .02f) / k).coerceIn(.86f, 1.16f).pow(tint))
            changed = true
        }
        return changed
    }

    private fun apply(px: IntArray, w: Int, h: Int, g: Grid, gain: FloatArray) {
        for (q in 0 until h) {
            val fy = ((q + .5f) / g.step - .5f).coerceIn(0f, g.h - 1f); val y0 = fy.toInt(); val y1 = min(y0 + 1, g.h - 1); val ty = fy - y0
            for (p in 0 until w) {
                val fx = ((p + .5f) / g.step - .5f).coerceIn(0f, g.w - 1f); val x0 = fx.toInt(); val x1 = min(x0 + 1, g.w - 1); val tx = fx - x0
                val a = (y0 * g.w + x0) * 3; val b = (y0 * g.w + x1) * 3; val c = (y1 * g.w + x0) * 3; val d = (y1 * g.w + x1) * 3
                fun at(k: Int) = (gain[a + k] * (1 - tx) + gain[b + k] * tx) * (1 - ty) + (gain[c + k] * (1 - tx) + gain[d + k] * tx) * ty
                val r = at(0); val v = at(1); val u = at(2); if (r == 1f && v == 1f && u == 1f) continue
                val e = px[q * w + p]
                px[q * w + p] = e and (255 shl 24) or (((e shr 16 and 255) * r).roundToInt().coerceAtMost(255) shl 16) or (((e shr 8 and 255) * v).roundToInt().coerceAtMost(255) shl 8) or ((e and 255) * u).roundToInt().coerceAtMost(255)
            }
        }
    }

    private fun luma(r: Float, g: Float, b: Float) = .2126f * r + .7152f * g + .0722f * b
    private fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** Même règle que `skin` de [SKIN_FUNCTIONS] : la teinte et la saturation, jamais la clarté. */
    private fun skin(r: Float, g: Float, b: Float): Float {
        val low = min(g, b); val range = r - low; if (r < max(g, b) || range <= 0f) return 0f
        val hue = (g - b) / range; val sat = range / max(r, .001f)
        return step(-.22f, .02f, hue) * (1 - step(.70f, .92f, hue)) * step(.03f, .12f, sat) * (1 - step(.70f, .88f, sat)) * step(.05f, .14f, r)
    }
}
