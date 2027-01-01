package com.iroluma.core.look

import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.LocalizedText
import kotlinx.serialization.Serializable

/** Emplacement d'une photo sur une carte, dans les points de son dessin. [r] : arrondi des coins. */
@Serializable
data class CardCell(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float = 0f)

/**
 * Carte illustrée d'une pellicule : un dessin, et les emplacements des photos. Le sens des photos est celui de la carte, pas celui du téléphone.
 * Une pellicule porte au plus une carte par format de photo.
 */
@Serializable
data class FilmCard(
    val shape: AspectFormat,
    val width: Int,
    val height: Int,
    val cells: List<CardCell>,
    /** Photos à prendre. Moins que d'emplacements : les premières reviennent. */
    val shots: Int = cells.size,
    /** Dessin, une image par langue. */
    val art: LocalizedText? = null,
    /** Le dessin passe par-dessus les photos, qui se voient par ses parties transparentes. */
    val above: Boolean = true,
    val paper: String = "#F5F2EA",
) {
    /** Agrandissement du tirage : les photos gardent leur finesse même si le dessin est petit, sans dépasser la mémoire d'un téléphone modeste. */
    val scale: Float get() = minOf(SIDE / cells.minOf { minOf(it.w, it.h) }, LONGEST / maxOf(width, height), kotlin.math.sqrt(POINTS / (width.toFloat() * height)))
    /** Petit côté d'une pose, pour remplir son plus grand emplacement. */
    val side: Int get() = kotlin.math.ceil(cells.maxOf { minOf(it.w, it.h) } * scale).toInt()

    companion object {
        const val MAX_CELLS = 8
        const val MAX_SIDE = 4096
        private const val SIDE = 1200f
        private const val LONGEST = 5600f
        private const val POINTS = 12_000_000f
    }
}

/** Ce que donne le cadre en place : un de nos papiers, ou une carte illustrée. [id] distingue les poses en attente de chacun. */
data class Print(val frame: PrintFrame, val card: FilmCard? = null, val id: String = frame.name.lowercase(), /** Côté des miroirs du kaléidoscope. */ val mirrors: Float = 0f) {
    val shots get() = card?.shots ?: frame.shots
    /** Plusieurs déclenchements pour une seule photo. */
    val gathered get() = shots > 1
    /** Date et signature se posent une seule fois, sur l'image finie. */
    val late get() = card != null || frame.late
    /** Le viseur montre l'image dans son papier. */
    val mat get() = if (card != null) !gathered else frame.mat
    val paper get() = card != null || frame.paper

    /** @param w,h taille d'une image ; une carte, elle, a la sienne. */
    fun layout(w: Float, h: Float): PrintLayout = card?.let(PrintLayout::of) ?: PrintLayout.of(frame, w, h)
}
