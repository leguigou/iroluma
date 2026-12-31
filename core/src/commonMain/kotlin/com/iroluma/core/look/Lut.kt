package com.iroluma.core.look

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** LUT 3D RVB, rouge variant le plus vite (ordre .cube et ordre attendu par glTexImage3D). */
class CubeLut(val size: Int, val data: FloatArray, val title: String = "") {
    init { require(data.size == size * size * size * 3) { "Taille de LUT incohérente" } }

    /** Interpolation trilinéaire, identique au filtrage GL_LINEAR du GPU. */
    fun sample(r: Float, g: Float, b: Float, out: FloatArray) {
        val m = size - 1
        val x = r.coerceIn(0f, 1f) * m; val y = g.coerceIn(0f, 1f) * m; val z = b.coerceIn(0f, 1f) * m
        val x0 = min(x.toInt(), m - 1); val y0 = min(y.toInt(), m - 1); val z0 = min(z.toInt(), m - 1)
        val fx = x - x0; val fy = y - y0; val fz = z - z0
        for (c in 0..2) {
            fun v(i: Int, j: Int, k: Int) = data[(((z0 + k) * size + (y0 + j)) * size + (x0 + i)) * 3 + c]
            val c00 = v(0, 0, 0) * (1 - fx) + v(1, 0, 0) * fx
            val c10 = v(0, 1, 0) * (1 - fx) + v(1, 1, 0) * fx
            val c01 = v(0, 0, 1) * (1 - fx) + v(1, 0, 1) * fx
            val c11 = v(0, 1, 1) * (1 - fx) + v(1, 1, 1) * fx
            out[c] = (c00 * (1 - fy) + c10 * fy) * (1 - fz) + (c01 * (1 - fy) + c11 * fy) * fz
        }
    }

    /**
     * Tranches de bleu posées côte à côte dans une image de size² × size, un entier RGB10_A2 par texel.
     * Une texture 2D est lue à l'identique par tous les pilotes, contrairement aux textures 3D flottantes.
     */
    fun atlas(): IntArray {
        val n = size; val out = IntArray(n * n * n)
        fun q(v: Float) = (v.coerceIn(0f, 1f) * 1023f + .5f).toInt()
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            val i = ((b * n + g) * n + r) * 3
            out[g * n * n + b * n + r] = q(data[i]) or (q(data[i + 1]) shl 10) or (q(data[i + 2]) shl 20) or (3 shl 30)
        }
        return out
    }

    companion object {
        class ParseException(message: String) : IllegalArgumentException(message)

        /** Lecteur .cube 3D (Adobe Cube LUT 1.0). Les LUT 1D et domaines dégénérés sont refusés. */
        fun parse(text: String): CubeLut {
            var size = 0
            var title = ""
            val lo = floatArrayOf(0f, 0f, 0f)
            val hi = floatArrayOf(1f, 1f, 1f)
            var values = FloatArray(0)
            var n = 0
            text.lineSequence().forEachIndexed { index, raw ->
                val line = raw.trim().removePrefix("\uFEFF")
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
                when (parts[0]) {
                    "TITLE" -> title = line.removePrefix("TITLE").trim().trim('"')
                    "LUT_1D_SIZE" -> throw ParseException("LUT 1D non prise en charge")
                    "LUT_3D_SIZE" -> {
                        size = parts.getOrNull(1)?.toIntOrNull() ?: throw ParseException("Taille illisible")
                        if (size !in 2..65) throw ParseException("Taille de LUT hors limites : $size")
                        values = FloatArray(size * size * size * 3)
                    }
                    "DOMAIN_MIN", "DOMAIN_MAX" -> {
                        val t = if (parts[0] == "DOMAIN_MIN") lo else hi
                        for (i in 0..2) t[i] = parts.getOrNull(i + 1)?.toFloatOrNull() ?: throw ParseException("Domaine illisible")
                    }
                    else -> {
                        val first = parts[0][0]
                        if (first.isLetter()) return@forEachIndexed // mot-clé inconnu : ignoré, comme le veut la spécification
                        if (size == 0) throw ParseException("Données avant LUT_3D_SIZE (ligne ${index + 1})")
                        if (parts.size < 3 || n + 3 > values.size) throw ParseException("Ligne ${index + 1} invalide")
                        for (i in 0..2) {
                            val v = parts[i].toFloatOrNull()
                            if (v == null || !v.isFinite()) throw ParseException("Nombre invalide ligne ${index + 1}")
                            values[n++] = v
                        }
                    }
                }
            }
            if (size == 0) throw ParseException("LUT_3D_SIZE absent")
            if (n != values.size) throw ParseException("LUT incomplète : ${n / 3} entrées sur ${values.size / 3}")
            for (i in 0..2) if (hi[i] <= lo[i]) throw ParseException("Domaine invalide")
            val lut = CubeLut(size, values, title)
            if (lo.all { it == 0f } && hi.all { it == 1f }) return lut
            // Rééchantillonnage vers le domaine [0,1] utilisé par le moteur.
            val out = FloatArray(values.size)
            val tmp = FloatArray(3)
            var o = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                lut.sample(
                    (r / (size - 1f) - lo[0]) / (hi[0] - lo[0]),
                    (g / (size - 1f) - lo[1]) / (hi[1] - lo[1]),
                    (b / (size - 1f) - lo[2]) / (hi[2] - lo[2]), tmp,
                )
                out[o++] = tmp[0]; out[o++] = tmp[1]; out[o++] = tmp[2]
            }
            return CubeLut(size, out, title)
        }
    }
}

/**
 * Cuit la colorimétrie d'un look dans une LUT 3D. Toute la couleur (tonalité, saturation sélective,
 * virages, noir et blanc, LUT utilisateur) coûte ainsi une seule lecture de texture par pixel.
 * L'exposition et la balance sont calculées en lumière linéaire, le reste dans l'espace gamma vidéo.
 */
object LutBaker {
    const val SIZE = 33

    fun bake(look: ResolvedLook, size: Int = SIZE): CubeLut {
        val data = FloatArray(size * size * size * 3)
        val rgb = FloatArray(3)
        var o = 0
        val m = size - 1f
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            rgb[0] = r / m; rgb[1] = g / m; rgb[2] = b / m
            apply(look, rgb)
            data[o++] = rgb[0]; data[o++] = rgb[1]; data[o++] = rgb[2]
        }
        return CubeLut(size, data)
    }

    /** Applique le look à une couleur gamma [0,1], en place. */
    fun apply(look: ResolvedLook, rgb: FloatArray) {
        val r0 = rgb[0]; val g0 = rgb[1]; val b0 = rgb[2]
        film(look.color, rgb)
        val k = look.lutIntensity
        rgb[0] = r0 + (rgb[0] - r0) * k; rgb[1] = g0 + (rgb[1] - g0) * k; rgb[2] = b0 + (rgb[2] - b0) * k
        look.userLut?.let { lut ->
            val r = rgb[0]; val g = rgb[1]; val b = rgb[2]
            lut.sample(r, g, b, rgb)
        }
        val a = look.adjustments
        if (a.exposure != 0f) gainLinear(rgb, 2f.pow(a.exposure), 1f, 1f, 1f)
        a.temperature?.let { k ->
            // Écart en mireds : à écart égal, l'œil voit le même changement en bas et en haut de l'échelle.
            val t = (1e6f / LookAdjustments.NEUTRAL_KELVIN - 1e6f / k) / 100f
            // Luminance conservée : on change la teinte, pas l'exposition.
            val r = 1f + .30f * t; val b = 1f - .42f * t; val n = 1f / (.2126f * r + .7152f + .0722f * b)
            gainLinear(rgb, n, r, 1f, b)
        }
        if (a.contrast != 0f) for (i in 0..2) rgb[i] = sCurve(rgb[i].coerceIn(0f, 1f), a.contrast)
        if (a.saturation != 1f) saturate(rgb, a.saturation)
        for (i in 0..2) rgb[i] = rgb[i].coerceIn(0f, 1f)
    }

    private fun film(c: ColorLook, rgb: FloatArray) {
        // 1. Exposition et balance, en linéaire.
        if (c.exposure != 0f || c.temperature != 0f || c.tint != 0f) {
            gainLinear(
                rgb, 2f.pow(c.exposure),
                1f + 0.28f * c.temperature + 0.06f * c.tint,
                1f + 0.02f * c.temperature - 0.12f * c.tint,
                1f - 0.32f * c.temperature + 0.06f * c.tint,
            )
        }
        // 2. Noir et blanc : le mélangeur agit comme un filtre coloré devant l'objectif.
        c.monoMix?.let { w ->
            val s = w[0] + w[1] + w[2]
            val y = (rgb[0] * w[0] + rgb[1] * w[1] + rgb[2] * w[2]) / s
            rgb[0] = y; rgb[1] = y; rgb[2] = y
        }
        // 3. Saturation sélective par teinte.
        if (c.monoMix == null) selective(c, rgb)
        // 4. Courbe : contraste en S, épaule douce, noirs relevés, blanc papier.
        for (i in 0..2) {
            var v = rgb[i].coerceIn(0f, 1f)
            v = sCurve(v, c.contrast)
            if (c.shoulder > 0f) v = shoulder(v, c.shoulder)
            rgb[i] = c.blackLift + v * (c.whitePoint - c.blackLift)
        }
        // 5. Saturation dépendante de la densité.
        if (c.monoMix == null) {
            val y = luma(rgb)
            val sat = c.saturation * (1f - c.shadowDesat * (1f - smooth(0f, 0.45f, y))) *
                (1f - c.highlightDesat * smooth(0.6f, 1f, y))
            saturate(rgb, sat)
        }
        // 6. Virage ombres / hautes lumières, à luminance presque constante.
        val y = luma(rgb).coerceIn(0f, 1f)
        val sh = (1f - y) * (1f - y) * smooth(0f, 0.12f, y + 0.04f)
        val hi = y * y * (1f - 0.5f * smooth(0.9f, 1f, y))
        for (i in 0..2) rgb[i] = (rgb[i] + c.shadowTint[i] * sh + c.highlightTint[i] * hi).coerceIn(0f, 1f)
        // 7. Négatif : chaque couche noircit avec la lumière reçue, devant un support teinté qui ne laisse jamais tout à fait passer ni bloquer.
        c.negative?.let { base -> for (i in 0..2) rgb[i] = base[i] * (.07f + .93f * (1f - rgb[i]).pow(1.2f)) }
    }

    private fun selective(c: ColorLook, rgb: FloatArray) {
        val mx = max(rgb[0], max(rgb[1], rgb[2])); val mn = min(rgb[0], min(rgb[1], rgb[2]))
        val d = mx - mn
        if (d < 1e-4f) return
        var h = when (mx) {
            rgb[0] -> (rgb[1] - rgb[2]) / d
            rgb[1] -> 2f + (rgb[2] - rgb[0]) / d
            else -> 4f + (rgb[0] - rgb[1]) / d
        }
        if (h < 0) h += 6f
        // Pondération cosinus entre bandes voisines : aucune rupture dans les dégradés.
        val i0 = h.toInt() % 6; val i1 = (i0 + 1) % 6
        val f = 0.5f - 0.5f * cos((h - h.toInt()) * PI.toFloat())
        val sat = c.hueSat[i0] * (1 - f) + c.hueSat[i1] * f
        val shift = c.hueShift[i0] * (1 - f) + c.hueShift[i1] * f
        val lum = (c.hueLum[i0] * (1 - f) + c.hueLum[i1] * f) * d
        if (shift != 0f) {
            h = (h + shift * 6f + 6f) % 6f
            val x = d * (1 - abs(h % 2f - 1f))
            val (r, g, b) = when (h.toInt()) {
                0 -> Triple(d, x, 0f); 1 -> Triple(x, d, 0f); 2 -> Triple(0f, d, x)
                3 -> Triple(0f, x, d); 4 -> Triple(x, 0f, d); else -> Triple(d, 0f, x)
            }
            val yBefore = luma(rgb)
            rgb[0] = r + mn; rgb[1] = g + mn; rgb[2] = b + mn
            val dy = yBefore - luma(rgb)
            for (i in 0..2) rgb[i] += dy
        }
        saturate(rgb, sat)
        for (i in 0..2) rgb[i] = (rgb[i] + lum).coerceIn(0f, 1f)
    }

    private fun gainLinear(rgb: FloatArray, gain: Float, r: Float, g: Float, b: Float) {
        rgb[0] = channel(rgb[0], gain * r); rgb[1] = channel(rgb[1], gain * g); rgb[2] = channel(rgb[2], gain * b)
    }

    /** Gain linéaire dont les hautes lumières sont comprimées (blanc → blanc) au lieu d'être écrêtées. */
    private fun channel(v: Float, k: Float): Float {
        val x = v.coerceIn(0f, 1f).pow(2.2f) * k
        val y = if (k <= 1f || x <= 0.8f) x else {
            val t = (x - 0.8f) / (k - 0.8f)
            val s = (k - 1f) * 5f
            0.8f + 0.2f * (1f + s) * t / (1f + s * t)
        }
        return y.pow(1 / 2.2f)
    }

    /** Courbe en S pivotant à 0,42 ; k<0 adoucit. Monotone pour k dans [-1, 1]. */
    internal fun sCurve(v: Float, k: Float): Float {
        if (k == 0f) return v
        val p = 0.42f
        val g = if (k > 0) 1f + 1.4f * k else 1f / (1f - 0.8f * k)
        return if (v < p) p * (v / p).pow(g) else 1f - (1f - p) * ((1f - v) / (1f - p)).pow(g)
    }

    private fun shoulder(v: Float, k: Float): Float {
        val a = 1f + 1.6f * k
        val s = v * a / (1f + v * (a - 1f))
        val t = smooth(0.35f, 0.95f, v)
        // N'agit que sur les hautes lumières ; conserve 0→0 et 1→1.
        return v + (s - v) * t * 0.6f
    }

    private fun saturate(rgb: FloatArray, s: Float) {
        val y = luma(rgb)
        for (i in 0..2) rgb[i] = y + (rgb[i] - y) * s
    }

    fun luma(rgb: FloatArray) = 0.2126f * rgb[0] + 0.7152f * rgb[1] + 0.0722f * rgb[2]

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
}
