package com.iroluma.core.camera

import kotlin.math.pow

/**
 * Convertit une température en gains capteur, à partir des matrices d'étalonnage du téléphone
 * (modèle DNG : neutre caméra = CM · blanc de l'illuminant). Calcul pur, testable sans matériel.
 */
object ColorTemperature {
    /** Chromaticité du lieu de Planck (Kim et al., 2002), valable de 1667 K à 25000 K. */
    fun xy(kelvin: Double): Pair<Double, Double> {
        val t = kelvin.coerceIn(1667.0, 25000.0)
        val x = if (t <= 4000) -0.2661239e9 / t.pow(3) - 0.2343589e6 / t.pow(2) + 0.8776956e3 / t + 0.179910
        else -3.0258469e9 / t.pow(3) + 2.1070379e6 / t.pow(2) + 0.2226347e3 / t + 0.240390
        val y = when {
            t <= 2222 -> -1.1063814 * x.pow(3) - 1.34811020 * x.pow(2) + 2.18555832 * x - 0.20219683
            t <= 4000 -> -0.9549476 * x.pow(3) - 1.37418593 * x.pow(2) + 2.09137015 * x - 0.16748867
            else -> 3.0817580 * x.pow(3) - 5.87338670 * x.pow(2) + 3.75112997 * x - 0.37001483
        }
        return x to y
    }

    /** Interpolation en mired inverse entre deux matrices 3×3 (lignes). */
    fun interpolate(m1: DoubleArray, t1: Double, m2: DoubleArray, t2: Double, kelvin: Double): DoubleArray {
        if (t1 == t2) return m1
        val w = ((1 / kelvin - 1 / t2) / (1 / t1 - 1 / t2)).coerceIn(0.0, 1.0)
        return DoubleArray(9) { m1[it] * w + m2[it] * (1 - w) }
    }

    /** Gains R, V, B (vert = 1) neutralisant l'illuminant. `null` si l'étalonnage est inexploitable. */
    fun gains(kelvin: Double, xyzToCamera: DoubleArray): FloatArray? {
        val (x, y) = xy(kelvin)
        val xyz = doubleArrayOf(x / y, 1.0, (1 - x - y) / y)
        val cam = DoubleArray(3) { r -> (0..2).sumOf { xyzToCamera[r * 3 + it] * xyz[it] } }
        if (cam.any { it <= 1e-3 || !it.isFinite() }) return null
        val g = floatArrayOf((cam[1] / cam[0]).toFloat(), 1f, (cam[1] / cam[2]).toFloat())
        // Les gains inférieurs à 1 écrêteraient en magenta : on normalise sur le plus petit.
        val m = minOf(g[0], g[1], g[2])
        for (i in 0..2) g[i] = (g[i] / m).coerceAtMost(8f)
        return g
    }

    /** Capteur équilibré → sRGB linéaire, à partir de la matrice Forward (capteur → XYZ D50). */
    fun cameraToSrgb(forward: DoubleArray): DoubleArray {
        val d50 = doubleArrayOf(3.1338561, -1.6168667, -0.4906146, -0.9787684, 1.9161415, 0.0334540, 0.0719453, -0.2289914, 1.4052427)
        val m = DoubleArray(9) { i -> (0..2).sumOf { k -> d50[(i / 3) * 3 + k] * forward[k * 3 + i % 3] } }
        // Chaque ligne somme à 1 : un gris équilibré reste gris.
        for (r in 0..2) {
            val s = m[r * 3] + m[r * 3 + 1] + m[r * 3 + 2]
            if (s > 1e-6) for (c in 0..2) m[r * 3 + c] /= s
        }
        return m
    }
}
