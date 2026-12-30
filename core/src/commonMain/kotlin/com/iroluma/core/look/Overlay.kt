package com.iroluma.core.look

import kotlinx.serialization.Serializable

/** Affichage d'appareil. AUTO suit l'époque de la pellicule chargée. */
@Serializable enum class DisplayStyle { AUTO, CINE, CAMCORDER, MINIDV, DIGITAL, SURVEILLANCE }
@Serializable enum class DateOrder { YMD, DMY, MDY }
@Serializable enum class Corner { AUTO, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_RIGHT, TOP_LEFT }
@Serializable enum class Direction { AUTO, HORIZONTAL, VERTICAL }
@Serializable enum class DisplayColor(val argb: Long) { AUTO(0), ORANGE(0xFFFF9A3C), WHITE(0xFFF6F4EE), YELLOW(0xFFFFC838), GREEN(0xFF7DF59A), RED(0xFFFF4A3A) }
/** Témoins de l'appareil (REC, compteur, batterie, cadre) : absents, dans le viseur seul, ou aussi dans la vidéo. */
@Serializable enum class Indicators { OFF, VIEWFINDER, VIDEO }

/** Date et témoins posés sur l'image. La date est toujours enregistrée, comme avec un dos dateur. */
@Serializable
data class Overlay(
    val style: DisplayStyle = DisplayStyle.AUTO,
    val date: Boolean = false,
    val time: Boolean = false,
    val order: DateOrder = DateOrder.YMD,
    val corner: Corner = Corner.AUTO,
    val direction: Direction = Direction.AUTO,
    val color: DisplayColor = DisplayColor.AUTO,
    val indicators: Indicators = Indicators.OFF,
    /** Année affichée à la place de la vraie. `null` = la vraie. */
    val year: Int? = null,
    /** Les pellicules qui portaient toujours la date ([FilmProfile.dated]) l'écrivent sans qu'on la demande. */
    val tape: Boolean = true,
) {
    val stamped get() = date || time
    /** Le moteur a quelque chose à écrire dans l'image. */
    val baked get() = stamped || indicators == Indicators.VIDEO
    /** « Vidéo aussi » ne concerne que les vidéos : REC et compteur n'ont pas de sens sur une photo. La date, elle, reste. */
    val still get() = if (indicators == Indicators.VIDEO) copy(indicators = Indicators.OFF) else this
    fun on(film: FilmProfile): Overlay {
        val o = if (style != DisplayStyle.AUTO) this else copy(style = film.display.takeIf { it != DisplayStyle.AUTO } ?: DisplayStyle.CINE)
        return if (film.dated && tape && !stamped) o.copy(date = true, time = true) else o
    }
}

data class OsdClock(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int)
/** @param elapsed secondes filmées, ou `null` en attente. */
data class OsdState(val clock: OsdClock, val elapsed: Int?, val battery: Int?, val charging: Boolean = false)

/** Tracé SVG à remplir, ou à tirer au trait si [stroke] > 0. [halo] passe dessous : contour net, ou lueur si [soft]. */
class OsdPath(val data: String, val color: Int, val stroke: Float = 0f, val halo: Int = 0, val haloWidth: Float = 0f, val soft: Boolean = false,
    /** À dessiner tourné de [angle] degrés autour de l'origine déplacée en ([x], [y]). */
    val x: Float = 0f, val y: Float = 0f, val angle: Float = 0f,
) {
    fun turned(x: Float, y: Float, angle: Float) = OsdPath(data, color, stroke, halo, haloWidth, soft, x, y, angle)
}

/**
 * Dessine les affichages d'époque sous forme de tracés, communs au viseur (Compose) et au moteur vidéo.
 * Repère : le petit côté de l'image vaut 1000, origine en haut à gauche. Caractères originaux, sans police embarquée.
 */
object Osd {
    /** Une lueur se dessine en plusieurs traits translucides, de plus en plus larges. */
    const val SOFT = 5
    private const val M = 50f
    private const val RED = 0xFFE5231B.toInt()

    /** @param mark la signature IROLUMA occupe le coin bas droit : la date va ailleurs. */
    fun draw(o: Overlay, s: OsdState, w: Float, h: Float, date: Boolean, indicators: Boolean, mark: Boolean): List<OsdPath> {
        val out = ArrayList<OsdPath>()
        val pen = pen(o, out)
        if (indicators && o.indicators != Indicators.OFF) when (o.style) {
            DisplayStyle.CAMCORDER -> camcorder(pen, s, w)
            DisplayStyle.MINIDV -> miniDv(pen, s, w)
            DisplayStyle.DIGITAL -> digital(pen, s, w, h)
            DisplayStyle.SURVEILLANCE -> surveillance(pen, s, w)
            else -> cine(pen, s, w, h, mark)
        }
        if (date && o.stamped) {
            val lines = stampLines(o, s.clock)
            val old = o.style == DisplayStyle.CAMCORDER
            // Les vieux caméscopes écrivaient la date en plus grand que leurs témoins, un peu à l'intérieur de l'image.
            val pen = if (old) Dots(pen.color, 7.4f, true, out) else pen
            val at = place(o, w, h, mark)
            val step = pen.height * 1.45f
            val long = lines.maxOf { pen.width(it) }
            val framed = o.indicators != Indicators.OFF
            // À l'intérieur du cadre quand l'appareil en dessine un.
            val m = if (framed && (o.style == DisplayStyle.CINE || o.style == DisplayStyle.DIGITAL)) 74f else if (old) 84f else M
            val yTop = if (framed && o.style != DisplayStyle.SURVEILLANCE || at.vertical) M + 105f else M
            val first = out.size
            if (!at.vertical) {
                val y0 = if (at.top) yTop else h - m - pen.height - step * (lines.size - 1)
                lines.forEachIndexed { i, t -> pen.text(t, if (at.right) w - m - pen.width(t) else m, y0 + step * i) }
            } else {
                // Le texte est écrit à plat, puis tourné : tête vers le bord le plus proche.
                lines.forEachIndexed { i, t -> pen.text(t, if (at.right == at.top) 0f else long - pen.width(t), step * i) }
                // À gauche, la réserve de film du viseur ciné occupe déjà le bord.
                val x = if (at.right) w - m else if (framed && o.style == DisplayStyle.CINE) 160f else m
                val y = if (at.right) (if (at.top) yTop else h - m - long) else (if (at.top) yTop + long else h - m)
                for (k in first until out.size) out[k] = out[k].turned(x, y, if (at.right) 90f else -90f)
            }
        }
        return out
    }

    data class Place(val corner: Corner, val vertical: Boolean) {
        val top get() = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
        val right get() = corner == Corner.BOTTOM_RIGHT || corner == Corner.TOP_RIGHT
    }

    /**
     * Où va la date. En automatique, chaque appareil a sa place ; le dos dateur écrit de côté sur une image en hauteur,
     * comme quand on tournait l'appareil. Le coin bas droit est laissé à la signature [mark] quand elle est là.
     */
    fun place(o: Overlay, w: Float, h: Float, mark: Boolean): Place {
        val cine = o.style != DisplayStyle.CAMCORDER && o.style != DisplayStyle.MINIDV && o.style != DisplayStyle.DIGITAL && o.style != DisplayStyle.SURVEILLANCE
        val vertical = when (o.direction) { Direction.AUTO -> cine && h > w; Direction.HORIZONTAL -> false; Direction.VERTICAL -> true }
        val corner = when {
            o.corner != Corner.AUTO && !(mark && o.corner == Corner.BOTTOM_RIGHT) -> o.corner
            o.corner == Corner.AUTO && o.style == DisplayStyle.CAMCORDER -> Corner.BOTTOM_LEFT
            o.corner == Corner.AUTO && o.style == DisplayStyle.SURVEILLANCE -> Corner.TOP_LEFT
            !mark -> Corner.BOTTOM_RIGHT
            vertical -> Corner.TOP_RIGHT
            else -> Corner.BOTTOM_LEFT
        }
        return Place(corner, vertical)
    }

    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    private fun Int.two() = toString().padStart(2, '0')

    fun stampLines(o: Overlay, c: OsdClock): List<String> {
        val y = o.year ?: c.year
        val d = when (o.style) {
            // L'écriture des vieux caméscopes : « MAY.01 1988 ».
            DisplayStyle.CAMCORDER -> { val m = MONTHS[c.month - 1]; if (o.order == DateOrder.DMY) "${c.day.two()}.$m $y" else "$m.${c.day.two()} $y" }
            DisplayStyle.MINIDV -> ordered(o.order, "$y", c, " ") { "$it".padStart(2) }
            DisplayStyle.DIGITAL -> ordered(o.order, "$y", c, "/") { it.two() }
            DisplayStyle.SURVEILLANCE -> ordered(o.order, "$y", c, "-") { it.two() }
            else -> ordered(o.order, "'" + (y % 100).two(), c, " ") { "$it".padStart(2) }
        }
        // Heure sur douze heures, précédée de AM ou PM ; le jour en tête va avec vingt-quatre heures.
        val half = o.style == DisplayStyle.CAMCORDER && o.order != DateOrder.DMY
        val hour = if (half) ((c.hour + 11) % 12 + 1).toString().padStart(2) else if (o.style == DisplayStyle.CAMCORDER) c.hour.toString().padStart(2) else c.hour.two()
        val t = (if (half) (if (c.hour < 12) "AM  " else "PM  ") else "") + hour + ":" + c.minute.two() + if (o.style == DisplayStyle.MINIDV || o.style == DisplayStyle.SURVEILLANCE) ":" + c.second.two() else ""
        return when {
            // Un enregistreur de surveillance nomme sa caméra au-dessus de l'heure.
            o.style == DisplayStyle.SURVEILLANCE -> listOf("CAM 01", listOfNotNull(d.takeIf { o.date }, t.takeIf { o.time }).joinToString("  "))
            !o.time -> listOf(d.trim())
            !o.date -> listOf(t.trim())
            // Les caméscopes empilaient l'heure et la date ; les dos dateurs écrivaient sur une ligne.
            o.style == DisplayStyle.CAMCORDER -> listOf(t.trim(), d.trim())
            else -> listOf(d.trim() + "  " + t.trim())
        }
    }
    private inline fun ordered(o: DateOrder, y: String, c: OsdClock, sep: String, n: (Int) -> String) = when (o) {
        DateOrder.YMD -> listOf(y, n(c.month), n(c.day)); DateOrder.DMY -> listOf(n(c.day), n(c.month), y); DateOrder.MDY -> listOf(n(c.month), n(c.day), y)
    }.joinToString(sep)

    // ------------------------------------------------------------ Affichages

    /** Viseur Super 8 : cadre, réserve de film sur une échelle à aiguille, voyant de défilement. */
    private fun cine(p: Pen, s: OsdState, w: Float, h: Float, mark: Boolean) {
        val a = 34f; val r = 26f
        // Le cadre s'ouvre autour de la signature, dans le coin bas droit.
        if (mark) p.line("M${w - 276f} ${h - a}H${a + r}Q$a ${h - a} $a ${h - a - r}V${a + r}Q$a $a ${a + r} ${a}H${w - a - r}Q${w - a} $a ${w - a} ${a + r}V${h - 90f}", 3f)
        else p.line("M${a + r} ${a}H${w - a - r}Q${w - a} $a ${w - a} ${a + r}V${h - a - r}Q${w - a} ${h - a} ${w - a - r} ${h - a}H${a + r}Q$a ${h - a} $a ${h - a - r}V${a + r}Q$a $a ${a + r} ${a}Z", 3f)
        val x = 74f; val top = h * .3f; val span = h * .4f
        val ticks = StringBuilder()
        for (i in 0..15) { val y = top + span * i / 15f; ticks.append("M$x ${y}H${x + if (i % 5 == 0) 26f else 14f}") }
        p.line(ticks.toString(), 3f)
        for (i in 0..3) p.small("${15 - i * 5}", x + 38f, top + span * i / 3f - 10f, 20f)
        p.small("m", x + 40f, top - 58f, 20f)
        // Bobine de 15 mètres à 18 images par seconde : 200 secondes, puis une bobine neuve.
        val used = ((s.elapsed ?: 0) % 200) / 200f
        val y = top + span * used
        p.fill("M${x - 6f} ${y}L${x - 26f} ${y - 11f}V${y + 11f}Z", RED)
        if (s.elapsed != null) p.dot(w - 78f, 78f, 13f)
    }

    /** Caméscope VHS : gros caractères blancs cernés de noir. */
    private fun camcorder(p: Pen, s: OsdState, w: Float) {
        if (s.elapsed != null) { p.dot(M + 17f, M + 21f, 17f); p.text("REC", M + 48f, M) } else p.text("STBY", M, M)
        val t = counter(s.elapsed ?: 0); p.text(t, w - M - p.width(t), M)
        p.text("SP", M, M + 61f)
        s.battery?.let { battery(p, w - M - 74f, M + 63f, 74f, 32f, it, s.charging) }
    }

    /** MiniDV : batterie à gauche, état et code temporel à droite, voyant rouge. */
    private fun miniDv(p: Pen, s: OsdState, w: Float) {
        var x = M
        s.battery?.let { battery(p, x, M, 62f, 30f, it, s.charging); x += 78f; p.text("$it%", x, M); }
        val t = counter(s.elapsed ?: 0); val state = if (s.elapsed != null) "REC" else "STBY"
        val tx = w - M - p.width(t); val sx = tx - p.width(state) - 34f
        p.text(t, tx, M); p.text(state, sx, M)
        if (s.elapsed != null) p.dot(sx - 24f, M + 15f, 12f)
        p.text("SP", w - M - p.width("SP"), M + 50f)
    }

    /** Appareil numérique : repères d'angle fins et chronomètre. */
    private fun digital(p: Pen, s: OsdState, w: Float, h: Float) {
        val a = 30f; val l = 62f
        p.line("M$a ${a + l}V${a}H${a + l}M${w - a - l} ${a}H${w - a}V${a + l}M${w - a} ${h - a - l}V${h - a}H${w - a - l}M${a + l} ${h - a}H${a}V${h - a - l}", 3.5f)
        val y = 62f; val e = s.elapsed ?: 0
        if (s.elapsed != null) p.dot(76f, y + 15f, 12f)
        p.text((e / 3600).two() + ":" + (e / 60 % 60).two() + ":" + (e % 60).two(), if (s.elapsed != null) 102f else 64f, y)
        s.battery?.let { battery(p, w - 64f - 62f, y, 62f, 30f, it, s.charging) }
    }

    /** Enregistreur de surveillance : voyant et batterie, le reste est dans la date. */
    private fun surveillance(p: Pen, s: OsdState, w: Float) {
        val x = w - M - p.width("REC")
        if (s.elapsed != null) { p.text("REC", x, M); p.dot(x - 26f, M + 18f, 13f) } else s.battery?.let { battery(p, w - M - 62f, M, 62f, 30f, it, s.charging) }
    }

    private fun counter(e: Int) = "${e / 3600}:" + (e / 60 % 60).two() + ":" + (e % 60).two()

    private fun battery(p: Pen, x: Float, y: Float, w: Float, h: Float, percent: Int, charging: Boolean) {
        // En charge : un éclair à gauche de la pile.
        if (charging) { val u = h / 30f; val l = x - 26f * u; p.fill("M${l + 11 * u} ${y}L${l} ${y + 17 * u}H${l + 8 * u}L${l + 5 * u} ${y + 30 * u}L${l + 17 * u} ${y + 11 * u}H${l + 9 * u}Z", p.color) }
        p.line("M$x ${y}H${x + w - 8f}V${y + h}H${x}ZM${x + w} ${y + h * .32f}V${y + h * .68f}", 4f)
        val n = ((percent.coerceIn(0, 100) + 24) / 25).coerceAtLeast(1); val cell = (w - 8f - 12f) / 4f
        val b = StringBuilder(); for (i in 0 until n) rect(b, x + 7f + i * cell, y + 7f, cell - 3f, h - 14f)
        p.fill(b.toString(), if (percent <= 15) RED else p.color)
    }

    // ------------------------------------------------------------ Écriture

    private abstract class Pen(val color: Int, val height: Float, val out: MutableList<OsdPath>) {
        abstract fun width(t: String): Float
        abstract fun text(t: String, x: Float, y: Float)
        val shade = 0xB8000000.toInt()
        fun line(d: String, w: Float) { out += OsdPath(d, color, w, 0x70000000, w + 4f) }
        fun fill(d: String, c: Int) { out += OsdPath(d, c, 0f, shade, 4f) }
        fun dot(x: Float, y: Float, r: Float) = fill("M${x - r} ${y}A$r $r 0 1 1 ${x + r} ${y}A$r $r 0 1 1 ${x - r} ${y}Z", RED)
        fun small(t: String, x: Float, y: Float, h: Float) { out += OsdPath(strokes(t, x, y, h), color, h * .13f, 0x70000000, h * .13f + 4f) }
    }

    private fun pen(o: Overlay, out: MutableList<OsdPath>): Pen {
        fun c(auto: DisplayColor) = (if (o.color == DisplayColor.AUTO) auto else o.color).argb.toInt()
        return when (o.style) {
            DisplayStyle.CAMCORDER -> Dots(c(DisplayColor.WHITE), 6f, false, out)
            DisplayStyle.MINIDV -> Dots(c(DisplayColor.WHITE), 4.4f, true, out)
            DisplayStyle.SURVEILLANCE -> Dots(c(DisplayColor.WHITE), 5f, false, out)
            DisplayStyle.DIGITAL -> Thin(c(DisplayColor.YELLOW), 30f, out)
            else -> Segments(c(DisplayColor.ORANGE), 40f, out)
        }
    }

    /** Dos dateur : sept segments lumineux, avec la lueur qu'ils laissaient dans la gélatine. */
    private class Segments(color: Int, h: Float, out: MutableList<OsdPath>) : Pen(color, h, out) {
        private val w = h * .52f; private val gap = h * .24f
        private fun advance(c: Char) = when (c) { ' ' -> h() * .36f; ':', '\'' -> h() * .12f + gap; else -> w + gap }
        private fun h() = height
        override fun width(t: String) = t.sumOf { advance(it).toDouble() }.toFloat() - gap
        override fun text(t: String, x: Float, y: Float) {
            val b = StringBuilder(); var cx = x; val k = height * .062f
            for (c in t) {
                when (c) {
                    ':' -> { rect(b, cx, y + height * .27f, k * 2, k * 2); rect(b, cx, y + height * .63f, k * 2, k * 2) }
                    '\'' -> rect(b, cx, y, k * 2, height * .26f)
                    in '0'..'9' -> {
                        val m = SEGMENTS[c - '0']; val half = height / 2
                        for (i in 0..6) if (m shr i and 1 == 1) when (i) {
                            0 -> bar(b, cx, y, w, k, true); 1 -> bar(b, cx + w, y, half, k, false); 2 -> bar(b, cx + w, y + half, half, k, false)
                            3 -> bar(b, cx, y + height, w, k, true); 4 -> bar(b, cx, y + half, half, k, false); 5 -> bar(b, cx, y, half, k, false); 6 -> bar(b, cx, y + half, w, k, true)
                        }
                    }
                }
                cx += advance(c)
            }
            // La lueur est plus rouge que le trait.
            val glow = (color and 0xFFFFFF) and 0xFF7FFF or 0x2E000000
            out += OsdPath(b.toString(), color, 0f, glow, height * .5f, soft = true)
        }
        private fun bar(b: StringBuilder, x: Float, y: Float, l: Float, k: Float, flat: Boolean) {
            val g = k * .35f
            if (flat) b.append("M${x + g} ${y}L${x + g + k} ${y - k}H${x + l - g - k}L${x + l - g} ${y}L${x + l - g - k} ${y + k}H${x + g + k}Z")
            else b.append("M$x ${y + g}L${x + k} ${y + g + k}V${y + l - g - k}L$x ${y + l - g}L${x - k} ${y + l - g - k}V${y + g + k}Z")
        }
        private companion object { val SEGMENTS = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F) }
    }

    /** Générateur de caractères vidéo : grille 5 × 7, adoucie d'un cran pour les appareils plus récents. */
    private class Dots(color: Int, private val px: Float, private val fine: Boolean, out: MutableList<OsdPath>) : Pen(color, px * 7, out) {
        override fun width(t: String) = (t.length * 6 - 1) * px
        override fun text(t: String, x: Float, y: Float) {
            val b = StringBuilder()
            t.forEachIndexed { i, c -> glyph(b, GLYPHS[c] ?: return@forEachIndexed, x + i * 6 * px, y) }
            out += OsdPath(b.toString(), color, 0f, shade, px * (if (fine) 1.1f else 1.5f))
        }
        private fun glyph(b: StringBuilder, g: String, x: Float, y: Float) {
            fun on(c: Int, r: Int) = c in 0..4 && r in 0..6 && (g.substring(c * 2, c * 2 + 2).toInt(16) shr r and 1) == 1
            val n = if (fine) 2 else 1; val d = px / n
            for (r in 0 until 7 * n) {
                var start = -1
                for (c in 0..5 * n) {
                    val lit = c < 5 * n && if (!fine) on(c, r) else {
                        // Agrandissement par deux avec coins arrondis selon les voisins.
                        val cc = c / 2; val rr = r / 2; val dx = if (c % 2 == 0) -1 else 1; val dy = if (r % 2 == 0) -1 else 1
                        val a = on(cc + dx, rr); val v = on(cc, rr + dy)
                        if (a == v && a != on(cc - dx, rr) && v != on(cc, rr - dy)) a else on(cc, rr)
                    }
                    if (lit && start < 0) start = c
                    if (!lit && start >= 0) { rect(b, x + start * d, y + r * d, (c - start) * d, d); start = -1 }
                }
            }
        }
    }

    private class Thin(color: Int, h: Float, out: MutableList<OsdPath>) : Pen(color, h, out) {
        override fun width(t: String) = strokeWidth(t, height)
        override fun text(t: String, x: Float, y: Float) { out += OsdPath(strokes(t, x, y, height), color, height * .125f, 0x90000000.toInt(), height * .125f + 5f) }
    }

    private fun narrow(c: Char) = c == ':' || c == ' '
    private fun strokeWidth(t: String, h: Float) = t.sumOf { if (narrow(it)) 4.5 else 8.4 }.toFloat() * h / 10f - 2.4f * h / 10f
    private fun strokes(t: String, x: Float, y: Float, h: Float): String {
        val b = StringBuilder(); var cx = x; val k = h / 10f
        for (c in t) {
            LINES[c]?.split('|')?.forEach { l -> l.split(' ').forEachIndexed { i, p -> val (a, d) = p.split(','); b.append(if (i == 0) 'M' else 'L').append(cx + a.toFloat() * k).append(' ').append(y + d.toFloat() * k) } }
            cx += (if (narrow(c)) 4.5f else 8.4f) * k
        }
        return b.toString()
    }
    private fun rect(b: StringBuilder, x: Float, y: Float, w: Float, h: Float) { b.append("M$x ${y}H${x + w}V${y + h}H${x}Z") }

    /** Colonnes de cinq octets, bit 0 en haut. */
    private val GLYPHS = mapOf(
        '0' to "3E5149453E", '1' to "00427F4000", '2' to "4261514946", '3' to "2141454B31", '4' to "1814127F10", '5' to "2745454539", '6' to "3C4A494930", '7' to "0171090503", '8' to "3649494936", '9' to "064949291E",
        'A' to "7E1111117E", 'B' to "7F49494936", 'C' to "3E41414122", 'D' to "7F4141221C", 'E' to "7F49494941", 'F' to "7F09090901", 'G' to "3E4149497A", 'J' to "2040413F01", 'L' to "7F40404040", 'M' to "7F020C027F", '.' to "0000600000", '-' to "0008080800", 
        'N' to "7F0408107F", 'O' to "3E4141413E", 'P' to "7F09090906", 'R' to "7F09192946", 'S' to "4649494931", 'T' to "01017F0101", 'U' to "3F4040403F", 'V' to "1F2040201F", 'Y' to "0708700807", ':' to "0036360000", '%' to "2313086462",
    )
    private val LINES = mapOf(
        '0' to "1.5,0 4.5,0 6,1.5 6,8.5 4.5,10 1.5,10 0,8.5 0,1.5 1.5,0", '1' to "1.2,1.8 3.2,0 3.2,10", '2' to "0,1.7 1.5,0 4.5,0 6,1.5 6,3.6 0,10 6,10",
        '3' to "0,1.2 1.4,0 4.5,0 6,1.4 6,3.5 4.6,4.8 2.5,4.8|4.6,4.8 6,6.2 6,8.6 4.5,10 1.5,10 0,8.6", '4' to "4.5,10 4.5,0 0,6.8 6,6.8",
        '5' to "5.6,0 0.6,0 0.3,4.5 1.7,3.8 4.4,3.8 6,5.4 6,8.4 4.4,10 1.5,10 0,8.7", '6' to "5.4,1 4.3,0 1.6,0 0,1.6 0,8.4 1.5,10 4.5,10 6,8.4 6,5.8 4.5,4.4 1.5,4.4 0,5.8",
        '7' to "0,0 6,0 2.2,10", '8' to "1.6,0 4.4,0 5.7,1.3 5.7,3.4 4.4,4.7 1.6,4.7 0.3,3.4 0.3,1.3 1.6,0|1.6,4.7 0,6.2 0,8.5 1.5,10 4.5,10 6,8.5 6,6.2 4.4,4.7",
        '9' to "0.6,9 1.7,10 4.4,10 6,8.4 6,1.6 4.5,0 1.5,0 0,1.6 0,4.2 1.5,5.6 4.5,5.6 6,4.2", '/' to "0.6,10.6 5.4,-0.6", ':' to "1,3 1,3.1|1,7.6 1,7.7",
        'm' to "0,10 0,4|0,5.2 1.5,4 3,5.2 3,10|3,5.2 4.5,4 6,5.2 6,10",
    )
}
