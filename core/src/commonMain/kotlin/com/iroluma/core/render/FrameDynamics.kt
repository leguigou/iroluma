package com.iroluma.core.render

import com.iroluma.core.look.FilmLook
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Tout ce qui bouge dans la pellicule, calculé à partir du seul timestamp de l'image.
 * Même vidéo + même look = même rendu, dans le viseur, à l'enregistrement et à l'export.
 * Aucune allocation par image : l'objet est réutilisé.
 */
class FrameDynamics {
    var slot = Long.MIN_VALUE; private set
    var seconds = 0f; private set
    var weaveX = 0f; private set
    var weaveY = 0f; private set
    var weaveRot = 0f; private set
    /** Recadrage permanent couvrant l'amplitude maximale : jamais de bord noir. */
    var weaveZoom = 1f; private set
    var flicker = 1f; private set
    var grainX = 0f; private set
    var grainY = 0f; private set
    var grainFlip = 0f; private set
    var leakIntensity = 0f; private set
    var leakSide = 0f; private set
    var leakPos = 0f; private set
    var leakWidth = 0f; private set
    var leakHue = 0f; private set
    var seed = 0f; private set
    /** MAX_DUST × (x, y, rayon, densité signée). Rayon en fraction du petit côté. */
    val dust = FloatArray(MAX_DUST * 4)
    /** MAX_SCRATCH × (x, largeur, opacité, phase). */
    val scratches = FloatArray(MAX_SCRATCH * 4)

    fun update(timeNs: Long, look: FilmLook) {
        val fps = if (look.visualFps > 0) look.visualFps else GRAIN_FPS
        slot = slotFor(timeNs, fps)
        val t = slot.toDouble() / fps
        seconds = (t % 3600.0).toFloat()
        val s = slot
        seed = rnd(s, 1)
        grainX = rnd(s, 2); grainY = rnd(s, 3)
        grainFlip = if (rnd(s, 4) > 0.5f) 1f else -1f

        // Griffe d'entraînement : tremblement par image + dérive lente + saut occasionnel.
        val w = look.weave
        if (w > 0f) {
            val hop = if (rnd(s, 7) > 0.975f) (rnd(s, 8) - 0.5f) * 1.4f else 0f
            weaveX = w * AMP_X * (0.55f * (rnd(s, 5) * 2 - 1) + 0.45f * wave(t, 0.9, 0.0)).coerceIn(-1f, 1f)
            weaveY = w * AMP_Y * (0.5f * (rnd(s, 6) * 2 - 1) + 0.35f * wave(t, 1.7, 2.1) + hop).coerceIn(-1f, 1f)
            weaveRot = w * AMP_ROT * wave(t, 0.6, 4.0)
            weaveZoom = zoomFor(w)
        } else {
            weaveX = 0f; weaveY = 0f; weaveRot = 0f; weaveZoom = 1f
        }

        flicker = 1f + look.flicker * (0.10f * (rnd(s, 9) - 0.5f) + 0.045f * wave(t, 7.3, 1.0) + 0.03f * wave(t, 2.1, 0.3))

        // Fuites : au plus une par fenêtre de 5 s, probabilité et force liées au réglage.
        val win = (t / LEAK_WINDOW).toLong()
        leakIntensity = 0f
        if (look.lightLeaks > 0f && rnd(win, 20) < 0.18f + 0.55f * look.lightLeaks) {
            val local = ((t / LEAK_WINDOW) - win).toFloat()
            val start = 0.1f + 0.35f * rnd(win, 21)
            val len = 0.22f + 0.3f * rnd(win, 22)
            val u = (local - start) / len
            if (u in 0f..1f) {
                val env = sin(u * PI.toFloat())
                leakIntensity = look.lightLeaks * env * env * (0.85f + 0.15f * rnd(s, 23))
                leakSide = if (rnd(win, 24) > 0.5f) 1f else 0f
                leakPos = 0.15f + 0.7f * rnd(win, 25) + 0.18f * (u - 0.5f)
                leakWidth = 0.22f + 0.28f * rnd(win, 26)
                leakHue = rnd(win, 27)
            }
        }

        for (i in 0 until MAX_DUST) {
            val o = i * 4
            val on = rnd(s, 40 + i) < look.dust * (if (i < 3) 0.42f else 0.16f)
            dust[o] = rnd(s, 50 + i); dust[o + 1] = rnd(s, 60 + i)
            val big = rnd(s, 70 + i)
            dust[o + 2] = 0.0016f + 0.0065f * big * big * big
            dust[o + 3] = if (!on) 0f else (if (rnd(s, 80 + i) > 0.35f) -1f else 1f) * (0.45f + 0.5f * rnd(s, 90 + i))
        }
        for (i in 0 until MAX_SCRATCH) {
            val o = i * 4
            // Une rayure vit quelques secondes et dérive lentement.
            val life = (t / 2.6 + i * 0.5).toLong()
            val on = rnd(life, 100 + i) < look.scratches * 0.6f
            scratches[o] = 0.06f + 0.88f * rnd(life, 110 + i) + 0.004f * wave(t, 1.3, i * 2.0)
            scratches[o + 1] = 0.0007f + 0.0009f * rnd(life, 120 + i)
            scratches[o + 2] = if (on) (0.18f + 0.3f * rnd(s, 130 + i)) * look.scratches else 0f
            scratches[o + 3] = rnd(s, 140 + i)
        }
    }

    companion object {
        const val MAX_DUST = 6
        const val MAX_SCRATCH = 2
        /** Le grain change au plus 24 fois par seconde, même en capture 60 i/s. */
        const val GRAIN_FPS = 24
        const val LEAK_WINDOW = 5.0
        internal const val AMP_X = 0.0045f
        internal const val AMP_Y = 0.0085f
        internal const val AMP_ROT = 0.0028f

        fun slotFor(timeNs: Long, fps: Int): Long =
            // Demi-pas d'image de tolérance : la gigue d'horodatage ne doit pas doubler ou sauter un cran.
            (timeNs + 500_000L).floorDiv(1_000_000L) * fps / 1000L

        /** Zoom couvrant translation et rotation dans un cadre jusqu'à 2.39:1. */
        fun zoomFor(weave: Float): Float =
            1f + 2f * weave * (max(AMP_X, AMP_Y) + abs(AMP_ROT) * 1.25f)

        /** Pseudo-aléatoire déterministe [0,1), identique sur toutes les plateformes (arithmétique entière). */
        fun rnd(n: Long, channel: Int): Float {
            var x = n * -7046029254386353131L + channel * 6364136223846793005L + 1442695040888963407L
            x = (x xor (x ushr 30)) * -4658895280553007687L
            x = (x xor (x ushr 27)) * -7723592293110705685L
            x = x xor (x ushr 31)
            return ((x ushr 40).toInt() and 0xFFFFFF) / 16777216f
        }

        private fun wave(t: Double, hz: Double, phase: Double) = sin(2 * PI * ((t * hz) % 1.0) + phase).toFloat()
    }
}
