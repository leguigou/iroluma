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
    /** Décrochage de piste d'une bande : force et hauteur, puis densité des pertes de signal. */
    var slip = 0f; private set
    var slipPos = 0f; private set
    var drops = 0f; private set
    /** MAX_DUST × (x, y, rayon, densité signée). Rayon en fraction du petit côté. */
    val dust = FloatArray(MAX_DUST * 4)
    /** Densité des petites saletés, avec des bouffées : une vieille copie n'est jamais sale régulièrement. */
    var dirt = 0f; private set
    var wearSeed = 0f; private set
    /** MAX_HAIR × (x, y, angle, demi-longueur signée ; positif = clair, 0 = absent). */
    val hairs = FloatArray(MAX_HAIR * 4)
    /** MAX_SCRATCH × (x, largeur signée ; négatif = rayure sombre, opacité, phase). */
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

        // Bande : une secousse légère de temps en temps, un vrai décrochage plus rarement.
        val a = look.analog
        slip = 0f; drops = 0f
        if (a.tracking > 0f || a.dropouts > 0f) {
            val n = (t / SLIP_WINDOW).toLong(); val u = (((t / SLIP_WINDOW) - n).toFloat() - 0.1f - 0.4f * rnd(n, 201)) / (0.16f + 0.3f * rnd(n, 202))
            if (rnd(n, 200) < 0.3f + 0.5f * a.tracking && u in 0f..1f)
                slip = a.tracking * sin(u * PI.toFloat()) * (if (rnd(n, 203) > 0.62f) 1f else 0.34f) * (0.8f + 0.2f * rnd(s, 204))
            slipPos = rnd(n, 205) + 0.4f * (u.coerceIn(0f, 1f) - 0.5f)
            drops = a.dropouts * (if (rnd((t * 3).toLong(), 206) < 0.22f) 2.2f else 0.6f + 0.6f * rnd(s, 207))
        }

        val burst = (t * 2.2).toLong()
        val gust = if (rnd(burst, 30) < 0.2f) 1.6f + rnd(burst, 31) else 0.55f + 0.7f * rnd(s, 32)
        dirt = look.dust * gust
        wearSeed = rnd(s, 33)

        for (i in 0 until MAX_DUST) {
            val o = i * 4
            val on = rnd(s, 40 + i) < look.dust * (if (i < 3) 0.5f else 0.2f) * gust
            dust[o] = rnd(s, 50 + i); dust[o + 1] = rnd(s, 60 + i)
            val big = rnd(s, 70 + i)
            dust[o + 2] = 0.0028f + 0.012f * big * big * big
            dust[o + 3] = if (!on) 0f else (if (rnd(s, 80 + i) > 0.45f) -1f else 1f) * (0.55f + 0.4f * rnd(s, 90 + i))
        }

        // Fibre volante : une seule image. Poil coincé dans la fenêtre : reste au bord et frémit.
        val fly = rnd(s, 150) < look.dust * 0.3f
        hairs[0] = rnd(s, 151); hairs[1] = rnd(s, 152); hairs[2] = rnd(s, 153) * 6.2832f
        hairs[3] = if (fly) (0.018f + 0.05f * rnd(s, 154)) * (if (rnd(s, 155) > 0.5f) 1f else -1f) else 0f
        val gate = (t / 3.7).toLong()
        val stuck = rnd(gate, 160) < look.dust * 0.45f
        hairs[4] = 0.1f + 0.8f * rnd(gate, 161)
        hairs[5] = (if (rnd(gate, 162) > 0.5f) 0.975f else 0.025f) + 0.003f * (rnd(s, 163) - 0.5f)
        hairs[6] = 0.5f + 2.1f * rnd(gate, 164) + 0.12f * (rnd(s, 165) - 0.5f)
        hairs[7] = if (stuck) -(0.03f + 0.04f * rnd(gate, 166)) else 0f

        for (i in 0 until MAX_SCRATCH) {
            val o = i * 4
            // Une rayure vit une à trois secondes, dérive, et s'interrompt par instants.
            val life = (t / (1.3 + i * 0.6) + i * 0.5).toLong()
            val on = rnd(life, 100 + i) < look.scratches * 0.7f && rnd(s, 170 + i) > 0.18f
            scratches[o] = 0.04f + 0.92f * rnd(life, 110 + i) + 0.005f * wave(t, 1.3, i * 2.0) + 0.0012f * (rnd(s, 180 + i) - 0.5f)
            val width = 0.0008f + 0.0013f * rnd(life, 120 + i)
            scratches[o + 1] = if (rnd(life, 190 + i) > 0.7f) -width else width
            scratches[o + 2] = if (on) (0.35f + 0.45f * rnd(s, 130 + i)) * (0.4f + 0.6f * look.scratches).coerceAtMost(1f) else 0f
            scratches[o + 3] = rnd(life, 140 + i)
        }
    }

    companion object {
        const val MAX_DUST = 6
        const val MAX_HAIR = 2
        const val MAX_SCRATCH = 4
        /** Le grain change au plus 24 fois par seconde, même en capture 60 i/s. */
        const val GRAIN_FPS = 24
        const val LEAK_WINDOW = 5.0
        const val SLIP_WINDOW = 3.4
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
