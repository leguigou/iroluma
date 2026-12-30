package com.iroluma.core.look

import com.iroluma.core.model.AspectFormat
import kotlinx.serialization.Serializable

/** Tirage sur papier d'une pellicule réservée à la photo. */
@Serializable
enum class PrintFrame(val shots: Int, val shapes: List<AspectFormat>) {
    /** Photo instantanée : bord blanc, plus large en bas. */
    INSTANT(1, listOf(AspectFormat.R3_4, AspectFormat.R1_1)),
    /** Cabine photo : quatre poses réunies sur une seule feuille. */
    BOOTH(4, listOf(AspectFormat.R3_4));

    /** Le format demandé s'il existe sur ce papier, sinon le plus proche. */
    fun shape(wanted: AspectFormat): AspectFormat = wanted.oriented(false).let { if (it in shapes) it else shapes.first() }
}

data class PrintCell(val x: Float, val y: Float, val w: Float, val h: Float)

/** Feuille et emplacements, dans l'unité de l'image. Partagé par le viseur et le tirage, pour qu'ils se ressemblent. */
class PrintLayout private constructor(val width: Float, val height: Float, val cells: List<PrintCell>) {
    val ratio get() = width / height

    companion object {
        const val PAPER = 0xFFF5F2EAL

        /** @param w,h taille d'une image */
        fun of(frame: PrintFrame, w: Float, h: Float): PrintLayout {
            val s = minOf(w, h)
            return when (frame) {
                PrintFrame.INSTANT -> { val m = s * .065f; PrintLayout(w + 2 * m, h + m + s * .25f, listOf(PrintCell(m, m, w, h))) }
                PrintFrame.BOOTH -> {
                    val m = s * .05f; val g = s * .03f
                    PrintLayout(2 * w + 2 * m + g, 2 * h + 2 * m + g, List(4) { PrintCell(m + (it % 2) * (w + g), m + (it / 2) * (h + g), w, h) })
                }
            }
        }
    }
}
