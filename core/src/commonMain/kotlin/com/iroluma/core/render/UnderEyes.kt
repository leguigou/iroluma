package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Cernes adoucis sur une photo (objectifs beauté). Sous chaque œil, la peau se rapproche de la clarté et de la teinte de la joue
 * juste en dessous : chaque teint est sa propre référence. Le grain et les plis restent ; rien n'est déplacé.
 * Une pièce de [Portrait], qui trouve les yeux.
 */
internal object UnderEyes {
    /** Éclaircissement le plus fort : au-delà, le visage paraît plat. */
    private const val MOST = 1.38f

    /** Correction à multiplier à l'image, ou rien : joue cachée, ou couleur qui n'est pas de la peau. */
    internal fun gain(g: FaceGrid, e: Eyes, strength: Float): FaceGain? {
        if (strength <= 0f) return null
        val gain = FaceGain(g)
        val left = shade(g, gain.v, e.ax, e.ay, e.lx, e.ly, e.gap, strength); val right = shade(g, gain.v, e.ax, e.ay, e.rx, e.ry, e.gap, strength)
        return gain.takeIf { left || right }
    }

    private fun shade(g: FaceGrid, gain: FloatArray, ax: Float, ay: Float, ex0: Float, ey0: Float, n: Float, strength: Float): Boolean {
        /** Case à ([u], [v]) écarts de l'œil, [v] vers la joue. */
        fun cell(u: Float, v: Float): Int { val p = (ex0 + (u * ax - v * ay) * n).roundToInt(); val q = (ey0 + (u * ay + v * ax) * n).roundToInt(); return if (p in 0 until g.w && q in 0 until g.h) q * g.w + p else -1 }
        // La joue : sans ses reflets ni ses ombres, la moitié du milieu de ses clartés.
        val cheek = ArrayList<Int>(); var seen = 0
        for (v in 0..12) for (u in -10..10) { seen++; val o = cell(u * .018f, .46f + v * .018f); if (o >= 0 && g.skin[o] > .5f) cheek += o }
        if (cheek.size < seen / 2) return false
        cheek.sortBy { g.y[it] }
        val mid = cheek.subList(cheek.size / 4, cheek.size * 3 / 4); val ref = FloatArray(3) { k -> mid.fold(0f) { s, o -> s + g.c[o * 3 + k] } / mid.size }
        val light = luma(ref[0], ref[1], ref[2]); val blur = (n * .05f).roundToInt().coerceAtLeast(1)
        var changed = false; val reach = (n * .6f).toInt()
        for (q in max(0, ey0.toInt() - reach)..min(g.h - 1, ey0.toInt() + reach)) for (p in max(0, ex0.toInt() - reach)..min(g.w - 1, ex0.toInt() + reach)) {
            val ex = (p - ex0) / n; val ey = (q - ey0) / n; val u = ex * ax + ey * ay; val v = -ex * ay + ey * ax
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
            for ((c, own) in floatArrayOf(r, e, b).withIndex()) gain[o + c] = max(gain[o + c], lift * (ref[c] / max(own, .02f) / k).coerceIn(.93f, 1.1f).pow(tint))
            changed = true
        }
        return changed
    }
}
