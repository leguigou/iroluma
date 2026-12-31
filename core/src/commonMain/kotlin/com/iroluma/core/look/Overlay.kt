package com.iroluma.core.look

import kotlinx.serialization.Serializable

/** Affichage d'appareil. AUTO suit l'époque de la pellicule chargée. */
@Serializable enum class DisplayStyle { AUTO, CINE, CAMCORDER, MINIDV, DIGITAL, SURVEILLANCE }
@Serializable enum class DateOrder { YMD, DMY, MDY }
@Serializable enum class Corner { AUTO, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_RIGHT, TOP_LEFT }
@Serializable enum class Direction { AUTO, HORIZONTAL, VERTICAL }
@Serializable enum class DisplayColor(val argb: Long) { AUTO(0), ORANGE(0xFFFF9A3C), WHITE(0xFFF6F4EE), YELLOW(0xFFFFC838), GREEN(0xFF7DF59A), RED(0xFFFF4A3A), CUSTOM(0) }
/** Écriture de la date, indépendante de l'appareil. AUTO suit l'appareil. */
@Serializable enum class StampFont { AUTO, VHS, DIGITAL, FILM }
/** Centre de la date, en part de l'image : 0 à gauche ou en haut, 1 à droite ou en bas. */
@Serializable data class Spot(val x: Float, val y: Float)
/** Texte libre, écrit comme un titre de caméscope. [size] va de 0 à 1 ; un texte trop long se resserre pour rester entier. */
@Serializable data class Caption(val text: String, val spot: Spot = Spot(.5f, .5f), val size: Float = .4f)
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
    /** Date choisie : mois et jour, avec [year]. */
    val month: Int? = null,
    val day: Int? = null,
    val font: StampFont = StampFont.AUTO,
    /** Place choisie au doigt ; [corner] ne compte plus. */
    val spot: Spot? = null,
    /** Teinte (0-359) et force (0-100) de [DisplayColor.CUSTOM]. */
    val hue: Int = 200,
    val vivid: Int = 70,
    /** Des écritures, pas de la bordure. */
    val opacity: Float = 1f,
    /** Compteur de bande écrit avec la date. Les témoins de l'appareil ne le répètent alors pas. */
    val counter: Boolean = false,
    val border: FilmBorder = FilmBorder(),
    /** Les pellicules qui portaient toujours la date ([FilmProfile.dated]) l'écrivent sans qu'on la demande. */
    val tape: Boolean = true,
    /** Textes libres, [Osd.MAX_CAPTIONS] au plus. */
    val captions: List<Caption> = emptyList(),
) {
    val stamped get() = date || time || counter
    /** Appareil dont la date prend l'écriture. */
    val lettering get() = when (font) { StampFont.AUTO -> style; StampFont.VHS -> DisplayStyle.CAMCORDER; StampFont.DIGITAL -> DisplayStyle.DIGITAL; StampFont.FILM -> DisplayStyle.CINE }
    /** Le moteur a quelque chose à écrire dans l'image. */
    val baked get() = stamped || indicators == Indicators.VIDEO || border.visible || captions.any { it.text.isNotBlank() }
    /** « Vidéo aussi » ne concerne que les vidéos : REC et compteur n'ont pas de sens sur une photo. La date et la bordure, elles, restent. */
    val still get() = copy(indicators = if (indicators == Indicators.VIDEO) Indicators.OFF else indicators, counter = false)
    fun on(film: FilmProfile): Overlay {
        var o = if (style != DisplayStyle.AUTO) this else copy(style = film.display.takeIf { it != DisplayStyle.AUTO } ?: DisplayStyle.CINE)
        // Un négatif montre toujours ses perforations ; un tirage a déjà son bord de papier.
        if (film.frame == PrintFrame.NEGATIVE) o = o.copy(border = FilmBorder.negative(film.look.color.monoMix == null))
        else if (film.frame != null && border.visible) o = o.copy(border = FilmBorder())
        return if (film.dated && tape && !date && !time) o.copy(date = true, time = true) else o
    }
}

data class OsdClock(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int)
/** @param elapsed secondes filmées, ou `null` en attente. */
data class OsdState(val clock: OsdClock, val elapsed: Int?, val battery: Int?, val charging: Boolean = false,
    /** En photo, aucun film ne défile : la réserve disparaît. */ val photo: Boolean = false)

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
        // Tout s'écrit à l'intérieur de la bordure.
        val i = o.border.insets(w, h); val iw = w - i.left - i.right; val ih = h - i.top - i.bottom
        if (indicators && o.indicators != Indicators.OFF) {
            val pen = pen(o, o.style, out)
            when (o.style) {
                DisplayStyle.CAMCORDER -> camcorder(pen, s, iw, !o.counter)
                DisplayStyle.MINIDV -> miniDv(pen, s, iw, !o.counter)
                DisplayStyle.DIGITAL -> digital(pen, s, iw, ih, !o.counter)
                DisplayStyle.SURVEILLANCE -> surveillance(pen, s, iw)
                else -> cine(pen, s, iw, ih, mark)
            }
        }
        if (date && o.stamped) {
            val pen = stampPen(o, out); val l = layout(o, s, iw, ih, mark, pen)
            val first = out.size
            l.lines.forEachIndexed { k, t -> pen.text(t, l.indents[k], pen.height * 1.45f * k) }
            for (k in first until out.size) out[k] = out[k].turned(l.x, l.y, l.angle)
        }
        if (date) for (c in o.captions) captionPen(o, c, iw, out)?.let { pen -> val b = captionBlock(c, pen, iw, ih, mark); pen.text(c.text.trim(), b.x, b.y) }
        if (o.border.visible) for (k in out.indices) out[k] = out[k].run { turned(x + i.left, y + i.top, angle) }
        return out
    }

    /** Rectangle occupé par la date, dans l'image entière. */
    class Block(val x: Float, val y: Float, val w: Float, val h: Float)
    fun block(o: Overlay, s: OsdState, w: Float, h: Float, mark: Boolean): Block? {
        if (!o.stamped) return null
        val i = o.border.insets(w, h); val b = layout(o, s, w - i.left - i.right, h - i.top - i.bottom, mark, stampPen(o, ArrayList())).block
        return Block(b.x + i.left, b.y + i.top, b.w, b.h)
    }

    /** Rectangle occupé par un texte libre, ou `null` s'il est vide. */
    fun block(o: Overlay, c: Caption, w: Float, h: Float, mark: Boolean): Block? {
        val i = o.border.insets(w, h); val iw = w - i.left - i.right
        val b = captionBlock(c, captionPen(o, c, iw, ArrayList()) ?: return null, iw, h - i.top - i.bottom, mark)
        return Block(b.x + i.left, b.y + i.top, b.w, b.h)
    }

    const val MAX_CAPTIONS = 3
    const val CAPTION_LENGTH = 24

    private fun captionPen(o: Overlay, c: Caption, w: Float, out: MutableList<OsdPath>): Pen? {
        val n = c.text.trim().length; if (n == 0) return null
        return Dots(stampPen(o, out).color, minOf(5f + 11f * c.size.coerceIn(0f, 1f), (w - 2 * EDGE) / (n * 6 - 1)), true, out)
    }
    private fun captionBlock(c: Caption, pen: Pen, w: Float, h: Float, mark: Boolean) = settle(c.spot, pen.width(c.text.trim()), pen.height, w, h, mark)

    /** Ce que le générateur de caractères sait écrire : capitales sans accent, chiffres et ponctuation courante. */
    fun writable(text: String): String = buildString {
        for (c in text.uppercase()) {
            val i = ACCENTS.indexOf(c)
            when { c == ' ' || c in GLYPHS -> append(c); i >= 0 -> append(PLAIN[i]); c == 'Œ' -> append("OE"); c == 'Æ' -> append("AE"); c == '’' -> append('\''); c == '▶' -> append('>') }
        }
    }.take(CAPTION_LENGTH)
    private const val ACCENTS = "ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖØÙÚÛÜÝŸ"
    private const val PLAIN = "AAAAAACEEEEIIIINOOOOOOUUUUYY"

    /** Pose un bloc centré sur [at], entier dans l'image et hors de la signature. */
    private fun settle(at: Spot, bw: Float, bh: Float, w: Float, h: Float, mark: Boolean): Block {
        val left = (at.x * w - bw / 2).coerceIn(EDGE, maxOf(EDGE, w - bw - EDGE)); val y = (at.y * h - bh / 2).coerceIn(EDGE, maxOf(EDGE, h - bh - EDGE))
        return Block(left, if (mark && left + bw > w - MARK_W && y + bh > h - MARK_H) maxOf(EDGE, h - MARK_H - bh) else y, bw, bh)
    }

    /** Place occupée par la signature, bord compris. */
    private const val MARK_W = 276f
    private const val MARK_H = 92f
    /** Marge la plus étroite d'une date placée au doigt. */
    private const val EDGE = 28f

    private class Layout(val lines: List<String>, val indents: FloatArray, val x: Float, val y: Float, val angle: Float, val block: Block)

    private fun layout(o: Overlay, s: OsdState, w: Float, h: Float, mark: Boolean, pen: Pen): Layout {
        val lines = stampLines(o, s.clock, s.elapsed); val old = o.lettering == DisplayStyle.CAMCORDER
        val at = place(o, w, h, mark)
        val long = lines.maxOf { pen.width(it) }; val high = pen.height * (1 + 1.45f * (lines.size - 1))
        val framed = o.indicators != Indicators.OFF
        val bw = if (at.vertical) high else long; val bh = if (at.vertical) long else high
        val right = o.spot?.let { it.x > .5f } ?: at.right
        val left: Float; val top: Float
        if (o.spot != null) {
            val b = settle(o.spot, bw, bh, w, h, mark); left = b.x; top = b.y
        } else {
            // À l'intérieur du cadre quand l'appareil en dessine un. Les vieux caméscopes écrivaient un peu à l'intérieur de l'image.
            val m = if (framed && (o.style == DisplayStyle.CINE || o.style == DisplayStyle.DIGITAL)) 74f else if (old) 84f else M
            val yTop = if (framed && o.style != DisplayStyle.SURVEILLANCE || at.vertical) M + 105f else M
            // À gauche, la réserve de film du viseur ciné occupe déjà le bord.
            val side = if (at.vertical && !at.right && framed && o.style == DisplayStyle.CINE) 160f else m
            left = if (at.right) w - m - bw else side
            top = if (at.top) yTop else h - m - bh
        }
        // Couché, le texte est aligné sur son bord. Debout, il est écrit à plat puis tourné : tête vers le bord le plus proche.
        val flush = if (!at.vertical) right else right != (if (o.spot != null) o.spot.y < .5f else at.top)
        val indents = FloatArray(lines.size) { if (flush) long - pen.width(lines[it]) else 0f }
        val x = if (at.vertical && right) left + bw else left
        val y = if (at.vertical && !right) top + bh else top
        return Layout(lines, indents, x, y, if (!at.vertical) 0f else if (right) 90f else -90f, Block(left, top, bw, bh))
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
        val style = o.lettering; val cine = style == DisplayStyle.CINE || style == DisplayStyle.AUTO
        val vertical = when (o.direction) { Direction.AUTO -> cine && h > w; Direction.HORIZONTAL -> false; Direction.VERTICAL -> true }
        val corner = when {
            o.corner != Corner.AUTO && !(mark && o.corner == Corner.BOTTOM_RIGHT) -> o.corner
            o.corner == Corner.AUTO && style == DisplayStyle.CAMCORDER -> Corner.BOTTOM_LEFT
            o.corner == Corner.AUTO && style == DisplayStyle.SURVEILLANCE -> Corner.TOP_LEFT
            !mark -> Corner.BOTTOM_RIGHT
            vertical -> Corner.TOP_RIGHT
            else -> Corner.BOTTOM_LEFT
        }
        return Place(corner, vertical)
    }

    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    private fun Int.two() = toString().padStart(2, '0')

    fun daysIn(year: Int, month: Int) = when (month) { 2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

    fun stampLines(o: Overlay, now: OsdClock, elapsed: Int? = null): List<String> {
        val style = o.lettering; val y = o.year ?: now.year; val month = (o.month ?: now.month).coerceIn(1, 12)
        val c = now.copy(year = y, month = month, day = (o.day ?: now.day).coerceIn(1, daysIn(y, month)))
        val d = when (style) {
            // L'écriture des vieux caméscopes : « MAY.01 1988 ».
            DisplayStyle.CAMCORDER -> { val m = MONTHS[c.month - 1]; if (o.order == DateOrder.DMY) "${c.day.two()}.$m $y" else "$m.${c.day.two()} $y" }
            DisplayStyle.MINIDV -> ordered(o.order, "$y", c, " ") { "$it".padStart(2) }
            DisplayStyle.DIGITAL -> ordered(o.order, "$y", c, "/") { it.two() }
            DisplayStyle.SURVEILLANCE -> ordered(o.order, "$y", c, "-") { it.two() }
            else -> ordered(o.order, "'" + (y % 100).two(), c, " ") { "$it".padStart(2) }
        }
        // Heure sur douze heures, précédée de AM ou PM ; le jour en tête va avec vingt-quatre heures.
        val half = style == DisplayStyle.CAMCORDER && o.order != DateOrder.DMY
        val hour = if (half) ((c.hour + 11) % 12 + 1).toString().padStart(2) else if (style == DisplayStyle.CAMCORDER) c.hour.toString().padStart(2) else c.hour.two()
        val t = (if (half) (if (c.hour < 12) "AM  " else "PM  ") else "") + hour + ":" + c.minute.two() + if (style == DisplayStyle.MINIDV || style == DisplayStyle.SURVEILLANCE) ":" + c.second.two() else ""
        val written = when {
            !o.date && !o.time -> emptyList()
            // Un enregistreur de surveillance nomme sa caméra au-dessus de l'heure.
            style == DisplayStyle.SURVEILLANCE -> listOf("CAM 01", listOfNotNull(d.takeIf { o.date }, t.takeIf { o.time }).joinToString("  "))
            !o.time -> listOf(d.trim())
            !o.date -> listOf(t.trim())
            // Les caméscopes empilaient l'heure et la date ; les dos dateurs écrivaient sur une ligne.
            style == DisplayStyle.CAMCORDER -> listOf(t.trim(), d.trim())
            else -> listOf(d.trim() + "  " + t.trim())
        }
        return if (o.counter) written + counter(elapsed ?: 0) else written
    }

    /** Date écrite au crayon, centrée en [x]. */
    fun pencil(c: OsdClock, order: DateOrder, x: Float, y: Float, h: Float): OsdPath {
        val t = ordered(order, "${c.year}", c, " / ") { it.two() }
        return OsdPath(strokes(t, x - strokeWidth(t, h) / 2, y, h), 0xFFE9E1D0.toInt(), h * .085f)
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
        if (s.photo) return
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

    /**
     * Échelle de distance du viseur photo, à la place de la réserve de film. L'aiguille est dessinée à part : elle glisse.
     * Un objectif non étalonné n'a pas de chiffres, seulement une fleur pour le près et une montagne pour le loin.
     */
    fun distance(o: Overlay, h: Float, metric: Boolean, shift: Float = 0f): List<OsdPath> {
        val out = ArrayList<OsdPath>(); val p = Segments(ink(o, DisplayColor.ORANGE), 40f, out)
        val x = SCALE_X + shift; val ticks = StringBuilder()
        fun tick(at: Float, long: Boolean) { val y = distanceY(at, h); ticks.append("M$x ${y}H${x + if (long) 26f else 14f}") }
        for (i in 0..10) tick(i / 10f, i % 2 == 0)
        p.line(ticks.toString(), 3f)
        val far = distanceY(1f, h); val near = distanceY(0f, h); val l = x + 38f
        if (metric) {
            for (m in Distance.MARKS) { val y = distanceY(Distance.at(m), h); if (m.isInfinite()) p.line("M${l + 14f} ${y}C${l + 7f} ${y - 11f} $l ${y - 9f} $l ${y}C$l ${y + 9f} ${l + 7f} ${y + 11f} ${l + 14f} ${y}C${l + 21f} ${y - 11f} ${l + 28f} ${y - 9f} ${l + 28f} ${y}C${l + 28f} ${y + 9f} ${l + 21f} ${y + 11f} ${l + 14f} ${y}Z", 2.6f) else p.small(if (m < 1f) "." + (m * 10).toInt() else "${m.toInt()}", l, y - 10f, 20f) }
            p.small("m", l + 2f, far - 58f, 20f)
        } else {
            p.line("M$l ${far + 11f}L${l + 12f} ${far - 11f}L${l + 20f} ${far + 3f}L${l + 25f} ${far - 4f}L${l + 34f} ${far + 11f}Z", 2.6f)
            // Quatre pétales et une tige.
            val c = l + 13f; val y = near - 6f; val r = 4.2f; val flower = StringBuilder("M$c ${y + 11f}V${y + 21f}")
            for ((dx, dy) in listOf(-6f to 0f, 6f to 0f, 0f to -6f, 0f to 6f)) flower.append("M${c + dx - r} ${y + dy}A$r $r 0 1 1 ${c + dx + r} ${y + dy}A$r $r 0 1 1 ${c + dx - r} ${y + dy}Z")
            p.line(flower.toString(), 2.4f)
        }
        return out
    }
    fun distanceY(at: Float, h: Float) = h * (.7f - .4f * at)
    const val SCALE_X = 74f

    /** Caméscope VHS : gros caractères blancs cernés de noir. */
    private fun camcorder(p: Pen, s: OsdState, w: Float, count: Boolean) {
        if (s.elapsed != null) { p.dot(M + 17f, M + 21f, 17f); p.text("REC", M + 48f, M) } else p.text("STBY", M, M)
        if (count) { val t = counter(s.elapsed ?: 0); p.text(t, w - M - p.width(t), M) }
        p.text("SP", M, M + 61f)
        s.battery?.let { battery(p, w - M - 74f, M + 63f, 74f, 32f, it, s.charging) }
    }

    /** MiniDV : batterie à gauche, état et code temporel à droite, voyant rouge. */
    private fun miniDv(p: Pen, s: OsdState, w: Float, count: Boolean) {
        var x = M
        s.battery?.let { battery(p, x, M, 62f, 30f, it, s.charging); x += 78f; p.text("$it%", x, M); }
        val t = counter(s.elapsed ?: 0); val state = if (s.elapsed != null) "REC" else "STBY"
        val tx = w - M - p.width(t); val sx = if (count) tx - p.width(state) - 34f else w - M - p.width(state)
        if (count) p.text(t, tx, M)
        p.text(state, sx, M)
        if (s.elapsed != null) p.dot(sx - 24f, M + 15f, 12f)
        p.text("SP", w - M - p.width("SP"), M + 50f)
    }

    /** Appareil numérique : repères d'angle fins et chronomètre. */
    private fun digital(p: Pen, s: OsdState, w: Float, h: Float, count: Boolean) {
        val a = 30f; val l = 62f
        p.line("M$a ${a + l}V${a}H${a + l}M${w - a - l} ${a}H${w - a}V${a + l}M${w - a} ${h - a - l}V${h - a}H${w - a - l}M${a + l} ${h - a}H${a}V${h - a - l}", 3.5f)
        val y = 62f; val e = s.elapsed ?: 0
        if (s.elapsed != null) p.dot(76f, y + 15f, 12f)
        if (count) p.text((e / 3600).two() + ":" + (e / 60 % 60).two() + ":" + (e % 60).two(), if (s.elapsed != null) 102f else 64f, y)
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

    fun ink(o: Overlay, auto: DisplayColor) = when (o.color) { DisplayColor.AUTO -> auto.argb.toInt(); DisplayColor.CUSTOM -> tint(o.hue, o.vivid); else -> o.color.argb.toInt() }

    /** Teinte pleine lumière : une écriture sombre ne se lirait pas sur sa lueur. */
    fun tint(hue: Int, vivid: Int): Int {
        val s = vivid.coerceIn(0, 100) / 100f
        fun ch(n: Int): Int { val k = (n + hue.mod(360) / 60f) % 6; return ((1 - s * minOf(k, 4 - k, 1f).coerceAtLeast(0f)) * 255 + .5f).toInt() }
        return 0xFF000000.toInt() or (ch(5) shl 16) or (ch(3) shl 8) or ch(1)
    }

    private fun stampPen(o: Overlay, out: MutableList<OsdPath>) = pen(o, o.lettering, out).let {
        // Les vieux caméscopes écrivaient la date en plus grand que leurs témoins.
        if (o.lettering == DisplayStyle.CAMCORDER) Dots(it.color, 7.4f, true, out) else it
    }

    private fun pen(o: Overlay, style: DisplayStyle, out: MutableList<OsdPath>): Pen {
        fun c(auto: DisplayColor) = ink(o, auto)
        return when (style) {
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
            // La lueur d'une diode orange est plus rouge que le trait ; une autre couleur garde la sienne.
            val warm = (color shr 16 and 255) >= (color and 255) && (color shr 16 and 255) >= (color shr 8 and 255)
            val glow = (color and 0xFFFFFF) and (if (warm) 0xFF7FFF else 0xB0B0B0 or (color and 0xFFFFFF)) or 0x2E000000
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

    private fun narrow(c: Char) = c == ':' || c == ' ' || c == '.'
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
        'H' to "7F0808087F", 'I' to "00417F4100", 'K' to "7F08142241", 'Q' to "3E4151215E", 'W' to "3F4038403F", 'X' to "6314081463", 'Z' to "6151494543", '/' to "2010080402", '!' to "00005F0000", '?' to "0201510906",
        '\'' to "0000070000", '+' to "08083E0808", ',' to "0050300000", '&' to "3649552250", '(' to "001C224100", ')' to "0041221C00", '#' to "147F147F14", '=' to "1414141414", '"' to "0007000700", '>' to "7F3E1C0800",
    )
    private val LINES = mapOf(
        '0' to "1.5,0 4.5,0 6,1.5 6,8.5 4.5,10 1.5,10 0,8.5 0,1.5 1.5,0", '1' to "1.2,1.8 3.2,0 3.2,10", '2' to "0,1.7 1.5,0 4.5,0 6,1.5 6,3.6 0,10 6,10",
        '3' to "0,1.2 1.4,0 4.5,0 6,1.4 6,3.5 4.6,4.8 2.5,4.8|4.6,4.8 6,6.2 6,8.6 4.5,10 1.5,10 0,8.6", '4' to "4.5,10 4.5,0 0,6.8 6,6.8",
        '5' to "5.6,0 0.6,0 0.3,4.5 1.7,3.8 4.4,3.8 6,5.4 6,8.4 4.4,10 1.5,10 0,8.7", '6' to "5.4,1 4.3,0 1.6,0 0,1.6 0,8.4 1.5,10 4.5,10 6,8.4 6,5.8 4.5,4.4 1.5,4.4 0,5.8",
        '7' to "0,0 6,0 2.2,10", '8' to "1.6,0 4.4,0 5.7,1.3 5.7,3.4 4.4,4.7 1.6,4.7 0.3,3.4 0.3,1.3 1.6,0|1.6,4.7 0,6.2 0,8.5 1.5,10 4.5,10 6,8.5 6,6.2 4.4,4.7",
        '9' to "0.6,9 1.7,10 4.4,10 6,8.4 6,1.6 4.5,0 1.5,0 0,1.6 0,4.2 1.5,5.6 4.5,5.6 6,4.2", '/' to "0.6,10.6 5.4,-0.6", ':' to "1,3 1,3.1|1,7.6 1,7.7",
        '.' to "1.4,9.8 1.6,10", 'm' to "0,10 0,4|0,5.2 1.5,4 3,5.2 3,10|3,5.2 4.5,4 6,5.2 6,10",
    )
}
