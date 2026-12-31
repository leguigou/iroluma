package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/** Petite image en gris, de 0 à 1, pour comparer deux poses. */
class GrayImage(val w: Int, val h: Int, val data: FloatArray) {
    init { require(data.size == w * h) }
    fun reduced(k: Int): GrayImage {
        val rw = w / k; val rh = h / k
        return GrayImage(rw, rh, FloatArray(rw * rh) { i -> var s = 0f; for (y in 0 until k) for (x in 0 until k) s += data[(i / rw * k + y) * w + i % rw * k + x]; s / (k * k) })
    }
}

/** Cadre commun à deux poses, en part de l'image : la même taille dans les deux. */
class StereoCrop(val w: Float, val h: Float, val leftX: Float, val leftY: Float, val rightX: Float, val rightY: Float)

/**
 * Cale les deux vues d'une photo en relief. À main levée, elles diffèrent en hauteur, ce que l'œil supporte mal, et d'un écart
 * trop grand sur le côté : on superpose ce qui est au centre, et le relief se lit de part et d'autre.
 */
object StereoMatch {
    /** Largeur utile des images de comparaison. */
    const val SIDE = 192
    private const val COARSE = 4
    private const val MAX_X = .16f; private const val MAX_Y = .10f

    /** Même taille pour les deux images. */
    fun crop(left: GrayImage, right: GrayImage): StereoCrop {
        val a = left.reduced(COARSE); val b = right.reduced(COARSE)
        val rough = search(a, b, 0, 0, (a.w * MAX_X).toInt(), (a.h * MAX_Y).toInt())
        val (dx, dy) = search(left, right, rough.first * COARSE, rough.second * COARSE, COARSE, COARSE)
        val sx = dx / left.w.toFloat(); val sy = dy / left.h.toFloat()
        // La plus grande fenêtre commune qui garde le format de l'image.
        val k = minOf(1f - abs(sx), 1f - abs(sy)); val mx = (1f - abs(sx) - k) / 2; val my = (1f - abs(sy) - k) / 2
        return StereoCrop(k, k, max(0f, -sx) + mx, max(0f, -sy) + my, max(0f, sx) + mx, max(0f, sy) + my)
    }

    /** Décalage (x, y) tel que le point p de [a] se retrouve en p + décalage dans [b]. */
    private fun search(a: GrayImage, b: GrayImage, cx: Int, cy: Int, rx: Int, ry: Int): Pair<Int, Int> {
        val ma = a.data.average().toFloat(); val mb = b.data.average().toFloat()
        // Le sujet est presque toujours au milieu : il compte plus que les bords.
        val wx = FloatArray(a.w) { val d = it / (a.w - 1f) - .5f; .25f + exp(-d * d * 14f) }; val wy = FloatArray(a.h) { val d = it / (a.h - 1f) - .5f; .25f + exp(-d * d * 14f) }
        var best = Float.MAX_VALUE; var at = cx to cy
        for (dy in cy - ry..cy + ry) for (dx in cx - rx..cx + rx) {
            var sum = 0f; var weight = 0f
            for (y in max(0, -dy) until minOf(a.h, a.h - dy)) for (x in max(0, -dx) until minOf(a.w, a.w - dx)) {
                val k = wx[x] * wy[y]; sum += k * abs(a.data[y * a.w + x] - ma - b.data[(y + dy) * a.w + x + dx] + mb); weight += k
            }
            // À ressemblance égale, le plus petit décalage : un mur uni ne doit pas faire glisser l'image.
            val score = sum / weight + .0004f * (abs(dx).toFloat() / a.w + abs(dy).toFloat() / a.h)
            if (score < best) { best = score; at = dx to dy }
        }
        return at
    }
}
