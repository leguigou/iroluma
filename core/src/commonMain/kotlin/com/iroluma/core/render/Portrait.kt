package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Les deux yeux, en cases de la grille, et l'axe qui les relie. */
internal class Eyes(val lx: Float, val ly: Float, val rx: Float, val ry: Float) {
    val gap = hypot(rx - lx, ry - ly); val ax = (rx - lx) / gap; val ay = (ry - ly) / gap
    fun scaled(k: Float) = Eyes(lx * k, ly * k, rx * k, ry * k)
}

/**
 * Portrait embelli sur une photo (objectifs beauté) : teint uni, cernes adoucis, regard plus clair, dents moins jaunes, et un maquillage
 * léger si l'objectif en porte un. La personne se compare à elle-même, quel que soit son teint. Aucune forme ne bouge : ni nez, ni yeux, ni contour.
 * Chaque effet est une correction douce de la lumière, calculée en petit ([FaceGrid]) et multipliée à la photo.
 */
class Portrait private constructor(private val gains: List<FaceGain>) {
    /** Corrige sur place [rows] lignes de la zone, à partir de la ligne [y0]. */
    fun apply(px: IntArray, w: Int, y0: Int, rows: Int) {
        val m = FloatArray(3)
        for (q in 0 until rows) {
            gains.forEach { it.row(y0 + q) }
            for (x in 0 until w) {
                m.fill(1f); for (i in gains.indices) gains[i].times(x, m)
                if (m[0] == 1f && m[1] == 1f && m[2] == 1f) continue
                val s = px[q * w + x]
                px[q * w + x] = s and (255 shl 24) or (level(s shr 16 and 255, m[0]) shl 16) or (level(s shr 8 and 255, m[1]) shl 8) or level(s and 255, m[2])
            }
        }
    }
    /** Éclaircir ne brûle pas : près du blanc, la correction s'éteint. */
    private fun level(c: Int, k: Float): Int {
        val x = c / 255f; val top = x * k
        return (255 * (if (k <= 1f || top < .8f) top else max(x, 1 - .04f / (top - .6f)))).roundToInt().coerceIn(0, 255)
    }

    companion object {
        /** Zone à lire autour du milieu des yeux, en écarts entre les yeux : de chaque côté, au-dessus, au-dessous. */
        const val SIDE = 1.3f
        const val ABOVE = 1.1f
        const val BELOW = 2.1f
        private const val COARSE = 64
        private const val FINE = 150

        /**
         * @param mx milieu des yeux, [my], et leur écart [d], à peu près, en pixels de la zone
         * @param care teint, cernes, regard et dents ; @param makeup lèvres, joues et lumière de studio. De 0 à 1.
         * @return rien si ce n'est pas un visage de face, ou si sa couleur n'est pas celle d'une peau
         */
        fun plan(w: Int, h: Int, mx: Float, my: Float, d: Float, care: Float, makeup: Float, rows: FaceRows): Portrait? {
            if (care <= 0f || d < 24f) return null
            val g = FaceGrid(w, h, max(1f, d / COARSE), rows); val n = d / g.step
            val a = eye(g, mx / g.step - n / 2, my / g.step, n); val b = eye(g, mx / g.step + n / 2, my / g.step, n)
            // Deux yeux à peu près à la même hauteur et au bon écart, sinon ce n'est pas un visage de face.
            val dx = b.first - a.first; val dy = b.second - a.second; val apart = hypot(dx, dy)
            if (apart < n * .75f || apart > n * 1.3f || abs(dy) > dx * .5f) return null
            val eyes = Eyes(a.first, a.second, b.first, b.second)
            val face = Complexion.of(g, eyes) ?: return null
            // Un mur ou une main couleur peau n'a pas deux taches sombres à la place des yeux.
            val y = g.blur(g.y, (n * .04f).roundToInt().coerceAtLeast(1))
            fun dark(u: Float, v: Float) = y[v.roundToInt().coerceIn(0, g.h - 1) * g.w + u.roundToInt().coerceIn(0, g.w - 1)] < face.y * .93f
            if (!dark(eyes.lx, eyes.ly) || !dark(eyes.rx, eyes.ry)) return null
            val fine = FaceGrid(w, h, max(1f, d / FINE), rows)
            return Portrait(listOfNotNull(Complexion.gain(g, eyes, face, care, makeup), UnderEyes.gain(g, eyes, care * .7f), Features.gain(fine, eyes.scaled(g.step / fine.step), face, care, makeup)))
        }

        /** L'œil est la tache sombre, large et basse, près de l'endroit attendu. De deux taches l'une sur l'autre, la plus haute est le sourcil. */
        private fun eye(g: FaceGrid, x: Float, y: Float, n: Float): Pair<Float, Float> {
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
    }
}
