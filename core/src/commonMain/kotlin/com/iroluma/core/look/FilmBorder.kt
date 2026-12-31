package com.iroluma.core.look

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.math.roundToInt
import kotlin.math.sin

/** Bord visible de la pellicule. */
@Serializable enum class BorderKind { NONE, PERFORATED, SUPER8, GATE, PAPER }
@Serializable enum class BorderColor(val argb: Long, /** Lumière vue par les perforations, ou table sombre sous un film clair. */ val hole: Long) {
    BLACK(0xFF0C0B0A, 0xFFEFE9DA), AMBER(0xFF6E3516, 0xFFF3E3C4), WHITE(0xFFF7F5EF, 0xFF1B1917), CREAM(0xFFE9DDC5, 0xFF1F1B16)
}

/** Bordure posée sur l'image, sans la réduire. Mêmes unités que [Osd] : le petit côté vaut 1000. */
@Serializable
data class FilmBorder(val kind: BorderKind = BorderKind.NONE, /** De 0 à 1. */ val width: Float = .4f, val color: BorderColor = BorderColor.BLACK, /** Support d'un négatif posé sur une table lumineuse. */ @Transient val base: Int = 0) {
    class Insets(val left: Float, val top: Float, val right: Float, val bottom: Float)

    val visible get() = kind != BorderKind.NONE

    /** Épaisseur sur chaque bord. Ce qui s'écrit sur l'image reste à l'intérieur. */
    fun insets(w: Float, h: Float): Insets {
        val t = 22f + 68f * width.coerceIn(0f, 1f)
        return when (kind) {
            BorderKind.NONE -> Insets(0f, 0f, 0f, 0f)
            // Les perforations suivent les grands côtés, comme sur une bande 35 mm.
            BorderKind.PERFORATED -> { val a = t * 1.5f; val b = t * .3f; if (w > h) Insets(b, a, b, a) else Insets(a, b, a, b) }
            BorderKind.SUPER8 -> Insets(t * 1.6f, t * .7f, t * .7f, t * .7f)
            BorderKind.GATE, BorderKind.PAPER -> Insets(t, t, t, t)
        }
    }

    fun draw(w: Float, h: Float): List<OsdPath> {
        if (!visible) return emptyList()
        val i = insets(w, h); val out = ArrayList<OsdPath>(2); val ink = if (base != 0) base else color.argb.toInt(); val light = if (base != 0) TABLE else color.hole.toInt()
        val radius = when (kind) { BorderKind.PERFORATED -> 16f; BorderKind.SUPER8 -> 64f; BorderKind.GATE -> 38f; else -> 0f }
        out += OsdPath("M0 0H${w}V${h}H0Z" + window(i.left, i.top, w - i.right, h - i.bottom, radius, if (kind == BorderKind.GATE) 1f else 0f), ink)
        val holes = StringBuilder()
        if (kind == BorderKind.PERFORATED) {
            val across = w > h; val band = if (across) i.top else i.left; val length = if (across) w else h
            val n = (length / (band * .66f)).roundToInt().coerceAtLeast(1); val pitch = length / n
            val a = band * .5f; val b = pitch * .56f
            for (k in 0 until n) { val c = pitch * (k + .5f)
                for (side in listOf(band * .5f, (if (across) h else w) - band * .5f)) if (across) hole(holes, c, side, b, a) else hole(holes, side, c, a, b)
            }
        } else if (kind == BorderKind.SUPER8) hole(holes, i.left * .47f, h / 2, i.left * .5f, i.left * .72f)
        if (holes.isNotEmpty()) out += OsdPath(holes.toString(), light)
        return out
    }

    private fun hole(b: StringBuilder, x: Float, y: Float, w: Float, h: Float) {
        val r = minOf(w, h) * .24f; val l = x - w / 2; val t = y - h / 2; val e = l + w; val d = t + h
        b.append("M${l + r} ${t}H${e - r}Q$e $t $e ${t + r}V${d - r}Q$e $d ${e - r} ${d}H${l + r}Q$l $d $l ${d - r}V${t + r}Q$l $t ${l + r} ${t}Z")
    }

    /** Ouverture de l'image, tracée en sens inverse du contour pour rester vide. [rough] : bord limé, jamais tout à fait droit. */
    private fun window(l: Float, t: Float, r: Float, b: Float, q: Float, rough: Float): String {
        val s = StringBuilder("M${l + q} $t")
        fun side(x0: Float, y0: Float, x1: Float, y1: Float, seed: Float) {
            if (rough > 0f) { val n = ((kotlin.math.abs(x1 - x0) + kotlin.math.abs(y1 - y0)) / 26f).roundToInt().coerceAtLeast(2)
                for (k in 1 until n) { val f = k / n.toFloat(); val d = rough * (2.4f * sin(k * .53f + seed) + 1.5f * sin(k * 1.71f + seed * 3)); val x = x0 + (x1 - x0) * f; val y = y0 + (y1 - y0) * f
                    s.append(if (x0 == x1) "L${x + d} $y" else "L$x ${y + d}") } }
            s.append("L$x1 $y1")
        }
        s.append("Q$l $t $l ${t + q}"); side(l, t + q, l, b - q, 1f)
        s.append("Q$l $b ${l + q} $b"); side(l + q, b, r - q, b, 2f)
        s.append("Q$r $b $r ${b - q}"); side(r, b - q, r, t + q, 3f)
        s.append("Q$r $t ${r - q} $t"); side(r - q, t, l + q, t, 4f)
        return s.append("Z").toString()
    }

    companion object {
        private const val TABLE = 0xFFFDFBF4.toInt()
        /** Bord d'un vrai négatif : masque orangé en couleur, gris clair en noir et blanc. */
        fun negative(colour: Boolean) = FilmBorder(BorderKind.PERFORATED, .62f, base = if (colour) 0xFFDB8148.toInt() else 0xFFC9CAC7.toInt())
    }
}
