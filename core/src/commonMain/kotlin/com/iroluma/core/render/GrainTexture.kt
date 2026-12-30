package com.iroluma.core.render

import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Tuile de grain RGBA8 raccordable, calculée une seule fois au démarrage du moteur.
 * Chaque canal est un bruit gaussien filtré passe-bande (amas de cristaux) et non un bruit blanc numérique.
 * R, V, B : trois couches indépendantes. A : couche plus grossière servant aux amas.
 */
object GrainTexture {
    const val SIZE = 256

    fun generate(size: Int = SIZE, seed: Int = 1967): ByteArray {
        val out = ByteArray(size * size * 4)
        for (c in 0..3) {
            val rng = Random(seed + c * 7919)
            val src = FloatArray(size * size) { gaussian(rng) }
            val fine = blur(src, size, if (c == 3) 2 else 1, 1)
            val wide = blur(src, size, if (c == 3) 7 else 3, 2)
            var sum = 0.0
            for (i in src.indices) { fine[i] -= wide[i]; sum += fine[i] * fine[i] }
            val k = (1.0 / sqrt(sum / src.size)).toFloat()
            // Écart-type = 1/5 de la dynamique : quasi aucun écrêtage.
            for (i in src.indices) out[i * 4 + c] = (127.5f + fine[i] * k * 51f).coerceIn(0f, 255f).toInt().toByte()
        }
        return out
    }

    private fun gaussian(r: Random): Float {
        var s = 0f
        repeat(6) { s += r.nextFloat() }
        return (s - 3f) * 1.4142f
    }

    private fun blur(src: FloatArray, n: Int, radius: Int, passes: Int): FloatArray {
        var a = src.copyOf()
        var b = FloatArray(a.size)
        repeat(passes) {
            for (dir in 0..1) {
                for (y in 0 until n) for (x in 0 until n) {
                    var s = 0f
                    for (d in -radius..radius) s += if (dir == 0) a[y * n + (x + d + n) % n] else a[((y + d + n) % n) * n + x]
                    b[y * n + x] = s / (2 * radius + 1)
                }
                val t = a; a = b; b = t
            }
        }
        return a
    }
}
