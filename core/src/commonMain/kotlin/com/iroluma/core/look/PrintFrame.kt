package com.iroluma.core.look

import com.iroluma.core.model.AspectFormat
import kotlinx.serialization.Serializable

/** Ce que devient la prise d'une pellicule réservée à la photo : un tirage sur papier, plusieurs poses réunies, ou une image composée. */
@Serializable
enum class PrintFrame(val shots: Int, val shapes: List<AspectFormat>, /** Les images sont posées sur une feuille, voir [PrintLayout]. */ val paper: Boolean = true) {
    /** Photo instantanée : bord blanc, plus large en bas. */
    INSTANT(1, listOf(AspectFormat.R3_4, AspectFormat.R1_1)),
    /** Cabine photo : quatre poses réunies sur une seule feuille. */
    BOOTH(4, listOf(AspectFormat.R3_4)),
    /** Anaglyphe : la vue de l'œil gauche, puis celle de l'œil droit. */
    STEREO(2, listOf(AspectFormat.R3_4, AspectFormat.R1_1, AspectFormat.R9_16), paper = false),
    /** Image repliée par trois miroirs, visible dans le viseur. */
    KALEIDO(1, AspectFormat.SHAPES, paper = false),
    /** Image construite ligne par ligne pendant [com.iroluma.core.render.SlitScan.SECONDS]. */
    SLIT(1, listOf(AspectFormat.R3_4, AspectFormat.R1_1, AspectFormat.R9_16), paper = false),
    /** Deux poses sur la même vue. */
    DOUBLE(2, listOf(AspectFormat.R3_4, AspectFormat.R1_1, AspectFormat.R9_16), paper = false),
    /** Demi-format : deux poses côte à côte sur un négatif. */
    HALF(2, listOf(AspectFormat.R3_4)),
    /** Carte postale à marge crème. */
    POSTCARD(1, listOf(AspectFormat.R3_4, AspectFormat.R1_1)),
    /** Une seule pose, tirée six fois. */
    PASSPORT(1, listOf(AspectFormat.R3_4)),
    /** Bande d'album : quatre poses datées, prises quand on veut. */
    MEMORY(4, listOf(AspectFormat.R1_1)),
    /** La vue telle qu'elle est sur le film, entre ses perforations. */
    NEGATIVE(1, AspectFormat.SHAPES, paper = false),
    /** Carte illustrée, décrite par la pellicule elle-même : voir [FilmCard] et [Print]. */
    CARD(1, listOf(AspectFormat.R3_4));

    /** Le format demandé s'il existe sur ce papier, sinon le plus proche. */
    fun shape(wanted: AspectFormat): AspectFormat = wanted.oriented(false).let { if (it in shapes) it else shapes.first() }

    /** Plusieurs déclenchements pour une seule photo. */
    val gathered get() = shots > 1
    /** Date et signature se posent une seule fois, sur l'image finie. */
    val late get() = gathered || this == PASSPORT
    /** Le viseur montre l'image dans son papier. */
    val mat get() = this == INSTANT || this == POSTCARD
    /** Le viseur garde la pose précédente en transparence, pour cadrer la suivante. */
    val ghost get() = this == STEREO || this == DOUBLE

    companion object {
        /** Part de lumière que garde chaque pose d'une double exposition, pour que les deux réunies ne brûlent pas l'image. */
        const val DOUBLE_LIGHT = .82f
    }
}

data class PrintCell(val x: Float, val y: Float, val w: Float, val h: Float, /** Arrondi des coins. */ val r: Float = 0f)

/** Feuille et emplacements, dans l'unité de l'image. Partagé par le viseur et le tirage, pour qu'ils se ressemblent. */
class PrintLayout private constructor(
    val width: Float, val height: Float, val cells: List<PrintCell>, val paper: Long = PAPER,
    /** Filets et repères de la feuille, posés sur les images. Même repère que [Osd] : le petit côté d'une image vaut 1000. */
    val marks: List<OsdPath> = emptyList(),
) {
    val ratio get() = width / height
    /** Un papier clair cerne ses images d'un trait à peine visible. */
    val light get() = paper == PAPER || paper == CARD

    /** Date de chaque pose, au crayon blanc sous son image. */
    fun dates(taken: List<OsdClock>, order: DateOrder): List<OsdPath> {
        val u = minOf(cells.first().w, cells.first().h) / 1000f
        return cells.zip(taken) { c, t -> Osd.pencil(t, order, (c.x + c.w / 2) / u, (c.y + c.h) / u + 62f, 58f) }
    }

    companion object {
        const val PAPER = 0xFFF5F2EAL
        private const val CARD = 0xFFF0E6CFL
        private const val FILM = 0xFF0B0A09L
        private const val ALBUM = 0xFF1D1917L

        /** La carte dans les points de son dessin. */
        fun of(card: FilmCard) = PrintLayout(card.width.toFloat(), card.height.toFloat(), card.cells.map { PrintCell(it.x, it.y, it.w, it.h, it.r) }, 0xFF000000L or card.paper.drop(1).takeLast(6).toLong(16))

        /** @param w,h taille d'une image */
        fun of(frame: PrintFrame, w: Float, h: Float): PrintLayout {
            val s = minOf(w, h); val u = s / 1000f
            return when (frame) {
                PrintFrame.INSTANT -> { val m = s * .065f; PrintLayout(w + 2 * m, h + m + s * .25f, listOf(PrintCell(m, m, w, h))) }
                PrintFrame.BOOTH -> { val m = s * .05f; grid(w, h, 2, 2, m, s * .03f) }
                // Deux vues dans le sens du film : l'une à côté de l'autre, ou l'une sous l'autre quand l'appareil est couché.
                PrintFrame.HALF -> if (w > h) grid(w, h, 1, 2, s * .035f, s * .028f, FILM) else grid(w, h, 2, 1, s * .035f, s * .028f, FILM)
                PrintFrame.POSTCARD -> { val m = s * .085f; PrintLayout(w + 2 * m, h + 2 * m, listOf(PrintCell(m, m, w, h)), CARD, card((w + 2 * m) / u, (h + 2 * m) / u)) }
                PrintFrame.PASSPORT -> {
                    val m = s * .10f; val g = s * .10f; val l = if (w > h) grid(w, h, 2, 3, m, g) else grid(w, h, 3, 2, m, g)
                    PrintLayout(l.width, l.height, l.cells, l.paper, cuts(l, m / 2, u))
                }
                PrintFrame.MEMORY -> {
                    val m = s * .08f; val row = h + s * .18f
                    val cells = List(frame.shots) { PrintCell(m, m + it * row, w, h) }
                    PrintLayout(w + 2 * m, m + frame.shots * row, cells, ALBUM, cells.map { c -> OsdPath("M${c.x / u} ${c.y / u}h${w / u}v${h / u}h${-w / u}Z", 0xFFEFE8D8.toInt(), 12f) })
                }
                // Pas de feuille : l'image finie est l'image elle-même.
                else -> PrintLayout(w, h, listOf(PrintCell(0f, 0f, w, h)))
            }
        }

        private fun grid(w: Float, h: Float, cols: Int, rows: Int, m: Float, g: Float, paper: Long = PAPER) =
            PrintLayout(cols * w + 2 * m + (cols - 1) * g, rows * h + 2 * m + (rows - 1) * g, List(cols * rows) { PrintCell(m + (it % cols) * (w + g), m + (it / cols) * (h + g), w, h) }, paper)

        /** Double filet sépia aux coins rentrants, comme sur les cartes des années 1900. */
        private fun card(w: Float, h: Float): List<OsdPath> {
            fun rule(i: Float, r: Float): String { val a = w - i; val b = h - i
                return "M${i + r} ${i}H${a - r}A$r $r 0 0 0 $a ${i + r}V${b - r}A$r $r 0 0 0 ${a - r} ${b}H${i + r}A$r $r 0 0 0 $i ${b - r}V${i + r}A$r $r 0 0 0 ${i + r} ${i}Z" }
            val ink = 0xFF8C6238.toInt()
            fun dot(x: Float, y: Float) = "M$x ${y - 8f}L${x + 8f} ${y}L$x ${y + 8f}L${x - 8f} ${y}Z"
            return listOf(OsdPath(rule(36f, 34f), ink, 5f), OsdPath(rule(52f, 34f), ink, 2f), OsdPath(dot(36f, 36f) + dot(w - 36f, 36f) + dot(36f, h - 36f) + dot(w - 36f, h - 36f), ink))
        }

        /** Pointillés au milieu des marges, là où passent les ciseaux. */
        private fun cuts(l: PrintLayout, half: Float, u: Float): List<OsdPath> {
            val b = StringBuilder(); val w = l.width / u; val h = l.height / u; val dash = 22f
            fun line(at: Float, long: Float, across: Boolean) { var p = dash / 2; while (p + dash < long) { b.append(if (across) "M$p ${at}H${p + dash}" else "M$at ${p}V${p + dash}"); p += dash * 2 } }
            l.cells.map { it.x + it.w + half }.distinct().dropLast(1).forEach { line(it / u, h, false) }
            l.cells.map { it.y + it.h + half }.distinct().dropLast(1).forEach { line(it / u, w, true) }
            return listOf(OsdPath(b.toString(), 0xFFB4AD9F.toInt(), 3f))
        }
    }
}
